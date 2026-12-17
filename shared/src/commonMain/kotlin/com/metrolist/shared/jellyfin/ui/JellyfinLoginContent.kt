package com.metrolist.shared.jellyfin.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldLineLimits
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.cancel
import com.metrolist.shared.generated.resources.connect
import com.metrolist.shared.generated.resources.jellyfin_certificate_fingerprint
import com.metrolist.shared.generated.resources.jellyfin_certificate_issued_to
import com.metrolist.shared.generated.resources.jellyfin_certificate_trust
import com.metrolist.shared.generated.resources.jellyfin_certificate_untrusted_description
import com.metrolist.shared.generated.resources.jellyfin_certificate_untrusted_title
import com.metrolist.shared.generated.resources.jellyfin_change_server
import com.metrolist.shared.generated.resources.jellyfin_error_insecure_remote
import com.metrolist.shared.generated.resources.jellyfin_error_local_network
import com.metrolist.shared.generated.resources.jellyfin_error_quick_connect
import com.metrolist.shared.generated.resources.jellyfin_error_sign_in
import com.metrolist.shared.generated.resources.jellyfin_error_unreachable
import com.metrolist.shared.generated.resources.jellyfin_quick_connect
import com.metrolist.shared.generated.resources.jellyfin_quick_connect_code
import com.metrolist.shared.generated.resources.jellyfin_quick_connect_waiting
import com.metrolist.shared.generated.resources.jellyfin_server_address
import com.metrolist.shared.generated.resources.jellyfin_server_address_hint
import com.metrolist.shared.generated.resources.jellyfin_sign_in
import com.metrolist.shared.generated.resources.password
import com.metrolist.shared.generated.resources.username
import com.metrolist.shared.jellyfin.JellyfinServerCertificate
import com.metrolist.shared.jellyfin.LocalJellyfinNetworkPermission
import org.jetbrains.compose.resources.stringResource

/**
 * Server address, then password or Quick Connect sign-in. Shown while no Jellyfin session exists. In onboarding the
 * page's own buttons connect and sign in ([withJellyfinSignIn]) and the page sets the margins, so [inOnboarding] leaves
 * out the buttons and the inset.
 */
@Composable
fun JellyfinLoginContent(
    controller: JellyfinLoginController,
    modifier: Modifier = Modifier,
    inOnboarding: Boolean = false,
) {
    Column(
        modifier = modifier.fillMaxWidth().padding(horizontal = if (inOnboarding) 0.dp else 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        when (controller.step) {
            JellyfinLoginStep.SERVER -> ServerStep(controller, actions = !inOnboarding)
            JellyfinLoginStep.CREDENTIALS -> CredentialsStep(controller, actions = !inOnboarding)
            JellyfinLoginStep.QUICK_CONNECT -> QuickConnectStep(controller, actions = !inOnboarding)
        }
        controller.untrustedCertificate?.let { UntrustedCertificateCard(controller, it) }
        controller.error?.let { error ->
            Text(
                text =
                    stringResource(
                        when (error) {
                            JellyfinLoginError.UNREACHABLE -> Res.string.jellyfin_error_unreachable
                            JellyfinLoginError.LOCAL_NETWORK -> Res.string.jellyfin_error_local_network
                            JellyfinLoginError.INSECURE_REMOTE -> Res.string.jellyfin_error_insecure_remote
                            JellyfinLoginError.SIGN_IN -> Res.string.jellyfin_error_sign_in
                            JellyfinLoginError.QUICK_CONNECT -> Res.string.jellyfin_error_quick_connect
                        },
                    ),
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun ServerStep(
    controller: JellyfinLoginController,
    actions: Boolean,
) {
    val localNetwork = LocalJellyfinNetworkPermission.current
    OutlinedTextField(
        state = controller.server,
        label = { Text(stringResource(Res.string.jellyfin_server_address)) },
        placeholder = { Text(stringResource(Res.string.jellyfin_server_address_hint)) },
        lineLimits = TextFieldLineLimits.SingleLine,
        enabled = !controller.busy,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
        onKeyboardAction = { controller.connect(localNetwork) },
        modifier = Modifier.fillMaxWidth(),
    )
    if (!actions) return
    BusyButton(
        text = stringResource(Res.string.connect),
        busy = controller.busy,
        enabled = controller.server.text.isNotBlank(),
        onClick = { controller.connect(localNetwork) },
    )
}

@Composable
private fun UntrustedCertificateCard(
    controller: JellyfinLoginController,
    certificate: JellyfinServerCertificate,
) {
    val localNetwork = LocalJellyfinNetworkPermission.current
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        contentColor = MaterialTheme.colorScheme.onErrorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(Res.string.jellyfin_certificate_untrusted_title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(Res.string.jellyfin_certificate_untrusted_description), style = MaterialTheme.typography.bodyMedium)
            Text(
                stringResource(Res.string.jellyfin_certificate_issued_to, certificate.subject, certificate.issuer),
                style = MaterialTheme.typography.bodySmall,
            )
            Text(stringResource(Res.string.jellyfin_certificate_fingerprint), style = MaterialTheme.typography.labelMedium)
            SelectionContainer {
                Text(certificate.displayFingerprint, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Button(onClick = { controller.trustCertificate(localNetwork) }) {
                    Text(stringResource(Res.string.jellyfin_certificate_trust))
                }
                TextButton(onClick = controller::dismissCertificate) { Text(stringResource(Res.string.cancel)) }
            }
        }
    }
}

@Composable
private fun CredentialsStep(
    controller: JellyfinLoginController,
    actions: Boolean,
) {
    ServerHeader(controller)
    OutlinedTextField(
        state = controller.username,
        label = { Text(stringResource(Res.string.username)) },
        lineLimits = TextFieldLineLimits.SingleLine,
        enabled = !controller.busy,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
        modifier = Modifier.fillMaxWidth(),
    )
    OutlinedSecureTextField(
        state = controller.password,
        label = { Text(stringResource(Res.string.password)) },
        textObfuscationMode = TextObfuscationMode.RevealLastTyped,
        enabled = !controller.busy,
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        onKeyboardAction = { controller.signIn() },
        modifier = Modifier.fillMaxWidth(),
    )
    if (!actions) return
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
        BusyButton(
            text = stringResource(Res.string.jellyfin_sign_in),
            busy = controller.busy,
            enabled = controller.username.text.isNotBlank(),
            onClick = controller::signIn,
        )
        if (controller.quickConnectAvailable) {
            OutlinedButton(onClick = controller::startQuickConnect, enabled = !controller.busy) {
                Text(stringResource(Res.string.jellyfin_quick_connect))
            }
        }
    }
}

@Composable
private fun QuickConnectStep(
    controller: JellyfinLoginController,
    actions: Boolean,
) {
    ServerHeader(controller)
    Text(stringResource(Res.string.jellyfin_quick_connect_code), style = MaterialTheme.typography.bodyMedium)
    controller.quickConnectCode?.let { code ->
        Text(code, style = MaterialTheme.typography.displaySmall, color = MaterialTheme.colorScheme.primary)
    }
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
        Text(
            stringResource(Res.string.jellyfin_quick_connect_waiting),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    if (actions) TextButton(onClick = controller::cancelQuickConnect) { Text(stringResource(Res.string.cancel)) }
}

@Composable
private fun ServerHeader(controller: JellyfinLoginController) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.weight(1f)) {
            controller.serverInfo?.serverName?.let { Text(it, style = MaterialTheme.typography.titleMedium) }
            Text(
                controller.server.text.toString(),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        TextButton(onClick = controller::changeServer) { Text(stringResource(Res.string.jellyfin_change_server)) }
    }
}

@Composable
private fun BusyButton(
    text: String,
    busy: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Button(onClick = onClick, enabled = enabled && !busy) {
        if (busy) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = MaterialTheme.colorScheme.onPrimary,
            )
        } else {
            Text(text)
        }
    }
}
