package com.metrolist.shared.jellyfin

import com.metrolist.shared.model.AlbumItem
import com.metrolist.shared.model.AlbumTiny
import com.metrolist.shared.model.ArtistItem
import com.metrolist.shared.model.ArtistTiny
import com.metrolist.shared.model.PlaylistItem
import com.metrolist.shared.model.SongItem
import com.metrolist.shared.model.YTItem
import kotlin.time.Instant

internal object JellyfinTypes {
    const val AUDIO = "Audio"
    const val ALBUM = "MusicAlbum"
    const val ARTIST = "MusicArtist"
    const val PLAYLIST = "Playlist"
}

private val JELLYFIN_ITEM_ID = Regex("^[0-9a-f]{32}$")

/** Jellyfin item ids are 32 lowercase hex characters, which no YouTube id prefix matches. */
fun isJellyfinItemId(id: String): Boolean = JELLYFIN_ITEM_ID.matches(id)

/** Fields requested on every item query; Jellyfin omits them unless asked. */
internal const val JELLYFIN_ITEM_FIELDS = "Genres,DateCreated,Overview,ChildCount,ParentId,CanDelete"

private const val TICKS_PER_SECOND = 10_000_000L

internal class JellyfinMapper(
    private val api: JellyfinApi,
) {
    fun toItem(item: JellyfinItem): YTItem? =
        when (item.type) {
            JellyfinTypes.AUDIO -> toSong(item)
            JellyfinTypes.ALBUM -> toAlbum(item)
            JellyfinTypes.ARTIST -> toArtist(item)
            JellyfinTypes.PLAYLIST -> toPlaylist(item)
            else -> null
        }

    fun toSong(item: JellyfinItem): SongItem =
        SongItem(
            id = item.id,
            title = item.name.orEmpty(),
            thumbnail = songThumbnail(item),
            artists = item.artistItems.map { ArtistTiny(it.id, it.name.orEmpty()) }.ifEmpty { item.artists.map { ArtistTiny(null, it) } },
            album = item.albumId?.let { AlbumTiny(it, item.album.orEmpty()) },
            duration = item.runTimeTicks?.let { it / TICKS_PER_SECOND },
            year = item.productionYear,
            trackNumber = item.indexNumber,
            genre = item.genres.firstOrNull(),
            playlistSetVideoId = item.playlistItemId,
            libraryAddedAt = item.dateCreated.epochMillis(),
        )

    fun toAlbum(item: JellyfinItem): AlbumItem =
        AlbumItem(
            id = item.id,
            title = item.name.orEmpty(),
            thumbnail = primaryImage(item),
            artists = item.albumArtists.map { ArtistTiny(it.id, it.name.orEmpty()) },
            year = item.productionYear?.toString(),
            // Saving and playing an album goes through its playlist id, so the album id doubles as one.
            playlistId = item.id,
            songCount = item.childCount ?: item.songCount,
            duration = item.runTimeTicks?.let { it / TICKS_PER_SECOND },
            libraryAddedAt = item.dateCreated.epochMillis(),
        )

    fun toArtist(item: JellyfinItem): ArtistItem =
        ArtistItem(
            id = item.id,
            channelId = item.id,
            title = item.name.orEmpty(),
            thumbnail = primaryImage(item),
            banner = item.backdropImageTags.firstOrNull()?.let { api.imageUrl(item.id, it, BANNER_WIDTH, "Backdrop") },
            description = item.overview,
            isSubscribed = item.userData?.isFavorite == true,
            songCount = item.songCount,
            libraryAddedAt = item.dateCreated.epochMillis(),
        )

    fun toPlaylist(item: JellyfinItem): PlaylistItem =
        PlaylistItem(
            id = item.id,
            title = item.name.orEmpty(),
            thumbnail = primaryImage(item),
            songCount = item.childCount?.toString(),
            isEditable = item.canDelete != false,
            description = item.overview,
            libraryAddedAt = item.dateCreated.epochMillis(),
        )

    fun primaryImage(item: JellyfinItem): String? = item.imageTags["Primary"]?.let { api.imageUrl(item.id, it) }

    private fun songThumbnail(item: JellyfinItem): String? =
        primaryImage(item) ?: item.albumId?.let { albumId -> item.albumPrimaryImageTag?.let { api.imageUrl(albumId, it) } }

    private fun String?.epochMillis(): Long? = this?.let { runCatching { Instant.parse(it).toEpochMilliseconds() }.getOrNull() }

    private companion object {
        const val BANNER_WIDTH = 1280
    }
}
