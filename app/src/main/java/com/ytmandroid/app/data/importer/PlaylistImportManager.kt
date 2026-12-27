package com.ytmandroid.app.data.importer

import com.ytmandroid.app.data.model.Track
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import java.util.UUID

data class ImportSummaryReport(
    val draftId: String,
    val playlistTitle: String,
    val ytmPlaylistId: String?,
    val addedCount: Int,
    val skippedCount: Int,
    val unavailableCount: Int,
    val failedCount: Int
)

data class ImportUiState(
    val spotifyConnected: Boolean = false,
    val configuredClientId: String = "",
    val redirectUri: String = SpotifyAuthManager.DEFAULT_REDIRECT_URI,
    val spotifyProfile: SpotifyUserProfile? = null,
    val spotifyPlaylists: List<SpotifyPlaylistSummary> = emptyList(),
    val selectedSpotifyPlaylistIds: Set<String> = emptySet(),
    val isLoadingSpotifyPlaylists: Boolean = false,
    val isAuthorizingSpotify: Boolean = false,
    val stage: ImportStage = ImportStage.IDLE,
    val drafts: List<PlaylistImportDraft> = emptyList(),
    val activeDraftIndex: Int = 0,
    val progressCurrent: Int = 0,
    val progressTotal: Int = 0,
    val progressLabel: String = "",
    val errorMessage: String? = null,
    val suggestCsvFallback: Boolean = false,
    val infoMessage: String? = null,
    val hasResumableSession: Boolean = false,
    val reports: List<ImportSummaryReport> = emptyList()
) {
    val activeDraft: PlaylistImportDraft?
        get() = drafts.getOrNull(activeDraftIndex)
}

class PlaylistImportManager(
    private val scope: CoroutineScope,
    private val authManager: SpotifyAuthManager,
    private val playlistService: SpotifyPlaylistService,
    private val matchingEngine: TrackMatchingEngine,
    private val searchAdapter: YouTubeMusicSearchAdapter,
    private val playlistWriter: YouTubeMusicPlaylistWriter,
    private val progressManager: ImportProgressManager,
    private val batchSize: Int = DEFAULT_BATCH_SIZE,
    private val matchConcurrency: Int = DEFAULT_MATCH_CONCURRENCY,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val onLibraryRefreshNeeded: () -> Unit = {}
) {
    private val initialPersisted = progressManager.currentState()

    private val _uiState = MutableStateFlow(
        ImportUiState(
            spotifyConnected = authManager.isConnected.value,
            configuredClientId = authManager.configuredClientId.value,
            redirectUri = authManager.getRedirectUri(),
            hasResumableSession = initialPersisted.activeDrafts.isNotEmpty() &&
                initialPersisted.stage in setOf(
                    ImportStage.REVIEW,
                    ImportStage.CREATING_PLAYLIST,
                    ImportStage.FAILED,
                    ImportStage.CANCELLED,
                    ImportStage.MATCHING
                )
        )
    )
    val uiState: StateFlow<ImportUiState> = _uiState.asStateFlow()

    private var activeJob: Job? = null

    fun setSpotifyClientId(clientId: String) {
        authManager.updateClientId(clientId)
        _uiState.update {
            it.copy(
                configuredClientId = authManager.configuredClientId.value,
                errorMessage = null
            )
        }
    }

    fun startSpotifySignIn(): Result<String> {
        val result = authManager.beginAuthorization()
        result.onSuccess {
            _uiState.update { it.copy(isAuthorizingSpotify = true, errorMessage = null, suggestCsvFallback = false) }
        }.onFailure { err ->
            _uiState.update { it.copy(errorMessage = err.message ?: "Unable to start Spotify sign-in.") }
        }
        return result
    }

    fun handleSpotifyCallback(uriString: String) {
        scope.launch {
            _uiState.update { it.copy(isAuthorizingSpotify = true, errorMessage = null) }
            val result = withContext(ioDispatcher) {
                authManager.handleAuthorizationCallback(uriString)
            }
            result.onSuccess {
                _uiState.update {
                    it.copy(
                        spotifyConnected = true,
                        isAuthorizingSpotify = false,
                        infoMessage = "Spotify connected.",
                        errorMessage = null
                    )
                }
                loadSpotifyPlaylists()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isAuthorizingSpotify = false,
                        spotifyConnected = authManager.isConnected.value,
                        errorMessage = err.message ?: "Spotify sign-in failed."
                    )
                }
            }
        }
    }

    fun disconnectSpotify() {
        authManager.disconnect()
        _uiState.update {
            it.copy(
                spotifyConnected = false,
                isAuthorizingSpotify = false,
                spotifyProfile = null,
                spotifyPlaylists = emptyList(),
                selectedSpotifyPlaylistIds = emptySet(),
                infoMessage = "Spotify account disconnected.",
                errorMessage = null
            )
        }
    }

    fun loadSpotifyPlaylists() {
        if (!authManager.isConnected.value) return
        scope.launch {
            _uiState.update { it.copy(isLoadingSpotifyPlaylists = true, errorMessage = null, suggestCsvFallback = false) }
            runCatching {
                withContext(ioDispatcher) {
                    val user = runCatching { playlistService.fetchCurrentUser() }.getOrNull()
                    val lists = playlistService.fetchUserPlaylists()
                    user to lists
                }
            }.onSuccess { (user, lists) ->
                _uiState.update {
                    it.copy(
                        spotifyConnected = true,
                        spotifyProfile = user ?: it.spotifyProfile,
                        spotifyPlaylists = lists,
                        isLoadingSpotifyPlaylists = false
                    )
                }
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        spotifyConnected = authManager.isConnected.value,
                        isLoadingSpotifyPlaylists = false,
                        errorMessage = err.message ?: "Failed to load Spotify playlists.",
                        suggestCsvFallback = err is SpotifyApiException.AccessDenied
                    )
                }
            }
        }
    }

    fun toggleSpotifyPlaylistSelection(playlistId: String) {
        _uiState.update { state ->
            val next = if (playlistId in state.selectedSpotifyPlaylistIds) {
                state.selectedSpotifyPlaylistIds - playlistId
            } else {
                state.selectedSpotifyPlaylistIds + playlistId
            }
            state.copy(selectedSpotifyPlaylistIds = next)
        }
    }

    fun importSelectedSpotifyPlaylists(): Job {
        val selectedIds = _uiState.value.selectedSpotifyPlaylistIds.toList()
        if (selectedIds.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "Select at least one Spotify playlist.") }
            return Job().apply { complete() }
        }
        return launchBackgroundTask {
            val sources = mutableListOf<Triple<SpotifyPlaylistSummary, List<SpotifyTrackItem>, ImportSourceType>>()
            _uiState.update {
                it.copy(
                    stage = ImportStage.FETCHING_SOURCE,
                    progressCurrent = 0,
                    progressTotal = selectedIds.size,
                    progressLabel = "Fetching Spotify playlists...",
                    errorMessage = null,
                    suggestCsvFallback = false,
                    reports = emptyList()
                )
            }
            for ((idx, id) in selectedIds.withIndex()) {
                val (summary, tracks) = playlistService.fetchPlaylistDetails(id)
                sources.add(Triple(summary, tracks, ImportSourceType.SPOTIFY_ACCOUNT))
                _uiState.update { it.copy(progressCurrent = idx + 1) }
            }
            matchAndMoveToReview(sources)
        }
    }

    fun importSpotifyPlaylistUrl(urlInput: String): Job {
        val parsed = SpotifyUrlParser.parsePlaylistId(urlInput)
        if (parsed.isFailure) {
            _uiState.update {
                it.copy(
                    errorMessage = parsed.exceptionOrNull()?.message ?: "Invalid Spotify playlist URL.",
                    suggestCsvFallback = false
                )
            }
            return Job().apply { complete() }
        }
        val playlistId = parsed.getOrThrow()
        return launchBackgroundTask {
            _uiState.update {
                it.copy(
                    stage = ImportStage.FETCHING_SOURCE,
                    progressCurrent = 0,
                    progressTotal = 1,
                    progressLabel = "Fetching playlist metadata...",
                    errorMessage = null,
                    suggestCsvFallback = false,
                    reports = emptyList()
                )
            }
            val (summary, tracks) = playlistService.fetchPlaylistByUrl(playlistId)
            val previewNotice = if (!authManager.isConnected.value && tracks.size >= 100) {
                "Loaded 100 songs via Spotify public link. If this playlist has more than 100 songs, connect Spotify or use CSV import to transfer the rest."
            } else {
                null
            }
            _uiState.update { it.copy(infoMessage = previewNotice) }
            matchAndMoveToReview(listOf(Triple(summary, tracks, ImportSourceType.SPOTIFY_URL)))
        }
    }

    fun importCsvPlaylist(playlistName: String, csvContent: String): Job {
        val parsed = runCatching { SpotifyCsvParser.parse(csvContent) }
        if (parsed.isFailure) {
            _uiState.update {
                it.copy(errorMessage = parsed.exceptionOrNull()?.message ?: "Unable to parse CSV file.")
            }
            return Job().apply { complete() }
        }
        val tracks = parsed.getOrThrow()
        if (tracks.isEmpty()) {
            _uiState.update { it.copy(errorMessage = "The CSV file has no track rows.") }
            return Job().apply { complete() }
        }
        val cleanTitle = playlistName.trim().ifBlank { "Imported CSV Playlist" }
        val summary = SpotifyPlaylistSummary(
            id = "csv:${cleanTitle.lowercase()}:${tracks.size}",
            name = cleanTitle,
            ownerName = "CSV",
            trackCount = tracks.size
        )
        return launchBackgroundTask {
            _uiState.update {
                it.copy(
                    errorMessage = null,
                    suggestCsvFallback = false,
                    reports = emptyList()
                )
            }
            matchAndMoveToReview(listOf(Triple(summary, tracks, ImportSourceType.CSV)))
        }
    }

    fun resumePersistedSession() {
        val saved = progressManager.currentState()
        if (saved.activeDrafts.isEmpty()) {
            _uiState.update { it.copy(hasResumableSession = false) }
            return
        }
        val restoredStage = if (saved.stage == ImportStage.MATCHING || saved.stage == ImportStage.CREATING_PLAYLIST) {
            ImportStage.REVIEW
        } else {
            saved.stage
        }
        _uiState.update {
            it.copy(
                drafts = saved.activeDrafts,
                activeDraftIndex = saved.activeDraftIndex.coerceIn(0, (saved.activeDrafts.size - 1).coerceAtLeast(0)),
                stage = restoredStage,
                hasResumableSession = false,
                errorMessage = saved.activeDrafts.getOrNull(saved.activeDraftIndex)?.lastError,
                infoMessage = "Restored interrupted import session."
            )
        }
    }

    fun discardPersistedSession() {
        progressManager.clearActiveDrafts()
        _uiState.update {
            it.copy(
                drafts = emptyList(),
                activeDraftIndex = 0,
                stage = ImportStage.IDLE,
                hasResumableSession = false,
                errorMessage = null,
                infoMessage = null,
                reports = emptyList()
            )
        }
    }

    fun selectActiveDraft(index: Int) {
        _uiState.update { state ->
            if (index !in state.drafts.indices) state else state.copy(activeDraftIndex = index)
        }
    }

    fun updateTargetName(draftId: String, newName: String) {
        mutateDraft(draftId) { it.copy(targetName = newName) }
    }

    fun setKeepDuplicates(draftId: String, keepDuplicates: Boolean) {
        mutateDraft(draftId) { it.copy(keepDuplicates = keepDuplicates) }
    }

    fun toggleSkipTrack(draftId: String, playlistPosition: Int) {
        mutateDraft(draftId) { draft ->
            val updated = draft.items.map { item ->
                if (item.source.playlistPosition == playlistPosition) {
                    item.copy(skipped = !item.skipped)
                } else {
                    item
                }
            }
            draft.copy(items = updated)
        }
    }

    fun selectCandidate(draftId: String, playlistPosition: Int, candidate: TrackMatchCandidate) {
        mutateDraft(draftId) { draft ->
            val updated = draft.items.map { item ->
                if (item.source.playlistPosition == playlistPosition) {
                    item.copy(
                        selectedCandidate = candidate,
                        confidence = MatchConfidence.HIGH,
                        skipped = false,
                        manuallySelected = true
                    )
                } else {
                    item
                }
            }
            draft.copy(items = updated)
        }
    }

    suspend fun manualSearchTracks(query: String): Result<List<Track>> = runCatching {
        withContext(ioDispatcher) {
            searchAdapter.searchSongs(query)
        }
    }

    fun selectManualTrack(draftId: String, playlistPosition: Int, track: Track) {
        val candidate = TrackMatchCandidate(
            videoId = track.id,
            title = track.title,
            artist = track.artist,
            album = track.album,
            durationSec = track.durationSec,
            thumbnailUrl = track.thumbnailUrl,
            explicit = track.explicit,
            score = 1.0,
            confidence = MatchConfidence.HIGH,
            matchNotes = listOf("Selected manually")
        )
        mutateDraft(draftId) { draft ->
            val updated = draft.items.map { item ->
                if (item.source.playlistPosition == playlistPosition) {
                    val existingOthers = item.candidates.filterNot { it.videoId == candidate.videoId }
                    item.copy(
                        candidates = listOf(candidate) + existingOthers,
                        selectedCandidate = candidate,
                        confidence = MatchConfidence.HIGH,
                        skipped = false,
                        manuallySelected = true
                    )
                } else {
                    item
                }
            }
            draft.copy(items = updated)
        }
    }

    fun startImport(): Job {
        val drafts = _uiState.value.drafts
        if (drafts.isEmpty()) return Job().apply { complete() }
        return launchBackgroundTask {
            executePlaylistCreation(drafts, retryOnlyFailed = false)
        }
    }

    fun retryFailedAdditions(): Job {
        val drafts = _uiState.value.drafts
        if (drafts.isEmpty()) return Job().apply { complete() }
        return launchBackgroundTask {
            executePlaylistCreation(drafts, retryOnlyFailed = true)
        }
    }

    fun cancelActiveJob() {
        activeJob?.cancel()
        activeJob = null
        val curDrafts = _uiState.value.drafts
        if (curDrafts.isNotEmpty()) {
            progressManager.updateActiveSession(curDrafts, _uiState.value.activeDraftIndex, ImportStage.CANCELLED)
        }
        _uiState.update { state ->
            state.copy(
                stage = if (state.drafts.isNotEmpty()) ImportStage.REVIEW else ImportStage.IDLE,
                infoMessage = "Import paused. Your progress is saved."
            )
        }
    }

    fun backToHub() {
        activeJob?.cancel()
        activeJob = null
        _uiState.update {
            it.copy(
                stage = ImportStage.IDLE,
                errorMessage = null,
                infoMessage = null
            )
        }
    }

    fun clearError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private suspend fun matchAndMoveToReview(
        sources: List<Triple<SpotifyPlaylistSummary, List<SpotifyTrackItem>, ImportSourceType>>
    ) {
        val existingYtmTitles = runCatching { playlistWriter.fetchExistingPlaylists() }
            .getOrDefault(emptyList())
            .associate { it.title.trim().lowercase() to it }

        val totalTracks = sources.sumOf { it.second.size }
        _uiState.update {
            it.copy(
                stage = ImportStage.MATCHING,
                progressCurrent = 0,
                progressTotal = totalTracks,
                progressLabel = if (totalTracks == 0) "Preparing playlist..." else "Matching tracks on YouTube Music..."
            )
        }

        val semaphore = Semaphore(matchConcurrency.coerceAtLeast(1))
        var processed = 0
        val builtDrafts = mutableListOf<PlaylistImportDraft>()

        for ((summary, rawTracks, sourceType) in sources) {
            val orderedTracks = rawTracks.sortedBy { it.playlistPosition }
            val seenPosByKey = HashMap<String, Int>()
            val matchedByPos = HashMap<Int, TrackReviewItem>()

            val jobs = orderedTracks.map { item ->
                scope.async(ioDispatcher) {
                    val matched = semaphore.withPermit {
                        matchingEngine.matchTrack(item)
                    }
                    synchronized(matchedByPos) {
                        processed++
                        _uiState.update { st ->
                            st.copy(
                                progressCurrent = processed,
                                progressLabel = "Matching ${item.title}"
                            )
                        }
                    }
                    matched
                }
            }
            val matchedList = jobs.awaitAll().sortedBy { it.source.playlistPosition }

            val finalizedItems = matchedList.map { reviewItem ->
                val item = reviewItem.source
                val key = TrackNormalizer.dedupeKey(item)
                val firstPos = if (item.isMatchable) seenPosByKey[key] else null
                if (item.isMatchable && firstPos == null) {
                    seenPosByKey[key] = item.playlistPosition
                }
                reviewItem.copy(
                    isDuplicate = firstPos != null,
                    duplicateOfPosition = firstPos
                )
            }

            val sourceKey = summary.id.ifBlank { "${sourceType.name}:${summary.name}" }
            val previousImport = progressManager.findPreviousImport(sourceKey)
            val existingYtm = existingYtmTitles[summary.name.trim().lowercase()]
            val dupWarning = when {
                previousImport != null -> "Already imported on this device as \"${previousImport.ytmPlaylistName}\"."
                existingYtm != null -> "YouTube Music already has a playlist named \"${existingYtm.title}\"."
                else -> null
            }

            builtDrafts.add(
                PlaylistImportDraft(
                    draftId = UUID.randomUUID().toString(),
                    sourceType = sourceType,
                    sourcePlaylistId = summary.id,
                    sourceName = summary.name,
                    targetName = summary.name,
                    ownerName = summary.ownerName,
                    sourceTrackCount = summary.trackCount.coerceAtLeast(orderedTracks.size),
                    items = finalizedItems,
                    duplicateWarning = dupWarning
                )
            )
        }

        progressManager.updateActiveSession(builtDrafts, 0, ImportStage.REVIEW)
        _uiState.update {
            it.copy(
                stage = ImportStage.REVIEW,
                drafts = builtDrafts,
                activeDraftIndex = 0,
                hasResumableSession = false,
                progressCurrent = totalTracks,
                progressTotal = totalTracks,
                progressLabel = "Ready to review"
            )
        }
    }

    private suspend fun executePlaylistCreation(
        initialDrafts: List<PlaylistImportDraft>,
        retryOnlyFailed: Boolean
    ) {
        val drafts = initialDrafts.toMutableList()
        val totalOps = drafts.sumOf { d ->
            d.selectedToImportItems().count { item ->
                val pos = item.source.playlistPosition
                pos !in d.addedSourcePositions && (!retryOnlyFailed || pos in d.failedSourcePositions || d.createdYtmPlaylistId == null)
            }
        }
        _uiState.update {
            it.copy(
                stage = ImportStage.CREATING_PLAYLIST,
                progressCurrent = 0,
                progressTotal = totalOps.coerceAtLeast(1),
                progressLabel = "Creating playlists in YouTube Music...",
                errorMessage = null,
                reports = emptyList()
            )
        }
        progressManager.updateActiveSession(drafts, _uiState.value.activeDraftIndex, ImportStage.CREATING_PLAYLIST)

        var completedItemsCount = 0
        var anyFailure = false
        val reports = mutableListOf<ImportSummaryReport>()

        for (draftIdx in drafts.indices) {
            var draft = drafts[draftIdx]
            val selectedItems = draft.selectedToImportItems()
            val pendingItems = selectedItems.filter { item ->
                val pos = item.source.playlistPosition
                pos !in draft.addedSourcePositions && (!retryOnlyFailed || pos in draft.failedSourcePositions || draft.createdYtmPlaylistId == null)
            }

            var playlistId = draft.createdYtmPlaylistId
            val addedPositions = draft.addedSourcePositions.toMutableSet()
            val failedPositions = mutableSetOf<Int>()
            var draftError: String? = null

            if (pendingItems.isEmpty() && playlistId != null) {
                draft = draft.copy(failedSourcePositions = emptySet(), lastError = null)
                drafts[draftIdx] = draft
                reports.add(buildReport(draft))
                continue
            }

            val batches = if (pendingItems.isEmpty()) {
                listOf(emptyList())
            } else {
                pendingItems.chunked(batchSize.coerceAtLeast(1))
            }

            for ((batchIndex, batch) in batches.withIndex()) {
                val ids = batch.mapNotNull { it.selectedCandidate?.videoId }
                try {
                    if (playlistId == null) {
                        _uiState.update { it.copy(progressLabel = "Creating \"${draft.targetName}\"...") }
                        val desc = if (draft.ownerName.isNotBlank()) {
                            "Imported from Spotify (${draft.ownerName})"
                        } else {
                            "Imported from Spotify"
                        }
                        playlistId = playlistWriter.createPlaylist(
                            title = draft.targetName,
                            description = desc,
                            initialVideoIds = ids
                        )
                        // Persist playlist ID immediately so retry never creates a second playlist!
                        batch.forEach { addedPositions.add(it.source.playlistPosition) }
                        draft = draft.copy(
                            createdYtmPlaylistId = playlistId,
                            addedSourcePositions = addedPositions.toSet(),
                            failedSourcePositions = emptySet(),
                            lastError = null
                        )
                        drafts[draftIdx] = draft
                        progressManager.updateActiveSession(drafts, draftIdx, ImportStage.CREATING_PLAYLIST)
                    } else if (ids.isNotEmpty()) {
                        _uiState.update {
                            it.copy(progressLabel = "Adding batch ${batchIndex + 1} to \"${draft.targetName}\"...")
                        }
                        playlistWriter.addVideosBatch(
                            playlistId = playlistId,
                            videoIds = ids,
                            allowDuplicates = draft.keepDuplicates
                        )
                        batch.forEach { addedPositions.add(it.source.playlistPosition) }
                        draft = draft.copy(
                            addedSourcePositions = addedPositions.toSet(),
                            failedSourcePositions = failedPositions.toSet(),
                            lastError = null
                        )
                        drafts[draftIdx] = draft
                        progressManager.updateActiveSession(drafts, draftIdx, ImportStage.CREATING_PLAYLIST)
                    }
                    completedItemsCount += batch.size
                    _uiState.update { it.copy(progressCurrent = completedItemsCount) }
                } catch (c: CancellationException) {
                    throw c
                } catch (t: Throwable) {
                    anyFailure = true
                    draftError = t.message ?: "Failed to add some tracks"
                    for (remainingBatch in batches.drop(batchIndex)) {
                        remainingBatch.forEach { failedPositions.add(it.source.playlistPosition) }
                    }
                    draft = draft.copy(
                        createdYtmPlaylistId = playlistId,
                        addedSourcePositions = addedPositions.toSet(),
                        failedSourcePositions = failedPositions.toSet(),
                        lastError = draftError
                    )
                    drafts[draftIdx] = draft
                    progressManager.updateActiveSession(drafts, draftIdx, ImportStage.FAILED)
                    break
                }
            }

            if (failedPositions.isEmpty() && playlistId != null) {
                val sourceKey = draft.sourcePlaylistId?.takeIf { it.isNotBlank() }
                    ?: "${draft.sourceType.name}:${draft.sourceName}"
                progressManager.recordCompletedImport(
                    CompletedImportRecord(
                        sourceKey = sourceKey,
                        sourceName = draft.sourceName,
                        ytmPlaylistId = playlistId,
                        ytmPlaylistName = draft.targetName,
                        importedAtMs = clockMs(),
                        addedCount = draft.addedSourcePositions.size,
                        skippedCount = draft.items.count { it.skipped }
                    )
                )
            }
            reports.add(buildReport(draft))
        }

        if (anyFailure) {
            _uiState.update {
                it.copy(
                    stage = ImportStage.FAILED,
                    drafts = drafts,
                    reports = reports,
                    errorMessage = drafts.firstNotNullOfOrNull { d -> d.lastError }
                        ?: "Some tracks could not be added. You can retry only the failed additions."
                )
            }
        } else {
            progressManager.clearActiveDrafts()
            onLibraryRefreshNeeded()
            _uiState.update {
                it.copy(
                    stage = ImportStage.COMPLETED,
                    drafts = drafts,
                    reports = reports,
                    hasResumableSession = false,
                    progressCurrent = it.progressTotal,
                    progressLabel = "Import complete",
                    errorMessage = null
                )
            }
        }
    }

    private fun buildReport(draft: PlaylistImportDraft): ImportSummaryReport {
        val skipped = draft.items.count { it.source.isMatchable && (it.skipped || (!draft.keepDuplicates && it.isDuplicate)) }
        val unavailable = draft.items.count { !it.source.isMatchable || (it.source.isMatchable && !it.skipped && it.selectedCandidate == null) }
        return ImportSummaryReport(
            draftId = draft.draftId,
            playlistTitle = draft.targetName,
            ytmPlaylistId = draft.createdYtmPlaylistId,
            addedCount = draft.addedSourcePositions.size,
            skippedCount = skipped,
            unavailableCount = unavailable,
            failedCount = draft.failedSourcePositions.size
        )
    }

    private fun launchBackgroundTask(block: suspend () -> Unit): Job {
        activeJob?.cancel()
        val job = scope.launch {
            try {
                withContext(ioDispatcher) {
                    block()
                }
            } catch (c: CancellationException) {
                throw c
            } catch (t: Throwable) {
                val curDrafts = _uiState.value.drafts
                val nextStage = if (curDrafts.isNotEmpty()) ImportStage.REVIEW else ImportStage.IDLE
                _uiState.update {
                    it.copy(
                        stage = nextStage,
                        errorMessage = t.message ?: "Import failed.",
                        suggestCsvFallback = t is SpotifyApiException.AccessDenied || t is SpotifyApiException.NotAuthenticated
                    )
                }
            }
        }
        activeJob = job
        return job
    }

    private fun mutateDraft(draftId: String, transform: (PlaylistImportDraft) -> PlaylistImportDraft) {
        _uiState.update { state ->
            val updated = state.drafts.map { if (it.draftId == draftId) transform(it) else it }
            progressManager.updateActiveSession(updated, state.activeDraftIndex, state.stage)
            state.copy(drafts = updated)
        }
    }

    companion object {
        const val DEFAULT_BATCH_SIZE = 50
        const val DEFAULT_MATCH_CONCURRENCY = 2
    }
}
