package com.aihub.proxyapp.ui.screens

import android.content.Intent
import android.net.Uri
import android.webkit.WebView
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Autorenew
import androidx.compose.material.icons.rounded.BookmarkAdd
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DesktopWindows
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FormatSize
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PostAdd
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.aihub.proxyapp.model.AiAccount
import com.aihub.proxyapp.model.NoteItem
import com.aihub.proxyapp.model.ProxyConfig
import com.aihub.proxyapp.model.ProxyPool
import com.aihub.proxyapp.model.SavedPrompt
import com.aihub.proxyapp.model.WebViewRenderMode
import com.aihub.proxyapp.proxy.ProxyManager
import com.aihub.proxyapp.proxy.SessionRotator
import com.aihub.proxyapp.ui.FeedbackHelper
import com.aihub.proxyapp.ui.components.IsolatedWebView
import com.aihub.proxyapp.ui.components.ProviderBadge
import com.aihub.proxyapp.ui.theme.AmberWarningBg
import com.aihub.proxyapp.ui.theme.AmberWarningText
import com.aihub.proxyapp.ui.theme.EmeraldSoft
import com.aihub.proxyapp.ui.theme.EmeraldStatus
import com.aihub.proxyapp.ui.theme.ErrorRed
import com.aihub.proxyapp.ui.theme.ErrorRedSoft
import com.aihub.proxyapp.ui.webview.PromptInjector
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WebViewWorkspaceScreen(
    account: AiAccount,
    allAccounts: List<AiAccount>,
    proxies: List<ProxyConfig>,
    proxyPools: List<ProxyPool>,
    savedPrompts: List<SavedPrompt>,
    pendingPrompt: String?,
    nextBatchAccount: AiAccount?,
    textZoom: Int,
    renderMode: WebViewRenderMode,
    soundAndHapticsEnabled: Boolean,
    proxyManager: ProxyManager,
    onSwitchAccount: (AiAccount) -> Unit,
    onNextBatchAccount: (AiAccount) -> Unit,
    onDismissPendingPrompt: () -> Unit,
    onToggleDesktopMode: (AiAccount) -> Unit,
    onRotateProxy: (ProxyConfig) -> Unit,
    onTextZoomChange: (Int) -> Unit,
    onSaveNote: (NoteItem) -> Unit,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val proxyById = remember(proxies) { proxies.associateBy { it.id } }
    val poolById = remember(proxyPools) { proxyPools.associateBy { it.id } }

    val boundPool = account.proxyPoolId?.let { poolById[it] }
    val boundProxy = if (boundPool == null) account.proxyId?.let { proxyById[it] } else null
    val resolvedPoolNodes = remember(boundPool, proxyById) {
        boundPool?.proxyIds?.mapNotNull { proxyById[it] }.orEmpty()
    }

    var proxyReady by remember(account.id, boundProxy, boundPool, resolvedPoolNodes) { mutableStateOf(false) }
    var proxyStatusText by remember(account.id, boundProxy, boundPool) {
        mutableStateOf(
            when {
                boundPool != null -> "Connecting to ${boundPool.name}..."
                boundProxy != null -> "Connecting to ${boundProxy.name}..."
                else -> "Direct"
            }
        )
    }
    var proxyError by remember(account.id, boundProxy, boundPool) { mutableStateOf<String?>(null) }
    var reloadToken by remember(account.id) { mutableIntStateOf(0) }
    var activeWebView by remember(account.id) { mutableStateOf<WebView?>(null) }
    var currentUrl by remember(account.id) { mutableStateOf(account.resolvedUrl) }
    var canGoBack by remember(account.id) { mutableStateOf(false) }
    var canGoForward by remember(account.id) { mutableStateOf(false) }

    var showAccountSwitcher by remember { mutableStateOf(false) }
    var showOverflowMenu by remember { mutableStateOf(false) }
    var showZoomDialog by remember { mutableStateOf(false) }
    var showTemplatePicker by remember { mutableStateOf(false) }
    var noteDialogInitialContent by remember { mutableStateOf<String?>(null) }
    var bannerMessage by remember { mutableStateOf<String?>(null) }
    var isCrashNotice by remember { mutableStateOf(false) }

    LaunchedEffect(account.id, boundProxy, boundPool, resolvedPoolNodes) {
        proxyReady = false
        proxyError = null
        val result = when {
            boundPool != null && resolvedPoolNodes.isNotEmpty() ->
                proxyManager.applyProxyPool(boundPool, resolvedPoolNodes, account.id)
            boundProxy != null ->
                proxyManager.applyProxy(boundProxy)
            else ->
                proxyManager.applyProxy(null)
        }
        result.fold(
            onSuccess = { status ->
                proxyStatusText = status
                proxyReady = true
            },
            onFailure = { err ->
                proxyStatusText = "Proxy failed"
                proxyError = err.message ?: "Unable to connect through proxy"
                proxyReady = true
            },
        )
    }

    BackHandler {
        val webView = activeWebView
        if (webView != null && webView.canGoBack()) {
            webView.goBack()
        } else {
            onBack()
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.surface)
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
    ) {
        // Compact Top Bar
        Surface(
            color = MaterialTheme.colorScheme.surface,
            modifier = Modifier
                .fillMaxWidth()
                .zIndex(2f),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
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

                // Tappable Account Switcher
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showAccountSwitcher = true }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    ProviderBadge(provider = account.provider, size = 32.dp)
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = account.label,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false),
                            )
                            Icon(
                                imageVector = Icons.Rounded.ExpandMore,
                                contentDescription = "Switch account",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                        Text(
                            text = proxyStatusText,
                            style = MaterialTheme.typography.labelMedium,
                            color = when {
                                proxyError != null -> ErrorRed
                                boundProxy != null || boundPool != null -> EmeraldStatus
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                if (boundProxy != null && SessionRotator.canRotate(boundProxy)) {
                    IconButton(
                        onClick = {
                            val rotated = SessionRotator.rotateSession(boundProxy)
                            onRotateProxy(rotated)
                            bannerMessage = "Rotated IP session for ${rotated.name}."
                            isCrashNotice = false
                            reloadToken++
                            FeedbackHelper.triggerSuccess(context, soundAndHapticsEnabled)
                        },
                        modifier = Modifier.size(42.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Autorenew,
                            contentDescription = "Rotate IP session",
                            tint = EmeraldStatus,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                IconButton(
                    onClick = { reloadToken++ },
                    enabled = proxyReady,
                    modifier = Modifier.size(42.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Reload page",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                }

                Box {
                    IconButton(
                        onClick = { showOverflowMenu = true },
                        modifier = Modifier.size(42.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.MoreVert,
                            contentDescription = "Page tools",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }

                    DropdownMenu(
                        expanded = showOverflowMenu,
                        onDismissRequest = { showOverflowMenu = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("Back") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null) },
                            enabled = canGoBack,
                            onClick = {
                                showOverflowMenu = false
                                activeWebView?.goBack()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Forward") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null) },
                            enabled = canGoForward,
                            onClick = {
                                showOverflowMenu = false
                                activeWebView?.goForward()
                            },
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Desktop site") },
                            leadingIcon = { Icon(Icons.Rounded.DesktopWindows, contentDescription = null) },
                            trailingIcon = if (account.desktopMode) {
                                { Icon(Icons.Rounded.Check, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                            } else {
                                null
                            },
                            onClick = {
                                showOverflowMenu = false
                                onToggleDesktopMode(account)
                            },
                        )
                        if (savedPrompts.isNotEmpty()) {
                            DropdownMenuItem(
                                text = { Text("Insert template") },
                                leadingIcon = { Icon(Icons.Rounded.PostAdd, contentDescription = null) },
                                onClick = {
                                    showOverflowMenu = false
                                    showTemplatePicker = true
                                },
                            )
                        }
                        DropdownMenuItem(
                            text = { Text("Clip selection to Notes") },
                            leadingIcon = { Icon(Icons.Rounded.ContentCut, contentDescription = null) },
                            onClick = {
                                showOverflowMenu = false
                                val view = activeWebView
                                if (view != null) {
                                    PromptInjector.readSelection(view) { selected ->
                                        noteDialogInitialContent = if (selected.isNotBlank()) {
                                            "$selected\n\nSource: $currentUrl"
                                        } else {
                                            "URL: $currentUrl\n\n"
                                        }
                                    }
                                } else {
                                    noteDialogInitialContent = "URL: $currentUrl\n\n"
                                }
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Save note") },
                            leadingIcon = { Icon(Icons.Rounded.BookmarkAdd, contentDescription = null) },
                            onClick = {
                                showOverflowMenu = false
                                noteDialogInitialContent = "URL: $currentUrl\n\n"
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Text zoom ($textZoom%)") },
                            leadingIcon = { Icon(Icons.Rounded.FormatSize, contentDescription = null) },
                            onClick = {
                                showOverflowMenu = false
                                showZoomDialog = true
                            },
                        )
                        HorizontalDivider()
                        DropdownMenuItem(
                            text = { Text("Copy URL") },
                            leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                            onClick = {
                                showOverflowMenu = false
                                clipboard.setText(AnnotatedString(currentUrl))
                                bannerMessage = "URL copied."
                                isCrashNotice = false
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Open in browser") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.OpenInNew, contentDescription = null) },
                            onClick = {
                                showOverflowMenu = false
                                runCatching {
                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(currentUrl)))
                                }
                            },
                        )
                    }
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outline)

        // Ask-all broadcast prompt bar (one-tap inject + step to next AI)
        if (!pendingPrompt.isNullOrBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .zIndex(2f),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = pendingPrompt,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(
                        onClick = {
                            val view = activeWebView
                            if (view != null) {
                                PromptInjector.injectPrompt(view, pendingPrompt, autoSubmit = false) { injected ->
                                    if (injected) {
                                        bannerMessage = "Prompt inserted."
                                        isCrashNotice = false
                                        FeedbackHelper.triggerTap(context, soundAndHapticsEnabled)
                                    } else {
                                        clipboard.setText(AnnotatedString(pendingPrompt))
                                        bannerMessage = "Input field not ready. Prompt copied to clipboard."
                                        isCrashNotice = false
                                    }
                                }
                            }
                        },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                    ) {
                        Text("Insert")
                    }
                    if (nextBatchAccount != null) {
                        TextButton(
                            onClick = { onNextBatchAccount(nextBatchAccount) },
                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                        ) {
                            Text("Next: ${nextBatchAccount.label}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    IconButton(
                        onClick = onDismissPendingPrompt,
                        modifier = Modifier.size(30.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Hide prompt bar",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        if (proxyError != null) {
            Surface(
                color = ErrorRedSoft,
                modifier = Modifier
                    .fillMaxWidth()
                    .zIndex(2f),
            ) {
                Text(
                    text = proxyError!!,
                    style = MaterialTheme.typography.bodySmall,
                    color = ErrorRed,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                )
            }
        }

        if (bannerMessage != null) {
            Surface(
                color = if (isCrashNotice) AmberWarningBg else EmeraldSoft,
                modifier = Modifier
                    .fillMaxWidth()
                    .zIndex(2f),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = bannerMessage!!,
                        style = MaterialTheme.typography.labelMedium,
                        color = if (isCrashNotice) AmberWarningText else EmeraldStatus,
                        modifier = Modifier.weight(1f),
                    )
                    IconButton(
                        onClick = { bannerMessage = null },
                        modifier = Modifier.size(32.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Dismiss message",
                            tint = if (isCrashNotice) AmberWarningText else EmeraldStatus,
                            modifier = Modifier.size(16.dp),
                        )
                    }
                }
            }
        }

        if (!proxyReady) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(32.dp),
                    )
                    Text(
                        text = proxyStatusText,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
            ) {
                IsolatedWebView(
                    account = account,
                    reloadToken = reloadToken,
                    textZoom = textZoom,
                    renderMode = renderMode,
                    desktopMode = account.desktopMode,
                    proxyAddress = proxyManager.currentHttpProxyAddress(),
                    useWarmPool = true,
                    onWebViewReady = { activeWebView = it },
                    onUrlChanged = { currentUrl = it },
                    onNavigationStateChanged = { back, forward ->
                        canGoBack = back
                        canGoForward = forward
                    },
                    onDownloadStatus = { msg ->
                        bannerMessage = msg
                        isCrashNotice = false
                    },
                    onRendererCrashed = {
                        bannerMessage = "Page restarted after an unexpected error."
                        isCrashNotice = true
                    },
                )
            }
        }
    }

    if (showAccountSwitcher) {
        ModalBottomSheet(
            onDismissRequest = { showAccountSwitcher = false },
            containerColor = MaterialTheme.colorScheme.surface,
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Text(
                    text = "Switch account",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    items(allAccounts, key = { it.id }) { candidate ->
                        val isCurrent = candidate.id == account.id
                        val routeLabel = resolveAccountProxyLabel(candidate, proxyById, poolById)
                        Surface(
                            onClick = {
                                showAccountSwitcher = false
                                if (!isCurrent) {
                                    FeedbackHelper.triggerTap(context, soundAndHapticsEnabled)
                                    onSwitchAccount(candidate)
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isCurrent) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                ProviderBadge(provider = candidate.provider, size = 34.dp)
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    Text(
                                        text = candidate.label,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = if (candidate.hasAnyProxyBinding) routeLabel else candidate.category.displayName,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = if (candidate.hasAnyProxyBinding) EmeraldStatus else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                                if (isCurrent) {
                                    Text(
                                        text = "Active",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                            }
                        }
                    }
                    item { Spacer(modifier = Modifier.height(24.dp)) }
                }
            }
        }
    }

    if (showTemplatePicker) {
        AlertDialog(
            onDismissRequest = { showTemplatePicker = false },
            title = { Text("Insert template") },
            text = {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    items(savedPrompts, key = { it.id }) { tmpl ->
                        Surface(
                            onClick = {
                                showTemplatePicker = false
                                val view = activeWebView
                                if (view != null) {
                                    PromptInjector.injectPrompt(view, tmpl.content, autoSubmit = false) { ok ->
                                        if (ok) {
                                            bannerMessage = "Inserted \"${tmpl.title}\"."
                                        } else {
                                            clipboard.setText(AnnotatedString(tmpl.content))
                                            bannerMessage = "Copied \"${tmpl.title}\" to clipboard."
                                        }
                                        isCrashNotice = false
                                    }
                                }
                            },
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(2.dp),
                            ) {
                                Text(
                                    text = tmpl.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = tmpl.content,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showTemplatePicker = false }) { Text("Close") }
            },
        )
    }

    if (showZoomDialog) {
        AlertDialog(
            onDismissRequest = { showZoomDialog = false },
            title = { Text("Text zoom ($textZoom%)") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Slider(
                        value = textZoom.toFloat(),
                        onValueChange = { onTextZoomChange((it / 5f).roundToInt() * 5) },
                        valueRange = 80f..140f,
                        steps = 11,
                        colors = SliderDefaults.colors(
                            thumbColor = MaterialTheme.colorScheme.primary,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = MaterialTheme.colorScheme.surfaceVariant,
                        ),
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text("80%", style = MaterialTheme.typography.labelMedium)
                        TextButton(onClick = { onTextZoomChange(100) }) { Text("Reset") }
                        Text("140%", style = MaterialTheme.typography.labelMedium)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showZoomDialog = false }) { Text("Done") }
            },
        )
    }

    noteDialogInitialContent?.let { initialContent ->
        NoteEditorDialog(
            initialNote = null,
            defaultSourceLabel = account.label,
            initialContent = initialContent,
            onDismiss = { noteDialogInitialContent = null },
            onSave = { note ->
                onSaveNote(note)
                noteDialogInitialContent = null
                bannerMessage = "Saved \"${note.title}\" to Notes."
                isCrashNotice = false
            },
        )
    }
}
