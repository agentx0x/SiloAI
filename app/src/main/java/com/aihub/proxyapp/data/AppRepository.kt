package com.aihub.proxyapp.data

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.aihub.proxyapp.model.AccountCategory
import com.aihub.proxyapp.model.AiAccount
import com.aihub.proxyapp.model.AiProvider
import com.aihub.proxyapp.model.AppSettings
import com.aihub.proxyapp.model.AppStateSnapshot
import com.aihub.proxyapp.model.BroadcastHistoryItem
import com.aihub.proxyapp.model.NoteItem
import com.aihub.proxyapp.model.ProxyConfig
import com.aihub.proxyapp.model.ProxyPool
import com.aihub.proxyapp.model.SavedPrompt
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

class AppRepository(context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val prettyJson = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val prefs: SharedPreferences = createSecurePrefs(context.applicationContext)
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var pendingPersistJob: Job? = null

    private val _state = MutableStateFlow(loadOrSeedState())
    val state: StateFlow<AppStateSnapshot> = _state.asStateFlow()

    val isUsingEncryptedStorage: Boolean = prefs is EncryptedSharedPreferences

    private fun createSecurePrefs(appContext: Context): SharedPreferences {
        return try {
            val masterKey = MasterKey.Builder(appContext)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            EncryptedSharedPreferences.create(
                appContext,
                PREFS_NAME_ENCRYPTED,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
            )
        } catch (_: Throwable) {
            appContext.getSharedPreferences(PREFS_NAME_FALLBACK, Context.MODE_PRIVATE)
        }
    }

    private fun loadOrSeedState(): AppStateSnapshot {
        val raw = prefs.getString(KEY_SNAPSHOT, null)
        if (!raw.isNullOrBlank()) {
            try {
                return sanitizeSnapshot(json.decodeFromString<AppStateSnapshot>(raw))
            } catch (_: Throwable) {
                // Fall through and re-seed if stored JSON is corrupted
            }
        }
        val seeded = createStarterSnapshot()
        persistImmediately(seeded)
        return seeded
    }

    private fun createStarterSnapshot(): AppStateSnapshot {
        val now = System.currentTimeMillis()
        val starterAccounts = listOf(
            AiAccount(
                provider = AiProvider.MUSE,
                label = "Muse 1",
                category = AccountCategory.CREATOR,
                lastOpenedAt = now,
            ),
            AiAccount(
                provider = AiProvider.CLAUDE,
                label = "Claude 1",
                category = AccountCategory.WORK,
                lastOpenedAt = now - 60_000L,
            ),
            AiAccount(
                provider = AiProvider.GEMINI,
                label = "Gemini 1",
                category = AccountCategory.RESEARCH,
                lastOpenedAt = now - 120_000L,
            ),
            AiAccount(
                provider = AiProvider.CHATGPT,
                label = "ChatGPT 1",
                category = AccountCategory.PERSONAL,
                lastOpenedAt = now - 180_000L,
            ),
        )
        val starterPrompts = listOf(
            SavedPrompt(
                title = "Deep Comparison",
                content = "Compare {{option_a}} vs {{option_b}} for {{use_case}}. Provide pros, cons, and a clear recommendation.",
            ),
            SavedPrompt(
                title = "Code Review",
                content = "Review this {{language}} code for bugs, security issues, and performance improvements:\n\n{{code}}",
            ),
        )
        return AppStateSnapshot(
            accounts = starterAccounts,
            proxies = emptyList(),
            proxyPools = emptyList(),
            prompts = starterPrompts,
            broadcastHistory = emptyList(),
            notes = emptyList(),
            settings = AppSettings(),
        )
    }

    private fun updateSnapshot(
        debounced: Boolean = false,
        transform: (AppStateSnapshot) -> AppStateSnapshot,
    ) {
        val updated = transform(_state.value)
        _state.value = updated
        schedulePersist(updated, debounced)
    }

    private fun schedulePersist(snapshot: AppStateSnapshot, debounced: Boolean) {
        pendingPersistJob?.cancel()
        pendingPersistJob = ioScope.launch {
            if (debounced) {
                delay(200L)
            }
            persistImmediately(snapshot)
        }
    }

    @Synchronized
    private fun persistImmediately(snapshot: AppStateSnapshot) {
        val encoded = json.encodeToString(snapshot)
        prefs.edit().putString(KEY_SNAPSHOT, encoded).apply()
    }

    fun close() {
        pendingPersistJob?.cancel()
        runCatching { persistImmediately(_state.value) }
        ioScope.cancel()
    }

    // --- Account CRUD & Ordering ---

    fun addAccount(account: AiAccount) {
        updateSnapshot { current ->
            current.copy(accounts = current.accounts + account)
        }
    }

    fun updateAccount(account: AiAccount) {
        updateSnapshot { current ->
            current.copy(
                accounts = current.accounts.map { existing ->
                    if (existing.id == account.id) account else existing
                }
            )
        }
    }

    fun deleteAccount(accountId: String) {
        updateSnapshot { current ->
            current.copy(
                accounts = current.accounts.filterNot { it.id == accountId }
            )
        }
    }

    fun moveAccount(accountId: String, delta: Int) {
        updateSnapshot { current ->
            val mutable = current.accounts.toMutableList()
            val idx = mutable.indexOfFirst { it.id == accountId }
            if (idx == -1) return@updateSnapshot current
            val targetIdx = (idx + delta).coerceIn(0, mutable.lastIndex)
            if (targetIdx == idx) return@updateSnapshot current
            val item = mutable.removeAt(idx)
            mutable.add(targetIdx, item)
            current.copy(accounts = mutable)
        }
    }

    fun markAccountOpened(accountId: String) {
        val now = System.currentTimeMillis()
        updateSnapshot { current ->
            current.copy(
                accounts = current.accounts.map { account ->
                    if (account.id == accountId) account.copy(lastOpenedAt = now) else account
                }
            )
        }
    }

    // --- Proxy CRUD ---

    fun addProxy(proxy: ProxyConfig) {
        updateSnapshot { current ->
            current.copy(proxies = current.proxies + proxy)
        }
    }

    fun addProxies(newProxies: List<ProxyConfig>) {
        if (newProxies.isEmpty()) return
        updateSnapshot { current ->
            current.copy(proxies = current.proxies + newProxies)
        }
    }

    fun updateProxy(proxy: ProxyConfig) {
        updateSnapshot { current ->
            current.copy(
                proxies = current.proxies.map { existing ->
                    if (existing.id == proxy.id) proxy else existing
                }
            )
        }
    }

    fun deleteProxy(proxyId: String) {
        updateSnapshot { current ->
            current.copy(
                proxies = current.proxies.filterNot { it.id == proxyId },
                accounts = current.accounts.map { account ->
                    if (account.proxyId == proxyId) account.copy(proxyId = null) else account
                },
                proxyPools = current.proxyPools.map { pool ->
                    pool.copy(proxyIds = pool.proxyIds.filterNot { it == proxyId })
                },
            )
        }
    }

    fun updateProxyTestResult(
        proxyId: String,
        exitIp: String?,
        latencyMs: Long?,
        country: String? = null,
        isp: String? = null,
    ) {
        updateSnapshot { current ->
            current.copy(
                proxies = current.proxies.map { proxy ->
                    if (proxy.id == proxyId) {
                        proxy.copy(
                            lastTestedIp = exitIp,
                            lastLatencyMs = latencyMs,
                            lastCountry = country,
                            lastIsp = isp,
                        )
                    } else {
                        proxy
                    }
                }
            )
        }
    }

    // --- Proxy Pool CRUD ---

    fun addProxyPool(pool: ProxyPool) {
        updateSnapshot { current ->
            current.copy(proxyPools = current.proxyPools + pool)
        }
    }

    fun updateProxyPool(pool: ProxyPool) {
        updateSnapshot { current ->
            current.copy(
                proxyPools = current.proxyPools.map { existing ->
                    if (existing.id == pool.id) pool else existing
                }
            )
        }
    }

    fun deleteProxyPool(poolId: String) {
        updateSnapshot { current ->
            current.copy(
                proxyPools = current.proxyPools.filterNot { it.id == poolId },
                accounts = current.accounts.map { account ->
                    if (account.proxyPoolId == poolId) account.copy(proxyPoolId = null) else account
                },
            )
        }
    }

    // --- SavedPrompt & Broadcast History ---

    fun addPrompt(prompt: SavedPrompt) {
        updateSnapshot { current ->
            current.copy(prompts = listOf(prompt) + current.prompts)
        }
    }

    fun updatePrompt(prompt: SavedPrompt) {
        updateSnapshot { current ->
            current.copy(
                prompts = current.prompts.map { existing ->
                    if (existing.id == prompt.id) prompt else existing
                }
            )
        }
    }

    fun deletePrompt(promptId: String) {
        updateSnapshot { current ->
            current.copy(
                prompts = current.prompts.filterNot { it.id == promptId }
            )
        }
    }

    fun addBroadcastHistory(item: BroadcastHistoryItem) {
        updateSnapshot { current ->
            val deduped = current.broadcastHistory.filterNot {
                it.prompt == item.prompt && it.targetNames == item.targetNames
            }
            current.copy(broadcastHistory = (listOf(item) + deduped).take(25))
        }
    }

    fun deleteBroadcastHistory(itemId: String) {
        updateSnapshot { current ->
            current.copy(
                broadcastHistory = current.broadcastHistory.filterNot { it.id == itemId }
            )
        }
    }

    // --- Notes CRUD ---

    fun upsertNote(note: NoteItem) {
        updateSnapshot { current ->
            val exists = current.notes.any { it.id == note.id }
            val updatedList = if (exists) {
                current.notes.map { existing ->
                    if (existing.id == note.id) note.copy(updatedAt = System.currentTimeMillis()) else existing
                }
            } else {
                listOf(note) + current.notes
            }
            current.copy(notes = updatedList)
        }
    }

    fun deleteNote(noteId: String) {
        updateSnapshot { current ->
            current.copy(notes = current.notes.filterNot { it.id == noteId })
        }
    }

    // --- Settings ---

    fun updateSettings(debounced: Boolean = false, transform: (AppSettings) -> AppSettings) {
        updateSnapshot(debounced = debounced) { current ->
            current.copy(settings = transform(current.settings))
        }
    }

    // --- Export / Import ---

    fun exportRedactedJson(): String {
        val current = _state.value
        val redacted = current.copy(
            proxies = current.proxies.map { proxy ->
                proxy.copy(password = "REDACTED")
            },
            settings = current.settings.copy(
                pinHash = if (current.settings.pinHash != null) "REDACTED" else null,
                pinSalt = if (current.settings.pinSalt != null) "REDACTED" else null,
            ),
        )
        return prettyJson.encodeToString(redacted)
    }

    fun exportFullSnapshotJson(): String {
        val current = _state.value
        val withoutPin = current.copy(
            settings = current.settings.copy(pinHash = null, pinSalt = null, biometricEnabled = false)
        )
        return json.encodeToString(withoutPin)
    }

    fun exportProxiesOnlyJson(): String {
        val current = _state.value
        return json.encodeToString(
            AppStateSnapshot(
                proxies = current.proxies,
                proxyPools = current.proxyPools,
            )
        )
    }

    fun exportPromptsOnlyJson(): String {
        val current = _state.value
        return json.encodeToString(
            AppStateSnapshot(
                prompts = current.prompts,
            )
        )
    }

    fun importSnapshotJson(rawJson: String): Result<AppStateSnapshot> {
        return try {
            val decoded = sanitizeSnapshot(json.decodeFromString<AppStateSnapshot>(rawJson))
            val current = _state.value
            val isProxiesOnly = decoded.accounts.isEmpty() && decoded.prompts.isEmpty() &&
                decoded.notes.isEmpty() && (decoded.proxies.isNotEmpty() || decoded.proxyPools.isNotEmpty())
            val isPromptsOnly = decoded.accounts.isEmpty() && decoded.proxies.isEmpty() &&
                decoded.notes.isEmpty() && decoded.prompts.isNotEmpty()

            val merged = when {
                isProxiesOnly -> {
                    val existingIds = current.proxies.map { it.id }.toSet()
                    val existingPoolIds = current.proxyPools.map { it.id }.toSet()
                    current.copy(
                        proxies = current.proxies + decoded.proxies.filterNot { it.id in existingIds },
                        proxyPools = current.proxyPools + decoded.proxyPools.filterNot { it.id in existingPoolIds },
                    )
                }

                isPromptsOnly -> {
                    val existingIds = current.prompts.map { it.id }.toSet()
                    current.copy(
                        prompts = decoded.prompts.filterNot { it.id in existingIds } + current.prompts,
                    )
                }

                else -> {
                    val currentPinSettings = current.settings
                    decoded.copy(
                        settings = decoded.settings.copy(
                            pinHash = currentPinSettings.pinHash,
                            pinSalt = currentPinSettings.pinSalt,
                            biometricEnabled = currentPinSettings.biometricEnabled,
                        )
                    )
                }
            }
            val clean = sanitizeSnapshot(merged)
            _state.value = clean
            schedulePersist(clean, debounced = false)
            Result.success(clean)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun sanitizeSnapshot(snapshot: AppStateSnapshot): AppStateSnapshot {
        val validProxies = snapshot.proxies.filter { it.host.isNotBlank() && it.port in 1..65535 }
        val validProxyIds = validProxies.map { it.id }.toSet()
        val validPools = snapshot.proxyPools.map { pool ->
            pool.copy(proxyIds = pool.proxyIds.filter { it in validProxyIds }.distinct())
        }
        val validPoolIds = validPools.map { it.id }.toSet()

        val validAccounts = snapshot.accounts.map { acc ->
            val safeCustomUrl = if (acc.provider == AiProvider.CUSTOM) {
                val trimmed = acc.customUrl.trim()
                if (trimmed.startsWith("http://", ignoreCase = true) ||
                    trimmed.startsWith("https://", ignoreCase = true)
                ) {
                    trimmed
                } else {
                    "https://"
                }
            } else {
                ""
            }
            acc.copy(
                customUrl = safeCustomUrl,
                proxyId = acc.proxyId?.takeIf { it in validProxyIds },
                proxyPoolId = acc.proxyPoolId?.takeIf { it in validPoolIds },
            )
        }

        return snapshot.copy(
            accounts = validAccounts,
            proxies = validProxies,
            proxyPools = validPools,
        )
    }

    companion object {
        private const val PREFS_NAME_ENCRYPTED = "ai_hub_encrypted_prefs"
        private const val PREFS_NAME_FALLBACK = "ai_hub_private_prefs"
        private const val KEY_SNAPSHOT = "app_state_snapshot_v1"
    }
}
