package com.metrolist.shared.jellyfin

import com.metrolist.shared.discord.DiscordActivity
import io.ktor.http.Url

/**
 * Discord shows presence to anyone who can see the user, so nothing that points at the private Jellyfin server may
 * reach it: artwork and button links on that host are dropped, and Discord falls back to the app icon.
 */
internal fun DiscordActivity.withoutJellyfinServerData(): DiscordActivity =
    copy(
        largeImage = largeImage?.takeUnless(::pointsAtJellyfinServer),
        smallImage = smallImage?.takeUnless(::pointsAtJellyfinServer),
        button1Url = button1Url?.takeUnless(::pointsAtJellyfinServer),
        button2Url = button2Url?.takeUnless(::pointsAtJellyfinServer),
    )

/** A Discord link for [id], or null for Jellyfin items, whose only page is on the private server. */
internal inline fun discordLinkFor(
    id: String,
    link: () -> String,
): String? = if (isJellyfinItemId(id)) null else link()

private fun pointsAtJellyfinServer(value: String): Boolean {
    if (value.isBlank()) return false
    val host = runCatching { Url(value).host }.getOrNull() ?: return false
    return isJellyfinServerHost(host)
}
