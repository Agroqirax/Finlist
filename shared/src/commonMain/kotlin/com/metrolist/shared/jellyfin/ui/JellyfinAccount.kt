package com.metrolist.shared.jellyfin.ui

import com.metrolist.shared.jellyfin.Jellyfin
import com.metrolist.shared.settings.Settings

/** The signed-in Jellyfin user, in the shape upstream's account button and menu read the Google account. Blank when signed out. */
object JellyfinAccount {
    val isSignedIn: Boolean get() = Jellyfin.api.isLoggedIn

    /**
     * Whether this install belongs to a Jellyfin user. Unlike [isSignedIn] this stays true when the server stops
     * accepting the token, so the app keeps working from cache until the user signs in again; only signing out clears it.
     */
    val hasAccount: Boolean
        get() = Settings.shared.run { jellyfinServerUrl.isNotBlank() && jellyfinUserId.isNotBlank() }

    val name: String get() = if (isSignedIn) Jellyfin.api.userName else ""

    val serverName: String
        get() = if (isSignedIn) Settings.shared.run { jellyfinServerName.ifBlank { jellyfinServerUrl } } else ""

    val imageUrl: String get() = if (isSignedIn) Jellyfin.api.userImageUrl else ""
}
