package com.ytmandroid.app

import com.ytmandroid.app.data.api.ExternalLinkResolver
import com.ytmandroid.app.data.api.ParsedMusicLink
import com.ytmandroid.app.data.api.TikTokExtract
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExternalLinkResolverTest {

    @Test
    fun parseUrl_recognizesSpotifyAppleShazamTikTokAndYoutubeLinks() {
        assertEquals(
            ParsedMusicLink.SpotifyTrack("4PTG3Z6ehGkBFwjybzWkR8"),
            ExternalLinkResolver.parseUrl("https://open.spotify.com/track/4PTG3Z6ehGkBFwjybzWkR8?si=abc")
        )
        assertEquals(
            ParsedMusicLink.SpotifyAlbum("6eUW0wxWtzkFdaEFsTJto6"),
            ExternalLinkResolver.parseUrl("https://open.spotify.com/intl-de/album/6eUW0wxWtzkFdaEFsTJto6")
        )
        val pl = ExternalLinkResolver.parseUrl("https://open.spotify.com/playlist/SamplePlaylistId012345?si=sample")
        assertTrue(pl is ParsedMusicLink.SpotifyPlaylist && pl.id == "SamplePlaylistId012345")

        assertEquals(
            ParsedMusicLink.ShortLink("https://spotify.link/ZcVGq9dB2Mb"),
            ExternalLinkResolver.parseUrl("https://spotify.link/ZcVGq9dB2Mb")
        )
        assertEquals(
            ParsedMusicLink.AppleSong("1559523359", "us"),
            ExternalLinkResolver.parseUrl("https://music.apple.com/us/album/never-gonna-give-you-up/1559523357?i=1559523359")
        )
        assertEquals(
            ParsedMusicLink.AppleAlbum("1559523357", "gb"),
            ExternalLinkResolver.parseUrl("https://music.apple.com/gb/album/3-originals/1559523357")
        )
        assertEquals(
            ParsedMusicLink.ShazamTrack("5933917"),
            ExternalLinkResolver.parseUrl("https://www.shazam.com/de-de/track/5933917/stairway-to-heaven")
        )
        assertEquals(
            ParsedMusicLink.TikTokVideo("scout2015", "6718335390845095173"),
            ExternalLinkResolver.parseUrl("https://www.tiktok.com/@scout2015/video/6718335390845095173")
        )
        assertEquals(
            ParsedMusicLink.TikTokSound("Never Gonna Give You Up"),
            ExternalLinkResolver.parseUrl("https://www.tiktok.com/music/Never-Gonna-Give-You-Up-6705100960446122754")
        )
        assertEquals(
            ParsedMusicLink.YouTubeVideo("dQw4w9WgXcQ"),
            ExternalLinkResolver.parseUrl("https://youtu.be/dQw4w9WgXcQ?t=10")
        )
        assertNull(ExternalLinkResolver.parseUrl("just a normal search query"))
        assertNull(ExternalLinkResolver.parseUrl("https://evil.example.com/track/4PTG3Z6ehGkBFwjybzWkR8"))
    }

    @Test
    fun parsers_extractMetadataFromSpotifyAppleShazamAndTikTokPayloads() {
        val spotifyHtml = """
            <html><script id="__NEXT_DATA__" type="application/json">{"props":{"pageProps":{"state":{"data":{"entity":{"name":"Get Lucky","artists":[{"name":"Daft Punk"},{"name":"Pharrell Williams"}],"duration":248000}}}}}}</script></html>
        """.trimIndent()
        val spMeta = ExternalLinkResolver.parseSpotifyEmbedHtml(spotifyHtml)!!
        assertEquals("Get Lucky", spMeta.title)
        assertEquals("Daft Punk, Pharrell Williams", spMeta.artist)
        assertEquals(248, spMeta.durationSec)

        val itunes = """
            {"results":[{"trackName":"Never Gonna Give You Up","artistName":"Rick Astley","trackTimeMillis":213000}]}
        """.trimIndent()
        val apMeta = ExternalLinkResolver.parseItunesLookupJson(itunes)!!
        assertEquals("Never Gonna Give You Up", apMeta.title)
        assertEquals("Rick Astley", apMeta.artist)
        assertEquals(213, apMeta.durationSec)

        val shazam = """{"title":"Stairway to Heaven","subtitle":"Led Zeppelin"}"""
        val shMeta = ExternalLinkResolver.parseShazamDiscoveryJson(shazam)!!
        assertEquals("Stairway to Heaven", shMeta.title)
        assertEquals("Led Zeppelin", shMeta.artist)

        val ttHeard = """
            <html><script id="__UNIVERSAL_DATA_FOR_REHYDRATION__" type="application/json">{"__DEFAULT_SCOPE__":{"webapp.video-detail":{"itemInfo":{"itemStruct":{"music":{"title":"original sound","original":true,"tt2dsp":{"tt_to_dsp_song_infos":[{"Platform":3,"SongId":"0pDm4yIa48J2C8pEP7XWJO"},{"Platform":1,"SongId":"1196431693"}]}}}}}}}</script></html>
        """.trimIndent()
        assertEquals(TikTokExtract.AppleId("1196431693"), ExternalLinkResolver.parseTikTokHtml(ttHeard))

        val ttOwn = """
            <html><script id="__UNIVERSAL_DATA_FOR_REHYDRATION__" type="application/json">{"__DEFAULT_SCOPE__":{"webapp.video-detail":{"itemInfo":{"itemStruct":{"music":{"title":"original sound - tiff","authorName":"tiff","original":true}}}}}}</script></html>
        """.trimIndent()
        assertEquals(TikTokExtract.OwnSound, ExternalLinkResolver.parseTikTokHtml(ttOwn))
    }
}
