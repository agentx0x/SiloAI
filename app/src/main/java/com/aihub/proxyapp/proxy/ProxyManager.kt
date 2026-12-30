package com.aihub.proxyapp.proxy

import androidx.webkit.ProxyConfig as WebViewProxyConfig
import androidx.webkit.ProxyController
import androidx.webkit.WebViewFeature
import com.aihub.proxyapp.model.AiAccount
import com.aihub.proxyapp.model.ProxyConfig
import com.aihub.proxyapp.model.ProxyPool
import com.aihub.proxyapp.model.ProxyProtocol
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.net.URI
import java.util.concurrent.Executor
import kotlin.coroutines.resume

data class ParsedProxy(
    val host: String,
    val port: Int,
    val username: String = "",
    val password: String = "",
    val protocol: ProxyProtocol = ProxyProtocol.HTTP,
)

data class SplitProxyResult(
    val statusText: String,
    val isDualRouted: Boolean,
    val isSharedFallback: Boolean,
)

class ProxyManager {

    private val relay = LocalProxyRelay()
    private val directExecutor = Executor { runnable -> runnable.run() }

    @Volatile
    private var activeHttpProxyAddress: Pair<String, Int>? = null

    val isProxyOverrideSupported: Boolean
        get() = WebViewFeature.isFeatureSupported(WebViewFeature.PROXY_OVERRIDE)

    val isMultiProfileSupported: Boolean
        get() = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)

    fun currentHttpProxyAddress(): Pair<String, Int>? = activeHttpProxyAddress

    suspend fun applyProxy(proxy: ProxyConfig?): Result<String> {
        if (proxy == null) {
            return clearProxy()
        }

        if (!isProxyOverrideSupported) {
            return Result.failure(
                IllegalStateException("Proxy routing is not supported on this device.")
            )
        }

        return try {
            val proxyRuleUrl: String
            val statusMessage: String
            val needsRelay = proxy.hasAuth || proxy.protocol == ProxyProtocol.SOCKS5

            if (needsRelay) {
                val port = withContext(Dispatchers.IO) {
                    relay.start(proxy)
                }
                proxyRuleUrl = "http://127.0.0.1:$port"
                activeHttpProxyAddress = "127.0.0.1" to port
                val protoTag = if (proxy.protocol == ProxyProtocol.SOCKS5) "SOCKS5" else "HTTP"
                statusMessage = "${proxy.name} ($protoTag)"
            } else {
                relay.stop()
                proxyRuleUrl = "http://${proxy.host}:${proxy.port}"
                activeHttpProxyAddress = proxy.host to proxy.port
                statusMessage = proxy.name
            }

            setWebViewProxyRule(proxyRuleUrl)
            Result.success(statusMessage)
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    suspend fun applyProxyPool(
        pool: ProxyPool,
        resolvedNodes: List<ProxyConfig>,
        accountId: String,
    ): Result<String> {
        if (resolvedNodes.isEmpty()) {
            return clearProxy()
        }

        if (!isProxyOverrideSupported) {
            return Result.failure(
                IllegalStateException("Proxy routing is not supported on this device.")
            )
        }

        return try {
            val port = withContext(Dispatchers.IO) {
                relay.startPool(resolvedNodes, accountKey = accountId)
            }
            activeHttpProxyAddress = "127.0.0.1" to port
            setWebViewProxyRule("http://127.0.0.1:$port")
            val activeName = relay.currentActiveNodeName ?: resolvedNodes.first().name
            Result.success("${pool.name} ($activeName)")
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    /**
     * Routes Split View panes independently by domain when they belong to different hosts
     * (e.g. claude.ai vs chatgpt.com). Falls back to sharing the top pane's route when
     * both panes target the same domain with different proxies.
     */
    suspend fun applySplitRoutes(
        topAccount: AiAccount,
        topNodes: List<ProxyConfig>,
        topLabel: String,
        bottomAccount: AiAccount,
        bottomNodes: List<ProxyConfig>,
        bottomLabel: String,
    ): Result<SplitProxyResult> {
        val sameRoute = topAccount.effectiveProxyRouteKey == bottomAccount.effectiveProxyRouteKey
        if (sameRoute) {
            return if (topNodes.isEmpty()) {
                clearProxy().map { SplitProxyResult("Direct", isDualRouted = false, isSharedFallback = false) }
            } else {
                if (!isProxyOverrideSupported) {
                    return Result.failure(IllegalStateException("Proxy routing is not supported on this device."))
                }
                try {
                    val port = withContext(Dispatchers.IO) {
                        relay.startPool(topNodes, accountKey = topAccount.id)
                    }
                    activeHttpProxyAddress = "127.0.0.1" to port
                    setWebViewProxyRule("http://127.0.0.1:$port")
                    Result.success(SplitProxyResult(topLabel, isDualRouted = false, isSharedFallback = false))
                } catch (t: Throwable) {
                    Result.failure(t)
                }
            }
        }

        if (!isProxyOverrideSupported) {
            return Result.failure(IllegalStateException("Proxy routing is not supported on this device."))
        }

        val topRoot = extractRootDomain(topAccount.resolvedUrl)
        val bottomRoot = extractRootDomain(bottomAccount.resolvedUrl)

        return try {
            if (!topRoot.isNullOrBlank() && !bottomRoot.isNullOrBlank() && topRoot != bottomRoot) {
                val routes = mapOf(
                    topRoot to topNodes,
                    bottomRoot to bottomNodes,
                )
                val port = withContext(Dispatchers.IO) {
                    relay.startHostRoutes(defaultNodes = topNodes, routes = routes)
                }
                activeHttpProxyAddress = "127.0.0.1" to port
                setWebViewProxyRule("http://127.0.0.1:$port")
                Result.success(
                    SplitProxyResult(
                        statusText = "$topLabel / $bottomLabel",
                        isDualRouted = true,
                        isSharedFallback = false,
                    )
                )
            } else {
                // Same domain on both panes — route through top pane's proxy
                if (topNodes.isEmpty()) {
                    clearProxy().map {
                        SplitProxyResult("Direct", isDualRouted = false, isSharedFallback = true)
                    }
                } else {
                    val port = withContext(Dispatchers.IO) {
                        relay.startPool(topNodes, accountKey = topAccount.id)
                    }
                    activeHttpProxyAddress = "127.0.0.1" to port
                    setWebViewProxyRule("http://127.0.0.1:$port")
                    Result.success(
                        SplitProxyResult(
                            statusText = topLabel,
                            isDualRouted = false,
                            isSharedFallback = true,
                        )
                    )
                }
            }
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private fun extractRootDomain(url: String): String? {
        val host = runCatching { URI(url).host?.lowercase() }.getOrNull() ?: return null
        val parts = host.split('.')
        return if (parts.size >= 2) {
            "${parts[parts.size - 2]}.${parts[parts.size - 1]}"
        } else {
            host
        }
    }

    private suspend fun clearProxy(): Result<String> {
        relay.stop()
        activeHttpProxyAddress = null
        if (!isProxyOverrideSupported) {
            return Result.success("Direct")
        }
        return try {
            withContext(Dispatchers.Main) {
                suspendCancellableCoroutine { cont ->
                    ProxyController.getInstance().clearProxyOverride(directExecutor) {
                        if (cont.isActive) {
                            cont.resume(Unit)
                        }
                    }
                }
            }
            Result.success("Direct")
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    private suspend fun setWebViewProxyRule(proxyRuleUrl: String) {
        val webViewProxyConfig = WebViewProxyConfig.Builder()
            .addProxyRule(proxyRuleUrl)
            .build()

        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                ProxyController.getInstance().setProxyOverride(
                    webViewProxyConfig,
                    directExecutor,
                ) {
                    if (cont.isActive) {
                        cont.resume(Unit)
                    }
                }
            }
        }
    }

    fun shutdown() {
        activeHttpProxyAddress = null
        relay.stop()
    }

    companion object {
        fun parseBulkProxyList(rawText: String): List<ParsedProxy> {
            return rawText
                .lineSequence()
                .map { it.trim() }
                .filter { it.isNotBlank() && !it.startsWith("#") }
                .mapNotNull { parseProxyString(it) }
                .toList()
        }

        /**
         * Parses:
         * - host:port
         * - host:port:user:pass
         * - user:pass@host:port
         * - http(s)://[user:pass@]host:port
         * - socks5(h)://[user:pass@]host:port
         */
        fun parseProxyString(raw: String): ParsedProxy? {
            val trimmed = raw.trim().trimEnd('/')
            if (trimmed.isBlank()) return null

            val lower = trimmed.lowercase()
            val detectedProtocol = when {
                lower.startsWith("socks5://") || lower.startsWith("socks5h://") -> ProxyProtocol.SOCKS5
                else -> ProxyProtocol.HTTP
            }

            if (lower.startsWith("http://") ||
                lower.startsWith("https://") ||
                lower.startsWith("socks5://") ||
                lower.startsWith("socks5h://")
            ) {
                return parseUriStyle(trimmed, detectedProtocol)
            }

            if (trimmed.contains("@")) {
                return parseUriStyle("http://$trimmed", ProxyProtocol.HTTP)
            }

            val parts = trimmed.split(":", limit = 4)
            return when (parts.size) {
                2 -> {
                    val host = parts[0].trim()
                    val port = parts[1].trim().toIntOrNull()
                    if (host.isNotBlank() && port != null && port in 1..65535) {
                        ParsedProxy(host = host, port = port, protocol = ProxyProtocol.HTTP)
                    } else {
                        null
                    }
                }

                4 -> {
                    val host = parts[0].trim()
                    val port = parts[1].trim().toIntOrNull()
                    if (host.isNotBlank() && port != null && port in 1..65535) {
                        ParsedProxy(
                            host = host,
                            port = port,
                            username = parts[2],
                            password = parts[3],
                            protocol = ProxyProtocol.HTTP,
                        )
                    } else {
                        null
                    }
                }

                else -> null
            }
        }

        private fun parseUriStyle(uriText: String, protocol: ProxyProtocol): ParsedProxy? {
            return try {
                val uri = URI(uriText)
                val host = uri.host?.trim().orEmpty()
                val port = uri.port
                if (host.isBlank() || port !in 1..65535) {
                    parseManualAtStyle(uriText, protocol)
                } else {
                    val userInfo = uri.rawUserInfo
                    if (!userInfo.isNullOrEmpty()) {
                        val sep = userInfo.indexOf(':')
                        if (sep >= 0) {
                            ParsedProxy(
                                host = host,
                                port = port,
                                username = userInfo.substring(0, sep),
                                password = userInfo.substring(sep + 1),
                                protocol = protocol,
                            )
                        } else {
                            ParsedProxy(
                                host = host,
                                port = port,
                                username = userInfo,
                                protocol = protocol,
                            )
                        }
                    } else {
                        ParsedProxy(host = host, port = port, protocol = protocol)
                    }
                }
            } catch (_: Throwable) {
                parseManualAtStyle(uriText, protocol)
            }
        }

        private fun parseManualAtStyle(text: String, protocol: ProxyProtocol): ParsedProxy? {
            val withoutScheme = text
                .replace(Regex("^(https?|socks5h?)://", RegexOption.IGNORE_CASE), "")
                .substringBefore('/')

            val atIndex = withoutScheme.lastIndexOf('@')
            if (atIndex == -1) {
                val hp = withoutScheme.split(":", limit = 2)
                if (hp.size != 2) return null
                val host = hp[0].trim()
                val port = hp[1].trim().toIntOrNull() ?: return null
                if (host.isBlank() || port !in 1..65535) return null
                return ParsedProxy(host = host, port = port, protocol = protocol)
            }

            val creds = withoutScheme.substring(0, atIndex)
            val hostPort = withoutScheme.substring(atIndex + 1)
            val hp = hostPort.split(":", limit = 2)
            if (hp.size != 2) return null
            val host = hp[0].trim()
            val port = hp[1].trim().toIntOrNull() ?: return null
            if (host.isBlank() || port !in 1..65535) return null

            val colonIndex = creds.indexOf(':')
            val username = if (colonIndex >= 0) creds.substring(0, colonIndex) else creds
            val password = if (colonIndex >= 0) creds.substring(colonIndex + 1) else ""
            return ParsedProxy(
                host = host,
                port = port,
                username = username,
                password = password,
                protocol = protocol,
            )
        }
    }
}
