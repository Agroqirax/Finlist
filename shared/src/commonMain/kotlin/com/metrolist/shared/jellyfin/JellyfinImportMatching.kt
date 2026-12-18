package com.metrolist.shared.jellyfin

import com.metrolist.shared.model.SongItem
import com.metrolist.shared.playlistimport.PlaylistImportManager
import com.metrolist.shared.playlistimport.PlaylistImportManager.CsvTrack
import io.ktor.http.Url

/*
 * Playlist import against a Jellyfin library. Upstream's matcher demands the same title, which works against YouTube
 * Music's catalog but not against the user's own tags: Spotify calls a song "Heroes - 2017 Remaster" where the file
 * just says "Heroes". These helpers let the matcher compare titles without such version labels, and let the import
 * read the item links that Finlist's own CSV and M3U exports write.
 */

/** Labels that name a release of the same recording. A live take, remix or cover is a different song and stays. */
private val VERSION_LABEL =
    Regex(
        """\b(?:remaster(?:ed)?|mono|stereo|explicit|clean|bonus track|(?:single|album|radio|original|lp) (?:version|edit|mix))\b""",
        RegexOption.IGNORE_CASE,
    )

/** A trailing " - label", "(label)" or "[label]". */
private val TRAILING_LABEL = Regex("""\s+-\s+([^-]+)$|\s*[(\[]([^()\[\]]+)[)\]]$""")

/** The title without trailing version labels: "Heroes - 2017 Remaster" and "Heroes (Remastered)" become "Heroes". */
internal fun String.withoutVersionLabels(): String {
    var title = trim()
    while (true) {
        val label = TRAILING_LABEL.find(title) ?: return title
        if (!VERSION_LABEL.containsMatchIn(label.groupValues[1].ifEmpty { label.groupValues[2] })) return title
        title = title.substring(0, label.range.first).trimEnd()
    }
}

/**
 * Runs [match] again with version labels removed from the track's and the candidates' titles, and returns the original
 * candidate it picks. Null when nothing had a label, which also ends the recursion when [match] calls back here.
 */
internal fun versionlessImportMatch(
    track: CsvTrack,
    candidates: List<SongItem>,
    match: (CsvTrack, List<SongItem>) -> SongItem?,
): SongItem? {
    val title = track.title.withoutVersionLabels()
    val stripped = candidates.map { it.copy(title = it.title.withoutVersionLabels()) }
    if (title == track.title && stripped.indices.all { stripped[it].title == candidates[it].title }) return null
    val found = match(track.copy(title = title), stripped) ?: return null
    return candidates[stripped.indexOfFirst { it === found }]
}

private val ITEM_ID = Regex("^[0-9a-fA-F]{32}$|^[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}$")

/**
 * The item id in a link to Jellyfin's web client (`…/web/#/details?id=…`, which Finlist's exports write) or a bare
 * item id, in the lowercase form the server returns. Null for anything else. The link may name another server; its
 * id then finds nothing here and the import falls back to the title.
 */
fun jellyfinItemIdIn(input: String): String? {
    val value = input.trim()
    if (ITEM_ID.matches(value)) return value.replace("-", "").lowercase()
    val url = runCatching { Url(value) }.getOrNull() ?: return null
    if (url.protocol.name !in setOf("http", "https")) return null
    val fragment = url.fragment.takeIf { it.startsWith("/details?") } ?: return null
    val id =
        fragment
            .substringAfter('?')
            .split('&')
            .firstOrNull { it.startsWith("id=") }
            ?.removePrefix("id=")
    return id?.takeIf(ITEM_ID::matches)?.replace("-", "")?.lowercase()
}

/**
 * The server's copy of a song that recognition found. Upstream searches for "title artist", which Jellyfin can't
 * answer (its search matches item names only), so this searches the way imports do and keeps upstream's import
 * matcher. Shazam names collabs in one artist string ("Sia & David Guetta"), which that matcher splits.
 */
internal suspend fun JellyfinBackend.recognizedSongId(
    title: String,
    artist: String,
    album: String?,
): String? {
    val track = CsvTrack(title = title, artist = artist, videoId = null, album = album.orEmpty())
    return importSearchQueries(track).firstNotNullOfOrNull { query ->
        PlaylistImportManager.bestTrackMatch(track, importCandidates(query))
    }?.id
}
