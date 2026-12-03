package com.metrolist.shared.jellyfin

import com.metrolist.innertubex.extraction.AudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.extraction.StreamResolveException
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.youtube.playback.LocalAudioSource
import com.metrolist.shared.youtube.playback.PlaybackResource
import com.metrolist.shared.youtube.playback.StreamResolver
import kotlinx.coroutines.CancellationException
import kotlinx.io.IOException
import kotlin.uuid.Uuid

/**
 * Plays Jellyfin items: the original file when the player can decode it, otherwise a transcode. Playback gets an HLS
 * transcode, which seeks; downloads, which need one file, get a progressive Opus transcode. Downloads and cached audio
 * still win through [LocalAudioSource], as with the YouTube resolver.
 */
class JellyfinStreamResolver(
    private val api: JellyfinApi = Jellyfin.api,
    private val localAudioSource: LocalAudioSource? = null,
) : StreamResolver {
    override suspend fun resolve(
        videoId: String,
        hints: ContentHints,
        audioQuality: AudioQuality,
        sourceSong: SongItem?,
    ): PlaybackResource =
        localAudioSource
            ?.resolve(
                videoId,
                sourceSong,
            )?.also { JellyfinPlaybacks.record(videoId, JellyfinPlayback(JellyfinPlayMethod.DIRECT_PLAY)) }
            ?: resolveRemote(videoId, hints, audioQuality, sourceSong)

    override suspend fun refresh(
        videoId: String,
        hints: ContentHints,
        audioQuality: AudioQuality,
        sourceSong: SongItem?,
    ): PlaybackResource = resolveRemote(videoId, hints, audioQuality, sourceSong, refresh = true)

    override suspend fun resolveRemote(
        videoId: String,
        hints: ContentHints,
        audioQuality: AudioQuality,
        sourceSong: SongItem?,
        refresh: Boolean,
        excludedProfiles: Set<String>,
    ): PlaybackResource {
        if (!api.isLoggedIn) throw StreamResolveException(StreamResolveException.Reason.UNAVAILABLE, "Not signed in to Jellyfin")
        val item =
            try {
                api.get<JellyfinItem>("Items/$videoId", mapOf("userId" to api.userId, "fields" to "MediaSources"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: JellyfinException) {
                val reason = if (e.status == 404) StreamResolveException.Reason.UNAVAILABLE else StreamResolveException.Reason.NETWORK
                throw StreamResolveException(reason, "Jellyfin item $videoId: ${e.message}", e)
            } catch (e: IOException) {
                throw StreamResolveException(StreamResolveException.Reason.NETWORK, "Jellyfin unreachable", e)
            }
        val source = item.mediaSources.firstOrNull()
        val stream = source?.mediaStreams?.firstOrNull { it.type == "Audio" }
        val container = (source?.container ?: item.container)?.lowercase()
        val direct =
            audioQuality != AudioQuality.LOW &&
                !excludedProfiles.contains(PROFILE_DIRECT) &&
                container != null &&
                container.split(',').any { it in DIRECT_PLAY_CONTAINERS } &&
                stream?.codec?.lowercase().let { it == null || (it in DIRECT_PLAY_CODECS && canDecodeNatively(it)) }
        val durationSeconds = (source?.runTimeTicks ?: item.runTimeTicks)?.let { it / JELLYFIN_TICKS_PER_MS / 1_000 }
        // Jellyfin stores the gain towards -18 LUFS; the player wants the measured loudness.
        val measuredLufs = item.normalizationGain?.let { JELLYFIN_REFERENCE_LUFS - it.toDouble() }
        return if (direct) {
            JellyfinPlaybacks.record(videoId, JellyfinPlayback(JellyfinPlayMethod.DIRECT_PLAY, mediaSourceId = source?.id))
            PlaybackResource(
                videoId = videoId,
                url = api.url("Audio/$videoId/stream", params = mapOf("static" to true, "mediaSourceId" to source?.id)),
                headers = api.authHeaders(),
                loudnessDb = null,
                perceptualLoudnessDb = measuredLufs,
                expiresAt = null,
                contentLengthBytes = source?.size,
                mimeType = mimeTypeFor(container),
                codecs = stream?.codec,
                bitrate = stream?.bitRate ?: source?.bitrate,
                sampleRate = stream?.sampleRate,
                durationSeconds = durationSeconds,
                clientName = CLIENT_NAME,
                profileId = PROFILE_DIRECT,
            )
        } else if (hints.allowHls) {
            val bitrate = if (audioQuality == AudioQuality.LOW) LOW_BITRATE else HIGH_BITRATE
            val playSessionId = Uuid.random().toHexString()
            JellyfinPlaybacks.record(videoId, JellyfinPlayback(JellyfinPlayMethod.TRANSCODE, source?.id, playSessionId))
            PlaybackResource(
                videoId = videoId,
                url =
                    api.url(
                        "Audio/$videoId/main.m3u8",
                        params =
                            mapOf(
                                "audioCodec" to "aac",
                                "audioBitRate" to bitrate,
                                "maxAudioChannels" to MAX_TRANSCODE_CHANNELS,
                                "mediaSourceId" to source?.id,
                                "deviceId" to api.deviceId,
                                "playSessionId" to playSessionId,
                            ),
                    ),
                headers = api.authHeaders(),
                loudnessDb = null,
                perceptualLoudnessDb = measuredLufs,
                expiresAt = null,
                mimeType = HLS_MIME_TYPE,
                codecs = "aac",
                bitrate = bitrate,
                durationSeconds = durationSeconds,
                clientName = CLIENT_NAME,
                profileId = PROFILE_HLS,
                requireBoundedRange = false,
            )
        } else {
            val bitrate = if (audioQuality == AudioQuality.LOW) LOW_BITRATE else HIGH_BITRATE
            val playSessionId = Uuid.random().toHexString()
            JellyfinPlaybacks.record(videoId, JellyfinPlayback(JellyfinPlayMethod.TRANSCODE, source?.id, playSessionId))
            PlaybackResource(
                videoId = videoId,
                url =
                    api.url(
                        "Audio/$videoId/stream",
                        params =
                            mapOf(
                                "container" to "ogg",
                                "audioCodec" to "opus",
                                "audioBitRate" to bitrate,
                                "mediaSourceId" to source?.id,
                                "deviceId" to api.deviceId,
                                "playSessionId" to playSessionId,
                            ),
                    ),
                headers = api.authHeaders(),
                loudnessDb = null,
                perceptualLoudnessDb = measuredLufs,
                expiresAt = null,
                mimeType = "audio/ogg",
                codecs = "opus",
                bitrate = bitrate,
                durationSeconds = durationSeconds,
                clientName = CLIENT_NAME,
                profileId = PROFILE_TRANSCODE,
                requireBoundedRange = false,
            )
        }
    }

    private fun mimeTypeFor(container: String?): String? =
        when (container?.substringBefore(',')) {
            "mp3" -> "audio/mpeg"
            "flac" -> "audio/flac"
            "ogg", "oga" -> "audio/ogg"
            "opus" -> "audio/ogg"
            "m4a", "mp4", "mov" -> "audio/mp4"
            "aac" -> "audio/aac"
            "wav" -> "audio/wav"
            "webm" -> "audio/webm"
            else -> null
        }

    companion object {
        const val CLIENT_NAME = "jellyfin"
        const val PROFILE_DIRECT = "jellyfin-direct"
        const val PROFILE_TRANSCODE = "jellyfin-transcode"
        const val PROFILE_HLS = "jellyfin-hls"
        private const val HLS_MIME_TYPE = "application/x-mpegURL"
        private const val MAX_TRANSCODE_CHANNELS = 2
        private const val JELLYFIN_REFERENCE_LUFS = -18.0
        private const val LOW_BITRATE = 128_000
        private const val HIGH_BITRATE = 256_000

        // Containers and codecs Media3 decodes on every supported Android version.
        private val DIRECT_PLAY_CONTAINERS = setOf("mp3", "flac", "ogg", "oga", "opus", "m4a", "mp4", "mov", "aac", "wav", "webm")
        private val DIRECT_PLAY_CODECS = setOf("mp3", "flac", "vorbis", "opus", "aac", "alac", "pcm_s16le", "pcm_s24le")
    }
}
