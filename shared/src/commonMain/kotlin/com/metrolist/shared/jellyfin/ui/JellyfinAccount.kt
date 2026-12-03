package com.metrolist.shared.jellyfin.ui

import com.metrolist.shared.jellyfin.Jellyfin
import com.metrolist.shared.settings.Settings

/** The signed-in Jellyfin user, in the shape upstream's account button and menu read the Google account. Blank when signed out. */
object JellyfinAccount {
    val isSignedIn: Boolean get() = Jellyfin.api.isLoggedIn

    val name: String get() = if (isSignedIn) Jellyfin.api.userName else ""

    val serverName: String
        get() = if (isSignedIn) Settings.shared.run { jellyfinServerName.ifBlank { jellyfinServerUrl } } else ""

    val imageUrl: String get() = if (isSignedIn) Jellyfin.api.userImageUrl else ""
}
