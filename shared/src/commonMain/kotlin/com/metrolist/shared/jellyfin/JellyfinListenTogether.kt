package com.metrolist.shared.jellyfin

import com.metrolist.shared.deviceconnect.DeviceCrypto
import com.metrolist.shared.listentogether.network.BufferCompletePayload
import com.metrolist.shared.listentogether.network.BufferReadyPayload
import com.metrolist.shared.listentogether.network.BufferWaitPayload
import com.metrolist.shared.listentogether.network.JoinApprovedPayload
import com.metrolist.shared.listentogether.network.PingPayload
import com.metrolist.shared.listentogether.network.PlaybackActionPayload
import com.metrolist.shared.listentogether.network.ReconnectedPayload
import com.metrolist.shared.listentogether.network.RoomState
import com.metrolist.shared.listentogether.network.SuggestTrackPayload
import com.metrolist.shared.listentogether.network.SuggestionApprovedPayload
import com.metrolist.shared.listentogether.network.SuggestionReceivedPayload
import com.metrolist.shared.listentogether.network.SuggestionSubmittedPayload
import com.metrolist.shared.listentogether.network.SyncStatePayload
import com.metrolist.shared.listentogether.network.TrackInfo
import com.metrolist.shared.settings.Settings

/**
 * Listen Together rooms run on upstream's relay, which passes track ids through untouched. Jellyfin item ids only mean
 * something on the server that issued them, so on the wire each one carries a short hash of that server's id:
 * `<tag>:<item id>`. A guest whose own server has another tag can't play the room, and leaves it. The hash keeps the
 * server id itself off the relay. Artwork URLs would carry the server's address, so they are dropped too; guests load
 * artwork from their own server.
 */
object JellyfinListenTogether {
    /** The failure reason shown when a room plays from another Jellyfin server. */
    const val OTHER_SERVER = "jellyfin_other_server"

    private const val TAG_LENGTH = 8
    private const val SEPARATOR = ':'

    private var cachedTag: Pair<String, String>? = null

    private fun serverTag(): String? {
        val serverId = Settings.shared.jellyfinServerId.takeIf(String::isNotBlank) ?: return null
        cachedTag?.let { (id, tag) -> if (id == serverId) return tag }
        val tag =
            DeviceCrypto
                .sha256("finlist-listen-together/$serverId".encodeToByteArray())
                .joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') }
                .take(TAG_LENGTH)
        cachedTag = serverId to tag
        return tag
    }

    private fun toWire(id: String): String = serverTag()?.takeIf { isJellyfinItemId(id) }?.let { "$it$SEPARATOR$id" } ?: id

    /** The local id for a wire id, or null when it belongs to another server. Untagged ids pass through. */
    private fun fromWire(
        id: String,
        tag: String?,
    ): String? {
        val prefix = id.substringBefore(SEPARATOR, missingDelimiterValue = "")
        val itemId = id.substringAfter(SEPARATOR)
        if (prefix.length != TAG_LENGTH || !isJellyfinItemId(itemId)) return id
        return itemId.takeIf { prefix == tag }
    }

    private class Ids(
        val map: (String) -> String?,
        val stripArtwork: Boolean,
    ) {
        var foreign = false
            private set

        fun id(id: String): String = map(id) ?: id.also { foreign = true }

        fun track(track: TrackInfo): TrackInfo =
            track.copy(
                id = id(track.id),
                thumbnail = track.thumbnail.takeUnless { stripArtwork && isJellyfinItemId(track.id) },
            )

        fun tracks(tracks: List<TrackInfo>): List<TrackInfo> = tracks.map(::track)

        fun state(state: RoomState): RoomState = state.copy(currentTrack = state.currentTrack?.let(::track), queue = tracks(state.queue))

        fun payload(payload: Any?): Any? =
            when (payload) {
                is PlaybackActionPayload -> {
                    payload.copy(
                        trackId = payload.trackId?.let(::id),
                        trackInfo = payload.trackInfo?.let(::track),
                        queue = payload.queue?.let(::tracks),
                    )
                }

                is PingPayload -> {
                    payload.copy(trackId = payload.trackId?.let(::id))
                }

                is BufferReadyPayload -> {
                    payload.copy(trackId = id(payload.trackId))
                }

                is BufferWaitPayload -> {
                    payload.copy(trackId = id(payload.trackId))
                }

                is BufferCompletePayload -> {
                    payload.copy(trackId = id(payload.trackId))
                }

                is SuggestTrackPayload -> {
                    payload.copy(trackInfo = track(payload.trackInfo))
                }

                is SuggestionReceivedPayload -> {
                    payload.copy(trackInfo = track(payload.trackInfo))
                }

                is SuggestionApprovedPayload -> {
                    payload.copy(trackInfo = track(payload.trackInfo))
                }

                is SuggestionSubmittedPayload -> {
                    payload.copy(trackInfo = track(payload.trackInfo))
                }

                is SyncStatePayload -> {
                    payload.copy(currentTrack = payload.currentTrack?.let(::track), queue = payload.queue?.let(::tracks))
                }

                is JoinApprovedPayload -> {
                    payload.copy(state = state(payload.state))
                }

                is ReconnectedPayload -> {
                    payload.copy(state = state(payload.state))
                }

                else -> {
                    payload
                }
            }
    }

    /** The payload as it goes on the wire: tagged ids and no server artwork. */
    fun outgoing(payload: Any?): Any? = Ids(map = ::toWire, stripArtwork = true).payload(payload)

    /** The payload with local ids, or null when its tracks come from another Jellyfin server. */
    fun incoming(payload: Any?): Any? {
        val tag = serverTag()
        val ids = Ids(map = { fromWire(it, tag) }, stripArtwork = false)
        return ids.payload(payload).takeUnless { ids.foreign }
    }

    /** The relay hashes the ids it stores, which are the wire ids, to detect a client that fell out of sync. */
    fun wireIds(
        currentTrackId: String?,
        queue: List<TrackInfo>,
    ): Pair<String?, List<TrackInfo>> = currentTrackId?.let(::toWire) to queue.map { it.copy(id = toWire(it.id)) }
}
