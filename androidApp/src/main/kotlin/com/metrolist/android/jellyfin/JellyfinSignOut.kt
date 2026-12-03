package com.metrolist.android.jellyfin

import android.content.Context
import android.content.Intent
import com.metrolist.android.utils.startActivitySafely
import com.metrolist.shared.jellyfin.Jellyfin

/** Signs out of Jellyfin and restarts the app, as upstream does after a YouTube logout, so no screen keeps the old account's data. */
internal suspend fun Context.signOutOfJellyfinAndRestart() {
    Jellyfin.api.logout()
    packageManager
        .getLaunchIntentForPackage(packageName)
        ?.apply { addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK) }
        ?.let(::startActivitySafely)
}
