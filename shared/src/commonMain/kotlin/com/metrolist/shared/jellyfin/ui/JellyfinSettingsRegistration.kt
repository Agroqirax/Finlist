@file:Suppress("FunctionName")

package com.metrolist.shared.jellyfin.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.jellyfin_logout_confirm
import com.metrolist.shared.generated.resources.jellyfin_only
import com.metrolist.shared.generated.resources.jellyfin_only_description
import com.metrolist.shared.generated.resources.jellyfin_privacy
import com.metrolist.shared.generated.resources.jellyfin_server
import com.metrolist.shared.generated.resources.jellyfin_settings_description
import com.metrolist.shared.generated.resources.jellyfin_settings_title
import com.metrolist.shared.generated.resources.jellyfin_sign_in
import com.metrolist.shared.generated.resources.jellyfin_sign_in_description
import com.metrolist.shared.generated.resources.jellyfin_signed_in_as
import com.metrolist.shared.generated.resources.logout
import com.metrolist.shared.jellyfin.Jellyfin
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.settings.SettingsPageId
import com.metrolist.shared.ui.settings.SettingsTone
import com.metrolist.shared.ui.settings.SettingsUiRegistryBuilder
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun SettingsUiRegistryBuilder.registerJellyfinSettings() {
    val settings = Settings.shared
    val api = Jellyfin.api
    val scope = rememberCoroutineScope()
    val controller = remember(scope) { JellyfinLoginController(scope) }
    page(
        id = SettingsPageId.JELLYFIN,
        title = stringResource(Res.string.jellyfin_settings_title),
        subtitle = stringResource(Res.string.jellyfin_settings_description),
        icon = MetrolistIcons.Outlined.LibraryMusic,
        tone = SettingsTone.PURPLE,
    ) {
        if (api.isLoggedIn) {
            group("jellyfinServer", stringResource(Res.string.jellyfin_server)) {
                val serverTitle = settings.jellyfinServerName.ifBlank { settings.jellyfinServerUrl }
                custom(id = "jellyfinAccount", title = serverTitle) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
                        Text(serverTitle, style = MaterialTheme.typography.titleMedium)
                        Text(
                            stringResource(Res.string.jellyfin_signed_in_as, settings.jellyfinUserName),
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            settings.jellyfinServerUrl,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                action(
                    id = "jellyfinLogout",
                    title = stringResource(Res.string.logout),
                    confirmationMessage = stringResource(Res.string.jellyfin_logout_confirm),
                    onClick = controller::logout,
                )
            }
        } else {
            group("jellyfinSignIn", stringResource(Res.string.jellyfin_sign_in)) {
                custom(
                    id = "jellyfinLogin",
                    title = stringResource(Res.string.jellyfin_sign_in),
                    description = stringResource(Res.string.jellyfin_sign_in_description),
                ) {
                    JellyfinLoginContent(controller)
                }
            }
        }
        group("jellyfinPrivacy", stringResource(Res.string.jellyfin_privacy)) {
            switch(
                id = "jellyfinOnly",
                title = stringResource(Res.string.jellyfin_only),
                description = stringResource(Res.string.jellyfin_only_description),
                checked = settings.jellyfinOnly,
            ) { settings.jellyfinOnly = it }
        }
    }
}
