package com.metrolist.shared.jellyfin

import com.metrolist.shared.settings.Settings
import io.ktor.http.URLBuilder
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

/** Upstream only streams, caches and downloads over https; the signed-in Jellyfin server may also use plain http on the LAN. */
fun isHttpsOrJellyfinServerUrl(value: String): Boolean = value.startsWith("https://", ignoreCase = true) || isJellyfinServerUrl(value)

fun isJellyfinServerHost(host: String): Boolean = jellyfinServer()?.host?.equals(host.removeSuffix("."), ignoreCase = true) == true

/** Applies upstream's requested artwork size to a Jellyfin image URL, as upstream does for Google artwork. Null for other URLs. */
fun sizedJellyfinImageUrl(
    url: String,
    sizePx: Int,
): String? {
    if ("/Images/" !in url || !isJellyfinServerUrl(url)) return null
    return URLBuilder(url).apply { parameters["maxWidth"] = sizePx.toString() }.buildString()
}

/** The item's page in Jellyfin's web client, used for share links and Discord. Null for other ids or when signed out. */
fun jellyfinWebUrl(itemId: String): String? {
    if (!isJellyfinItemId(itemId)) return null
    val server = Settings.shared.jellyfinServerUrl.trimEnd('/')
    if (server.isBlank()) return null
    val serverId = Settings.shared.jellyfinServerId
    return "$server/web/#/details?id=$itemId" + if (serverId.isBlank()) "" else "&serverId=$serverId"
}
