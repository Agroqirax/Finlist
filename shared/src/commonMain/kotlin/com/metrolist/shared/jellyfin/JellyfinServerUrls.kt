package com.metrolist.shared.jellyfin

import com.metrolist.shared.settings.Settings
import io.ktor.http.Url

/**
 * Upstream's stream, download and artwork guards trust only YouTube hosts and public addresses. These checks let the
 * signed-in Jellyfin server through as well, matching its exact scheme, host and port so redirects elsewhere stay blocked.
 */
private fun jellyfinServer(): Url? =
    Settings.shared.jellyfinServerUrl
        .takeIf(String::isNotBlank)
        ?.let { runCatching { Url(it) }.getOrNull() }

fun isJellyfinServerUrl(value: String): Boolean {
    val server = jellyfinServer() ?: return false
    val url = runCatching { Url(value) }.getOrNull() ?: return false
    val basePath = server.encodedPath.trimEnd('/')
    return url.protocol == server.protocol &&
        url.host.equals(server.host, ignoreCase = true) &&
        url.port == server.port &&
        url.user == null &&
        url.password == null &&
        (basePath.isEmpty() || url.encodedPath == basePath || url.encodedPath.startsWith("$basePath/"))
}

fun isJellyfinServerHost(host: String): Boolean = jellyfinServer()?.host?.equals(host.removeSuffix("."), ignoreCase = true) == true
