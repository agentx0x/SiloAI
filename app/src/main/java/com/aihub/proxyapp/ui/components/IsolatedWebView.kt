package com.aihub.proxyapp.ui.components

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.MutableContextWrapper
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.aihub.proxyapp.model.AiAccount
import com.aihub.proxyapp.model.WebViewRenderMode
import com.aihub.proxyapp.ui.theme.RoyalBlue
import com.aihub.proxyapp.ui.webview.AndroidDownloadHelper
import com.aihub.proxyapp.ui.webview.LegacyCookieVault
import com.aihub.proxyapp.ui.webview.WarmWebViewPool
import kotlinx.coroutines.launch
import org.json.JSONObject
import java.io.File

private const val DESKTOP_USER_AGENT =
    "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

private const val SCROLL_ACTIVE_INPUT_INTO_VIEW_JS = """
    (function(){
      var el = document.activeElement;
      if (el && (el.tagName === 'TEXTAREA' || el.tagName === 'INPUT' || el.isContentEditable)) {
        try { el.scrollIntoView({ behavior: 'instant', block: 'nearest' }); } catch (_) {}
      }
    })();
"""

private fun detectEmulatedGpuBridge(): Boolean {
    return runCatching {
        File("/dev/fastpipe").exists() ||
            File("/dev/qemu_pipe").exists() ||
            File("/dev/vboxguest").exists() ||
            Build.FINGERPRINT.contains("generic", ignoreCase = true) ||
            Build.FINGERPRINT.contains("emulator", ignoreCase = true) ||
            Build.HARDWARE.contains("ranchu", ignoreCase = true) ||
            Build.HARDWARE.contains("goldfish", ignoreCase = true)
    }.getOrDefault(false)
}

private fun resolveWebViewLayerType(mode: WebViewRenderMode): Int {
    return when (mode) {
        WebViewRenderMode.SOFTWARE -> View.LAYER_TYPE_SOFTWARE
        // LAYER_TYPE_NONE lets Chromium use Android's native GPU hardware compositor directly.
        // LAYER_TYPE_HARDWARE forces an offscreen FBO texture re-upload on every invalidation,
        // causing severe scroll and streaming jank on real devices.
        WebViewRenderMode.HARDWARE -> View.LAYER_TYPE_NONE
        WebViewRenderMode.AUTO -> if (detectEmulatedGpuBridge()) {
            View.LAYER_TYPE_SOFTWARE
        } else {
            View.LAYER_TYPE_NONE
        }
    }
}

private class WebViewSessionHolder {
    var webView: WebView? = null
    var defaultMobileUa: String = ""
    var lastAppliedDesktopMode: Boolean = false
    var lastHandledReloadToken: Int = 0
    var pendingFileCallback: ValueCallback<Array<Uri>>? = null
    var pendingWebPermissionRequest: PermissionRequest? = null
    var imeLayoutListener: View.OnLayoutChangeListener? = null
    var pendingScrollIntoViewRunnable: Runnable? = null
}

private fun applyUserAgent(webView: WebView, desktopMode: Boolean, defaultMobileUa: String) {
    val desired = if (desktopMode) DESKTOP_USER_AGENT else defaultMobileUa
    if (webView.settings.userAgentString != desired) {
        webView.settings.userAgentString = desired
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun IsolatedWebView(
    account: AiAccount,
    reloadToken: Int = 0,
    textZoom: Int = 100,
    renderMode: WebViewRenderMode = WebViewRenderMode.AUTO,
    desktopMode: Boolean = account.desktopMode,
    proxyAddress: Pair<String, Int>? = null,
    useWarmPool: Boolean = true,
    onWebViewReady: (WebView) -> Unit = {},
    onUrlChanged: (String) -> Unit = {},
    onNavigationStateChanged: (canGoBack: Boolean, canGoForward: Boolean) -> Unit = { _, _ -> },
    onDownloadStatus: (String) -> Unit = {},
    onRendererCrashed: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var crashRecoveryKey by remember(account.id) { mutableIntStateOf(0) }
    val targetLayerType = remember(renderMode) { resolveWebViewLayerType(renderMode) }

    key(account.id, crashRecoveryKey) {
        val coroutineScope = rememberCoroutineScope()
        var progress by remember { mutableIntStateOf(0) }
        var isLoading by remember { mutableStateOf(false) }
        var pageError by remember { mutableStateOf<String?>(null) }
        val holder = remember {
            WebViewSessionHolder().apply {
                lastAppliedDesktopMode = desktopMode
                lastHandledReloadToken = reloadToken
            }
        }

        val fileChooserLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.StartActivityForResult()
        ) { result ->
            val callback = holder.pendingFileCallback
            holder.pendingFileCallback = null
            if (callback == null) return@rememberLauncherForActivityResult

            if (result.resultCode == Activity.RESULT_OK) {
                val data = result.data
                val uris = extractUrisFromIntent(data)
                callback.onReceiveValue(uris)
            } else {
                callback.onReceiveValue(null)
            }
        }

        val audioPermissionLauncher = rememberLauncherForActivityResult(
            contract = ActivityResultContracts.RequestPermission()
        ) { granted ->
            val req = holder.pendingWebPermissionRequest
            holder.pendingWebPermissionRequest = null
            if (req != null) {
                if (granted) {
                    val audioResources = req.resources.filter {
                        it == PermissionRequest.RESOURCE_AUDIO_CAPTURE
                    }.toTypedArray()
                    if (audioResources.isNotEmpty()) {
                        req.grant(audioResources)
                    } else {
                        req.deny()
                    }
                } else {
                    req.deny()
                }
            }
        }

        LaunchedEffect(reloadToken) {
            if (reloadToken != holder.lastHandledReloadToken) {
                holder.lastHandledReloadToken = reloadToken
                pageError = null
                holder.webView?.reload()
            }
        }

        LaunchedEffect(desktopMode) {
            val view = holder.webView
            if (view != null && desktopMode != holder.lastAppliedDesktopMode && holder.defaultMobileUa.isNotBlank()) {
                holder.lastAppliedDesktopMode = desktopMode
                applyUserAgent(view, desktopMode, holder.defaultMobileUa)
                view.reload()
            }
        }

        DisposableEffect(account.id, crashRecoveryKey) {
            onDispose {
                holder.pendingFileCallback?.onReceiveValue(null)
                holder.pendingFileCallback = null
                holder.pendingWebPermissionRequest?.deny()
                holder.pendingWebPermissionRequest = null
                val currentView = holder.webView
                holder.webView = null
                val listener = holder.imeLayoutListener
                holder.imeLayoutListener = null
                val scrollRunnable = holder.pendingScrollIntoViewRunnable
                holder.pendingScrollIntoViewRunnable = null
                if (currentView != null) {
                    if (scrollRunnable != null) {
                        currentView.removeCallbacks(scrollRunnable)
                    }
                    if (listener != null) {
                        currentView.removeOnLayoutChangeListener(listener)
                    }
                    if (useWarmPool) {
                        WarmWebViewPool.park(account.id, currentView)
                    } else {
                        runCatching {
                            currentView.stopLoading()
                            currentView.destroy()
                        }
                    }
                }
            }
        }

        val containerModifier = if (targetLayerType == View.LAYER_TYPE_SOFTWARE) {
            modifier
                .fillMaxSize()
                .clipToBounds()
        } else {
            modifier.fillMaxSize()
        }

        Box(modifier = containerModifier) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { context ->
                    val multiProfileSupported = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)

                    val existingWarm = if (useWarmPool) {
                        WarmWebViewPool.take(account.id, context)
                    } else {
                        null
                    }

                    val webView = existingWarm ?: WebView(MutableContextWrapper(context)).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT,
                        )
                        setLayerType(targetLayerType, null)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            runCatching {
                                setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
                            }
                        }

                        var profileCookieManager: CookieManager? = null
                        if (multiProfileSupported) {
                            try {
                                val profile = ProfileStore.getInstance().getOrCreateProfile(account.webViewProfileName)
                                WebViewCompat.setProfile(this, account.webViewProfileName)
                                profileCookieManager = profile.cookieManager
                            } catch (_: Throwable) {
                            }
                        }

                        settings.apply {
                            javaScriptEnabled = true
                            domStorageEnabled = true
                            javaScriptCanOpenWindowsAutomatically = true
                            setSupportMultipleWindows(true)
                            loadWithOverviewMode = true
                            useWideViewPort = true
                            builtInZoomControls = true
                            displayZoomControls = false
                            allowFileAccess = false
                            mediaPlaybackRequiresUserGesture = false
                            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                            val cleanMobileUa = userAgentString.replace("; wv", "")
                            holder.defaultMobileUa = cleanMobileUa
                            userAgentString = if (desktopMode) DESKTOP_USER_AGENT else cleanMobileUa
                            this.textZoom = textZoom.coerceIn(70, 160)
                        }

                        try {
                            val cm = profileCookieManager ?: CookieManager.getInstance()
                            cm.setAcceptCookie(true)
                            cm.setAcceptThirdPartyCookies(this, true)
                        } catch (_: Throwable) {
                        }
                    }

                    if (holder.defaultMobileUa.isBlank()) {
                        holder.defaultMobileUa = WebSettings.getDefaultUserAgent(context).replace("; wv", "")
                    }
                    applyUserAgent(webView, desktopMode, holder.defaultMobileUa)
                    holder.lastAppliedDesktopMode = desktopMode

                    webView.layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    if (webView.layerType != targetLayerType) {
                        webView.setLayerType(targetLayerType, null)
                    }

                    // Keep focused text inputs visible when the soft keyboard shrinks the WebView,
                    // debounced so animated IME insets only trigger one JS scroll at settle time.
                    holder.imeLayoutListener?.let { webView.removeOnLayoutChangeListener(it) }
                    val scrollRunnable = Runnable {
                        val active = holder.webView ?: return@Runnable
                        if (active.hasFocus()) {
                            active.evaluateJavascript(SCROLL_ACTIVE_INPUT_INTO_VIEW_JS, null)
                        }
                    }
                    holder.pendingScrollIntoViewRunnable = scrollRunnable
                    val layoutListener = View.OnLayoutChangeListener { view, _, top, _, bottom, _, oldTop, _, oldBottom ->
                        val oldHeight = oldBottom - oldTop
                        val newHeight = bottom - top
                        if (oldHeight > 0 && newHeight in 1 until oldHeight && view.hasFocus()) {
                            view.removeCallbacks(scrollRunnable)
                            view.postDelayed(scrollRunnable, 120L)
                        }
                    }
                    holder.imeLayoutListener = layoutListener
                    webView.addOnLayoutChangeListener(layoutListener)

                    runCatching { webView.removeJavascriptInterface("AiHubDownloadBridge") }
                    webView.addJavascriptInterface(
                        object {
                            @JavascriptInterface
                            fun onBlobData(dataUri: String, filename: String) {
                                coroutineScope.launch {
                                    val outcome = AndroidDownloadHelper.saveDataUri(
                                        context = context.applicationContext,
                                        dataUri = dataUri,
                                        suggestedName = filename,
                                    )
                                    onDownloadStatus(outcome.message)
                                }
                            }

                            @JavascriptInterface
                            fun onBlobError(msg: String) {
                                onDownloadStatus("Download error: $msg")
                            }
                        },
                        "AiHubDownloadBridge",
                    )

                    webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                        when {
                            url.startsWith("data:", ignoreCase = true) -> {
                                coroutineScope.launch {
                                    val guessed = URLUtil.guessFileName(url, contentDisposition, mimeType)
                                    val outcome = AndroidDownloadHelper.saveDataUri(
                                        context = context.applicationContext,
                                        dataUri = url,
                                        suggestedName = guessed,
                                    )
                                    onDownloadStatus(outcome.message)
                                }
                            }

                            url.startsWith("blob:", ignoreCase = true) -> {
                                val guessed = URLUtil.guessFileName(url, contentDisposition, mimeType)
                                val jsUrl = JSONObject.quote(url)
                                val jsName = JSONObject.quote(guessed)
                                val script = """
                                    (function(){
                                      fetch($jsUrl).then(function(r){ return r.blob(); }).then(function(b){
                                        var fr = new FileReader();
                                        fr.onloadend = function(){ AiHubDownloadBridge.onBlobData(fr.result, $jsName); };
                                        fr.onerror = function(){ AiHubDownloadBridge.onBlobError('Read failed'); };
                                        fr.readAsDataURL(b);
                                      }).catch(function(e){ AiHubDownloadBridge.onBlobError(String(e)); });
                                    })();
                                """.trimIndent()
                                webView.evaluateJavascript(script, null)
                            }

                            url.startsWith("http://", ignoreCase = true) ||
                                url.startsWith("https://", ignoreCase = true) -> {
                                onDownloadStatus("Downloading file...")
                                coroutineScope.launch {
                                    val outcome = AndroidDownloadHelper.downloadHttpUrl(
                                        context = context.applicationContext,
                                        url = url,
                                        userAgent = userAgent,
                                        contentDisposition = contentDisposition,
                                        mimeType = mimeType,
                                        profileName = if (multiProfileSupported) account.webViewProfileName else null,
                                        httpProxy = proxyAddress,
                                    )
                                    onDownloadStatus(outcome.message)
                                }
                            }
                        }
                    }

                    webView.webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(
                            view: WebView?,
                            request: WebResourceRequest?,
                        ): Boolean {
                            val scheme = request?.url?.scheme?.lowercase() ?: return false
                            return scheme != "http" && scheme != "https"
                        }

                        override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                            isLoading = true
                            pageError = null
                            url?.let(onUrlChanged)
                            if (view != null) {
                                onNavigationStateChanged(view.canGoBack(), view.canGoForward())
                            }
                        }

                        override fun onPageFinished(view: WebView?, url: String?) {
                            isLoading = false
                            if (view != null) {
                                onNavigationStateChanged(view.canGoBack(), view.canGoForward())
                            }
                            url?.let {
                                onUrlChanged(it)
                                if (!multiProfileSupported) {
                                    LegacyCookieVault.recordVisitedOrigin(context, account.id, it)
                                }
                            }
                        }

                        override fun onReceivedError(
                            view: WebView?,
                            request: WebResourceRequest?,
                            error: WebResourceError?,
                        ) {
                            if (request?.isForMainFrame == true) {
                                isLoading = false
                                val desc = error?.description?.toString().orEmpty()
                                val code = error?.errorCode ?: -1
                                pageError = "Could not load ${request.url?.host ?: account.resolvedUrl}\n$desc (code $code)"
                            }
                        }

                        override fun onRenderProcessGone(
                            view: WebView?,
                            detail: RenderProcessGoneDetail?,
                        ): Boolean {
                            WarmWebViewPool.discard(account.id)
                            holder.webView = null
                            onRendererCrashed()
                            crashRecoveryKey++
                            return true
                        }
                    }

                    webView.webChromeClient = object : WebChromeClient() {
                        override fun onProgressChanged(view: WebView?, newProgress: Int) {
                            progress = newProgress
                            isLoading = newProgress < 100
                        }

                        // Handle OAuth / SSO popups inside the same isolated WebView
                        override fun onCreateWindow(
                            view: WebView?,
                            isDialog: Boolean,
                            isUserGesture: Boolean,
                            resultMsg: Message?,
                        ): Boolean {
                            val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                            val tempWebView = WebView(context).apply {
                                webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(
                                        popupView: WebView?,
                                        request: WebResourceRequest?,
                                    ): Boolean {
                                        val targetUrl = request?.url?.toString()
                                        if (!targetUrl.isNullOrBlank() &&
                                            (targetUrl.startsWith("http://") || targetUrl.startsWith("https://"))
                                        ) {
                                            view?.loadUrl(targetUrl)
                                        }
                                        runCatching { popupView?.destroy() }
                                        return true
                                    }
                                }
                            }
                            transport.webView = tempWebView
                            resultMsg.sendToTarget()
                            return true
                        }

                        // Handle microphone requests for voice chat (ChatGPT / Gemini / Grok Voice)
                        override fun onPermissionRequest(request: PermissionRequest?) {
                            if (request == null) return
                            val wantsAudio = request.resources.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)
                            if (!wantsAudio) {
                                request.deny()
                                return
                            }
                            val hasAudio = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.RECORD_AUDIO,
                            ) == PackageManager.PERMISSION_GRANTED

                            if (hasAudio) {
                                request.grant(arrayOf(PermissionRequest.RESOURCE_AUDIO_CAPTURE))
                            } else {
                                holder.pendingWebPermissionRequest?.deny()
                                holder.pendingWebPermissionRequest = request
                                audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                            }
                        }

                        override fun onShowFileChooser(
                            webView: WebView?,
                            filePathCallback: ValueCallback<Array<Uri>>?,
                            fileChooserParams: FileChooserParams?,
                        ): Boolean {
                            if (filePathCallback == null) return false
                            holder.pendingFileCallback?.onReceiveValue(null)
                            holder.pendingFileCallback = filePathCallback

                            val intent = try {
                                fileChooserParams?.createIntent()?.apply {
                                    if (fileChooserParams.mode == FileChooserParams.MODE_OPEN_MULTIPLE) {
                                        putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                                    }
                                } ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                                    addCategory(Intent.CATEGORY_OPENABLE)
                                    type = "*/*"
                                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                                }
                            } catch (_: Throwable) {
                                Intent(Intent.ACTION_GET_CONTENT).apply {
                                    addCategory(Intent.CATEGORY_OPENABLE)
                                    type = "*/*"
                                    putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                                }
                            }

                            return try {
                                fileChooserLauncher.launch(intent)
                                true
                            } catch (_: Throwable) {
                                holder.pendingFileCallback?.onReceiveValue(null)
                                holder.pendingFileCallback = null
                                false
                            }
                        }
                    }

                    holder.webView = webView
                    onWebViewReady(webView)
                    val loadInitial: () -> Unit = {
                        if (existingWarm == null || webView.url.isNullOrBlank()) {
                            isLoading = true
                            webView.loadUrl(account.resolvedUrl)
                        } else {
                            isLoading = false
                            webView.url?.let(onUrlChanged)
                            onNavigationStateChanged(webView.canGoBack(), webView.canGoForward())
                        }
                    }

                    if (!multiProfileSupported) {
                        LegacyCookieVault.switchAccount(context, account.id, account.resolvedUrl) {
                            webView.post { loadInitial() }
                        }
                    } else {
                        loadInitial()
                    }
                    webView
                },
                update = { view ->
                    val clamped = textZoom.coerceIn(70, 160)
                    if (view.settings.textZoom != clamped) {
                        view.settings.textZoom = clamped
                    }
                    if (view.layerType != targetLayerType) {
                        view.setLayerType(targetLayerType, null)
                    }
                },
            )

            WebViewProgressBar(
                isLoadingProvider = { isLoading },
                progressProvider = { progress },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .align(Alignment.TopCenter),
            )

            pageError?.let { errText ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.background.copy(alpha = 0.96f))
                        .padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            Text(
                                text = "Page failed to load",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = errText,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(
                                onClick = {
                                    pageError = null
                                    isLoading = true
                                    holder.webView?.loadUrl(account.resolvedUrl)
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = RoyalBlue),
                                shape = RoundedCornerShape(12.dp),
                            ) {
                                Text("Retry")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun WebViewProgressBar(
    isLoadingProvider: () -> Boolean,
    progressProvider: () -> Int,
    modifier: Modifier = Modifier,
) {
    val isLoading = isLoadingProvider()
    val progress = progressProvider()
    if (isLoading && progress in 1..99) {
        LinearProgressIndicator(
            progress = { progress / 100f },
            modifier = modifier,
            color = RoyalBlue,
            trackColor = MaterialTheme.colorScheme.surfaceVariant,
        )
    }
}

private fun extractUrisFromIntent(data: Intent?): Array<Uri>? {
    if (data == null) return null
    val clipData = data.clipData
    if (clipData != null && clipData.itemCount > 0) {
        val list = mutableListOf<Uri>()
        for (i in 0 until clipData.itemCount) {
            clipData.getItemAt(i).uri?.let { list.add(it) }
        }
        return if (list.isNotEmpty()) list.toTypedArray() else null
    }
    return data.data?.let { arrayOf(it) }
}
