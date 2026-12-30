package com.aihub.proxyapp.model

import kotlinx.serialization.Serializable
import java.util.UUID

@Serializable
enum class AiProvider(
    val displayName: String,
    val defaultUrl: String,
    val brandColorHex: Long,
    val shortCode: String,
) {
    MUSE(
        displayName = "Muse",
        defaultUrl = "https://muse.ai/",
        brandColorHex = 0xFF0064E0,
        shortCode = "MU",
    ),
    CLAUDE(
        displayName = "Claude",
        defaultUrl = "https://claude.ai/",
        brandColorHex = 0xFFD97757,
        shortCode = "CL",
    ),
    CHATGPT(
        displayName = "ChatGPT",
        defaultUrl = "https://chatgpt.com/",
        brandColorHex = 0xFF10A37F,
        shortCode = "GP",
    ),
    GEMINI(
        displayName = "Gemini",
        defaultUrl = "https://gemini.google.com/",
        brandColorHex = 0xFF4285F4,
        shortCode = "GE",
    ),
    DEEPSEEK(
        displayName = "DeepSeek",
        defaultUrl = "https://chat.deepseek.com/",
        brandColorHex = 0xFF4D6BFE,
        shortCode = "DS",
    ),
    GROK(
        displayName = "Grok",
        defaultUrl = "https://grok.com/",
        brandColorHex = 0xFF334155,
        shortCode = "GK",
    ),
    MANUS(
        displayName = "Manus",
        defaultUrl = "https://manus.im/",
        brandColorHex = 0xFF0F766E,
        shortCode = "MN",
    ),
    PERPLEXITY(
        displayName = "Perplexity",
        defaultUrl = "https://www.perplexity.ai/",
        brandColorHex = 0xFF20808D,
        shortCode = "PX",
    ),
    CUSTOM(
        displayName = "Custom",
        defaultUrl = "https://",
        brandColorHex = 0xFF475569,
        shortCode = "CU",
    ),
}

@Serializable
enum class AccountCategory(val displayName: String) {
    WORK("Work"),
    PERSONAL("Personal"),
    RESEARCH("Research"),
    CREATOR("Creator"),
}

@Serializable
enum class ProxyProtocol(val displayName: String, val scheme: String) {
    HTTP("HTTP/S", "http"),
    SOCKS5("SOCKS5", "socks5"),
}

@Serializable
enum class ProxyProviderPreset(
    val displayName: String,
    val defaultHost: String,
    val defaultPort: Int,
    val credentialHint: String,
) {
    OXYLABS(
        displayName = "Oxylabs",
        defaultHost = "pr.oxylabs.io",
        defaultPort = 7777,
        credentialHint = "customer-USER-cc-US-sessid-1234",
    ),
    DATAIMPULSE(
        displayName = "DataImpulse",
        defaultHost = "gw.dataimpulse.com",
        defaultPort = 823,
        credentialHint = "USER__cr.us__s.1234",
    ),
    DECODO(
        displayName = "Decodo",
        defaultHost = "gate.decodo.com",
        defaultPort = 7000,
        credentialHint = "spUSER-session-1234",
    ),
    BRIGHTDATA(
        displayName = "Bright Data",
        defaultHost = "brd.superproxy.io",
        defaultPort = 33335,
        credentialHint = "brd-customer-ID-zone-ZONE-session-1234",
    ),
    WEBSHARE(
        displayName = "Webshare",
        defaultHost = "p.webshare.io",
        defaultPort = 80,
        credentialHint = "USER-rotate",
    ),
    CUSTOM(
        displayName = "Custom",
        defaultHost = "",
        defaultPort = 8080,
        credentialHint = "username (optional)",
    ),
}

@Serializable
data class ProxyConfig(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val preset: ProxyProviderPreset = ProxyProviderPreset.CUSTOM,
    val protocol: ProxyProtocol = ProxyProtocol.HTTP,
    val host: String,
    val port: Int,
    val username: String = "",
    val password: String = "",
    val lastTestedIp: String? = null,
    val lastLatencyMs: Long? = null,
    val lastCountry: String? = null,
    val lastIsp: String? = null,
) {
    val hasAuth: Boolean
        get() = username.isNotBlank() || password.isNotBlank()

    val hostPort: String
        get() = "$host:$port"
}

@Serializable
data class ProxyPool(
    val id: String = UUID.randomUUID().toString(),
    val name: String,
    val proxyIds: List<String> = emptyList(),
)

@Serializable
data class AiAccount(
    val id: String = UUID.randomUUID().toString(),
    val provider: AiProvider,
    val label: String,
    val customUrl: String = "",
    val category: AccountCategory = AccountCategory.PERSONAL,
    val proxyId: String? = null,
    val proxyPoolId: String? = null,
    val desktopMode: Boolean = false,
    val lastOpenedAt: Long = 0L,
) {
    val webViewProfileName: String
        get() = "profile_${id.replace("-", "").take(16)}"

    val resolvedUrl: String
        get() = if (provider == AiProvider.CUSTOM) {
            customUrl.trim().ifBlank { AiProvider.CUSTOM.defaultUrl }
        } else {
            provider.defaultUrl
        }

    val hasAnyProxyBinding: Boolean
        get() = !proxyId.isNullOrBlank() || !proxyPoolId.isNullOrBlank()

    val effectiveProxyRouteKey: String
        get() = when {
            !proxyPoolId.isNullOrBlank() -> "pool:$proxyPoolId"
            !proxyId.isNullOrBlank() -> "proxy:$proxyId"
            else -> "direct"
        }
}

@Serializable
data class SavedPrompt(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val content: String,
    val createdAt: Long = System.currentTimeMillis(),
)

@Serializable
data class BroadcastHistoryItem(
    val id: String = UUID.randomUUID().toString(),
    val prompt: String,
    val targetNames: List<String> = emptyList(),
    val createdAt: Long = System.currentTimeMillis(),
)

@Serializable
data class NoteItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val content: String,
    val sourceLabel: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
)

@Serializable
enum class ThemeMode(val displayName: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark"),
}

@Serializable
enum class WebViewRenderMode(val displayName: String) {
    AUTO("Auto"),
    SOFTWARE("Compatible"),
    HARDWARE("Hardware"),
}

@Serializable
data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.LIGHT,
    val webViewTextZoom: Int = 100,
    val webViewRenderMode: WebViewRenderMode = WebViewRenderMode.AUTO,
    val pinHash: String? = null,
    val pinSalt: String? = null,
    val biometricEnabled: Boolean = false,
    val lockOnResume: Boolean = false,
    val lockTimeoutSeconds: Int = 0,
    val blockScreenshots: Boolean = false,
    val soundAndHapticsEnabled: Boolean = true,
) {
    val isPinEnabled: Boolean
        get() = !pinHash.isNullOrBlank() && !pinSalt.isNullOrBlank()
}

@Serializable
data class AppStateSnapshot(
    val accounts: List<AiAccount> = emptyList(),
    val proxies: List<ProxyConfig> = emptyList(),
    val proxyPools: List<ProxyPool> = emptyList(),
    val prompts: List<SavedPrompt> = emptyList(),
    val broadcastHistory: List<BroadcastHistoryItem> = emptyList(),
    val notes: List<NoteItem> = emptyList(),
    val settings: AppSettings = AppSettings(),
)
