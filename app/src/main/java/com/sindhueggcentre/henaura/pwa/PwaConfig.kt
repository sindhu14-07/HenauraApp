package com.sindhueggcentre.henaura.pwa

import java.net.URI
import java.util.Locale

sealed interface NavigationAction {
    data object LoadInWebView : NavigationAction
    data class OpenExternalApp(val rawUrl: String) : NavigationAction
    data class HandleIntentUri(val rawUrl: String) : NavigationAction
    data object Block : NavigationAction
}

object PwaConfig {
    const val BASE_URL = "https://www.amazon.in/"
    const val BASE_HOST = "www.amazon.in"

    private val externalHttpHosts = setOf(
        "play.google.com",
        "market.android.com",
    )

    private val allowedEntryHostSuffixes = setOf(
        "amazon.in",
        "amzn.in",
        "amzn.to",
    )

    fun classifyUrl(rawUrl: String?): NavigationAction {
        val trimmed = rawUrl?.trim().orEmpty()
        if (trimmed.isEmpty()) return NavigationAction.Block

        if (trimmed.equals("about:blank", ignoreCase = true)) {
            return NavigationAction.LoadInWebView
        }

        val scheme = extractScheme(trimmed) ?: return NavigationAction.Block

        return when (scheme) {
            "http", "https" -> {
                val host = extractHost(trimmed)
                if (host != null && host in externalHttpHosts) {
                    NavigationAction.OpenExternalApp(trimmed)
                } else {
                    NavigationAction.LoadInWebView
                }
            }
            "intent" -> NavigationAction.HandleIntentUri(trimmed)
            "javascript", "file", "content" -> NavigationAction.Block
            else -> NavigationAction.OpenExternalApp(trimmed)
        }
    }

    fun resolveInitialUrl(intentData: String?): String {
        val candidate = intentData?.trim().orEmpty()
        if (candidate.isEmpty()) return BASE_URL

        val scheme = extractScheme(candidate)
        if (scheme != "https" && scheme != "http") return BASE_URL

        val host = extractHost(candidate) ?: return BASE_URL
        val isAllowedHost = allowedEntryHostSuffixes.any { suffix ->
            host == suffix || host.endsWith(".$suffix")
        }
        return if (isAllowedHost) {
            if (scheme == "http") "https://${candidate.substringAfter("://")}" else candidate
        } else {
            BASE_URL
        }
    }

    private fun extractScheme(url: String): String? {
        val colonIndex = url.indexOf(':')
        if (colonIndex <= 0) return null
        val candidate = url.substring(0, colonIndex)
        if (!candidate.all { it.isLetterOrDigit() || it == '+' || it == '-' || it == '.' }) {
            return null
        }
        return candidate.lowercase(Locale.ROOT)
    }

    private fun extractHost(url: String): String? {
        return try {
            URI(url).host?.lowercase(Locale.ROOT)
        } catch (_: Exception) {
            null
        }
    }
}
