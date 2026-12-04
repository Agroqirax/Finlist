/**
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.shared.utils

import com.metrolist.shared.jellyfin.JellyfinFork // jellyfin-fork
import java.io.File

object XdgUtils {
    fun getXdgDataHome(): File = portable("data") ?: forkHome(getSystemXdgDataHome()) // jellyfin-fork

    /** The user's real data home, for desktop integration that must stay visible to the system in portable mode. */
    fun getSystemXdgDataHome(): File = xdgHome("XDG_DATA_HOME", ".local/share")

    fun getXdgCacheHome(): File = portable("cache") ?: forkHome(xdgHome("XDG_CACHE_HOME", ".cache")) // jellyfin-fork

    fun getXdgStateHome(): File = portable("state") ?: forkHome(getSystemXdgStateHome()) // jellyfin-fork

    /** The user's real state home, for data that must not live on portable media. */
    fun getSystemXdgStateHome(): File = xdgHome("XDG_STATE_HOME", ".local/state")

    fun getXdgConfigHome(): File = portable("config") ?: forkHome(xdgHome("XDG_CONFIG_HOME", ".config")) // jellyfin-fork

    private fun portable(name: String): File? = PortableMode.directory?.let { File(it, name) }

    // jellyfin-fork: keeps the fork's files apart from upstream Metrolist's; see JellyfinFork.DESKTOP_DATA_DIR
    private fun forkHome(home: File): File = File(home, JellyfinFork.DESKTOP_DATA_DIR)

    private fun xdgHome(
        variable: String,
        fallback: String,
    ): File {
        val env = System.getenv(variable)
        return if (env != null && File(env).isAbsolute) {
            File(env)
        } else {
            File(System.getProperty("user.home"), fallback)
        }
    }
}
