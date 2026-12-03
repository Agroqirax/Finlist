package com.metrolist.shared.jellyfin

import com.metrolist.shared.api.lyrics.MlxParser
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class JellyfinLyricsTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun convert(response: String): String? = jellyfinLyricsToLrc(json.decodeFromString<JellyfinLyrics>(response).lyrics)

    // Reduced from GET /Audio/{id}/Lyrics for an .elrc file: cue ranges run up to the next word tag.
    @Test
    fun wordCuesKeepTheirTimingAndGaps() {
        val lrc =
            convert(
                """
                {"Metadata":{"IsSynced":true},"Lyrics":[
                  {"Text":"Hello world","Start":10000000,"Cues":[
                    {"Position":0,"EndPosition":6,"Start":10000000,"End":15000000},
                    {"Position":6,"EndPosition":11,"Start":15000000,"End":20000000}]},
                  {"Text":"Bye now","Start":30000000,"Cues":[
                    {"Position":0,"EndPosition":4,"Start":30000000,"End":34000000},
                    {"Position":4,"EndPosition":7,"Start":36000000,"End":null}]}
                ]}
                """,
            )
        val lines = MlxParser.parse(assertNotNull(lrc)).lines

        assertEquals(listOf(1000L, 3000L), lines.map { it.time })
        assertEquals(listOf("Hello world", "Bye now"), lines.map { it.text })
        val hello = assertNotNull(lines[0].words)
        assertEquals(listOf("Hello", "world"), hello.map { it.text })
        assertEquals(listOf(1.0, 1.5), hello.map { it.startTime })
        assertEquals(listOf(1.5, 2.0), hello.map { it.endTime })
        val bye = assertNotNull(lines[1].words)
        assertEquals(listOf(3.0, 3.6), bye.map { it.startTime })
        assertEquals(3.4, bye.first().endTime)
    }

    @Test
    fun lineSyncedLyricsBecomeLrcLines() {
        val lines =
            MlxParser
                .parse(
                    assertNotNull(
                        convert("""{"Lyrics":[{"Text":"First","Start":12340000},{"Text":"Second","Start":612000000}]}"""),
                    ),
                ).lines

        assertEquals(listOf(1234L, 61200L), lines.map { it.time })
        assertEquals(listOf("First", "Second"), lines.map { it.text })
        assertNull(lines[0].words)
    }

    @Test
    fun unsyncedLyricsStayPlainText() {
        assertEquals("First\nSecond", convert("""{"Lyrics":[{"Text":"First"},{"Text":"Second"}]}"""))
        assertNull(convert("""{"Lyrics":[]}"""))
    }
}
