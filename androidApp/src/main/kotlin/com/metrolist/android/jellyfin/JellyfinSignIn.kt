package com.metrolist.android.jellyfin

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import com.metrolist.android.onboarding.OnboardingContent
import com.metrolist.android.ui.theme.MetrolistTheme
import com.metrolist.android.utils.isAndroidTv
import com.metrolist.shared.jellyfin.LocalJellyfinNetworkPermission
import com.metrolist.shared.jellyfin.ui.JellyfinOnboardingSignIn
import com.metrolist.shared.jellyfin.ui.jellyfinSignInPage
import com.metrolist.shared.ui.LocalIsTv

/**
 * The sign-in screen shown in place of the app while this install has no Jellyfin account, after signing out or when
 * onboarding finished without one. Jellyfin has no anonymous mode, unlike YouTube Music, so nothing in the app works
 * without one. It is onboarding's sign-in step on its own. Keeping the app out of composition until sign-in also means
 * its screens and view models first load for the signed-in user, with nothing to refresh. Once a sign-in succeeds,
 * `JellyfinAccount.hasAccount` turns true and the activity shows the app instead.
 */
@Composable
internal fun JellyfinSignIn() {
    val context = LocalContext.current
    val tvDevice = remember(context) { context.isAndroidTv() }
    DisposableEffect(Unit) { onDispose { JellyfinOnboardingSignIn.finish() } }
    CompositionLocalProvider(
        LocalIsTv provides tvDevice,
        LocalJellyfinNetworkPermission provides rememberLocalNetworkPermission(),
    ) {
        MetrolistTheme {
            Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
                OnboardingContent(
                    content = jellyfinSignInPage(),
                    preferences = {},
                    accounts = emptyList(),
                    onLogin = {},
                    onRestore = {},
                )
            }
        }
    }
}
