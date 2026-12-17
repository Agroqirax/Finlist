package com.metrolist.shared.jellyfin.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.cancel
import com.metrolist.shared.generated.resources.edit_playlist_cover
import com.metrolist.shared.generated.resources.jellyfin_playlist_cover_admin_required
import com.metrolist.shared.generated.resources.jellyfin_playlist_cover_local_description
import com.metrolist.shared.generated.resources.jellyfin_playlist_cover_server
import com.metrolist.shared.generated.resources.jellyfin_playlist_cover_server_note
import com.metrolist.shared.generated.resources.jellyfin_playlist_description_admin_required
import com.metrolist.shared.generated.resources.playlist_cover_local
import com.metrolist.shared.jellyfin.Jellyfin
import com.metrolist.shared.jellyfin.JellyfinFork
import com.metrolist.shared.ui.components.AlertDialog
import com.metrolist.shared.ui.theme.MdSpacing
import org.jetbrains.compose.resources.stringResource

/**
 * Jellyfin only lets server administrators change a playlist's cover or description. Both are stored on the playlist
 * item, so a change shows for everyone who can see the playlist. Other users keep the local cover and are told why the
 * server options are off.
 */
val canEditJellyfinPlaylistMetadata: Boolean get() = JellyfinFork.youTubeFeatures || Jellyfin.api.isAdministrator

/** Upstream's cover method dialog for a Jellyfin playlist: on this device only, or on the Jellyfin server. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun JellyfinPlaylistCoverMethodDialog(
    onDismiss: () -> Unit,
    onSelect: (onServer: Boolean) -> Unit,
) {
    val canEdit = canEditJellyfinPlaylistMetadata
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.edit_playlist_cover)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(MdSpacing.sm)) {
                TextButton(onClick = { onSelect(false) }, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(Res.string.playlist_cover_local))
                }
                Text(stringResource(Res.string.jellyfin_playlist_cover_local_description))
                TextButton(onClick = { onSelect(true) }, enabled = canEdit, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(Res.string.jellyfin_playlist_cover_server))
                }
                Text(
                    stringResource(
                        if (canEdit) Res.string.jellyfin_playlist_cover_server_note else Res.string.jellyfin_playlist_cover_admin_required,
                    ),
                )
            }
        },
        confirmButton = {},
        dismissButton = {
            TextButton(onClick = onDismiss, shapes = ButtonDefaults.shapes()) {
                Text(stringResource(Res.string.cancel))
            }
        },
    )
}

/** Whether the description field of a playlist editor accepts input; local playlists never reach the server. */
fun canEditPlaylistDescription(isLocal: Boolean): Boolean = isLocal || canEditJellyfinPlaylistMetadata

/** Supporting text for the description field, explaining why it is read-only for users who aren't administrators. */
fun playlistDescriptionNote(isLocal: Boolean): (@Composable () -> Unit)? =
    if (canEditPlaylistDescription(isLocal)) {
        null
    } else {
        { Text(stringResource(Res.string.jellyfin_playlist_description_admin_required)) }
    }
