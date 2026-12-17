package com.metrolist.shared.jellyfin.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.back
import com.metrolist.shared.generated.resources.cancel
import com.metrolist.shared.generated.resources.connect
import com.metrolist.shared.generated.resources.jellyfin_onboarding_sign_in_description
import com.metrolist.shared.generated.resources.jellyfin_onboarding_sign_in_title
import com.metrolist.shared.generated.resources.jellyfin_onboarding_signed_in_description
import com.metrolist.shared.generated.resources.jellyfin_quick_connect
import com.metrolist.shared.generated.resources.jellyfin_sign_in
import com.metrolist.shared.generated.resources.onboarding_restore_backup
import com.metrolist.shared.generated.resources.onboarding_settings_hint
import com.metrolist.shared.jellyfin.LocalJellyfinNetworkPermission
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.ui.icons.MetrolistIcons
import com.metrolist.shared.ui.onboarding.OnboardingPage
import com.metrolist.shared.ui.onboarding.OnboardingPageContent
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import org.jetbrains.compose.resources.stringResource

/*
 * Sign-in as the last onboarding step. Jellyfin has no anonymous mode, so the page where upstream offers a YouTube Music
 * login signs in to the server instead, and its bottom buttons drive the sign-in. Once signed in it becomes upstream's
 * "You're all set" page again. The screen shown after signing out is the same page on its own.
 */

/**
 * The sign-in in progress. Upstream builds a page's buttons and its content in separate functions, so both read the
 * controller from here instead of from one composition. A finished sign-in drops it, so the next one starts empty.
 */
object JellyfinOnboardingSignIn {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var current: JellyfinLoginController? = null

    val controller: JellyfinLoginController
        get() = current ?: JellyfinLoginController(scope).also { current = it }

    fun finish() {
        current = null
    }
}

/** Turns upstream's finish page into the sign-in page until an account exists. Other pages pass through. */
@Composable
fun OnboardingPageContent.withJellyfinSignIn(): OnboardingPageContent {
    if (page != OnboardingPage.FINISH) return this
    if (JellyfinAccount.hasAccount) {
        return copy(
            description =
                stringResource(
                    Res.string.jellyfin_onboarding_signed_in_description,
                    Settings.shared.jellyfinUserName,
                    Settings.shared.jellyfinServerName,
                ),
        )
    }
    val controller = JellyfinOnboardingSignIn.controller
    val localNetwork = LocalJellyfinNetworkPermission.current
    val signInPage =
        copy(
            title = stringResource(Res.string.jellyfin_onboarding_sign_in_title),
            description = stringResource(Res.string.jellyfin_onboarding_sign_in_description),
            icon = MetrolistIcons.AutoMirrored.Filled.Login,
            isWorking = isWorking || controller.busy,
            secondaryLabel = null,
            onSecondary = null,
        )
    return when (controller.step) {
        JellyfinLoginStep.SERVER -> {
            signInPage.copy(primaryLabel = stringResource(Res.string.connect), onPrimary = { controller.connect(localNetwork) })
        }

        JellyfinLoginStep.CREDENTIALS -> {
            signInPage.copy(
                primaryLabel = stringResource(Res.string.jellyfin_sign_in),
                onPrimary = controller::signIn,
                secondaryLabel = stringResource(Res.string.jellyfin_quick_connect).takeIf { controller.quickConnectAvailable },
                onSecondary = controller::startQuickConnect.takeIf { controller.quickConnectAvailable },
            )
        }

        // Quick Connect stays busy while it waits for approval, so only cancelling is offered.
        JellyfinLoginStep.QUICK_CONNECT -> {
            signInPage.copy(
                primaryLabel = stringResource(Res.string.cancel),
                onPrimary = controller::cancelQuickConnect,
                isWorking = isWorking,
            )
        }
    }
}

/**
 * The sign-in page's content: the server and credential fields, then, once signed in, upstream's restore option.
 * [onRestore] is null on the screen shown after signing out, which leaves as soon as an account exists.
 */
@OptIn(ExperimentalMaterial3ExpressiveApi::class)
@Composable
fun JellyfinOnboardingSignInContent(
    onRestore: (() -> Unit)?,
    enabled: Boolean = true,
) {
    val signedIn = JellyfinAccount.hasAccount
    LaunchedEffect(signedIn) {
        if (signedIn) JellyfinOnboardingSignIn.finish()
    }
    if (!signedIn) {
        JellyfinLoginContent(JellyfinOnboardingSignIn.controller, Modifier.padding(top = 16.dp), inOnboarding = true)
        return
    }
    Column(Modifier.fillMaxWidth().padding(top = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        onRestore?.let { restore ->
            OutlinedButton(
                onClick = restore,
                enabled = enabled,
                modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                shapes = ButtonDefaults.shapes(),
            ) {
                Icon(MetrolistIcons.Outlined.SettingsBackupRestore, contentDescription = null)
                Text(stringResource(Res.string.onboarding_restore_backup), modifier = Modifier.padding(start = 10.dp))
            }
        }
        Text(
            stringResource(Res.string.onboarding_settings_hint),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 12.dp),
        )
    }
}

/** The sign-in page on its own, for the screen shown after signing out: no other steps, no way back. */
@Composable
fun jellyfinSignInPage(): OnboardingPageContent =
    OnboardingPageContent(
        page = OnboardingPage.FINISH,
        title = "",
        description = "",
        icon = MetrolistIcons.AutoMirrored.Filled.Login,
        step = 1,
        stepCount = 1,
        primaryLabel = "",
        secondaryLabel = null,
        isWorking = false,
        error = null,
        backLabel = stringResource(Res.string.back),
        onPrimary = {},
        onSecondary = null,
        onBack = null,
    ).withJellyfinSignIn()
