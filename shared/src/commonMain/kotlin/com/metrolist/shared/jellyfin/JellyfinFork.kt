package com.metrolist.shared.jellyfin

import com.metrolist.shared.settings.Settings

/** Switches for upstream features that only work with YouTube Music. Upstream hooks check these instead of deleting code. */
object JellyfinFork {
    /** Podcasts, uploads, music videos, YouTube canvas, SponsorBlock and YouTube content settings. */
    val youTubeFeatures: Boolean = false

    /** Scopes the synced library to the signed-in Jellyfin user, as upstream scopes it to the YouTube account. */
    fun libraryAccountKey(settings: Settings = Settings.shared): String? =
        settings.run { "jellyfin:$jellyfinServerId:$jellyfinUserId".takeIf { jellyfinUserId.isNotBlank() } }
}
