package com.ytmandroid.app

import com.ytmandroid.app.data.importer.PendingPkceAuth
import com.ytmandroid.app.data.importer.SpotifyApiException
import com.ytmandroid.app.data.importer.SpotifyAuthManager
import com.ytmandroid.app.data.importer.SpotifyCsvParser
import com.ytmandroid.app.data.importer.SpotifyHttpRequest
import com.ytmandroid.app.data.importer.SpotifyHttpResponse
import com.ytmandroid.app.data.importer.SpotifyHttpTransport
import com.ytmandroid.app.data.importer.SpotifyItemAvailability
import com.ytmandroid.app.data.importer.SpotifyPlaylistService
import com.ytmandroid.app.data.importer.SpotifyTokenData
import com.ytmandroid.app.data.importer.SpotifyTokenStore
import com.ytmandroid.app.data.importer.SpotifyTrackMapper
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

private class ServiceTestStore(initial: SpotifyTokenData?) : SpotifyTokenStore {
    var tok: SpotifyTokenData? = initial
    override fun load(): SpotifyTokenData? = tok
    override fun save(token: SpotifyTokenData) { tok = token }
    override fun clear() { tok = null }
    override fun loadClientId(): String? = "cid"
    override fun saveClientId(clientId: String) {}
    override fun loadPendingAuth(): PendingPkceAuth? = null
    override fun savePendingAuth(pending: PendingPkceAuth?) {}
}

class SpotifyPlaylistServiceTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun trackEntryJson(idx: Int): String = """
        {
          "is_local": false,
          "track": {
            "id": "sp_$idx",
            "type": "track",
            "name": "Track $idx",
            "duration_ms": 200000,
            "explicit": ${idx % 2 == 0},
            "is_playable": true,
            "artists": [{"name": "Artist $idx"}, {"name": "Feat $idx"}],
            "album": {"name": "Album $idx"},
            "external_ids": {"isrc": "USRC00000$idx"}
          }
        }
    """.trimIndent()

    @Test
    fun `fetches multi-page playlists and large 250-track playlist`() = runTest {
        val page1Items = (0 until 100).joinToString(",") { trackEntryJson(it) }
        val page2Items = (100 until 200).joinToString(",") { trackEntryJson(it) }
        val page3Items = (200 until 250).joinToString(",") { trackEntryJson(it) }

        val transport = object : SpotifyHttpTransport {
            override suspend fun execute(request: SpotifyHttpRequest): SpotifyHttpResponse = when (request.url) {
                "https://api.spotify.com/v1/playlists/pl_big?additional_types=track,episode" -> SpotifyHttpResponse(
                    200,
                    """
                    {
                      "id": "pl_big",
                      "name": "Big Mix",
                      "owner": {"display_name": "Sample Listener"},
                      "tracks": {
                        "total": 250,
                        "next": "https://api.spotify.com/v1/playlists/pl_big/tracks?offset=100&limit=100",
                        "items": [$page1Items]
                      }
                    }
                    """.trimIndent()
                )
                "https://api.spotify.com/v1/playlists/pl_big/tracks?offset=100&limit=100" -> SpotifyHttpResponse(
                    200,
                    """
                    {
                      "next": "https://api.spotify.com/v1/playlists/pl_big/tracks?offset=200&limit=100",
                      "items": [$page2Items]
                    }
                    """.trimIndent()
                )
                "https://api.spotify.com/v1/playlists/pl_big/tracks?offset=200&limit=100" -> SpotifyHttpResponse(
                    200,
                    """
                    {
                      "next": null,
                      "items": [$page3Items]
                    }
                    """.trimIndent()
                )
                "https://api.spotify.com/v1/playlists/pl_empty?additional_types=track,episode" -> SpotifyHttpResponse(
                    200,
                    """
                    {
                      "id": "pl_empty",
                      "name": "Empty Mix",
                      "owner": {"display_name": "Sample Listener"},
                      "tracks": { "total": 0, "next": null, "items": [] }
                    }
                    """.trimIndent()
                )
                else -> SpotifyHttpResponse(404, """{"error":{"message":"Not found"}}""")
            }
        }

        val auth = SpotifyAuthManager(
            tokenStore = ServiceTestStore(SpotifyTokenData("ok", "ref", System.currentTimeMillis() + 3_600_000L)),
            transport = transport,
            defaultClientId = "cid"
        )
        val service = SpotifyPlaylistService(auth, transport, delayProvider = {})

        val (summary, tracks) = service.fetchPlaylistDetails("pl_big")
        assertEquals("Big Mix", summary.name)
        assertEquals(250, tracks.size)
        assertEquals(0, tracks.first().playlistPosition)
        assertEquals(249, tracks.last().playlistPosition)
        assertEquals("Track 249", tracks.last().title)

        val (emptySummary, emptyTracks) = service.fetchPlaylistDetails("pl_empty")
        assertEquals("Empty Mix", emptySummary.name)
        assertTrue(emptyTracks.isEmpty())
    }

    @Test
    fun `handles rate limit 429 retry private playlist 403 and network failure`() = runTest {
        var calls = 0
        val recordedWaits = mutableListOf<Long>()
        val transport = object : SpotifyHttpTransport {
            override suspend fun execute(request: SpotifyHttpRequest): SpotifyHttpResponse {
                calls++
                return when {
                    request.url.contains("pl_ratelimit") && calls == 1 ->
                        SpotifyHttpResponse(429, "", headers = mapOf("Retry-After" to listOf("2")))
                    request.url.contains("pl_ratelimit") ->
                        SpotifyHttpResponse(200, """{"id":"pl_ratelimit","name":"Recovered","owner":{"display_name":"U"},"tracks":{"total":0,"items":[]}}""")
                    request.url.contains("pl_private") ->
                        SpotifyHttpResponse(403, """{"error":{"message":"Forbidden"}}""")
                    request.url.contains("pl_offline") ->
                        throw IOException("Connection reset")
                    else -> SpotifyHttpResponse(404, "{}")
                }
            }
        }
        val auth = SpotifyAuthManager(
            tokenStore = ServiceTestStore(SpotifyTokenData("ok", "ref", System.currentTimeMillis() + 3_600_000L)),
            transport = transport,
            defaultClientId = "cid"
        )
        val service = SpotifyPlaylistService(auth, transport, delayProvider = { recordedWaits.add(it) })

        val (recovered, _) = service.fetchPlaylistDetails("pl_ratelimit")
        assertEquals("Recovered", recovered.name)
        assertEquals(listOf(2000L), recordedWaits)

        var accessDenied = false
        try {
            service.fetchPlaylistDetails("pl_private")
        } catch (e: SpotifyApiException.AccessDenied) {
            accessDenied = e.message?.contains("CSV", ignoreCase = true) == true
        }
        assertTrue(accessDenied)

        var netFailed = false
        try {
            service.fetchPlaylistDetails("pl_offline")
        } catch (_: SpotifyApiException.NetworkFailure) {
            netFailed = true
        }
        assertTrue(netFailed)
    }

    @Test
    fun `mapper handles null tracks local files episodes and unavailable tracks`() {
        val nullItem = SpotifyTrackMapper.mapPlaylistEntry(json.parseToJsonElement("""{"is_local":false,"track":null}""").jsonObject, 0)
        assertEquals(SpotifyItemAvailability.NULL_TRACK, nullItem.availability)

        val localItem = SpotifyTrackMapper.mapPlaylistEntry(
            json.parseToJsonElement("""{"is_local":true,"track":{"name":"My Recording","duration_ms":90000,"artists":[{"name":"Me"}]}}""").jsonObject,
            1
        )
        assertEquals(SpotifyItemAvailability.LOCAL_FILE, localItem.availability)

        val epItem = SpotifyTrackMapper.mapPlaylistEntry(
            json.parseToJsonElement("""{"is_local":false,"track":{"type":"episode","id":"ep1","name":"Ep 1","show":{"name":"Pod"},"duration_ms":600000}}""").jsonObject,
            2
        )
        assertEquals(SpotifyItemAvailability.EPISODE, epItem.availability)

        val unavail = SpotifyTrackMapper.mapPlaylistEntry(
            json.parseToJsonElement("""{"is_local":false,"track":{"type":"track","id":"t9","name":"Blocked","is_playable":false,"artists":[{"name":"A"}]}}""").jsonObject,
            3
        )
        assertEquals(SpotifyItemAvailability.UNAVAILABLE, unavail.availability)
    }

    @Test
    fun `csv parser handles quoted commas BOM and duration formats`() {
        val csv = "\uFEFFTrack Name,Artist Name(s),Album Name,Track Duration (ms),ISRC,Explicit,Track URI\n" +
            "\"Hello, World\",\"Artist One, Artist Two\",\"Debut Album\",215000,US1234567890,true,spotify:track:abc1234567890\n" +
            "Second Song,Solo Artist,EP,3:45,,false,\n"
        val items = SpotifyCsvParser.parse(csv)
        assertEquals(2, items.size)
        assertEquals("Hello, World", items[0].title)
        assertEquals("Artist One", items[0].primaryArtist)
        assertEquals(listOf("Artist Two"), items[0].additionalArtists)
        assertEquals(215_000L, items[0].durationMs)
        assertEquals("US1234567890", items[0].isrc)
        assertTrue(items[0].explicit)
        assertEquals("abc1234567890", items[0].spotifyId)
        assertEquals(225_000L, items[1].durationMs)
    }

    @Test
    fun `fetchPlaylistByUrl reads public embed without spotify login`() = runTest {
        val nextJson = """
            {
              "props": {
                "pageProps": {
                  "state": {
                    "data": {
                      "entity": {
                        "id": "SamplePlaylistId012345",
                        "type": "playlist",
                        "name": "Road Trip Mix",
                        "subtitle": "Sample Creator",
                        "coverArt": { "sources": [{ "url": "https://mosaic.scdn.co/640/abc" }] },
                        "trackList": [
                          {
                            "uri": "spotify:track:7MXVkk9YMctZqd1Srtv4MB",
                            "title": "Starboy",
                            "subtitle": "The Weeknd,\u00A0Daft Punk",
                            "duration": 230453,
                            "isExplicit": true,
                            "isPlayable": true,
                            "entityType": "track"
                          },
                          {
                            "uri": "spotify:local:Artist:Album:Local+Song:180",
                            "title": "Local Song",
                            "subtitle": "Artist",
                            "duration": 180000,
                            "isExplicit": false,
                            "isPlayable": true,
                            "entityType": "track"
                          },
                          {
                            "uri": "spotify:episode:ep123",
                            "title": "Podcast Talk",
                            "subtitle": "Host",
                            "duration": 600000,
                            "isExplicit": false,
                            "isPlayable": true,
                            "entityType": "episode"
                          }
                        ]
                      }
                    }
                  }
                }
              }
            }
        """.trimIndent()
        val html = "<html><head><script id=\"__NEXT_DATA__\" type=\"application/json\">$nextJson</script></head><body></body></html>"

        val transport = object : SpotifyHttpTransport {
            override suspend fun execute(request: SpotifyHttpRequest): SpotifyHttpResponse = when {
                request.url == "https://open.spotify.com/embed/playlist/SamplePlaylistId012345" ->
                    SpotifyHttpResponse(200, html)
                request.url == "https://open.spotify.com/embed/playlist/private123456" ->
                    SpotifyHttpResponse(404, "<html>Not found</html>")
                else -> SpotifyHttpResponse(404, "{}")
            }
        }
        val loggedOutAuth = SpotifyAuthManager(
            tokenStore = ServiceTestStore(null),
            transport = transport,
            defaultClientId = ""
        )
        val service = SpotifyPlaylistService(loggedOutAuth, transport, delayProvider = {})

        val (summary, items) = service.fetchPlaylistByUrl("SamplePlaylistId012345")
        assertEquals("Road Trip Mix", summary.name)
        assertEquals("Sample Creator", summary.ownerName)
        assertEquals("https://mosaic.scdn.co/640/abc", summary.imageUrl)
        assertEquals(3, items.size)
        assertEquals("Starboy", items[0].title)
        assertEquals("The Weeknd", items[0].primaryArtist)
        assertEquals(listOf("Daft Punk"), items[0].additionalArtists)
        assertEquals(230453L, items[0].durationMs)
        assertTrue(items[0].explicit)
        assertEquals(SpotifyItemAvailability.LOCAL_FILE, items[1].availability)
        assertEquals(SpotifyItemAvailability.EPISODE, items[2].availability)

        var denied = false
        try {
            service.fetchPlaylistByUrl("private123456")
        } catch (_: SpotifyApiException.AccessDenied) {
            denied = true
        }
        assertTrue(denied)
    }
}
