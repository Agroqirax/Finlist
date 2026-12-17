package com.metrolist.android.jellyfin

import androidx.compose.runtime.Composable
import com.metrolist.android.ui.screens.settings.SettingsSubScreenGroup
import com.metrolist.shared.jellyfin.JellyfinFork

/**
 * Upstream's [SettingsSubScreenGroup] for a group that only configures YouTube features, so Finlist shows nothing.
 * Settings screens swap the call's name and keep upstream's block as is, which keeps merges small.
 */
@Composable
internal fun YouTubeOnlySettingsGroup(
    title: String? = null,
    content: @Composable () -> Unit,
) {
    if (JellyfinFork.youTubeFeatures) SettingsSubScreenGroup(title = title, content = content)
}
