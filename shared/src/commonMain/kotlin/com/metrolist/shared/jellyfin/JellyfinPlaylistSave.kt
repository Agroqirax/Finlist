package com.metrolist.shared.jellyfin

import com.metrolist.shared.api.YouTubeRepository.PlaybackTrackingSession
import com.metrolist.shared.playlist.PlaylistSaves

/**
 * Upstream's `YouTubeRepository.reconcilePlaylistAttempts` in PlaylistSave.kt, for the [MusicBackend] that PlaylistSave
 * holds in this fork. Keep the two in step: it settles earlier uncertain additions against the server's song counts so
 * a retried save doesn't add a song twice. Hold playlistAddMutex through the following write.
 */
internal suspend fun MusicBackend.reconcilePlaylistAttempts(
    session: PlaybackTrackingSession,
    remote: String,
    songIds: Set<String>?,
    knownCounts: Map<String, Int>? = null,
) {
    checkPlaylistSession(session)
    var counts = knownCounts
    for (notice in PlaylistSaves.notices.value) {
        val earlier = notice.attempts ?: continue
        if (earlier.uncertain.isEmpty() || !earlier.matches(playbackReportingAccountKey(session), session)) continue
        val entries = earlier.uncertain.entries.iterator()
        while (entries.hasNext()) {
            val (key, attempt) = entries.next()
            val (playlistId, songId) = key
            if (playlistId != remote || (songIds != null && songId !in songIds)) continue
            if (counts == null) {
                counts = playlistSongCounts(remote)
                checkPlaylistSession(session)
            }
            attempt.confirmed = (counts[songId] ?: 0) >= attempt.occurrence
            entries.remove()
        }
    }
}
