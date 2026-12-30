package com.aihub.proxyapp

import android.graphics.Color
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import com.aihub.proxyapp.data.AppRepository
import com.aihub.proxyapp.model.ThemeMode
import com.aihub.proxyapp.proxy.ProxyManager
import com.aihub.proxyapp.ui.AiHubApp
import com.aihub.proxyapp.ui.theme.AiHubTheme
import com.aihub.proxyapp.ui.webview.WarmWebViewPool

class MainActivity : FragmentActivity() {

    private lateinit var repository: AppRepository
    private val proxyManager = ProxyManager()
    private var isLocked by mutableStateOf(false)
    private var backgroundedAtElapsedMs: Long = 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        repository = AppRepository(applicationContext)
        isLocked = repository.state.value.settings.isPinEnabled

        setContent {
            val snapshot by repository.state.collectAsState()
            val settings = snapshot.settings
            val themeMode = settings.themeMode
            val darkTheme = when (themeMode) {
                ThemeMode.LIGHT -> false
                ThemeMode.DARK -> true
                ThemeMode.SYSTEM -> isSystemInDarkTheme()
            }

            LaunchedEffect(settings.blockScreenshots) {
                if (settings.blockScreenshots) {
                    window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
                } else {
                    window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                }
            }

            LaunchedEffect(darkTheme) {
                if (darkTheme) {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.dark(Color.parseColor("#131C31")),
                    )
                } else {
                    enableEdgeToEdge(
                        statusBarStyle = SystemBarStyle.light(Color.TRANSPARENT, Color.TRANSPARENT),
                        navigationBarStyle = SystemBarStyle.light(Color.WHITE, Color.WHITE),
                    )
                }
            }

            AiHubTheme(themeMode = themeMode) {
                AiHubApp(
                    repository = repository,
                    proxyManager = proxyManager,
                    isLocked = isLocked,
                    onUnlocked = {
                        isLocked = false
                        backgroundedAtElapsedMs = 0L
                    },
                )
            }
        }
    }

    override fun onStop() {
        super.onStop()
        val settings = repository.state.value.settings
        if (settings.isPinEnabled && settings.lockOnResume && !isChangingConfigurations) {
            if (settings.lockTimeoutSeconds <= 0) {
                isLocked = true
            } else {
                backgroundedAtElapsedMs = SystemClock.elapsedRealtime()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val settings = repository.state.value.settings
        if (settings.isPinEnabled && settings.lockOnResume && backgroundedAtElapsedMs > 0L) {
            val elapsedSec = (SystemClock.elapsedRealtime() - backgroundedAtElapsedMs) / 1_000L
            if (elapsedSec >= settings.lockTimeoutSeconds) {
                isLocked = true
            }
            backgroundedAtElapsedMs = 0L
        }
    }

    override fun onDestroy() {
        WarmWebViewPool.discardAll()
        proxyManager.shutdown()
        repository.close()
        super.onDestroy()
    }
}
