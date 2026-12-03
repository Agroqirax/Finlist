package com.metrolist.shared.jellyfin

import com.metrolist.shared.model.SongItem
import com.metrolist.shared.utils.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

/** How the stream resolver served an item, so the reporter can tell the server. */
internal enum class JellyfinPlayMethod(
    val wireName: String,
) {
    DIRECT_PLAY("DirectPlay"),
    TRANSCODE("Transcode"),
}

internal data class JellyfinPlayback(
    val method: JellyfinPlayMethod,
    val mediaSourceId: String? = null,
    val playSessionId: String? = null,
)

/** The latest resolved stream per item. Bounded, because only the current and preloaded tracks matter. */
internal object JellyfinPlaybacks {
    private val mutex = Mutex()
    private val entries = LinkedHashMap<String, JellyfinPlayback>()

    suspend fun record(
        itemId: String,
        playback: JellyfinPlayback,
    ) = mutex.withLock {
        entries.remove(itemId)
        entries[itemId] = playback
        while (entries.size > MAX_ENTRIES) entries.remove(entries.keys.first())
    }

    suspend fun get(itemId: String): JellyfinPlayback? = mutex.withLock { entries[itemId] }

    private const val MAX_ENTRIES = 16
}

/**
 * Reports playback to the Jellyfin server (`/Sessions/Playing`, `/Progress`, `/Stopped`), which drives the server's
 * play counts, "recently played", the dashboard and server-side scrobbling plugins. Always on: it only talks to the
 * user's own server.
 */
class JellyfinPlaybackReporter(
    private val api: JellyfinApi = Jellyfin.api,
) {
    private class Session(
        val itemId: String,
        val playback: JellyfinPlayback,
    ) {
        var started = false
        var lastPositionMs = 0L
    }

    /** Runs until cancelled; reports a stop for the current session on the way out. */
    suspend fun observe(
        currentSong: StateFlow<SongItem?>,
        isPlaying: StateFlow<Boolean>,
        positionMs: StateFlow<Long>,
        playbackInstanceId: StateFlow<Long>,
    ) {
        var active: Session? = null
        try {
            combine(currentSong, playbackInstanceId) { song, instance -> song?.takeIf(::isReportable)?.id to instance }
                .distinctUntilChanged()
                .collectLatest { (itemId, _) ->
                    active?.let { previous -> withContext(NonCancellable) { stop(previous) } }
                    active = null
                    if (itemId == null) return@collectLatest
                    val session = Session(itemId, JellyfinPlaybacks.get(itemId) ?: JellyfinPlayback(JellyfinPlayMethod.DIRECT_PLAY))
                    active = session
                    coroutineScope {
                        launch {
                            // Samples after a track change belong to the next item, so only the current one counts.
                            positionMs.collect { position -> if (currentSong.value?.id == itemId) session.lastPositionMs = position }
                        }
                        isPlaying.collectLatest { playing ->
                            if (playing && !session.started) {
                                session.started = true
                                send("Sessions/Playing", session, paused = false, event = null)
                            } else if (session.started) {
                                send("Sessions/Playing/Progress", session, paused = !playing, event = if (playing) "Unpause" else "Pause")
                            }
                            while (playing) {
                                delay(PROGRESS_INTERVAL_MS)
                                send("Sessions/Playing/Progress", session, paused = false, event = "TimeUpdate")
                            }
                        }
                    }
                }
        } finally {
            active?.let { withContext(NonCancellable) { stop(it) } }
        }
    }

    private fun isReportable(song: SongItem): Boolean = api.isLoggedIn && !song.isLocal && isJellyfinItemId(song.id)

    private suspend fun stop(session: Session) {
        if (!session.started) return
        post(
            "Sessions/Playing/Stopped",
            JellyfinPlaybackStopInfo(
                itemId = session.itemId,
                mediaSourceId = session.playback.mediaSourceId,
                playSessionId = session.playback.playSessionId,
                positionTicks = session.lastPositionMs * JELLYFIN_TICKS_PER_MS,
            ),
        )
    }

    private suspend fun send(
        path: String,
        session: Session,
        paused: Boolean,
        event: String?,
    ) = post(
        path,
        JellyfinPlaybackProgressInfo(
            itemId = session.itemId,
            mediaSourceId = session.playback.mediaSourceId,
            playSessionId = session.playback.playSessionId,
            playMethod = session.playback.method.wireName,
            positionTicks = session.lastPositionMs * JELLYFIN_TICKS_PER_MS,
            isPaused = paused,
            canSeek = true,
            eventName = event,
        ),
    )

    private suspend inline fun <reified B : Any> post(
        path: String,
        body: B,
    ) {
        try {
            api.postJson(path, body)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // Reporting is best effort; playback must not depend on the server accepting it.
            Logger.w(TAG, "Jellyfin report $path failed", e)
        }
    }

    private companion object {
        const val TAG = "JellyfinReporter"
        const val PROGRESS_INTERVAL_MS = 10_000L
    }
}

// The shared JSON config omits defaults, so every field is required and nulls are left out.

@Serializable
internal data class JellyfinPlaybackProgressInfo(
    @SerialName("ItemId") val itemId: String,
    @SerialName("MediaSourceId") val mediaSourceId: String?,
    @SerialName("PlaySessionId") val playSessionId: String?,
    @SerialName("PlayMethod") val playMethod: String,
    @SerialName("PositionTicks") val positionTicks: Long,
    @SerialName("IsPaused") val isPaused: Boolean,
    @SerialName("CanSeek") val canSeek: Boolean,
    @SerialName("EventName") val eventName: String?,
)

@Serializable
internal data class JellyfinPlaybackStopInfo(
    @SerialName("ItemId") val itemId: String,
    @SerialName("MediaSourceId") val mediaSourceId: String?,
    @SerialName("PlaySessionId") val playSessionId: String?,
    @SerialName("PositionTicks") val positionTicks: Long,
)
