package com.metrolist.shared.jellyfin.ui

import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.album_save_to_account
import com.metrolist.shared.generated.resources.album_saved_to_account
import com.metrolist.shared.generated.resources.jellyfin_album_save_to_account
import com.metrolist.shared.generated.resources.jellyfin_album_saved_to_account
import com.metrolist.shared.generated.resources.jellyfin_playlist_removed
import com.metrolist.shared.generated.resources.jellyfin_request_failed
import com.metrolist.shared.generated.resources.jellyfin_request_failed_http
import com.metrolist.shared.generated.resources.jellyfin_sync_failed
import com.metrolist.shared.generated.resources.playlist_removed_from_youtube
import com.metrolist.shared.generated.resources.youtube_request_failed
import com.metrolist.shared.generated.resources.youtube_request_failed_http
import com.metrolist.shared.generated.resources.youtube_sync_failed
import com.metrolist.shared.jellyfin.JellyfinFork
import org.jetbrains.compose.resources.StringResource

/** Upstream's backend messages name YouTube Music; in the fork the backend is the user's Jellyfin server. */
object JellyfinMessages {
    val requestFailed: StringResource
        get() = if (JellyfinFork.youTubeFeatures) Res.string.youtube_request_failed else Res.string.jellyfin_request_failed

    /** Takes the HTTP status as its argument. */
    val requestFailedHttp: StringResource
        get() = if (JellyfinFork.youTubeFeatures) Res.string.youtube_request_failed_http else Res.string.jellyfin_request_failed_http

    val syncFailed: StringResource
        get() = if (JellyfinFork.youTubeFeatures) Res.string.youtube_sync_failed else Res.string.jellyfin_sync_failed

    /** Bookmarking an album while signed in favourites it; this action favourites one bookmarked while signed out. */
    val albumSaveToAccount: StringResource
        get() = if (JellyfinFork.youTubeFeatures) Res.string.album_save_to_account else Res.string.jellyfin_album_save_to_account

    val albumSavedToAccount: StringResource
        get() = if (JellyfinFork.youTubeFeatures) Res.string.album_saved_to_account else Res.string.jellyfin_album_saved_to_account

    val playlistRemoved: StringResource
        get() = if (JellyfinFork.youTubeFeatures) Res.string.playlist_removed_from_youtube else Res.string.jellyfin_playlist_removed
}
