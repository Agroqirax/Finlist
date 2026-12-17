package com.metrolist.shared.jellyfin

import com.metrolist.shared.model.LyricsProvider

/**
 * Lyrics from the user's Jellyfin server (`GET /Audio/{id}/Lyrics`). Jellyfin serves parsed lyrics only, so they are
 * written back out as the LRC dialect upstream's parser reads: word cues become enhanced-LRC word tags, synced lines
 * become LRC lines and unsynced lyrics stay plain text.
 */
object JellyfinLyricsProvider {
    const val NAME = "Jellyfin"

    suspend fun getLyrics(
        itemId: String?,
        api: JellyfinApi = Jellyfin.api,
    ): String? {
        if (itemId == null || !api.isLoggedIn || !isJellyfinItemId(itemId)) return null
        val lyrics =
            try {
                api.get<JellyfinLyrics>("Audio/$itemId/Lyrics")
            } catch (e: JellyfinException) {
                // The server answers 404 when the song has no lyrics.
                if (e.status == HTTP_NOT_FOUND) return null
                throw e
            }
        return jellyfinLyricsToLrc(lyrics.lyrics)
    }

    private const val HTTP_NOT_FOUND = 404
}

internal fun jellyfinLyricsToLrc(lines: List<JellyfinLyricLine>): String? {
    if (lines.none { it.text.isNotBlank() }) return null
    if (lines.all { it.start == null }) return lines.joinToString("\n") { it.text.trim() }.trim()
    return lines
        .mapNotNull { line -> line.start?.let { start -> "[${lrcTimestamp(start)}]${line.wordTaggedText() ?: line.text.trim()}" } }
        .joinToString("\n")
}

/** `<start>word <end>` per cue; a closing tag is only written when a word ends before the next one starts. */
private fun JellyfinLyricLine.wordTaggedText(): String? {
    val cues =
        cues
            .orEmpty()
            .filter { it.position >= 0 && it.endPosition > it.position && it.endPosition <= text.length }
            .sortedBy { it.position }
            .takeIf { it.isNotEmpty() }
            ?: return null
    return buildString {
        append(text.substring(0, cues.first().position).trimStart())
        cues.forEachIndexed { index, cue ->
            val next = cues.getOrNull(index + 1)
            // Cue ranges cover the word only; the text up to the next cue (usually a space) belongs to it too.
            append('<').append(lrcTimestamp(cue.start)).append('>')
            append(text.substring(cue.position, next?.position ?: text.length).let { if (next == null) it.trimEnd() else it })
            val end = cue.end
            if (end != null && (next == null || end < next.start)) append('<').append(lrcTimestamp(end)).append('>')
        }
    }
}

private fun lrcTimestamp(ticks: Long): String {
    val totalMs = (ticks / JELLYFIN_TICKS_PER_MS).coerceAtLeast(0)
    val minutes = totalMs / 60_000
    val seconds = totalMs / 1_000 % 60
    val millis = totalMs % 1_000
    return "${minutes.toString().padStart(2, '0')}:${seconds.toString().padStart(2, '0')}.${millis.toString().padStart(3, '0')}"
}

/**
 * Jellyfin song ids are meaningless to third-party lyrics sources, so they get none. Only the Jellyfin source and the
 * automatic order, which passes the id on to it, keep the id.
 */
fun hidesJellyfinIdFrom(
    provider: LyricsProvider,
    videoId: String?,
): Boolean = provider != LyricsProvider.JELLYFIN && provider != LyricsProvider.AUTO && videoId != null && isJellyfinItemId(videoId)

/** Every source but the server, the user's own lyrics and the automatic order, which only lists the server then. */
fun skipsWhileServerOnly(provider: LyricsProvider): Boolean =
    JellyfinServerOnly.isOn && provider !in setOf(LyricsProvider.JELLYFIN, LyricsProvider.USER, LyricsProvider.AUTO)
