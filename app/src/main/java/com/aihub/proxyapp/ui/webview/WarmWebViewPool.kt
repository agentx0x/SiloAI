package com.aihub.proxyapp.ui.webview

import android.app.ActivityManager
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.MutableContextWrapper
import android.content.res.Configuration
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.ViewGroup
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebView
import android.webkit.WebViewClient

object WarmWebViewPool : ComponentCallbacks2 {

    private const val MAX_PARKED = 2
    private const val IDLE_TIMEOUT_MS = 120_000L

    private data class Entry(
        val webView: WebView,
        val expiresAtMs: Long,
    )

    private val parked = LinkedHashMap<String, Entry>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val expireRunnable = Runnable { trim(MAX_PARKED) }

    @Volatile
    private var registeredAppContext: Context? = null

    private val parkedClient = object : WebViewClient() {
        override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
            if (view != null) {
                discardView(view)
            }
            return true
        }
    }

    private fun canRetain(context: Context): Boolean {
        val app = context.applicationContext
        if (registeredAppContext == null) {
            registeredAppContext = app
            app.registerComponentCallbacks(this)
        }
        val am = app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return true
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        return !am.isLowRamDevice && !memInfo.lowMemory
    }

    fun isParked(accountId: String): Boolean = parked.containsKey(accountId)

    fun take(accountId: String, activityContext: Context): WebView? {
        trim(MAX_PARKED)
        val entry = parked.remove(accountId) ?: return null
        val view = entry.webView
        (view.parent as? ViewGroup)?.removeView(view)
        (view.context as? MutableContextWrapper)?.baseContext = activityContext
        view.onResume()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                view.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_IMPORTANT, false)
            }
        }
        return view
    }

    fun park(accountId: String, view: WebView) {
        (view.parent as? ViewGroup)?.removeView(view)
        if (!canRetain(view.context)) {
            destroyQuietly(view)
            trim(0)
            return
        }

        view.webViewClient = parkedClient
        view.onPause()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            runCatching {
                view.setRendererPriorityPolicy(WebView.RENDERER_PRIORITY_WAIVED, true)
            }
        }
        (view.context as? MutableContextWrapper)?.baseContext = view.context.applicationContext

        parked.remove(accountId)?.let { destroyQuietly(it.webView) }
        parked[accountId] = Entry(view, SystemClock.elapsedRealtime() + IDLE_TIMEOUT_MS)
        trim(MAX_PARKED)
    }

    fun discard(accountId: String) {
        parked.remove(accountId)?.let { destroyQuietly(it.webView) }
        scheduleNextExpiry()
    }

    fun discardAll() {
        trim(0)
    }

    private fun discardView(target: WebView) {
        val matchKey = parked.entries.firstOrNull { it.value.webView === target }?.key
        if (matchKey != null) {
            parked.remove(matchKey)?.let { destroyQuietly(it.webView) }
        } else {
            destroyQuietly(target)
        }
        scheduleNextExpiry()
    }

    private fun trim(maxKeep: Int) {
        val now = SystemClock.elapsedRealtime()
        val iterator = parked.entries.iterator()
        while (iterator.hasNext()) {
            val entry = iterator.next()
            if (entry.value.expiresAtMs <= now) {
                iterator.remove()
                destroyQuietly(entry.value.webView)
            }
        }
        while (parked.size > maxKeep) {
            val oldestKey = parked.entries.firstOrNull()?.key ?: break
            parked.remove(oldestKey)?.let { destroyQuietly(it.webView) }
        }
        scheduleNextExpiry()
    }

    private fun scheduleNextExpiry() {
        mainHandler.removeCallbacks(expireRunnable)
        val earliest = parked.values.minOfOrNull { it.expiresAtMs } ?: return
        val delay = (earliest - SystemClock.elapsedRealtime()).coerceAtLeast(1_000L)
        mainHandler.postDelayed(expireRunnable, delay)
    }

    private fun destroyQuietly(view: WebView) {
        runCatching {
            (view.parent as? ViewGroup)?.removeView(view)
            view.stopLoading()
            view.destroy()
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) = Unit

    @Deprecated("Deprecated in Java")
    override fun onLowMemory() {
        mainHandler.post { trim(0) }
    }

    override fun onTrimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            mainHandler.post { trim(0) }
        }
    }
}
