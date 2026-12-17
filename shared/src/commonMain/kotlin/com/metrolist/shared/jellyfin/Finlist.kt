package com.metrolist.shared.jellyfin

/**
 * The fork's name and home for upstream code that names the app outside the string catalogs: service integrations,
 * system audio and keyring labels, folders and links. UI text gets the name from the catalogs instead.
 */
object Finlist {
    const val NAME = "Finlist"
    private const val REPOSITORY = "Agroqirax/Finlist"
    const val REPOSITORY_URL = "https://github.com/$REPOSITORY"

    /** GitHub's API for this repository; the updaters read its releases. They stay off until it publishes releases. */
    const val REPOSITORY_API_URL = "https://api.github.com/repos/$REPOSITORY"
    const val ISSUES_URL = "$REPOSITORY_URL/issues"
    const val PRIVACY_URL = "$REPOSITORY_URL/blob/main/PRIVACY.md"
    const val LICENSE_URL = "$REPOSITORY_URL/blob/main/LICENSE"
}
