package com.metrolist.desktop.jellyfin

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.metrolist.desktop.state.app.UiState
import com.metrolist.desktop.state.auth.AuthState
import com.metrolist.desktop.state.content.HomeState
import com.metrolist.desktop.state.content.LibraryContentState
import com.metrolist.desktop.state.playback.PlayerState
import com.metrolist.shared.jellyfin.Jellyfin
import com.metrolist.shared.jellyfin.JellyfinPlaybackInstance
import com.metrolist.shared.jellyfin.JellyfinPlaybackReporter
import com.metrolist.shared.jellyfin.ui.JellyfinAccount
import com.metrolist.shared.jellyfin.ui.JellyfinAccountScreen
import com.metrolist.shared.playback.MusicPlayer
import com.metrolist.shared.state.SongLikeState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * The Jellyfin account, shown where upstream opens its YouTube login dialog. Signing in reloads what the old session
 * loaded, as upstream does after a YouTube login.
 */
@Composable
internal fun JellyfinAccountOverlay(
    colorScheme: ColorScheme,
    onClose: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val openedSignedIn = remember { JellyfinAccount.isSignedIn }
    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        JellyfinAccountCard(colorScheme) {
            JellyfinAccountScreen(
                // The screen leaves by itself once a sign-in started here succeeds.
                onNavigateBack = {
                    if (JellyfinAccount.isSignedIn && !openedSignedIn) reloadForJellyfinAccount()
                    onClose()
                },
                onSignOut = {
                    scope.launch {
                        AuthState.signOut()
                        onClose()
                    }
                },
            )
        }
    }
}

/**
 * The sign-in screen shown in place of the app while this install has no Jellyfin account, as on Android: Jellyfin has
 * no anonymous mode. The app shows once `JellyfinAccount.hasAccount` turns true, which removes this screen in the same
 * frame, before the account screen's `onSignedIn` could run; so the reload happens when this screen leaves. Startup
 * already asked the server for the home page and library without an account, so they need it.
 */
@Composable
internal fun JellyfinSignIn(colorScheme: ColorScheme) {
    DisposableEffect(Unit) {
        onDispose {
            if (JellyfinAccount.hasAccount) {
                // The onboarding's sign-in button also asks for the account dialog; this screen already was it.
                UiState.showSignIn = false
                reloadForJellyfinAccount()
            }
        }
    }
    Box(
        Modifier.fillMaxSize().background(colorScheme.surfaceContainer),
        contentAlignment = Alignment.Center,
    ) {
        JellyfinAccountCard(colorScheme) {
            JellyfinAccountScreen(onNavigateBack = null, onSignOut = {})
        }
    }
}

@Composable
private fun JellyfinAccountCard(
    colorScheme: ColorScheme,
    content: @Composable () -> Unit,
) {
    Card(
        modifier =
            Modifier
                .padding(16.dp)
                .widthIn(max = 640.dp)
                .fillMaxWidth()
                .heightIn(max = 760.dp)
                .fillMaxHeight(),
        shape = RoundedCornerShape(32.dp),
        colors = CardDefaults.cardColors(containerColor = colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 8.dp),
    ) {
        content()
    }
}

/**
 * Signs out of Jellyfin. Playback stops first, as on Android: the sign-in screen replaces the app, and the song's stream
 * and its playback reports need the token that signing out revokes.
 */
internal suspend fun signOutOfJellyfin() {
    PlayerState.stop()
    Jellyfin.api.logout()
}

private fun reloadForJellyfinAccount() {
    AuthState.fetchAccountInfo()
    SongLikeState.refreshLikesFromRemoteAsync()
    PlayerState.refreshHistory()
    HomeState.fetchHomeData()
    LibraryContentState.fetchLibraryData(force = true)
}

/**
 * Reports desktop playback to the server. The desktop player switches its playback instance before it publishes the
 * new song, so an instance only counts once the song it plays is the current one; until then the old pair stands.
 */
internal fun CoroutineScope.launchJellyfinPlaybackReporter(player: MusicPlayer): Job =
    launch {
        val playbacks = MutableStateFlow(JellyfinPlaybackInstance(player.currentSong.value, player.currentPlaybackInstanceId))
        launch {
            combine(player.currentSong, player.currentPlaybackResource, player.currentPosition) { song, resource, _ ->
                song to resource?.videoId
            }.collect { (song, resourceId) ->
                when {
                    song == null -> playbacks.value = JellyfinPlaybackInstance(null, 0L)
                    song.id == resourceId -> playbacks.value = JellyfinPlaybackInstance(song, player.currentPlaybackInstanceId)
                }
            }
        }
        JellyfinPlaybackReporter().observe(playbacks, player.currentSong, player.isPlaying, player.currentPosition)
    }
