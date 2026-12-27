package com.ytmandroid.app

import com.ytmandroid.app.data.api.SponsorBlockClient
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SponsorBlockTest {

    @Test
    fun hashPrefix4IsLowercaseFourHexChars() {
        val prefix = SponsorBlockClient.hashPrefix4("dQw4w9WgXcQ")
        assertEquals(4, prefix.length)
        assertTrue(prefix.matches(Regex("[0-9a-f]{4}")))
    }

    @Test
    fun parseSegmentsFiltersByVideoAndActionAndSorts() {
        val payload = """
            [
              {
                "videoID": "otherVideo",
                "segments": [
                  {"actionType": "skip", "segment": [0.0, 10.0], "videoDuration": 200.0}
                ]
              },
              {
                "videoID": "targetVid12",
                "segments": [
                  {"actionType": "skip", "segment": [180.5, 195.0], "videoDuration": 200.0},
                  {"actionType": "mute", "segment": [50.0, 60.0], "videoDuration": 200.0},
                  {"actionType": "skip", "segment": [10.0, 10.2], "videoDuration": 200.0},
                  {"actionType": "skip", "segment": [0.0, 12.5], "videoDuration": 200.0}
                ]
              }
            ]
        """.trimIndent()

        val segs = SponsorBlockClient.parseSegments(payload, "targetVid12")
        assertEquals(2, segs.size)
        assertEquals(0L, segs[0].startMs)
        assertEquals(12_500L, segs[0].endMs)
        assertEquals(180_500L, segs[1].startMs)
        assertEquals(195_000L, segs[1].endMs)
        assertTrue(segs[0].fits(201.0))
        assertFalse(segs[0].fits(240.0))
    }
}
