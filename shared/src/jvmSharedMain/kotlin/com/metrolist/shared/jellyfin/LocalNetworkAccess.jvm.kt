package com.metrolist.shared.jellyfin

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.Inet6Address
import java.net.InetAddress
import java.net.UnknownHostException

internal actual suspend fun resolvesToLocalNetwork(host: String): Boolean =
    withContext(Dispatchers.IO) {
        try {
            InetAddress.getAllByName(host).any { it.isLocalNetworkAddress() }
        } catch (_: UnknownHostException) {
            false
        } catch (_: SecurityException) {
            false
        }
    }

private fun InetAddress.isLocalNetworkAddress(): Boolean =
    isSiteLocalAddress ||
        isLinkLocalAddress ||
        // Java's isSiteLocalAddress only knows the deprecated fec0::/10, so unique-local fc00::/7 is checked here.
        (this is Inet6Address && (address[0].toInt() and 0xFE) == 0xFC)
