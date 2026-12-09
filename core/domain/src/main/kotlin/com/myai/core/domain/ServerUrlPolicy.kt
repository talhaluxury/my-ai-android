package com.myai.core.domain

import java.net.URI

/**
 * Optional online mode may only talk to a server the user runs.
 * https:// is accepted anywhere; plain http:// only for hosts on the user's own network.
 */
object ServerUrlPolicy {
    /** Returns an error message, or null when [url] is acceptable. */
    fun validate(url: String): String? {
        val uri = try {
            URI(url.trim())
        } catch (e: Exception) {
            return "That is not a valid URL."
        }
        val scheme = uri.scheme?.lowercase() ?: return "The URL must start with http:// or https://"
        val host = uri.host?.lowercase() ?: return "The URL has no host name."
        if (scheme == "https") return null
        if (scheme != "http") return "The URL must start with http:// or https://"
        return if (isLocalHost(host)) null
        else "Plain http:// is only allowed for servers on your own network. Use https:// for remote servers."
    }

    internal fun isLocalHost(host: String): Boolean {
        if (host == "localhost" || host.endsWith(".local") || !host.contains('.')) return true
        val p = host.split('.').mapNotNull { it.toIntOrNull() }
        if (p.size != 4) return false
        return p[0] == 10 || p[0] == 127 ||
            (p[0] == 192 && p[1] == 168) ||
            (p[0] == 172 && p[1] in 16..31) ||
            (p[0] == 169 && p[1] == 254)
    }
}
