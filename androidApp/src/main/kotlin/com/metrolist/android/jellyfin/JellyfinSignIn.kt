package com.metrolist.android.jellyfin

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import com.metrolist.android.ui.theme.MetrolistTheme
import com.metrolist.android.utils.isAndroidTv
import com.metrolist.shared.jellyfin.LocalJellyfinNetworkPermission
import com.metrolist.shared.jellyfin.ui.JellyfinAccountScreen
import com.metrolist.shared.ui.LocalIsTv

/**
 * The sign-in screen shown in place of the app while this install has no Jellyfin account. Jellyfin has no anonymous
 * mode, unlike YouTube Music, so nothing in the app works without one. Keeping the app out of composition until
 * sign-in also means its screens and view models first load for the signed-in user, with nothing to refresh. Once a
 * sign-in succeeds, `JellyfinAccount.hasAccount` turns true and the activity shows the app instead.
 */
@Composable
internal fun JellyfinSignIn() {
    val context = LocalContext.current
    val tvDevice = remember(context) { context.isAndroidTv() }
    CompositionLocalProvider(
        LocalIsTv provides tvDevice,
        LocalJellyfinNetworkPermission provides rememberLocalNetworkPermission(),
    ) {
        MetrolistTheme {
            JellyfinAccountScreen(onNavigateBack = null, onSignOut = {})
        }
    }
}
