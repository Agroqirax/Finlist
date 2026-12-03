package com.metrolist.shared.jellyfin

import com.metrolist.shared.settings.Settings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Tracks a sign-in the server stopped accepting, for example after the user revoked this device or changed their
 * password. The token is dropped so the app stops retrying with it, but the server, user and library stay: signing in
 * again as the same user picks up where it left off.
 */
object JellyfinSession {
    private val _expired = MutableStateFlow(false)
    val expired: StateFlow<Boolean> = _expired.asStateFlow()

    internal fun expire(settings: Settings) {
        settings.jellyfinAccessToken = ""
        _expired.value = true
    }

    fun dismissExpiredNotice() {
        _expired.value = false
    }
}
