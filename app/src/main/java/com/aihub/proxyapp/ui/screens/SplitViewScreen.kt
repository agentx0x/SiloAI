package com.aihub.proxyapp.ui.screens

import android.content.res.Configuration
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AspectRatio
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.VerticalDivider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.aihub.proxyapp.model.AiAccount
import com.aihub.proxyapp.model.NoteItem
import com.aihub.proxyapp.model.ProxyConfig
import com.aihub.proxyapp.model.ProxyPool
import com.aihub.proxyapp.model.WebViewRenderMode
import com.aihub.proxyapp.proxy.ProxyManager
import com.aihub.proxyapp.ui.components.IsolatedWebView
import com.aihub.proxyapp.ui.theme.AmberWarningBg
import com.aihub.proxyapp.ui.theme.AmberWarningText
import com.aihub.proxyapp.ui.theme.EmeraldSoft
import com.aihub.proxyapp.ui.theme.EmeraldStatus
import com.aihub.proxyapp.ui.webview.PromptInjector

@Composable
fun SplitViewScreen(
    accounts: List<AiAccount>,
    proxies: List<ProxyConfig>,
    proxyPools: List<ProxyPool>,
    textZoom: Int,
    renderMode: WebViewRenderMode,
    proxyManager: ProxyManager,
    onSaveNote: (NoteItem) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }

    val clipboard = LocalClipboardManager.current
    val configuration = LocalConfiguration.current
    val isSideBySide = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE ||
        configuration.screenWidthDp >= 600

    val proxyById = remember(proxies) { proxies.associateBy { it.id } }
    val poolById = remember(proxyPools) { proxyPools.associateBy { it.id } }

    var topAccountId by remember(accounts) { mutableStateOf(accounts.firstOrNull()?.id) }
    var bottomAccountId by remember(accounts) {
        mutableStateOf(accounts.getOrNull(1)?.id ?: accounts.firstOrNull()?.id)
    }

    val topAccount = accounts.firstOrNull { it.id == topAccountId } ?: accounts.firstOrNull()
    val bottomAccount = accounts.firstOrNull { it.id == bottomAccountId }
        ?: accounts.getOrNull(1)
        ?: accounts.firstOrNull()

    fun resolveNodes(account: AiAccount?): List<ProxyConfig> {
        if (account == null) return emptyList()
        val pool = account.proxyPoolId?.let { poolById[it] }
        if (pool != null) {
            return pool.proxyIds.mapNotNull { proxyById[it] }
        }
        val single = account.proxyId?.let { proxyById[it] }
        return if (single != null) listOf(single) else emptyList()
    }

    val topNodes = remember(topAccount, proxyById, poolById) { resolveNodes(topAccount) }
    val bottomNodes = remember(bottomAccount, proxyById, poolById) { resolveNodes(bottomAccount) }
    val topRouteLabel = topAccount?.let { resolveAccountProxyLabel(it, proxyById, poolById) } ?: "Direct"
    val bottomRouteLabel = bottomAccount?.let { resolveAccountProxyLabel(it, proxyById, poolById) } ?: "Direct"

    var proxyReady by remember(topAccount?.id, bottomAccount?.id, topNodes, bottomNodes) { mutableStateOf(false) }
    var proxyStatusText by remember(topAccount?.id, bottomAccount?.id, topNodes, bottomNodes) {
        mutableStateOf("Connecting...")
    }
    var isSharedFallback by remember(topAccount?.id, bottomAccount?.id, topNodes, bottomNodes) {
        mutableStateOf(false)
    }
    var topReloadToken by remember { mutableIntStateOf(0) }
    var bottomReloadToken by remember { mutableIntStateOf(0) }
    var topWebView by remember { mutableStateOf<WebView?>(null) }
    var bottomWebView by remember { mutableStateOf<WebView?>(null) }
    var splitRatio by remember { mutableFloatStateOf(0.5f) }
    var dualPrompt by remember { mutableStateOf("") }
    var showSaveComparisonDialog by remember { mutableStateOf(false) }
    var savedBanner by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(topAccount?.id, bottomAccount?.id, topNodes, bottomNodes) {
        proxyReady = false
        isSharedFallback = false
        if (topAccount == null || bottomAccount == null) {
            proxyStatusText = "Direct"
            proxyReady = true
            return@LaunchedEffect
        }
        val result = proxyManager.applySplitRoutes(
            topAccount = topAccount,
            topNodes = topNodes,
            topLabel = topRouteLabel,
            bottomAccount = bottomAccount,
            bottomNodes = bottomNodes,
            bottomLabel = bottomRouteLabel,
        )
        result.fold(
            onSuccess = { splitResult ->
                proxyStatusText = splitResult.statusText
                isSharedFallback = splitResult.isSharedFallback
                proxyReady = true
            },
            onFailure = { err ->
                proxyStatusText = err.message ?: "Proxy error"
                proxyReady = true
            },
        )
    }

    val sendToBothPanes: () -> Unit = {
        val text = dualPrompt.trim()
        if (text.isNotBlank()) {
            clipboard.setText(AnnotatedString(text))
            topWebView?.let { PromptInjector.injectPrompt(it, text, autoSubmit = true) {} }
            bottomWebView?.let { PromptInjector.injectPrompt(it, text, autoSubmit = true) {} }
            dualPrompt = ""
            savedBanner = "Sent prompt to both panes (also copied to clipboard)."
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
    ) {
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .zIndex(2f)
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            IconButton(onClick = onBack, modifier = Modifier.size(44.dp)) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onSurface,
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Split view",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = proxyStatusText,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (topNodes.isNotEmpty() || bottomNodes.isNotEmpty()) {
                        EmeraldStatus
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            IconButton(
                onClick = {
                    splitRatio = when (splitRatio) {
                        0.5f -> 0.65f
                        0.65f -> 0.35f
                        else -> 0.5f
                    }
                },
                modifier = Modifier.size(42.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.AspectRatio,
                    contentDescription = "Change split ratio",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(onClick = { showSaveComparisonDialog = true }, modifier = Modifier.size(42.dp)) {
                Icon(
                    imageVector = Icons.Rounded.BookmarkAdd,
                    contentDescription = "Save comparison note",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            IconButton(
                onClick = {
                    topReloadToken++
                    bottomReloadToken++
                },
                enabled = proxyReady,
                modifier = Modifier.size(42.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Reload both panes",
                    tint = MaterialTheme.colorScheme.primary,
                )
            }
        }

        if (savedBanner != null) {
            Surface(color = EmeraldSoft, modifier = Modifier.fillMaxWidth().zIndex(2f)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = savedBanner!!,
                        style = MaterialTheme.typography.labelMedium,
                        color = EmeraldStatus,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(onClick = { savedBanner = null }, modifier = Modifier.size(30.dp)) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Dismiss message",
                            tint = EmeraldStatus,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        if (isSharedFallback && topAccount != null) {
            Surface(
                color = AmberWarningBg,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .zIndex(2f)
                    .padding(horizontal = 10.dp, vertical = 4.dp),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = AmberWarningText,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = "Both panes use the same domain, so they share $topRouteLabel.",
                        style = MaterialTheme.typography.bodySmall,
                        color = AmberWarningText,
                    )
                }
            }
        }

        if (accounts.isEmpty() || topAccount == null || bottomAccount == null) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    text = "Add at least one account to compare two AIs side by side.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        } else if (!proxyReady) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
            }
        } else {
            val activeProxyAddr = proxyManager.currentHttpProxyAddress()
            if (isSideBySide) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(splitRatio),
                    ) {
                        PaneAccountSelectorRow(
                            paneLabel = "Left",
                            accounts = accounts,
                            selectedId = topAccount.id,
                            onSelect = { topAccountId = it },
                        )
                        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                            key(topAccount.id) {
                                IsolatedWebView(
                                    account = topAccount,
                                    reloadToken = topReloadToken,
                                    textZoom = textZoom,
                                    renderMode = renderMode,
                                    proxyAddress = activeProxyAddr,
                                    useWarmPool = false,
                                    onWebViewReady = { topWebView = it },
                                )
                            }
                        }
                    }

                    VerticalDivider(thickness = 2.dp, color = MaterialTheme.colorScheme.outline)

                    Column(
                        modifier = Modifier
                            .fillMaxHeight()
                            .weight(1f - splitRatio),
                    ) {
                        PaneAccountSelectorRow(
                            paneLabel = "Right",
                            accounts = accounts,
                            selectedId = bottomAccount.id,
                            onSelect = { bottomAccountId = it },
                        )
                        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                            key(bottomAccount.id) {
                                IsolatedWebView(
                                    account = bottomAccount,
                                    reloadToken = bottomReloadToken,
                                    textZoom = textZoom,
                                    renderMode = renderMode,
                                    proxyAddress = activeProxyAddr,
                                    useWarmPool = false,
                                    onWebViewReady = { bottomWebView = it },
                                )
                            }
                        }
                    }
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(splitRatio),
                    ) {
                        PaneAccountSelectorRow(
                            paneLabel = "Top",
                            accounts = accounts,
                            selectedId = topAccount.id,
                            onSelect = { topAccountId = it },
                        )
                        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                            key(topAccount.id) {
                                IsolatedWebView(
                                    account = topAccount,
                                    reloadToken = topReloadToken,
                                    textZoom = textZoom,
                                    renderMode = renderMode,
                                    proxyAddress = activeProxyAddr,
                                    useWarmPool = false,
                                    onWebViewReady = { topWebView = it },
                                )
                            }
                        }
                    }

                    HorizontalDivider(thickness = 2.dp, color = MaterialTheme.colorScheme.outline)

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f - splitRatio),
                    ) {
                        PaneAccountSelectorRow(
                            paneLabel = "Bottom",
                            accounts = accounts,
                            selectedId = bottomAccount.id,
                            onSelect = { bottomAccountId = it },
                        )
                        Box(modifier = Modifier.fillMaxWidth().weight(1f)) {
                            key(bottomAccount.id) {
                                IsolatedWebView(
                                    account = bottomAccount,
                                    reloadToken = bottomReloadToken,
                                    textZoom = textZoom,
                                    renderMode = renderMode,
                                    proxyAddress = activeProxyAddr,
                                    useWarmPool = false,
                                    onWebViewReady = { bottomWebView = it },
                                )
                            }
                        }
                    }
                }
            }

            // Shared Dual-Send Prompt Bar
            HorizontalDivider(color = MaterialTheme.colorScheme.outline)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                OutlinedTextField(
                    value = dualPrompt,
                    onValueChange = { dualPrompt = it },
                    placeholder = { Text("Send prompt to both AIs") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.background,
                        unfocusedContainerColor = MaterialTheme.colorScheme.background,
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { sendToBothPanes() }),
                    trailingIcon = {
                        IconButton(onClick = sendToBothPanes, enabled = dualPrompt.isNotBlank()) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.Send,
                                contentDescription = "Send to both AIs",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }

    if (showSaveComparisonDialog && topAccount != null && bottomAccount != null) {
        NoteEditorDialog(
            initialNote = null,
            defaultSourceLabel = "${topAccount.label} vs ${bottomAccount.label}",
            initialContent = "## ${topAccount.label}\n\n\n## ${bottomAccount.label}\n\n\n## Takeaways\n",
            onDismiss = { showSaveComparisonDialog = false },
            onSave = { note ->
                onSaveNote(note)
                showSaveComparisonDialog = false
                savedBanner = "Saved \"${note.title}\" to Notes."
            },
        )
    }
}

@Composable
private fun PaneAccountSelectorRow(
    paneLabel: String,
    accounts: List<AiAccount>,
    selectedId: String,
    onSelect: (String) -> Unit,
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier
            .fillMaxWidth()
            .zIndex(2f),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 10.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                text = paneLabel,
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            accounts.forEach { account ->
                FilterChip(
                    selected = account.id == selectedId,
                    onClick = { onSelect(account.id) },
                    label = {
                        Text(
                            text = account.label,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                )
            }
        }
    }
}
