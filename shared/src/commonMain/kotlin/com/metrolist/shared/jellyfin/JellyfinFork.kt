package com.metrolist.shared.jellyfin

import com.metrolist.shared.model.BuiltinPlaylist
import com.metrolist.shared.model.SearchFilter
import com.metrolist.shared.settings.Settings

/** Switches for upstream features that only work with YouTube Music. Upstream hooks check these instead of deleting code. */
object JellyfinFork {
    /** Podcasts, uploads, music videos, YouTube canvas, SponsorBlock and YouTube content settings. */
    val youTubeFeatures: Boolean = false

    /** The search chips Jellyfin can answer: one per item type the backend searches, and a single playlist chip. */
    val searchFilters: Set<SearchFilter> =
        setOf(SearchFilter.SONG, SearchFilter.ALBUM, SearchFilter.ARTIST, SearchFilter.FEATURED_PLAYLIST)

    /** Built-in playlists that only YouTube Music fills: uploads and podcast episodes. */
    fun isYouTubeOnly(builtin: BuiltinPlaylist): Boolean =
        !youTubeFeatures && builtin in setOf(BuiltinPlaylist.UPLOADED, BuiltinPlaylist.NEW_EPISODES, BuiltinPlaylist.SAVED_EPISODES)

    /** Upstream's desktop updater offers and installs upstream Metrolist releases, which would replace this fork. */
    val upstreamUpdater: Boolean = false

    /**
     * The desktop app's folder inside each XDG home. Upstream Metrolist desktop uses the same "metrolist" folders, so
     * the fork nests them one level down to keep its settings, library and single-instance lock apart.
     */
    const val DESKTOP_DATA_DIR = "finlist"

    /** Scopes the synced library to the signed-in Jellyfin user, as upstream scopes it to the YouTube account. */
    fun libraryAccountKey(settings: Settings = Settings.shared): String? =
        settings.run { "jellyfin:$jellyfinServerId:$jellyfinUserId".takeIf { jellyfinUserId.isNotBlank() } }
}
