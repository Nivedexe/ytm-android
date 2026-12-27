package com.ytmandroid.app

import com.ytmandroid.app.data.api.ShareLinkUtils
import org.junit.Assert.assertEquals
import org.junit.Test

class ShareLinkUtilsTest {

    @Test
    fun generatesMusicAndYoutubeShareUrls() {
        assertEquals("https://music.youtube.com/watch?v=abc123", ShareLinkUtils.trackUrl("abc123", false))
        assertEquals("https://www.youtube.com/watch?v=abc123", ShareLinkUtils.trackUrl("abc123", true))

        assertEquals("https://music.youtube.com/playlist?list=PL123", ShareLinkUtils.playlistUrl("VLPL123", false))
        assertEquals("https://www.youtube.com/playlist?list=PL123", ShareLinkUtils.playlistUrl("MPSPPL123", true))

        assertEquals("https://music.youtube.com/browse/MPRE1", ShareLinkUtils.albumUrl("MPRE1", null, true))
        assertEquals("https://www.youtube.com/playlist?list=OLAK5uy_x", ShareLinkUtils.albumUrl("MPRE1", "OLAK5uy_x", true))
        assertEquals("https://music.youtube.com/browse/MPRE1", ShareLinkUtils.albumUrl("MPRE1", "OLAK5uy_x", false))

        assertEquals("https://music.youtube.com/channel/UC123", ShareLinkUtils.artistUrl("UC123", false))
        assertEquals("https://www.youtube.com/channel/UC123", ShareLinkUtils.artistUrl("UC123", true))
    }
}
