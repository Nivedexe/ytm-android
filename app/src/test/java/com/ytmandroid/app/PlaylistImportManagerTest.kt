package com.ytmandroid.app

import com.ytmandroid.app.data.importer.ImportProgressManager
import com.ytmandroid.app.data.importer.ImportStage
import com.ytmandroid.app.data.importer.ImportStateStorage
import com.ytmandroid.app.data.importer.PendingPkceAuth
import com.ytmandroid.app.data.importer.PlaylistImportManager
import com.ytmandroid.app.data.importer.SpotifyAuthManager
import com.ytmandroid.app.data.importer.SpotifyHttpRequest
import com.ytmandroid.app.data.importer.SpotifyHttpResponse
import com.ytmandroid.app.data.importer.SpotifyHttpTransport
import com.ytmandroid.app.data.importer.SpotifyPlaylistService
import com.ytmandroid.app.data.importer.SpotifyTokenData
import com.ytmandroid.app.data.importer.SpotifyTokenStore
import com.ytmandroid.app.data.importer.TrackMatchingEngine
import com.ytmandroid.app.data.importer.YouTubeMusicPlaylistWriter
import com.ytmandroid.app.data.importer.YouTubeMusicSearchAdapter
import com.ytmandroid.app.data.model.BrowseTarget
import com.ytmandroid.app.data.model.CardItem
import com.ytmandroid.app.data.model.Track
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

private class InMemoryStateStorage : ImportStateStorage {
    var payload: String? = null
    override fun read(): String? = payload
    override fun write(content: String) { payload = content }
    override fun clear() { payload = null }
}

private class StaticTokenStore : SpotifyTokenStore {
    var token: SpotifyTokenData? = SpotifyTokenData("ok", "ref", Long.MAX_VALUE / 2)
    override fun load(): SpotifyTokenData? = token
    override fun save(token: SpotifyTokenData) { this.token = token }
    override fun clear() { token = null }
    override fun loadClientId(): String? = "cid"
    override fun saveClientId(clientId: String) {}
    override fun loadPendingAuth(): PendingPkceAuth? = null
    override fun savePendingAuth(pending: PendingPkceAuth?) {}
}

@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistImportManagerTest {
    private fun createDummyAuthAndService(): Pair<SpotifyAuthManager, SpotifyPlaylistService> {
        val transport = object : SpotifyHttpTransport {
            override suspend fun execute(request: SpotifyHttpRequest): SpotifyHttpResponse =
                SpotifyHttpResponse(200, "{}")
        }
        val auth = SpotifyAuthManager(StaticTokenStore(), transport, "cid")
        val service = SpotifyPlaylistService(auth, transport, delayProvider = {})
        return auth to service
    }

    @Test
    fun `imports tracks in order filters duplicates and detects existing playlist`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val storage = InMemoryStateStorage()
        val progress = ImportProgressManager(storage)
        val (auth, service) = createDummyAuthAndService()

        val searchAdapter = object : YouTubeMusicSearchAdapter {
            override suspend fun searchSongs(query: String): List<Track> = when {
                query.contains("Alpha") -> listOf(Track("yt_a", "Alpha", "Singer One", durationSec = 180))
                query.contains("Beta") -> listOf(Track("yt_b", "Beta", "Singer Two", durationSec = 200))
                else -> emptyList()
            }
        }

        val createdCalls = mutableListOf<Pair<String, List<String>>>()
        val addedCalls = mutableListOf<Triple<String, List<String>, Boolean>>()
        val writer = object : YouTubeMusicPlaylistWriter {
            override suspend fun fetchExistingPlaylists(): List<CardItem> = listOf(
                CardItem("Road Trip", "10 songs", null, BrowseTarget.Playlist("PL_OLD"))
            )
            override suspend fun createPlaylist(title: String, description: String, initialVideoIds: List<String>): String {
                createdCalls.add(title to initialVideoIds)
                return "PL_NEW_1"
            }
            override suspend fun addVideosBatch(playlistId: String, videoIds: List<String>, allowDuplicates: Boolean) {
                addedCalls.add(Triple(playlistId, videoIds, allowDuplicates))
            }
        }

        val manager = PlaylistImportManager(
            scope = TestScope(dispatcher),
            authManager = auth,
            playlistService = service,
            matchingEngine = TrackMatchingEngine(searchAdapter),
            searchAdapter = searchAdapter,
            playlistWriter = writer,
            progressManager = progress,
            batchSize = 2,
            ioDispatcher = dispatcher
        )

        val csv = """
            Track Name,Artist Name(s),Duration
            Alpha,Singer One,3:00
            Alpha,Singer One,3:00
            Beta,Singer Two,3:20
            ,Missing Artist,2:00
        """.trimIndent()

        manager.importCsvPlaylist("Road Trip", csv)
        advanceUntilIdle()

        val review = manager.uiState.value
        assertEquals(ImportStage.REVIEW, review.stage)
        val draft = review.activeDraft!!
        assertNotNull(draft.duplicateWarning)
        assertEquals(4, draft.totalCount)
        assertEquals(1, draft.duplicateCount)
        assertEquals(1, draft.unavailableCount)
        // Duplicates excluded by default -> Alpha (pos 0) and Beta (pos 2)
        assertEquals(listOf("yt_a", "yt_b"), draft.selectedToImportItems().map { it.selectedCandidate?.videoId })

        // Retaining duplicates includes pos 1 as well
        manager.setKeepDuplicates(draft.draftId, true)
        assertEquals(3, manager.uiState.value.activeDraft!!.selectedToImportItems().size)
        manager.setKeepDuplicates(draft.draftId, false)

        manager.startImport()
        advanceUntilIdle()

        val done = manager.uiState.value
        assertEquals(ImportStage.COMPLETED, done.stage)
        assertEquals(1, createdCalls.size)
        assertEquals("Road Trip", createdCalls[0].first)
        assertEquals(listOf("yt_a", "yt_b"), createdCalls[0].second)
        assertEquals(2, done.reports.single().addedCount)
        assertTrue(addedCalls.isEmpty())
    }

    @Test
    fun `partial failure retries only failed batch into same playlist without duplicating`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val storage = InMemoryStateStorage()
        val progress = ImportProgressManager(storage)
        val (auth, service) = createDummyAuthAndService()

        val searchAdapter = object : YouTubeMusicSearchAdapter {
            override suspend fun searchSongs(query: String): List<Track> = when {
                query.contains("Song 1") -> listOf(Track("v1", "Song 1", "A", durationSec = 180))
                query.contains("Song 2") -> listOf(Track("v2", "Song 2", "A", durationSec = 180))
                query.contains("Song 3") -> listOf(Track("v3", "Song 3", "A", durationSec = 180))
                query.contains("Song 4") -> listOf(Track("v4", "Song 4", "A", durationSec = 180))
                else -> emptyList()
            }
        }

        var createCount = 0
        var shouldFailBatch = true
        val addedLog = mutableListOf<List<String>>()
        val writer = object : YouTubeMusicPlaylistWriter {
            override suspend fun fetchExistingPlaylists(): List<CardItem> = emptyList()
            override suspend fun createPlaylist(title: String, description: String, initialVideoIds: List<String>): String {
                createCount++
                addedLog.add(initialVideoIds)
                return "PL_PERSISTED"
            }
            override suspend fun addVideosBatch(playlistId: String, videoIds: List<String>, allowDuplicates: Boolean) {
                assertEquals("PL_PERSISTED", playlistId)
                if (shouldFailBatch) {
                    throw IOException("Temporary batch failure")
                }
                addedLog.add(videoIds)
            }
        }

        val manager = PlaylistImportManager(
            scope = TestScope(dispatcher),
            authManager = auth,
            playlistService = service,
            matchingEngine = TrackMatchingEngine(searchAdapter),
            searchAdapter = searchAdapter,
            playlistWriter = writer,
            progressManager = progress,
            batchSize = 2,
            ioDispatcher = dispatcher
        )

        val csv = """
            Track Name,Artist Name(s),Duration
            Song 1,A,3:00
            Song 2,A,3:00
            Song 3,A,3:00
            Song 4,A,3:00
        """.trimIndent()
        manager.importCsvPlaylist("Large Batch", csv)
        advanceUntilIdle()

        manager.startImport()
        advanceUntilIdle()

        val failed = manager.uiState.value
        assertEquals(ImportStage.FAILED, failed.stage)
        assertEquals(1, createCount)
        assertEquals(2, failed.reports.single().addedCount)
        assertEquals(2, failed.reports.single().failedCount)

        // Simulate app restart using persisted storage
        val restoredProgress = ImportProgressManager(storage)
        val restoredManager = PlaylistImportManager(
            scope = TestScope(dispatcher),
            authManager = auth,
            playlistService = service,
            matchingEngine = TrackMatchingEngine(searchAdapter),
            searchAdapter = searchAdapter,
            playlistWriter = writer,
            progressManager = restoredProgress,
            batchSize = 2,
            ioDispatcher = dispatcher
        )
        assertTrue(restoredManager.uiState.value.hasResumableSession)
        restoredManager.resumePersistedSession()

        shouldFailBatch = false
        restoredManager.retryFailedAdditions()
        advanceUntilIdle()

        val recovered = restoredManager.uiState.value
        assertEquals(ImportStage.COMPLETED, recovered.stage)
        assertEquals(1, createCount) // Never creates a second playlist!
        assertEquals(4, recovered.reports.single().addedCount)
        assertEquals(0, recovered.reports.single().failedCount)
        assertEquals(listOf(listOf("v1", "v2"), listOf("v3", "v4")), addedLog)
    }

    @Test
    fun `supports cancelling an active matching job safely`() = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val storage = InMemoryStateStorage()
        val progress = ImportProgressManager(storage)
        val (auth, service) = createDummyAuthAndService()

        val slowAdapter = object : YouTubeMusicSearchAdapter {
            override suspend fun searchSongs(query: String): List<Track> {
                delay(5_000L)
                return emptyList()
            }
        }
        val writer = object : YouTubeMusicPlaylistWriter {
            override suspend fun fetchExistingPlaylists(): List<CardItem> = emptyList()
            override suspend fun createPlaylist(title: String, description: String, initialVideoIds: List<String>): String = "PL_X"
            override suspend fun addVideosBatch(playlistId: String, videoIds: List<String>, allowDuplicates: Boolean) {}
        }
        val manager = PlaylistImportManager(
            scope = TestScope(dispatcher),
            authManager = auth,
            playlistService = service,
            matchingEngine = TrackMatchingEngine(slowAdapter),
            searchAdapter = slowAdapter,
            playlistWriter = writer,
            progressManager = progress,
            ioDispatcher = dispatcher
        )

        manager.importCsvPlaylist("Slow", "Track Name,Artist Name(s)\nA,B\n")
        manager.cancelActiveJob()
        advanceUntilIdle()

        assertFalse(manager.uiState.value.stage == ImportStage.MATCHING)
    }
}
