package com.ytmandroid.app

import com.ytmandroid.app.data.lyrics.LyricsClient
import org.junit.Assert.assertEquals
import org.junit.Test

class LyricsParserTest {
    @Test
    fun parseLrc_handlesMultiTagsAndSorting() {
        val lrc = """
            [ti:Test Song]
            [00:25.50]Second line
            [00:10.00][01:05.250]Chorus line
        """.trimIndent()

        val lines = LyricsClient.parseLrc(lrc, songDurationMs = 90_000L)
        assertEquals(3, lines.size)
        assertEquals(10_000L, lines[0].startMs)
        assertEquals("Chorus line", lines[0].text)
        assertEquals(25_500L, lines[1].startMs)
        assertEquals("Second line", lines[1].text)
        assertEquals(65_250L, lines[2].startMs)
        assertEquals(90_000L, lines[2].endMs)
    }

    @Test
    fun parseTtml_parsesTimestampsAndStripsXml() {
        val ttml = """
            <tt><body><div>
              <p begin="00:00:12.500" end="00:00:16.000"><span begin="00:00:12.500" end="00:00:14.000">Hello</span> &amp; <span begin="00:00:14.200" end="00:00:16.000">world</span></p>
              <p begin="18.2s">Next line</p>
            </div></body></tt>
        """.trimIndent()

        val lines = LyricsClient.parseTtml(ttml, songDurationMs = 30_000L)
        assertEquals(2, lines.size)
        assertEquals(12_500L, lines[0].startMs)
        assertEquals(16_000L, lines[0].endMs)
        assertEquals("Hello & world", lines[0].text)
        assertEquals(2, lines[0].words.size)
        assertEquals("Hello", lines[0].words[0].text)
        assertEquals(14_000L, lines[0].words[0].endMs)
        assertEquals("world", lines[0].words[1].text)
        assertEquals(18_200L, lines[1].startMs)
        assertEquals(30_000L, lines[1].endMs)
        assertEquals("Next line", lines[1].text)
    }

    @Test
    fun cleanTrackTitle_stripsVideoTagsAndRemaster() {
        assertEquals("Espresso", LyricsClient.cleanTrackTitle("Espresso (Official Video)"))
        assertEquals("Starboy", LyricsClient.cleanTrackTitle("Starboy (feat. Daft Punk) [Official Audio]"))
        assertEquals("Yesterday", LyricsClient.cleanTrackTitle("Yesterday - Remastered 2009"))
    }
}
