package com.aihub.proxyapp.proxy

import com.aihub.proxyapp.model.ProxyConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.URL

data class ProxyTestResult(
    val success: Boolean,
    val exitIp: String? = null,
    val latencyMs: Long = 0L,
    val country: String? = null,
    val isp: String? = null,
    val error: String? = null,
)

object ProxyTester {

    /**
     * Tests the proxy through a dedicated short-lived LocalProxyRelay instance so HTTP auth
     * and SOCKS5 auth are validated on the exact same transport codepath WebView uses.
     */
    suspend fun testProxy(config: ProxyConfig): ProxyTestResult = withContext(Dispatchers.IO) {
        val tempRelay = LocalProxyRelay()
        val startNanos = System.nanoTime()
        try {
            val localPort = tempRelay.start(config)
            val relayProxy = Proxy(Proxy.Type.HTTP, InetSocketAddress("127.0.0.1", localPort))

            // Primary GeoIP probe: ipwho.is (returns IP + country + ISP over HTTPS)
            val geoAttempt = fetchUrl(relayProxy, "https://ipwho.is/")
            if (geoAttempt.isSuccess) {
                val body = geoAttempt.getOrNull().orEmpty()
                val latencyMs = (System.nanoTime() - startNanos) / 1_000_000L
                val parsed = runCatching { JSONObject(body) }.getOrNull()
                val ip = parsed?.optString("ip").orEmpty().trim()
                if (ip.isNotBlank()) {
                    val country = parsed?.optString("country")?.takeIf { it.isNotBlank() }
                    val isp = parsed?.optJSONObject("connection")?.optString("isp")?.takeIf { it.isNotBlank() }
                    return@withContext ProxyTestResult(
                        success = true,
                        exitIp = ip,
                        latencyMs = latencyMs,
                        country = country,
                        isp = isp,
                    )
                }
            }

            // Fallback probe: api.ipify.org
            val fallbackStart = System.nanoTime()
            val ipifyAttempt = fetchUrl(relayProxy, "https://api.ipify.org")
            val latencyMs = (System.nanoTime() - fallbackStart) / 1_000_000L
            ipifyAttempt.fold(
                onSuccess = { body ->
                    val ip = body.trim()
                    if (ip.isNotBlank()) {
                        ProxyTestResult(
                            success = true,
                            exitIp = ip,
                            latencyMs = latencyMs,
                        )
                    } else {
                        ProxyTestResult(
                            success = false,
                            latencyMs = latencyMs,
                            error = "Empty response from proxy check",
                        )
                    }
                },
                onFailure = { err ->
                    ProxyTestResult(
                        success = false,
                        latencyMs = latencyMs,
                        error = err.message ?: err.javaClass.simpleName,
                    )
                },
            )
        } catch (t: Throwable) {
            val latencyMs = (System.nanoTime() - startNanos) / 1_000_000L
            ProxyTestResult(
                success = false,
                latencyMs = latencyMs,
                error = t.message ?: t.javaClass.simpleName,
            )
        } finally {
            tempRelay.stop()
        }
    }

    private fun fetchUrl(proxy: Proxy, targetUrl: String): Result<String> {
        var connection: HttpURLConnection? = null
        return try {
            connection = (URL(targetUrl).openConnection(proxy) as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 15_000
                useCaches = false
                setRequestProperty("Accept", "application/json, text/plain")
            }
            val code = connection.responseCode
            if (code in 200..299) {
                val body = BufferedReader(InputStreamReader(connection.inputStream)).use { it.readText() }
                Result.success(body)
            } else {
                val errText = connection.errorStream?.bufferedReader()?.use { it.readText().trim() }
                Result.failure(
                    IllegalStateException(
                        "HTTP $code${if (!errText.isNullOrBlank()) ": $errText" else ""}"
                    )
                )
            }
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            connection?.disconnect()
        }
    }
}
