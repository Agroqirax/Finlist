package com.metrolist.shared.jellyfin.ui

import androidx.compose.runtime.Composable
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.jellyfin_server_only
import com.metrolist.shared.generated.resources.jellyfin_server_only_active
import com.metrolist.shared.generated.resources.jellyfin_server_only_description
import com.metrolist.shared.generated.resources.jellyfin_server_only_group
import com.metrolist.shared.jellyfin.JellyfinServerOnly
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.settings.SettingsControl
import com.metrolist.shared.ui.settings.SettingsGroupRegistration
import com.metrolist.shared.ui.settings.SettingsItemRegistration
import com.metrolist.shared.ui.settings.SettingsPageId
import com.metrolist.shared.ui.settings.SettingsPageRegistration
import com.metrolist.shared.ui.settings.SettingsUiRegistry
import org.jetbrains.compose.resources.stringResource

private const val SERVER_ONLY_ID = "jellyfinServerOnly"

/** Pages where every setting concerns another service. Links to them are greyed out too. */
private val servicePageIds =
    setOf(
        SettingsPageId.DISCORD,
        SettingsPageId.SCROBBLING,
        SettingsPageId.LISTEN_TOGETHER,
        SettingsPageId.LYRICS_SOURCES,
        SettingsPageId.LYRICS_AI_TRANSLATION,
        SettingsPageId.LYRICS_AI_SETUP,
    )

/** Groups and items on other pages that concern another service. */
private val serviceSettingIds =
    mapOf(
        SettingsPageId.CONTENT to setOf("artistSources"),
        SettingsPageId.FONTS to setOf("downloads"),
        SettingsPageId.PLAYER_ARTWORK to setOf("animatedCovers", "sources", "artistArtwork"),
        SettingsPageId.PRIVACY to setOf("sentry"),
    )

/** The updater only talks to GitHub, so its page is left out rather than shown inert. */
private val hiddenPageIds = setOf(SettingsPageId.UPDATES)

/** Adds the Jellyfin-only switch to the top of the Privacy page and greys out what it turns off. */
@Composable
internal fun SettingsUiRegistry.withJellyfinServerOnlySetting(): SettingsUiRegistry {
    val settings = Settings.shared
    val toggle =
        SettingsGroupRegistration(
            id = SERVER_ONLY_ID,
            title = stringResource(Res.string.jellyfin_server_only_group),
            items =
                listOf(
                    SettingsItemRegistration(
                        id = SERVER_ONLY_ID,
                        title = stringResource(Res.string.jellyfin_server_only),
                        description = stringResource(Res.string.jellyfin_server_only_description),
                        control = SettingsControl.SWITCH,
                        checked = settings.jellyfinServerOnly,
                        onCheckedChange = { settings.jellyfinServerOnly = it },
                    ),
                ),
        )
    return copy(
        pages = pages.map { page -> if (page.id == SettingsPageId.PRIVACY) page.copy(groups = listOf(toggle) + page.groups) else page },
    ).withServicesOffWhileServerOnly()
}

/** Greys out settings for other services while only the Jellyfin server may be used. Settings pins their values. */
@Composable
internal fun SettingsUiRegistry.withServicesOffWhileServerOnly(): SettingsUiRegistry {
    if (!JellyfinServerOnly.isOn) return this
    val reason = stringResource(Res.string.jellyfin_server_only_active)
    return copy(
        rootGroups = rootGroups.map { it.copy(pages = it.pages - hiddenPageIds) },
        pages = pages.filterNot { it.id in hiddenPageIds }.map { it.withServicesOff(reason) },
    )
}

private fun SettingsPageRegistration.withServicesOff(reason: String): SettingsPageRegistration {
    if (id in servicePageIds) {
        return copy(
            subtitle = reason,
            groups = groups.mapIndexed { index, group -> group.copy(enabled = false, footer = if (index == 0) reason else group.footer) },
        )
    }
    val ids = serviceSettingIds[id].orEmpty()
    return copy(
        groups =
            groups.map { group ->
                if (group.id in ids) {
                    group.copy(enabled = false, footer = reason)
                } else {
                    group.copy(items = group.items.map { if (it.isService(ids)) it.copy(enabled = false, description = reason) else it })
                }
            },
    )
}

private fun SettingsItemRegistration.isService(ids: Set<String>): Boolean = id in ids || destination in servicePageIds
