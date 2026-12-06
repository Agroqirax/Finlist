package com.metrolist.shared.jellyfin.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.metrolist.shared.generated.resources.Res
import com.metrolist.shared.generated.resources.bitrate
import com.metrolist.shared.generated.resources.bitrate_value
import com.metrolist.shared.generated.resources.codecs
import com.metrolist.shared.generated.resources.file_size
import com.metrolist.shared.generated.resources.genre
import com.metrolist.shared.generated.resources.jellyfin_brand
import com.metrolist.shared.generated.resources.jellyfin_detail_bit_depth
import com.metrolist.shared.generated.resources.jellyfin_detail_bit_depth_value
import com.metrolist.shared.generated.resources.jellyfin_detail_channels
import com.metrolist.shared.generated.resources.jellyfin_detail_container
import com.metrolist.shared.generated.resources.jellyfin_detail_date_added
import com.metrolist.shared.generated.resources.jellyfin_detail_last_played
import com.metrolist.shared.generated.resources.jellyfin_detail_server_plays
import com.metrolist.shared.generated.resources.jellyfin_detail_year
import com.metrolist.shared.generated.resources.jellyfin_source_direct_play
import com.metrolist.shared.generated.resources.jellyfin_source_transcode
import com.metrolist.shared.generated.resources.listening_times
import com.metrolist.shared.generated.resources.sample_rate
import com.metrolist.shared.generated.resources.sample_rate_value
import com.metrolist.shared.jellyfin.Jellyfin
import com.metrolist.shared.jellyfin.JellyfinItem
import com.metrolist.shared.jellyfin.JellyfinPlayMethod
import com.metrolist.shared.jellyfin.JellyfinPlaybacks
import com.metrolist.shared.jellyfin.isJellyfinItemId
import com.metrolist.shared.ui.statistics.StatisticsFormatter
import com.metrolist.shared.ui.utils.rememberFileSizeFormatter
import com.metrolist.shared.utils.Logger
import kotlinx.coroutines.CancellationException
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.time.Instant

private const val TAG = "JellyfinSongDetails"

private suspend fun loadItem(id: String): JellyfinItem? =
    try {
        Jellyfin.api.takeIf { it.isLoggedIn }?.let { api -> api.get<JellyfinItem>("Items/$id", mapOf("userId" to api.userId)) }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Logger.w(TAG, "Loading song details failed", e)
        null
    }

/**
 * The song details' "About" rows for a Jellyfin song, in place of the YouTube statistics: what the server knows about
 * the file and the user's plays on every device. Null for songs that aren't Jellyfin items. A null value in a row shows
 * a loading placeholder.
 */
@Composable
internal fun jellyfinSongInformation(
    songId: String,
    numbers: StatisticsFormatter,
): List<Pair<String?, String?>>? {
    if (!isJellyfinItemId(songId)) return null
    var item by remember(songId) { mutableStateOf<JellyfinItem?>(null) }
    var loading by remember(songId) { mutableStateOf(true) }
    LaunchedEffect(songId) {
        item = loadItem(songId)
        loading = false
    }
    val formatFileSize = rememberFileSizeFormatter()
    if (loading) {
        return listOf(stringResource(Res.string.genre) to null, stringResource(Res.string.jellyfin_detail_container) to null)
    }
    val loaded = item ?: return emptyList()
    val source = loaded.mediaSources.firstOrNull()
    val audio = source?.mediaStreams?.firstOrNull { it.type == "Audio" }

    fun date(iso: String?): String? =
        iso?.let { runCatching { Instant.parse(it).toLocalDateTime(TimeZone.currentSystemDefault()).date }.getOrNull() }?.let(numbers::date)

    return buildList {
        fun add(
            label: String,
            value: String?,
        ) {
            if (!value.isNullOrBlank()) add(label to value)
        }
        add(stringResource(Res.string.genre), loaded.genres.joinToString(", "))
        add(stringResource(Res.string.jellyfin_detail_year), loaded.productionYear?.toString())
        add(stringResource(Res.string.jellyfin_detail_date_added), date(loaded.dateCreated))
        loaded.userData?.playCount?.takeIf { it > 0 }?.let { plays ->
            add(
                stringResource(Res.string.jellyfin_detail_server_plays),
                pluralStringResource(Res.plurals.listening_times, plays, numbers.number(plays.toLong())),
            )
        }
        add(stringResource(Res.string.jellyfin_detail_last_played), date(loaded.userData?.lastPlayedDate))
        add(stringResource(Res.string.jellyfin_detail_container), (source?.container ?: loaded.container)?.uppercase())
        add(stringResource(Res.string.codecs), audio?.codec?.uppercase())
        (audio?.bitRate ?: source?.bitrate)?.takeIf { it > 0 }?.let {
            add(stringResource(Res.string.bitrate), stringResource(Res.string.bitrate_value, it / 1000))
        }
        audio?.sampleRate?.takeIf { it > 0 }?.let {
            add(stringResource(Res.string.sample_rate), stringResource(Res.string.sample_rate_value, it))
        }
        audio?.bitDepth?.takeIf { it > 0 }?.let {
            add(stringResource(Res.string.jellyfin_detail_bit_depth), stringResource(Res.string.jellyfin_detail_bit_depth_value, it))
        }
        add(stringResource(Res.string.jellyfin_detail_channels), audio?.channels?.takeIf { it > 0 }?.let { numbers.number(it.toLong()) })
        add(stringResource(Res.string.file_size), source?.size?.takeIf { it > 0 }?.let(formatFileSize))
    }
}

/** How the server streams a Jellyfin song, for the details' Source row. Null for other songs. */
@Composable
internal fun jellyfinStreamSource(songId: String): String? {
    if (!isJellyfinItemId(songId)) return null
    var method by remember(songId) { mutableStateOf<JellyfinPlayMethod?>(null) }
    LaunchedEffect(songId) { method = JellyfinPlaybacks.get(songId)?.method }
    return stringResource(
        when (method) {
            JellyfinPlayMethod.DIRECT_PLAY -> Res.string.jellyfin_source_direct_play
            JellyfinPlayMethod.TRANSCODE -> Res.string.jellyfin_source_transcode
            null -> Res.string.jellyfin_brand
        },
    )
}
