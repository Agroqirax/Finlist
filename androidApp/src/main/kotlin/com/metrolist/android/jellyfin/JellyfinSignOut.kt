package com.metrolist.android.jellyfin

import android.content.Context
import android.content.Intent
import com.metrolist.android.playback.PlayerConnection
import com.metrolist.android.utils.startActivitySafely
import com.metrolist.shared.jellyfin.Jellyfin

/**
 * Signs out of Jellyfin and restarts the app, as upstream does after a YouTube logout, so no screen keeps the old
 * account's data. Playback stops first, as when the player is closed: the restart ends the activity but not the
 * playback service, and the queue would keep streaming with the old account's token.
 */
internal suspend fun Context.signOutOfJellyfinAndRestart(playerConnection: PlayerConnection?) {
    playerConnection?.stop()
    Jellyfin.api.logout()
    restartForJellyfinAccount()
}

/** Restarts the app's task, so every screen and view model starts again for the account that is now signed in, or for none. */
internal fun Context.restartForJellyfinAccount() {
    packageManager
        .getLaunchIntentForPackage(packageName)
        ?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK) }
        ?.let(::startActivitySafely)
}
