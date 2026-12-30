package com.aihub.proxyapp.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Forum
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.People
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewFeature
import com.aihub.proxyapp.data.AppRepository
import com.aihub.proxyapp.model.AiAccount
import com.aihub.proxyapp.model.AiProvider
import com.aihub.proxyapp.model.BroadcastHistoryItem
import com.aihub.proxyapp.proxy.ProxyManager
import com.aihub.proxyapp.ui.screens.AccountEditorDialog
import com.aihub.proxyapp.ui.screens.AccountsScreen
import com.aihub.proxyapp.ui.screens.AskAllScreen
import com.aihub.proxyapp.ui.screens.HomeScreen
import com.aihub.proxyapp.ui.screens.NotesScreen
import com.aihub.proxyapp.ui.screens.PinLockScreen
import com.aihub.proxyapp.ui.screens.ProxiesScreen
import com.aihub.proxyapp.ui.screens.SettingsScreen
import com.aihub.proxyapp.ui.screens.SplitViewScreen
import com.aihub.proxyapp.ui.screens.WebViewWorkspaceScreen
import com.aihub.proxyapp.ui.webview.LegacyCookieVault
import com.aihub.proxyapp.ui.webview.WarmWebViewPool

enum class BottomTab(
    val label: String,
    val icon: ImageVector,
) {
    HOME("Home", Icons.Rounded.Home),
    ACCOUNTS("Accounts", Icons.Rounded.People),
    ASK_ALL("Ask all", Icons.Rounded.Forum),
    PROXIES("Proxies", Icons.Rounded.Public),
    SETTINGS("Settings", Icons.Rounded.Settings),
}

@Composable
fun AiHubApp(
    repository: AppRepository,
    proxyManager: ProxyManager,
    isLocked: Boolean,
    onUnlocked: () -> Unit,
) {
    val context = LocalContext.current
    val snapshot by repository.state.collectAsState()
    val settings = snapshot.settings

    if (isLocked && settings.isPinEnabled) {
        PinLockScreen(
            pinSalt = settings.pinSalt,
            pinHash = settings.pinHash,
            biometricEnabled = settings.biometricEnabled,
            hapticsEnabled = settings.soundAndHapticsEnabled,
            onUnlocked = onUnlocked,
        )
        return
    }

    var currentTab by rememberSaveable { mutableStateOf(BottomTab.HOME) }
    var activeWorkspaceAccountId by rememberSaveable { mutableStateOf<String?>(null) }
    var isSplitViewOpen by rememberSaveable { mutableStateOf(false) }
    var isNotesOpen by rememberSaveable { mutableStateOf(false) }
    var askAllPrompt by rememberSaveable { mutableStateOf("") }
    var pendingWorkspacePrompt by rememberSaveable { mutableStateOf<String?>(null) }
    var activeBatchQueueIds by remember { mutableStateOf<List<String>>(emptyList()) }
    var openedBatchIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var showQuickCreateAccountDialog by remember { mutableStateOf(false) }
    var quickCreateProvider by remember { mutableStateOf<AiProvider?>(null) }

    val openAccount: (AiAccount) -> Unit = { account ->
        repository.markAccountOpened(account.id)
        isSplitViewOpen = false
        isNotesOpen = false
        activeWorkspaceAccountId = account.id
    }

    val openAccountFromBatch: (AiAccount, String, List<String>) -> Unit = { account, resolvedPrompt, batchIds ->
        pendingWorkspacePrompt = resolvedPrompt.takeIf { it.isNotBlank() }
        activeBatchQueueIds = batchIds
        openedBatchIds = openedBatchIds + account.id
        openAccount(account)
    }

    val clearAccountSessionData: (AiAccount) -> Unit = { account ->
        WarmWebViewPool.discard(account.id)
        if (WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)) {
            runCatching {
                ProfileStore.getInstance().deleteProfile(account.webViewProfileName)
            }
        } else {
            LegacyCookieVault.clearAccount(context, account.id)
        }
    }

    val deleteAccountWithProfile: (AiAccount) -> Unit = { account ->
        if (activeWorkspaceAccountId == account.id) {
            activeWorkspaceAccountId = null
        }
        clearAccountSessionData(account)
        repository.deleteAccount(account.id)
    }

    val activeAccount = activeWorkspaceAccountId?.let { id ->
        snapshot.accounts.firstOrNull { it.id == id }
    }

    val nextBatchAccount = remember(activeAccount, activeBatchQueueIds, openedBatchIds, snapshot.accounts) {
        if (activeAccount == null || pendingWorkspacePrompt.isNullOrBlank()) {
            null
        } else {
            val nextId = activeBatchQueueIds.firstOrNull { it != activeAccount.id && it !in openedBatchIds }
            nextId?.let { id -> snapshot.accounts.firstOrNull { it.id == id } }
        }
    }

    when {
        activeAccount != null -> {
            WebViewWorkspaceScreen(
                account = activeAccount,
                allAccounts = snapshot.accounts,
                proxies = snapshot.proxies,
                proxyPools = snapshot.proxyPools,
                savedPrompts = snapshot.prompts,
                pendingPrompt = pendingWorkspacePrompt,
                nextBatchAccount = nextBatchAccount,
                textZoom = settings.webViewTextZoom,
                renderMode = settings.webViewRenderMode,
                soundAndHapticsEnabled = settings.soundAndHapticsEnabled,
                proxyManager = proxyManager,
                onSwitchAccount = { next ->
                    pendingWorkspacePrompt = null
                    activeBatchQueueIds = emptyList()
                    openAccount(next)
                },
                onNextBatchAccount = { next ->
                    openedBatchIds = openedBatchIds + next.id
                    openAccount(next)
                },
                onDismissPendingPrompt = {
                    pendingWorkspacePrompt = null
                    activeBatchQueueIds = emptyList()
                },
                onToggleDesktopMode = { target ->
                    repository.updateAccount(target.copy(desktopMode = !target.desktopMode))
                },
                onRotateProxy = { rotated -> repository.updateProxy(rotated) },
                onTextZoomChange = { zoom ->
                    repository.updateSettings(debounced = true) { it.copy(webViewTextZoom = zoom) }
                },
                onSaveNote = { note -> repository.upsertNote(note) },
                onBack = {
                    activeWorkspaceAccountId = null
                    pendingWorkspacePrompt = null
                    activeBatchQueueIds = emptyList()
                },
            )
        }

        isSplitViewOpen -> {
            SplitViewScreen(
                accounts = snapshot.accounts,
                proxies = snapshot.proxies,
                proxyPools = snapshot.proxyPools,
                textZoom = settings.webViewTextZoom,
                renderMode = settings.webViewRenderMode,
                proxyManager = proxyManager,
                onSaveNote = { note -> repository.upsertNote(note) },
                onBack = { isSplitViewOpen = false },
            )
        }

        isNotesOpen -> {
            NotesScreen(
                notes = snapshot.notes,
                onUpsertNote = { repository.upsertNote(it) },
                onDeleteNote = { repository.deleteNote(it) },
                onBack = { isNotesOpen = false },
            )
        }

        else -> {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                bottomBar = {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 2.dp,
                    ) {
                        BottomTab.entries.forEach { tab ->
                            val selected = currentTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { currentTab = tab },
                                icon = {
                                    Icon(
                                        imageVector = tab.icon,
                                        contentDescription = tab.label,
                                    )
                                },
                                label = { Text(tab.label, maxLines = 1) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.surfaceVariant,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                            )
                        }
                    }
                },
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                        .consumeWindowInsets(innerPadding)
                        .imePadding(),
                ) {
                    when (currentTab) {
                        BottomTab.HOME -> {
                            HomeScreen(
                                snapshot = snapshot,
                                onOpenAccount = openAccount,
                                onQuickPromptSubmit = { text ->
                                    if (text.isNotBlank()) {
                                        askAllPrompt = text.trim()
                                        openedBatchIds = emptySet()
                                    }
                                    currentTab = BottomTab.ASK_ALL
                                },
                                onNewAccountClick = {
                                    quickCreateProvider = null
                                    showQuickCreateAccountDialog = true
                                },
                                onNewAccountForProvider = { provider ->
                                    quickCreateProvider = provider
                                    showQuickCreateAccountDialog = true
                                },
                                onNavigateToAccounts = { currentTab = BottomTab.ACCOUNTS },
                                onNavigateToAskAll = { currentTab = BottomTab.ASK_ALL },
                                onOpenSplitView = { isSplitViewOpen = true },
                                onOpenNotes = { isNotesOpen = true },
                                onNavigateToProxies = { currentTab = BottomTab.PROXIES },
                            )
                        }

                        BottomTab.ACCOUNTS -> {
                            AccountsScreen(
                                accounts = snapshot.accounts,
                                proxies = snapshot.proxies,
                                proxyPools = snapshot.proxyPools,
                                onOpenAccount = openAccount,
                                onAddAccount = { created, openNow ->
                                    repository.addAccount(created)
                                    if (openNow) {
                                        openAccount(created)
                                    }
                                },
                                onUpdateAccount = { updated ->
                                    WarmWebViewPool.discard(updated.id)
                                    repository.updateAccount(updated)
                                },
                                onDeleteAccount = deleteAccountWithProfile,
                                onClearAccountSession = clearAccountSessionData,
                                onMoveAccount = { id, delta -> repository.moveAccount(id, delta) },
                            )
                        }

                        BottomTab.ASK_ALL -> {
                            AskAllScreen(
                                promptText = askAllPrompt,
                                onPromptChange = { askAllPrompt = it },
                                accounts = snapshot.accounts,
                                proxies = snapshot.proxies,
                                proxyPools = snapshot.proxyPools,
                                savedPrompts = snapshot.prompts,
                                broadcastHistory = snapshot.broadcastHistory,
                                openedBatchIds = openedBatchIds,
                                onMarkBatchOpened = { id -> openedBatchIds = openedBatchIds + id },
                                onResetBatch = { openedBatchIds = emptySet() },
                                onRecordBroadcast = { prompt, targetNames ->
                                    repository.addBroadcastHistory(
                                        BroadcastHistoryItem(
                                            prompt = prompt,
                                            targetNames = targetNames,
                                        )
                                    )
                                },
                                onDeleteBroadcastHistory = { repository.deleteBroadcastHistory(it) },
                                onSavePrompt = { repository.addPrompt(it) },
                                onUpdatePrompt = { repository.updatePrompt(it) },
                                onDeletePrompt = { repository.deletePrompt(it) },
                                onOpenAccountWithPrompt = openAccountFromBatch,
                            )
                        }

                        BottomTab.PROXIES -> {
                            ProxiesScreen(
                                proxies = snapshot.proxies,
                                proxyPools = snapshot.proxyPools,
                                soundAndHapticsEnabled = settings.soundAndHapticsEnabled,
                                onAddProxy = { repository.addProxy(it) },
                                onAddProxiesBulk = { repository.addProxies(it) },
                                onUpdateProxy = { repository.updateProxy(it) },
                                onDeleteProxy = { repository.deleteProxy(it) },
                                onAddPool = { repository.addProxyPool(it) },
                                onUpdatePool = { repository.updateProxyPool(it) },
                                onDeletePool = { repository.deleteProxyPool(it) },
                                onProxyTestCompleted = { proxyId, ip, latency, country, isp ->
                                    repository.updateProxyTestResult(proxyId, ip, latency, country, isp)
                                },
                            )
                        }

                        BottomTab.SETTINGS -> {
                            SettingsScreen(
                                proxyManager = proxyManager,
                                settings = settings,
                                isEncryptedStorage = repository.isUsingEncryptedStorage,
                                onUpdateSettings = { transform -> repository.updateSettings(debounced = false, transform = transform) },
                                onUpdateSettingsDebounced = { transform -> repository.updateSettings(debounced = true, transform = transform) },
                                onExportRedactedJson = { repository.exportRedactedJson() },
                                onExportFullSnapshotJson = { repository.exportFullSnapshotJson() },
                                onExportProxiesOnlyJson = { repository.exportProxiesOnlyJson() },
                                onExportPromptsOnlyJson = { repository.exportPromptsOnlyJson() },
                                onImportSnapshotJson = { raw ->
                                    repository.importSnapshotJson(raw).map { Unit }
                                },
                            )
                        }
                    }
                }
            }
        }
    }

    if (showQuickCreateAccountDialog) {
        AccountEditorDialog(
            initialAccount = null,
            initialProvider = quickCreateProvider,
            existingAccounts = snapshot.accounts,
            proxies = snapshot.proxies,
            proxyPools = snapshot.proxyPools,
            onDismiss = {
                showQuickCreateAccountDialog = false
                quickCreateProvider = null
            },
            onSave = { created, openNow ->
                repository.addAccount(created)
                showQuickCreateAccountDialog = false
                quickCreateProvider = null
                if (openNow) {
                    openAccount(created)
                }
            },
        )
    }
}
