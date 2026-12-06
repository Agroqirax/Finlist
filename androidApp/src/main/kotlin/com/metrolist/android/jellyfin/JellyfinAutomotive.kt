package com.metrolist.android.jellyfin

import androidx.media3.common.MediaItem
import com.metrolist.android.playback.AutomotiveMediaIds
import com.metrolist.shared.jellyfin.JellyfinFork
import com.metrolist.shared.model.BuiltinPlaylist
import com.metrolist.shared.settings.AutomotiveAutoPlaylist
import com.metrolist.shared.settings.AutomotivePinnedPlaylist
import com.metrolist.shared.settings.AutomotivePlaylistSource

/**
 * Android Auto folders that only hold YouTube Music content. "YouTube playlists" is dropped too: it lists the account's
 * server playlists, which the Playlists folder already shows once library sync has stored them.
 */
private val youTubeOnlyRootFolders =
    setOf(AutomotiveMediaIds.UPLOADED, AutomotiveMediaIds.YOUTUBE_PLAYLISTS, AutomotiveMediaIds.PODCASTS)

private val youTubeOnlyAutoPlaylists = setOf(AutomotiveAutoPlaylist.UPLOADED.id, AutomotiveAutoPlaylist.PODCASTS.id)

internal fun List<MediaItem>.withoutYouTubeOnlyAutomotiveFolders(): List<MediaItem> =
    if (JellyfinFork.youTubeFeatures) this else filterNot { it.mediaId in youTubeOnlyRootFolders }

internal fun List<AutomotivePinnedPlaylist>.withoutYouTubeOnlyAutomotivePins(): List<AutomotivePinnedPlaylist> =
    if (JellyfinFork.youTubeFeatures) {
        this
    } else {
        filterNot { it.source == AutomotivePlaylistSource.AUTO && it.id in youTubeOnlyAutoPlaylists }
    }

/** Built-in playlists that only YouTube Music fills: uploads and podcast episodes. */
internal fun isYouTubeOnlyBuiltin(builtin: BuiltinPlaylist): Boolean =
    !JellyfinFork.youTubeFeatures &&
        builtin in setOf(BuiltinPlaylist.UPLOADED, BuiltinPlaylist.NEW_EPISODES, BuiltinPlaylist.SAVED_EPISODES)
