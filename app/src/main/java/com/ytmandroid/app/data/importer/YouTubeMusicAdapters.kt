package com.ytmandroid.app.data.importer

import com.ytmandroid.app.data.api.InnerTubeClient
import com.ytmandroid.app.data.auth.GoogleSession
import com.ytmandroid.app.data.model.CardItem
import com.ytmandroid.app.data.model.SearchFilter
import com.ytmandroid.app.data.model.Track
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import java.io.IOException
import kotlin.math.min

interface YouTubeMusicSearchAdapter {
    suspend fun searchSongs(query: String): List<Track>
}

interface YouTubeMusicPlaylistWriter {
    suspend fun fetchExistingPlaylists(): List<CardItem>
    suspend fun createPlaylist(title: String, description: String, initialVideoIds: List<String>): String
    suspend fun addVideosBatch(playlistId: String, videoIds: List<String>, allowDuplicates: Boolean)
}

/**
 * Throttled YouTube Music search adapter backed strictly by the app's existing [InnerTubeClient.search]
 * and [GoogleSession]. Enforces bounded concurrency, polite spacing, and exponential backoff.
 */
class InnerTubeSearchAdapter(
    private val sessionProvider: () -> GoogleSession?,
    maxConcurrentSearches: Int = 2,
    private val spacingMs: Long = 120L,
    private val delayProvider: suspend (Long) -> Unit = { ms -> delay(ms) }
) : YouTubeMusicSearchAdapter {
    private val semaphore = Semaphore(maxConcurrentSearches)

    override suspend fun searchSongs(query: String): List<Track> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()
        return semaphore.withPermit {
            var attempt = 0
            while (true) {
                try {
                    val res = InnerTubeClient.search(
                        query = clean,
                        filter = SearchFilter.SONGS,
                        session = sessionProvider()
                    )
                    if (spacingMs > 0L) delayProvider(spacingMs)
                    return@withPermit res.tracks
                } catch (e: IOException) {
                    attempt++
                    if (attempt > MAX_RETRIES) throw e
                    delayProvider(min(400L * (1L shl (attempt - 1)), 4_000L))
                }
            }
            emptyList()
        }
    }

    private companion object {
        const val MAX_RETRIES = 2
    }
}

/**
 * Playlist creation & batched track insertion backed strictly by the app's existing [InnerTubeClient]
 * and [GoogleSession].
 */
class InnerTubePlaylistWriter(
    private val sessionProvider: () -> GoogleSession?
) : YouTubeMusicPlaylistWriter {
    private fun requireSession(): GoogleSession =
        sessionProvider() ?: throw IllegalStateException("Sign in with your Google account to create YouTube Music playlists.")

    override suspend fun fetchExistingPlaylists(): List<CardItem> {
        val session = sessionProvider() ?: return emptyList()
        return runCatching { InnerTubeClient.fetchSavedPlaylists(session) }.getOrDefault(emptyList())
    }

    override suspend fun createPlaylist(
        title: String,
        description: String,
        initialVideoIds: List<String>
    ): String {
        val session = requireSession()
        return InnerTubeClient.createPlaylist(
            title = title,
            description = description,
            videoIds = initialVideoIds,
            session = session
        )
    }

    override suspend fun addVideosBatch(
        playlistId: String,
        videoIds: List<String>,
        allowDuplicates: Boolean
    ) {
        val session = requireSession()
        InnerTubeClient.addVideosToPlaylist(
            playlistId = playlistId,
            videoIds = videoIds,
            allowDuplicates = allowDuplicates,
            session = session
        )
    }
}
