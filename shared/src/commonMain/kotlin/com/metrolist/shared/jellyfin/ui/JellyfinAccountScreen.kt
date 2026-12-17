package com.metrolist.shared.jellyfin.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.action_logout
import com.metrolist.shared.generated.resources.back
import com.metrolist.shared.generated.resources.cancel
import com.metrolist.shared.generated.resources.jellyfin_account
import com.metrolist.shared.generated.resources.jellyfin_certificate_pinned
import com.metrolist.shared.generated.resources.jellyfin_certificate_pinned_description
import com.metrolist.shared.generated.resources.jellyfin_logout_confirm
import com.metrolist.shared.generated.resources.jellyfin_sign_in
import com.metrolist.shared.generated.resources.jellyfin_sign_in_description
import com.metrolist.shared.generated.resources.jellyfin_signed_in_as
import com.metrolist.shared.jellyfin.Jellyfin
import com.metrolist.shared.jellyfin.JellyfinCertificatePin
import com.metrolist.shared.jellyfin.formatFingerprint
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.components.AlertDialog
import com.metrolist.shared.ui.components.PopupVisibility
import com.metrolist.shared.ui.components.images.AsyncImage
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.utils.verticalScrollWithDrag
import org.jetbrains.compose.resources.stringResource

/**
 * Takes the place of upstream's YouTube login screen: Jellyfin sign-in while signed out, the account and sign-out while
 * signed in. [onSignOut] runs the platform's sign-out, which restarts the app as upstream does after a logout.
 *
 * [onSignedIn] runs once a sign-in started here succeeds; by default it leaves the screen. Without [onNavigateBack] it
 * is the sign-in gate shown before the app while the install has no account, and the platform replaces it with the app.
 * Inside the app, Android restarts instead: Jellyfin sign-ins don't change the session that upstream's screens reload
 * on, so nothing loaded with the expired or previous session would refresh by itself.
 */
@OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun JellyfinAccountScreen(
    onNavigateBack: (() -> Unit)?,
    onSignOut: () -> Unit,
    onSignedIn: () -> Unit = { onNavigateBack?.invoke() },
    bottomContentPadding: Dp = 0.dp,
) {
    val scope = rememberCoroutineScope()
    val controller = remember(scope) { JellyfinLoginController(scope) }
    val signedIn = JellyfinAccount.isSignedIn
    val openedSignedIn = remember { signedIn }
    var confirmSignOut by remember { mutableStateOf(false) }

    LaunchedEffect(signedIn) {
        if (signedIn && !openedSignedIn) onSignedIn()
    }

    Scaffold(
        modifier = Modifier.imePadding(),
        topBar = {
            LargeTopAppBar(
                title = { Text(stringResource(if (signedIn) Res.string.jellyfin_account else Res.string.jellyfin_sign_in)) },
                navigationIcon = {
                    if (onNavigateBack != null) {
                        IconButton(onClick = onNavigateBack, shapes = IconButtonDefaults.shapes()) {
                            Icon(MetrolistIcons.AutoMirrored.Filled.ArrowBack, stringResource(Res.string.back))
                        }
                    }
                },
            )
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding), contentAlignment = Alignment.TopCenter) {
            Column(
                Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .verticalScrollWithDrag(rememberScrollState())
                    .padding(vertical = 16.dp)
                    .padding(bottom = bottomContentPadding),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                if (signedIn) {
                    AccountCard()
                    PinnedCertificateSwitch()
                    Button(
                        onClick = { confirmSignOut = true },
                        modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
                        colors =
                            ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.errorContainer,
                                contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            ),
                        shapes = ButtonDefaults.shapes(),
                    ) {
                        Text(stringResource(Res.string.action_logout))
                    }
                } else {
                    Text(
                        stringResource(Res.string.jellyfin_sign_in_description),
                        modifier = Modifier.padding(horizontal = 16.dp),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    JellyfinLoginContent(controller)
                }
            }
        }
    }

    PopupVisibility(visible = confirmSignOut) {
        AlertDialog(
            onDismissRequest = { confirmSignOut = false },
            title = { Text(stringResource(Res.string.jellyfin_logout_confirm)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        confirmSignOut = false
                        onSignOut()
                    },
                    shapes = ButtonDefaults.shapes(),
                ) {
                    Text(stringResource(Res.string.action_logout), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmSignOut = false }, shapes = ButtonDefaults.shapes()) {
                    Text(stringResource(Res.string.cancel))
                }
            },
        )
    }
}

/** The trust toggle for a pinned self-signed certificate. Turning it off and on again in one visit restores the same pin. */
@Composable
private fun PinnedCertificateSwitch() {
    val pin = remember { JellyfinCertificatePin.host to JellyfinCertificatePin.sha256 }
    if (pin.second.isBlank()) return
    var trusted by remember { mutableStateOf(true) }
    ListItem(
        headlineContent = { Text(stringResource(Res.string.jellyfin_certificate_pinned)) },
        supportingContent = {
            Text(stringResource(Res.string.jellyfin_certificate_pinned_description, formatFingerprint(pin.second)))
        },
        trailingContent = {
            Switch(
                checked = trusted,
                onCheckedChange = { checked ->
                    trusted = checked
                    if (checked) {
                        Settings.shared.jellyfinCertificatePinHost = pin.first
                        Settings.shared.jellyfinCertificatePin = pin.second
                    } else {
                        JellyfinCertificatePin.clear()
                    }
                },
            )
        },
        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
        modifier = Modifier.padding(horizontal = 8.dp),
    )
}

@Composable
private fun AccountCard() {
    val colorScheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = colorScheme.surfaceContainer,
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(56.dp).clip(CircleShape).background(colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                val imageUrl = JellyfinAccount.imageUrl
                if (imageUrl.isNotBlank()) {
                    AsyncImage(url = imageUrl, modifier = Modifier.fillMaxSize(), shape = CircleShape)
                } else {
                    Icon(MetrolistIcons.Outlined.AccountCircle, null, tint = colorScheme.onPrimary, modifier = Modifier.size(32.dp))
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(Res.string.jellyfin_signed_in_as, JellyfinAccount.name),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    JellyfinAccount.serverName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    Jellyfin.api.serverUrl,
                    style = MaterialTheme.typography.bodySmall,
                    color = colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
