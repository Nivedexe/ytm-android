package com.ytmandroid.app

import com.ytmandroid.app.data.importer.SpotifyUrlParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpotifyUrlParserTest {
    @Test
    fun `parses standard localized and URI playlist formats`() {
        assertEquals(
            "37i9dQZF1DXcBWIGoYBM5M",
            SpotifyUrlParser.parsePlaylistId("https://open.spotify.com/playlist/37i9dQZF1DXcBWIGoYBM5M").getOrThrow()
        )
        assertEquals(
            "4hOKQuZbraPDIfaGbM3lKI",
            SpotifyUrlParser.parsePlaylistId("https://open.spotify.com/intl-es/playlist/4hOKQuZbraPDIfaGbM3lKI?si=abc123").getOrThrow()
        )
        assertEquals(
            "6yPiKpy7evrwvZodByKvM9",
            SpotifyUrlParser.parsePlaylistId("spotify:playlist:6yPiKpy7evrwvZodByKvM9").getOrThrow()
        )
        assertEquals(
            "6yPiKpy7evrwvZodByKvM9",
            SpotifyUrlParser.parsePlaylistId("spotify:user:spotify:playlist:6yPiKpy7evrwvZodByKvM9").getOrThrow()
        )
        assertEquals(
            "SamplePlaylistId012345",
            SpotifyUrlParser.parsePlaylistId(
                "https://open.spotify.com/playlist/SamplePlaylistId012345?si=sampleShareToken&utm_source=copy-link&sci=spotify%3Acard-config%3AsampleCardConfig00001"
            ).getOrThrow()
        )
    }

    @Test
    fun `rejects blank non-playlist and malformed inputs`() {
        assertTrue(SpotifyUrlParser.parsePlaylistId("").isFailure)
        assertTrue(SpotifyUrlParser.parsePlaylistId("https://example.com/playlist/1234567890").isFailure)
        assertTrue(SpotifyUrlParser.parsePlaylistId("https://open.spotify.com/track/4uLU6hMCjMI75M1A2tKUQC").isFailure)
        assertTrue(SpotifyUrlParser.parsePlaylistId("https://open.spotify.com/album/123456789012").isFailure)
        assertTrue(SpotifyUrlParser.parsePlaylistId("spotify:track:4uLU6hMCjMI75M1A2tKUQC").isFailure)
        assertTrue(SpotifyUrlParser.parsePlaylistId("https://open.spotify.com/playlist/short").isFailure)
    }
}
