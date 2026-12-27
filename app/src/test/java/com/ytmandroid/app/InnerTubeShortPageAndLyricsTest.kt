package com.ytmandroid.app

import com.ytmandroid.app.data.api.ShortPageKind
import com.ytmandroid.app.data.api.classifyShortPage
import com.ytmandroid.app.data.api.isGoogleBotCheckUrl
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InnerTubeShortPageAndLyricsTest {

    @Test
    fun isGoogleBotCheckUrl_matchesGoogleAndCountryDomainsOnly() {
        assertTrue(isGoogleBotCheckUrl("https://www.google.com/sorry/index?continue=https://music.youtube.com/"))
        assertTrue(isGoogleBotCheckUrl("https://google.com/sorry"))
        assertTrue(isGoogleBotCheckUrl("https://www.google.com.hk/sorry/index"))
        assertTrue(isGoogleBotCheckUrl("https://www.google.co.jp/sorry/index"))
        assertTrue(isGoogleBotCheckUrl("https://www.google.de/sorry/index"))

        assertFalse(isGoogleBotCheckUrl("https://www.google.de/search?q=sorry"))
        assertFalse(isGoogleBotCheckUrl("https://google.com.evil.net/sorry/index"))
        assertFalse(isGoogleBotCheckUrl("https://google.evil.com/sorry/index"))
        assertFalse(isGoogleBotCheckUrl("https://music.youtube.com/sorry/index"))
    }

    @Test
    fun classifyShortPage_distinguishesRegionBlockBotCheckAndTransientStubs() {
        assertEquals(
            ShortPageKind.REGION_UNAVAILABLE,
            classifyShortPage("<html><body>YouTube Music isn't available in your country</body></html>")
        )
        assertEquals(
            ShortPageKind.BOT_CHECK,
            classifyShortPage("""<form action="https://www.google.com/sorry/index"></form>""")
        )
        assertEquals(
            ShortPageKind.BOT_CHECK,
            classifyShortPage("Our systems have detected Unusual Traffic from your network.")
        )
        assertEquals(
            ShortPageKind.OTHER,
            classifyShortPage("<html><body>Before you continue</body></html>")
        )
    }
}
