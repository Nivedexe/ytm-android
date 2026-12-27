package com.ytmandroid.app.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.PowerManager
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.ytmandroid.app.data.api.ArtworkUtils
import com.ytmandroid.app.data.api.InnerTubeClient
import com.ytmandroid.app.data.api.SkipSegment
import com.ytmandroid.app.data.api.SponsorBlockClient
import com.ytmandroid.app.data.auth.AuthStore
import com.ytmandroid.app.data.downloads.DownloadManager
import com.ytmandroid.app.data.model.RadioChip
import com.ytmandroid.app.data.model.ResolvedStream
import com.ytmandroid.app.data.model.SearchFilter
import com.ytmandroid.app.data.model.Track
import com.ytmandroid.app.data.settings.AudioQuality
import com.ytmandroid.app.data.settings.CrossfadeStyle
import com.ytmandroid.app.data.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class PlayerUiState(
    val currentTrack: Track? = null,
    val queue: List<Track> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffle: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val codecLabel: String = "",
    val isOffline: Boolean = false,
    val isLive: Boolean = false,
    val sleepTimerRemainingMs: Long? = null,
    val radioChips: List<RadioChip> = DEFAULT_RADIO_CHIPS,
    val selectedRadioChip: String? = null,
    val isLoadingRadioFilter: Boolean = false,
    val error: String? = null
)

val DEFAULT_RADIO_CHIPS = listOf(
    RadioChip("Familiar"),
    RadioChip("Popular"),
    RadioChip("Discover"),
    RadioChip("Deep cuts"),
    RadioChip("Party"),
    RadioChip("Chill")
)

internal enum class StreamRecoveryAction {
    SWITCH_TO_FALLBACK_HLS,
    RE_RESOLVE_STREAM,
    RE_RESOLVE_HLS,
    GIVE_UP
}

internal fun nextStreamRecoveryAction(
    hasFallbackHls: Boolean,
    usedHlsFallback: Boolean,
    recoveryAttempts: Int
): StreamRecoveryAction = when {
    !usedHlsFallback && hasFallbackHls -> StreamRecoveryAction.SWITCH_TO_FALLBACK_HLS
    recoveryAttempts <= 0 -> StreamRecoveryAction.RE_RESOLVE_STREAM
    recoveryAttempts == 1 -> StreamRecoveryAction.RE_RESOLVE_HLS
    else -> StreamRecoveryAction.GIVE_UP
}

/**
 * Prevents cross-track position leakage during track transitions (e.g., CarPlay / Bluetooth switches):
 * only returns the player position if the loaded media item matches the track we expect to play.
 */
internal fun safeMediaPositionMs(
    expectedMediaId: String?,
    currentMediaId: String?,
    rawPositionMs: Long
): Long {
    if (expectedMediaId == null || expectedMediaId != currentMediaId) return 0L
    return rawPositionMs.coerceAtLeast(0L)
}

internal data class StreamCacheKey(
    val videoId: String,
    val quality: AudioQuality,
    val preferHls: Boolean
)

internal class StreamPrefetchCache(
    private val ttlMs: Long = 15 * 60_000L,
    private val maxEntries: Int = 6,
    private val nowMs: () -> Long = { System.currentTimeMillis() }
) {
    private data class Entry(val stream: ResolvedStream, val cachedAtMs: Long)

    private val map = LinkedHashMap<StreamCacheKey, Entry>(maxEntries + 2, 0.75f, true)

    @Synchronized
    fun get(videoId: String, quality: AudioQuality, preferHls: Boolean): ResolvedStream? {
        val key = StreamCacheKey(videoId, quality, preferHls)
        val entry = map[key] ?: return null
        if (nowMs() - entry.cachedAtMs > ttlMs) {
            map.remove(key)
            return null
        }
        return entry.stream
    }

    @Synchronized
    fun put(videoId: String, quality: AudioQuality, preferHls: Boolean, stream: ResolvedStream) {
        if (stream.isLive) return
        val key = StreamCacheKey(videoId, quality, preferHls)
        map[key] = Entry(stream, nowMs())
        while (map.size > maxEntries) {
            val eldest = map.entries.firstOrNull()?.key ?: break
            map.remove(eldest)
        }
    }

    @Synchronized
    fun evict(videoId: String) {
        val iter = map.entries.iterator()
        while (iter.hasNext()) {
            if (iter.next().key.videoId == videoId) {
                iter.remove()
            }
        }
    }

    @Synchronized
    fun clear() {
        map.clear()
    }
}

class PlayerController(
    context: Context,
    private val settingsStore: SettingsStore,
    private val authStore: AuthStore,
    private val downloadManager: DownloadManager
) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val queueManager = QueueManager()

    private val _uiState = MutableStateFlow(PlayerUiState())
    val uiState: StateFlow<PlayerUiState> = _uiState.asStateFlow()

    private var controller: MediaController? = null
    private var resolveJob: Job? = null
    private var recoveryJob: Job? = null
    private var prefetchJob: Job? = null
    private var radioJob: Job? = null
    private var sponsorJob: Job? = null
    private var sleepJob: Job? = null
    private var positionJob: Job? = null
    private var fadeInJob: Job? = null
    private var currentStream: ResolvedStream? = null
    private var expectedMediaId: String? = null
    private var lastQuality: AudioQuality? = null
    private var lastPreferHls: Boolean? = null
    private var usedHlsFallback: Boolean = false
    private var streamRecoveryAttempts: Int = 0
    private var pendingFadeIn: Boolean = false
    private var crossfadeTriggeredForId: String? = null
    private var lastSkipPrevClickMs: Long = 0L
    private var activeSkipSegments: List<SkipSegment> = emptyList()
    private val skippedSegmentStarts = HashSet<Long>()
    private val streamPrefetchCache = StreamPrefetchCache()
    private val autoHandler = object : PlaybackService.ExternalPlaybackHandler {
        override fun hasActiveQueue(): Boolean = queueManager.queue.isNotEmpty()
        override fun onSkipNext() = skipNext()
        override fun onSkipPrevious() = skipPrev()
        override fun onSyncExternalPlayback(
            tracks: List<Track>,
            startIndex: Int,
            stream: ResolvedStream,
            isOffline: Boolean,
            autoRadio: Boolean
        ) {
            syncExternalPlayback(tracks, startIndex, stream, isOffline, autoRadio)
        }
    }

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            syncPlaybackSnapshot()
            if (isPlaying) startPositionTicker() else stopPositionTicker()
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            syncPlaybackSnapshot()
            if (playbackState == Player.STATE_READY) {
                schedulePrefetchNext()
            }
            if (playbackState == Player.STATE_ENDED) {
                if (currentStream?.isLive == true) return
                val unplayedOnly = settingsStore.settings.value.shuffleUnplayedOnly
                val next = queueManager.nextIndex(fromTrackEnd = true, unplayedOnly = unplayedOnly)
                if (next != null) {
                    jumpToQueueIndex(next)
                } else if (settingsStore.settings.value.autoPlayRadio && queueManager.repeatMode == RepeatMode.OFF) {
                    val seed = queueManager.currentTrack
                    if (seed != null) {
                        radioJob?.cancel()
                        radioJob = scope.launch {
                            runCatching {
                                withTransitionWakeLock("ytm:auto_radio") {
                                    InnerTubeClient.fetchRadioWithChips(seed.id, authStore.session.value)
                                }
                            }.onSuccess { res ->
                                val hideExplicit = settingsStore.settings.value.hideExplicit
                                val usable = if (hideExplicit) res.tracks.filterNot { it.explicit } else res.tracks
                                if (queueManager.currentTrack?.id == seed.id && usable.isNotEmpty()) {
                                    val prevSize = queueManager.queue.size
                                    queueManager.appendUnique(usable)
                                    syncQueueSnapshot()
                                    if (res.chips.isNotEmpty()) {
                                        _uiState.update { it.copy(radioChips = res.chips) }
                                    }
                                    if (queueManager.queue.size > prevSize) {
                                        jumpToQueueIndex(prevSize)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        override fun onPlayerError(error: PlaybackException) {
            val stream = currentStream
            val track = queueManager.currentTrack
            val mc = controller
            val matchedPos = safeMediaPositionMs(track?.id, mc?.currentMediaItem?.mediaId, mc?.currentPosition ?: 0L)
            val uiPos = if (_uiState.value.currentTrack?.id == track?.id) _uiState.value.positionMs.coerceAtLeast(0L) else 0L
            val resumePosMs = if (stream?.isLive == true) {
                0L
            } else {
                (matchedPos.takeIf { it > 0L } ?: uiPos).coerceAtLeast(0L)
            }
            if (track != null) {
                streamPrefetchCache.evict(track.id)
            }
            val action = if (track == null || downloadManager.getLocalFile(track.id) != null) {
                StreamRecoveryAction.GIVE_UP
            } else {
                nextStreamRecoveryAction(
                    hasFallbackHls = stream?.fallbackHlsUrl != null,
                    usedHlsFallback = usedHlsFallback,
                    recoveryAttempts = streamRecoveryAttempts
                )
            }

            when (action) {
                StreamRecoveryAction.SWITCH_TO_FALLBACK_HLS -> {
                    val fallbackUrl = stream?.fallbackHlsUrl
                    if (fallbackUrl != null && track != null) {
                        usedHlsFallback = true
                        val isLiveNow = stream.isLive
                        val hlsStream = stream.copy(
                            url = fallbackUrl,
                            fallbackHlsUrl = null,
                            isHls = true,
                            codecLabel = if (isLiveNow) "LIVE • HLS" else "HLS • AAC"
                        )
                        currentStream = hlsStream
                        _uiState.update {
                            it.copy(
                                codecLabel = hlsStream.codecLabel,
                                isLive = isLiveNow,
                                isBuffering = true,
                                error = null
                            )
                        }
                        startStreamOnPlayer(
                            track = track,
                            uri = hlsStream.url,
                            userAgent = hlsStream.userAgent,
                            isHls = true,
                            isLive = isLiveNow,
                            startPositionMs = resumePosMs
                        )
                        return
                    }
                }
                StreamRecoveryAction.RE_RESOLVE_STREAM, StreamRecoveryAction.RE_RESOLVE_HLS -> {
                    if (track != null) {
                        val attempt = streamRecoveryAttempts
                        streamRecoveryAttempts++
                        val preferHlsNow = (action == StreamRecoveryAction.RE_RESOLVE_HLS) || settingsStore.settings.value.preferHls
                        _uiState.update { it.copy(isBuffering = true, error = null) }
                        recoveryJob?.cancel()
                        recoveryJob = scope.launch {
                            delay(if (attempt == 0) 600L else 1500L)
                            val s = settingsStore.settings.value
                            val refreshed = runCatching {
                                withTransitionWakeLock("ytm:stream_recover") {
                                    InnerTubeClient.resolveStream(
                                        videoId = track.id,
                                        quality = s.audioQuality,
                                        preferHls = preferHlsNow
                                    )
                                }
                            }
                            refreshed.onSuccess { fresh ->
                                if (queueManager.currentTrack?.id != track.id) return@onSuccess
                                currentStream = fresh
                                _uiState.update {
                                    it.copy(
                                        codecLabel = fresh.codecLabel,
                                        isOffline = false,
                                        isLive = fresh.isLive,
                                        durationMs = if (fresh.isLive) 0L else it.durationMs,
                                        error = null
                                    )
                                }
                                startStreamOnPlayer(
                                    track = track,
                                    uri = fresh.url,
                                    userAgent = fresh.userAgent,
                                    isHls = fresh.isHls,
                                    isLive = fresh.isLive,
                                    startPositionMs = if (fresh.isLive) 0L else resumePosMs
                                )
                            }.onFailure { err ->
                                if (queueManager.currentTrack?.id == track.id) {
                                    _uiState.update {
                                        it.copy(
                                            isPlaying = false,
                                            isBuffering = false,
                                            error = err.message ?: error.localizedMessage ?: "Playback failed"
                                        )
                                    }
                                }
                            }
                        }
                        return
                    }
                }
                StreamRecoveryAction.GIVE_UP -> Unit
            }

            _uiState.update {
                it.copy(
                    isPlaying = false,
                    isBuffering = false,
                    error = error.localizedMessage ?: "Playback failed"
                )
            }
        }
    }

    init {
        PlaybackService.externalPlaybackHandler = autoHandler
        connectController()
        scope.launch {
            settingsStore.settings.collect { s ->
                if ((lastQuality != null && lastQuality != s.audioQuality) ||
                    (lastPreferHls != null && lastPreferHls != s.preferHls)
                ) {
                    streamPrefetchCache.clear()
                }
                lastQuality = s.audioQuality
                lastPreferHls = s.preferHls
                InnerTubeClient.restrictedModeEnabled = s.restrictedMode
                PlaybackService.applySettings(s)
            }
        }
    }

    private fun connectController() {
        scope.launch {
            runCatching {
                val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
                MediaController.Builder(appContext, token).buildAsync().await()
            }.onSuccess { mc ->
                controller = mc
                mc.addListener(playerListener)
                PlaybackService.applySettings(settingsStore.settings.value)
                adoptHeadlessPlaybackIfNeeded()
                syncPlaybackSnapshot()
            }.onFailure { err ->
                _uiState.update { it.copy(error = "Audio service error: ${err.message}") }
            }
        }
    }

    private fun adoptHeadlessPlaybackIfNeeded() {
        if (queueManager.currentTrack != null) return
        val snap = PlaybackService.getHeadlessSnapshot() ?: return
        val track = snap.queue.getOrNull(snap.currentIndex) ?: return
        queueManager.setQueue(snap.queue, snap.currentIndex)
        expectedMediaId = track.id
        currentStream = snap.currentStream
        usedHlsFallback = false
        streamRecoveryAttempts = 0
        syncQueueSnapshot()
        _uiState.update {
            it.copy(
                codecLabel = snap.currentStream?.codecLabel.orEmpty(),
                isOffline = snap.isOffline,
                isLive = snap.currentStream?.isLive == true,
                error = null
            )
        }
        PlaybackService.clearHeadlessQueue()
        schedulePrefetchNext()
    }

    private fun syncExternalPlayback(
        tracks: List<Track>,
        startIndex: Int,
        stream: ResolvedStream,
        isOffline: Boolean,
        autoRadio: Boolean
    ) {
        if (tracks.isEmpty()) return
        val clamped = startIndex.coerceIn(0, tracks.lastIndex)
        val track = tracks[clamped]
        resolveJob?.cancel()
        recoveryJob?.cancel()
        prefetchJob?.cancel()
        sponsorJob?.cancel()
        fadeInJob?.cancel()

        queueManager.setQueue(tracks, clamped)
        expectedMediaId = track.id
        currentStream = stream
        usedHlsFallback = false
        streamRecoveryAttempts = 0
        crossfadeTriggeredForId = null
        activeSkipSegments = emptyList()
        skippedSegmentStarts.clear()

        syncQueueSnapshot()
        _uiState.update {
            it.copy(
                currentTrack = track,
                isBuffering = true,
                positionMs = 0L,
                durationMs = if (stream.isLive) 0L else (stream.durationMs.takeIf { d -> d > 0L } ?: (track.durationSec ?: 0) * 1000L),
                codecLabel = stream.codecLabel,
                isOffline = isOffline,
                isLive = stream.isLive,
                error = null
            )
        }

        val hideExplicit = settingsStore.settings.value.hideExplicit
        if (autoRadio && tracks.size == 1 && settingsStore.settings.value.autoPlayRadio && !stream.isLive) {
            _uiState.update { it.copy(radioChips = DEFAULT_RADIO_CHIPS, selectedRadioChip = null) }
            radioJob?.cancel()
            radioJob = scope.launch {
                runCatching { InnerTubeClient.fetchRadioWithChips(track.id, authStore.session.value) }
                    .onSuccess { res ->
                        val usable = if (hideExplicit) res.tracks.filterNot { it.explicit } else res.tracks
                        if (queueManager.currentTrack?.id == track.id) {
                            if (usable.isNotEmpty()) {
                                queueManager.appendUnique(usable)
                                syncQueueSnapshot()
                                schedulePrefetchNext()
                            }
                            if (res.chips.isNotEmpty()) {
                                _uiState.update { it.copy(radioChips = res.chips) }
                            }
                        }
                    }
            }
        } else {
            schedulePrefetchNext()
        }
    }

    private suspend fun ensureController(): MediaController? {
        controller?.let { return it }
        return runCatching {
            val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
            MediaController.Builder(appContext, token).buildAsync().await().also { mc ->
                controller = mc
                mc.addListener(playerListener)
                PlaybackService.applySettings(settingsStore.settings.value)
            }
        }.getOrNull()
    }

    fun playTracks(tracks: List<Track>, startIndex: Int = 0, autoRadio: Boolean = false) {
        val hideExplicit = settingsStore.settings.value.hideExplicit
        val filtered = if (hideExplicit) tracks.filterNot { it.explicit } else tracks
        if (filtered.isEmpty()) return
        val clampedStart = startIndex.coerceIn(0, filtered.lastIndex)
        queueManager.setQueue(filtered, clampedStart)
        syncQueueSnapshot()
        playCurrentTrack()

        if (autoRadio && filtered.size == 1 && settingsStore.settings.value.autoPlayRadio) {
            val seed = filtered[0]
            _uiState.update { it.copy(radioChips = DEFAULT_RADIO_CHIPS, selectedRadioChip = null) }
            radioJob?.cancel()
            radioJob = scope.launch {
                runCatching { InnerTubeClient.fetchRadioWithChips(seed.id, authStore.session.value) }
                    .onSuccess { res ->
                        val usable = if (hideExplicit) res.tracks.filterNot { it.explicit } else res.tracks
                        if (queueManager.currentTrack?.id == seed.id) {
                            if (usable.isNotEmpty()) {
                                queueManager.appendUnique(usable)
                                syncQueueSnapshot()
                            }
                            if (res.chips.isNotEmpty()) {
                                _uiState.update { it.copy(radioChips = res.chips) }
                            }
                        }
                    }
            }
        }
    }

    fun applyRadioFilter(chip: RadioChip) {
        val current = queueManager.currentTrack ?: return
        val currentlySelected = _uiState.value.selectedRadioChip
        val toggleOff = currentlySelected == chip.title
        val nextSelected = if (toggleOff) null else chip.title
        _uiState.update { it.copy(selectedRadioChip = nextSelected, isLoadingRadioFilter = true) }

        val hideExplicit = settingsStore.settings.value.hideExplicit
        radioJob?.cancel()
        radioJob = scope.launch {
            val loaded = runCatching {
                when {
                    toggleOff -> InnerTubeClient.fetchRadioWithChips(
                        videoId = current.id,
                        session = authStore.session.value
                    )
                    !chip.params.isNullOrBlank() || !chip.playlistId.isNullOrBlank() -> InnerTubeClient.fetchRadioWithChips(
                        videoId = current.id,
                        session = authStore.session.value,
                        customPlaylistId = chip.playlistId,
                        customParams = chip.params
                    )
                    else -> {
                        val query = buildString {
                            val artist = current.artist.substringBefore(",").substringBefore("&").trim()
                            if (artist.isNotEmpty()) append(artist).append(' ')
                            append(
                                when (chip.title.lowercase()) {
                                    "familiar" -> "top songs"
                                    "popular" -> "hits"
                                    "discover" -> "similar artists"
                                    "deep cuts" -> "underrated acoustic"
                                    else -> chip.title
                                }
                            )
                        }
                        val searchTracks = InnerTubeClient.search(query, SearchFilter.SONGS, session = authStore.session.value).tracks
                        com.ytmandroid.app.data.model.RadioResult(tracks = searchTracks, chips = _uiState.value.radioChips)
                    }
                }
            }
            loaded.onSuccess { res ->
                val usable = if (hideExplicit) res.tracks.filterNot { it.explicit } else res.tracks
                if (queueManager.currentTrack?.id == current.id) {
                    if (usable.isNotEmpty()) {
                        queueManager.replaceUpcoming(usable)
                        syncQueueSnapshot()
                    }
                    _uiState.update {
                        it.copy(
                            radioChips = if (res.chips.isNotEmpty()) res.chips else it.radioChips,
                            isLoadingRadioFilter = false
                        )
                    }
                }
            }.onFailure {
                _uiState.update { it.copy(isLoadingRadioFilter = false) }
            }
        }
    }

    fun setSleepTimer(minutes: Int) {
        sleepJob?.cancel()
        if (minutes <= 0) {
            _uiState.update { it.copy(sleepTimerRemainingMs = null) }
            return
        }
        val endAt = System.currentTimeMillis() + minutes * 60_000L
        _uiState.update { it.copy(sleepTimerRemainingMs = minutes * 60_000L) }
        sleepJob = scope.launch {
            while (true) {
                val left = endAt - System.currentTimeMillis()
                if (left <= 0L) {
                    controller?.pause()
                    _uiState.update { it.copy(sleepTimerRemainingMs = null) }
                    break
                }
                _uiState.update { it.copy(sleepTimerRemainingMs = left) }
                delay(1000L)
            }
        }
    }

    fun jumpToQueueIndex(index: Int) {
        val track = queueManager.jumpTo(index) ?: return
        syncQueueSnapshot()
        playCurrentTrack(track)
    }

    fun playNext(track: Track) {
        val wasEmpty = queueManager.queue.isEmpty()
        queueManager.playNext(track)
        syncQueueSnapshot()
        if (wasEmpty) playCurrentTrack()
    }

    fun addToQueue(track: Track) {
        val wasEmpty = queueManager.queue.isEmpty()
        queueManager.addToQueue(track)
        syncQueueSnapshot()
        if (wasEmpty) playCurrentTrack()
    }

    fun removeFromQueue(index: Int) {
        val removedCurrent = index == queueManager.currentIndex
        queueManager.removeAt(index)
        syncQueueSnapshot()
        if (removedCurrent) {
            if (queueManager.currentTrack != null) {
                playCurrentTrack()
            } else {
                controller?.stop()
                controller?.clearMediaItems()
                syncPlaybackSnapshot()
            }
        }
    }

    fun moveQueueItem(from: Int, to: Int) {
        queueManager.move(from, to)
        syncQueueSnapshot()
    }

    fun clearQueue() {
        resolveJob?.cancel()
        radioJob?.cancel()
        sponsorJob?.cancel()
        queueManager.clear()
        controller?.stop()
        controller?.clearMediaItems()
        syncQueueSnapshot()
        syncPlaybackSnapshot()
    }

    fun togglePlayPause() {
        val mc = controller ?: return
        if (_uiState.value.isLive) {
            if (mc.isPlaying) {
                // Stop downloading live HLS segments immediately while paused,
                // then rejoin at the live edge on resume.
                mc.pause()
                mc.stop()
                mc.clearMediaItems()
                _uiState.update { it.copy(isPlaying = false, isBuffering = false) }
            } else if (queueManager.currentTrack != null) {
                playCurrentTrack()
            }
            return
        }
        if (mc.isPlaying) {
            mc.pause()
        } else {
            if (mc.mediaItemCount == 0 && queueManager.currentTrack != null) {
                playCurrentTrack()
            } else {
                mc.play()
            }
        }
    }

    fun seekTo(positionMs: Long) {
        if (_uiState.value.isLive) return
        fadeInJob?.cancel()
        PlaybackService.setPlaybackVolume(1.0f)
        crossfadeTriggeredForId = null
        controller?.seekTo(positionMs.coerceAtLeast(0L))
        _uiState.update { it.copy(positionMs = positionMs.coerceAtLeast(0L)) }
    }

    fun skipNext() {
        val unplayedOnly = settingsStore.settings.value.shuffleUnplayedOnly
        val next = queueManager.nextIndex(fromTrackEnd = false, unplayedOnly = unplayedOnly) ?: return
        jumpToQueueIndex(next)
    }

    fun skipPrev() {
        val now = System.currentTimeMillis()
        val isDoubleTap = (now - lastSkipPrevClickMs) <= 1_500L
        lastSkipPrevClickMs = now

        val mc = controller
        val expectedId = queueManager.currentTrack?.id
        val livePos = safeMediaPositionMs(expectedId, mc?.currentMediaItem?.mediaId, mc?.currentPosition ?: 0L)
        val uiPos = if (_uiState.value.currentTrack?.id == expectedId) _uiState.value.positionMs.coerceAtLeast(0L) else 0L
        val effectivePos = if (mc?.currentMediaItem?.mediaId == expectedId) minOf(livePos, uiPos) else uiPos

        if (!isDoubleTap && effectivePos > 3_000L && !_uiState.value.isLive) {
            seekTo(0L)
            return
        }

        val prevTrack = queueManager.stepBack(effectivePos, forcePrevious = true)
        if (prevTrack == null) {
            if (!_uiState.value.isLive) seekTo(0L)
            return
        }
        syncQueueSnapshot()
        playCurrentTrack(prevTrack)
    }

    fun toggleShuffle() {
        queueManager.toggleShuffle()
        syncQueueSnapshot()
    }

    fun cycleRepeat() {
        queueManager.cycleRepeat()
        syncQueueSnapshot()
    }

    fun retryCurrent() {
        playCurrentTrack()
    }

    private fun playCurrentTrack(track: Track? = queueManager.currentTrack) {
        track ?: return
        PlaybackService.saveLastPlayed(track)
        resolveJob?.cancel()
        recoveryJob?.cancel()
        prefetchJob?.cancel()
        sponsorJob?.cancel()
        fadeInJob?.cancel()
        expectedMediaId = track.id
        usedHlsFallback = false
        streamRecoveryAttempts = 0
        currentStream = null
        crossfadeTriggeredForId = null
        activeSkipSegments = emptyList()
        skippedSegmentStarts.clear()

        val fadeHandOff = pendingFadeIn
        if (!fadeHandOff) {
            PlaybackService.setPlaybackVolume(1.0f)
            // Immediately stop & clear previous track so its advancing position can never leak into the new track.
            controller?.let { mc ->
                if (mc.currentMediaItem?.mediaId != track.id) {
                    mc.pause()
                    mc.stop()
                    mc.clearMediaItems()
                }
            }
        }

        val local = downloadManager.getLocalFile(track.id)
        if (local != null) {
            val label = "OFFLINE • ${local.formatLabel}"
            _uiState.update {
                it.copy(
                    currentTrack = track,
                    isBuffering = false,
                    positionMs = 0L,
                    durationMs = (track.durationSec ?: 0) * 1000L,
                    codecLabel = label,
                    isOffline = true,
                    isLive = false,
                    error = null
                )
            }
            val uri = Uri.fromFile(File(local.localPath)).toString()
            startStreamOnPlayer(track, uri, InnerTubeClient.VISIONOS_UA, isHls = false, isLive = false)
            schedulePrefetchNext()
            return
        }

        val currentSettings = settingsStore.settings.value
        val cachedStream = streamPrefetchCache.get(track.id, currentSettings.audioQuality, currentSettings.preferHls)
        if (cachedStream != null) {
            currentStream = cachedStream
            _uiState.update {
                it.copy(
                    currentTrack = track,
                    isBuffering = true,
                    positionMs = 0L,
                    durationMs = if (cachedStream.isLive) 0L else (cachedStream.durationMs.takeIf { d -> d > 0L } ?: (track.durationSec ?: 0) * 1000L),
                    codecLabel = cachedStream.codecLabel,
                    isOffline = false,
                    isLive = cachedStream.isLive,
                    error = null
                )
            }
            if (currentSettings.sponsorBlockEnabled && !cachedStream.isLive) {
                fetchSponsorSegments(track.id)
            }
            startStreamOnPlayer(track, cachedStream.url, cachedStream.userAgent, cachedStream.isHls, cachedStream.isLive)
            schedulePrefetchNext()
            return
        }

        if (currentSettings.sponsorBlockEnabled) {
            fetchSponsorSegments(track.id)
        }

        _uiState.update {
            it.copy(
                currentTrack = track,
                isBuffering = true,
                positionMs = 0L,
                durationMs = (track.durationSec ?: 0) * 1000L,
                codecLabel = "",
                isOffline = false,
                isLive = false,
                error = null
            )
        }

        resolveJob = scope.launch {
            val streamResult = runCatching {
                withTransitionWakeLock("ytm:stream_resolve") {
                    InnerTubeClient.resolveStream(
                        videoId = track.id,
                        quality = currentSettings.audioQuality,
                        preferHls = currentSettings.preferHls
                    )
                }
            }
            streamResult.onSuccess { stream ->
                if (queueManager.currentTrack?.id != track.id) return@onSuccess
                currentStream = stream
                if (!stream.isLive) {
                    streamPrefetchCache.put(track.id, currentSettings.audioQuality, currentSettings.preferHls, stream)
                } else {
                    sponsorJob?.cancel()
                    activeSkipSegments = emptyList()
                }
                _uiState.update {
                    it.copy(
                        codecLabel = stream.codecLabel,
                        isOffline = false,
                        isLive = stream.isLive,
                        durationMs = if (stream.isLive) 0L else it.durationMs
                    )
                }
                startStreamOnPlayer(track, stream.url, stream.userAgent, stream.isHls, stream.isLive)
                schedulePrefetchNext()
            }.onFailure { err ->
                if (queueManager.currentTrack?.id == track.id) {
                    _uiState.update {
                        it.copy(
                            isBuffering = false,
                            isPlaying = false,
                            error = err.message ?: "Failed to load stream"
                        )
                    }
                }
            }
        }
    }

    private fun fetchSponsorSegments(videoId: String) {
        sponsorJob = scope.launch {
            runCatching { SponsorBlockClient.fetchSegments(videoId) }
                .onSuccess { segs ->
                    if (queueManager.currentTrack?.id == videoId && currentStream?.isLive != true) {
                        activeSkipSegments = segs
                    }
                }
        }
    }

    private fun schedulePrefetchNext() {
        val current = queueManager.currentTrack ?: return
        val s = settingsStore.settings.value
        val nextIdx = queueManager.nextIndex(fromTrackEnd = true, unplayedOnly = s.shuffleUnplayedOnly) ?: return
        val nextTrack = queueManager.queue.getOrNull(nextIdx) ?: return
        if (nextTrack.id == current.id) return
        if (downloadManager.getLocalFile(nextTrack.id) != null) return
        if (streamPrefetchCache.get(nextTrack.id, s.audioQuality, s.preferHls) != null) return

        prefetchJob?.cancel()
        prefetchJob = scope.launch {
            delay(1_200L)
            if (queueManager.currentTrack?.id != current.id) return@launch
            val settingsNow = settingsStore.settings.value
            if (streamPrefetchCache.get(nextTrack.id, settingsNow.audioQuality, settingsNow.preferHls) != null) return@launch
            withContext(Dispatchers.IO) {
                runCatching {
                    InnerTubeClient.resolveStream(
                        videoId = nextTrack.id,
                        quality = settingsNow.audioQuality,
                        preferHls = settingsNow.preferHls
                    )
                }.onSuccess { stream ->
                    if (!stream.isLive) {
                        streamPrefetchCache.put(nextTrack.id, settingsNow.audioQuality, settingsNow.preferHls, stream)
                    }
                }
            }
        }
    }

    private suspend inline fun <T> withTransitionWakeLock(tag: String, crossinline block: suspend () -> T): T {
        val wl = runCatching {
            val pm = appContext.getSystemService(Context.POWER_SERVICE) as? PowerManager
            pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, tag)?.apply {
                setReferenceCounted(false)
                acquire(15_000L)
            }
        }.getOrNull()
        return try {
            block()
        } finally {
            runCatching {
                if (wl?.isHeld == true) wl.release()
            }
        }
    }

    private fun startStreamOnPlayer(
        track: Track,
        uri: String,
        userAgent: String,
        isHls: Boolean,
        isLive: Boolean = false,
        startPositionMs: Long = 0L
    ) {
        scope.launch {
            val mc = ensureController()
            if (mc == null) {
                _uiState.update { it.copy(isBuffering = false, error = "Unable to connect audio service") }
                return@launch
            }
            if (queueManager.currentTrack?.id != track.id) return@launch
            PlaybackService.activeStreamUserAgent = userAgent
            PlaybackService.applySettings(settingsStore.settings.value)
            val artUrl = ArtworkUtils.heroArtwork(track.thumbnailUrl, settingsStore.settings.value.highResArtwork)
            val metadata = MediaMetadata.Builder()
                .setTitle(track.title)
                .setArtist(track.artist)
                .setAlbumTitle(track.album)
                .apply {
                    if (!artUrl.isNullOrBlank()) {
                        setArtworkUri(Uri.parse(artUrl))
                    }
                }
                .build()

            val itemBuilder = MediaItem.Builder()
                .setMediaId(track.id)
                .setUri(uri)
                .setMediaMetadata(metadata)

            if (isHls) {
                itemBuilder.setMimeType(MimeTypes.APPLICATION_M3U8)
            }

            val shouldFadeIn = pendingFadeIn && !isLive
            pendingFadeIn = false
            if (shouldFadeIn) {
                PlaybackService.setPlaybackVolume(0.05f)
            } else {
                PlaybackService.setPlaybackVolume(1.0f)
            }
            if (isLive) {
                mc.setMediaItem(itemBuilder.build())
            } else {
                val safeStart = startPositionMs.coerceAtLeast(0L)
                mc.setMediaItem(itemBuilder.build(), safeStart)
            }
            mc.prepare()
            mc.play()
            if (shouldFadeIn) {
                val s = settingsStore.settings.value
                val fadeDurationMs = (s.crossfadeSeconds.coerceIn(1, 12) * 500L).coerceIn(500L, 4000L)
                runFadeIn(fadeDurationMs, s.crossfadeStyle)
            }
        }
    }

    private fun runFadeIn(durationMs: Long, style: CrossfadeStyle) {
        fadeInJob?.cancel()
        fadeInJob = scope.launch {
            val steps = 20
            val stepMs = (durationMs / steps).coerceAtLeast(25L)
            for (i in 1..steps) {
                val t = i.toFloat() / steps.toFloat()
                PlaybackService.setPlaybackVolume(applyCrossfadeCurve(t, style))
                delay(stepMs)
            }
            PlaybackService.setPlaybackVolume(1.0f)
        }
    }

    private fun applyCrossfadeCurve(t: Float, style: CrossfadeStyle): Float {
        val x = t.coerceIn(0f, 1f)
        return when (style) {
            CrossfadeStyle.LINEAR -> x
            CrossfadeStyle.SMOOTH -> x * x * (3f - 2f * x)
            CrossfadeStyle.BASS_SWAP -> if (x > 0.5f) {
                0.55f + 0.45f * ((x - 0.5f) * 2f)
            } else {
                0.55f * (x * 2f) * (x * 2f)
            }
        }
    }

    private fun syncQueueSnapshot() {
        _uiState.update {
            it.copy(
                currentTrack = queueManager.currentTrack,
                queue = queueManager.queue,
                currentIndex = queueManager.currentIndex,
                shuffle = queueManager.shuffle,
                repeatMode = queueManager.repeatMode
            )
        }
    }

    private fun syncPlaybackSnapshot() {
        val mc = controller ?: return
        val expectedId = expectedMediaId ?: queueManager.currentTrack?.id
        val loadedId = mc.currentMediaItem?.mediaId
        if (expectedId != null && loadedId != null && loadedId != expectedId) {
            return
        }
        if (expectedId != null && loadedId == null && resolveJob?.isActive == true) {
            return
        }
        val isLiveNow = currentStream?.isLive == true
        val fallbackDuration = (queueManager.currentTrack?.durationSec ?: 0) * 1000L
        val rawDuration = if (isLiveNow) {
            0L
        } else {
            mc.duration.takeIf { it > 0L } ?: currentStream?.durationMs?.takeIf { it > 0L } ?: fallbackDuration
        }
        val safePos = if (isLiveNow) 0L else safeMediaPositionMs(expectedId, loadedId, mc.currentPosition)
        _uiState.update {
            it.copy(
                isPlaying = mc.isPlaying,
                isBuffering = mc.playbackState == Player.STATE_BUFFERING,
                isLive = isLiveNow,
                positionMs = safePos,
                durationMs = rawDuration
            )
        }
    }

    private fun startPositionTicker() {
        if (positionJob?.isActive == true) return
        positionJob = scope.launch {
            while (true) {
                val mc = controller
                val expectedId = expectedMediaId ?: queueManager.currentTrack?.id
                val loadedId = mc?.currentMediaItem?.mediaId
                val isLiveNow = currentStream?.isLive == true
                if (mc != null && mc.isPlaying && expectedId != null && loadedId == expectedId && !isLiveNow) {
                    val pos = safeMediaPositionMs(expectedId, loadedId, mc.currentPosition)
                    val fallbackDuration = (queueManager.currentTrack?.durationSec ?: 0) * 1000L
                    val rawDuration = mc.duration.takeIf { it > 0L } ?: currentStream?.durationMs?.takeIf { it > 0L } ?: fallbackDuration
                    _uiState.update {
                        it.copy(
                            positionMs = pos,
                            durationMs = rawDuration
                        )
                    }
                    val s = settingsStore.settings.value
                    if (s.sponsorBlockEnabled && activeSkipSegments.isNotEmpty()) {
                        val durSec = rawDuration / 1000.0
                        val hit = activeSkipSegments.firstOrNull { seg ->
                            seg.fits(durSec) &&
                                pos in seg.startMs until (seg.endMs - 500L) &&
                                (rawDuration <= 0L || seg.endMs < (rawDuration * 0.90).toLong()) &&
                                skippedSegmentStarts.add(seg.startMs)
                        }
                        if (hit != null) {
                            mc.seekTo(hit.endMs)
                        }
                    }

                    // Crossfade fade-out + seamless advance near end of track
                    val curTrackId = queueManager.currentTrack?.id
                    if (s.crossfadeEnabled && rawDuration > 15_000L && queueManager.repeatMode != RepeatMode.ONE && curTrackId != null) {
                        val fadeMs = s.crossfadeSeconds.coerceIn(1, 12) * 1000L
                        val remaining = rawDuration - pos
                        if (remaining in 1L..fadeMs) {
                            val t = remaining.toFloat() / fadeMs.toFloat()
                            PlaybackService.setPlaybackVolume(applyCrossfadeCurve(t, s.crossfadeStyle))
                            if (remaining <= 350L && crossfadeTriggeredForId != curTrackId) {
                                crossfadeTriggeredForId = curTrackId
                                val next = queueManager.nextIndex(
                                    fromTrackEnd = true,
                                    unplayedOnly = s.shuffleUnplayedOnly
                                )
                                if (next != null) {
                                    pendingFadeIn = true
                                    jumpToQueueIndex(next)
                                }
                            }
                        } else if (fadeInJob?.isActive != true) {
                            PlaybackService.setPlaybackVolume(1.0f)
                        }
                    }
                }
                val tickMs = if (settingsStore.settings.value.crossfadeEnabled) 150L else 500L
                delay(tickMs)
            }
        }
    }

    private fun stopPositionTicker() {
        positionJob?.cancel()
        positionJob = null
    }

    fun release() {
        if (PlaybackService.externalPlaybackHandler === autoHandler) {
            PlaybackService.externalPlaybackHandler = null
        }
        positionJob?.cancel()
        resolveJob?.cancel()
        recoveryJob?.cancel()
        prefetchJob?.cancel()
        controller?.removeListener(playerListener)
        controller?.release()
        controller = null
    }
}
