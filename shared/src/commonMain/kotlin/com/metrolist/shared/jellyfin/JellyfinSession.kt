package com.metrolist.shared.jellyfin

import com.metrolist.shared.auth.YouTubeSessionState
import com.metrolist.shared.settings.Settings

/**
 * Handles a sign-in the server stopped accepting, for example after the user revoked this device or changed their
 * password. The token is dropped so the app stops retrying with it, but the server, user and library stay: signing in
 * again as the same user picks up where it left off. Upstream's expired-session dialog asks the user to sign in again;
 * its text is overridden in shared/jellyfin-string-overrides.xml.
 */
object JellyfinSession {
    internal fun expire(settings: Settings) {
        settings.jellyfinAccessToken = ""
        YouTubeSessionState.notifyExpiredSession()
    }
}
