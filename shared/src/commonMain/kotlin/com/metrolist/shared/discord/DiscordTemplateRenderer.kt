package com.metrolist.shared.discord

import com.metrolist.shared.api.isAlbumBrowseId
import com.metrolist.shared.jellyfin.discordLinkFor // jellyfin-fork
import com.metrolist.shared.utils.ShareUrls

object DiscordTemplateRenderer {
    fun render(
        template: String,
        title: String,
        artist: String,
        album: String?,
        songId: String = "",
        artistId: String = "",
        albumId: String = "",
        unknownAlbum: String = "",
    ): String {
        // jellyfin-fork: Jellyfin items have no public page, so their links stay empty
        val artistUrl =
            if (artistId.isNotEmpty()) discordLinkFor(artistId) { "https://music.youtube.com/channel/$artistId" }.orEmpty() else ""
        val songUrl = if (songId.isNotEmpty()) discordLinkFor(songId) { "${DiscordDefaults.YOUTUBE_WATCH_URL}$songId" }.orEmpty() else ""
        val albumUrl =
            discordLinkFor(albumId) {
                when {
                    albumId.isAlbumBrowseId() -> ShareUrls.album(albumId)
                    albumId.isNotEmpty() -> "https://music.youtube.com/playlist?list=$albumId"
                    else -> songUrl
                }
            }.orEmpty()
        return template
            .replace("{song.name}", title)
            .replace("{song_name}", title)
            .replace("{song.title}", title)
            .replace("{song_title}", title)
            .replace("{song.url}", songUrl)
            .replace("{song_url}", songUrl)
            .replace("{artist.name}", artist)
            .replace("{artist_name}", artist)
            .replace("{artist.url}", artistUrl)
            .replace("{artist_url}", artistUrl)
            .replace("{album.name}", album ?: unknownAlbum)
            .replace("{album_name}", album ?: unknownAlbum)
            .replace("{album.url}", albumUrl)
            .replace("{album_url}", albumUrl)
            .replace("{video_id}", songId)
            .replace("{video.id}", songId)
            .replace("{song.id}", songId)
            .replace("{song_id}", songId)
    }
}
