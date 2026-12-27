package com.ytmandroid.app

import com.ytmandroid.app.data.api.YtmParser
import com.ytmandroid.app.data.auth.AuthHelpers
import com.ytmandroid.app.data.settings.AudioQuality
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AuthAndQualityTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun computeSapisidAuth_formatsAllSchemes() {
        val cookie = "SID=abc; SAPISID=mysapisid; __Secure-1PAPISID=p1; __Secure-3PAPISID=p3"
        val auth = AuthHelpers.computeSapisidAuth(cookie, "https://music.youtube.com", timestampSec = 1700000000L)
        assertNotNull(auth)
        val parts = auth!!.split(' ')
        assertEquals(6, parts.size) // 3 schemes * 2 tokens
        assertEquals("SAPISIDHASH", parts[0])
        assertTrue(parts[1].matches(Regex("1700000000_[0-9a-f]{40}")))
        assertEquals("SAPISID1PHASH", parts[2])
        assertEquals("SAPISID3PHASH", parts[4])

        assertNull(AuthHelpers.computeSapisidAuth("SID=only", "https://music.youtube.com", 1700000000L))
    }

    @Test
    fun mergeSetCookies_updatesOnlyYoutubeDomain() {
        val existing = "SAPISID=old; __Secure-1PSIDTS=t1"
        val updated = AuthHelpers.mergeSetCookies(
            existing,
            listOf(
                "__Secure-1PSIDTS=t2; Domain=.youtube.com; Path=/; Secure",
                "OTHER=ignored; Domain=.example.com; Path=/"
            )
        )
        assertEquals("SAPISID=old; __Secure-1PSIDTS=t2", updated)
    }

    @Test
    fun pickAudioStream_respectsQualityAndPreferHls() {
        val playerRaw = """
            {
              "playabilityStatus": { "status": "OK" },
              "streamingData": {
                "hlsManifestUrl": "https://manifest.googlevideo.com/hls/master",
                "adaptiveFormats": [
                  { "itag": 139, "url": "https://cdn/139.m4a", "averageBitrate": 48000 },
                  { "itag": 140, "url": "https://cdn/140.m4a", "averageBitrate": 129000 },
                  { "itag": 251, "url": "https://cdn/251.webm", "averageBitrate": 158000 }
                ]
              }
            }
        """.trimIndent()
        val obj = json.parseToJsonElement(playerRaw).jsonObject

        val high = YtmParser.pickAudioStream(obj, "UA", AudioQuality.HIGH, preferHls = false)!!
        assertEquals("https://cdn/251.webm", high.url)
        assertEquals("OPUS • 158 kbps", high.codecLabel)

        val medium = YtmParser.pickAudioStream(obj, "UA", AudioQuality.MEDIUM, preferHls = false)!!
        assertEquals("https://cdn/140.m4a", medium.url)
        assertEquals("AAC • 129 kbps", medium.codecLabel)

        val low = YtmParser.pickAudioStream(obj, "UA", AudioQuality.LOW, preferHls = false)!!
        assertEquals("https://cdn/139.m4a", low.url)
        assertEquals("AAC • 48 kbps", low.codecLabel)

        val hls = YtmParser.pickAudioStream(obj, "UA", AudioQuality.HIGH, preferHls = true)!!
        assertTrue(hls.isHls)
        assertEquals("HLS • AAC", hls.codecLabel)
    }

    @Test
    fun `normalizeCookieHeader flattens multi-line DevTools copy and strips quotes`() {
        val raw = """
            "Cookie:
            SAPISID=abc123/xyz;
            __Secure-1PAPISID=tok_1
            HSID=hh1
            SID=ss1"
        """.trimIndent()
        val normalized = com.ytmandroid.app.data.auth.AuthHelpers.normalizeCookieHeader(raw)
        assertEquals("SAPISID=abc123/xyz; __Secure-1PAPISID=tok_1; HSID=hh1; SID=ss1", normalized)
        assertEquals("SAPISID=abcd; SID=def", com.ytmandroid.app.data.auth.AuthHelpers.normalizeCookieHeader("SAPISID=ab\ncd; SID=def"))
        assertEquals("SAPISID=abc", com.ytmandroid.app.data.auth.AuthHelpers.normalizeCookieHeader("Cookie: \"SAPISID=abc\""))
    }

    @Test
    fun `hasAuthCookie requires non-empty first-party SAPISID or 1PAPISID`() {
        assertTrue(com.ytmandroid.app.data.auth.AuthHelpers.hasAuthCookie("PREF=tz=UTC; SAPISID=abc"))
        assertTrue(com.ytmandroid.app.data.auth.AuthHelpers.hasAuthCookie("__Secure-1PAPISID=def"))
        org.junit.Assert.assertFalse(
            com.ytmandroid.app.data.auth.AuthHelpers.hasAuthCookie("SAPISID=; __Secure-3PAPISID=only3p")
        )
        org.junit.Assert.assertFalse(
            com.ytmandroid.app.data.auth.AuthHelpers.hasAuthCookie("PREF=tz=UTC; VISITOR_INFO1_LIVE=xyz")
        )
    }
}
