package com.ytmandroid.app

import com.ytmandroid.app.data.api.ArtworkUtils
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ArtworkUtilsTest {
    @Test
    fun upgradesGoogleUserContentAndPreservesCrop() {
        val artistAvatar = "https://yt3.ggpht.com/abc=s88-c-k-c0x00ffffff-no-rj"
        assertEquals(
            "https://yt3.ggpht.com/abc=w544-h544-p-l90-rj",
            ArtworkUtils.upgradeThumbnail(artistAvatar, 544, highResEnabled = true)
        )

        val albumCover = "https://lh3.googleusercontent.com/xyz=w120-h120-l90-rj"
        assertEquals(
            "https://lh3.googleusercontent.com/xyz=w1080-h1080-l90-rj",
            ArtworkUtils.heroArtwork(albumCover, highResEnabled = true)
        )

        // Wide banner does not get square crop flag
        val banner = "https://lh3.googleusercontent.com/ban=w1440-h600-p-l90-rj"
        assertEquals(
            "https://lh3.googleusercontent.com/ban=w544-h544-l90-rj",
            ArtworkUtils.upgradeThumbnail(banner, 544, highResEnabled = true)
        )
    }

    @Test
    fun upgradesYtimgAndCapsWhenDataSaverOn() {
        val ytimg = "https://i.ytimg.com/vi/dQw4w9WgXcQ/mqdefault.jpg?sqp=123"
        assertEquals(
            "https://i.ytimg.com/vi/dQw4w9WgXcQ/hq720.jpg",
            ArtworkUtils.upgradeThumbnail(ytimg, 544, highResEnabled = true)
        )
        assertEquals(
            ytimg,
            ArtworkUtils.upgradeThumbnail(ytimg, 544, highResEnabled = false)
        )

        val albumCover = "https://lh3.googleusercontent.com/xyz=w120-h120-l90-rj"
        assertEquals(
            "https://lh3.googleusercontent.com/xyz=w256-h256-l90-rj",
            ArtworkUtils.heroArtwork(albumCover, highResEnabled = false)
        )

        assertNull(ArtworkUtils.upgradeThumbnail(null))
    }
}
