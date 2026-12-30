package com.aihub.proxyapp.ui.webview

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.webkit.CookieManager
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Fallback cookie isolation for older WebView implementations where
 * WebViewFeature.MULTI_PROFILE is not supported.
 */
object LegacyCookieVault {

    private const val PREFS_NAME_ENCRYPTED = "ai_hub_legacy_cookie_vault_enc"
    private const val PREFS_NAME_FALLBACK = "ai_hub_legacy_cookie_vault"
    private const val KEY_ACTIVE_ACCOUNT = "active_account_id"
    private const val KEY_PREFIX = "cookies_"

    private val json = Json { ignoreUnknownKeys = true }

    @Volatile
    private var cachedPrefs: SharedPreferences? = null

    private fun getPrefs(context: Context): SharedPreferences {
        cachedPrefs?.let { return it }
        val appContext = context.applicationContext
        val created = try {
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
        cachedPrefs = created
        return created
    }

    @Synchronized
    fun switchAccount(
        context: Context,
        targetAccountId: String,
        targetUrl: String,
        onReady: () -> Unit = {},
    ) {
        val prefs = getPrefs(context)
        val cm = CookieManager.getInstance()
        val previousAccountId = prefs.getString(KEY_ACTIVE_ACCOUNT, null)
        val targetOrigin = normalizeOrigin(targetUrl)

        if (previousAccountId == targetAccountId) {
            if (targetOrigin != null) {
                snapshotOrigin(prefs, cm, targetAccountId, targetOrigin)
            }
            onReady()
            return
        }

        // 1. Snapshot cookies of previous account
        if (!previousAccountId.isNullOrBlank()) {
            val prevMap = loadMap(prefs, previousAccountId).toMutableMap()
            val origins = prevMap.keys.toMutableSet()
            if (targetOrigin != null) origins.add(targetOrigin)
            origins.forEach { origin ->
                val cookieStr = cm.getCookie(origin)
                if (!cookieStr.isNullOrBlank()) {
                    prevMap[origin] = cookieStr
                }
            }
            saveMap(prefs, previousAccountId, prevMap)
        }

        // 2. Clear live CookieManager and restore target cookies ONLY AFTER removeAllCookies completes
        val targetMap = loadMap(prefs, targetAccountId).toMutableMap()
        if (targetOrigin != null && !targetMap.containsKey(targetOrigin)) {
            targetMap[targetOrigin] = ""
            saveMap(prefs, targetAccountId, targetMap)
        }
        prefs.edit().putString(KEY_ACTIVE_ACCOUNT, targetAccountId).apply()

        cm.removeAllCookies {
            targetMap.forEach { (origin, cookieHeader) ->
                if (cookieHeader.isNotBlank()) {
                    cookieHeader.split(';').forEach { pair ->
                        val trimmed = pair.trim()
                        if (trimmed.isNotEmpty()) {
                            cm.setCookie(origin, trimmed)
                        }
                    }
                }
            }
            cm.flush()
            onReady()
        }
    }

    @Synchronized
    fun recordVisitedOrigin(context: Context, accountId: String, url: String) {
        val origin = normalizeOrigin(url) ?: return
        val prefs = getPrefs(context)
        snapshotOrigin(prefs, CookieManager.getInstance(), accountId, origin)
    }

    @Synchronized
    fun clearAccount(context: Context, accountId: String) {
        val prefs = getPrefs(context)
        val active = prefs.getString(KEY_ACTIVE_ACCOUNT, null)
        prefs.edit().remove("$KEY_PREFIX$accountId").apply()
        if (active == accountId) {
            CookieManager.getInstance().removeAllCookies {
                CookieManager.getInstance().flush()
            }
            prefs.edit().remove(KEY_ACTIVE_ACCOUNT).apply()
        }
    }

    private fun snapshotOrigin(
        prefs: SharedPreferences,
        cm: CookieManager,
        accountId: String,
        origin: String,
    ) {
        val map = loadMap(prefs, accountId).toMutableMap()
        val live = cm.getCookie(origin).orEmpty()
        map[origin] = live
        saveMap(prefs, accountId, map)
    }

    private fun loadMap(prefs: SharedPreferences, accountId: String): Map<String, String> {
        val raw = prefs.getString("$KEY_PREFIX$accountId", null) ?: return emptyMap()
        return runCatching { json.decodeFromString<Map<String, String>>(raw) }.getOrDefault(emptyMap())
    }

    private fun saveMap(prefs: SharedPreferences, accountId: String, map: Map<String, String>) {
        prefs.edit().putString("$KEY_PREFIX$accountId", json.encodeToString(map)).apply()
    }

    private fun normalizeOrigin(url: String): String? {
        val uri = runCatching { Uri.parse(url) }.getOrNull() ?: return null
        val scheme = uri.scheme?.lowercase() ?: return null
        val host = uri.host?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        return "$scheme://$host/"
    }
}
