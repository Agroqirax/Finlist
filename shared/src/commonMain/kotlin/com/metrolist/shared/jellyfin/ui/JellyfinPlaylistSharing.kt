package com.metrolist.shared.jellyfin.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.close
import com.metrolist.shared.generated.resources.jellyfin_playlist_access_edit
import com.metrolist.shared.generated.resources.jellyfin_playlist_access_listen
import com.metrolist.shared.generated.resources.jellyfin_playlist_access_none
import com.metrolist.shared.generated.resources.jellyfin_playlist_people
import com.metrolist.shared.generated.resources.jellyfin_playlist_public
import com.metrolist.shared.generated.resources.jellyfin_playlist_public_description
import com.metrolist.shared.generated.resources.jellyfin_playlist_sharing
import com.metrolist.shared.generated.resources.jellyfin_playlist_sharing_description
import com.metrolist.shared.generated.resources.jellyfin_playlist_sharing_failed
import com.metrolist.shared.generated.resources.jellyfin_playlist_sharing_no_users
import com.metrolist.shared.generated.resources.jellyfin_playlist_sharing_owner_only
import com.metrolist.shared.generated.resources.jellyfin_playlist_sharing_unavailable
import com.metrolist.shared.jellyfin.Jellyfin
import com.metrolist.shared.jellyfin.JellyfinFork
import com.metrolist.shared.jellyfin.JellyfinPlaylistShares
import com.metrolist.shared.jellyfin.JellyfinPlaylistShares.Access
import com.metrolist.shared.jellyfin.isJellyfinItemId
import com.metrolist.shared.model.PlaylistItem
import com.metrolist.shared.ui.components.AlertDialog
import com.metrolist.shared.ui.components.PlayerMenuAction
import com.metrolist.shared.ui.components.PopupVisibility
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.theme.MdSpacing
import com.metrolist.shared.utils.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private const val TAG = "JellyfinPlaylistSharing"

/** The playlist whose sharing dialog is open. Menus close when an action runs, so the dialog lives at the app root. */
object JellyfinPlaylistSharing {
    private val _playlist = MutableStateFlow<PlaylistItem?>(null)
    val playlist: StateFlow<PlaylistItem?> = _playlist.asStateFlow()

    fun open(playlist: PlaylistItem) {
        _playlist.value = playlist
    }

    fun close() {
        _playlist.value = null
    }

    fun canShare(playlist: PlaylistItem): Boolean =
        !JellyfinFork.youTubeFeatures && !playlist.isLocal && Jellyfin.api.isLoggedIn && isJellyfinItemId(playlist.id.removePrefix("VL"))
}

/** The playlist menu entry that opens the sharing dialog, or null for playlists that don't live on the server. */
@Composable
internal fun rememberJellyfinPlaylistSharingAction(
    playlist: PlaylistItem,
    onDismiss: () -> Unit,
): PlayerMenuAction? {
    if (!JellyfinPlaylistSharing.canShare(playlist)) return null
    return PlayerMenuAction(
        icon = MetrolistIcons.Outlined.Group,
        title = stringResource(Res.string.jellyfin_playlist_sharing),
        description = stringResource(Res.string.jellyfin_playlist_sharing_description),
        onClick = {
            onDismiss()
            JellyfinPlaylistSharing.open(playlist)
        },
    )
}

private fun Access.label(): StringResource =
    when (this) {
        Access.NONE -> Res.string.jellyfin_playlist_access_none
        Access.LISTEN -> Res.string.jellyfin_playlist_access_listen
        Access.EDIT -> Res.string.jellyfin_playlist_access_edit
    }

/** Place once at the app root, next to the other app-wide dialogs. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun JellyfinPlaylistSharingDialog() {
    val requested by JellyfinPlaylistSharing.playlist.collectAsState()
    // Keep the last playlist while the dialog animates out.
    var shown by remember { mutableStateOf<PlaylistItem?>(null) }
    requested?.let { shown = it }
    PopupVisibility(visible = requested != null, onHidden = { shown = null }) {
        val playlist = shown ?: return@PopupVisibility
        AlertDialog(
            onDismissRequest = JellyfinPlaylistSharing::close,
            title = { Text(playlist.title) },
            text = { SharingContent(playlist.id) },
            confirmButton = {
                TextButton(onClick = JellyfinPlaylistSharing::close, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(Res.string.close))
                }
            },
        )
    }
}

@Composable
private fun SharingContent(playlistId: String) {
    val scope = rememberCoroutineScope()
    var state by remember(playlistId) { mutableStateOf<JellyfinPlaylistShares.State?>(null) }
    var loadFailed by remember(playlistId) { mutableStateOf(false) }
    var changeFailed by remember(playlistId) { mutableStateOf(false) }
    // The user or "public" whose change is on its way to the server.
    var pending by remember(playlistId) { mutableStateOf<String?>(null) }

    LaunchedEffect(playlistId) {
        try {
            state = JellyfinPlaylistShares.load(playlistId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w(TAG, "Loading playlist shares failed", e)
            loadFailed = true
        }
    }

    fun change(
        key: String,
        request: suspend () -> Unit,
        update: (JellyfinPlaylistShares.State) -> JellyfinPlaylistShares.State,
    ) {
        if (pending != null) return
        pending = key
        changeFailed = false
        scope.launch {
            try {
                request()
                state = state?.let(update)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.w(TAG, "Changing playlist shares failed", e)
                changeFailed = true
            } finally {
                pending = null
            }
        }
    }

    val current = state
    Column(
        modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(MdSpacing.sm),
    ) {
        when {
            loadFailed -> {
                Text(stringResource(Res.string.jellyfin_playlist_sharing_unavailable))
            }

            current == null -> {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            }

            else -> {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text(stringResource(Res.string.jellyfin_playlist_public), style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(Res.string.jellyfin_playlist_public_description),
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    Switch(
                        checked = current.isPublic,
                        enabled = current.canChangePublic && pending == null,
                        onCheckedChange = { isPublic ->
                            change(
                                key = PUBLIC_KEY,
                                request = { JellyfinPlaylistShares.setPublic(playlistId, isPublic) },
                                update = { it.copy(isPublic = isPublic) },
                            )
                        },
                    )
                }
                Text(stringResource(Res.string.jellyfin_playlist_people), style = MaterialTheme.typography.titleMedium)
                when {
                    !current.isOwner -> {
                        Text(stringResource(Res.string.jellyfin_playlist_sharing_owner_only))
                    }

                    current.people.isEmpty() -> {
                        Text(stringResource(Res.string.jellyfin_playlist_sharing_no_users))
                    }

                    else -> {
                        current.people.forEach { person ->
                            PersonRow(
                                name = person.name,
                                access = current.access[person.id] ?: Access.NONE,
                                enabled = pending == null,
                                isPending = pending == person.id,
                                onAccessChange = { access ->
                                    change(
                                        key = person.id,
                                        request = { JellyfinPlaylistShares.setAccess(playlistId, person.id, access) },
                                        update = { it.copy(access = it.access + (person.id to access)) },
                                    )
                                },
                            )
                        }
                    }
                }
            }
        }
        if (changeFailed) {
            Text(
                stringResource(Res.string.jellyfin_playlist_sharing_failed),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
private fun PersonRow(
    name: String,
    access: Access,
    enabled: Boolean,
    isPending: Boolean,
    onAccessChange: (Access) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(name, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Box {
            TextButton(onClick = { expanded = true }, enabled = enabled, shapes = ButtonDefaults.shapes()) {
                if (isPending) CircularProgressIndicator(Modifier.size(18.dp)) else Text(stringResource(access.label()))
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                Access.entries.forEach { option ->
                    DropdownMenuItem(
                        text = { Text(stringResource(option.label())) },
                        onClick = {
                            expanded = false
                            if (option != access) onAccessChange(option)
                        },
                    )
                }
            }
        }
    }
}

private const val PUBLIC_KEY = "public"
