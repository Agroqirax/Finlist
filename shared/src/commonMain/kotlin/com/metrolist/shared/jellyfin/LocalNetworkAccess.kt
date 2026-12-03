package com.metrolist.shared.jellyfin

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * Access to servers on the local network, which Android 17+ puts behind a runtime permission. A server reached
 * through split-horizon DNS looks public by name but resolves to a LAN address, so callers resolve the host first.
 */
interface LocalNetworkPermission {
    val isGranted: Boolean

    /** Shows the system prompt and returns whether access was granted. */
    suspend fun request(): Boolean
}

/** Provided by platforms that gate local network access; null where no permission is needed. */
val LocalJellyfinNetworkPermission = staticCompositionLocalOf<LocalNetworkPermission?> { null }

/** Whether [host] resolves to a private, link-local or unique-local address. False when it can't be resolved. */
internal expect suspend fun resolvesToLocalNetwork(host: String): Boolean
