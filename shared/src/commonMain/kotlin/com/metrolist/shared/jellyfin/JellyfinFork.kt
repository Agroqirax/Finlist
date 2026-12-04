package com.metrolist.shared.jellyfin

import com.metrolist.shared.settings.Settings

/** Switches for upstream features that only work with YouTube Music. Upstream hooks check these instead of deleting code. */
object JellyfinFork {
    /** Podcasts, uploads, music videos, YouTube canvas, SponsorBlock and YouTube content settings. */
    val youTubeFeatures: Boolean = false

    /** Upstream's desktop updater offers and installs upstream Metrolist releases, which would replace this fork. */
    val upstreamUpdater: Boolean = false

    /**
     * The desktop app's folder inside each XDG home. Upstream Metrolist desktop uses the same "metrolist" folders, so
     * the fork nests them one level down to keep its settings, library and single-instance lock apart.
     */
    const val DESKTOP_DATA_DIR = "metrolist-jellyfin"

    /** Scopes the synced library to the signed-in Jellyfin user, as upstream scopes it to the YouTube account. */
    fun libraryAccountKey(settings: Settings = Settings.shared): String? =
        settings.run { "jellyfin:$jellyfinServerId:$jellyfinUserId".takeIf { jellyfinUserId.isNotBlank() } }
}
