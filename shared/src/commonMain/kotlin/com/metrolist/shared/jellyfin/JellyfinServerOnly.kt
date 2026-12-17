package com.metrolist.shared.jellyfin

import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.jellyfin_server_only_active
import com.metrolist.shared.playlistimport.AmazonMusicPlaylistImporter
import com.metrolist.shared.playlistimport.ImportSourceType
import com.metrolist.shared.playlistimport.TidalPlaylistImporter
import com.metrolist.shared.settings.Settings
import com.metrolist.shared.utils.Logger
import kotlinx.atomicfu.locks.SynchronizedObject
import kotlinx.atomicfu.locks.synchronized
import org.jetbrains.compose.resources.getString

/**
 * The privacy setting that limits Finlist to the Jellyfin server. Features that reach another service check [isOn]
 * before they fetch, and their settings are pinned off while it is on (`whileServerOnly` in Settings). The shared HTTP
 * client backs those checks up with [allowsHost]: it refuses any other host and logs it, so a missed check shows up in
 * the log instead of sending the request. Devices on the local network (casting, DLNA, FCast, Device Connect) stay
 * reachable.
 */
object JellyfinServerOnly {
    private const val TAG = "JellyfinServerOnly"

    val isOn: Boolean get() = Settings.shared.jellyfinServerOnly

    private val lock = SynchronizedObject()
    private var signInHost: String? = null
    private val reportedHosts = mutableSetOf<String>()

    /** Lets the sign-in screen reach a server before it becomes the saved one. */
    fun allowSignIn(host: String) {
        synchronized(lock) { signInHost = host.normalizedHost() }
    }

    fun allowsHost(host: String): Boolean {
        if (!isOn) return true
        val normalized = host.normalizedHost()
        return isJellyfinServerHost(normalized) ||
            synchronized(lock) { normalized == signInHost } ||
            isLocalNetworkName(normalized)
    }

    /** Logs [host] the first time a request to it is refused. */
    fun reportBlocked(host: String) {
        val normalized = host.normalizedHost()
        if (synchronized(lock) { reportedHosts.add(normalized) }) {
            Logger.w(TAG, "Blocked a request to $normalized; only the Jellyfin server may be contacted")
        }
    }

    private fun String.normalizedHost(): String = lowercase().removeSuffix(".").removeSurrounding("[", "]")

    /** Loopback, mDNS names and private, link-local or unique-local address literals. Never resolves a name. */
    private fun isLocalNetworkName(host: String): Boolean {
        if (host == "localhost" || host.endsWith(".local")) return true
        if (':' in host) return isLocalIpv6(host)
        val octets = host.split('.').map { it.toIntOrNull() ?: return false }
        if (octets.size != 4 || octets.any { it !in 0..255 }) return false
        val (a, b) = octets
        return a == 10 || a == 127 || (a == 172 && b in 16..31) || (a == 192 && b == 168) || (a == 169 && b == 254)
    }

    private fun isLocalIpv6(host: String): Boolean {
        val address = host.substringBefore('%')
        if (address == "::1") return true
        val first = address.substringBefore(':').toIntOrNull(16) ?: return false
        return first and 0xFE00 == 0xFC00 || first and 0xFFC0 == 0xFE80
    }
}

/** Refuses a playlist link that would be read from its streaming service. Pasted song lists still import. */
suspend fun refuseStreamingImportWhileServerOnly(
    source: ImportSourceType,
    input: String,
) {
    if (!JellyfinServerOnly.isOn) return
    val readsService =
        when (source) {
            ImportSourceType.SPOTIFY, ImportSourceType.APPLE_MUSIC, ImportSourceType.DEEZER -> true
            ImportSourceType.TIDAL -> TidalPlaylistImporter.canHandle(input)
            ImportSourceType.AMAZON -> AmazonMusicPlaylistImporter.canHandle(input)
            ImportSourceType.YOUTUBE, ImportSourceType.FILE_OR_TEXT, ImportSourceType.UNKNOWN -> false
        }
    if (readsService) throw Exception(getString(Res.string.jellyfin_server_only_active))
}
