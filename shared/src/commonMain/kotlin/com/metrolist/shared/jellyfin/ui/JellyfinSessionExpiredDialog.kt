package com.metrolist.shared.jellyfin.ui

import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.action_login
import com.metrolist.shared.generated.resources.action_not_now
import com.metrolist.shared.generated.resources.jellyfin_session_expired_message
import com.metrolist.shared.generated.resources.jellyfin_session_expired_title
import com.metrolist.shared.jellyfin.JellyfinSession
import com.metrolist.shared.ui.components.AlertDialog
import com.metrolist.shared.ui.components.PopupVisibility
import org.jetbrains.compose.resources.stringResource

/** Asks the user to sign in again after the server stopped accepting this device's sign-in. */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun JellyfinSessionExpiredDialog(onSignIn: () -> Unit) {
    val expired by JellyfinSession.expired.collectAsState()
    PopupVisibility(visible = expired) {
        AlertDialog(
            onDismissRequest = JellyfinSession::dismissExpiredNotice,
            title = { Text(stringResource(Res.string.jellyfin_session_expired_title)) },
            text = { Text(stringResource(Res.string.jellyfin_session_expired_message)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        JellyfinSession.dismissExpiredNotice()
                        onSignIn()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(Res.string.action_login))
                }
            },
            dismissButton = {
                TextButton(onClick = JellyfinSession::dismissExpiredNotice, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(Res.string.action_not_now))
                }
            },
        )
    }
}
