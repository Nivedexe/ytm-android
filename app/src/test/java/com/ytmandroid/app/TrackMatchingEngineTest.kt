package com.ytmandroid.app

import com.ytmandroid.app.data.importer.MatchConfidence
import com.ytmandroid.app.data.importer.SpotifyTrackItem
import com.ytmandroid.app.data.importer.TrackMatchingEngine
import com.ytmandroid.app.data.importer.TrackNormalizer
import com.ytmandroid.app.data.importer.YouTubeMusicSearchAdapter
import com.ytmandroid.app.data.model.Track
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackMatchingEngineTest {
    @Test
    fun `isrc and exact studio match yield high confidence`() = runTest {
        val adapter = object : YouTubeMusicSearchAdapter {
            override suspend fun searchSongs(query: String): List<Track> = when (query) {
                "GBUM71029604" -> listOf(
                    Track(
                        id = "vid_isrc",
                        title = "Blinding Lights",
                        artist = "The Weeknd",
                        album = "After Hours",
                        durationSec = 200
                    )
                )
                else -> emptyList()
            }
        }
        val engine = TrackMatchingEngine(adapter)
        val source = SpotifyTrackItem(
            playlistPosition = 0,
            spotifyId = "sp1",
            title = "Blinding Lights - 2020 Remaster (feat. Nobody)",
            primaryArtist = "The Weeknd",
            albumName = "After Hours (Deluxe)",
            durationMs = 200_000L,
            isrc = "GBUM71029604"
        )
        val result = engine.matchTrack(source)
        assertEquals(MatchConfidence.HIGH, result.confidence)
        assertEquals("vid_isrc", result.selectedCandidate?.videoId)
        assertTrue(result.selectedCandidate?.matchedByIsrc == true)
    }

    @Test
    fun `normalizes unicode punctuation and featured artists`() = runTest {
        val adapter = object : YouTubeMusicSearchAdapter {
            override suspend fun searchSongs(query: String): List<Track> = listOf(
                Track(
                    id = "vid_cafe",
                    title = "Cafe del Mar",
                    artist = "Rosalia, Travis Scott",
                    album = "Motomami",
                    durationSec = 185
                )
            )
        }
        val engine = TrackMatchingEngine(adapter)
        val source = SpotifyTrackItem(
            playlistPosition = 0,
            spotifyId = "sp2",
            title = "Café del Mar (feat. Travis Scott)",
            primaryArtist = "Rosalía",
            albumName = "Motomami",
            durationMs = 185_000L
        )
        val result = engine.matchTrack(source)
        assertEquals(MatchConfidence.HIGH, result.confidence)
        assertEquals("vid_cafe", result.selectedCandidate?.videoId)
    }

    @Test
    fun `studio track never auto matches remix live acoustic or cover`() = runTest {
        val adapter = object : YouTubeMusicSearchAdapter {
            override suspend fun searchSongs(query: String): List<Track> = listOf(
                Track("v_remix", "Levitating (Club Remix)", "Dua Lipa", durationSec = 203),
                Track("v_live", "Levitating (Live at Wembley)", "Dua Lipa", durationSec = 210),
                Track("v_cover", "Levitating (Piano Cover)", "Dua Lipa", durationSec = 200)
            )
        }
        val engine = TrackMatchingEngine(adapter)
        val studioSource = SpotifyTrackItem(
            playlistPosition = 0,
            spotifyId = "sp_lev",
            title = "Levitating",
            primaryArtist = "Dua Lipa",
            durationMs = 203_000L
        )
        val review = engine.matchTrack(studioSource)
        assertNotEquals(MatchConfidence.HIGH, review.confidence)
        assertTrue(review.candidates.all { c -> c.confidence != MatchConfidence.HIGH })
        assertTrue(review.candidates.first().matchNotes.any { it.contains("Version mismatch") })
    }

    @Test
    fun `remix source matches remix version cleanly`() = runTest {
        val adapter = object : YouTubeMusicSearchAdapter {
            override suspend fun searchSongs(query: String): List<Track> = listOf(
                Track("v_studio", "Summertime Sadness", "Lana Del Rey", durationSec = 265),
                Track("v_remix", "Summertime Sadness (Cedric Gervais Remix)", "Lana Del Rey", durationSec = 214)
            )
        }
        val engine = TrackMatchingEngine(adapter)
        val remixSource = SpotifyTrackItem(
            playlistPosition = 0,
            spotifyId = "sp_rem",
            title = "Summertime Sadness (Cedric Gervais Remix)",
            primaryArtist = "Lana Del Rey",
            durationMs = 214_000L
        )
        val review = engine.matchTrack(remixSource)
        assertEquals(MatchConfidence.HIGH, review.confidence)
        assertEquals("v_remix", review.selectedCandidate?.videoId)
    }

    @Test
    fun `unrelated missing track returns low confidence without silent substitution`() = runTest {
        val adapter = object : YouTubeMusicSearchAdapter {
            override suspend fun searchSongs(query: String): List<Track> = listOf(
                Track("v_wrong", "Completely Different Jazz Piece", "Miles Quartet", durationSec = 410)
            )
        }
        val engine = TrackMatchingEngine(adapter)
        val source = SpotifyTrackItem(
            playlistPosition = 0,
            spotifyId = "sp_missing",
            title = "Obscure Synthwave Anthem",
            primaryArtist = "Unknown Artist",
            durationMs = 195_000L
        )
        val review = engine.matchTrack(source)
        assertEquals(MatchConfidence.LOW, review.confidence)
        assertNull(review.selectedCandidate)
    }

    @Test
    fun `dedupeKey groups identical normalized songs`() {
        val a = SpotifyTrackItem(0, null, "Midnight City - 2011 Remaster", "M83")
        val b = SpotifyTrackItem(1, null, "Midnight City", "M83")
        assertEquals(TrackNormalizer.dedupeKey(a), TrackNormalizer.dedupeKey(b))
    }
}
