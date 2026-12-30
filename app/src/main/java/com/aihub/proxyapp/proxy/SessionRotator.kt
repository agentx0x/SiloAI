package com.aihub.proxyapp.proxy

import com.aihub.proxyapp.model.ProxyConfig
import com.aihub.proxyapp.model.ProxyProviderPreset
import java.security.SecureRandom

object SessionRotator {

    private val random = SecureRandom()
    private val alphabet = "abcdefghijklmnopqrstuvwxyz0123456789"

    private fun nextToken(length: Int = 8): String {
        return buildString(length) {
            repeat(length) {
                append(alphabet[random.nextInt(alphabet.length)])
            }
        }
    }

    fun canRotate(config: ProxyConfig): Boolean = config.username.isNotBlank()

    fun rotateSession(config: ProxyConfig): ProxyConfig {
        val currentUser = config.username.trim()
        if (currentUser.isBlank()) return config
        val token = nextToken(8)

        val rotatedUser = when (config.preset) {
            ProxyProviderPreset.OXYLABS -> {
                val regex = Regex("(-sessid-[A-Za-z0-9_]+)", RegexOption.IGNORE_CASE)
                if (regex.containsMatchIn(currentUser)) {
                    regex.replace(currentUser, "-sessid-$token")
                } else {
                    "$currentUser-sessid-$token"
                }
            }

            ProxyProviderPreset.DATAIMPULSE -> {
                val regex = Regex("(__s\\.[A-Za-z0-9_]+)", RegexOption.IGNORE_CASE)
                if (regex.containsMatchIn(currentUser)) {
                    regex.replace(currentUser, "__s.$token")
                } else {
                    "${currentUser}__s.$token"
                }
            }

            ProxyProviderPreset.DECODO -> {
                val regex = Regex("(-session-[A-Za-z0-9_]+)", RegexOption.IGNORE_CASE)
                if (regex.containsMatchIn(currentUser)) {
                    regex.replace(currentUser, "-session-$token")
                } else {
                    "$currentUser-session-$token"
                }
            }

            ProxyProviderPreset.BRIGHTDATA -> {
                val regex = Regex("(-session-[A-Za-z0-9_]+)", RegexOption.IGNORE_CASE)
                if (regex.containsMatchIn(currentUser)) {
                    regex.replace(currentUser, "-session-$token")
                } else {
                    "$currentUser-session-$token"
                }
            }

            ProxyProviderPreset.WEBSHARE -> {
                val suffixRegex = Regex("-(rotate|[0-9]+)$", RegexOption.IGNORE_CASE)
                val nextSlot = (random.nextInt(99) + 1).toString()
                if (suffixRegex.containsMatchIn(currentUser)) {
                    suffixRegex.replace(currentUser, "-$nextSlot")
                } else {
                    "$currentUser-$nextSlot"
                }
            }

            ProxyProviderPreset.CUSTOM -> {
                val placeholderRegex = Regex("\\{session\\}", RegexOption.IGNORE_CASE)
                val sessionRegex = Regex("(session[-_=])[A-Za-z0-9]+", RegexOption.IGNORE_CASE)
                when {
                    placeholderRegex.containsMatchIn(currentUser) ->
                        placeholderRegex.replace(currentUser, token)
                    sessionRegex.containsMatchIn(currentUser) ->
                        sessionRegex.replace(currentUser) { m -> "${m.groupValues[1]}$token" }
                    else -> "$currentUser-session-$token"
                }
            }
        }

        return config.copy(
            username = rotatedUser,
            lastTestedIp = null,
            lastLatencyMs = null,
        )
    }
}
