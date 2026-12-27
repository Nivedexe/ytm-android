package com.ytmandroid.app.playback

import android.app.PendingIntent
import android.content.Intent
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.net.Uri
import android.os.Bundle
import androidx.annotation.DrawableRes
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaConstants
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaSession
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.ytmandroid.app.MainActivity
import com.ytmandroid.app.R
import com.ytmandroid.app.data.api.ArtworkUtils
import com.ytmandroid.app.data.api.InnerTubeClient
import com.ytmandroid.app.data.auth.AuthStore
import com.ytmandroid.app.data.downloads.DownloadManager
import com.ytmandroid.app.data.model.BrowseTarget
import com.ytmandroid.app.data.model.ResolvedStream
import com.ytmandroid.app.data.model.SearchFilter
import com.ytmandroid.app.data.model.Track
import com.ytmandroid.app.data.settings.AppSettings
import com.ytmandroid.app.data.settings.AudioQuality
import com.ytmandroid.app.data.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.guava.future
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.TimeUnit

internal data class AudioFxState(
    val playbackSpeed: Float,
    val skipSilence: Boolean,
    val eqEnabled: Boolean,
    val eqBandsMb: List<Int>,
    val bassBoostStrength: Int,
    val volumeNormalization: Boolean,
    val audioQuality: AudioQuality,
    val sessionId: Int
)

internal data class HeadlessPlaybackSnapshot(
    val queue: List<Track>,
    val currentIndex: Int,
    val currentStream: ResolvedStream?,
    val isOffline: Boolean
)

@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {

    internal interface ExternalPlaybackHandler {
        fun hasActiveQueue(): Boolean
        fun onSkipNext()
        fun onSkipPrevious()
        fun onSyncExternalPlayback(
            tracks: List<Track>,
            startIndex: Int,
            stream: ResolvedStream,
            isOffline: Boolean,
            autoRadio: Boolean
        )
    }

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var mediaLibrarySession: MediaLibrarySession? = null
    private var exoPlayer: ExoPlayer? = null
    private var trackSelector: DefaultTrackSelector? = null
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var loudnessEnhancer: LoudnessEnhancer? = null
    private var fxSessionId: Int = C.AUDIO_SESSION_ID_UNSET
    private var lastAppliedFxState: AudioFxState? = null

    private lateinit var settingsStore: SettingsStore
    private lateinit var authStore: AuthStore
    private lateinit var downloadManager: DownloadManager
    private lateinit var lastPlayedStore: LastPlayedStore

    private val autoCache = AutoTrackCache()
    private val headlessQueue = QueueManager()
    private val headlessPrefetchCache = StreamPrefetchCache()
    private var headlessStream: ResolvedStream? = null
    private var headlessIsOffline: Boolean = false
    private var headlessUsedHlsFallback: Boolean = false
    private var headlessRecoveryAttempts: Int = 0
    private var headlessPlayJob: Job? = null
    private var headlessPrefetchJob: Job? = null

    companion object {
        private const val EXTRA_SEARCH_SUPPORTED = "android.media.browse.SEARCH_SUPPORTED"

        @Volatile
        var activeStreamUserAgent: String = InnerTubeClient.VISIONOS_UA

        @Volatile
        private var pendingSettings: AppSettings? = null

        @Volatile
        private var instance: PlaybackService? = null

        @Volatile
        internal var externalPlaybackHandler: ExternalPlaybackHandler? = null

        fun applySettings(settings: AppSettings) {
            pendingSettings = settings
            instance?.applyAudioSettingsInternal(settings)
        }

        fun setPlaybackVolume(volume: Float) {
            val svc = instance ?: return
            val player = svc.exoPlayer ?: return
            val clamped = volume.coerceIn(0f, 1f)
            android.os.Handler(player.applicationLooper).post {
                runCatching { player.volume = clamped }
            }
        }

        internal fun saveLastPlayed(track: Track) {
            instance?.persistLastPlayed(track)
        }

        internal fun getHeadlessSnapshot(): HeadlessPlaybackSnapshot? {
            val svc = instance ?: return null
            val q = svc.headlessQueue.queue
            val idx = svc.headlessQueue.currentIndex
            if (q.isEmpty() || idx !in q.indices) return null
            return HeadlessPlaybackSnapshot(
                queue = q,
                currentIndex = idx,
                currentStream = svc.headlessStream,
                isOffline = svc.headlessIsOffline
            )
        }

        internal fun clearHeadlessQueue() {
            val svc = instance ?: return
            svc.headlessPlayJob?.cancel()
            svc.headlessPrefetchJob?.cancel()
            svc.headlessQueue.clear()
            svc.headlessStream = null
            svc.headlessIsOffline = false
        }
    }

    private fun persistLastPlayed(track: Track) {
        if (::lastPlayedStore.isInitialized) {
            lastPlayedStore.save(track)
        }
    }

    @OptIn(UnstableApi::class)
    override fun onCreate() {
        super.onCreate()
        instance = this
        settingsStore = SettingsStore(this)
        authStore = AuthStore(this)
        downloadManager = DownloadManager(this)
        lastPlayedStore = LastPlayedStore(this)
        if (pendingSettings == null) {
            pendingSettings = settingsStore.settings.value
        }
        InnerTubeClient.restrictedModeEnabled = settingsStore.settings.value.restrictedMode

        val streamHttpClient = InnerTubeClient.httpClient.newBuilder()
            .retryOnConnectionFailure(true)
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
        val okHttpFactory = OkHttpDataSource.Factory(streamHttpClient)
        val dynamicUaFactory = DataSource.Factory {
            okHttpFactory.setUserAgent(activeStreamUserAgent)
            okHttpFactory.createDataSource()
        }

        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                30_000,
                90_000,
                750,
                2_000
            )
            .build()

        val selector = DefaultTrackSelector(this).apply {
            parameters = buildQualityTrackParameters(
                buildUponParameters(),
                pendingSettings?.audioQuality ?: AudioQuality.HIGH
            ).build()
        }
        trackSelector = selector

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        val player = ExoPlayer.Builder(this)
            .setTrackSelector(selector)
            .setMediaSourceFactory(DefaultMediaSourceFactory(dynamicUaFactory))
            .setLoadControl(loadControl)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()

        player.addListener(object : Player.Listener {
            override fun onAudioSessionIdChanged(audioSessionId: Int) {
                pendingSettings?.let { applyAudioSettingsInternal(it) }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (externalPlaybackHandler != null) return
                if (playbackState == Player.STATE_READY) {
                    scheduleHeadlessPrefetch()
                }
                if (playbackState == Player.STATE_ENDED && headlessStream?.isLive != true) {
                    advanceHeadlessOnEnd()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                if (externalPlaybackHandler != null) return
                recoverHeadlessError()
            }
        })
        exoPlayer = player

        val launchIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val sessionActivity = PendingIntent.getActivity(
            this,
            0,
            launchIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val forwardingPlayer = AutoForwardingPlayer(player)
        mediaLibrarySession = MediaLibrarySession.Builder(this, forwardingPlayer, LibraryCallback())
            .setSessionActivity(sessionActivity)
            .build()

        pendingSettings?.let { applyAudioSettingsInternal(it) }
    }

    private fun currentSettings(): AppSettings = pendingSettings ?: settingsStore.settings.value

    private inner class AutoForwardingPlayer(player: Player) : ForwardingPlayer(player) {
        private fun hasCustomNextPrev(): Boolean {
            val handler = externalPlaybackHandler
            if (handler != null) return handler.hasActiveQueue()
            return headlessQueue.queue.isNotEmpty()
        }

        override fun getAvailableCommands(): Player.Commands {
            val base = super.getAvailableCommands()
            if (!hasCustomNextPrev()) return base
            return base.buildUpon()
                .addAll(
                    COMMAND_SEEK_TO_NEXT,
                    COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    COMMAND_SEEK_TO_PREVIOUS,
                    COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM
                )
                .build()
        }

        override fun isCommandAvailable(command: Int): Boolean {
            if (hasCustomNextPrev() && command in intArrayOf(
                    COMMAND_SEEK_TO_NEXT,
                    COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
                    COMMAND_SEEK_TO_PREVIOUS,
                    COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM
                )
            ) {
                return true
            }
            return super.isCommandAvailable(command)
        }

        override fun hasNextMediaItem(): Boolean = hasCustomNextPrev() || super.hasNextMediaItem()

        override fun hasPreviousMediaItem(): Boolean = hasCustomNextPrev() || super.hasPreviousMediaItem()

        override fun seekToNext() {
            val handler = externalPlaybackHandler
            if (handler != null) {
                handler.onSkipNext()
            } else if (!headlessSkipNext()) {
                super.seekToNext()
            }
        }

        override fun seekToNextMediaItem() {
            seekToNext()
        }

        override fun seekToPrevious() {
            val handler = externalPlaybackHandler
            if (handler != null) {
                handler.onSkipPrevious()
            } else if (!headlessSkipPrevious()) {
                super.seekToPrevious()
            }
        }

        override fun seekToPreviousMediaItem() {
            seekToPrevious()
        }
    }

    private inner class LibraryCallback : MediaLibrarySession.Callback {
        override fun onGetLibraryRoot(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<MediaItem>> {
            val rootExtras = Bundle().apply {
                putInt(
                    MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
                    MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
                )
                putInt(
                    MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE,
                    MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
                )
                putBoolean(EXTRA_SEARCH_SUPPORTED, true)
            }
            val libraryParams = LibraryParams.Builder()
                .setExtras(rootExtras)
                .build()
            val rootItem = MediaItem.Builder()
                .setMediaId(AndroidAutoMediaTree.ROOT_ID)
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(getString(R.string.app_name))
                        .setIsBrowsable(true)
                        .setIsPlayable(false)
                        .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                        .build()
                )
                .build()
            return Futures.immediateFuture(LibraryResult.ofItem(rootItem, libraryParams))
        }

        override fun onGetChildren(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            parentId: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = serviceScope.future {
            val settings = currentSettings()
            val activeSession = authStore.session.value
            val items: List<MediaItem> = when (val node = AndroidAutoMediaTree.parseNode(parentId)) {
                AutoMediaNode.Root -> buildRootTabs()
                AutoMediaNode.TabHome -> withContext(Dispatchers.IO) { buildHomeItems(settings, activeSession) }
                AutoMediaNode.TabPlaylists -> withContext(Dispatchers.IO) { buildPlaylistsItems(settings, activeSession) }
                AutoMediaNode.TabLibrary -> buildLibraryCategoryItems()
                AutoMediaNode.TabDownloads -> buildDownloadsItems(settings)
                AutoMediaNode.LikedSongs -> withContext(Dispatchers.IO) { buildLikedSongsItems(settings, activeSession) }
                AutoMediaNode.History -> withContext(Dispatchers.IO) { buildHistoryItems(settings, activeSession) }
                AutoMediaNode.SavedAlbums -> withContext(Dispatchers.IO) { buildSavedAlbumsItems(settings, activeSession) }
                is AutoMediaNode.Playlist -> withContext(Dispatchers.IO) { buildPlaylistTracks(node.playlistId, settings, activeSession) }
                is AutoMediaNode.Album -> withContext(Dispatchers.IO) { buildAlbumTracks(node.browseId, settings, activeSession) }
                else -> emptyList()
            }
            val paged = AndroidAutoMediaTree.paginate(items, page, pageSize.coerceAtLeast(1))
            LibraryResult.ofItemList(paged, params)
        }

        override fun onGetItem(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            mediaId: String
        ): ListenableFuture<LibraryResult<MediaItem>> = serviceScope.future {
            val settings = currentSettings()
            val node = AndroidAutoMediaTree.parseNode(mediaId)
            val track = when (node) {
                is AutoMediaNode.Playable -> autoCache.getTrack(node.videoId)
                    ?: downloadManager.getLocalFile(node.videoId)?.toTrack()
                is AutoMediaNode.RawTrack -> autoCache.getTrack(node.videoId)
                    ?: downloadManager.getLocalFile(node.videoId)?.toTrack()
                else -> null
            }
            if (track != null) {
                val ctx = (node as? AutoMediaNode.Playable)?.contextKey ?: "single"
                LibraryResult.ofItem(trackToMediaItem(track, ctx, settings), null)
            } else {
                LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
            }
        }

        override fun onSearch(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<Void>> = serviceScope.future {
            val results = withContext(Dispatchers.IO) { performAutoSearch(query) }
            autoCache.putSearchResults(query, results)
            mediaLibrarySession?.notifySearchResultChanged(browser, query, results.size, params)
            LibraryResult.ofVoid(params)
        }

        override fun onGetSearchResult(
            session: MediaLibrarySession,
            browser: MediaSession.ControllerInfo,
            query: String,
            page: Int,
            pageSize: Int,
            params: LibraryParams?
        ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> = serviceScope.future {
            val settings = currentSettings()
            var tracks = autoCache.getSearchResults(query)
            if (tracks.isEmpty() && query.isNotBlank()) {
                tracks = withContext(Dispatchers.IO) { performAutoSearch(query) }
                autoCache.putSearchResults(query, tracks)
            }
            val ctx = "search:${query.trim().lowercase()}"
            val items = tracks.map { trackToMediaItem(it, ctx, settings) }
            val paged = AndroidAutoMediaTree.paginate(items, page, pageSize.coerceAtLeast(1))
            LibraryResult.ofItemList(paged, params)
        }

        override fun onSetMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>,
            startIndex: Int,
            startPositionMs: Long
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            // If PlayerController already supplied resolved stream URIs, pass directly to ExoPlayer.
            if (mediaItems.isNotEmpty() && mediaItems.all { !it.localConfiguration?.uri?.toString().isNullOrBlank() }) {
                return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
            }
            return serviceScope.future {
                resolveExternalMediaSelection(mediaItems, startIndex)
            }
        }

        override fun onAddMediaItems(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo,
            mediaItems: MutableList<MediaItem>
        ): ListenableFuture<MutableList<MediaItem>> {
            if (mediaItems.all { !it.localConfiguration?.uri?.toString().isNullOrBlank() }) {
                return Futures.immediateFuture(mediaItems)
            }
            return serviceScope.future {
                val out = mutableListOf<MediaItem>()
                for (item in mediaItems) {
                    val existingUri = item.localConfiguration?.uri?.toString()
                    if (!existingUri.isNullOrBlank()) {
                        out.add(item)
                    } else {
                        val (resolvedItem, _, _) = resolveSingleRequestedItem(item)
                        if (resolvedItem != null) out.add(resolvedItem)
                    }
                }
                out
            }
        }

        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> = serviceScope.future {
            downloadManager.reloadFromDisk()
            val candidate = lastPlayedStore.load()
                ?: downloadManager.downloads.value.firstOrNull()?.toTrack()
                ?: throw IllegalStateException("No recent track to resume")

            val (tracks, idx) = Pair(listOf(candidate), 0)
            val (stream, isOffline) = withContext(Dispatchers.IO) { resolveTrackStream(candidate) }
            val uri = stream.url
            activeStreamUserAgent = stream.userAgent
            lastPlayedStore.save(candidate)
            syncQueueWithResolvedSelection(tracks, idx, stream, isOffline, autoRadio = true)

            val resolvedItem = buildPlayableStreamItem(candidate, uri, stream.isHls, currentSettings())
            MediaSession.MediaItemsWithStartPosition(
                listOf(resolvedItem),
                0,
                if (stream.isLive) C.TIME_UNSET else 0L
            )
        }
    }

    private suspend fun resolveExternalMediaSelection(
        mediaItems: List<MediaItem>,
        startIndex: Int
    ): MediaSession.MediaItemsWithStartPosition {
        val target = mediaItems.getOrNull(startIndex.coerceAtLeast(0))
            ?: mediaItems.firstOrNull()
            ?: throw IllegalArgumentException("Empty media items")

        val searchQuery = target.requestMetadata.searchQuery?.trim()
        val (tracks, resolvedIdx) = if (!searchQuery.isNullOrEmpty()) {
            val found = withContext(Dispatchers.IO) { performAutoSearch(searchQuery) }
            val best = found.firstOrNull() ?: throw IllegalStateException("No matches for \"$searchQuery\"")
            listOf(best) to 0
        } else {
            resolveTracksForNode(target.mediaId, target)
        }

        val chosen = tracks[resolvedIdx]
        val (stream, isOffline) = withContext(Dispatchers.IO) { resolveTrackStream(chosen) }
        activeStreamUserAgent = stream.userAgent
        lastPlayedStore.save(chosen)
        syncQueueWithResolvedSelection(
            tracks = tracks,
            index = resolvedIdx,
            stream = stream,
            isOffline = isOffline,
            autoRadio = tracks.size == 1 && !stream.isLive
        )

        val resolvedItem = buildPlayableStreamItem(chosen, stream.url, stream.isHls, currentSettings())
        return MediaSession.MediaItemsWithStartPosition(
            listOf(resolvedItem),
            0,
            if (stream.isLive) C.TIME_UNSET else 0L
        )
    }

    private suspend fun resolveSingleRequestedItem(item: MediaItem): Triple<MediaItem?, Track?, ResolvedStream?> {
        val searchQuery = item.requestMetadata.searchQuery?.trim()
        val track = if (!searchQuery.isNullOrEmpty()) {
            withContext(Dispatchers.IO) { performAutoSearch(searchQuery).firstOrNull() }
        } else {
            val (tracks, idx) = runCatching { resolveTracksForNode(item.mediaId, item) }.getOrNull() ?: return Triple(null, null, null)
            tracks.getOrNull(idx)
        } ?: return Triple(null, null, null)
        val (stream, _) = withContext(Dispatchers.IO) { resolveTrackStream(track) }
        val built = buildPlayableStreamItem(track, stream.url, stream.isHls, currentSettings())
        return Triple(built, track, stream)
    }

    private suspend fun resolveTracksForNode(mediaId: String, fallbackItem: MediaItem): Pair<List<Track>, Int> {
        return when (val node = AndroidAutoMediaTree.parseNode(mediaId)) {
            is AutoMediaNode.Playable -> {
                autoCache.resolveSelection(node.contextKey, node.videoId)
                    ?: downloadManager.getLocalFile(node.videoId)?.toTrack()?.let { listOf(it) to 0 }
                    ?: trackFromMetadataOrId(node.videoId, fallbackItem).let { listOf(it) to 0 }
            }
            is AutoMediaNode.RawTrack -> {
                autoCache.resolveSelection(null, node.videoId)
                    ?: downloadManager.getLocalFile(node.videoId)?.toTrack()?.let { listOf(it) to 0 }
                    ?: trackFromMetadataOrId(node.videoId, fallbackItem).let { listOf(it) to 0 }
            }
            is AutoMediaNode.Playlist -> {
                val tracks = withContext(Dispatchers.IO) {
                    InnerTubeClient.fetchPlaylist(node.playlistId, authStore.session.value).tracks
                }
                if (tracks.isEmpty()) throw IllegalStateException("Playlist is empty")
                autoCache.putContext("playlist:${node.playlistId}", tracks)
                tracks to 0
            }
            is AutoMediaNode.Album -> {
                val tracks = withContext(Dispatchers.IO) {
                    InnerTubeClient.fetchAlbum(node.browseId, authStore.session.value).tracks
                }
                if (tracks.isEmpty()) throw IllegalStateException("Album is empty")
                autoCache.putContext("album:${node.browseId}", tracks)
                tracks to 0
            }
            else -> throw IllegalArgumentException("Unplayable mediaId: $mediaId")
        }
    }

    private fun trackFromMetadataOrId(videoId: String, item: MediaItem): Track {
        val md = item.mediaMetadata
        return Track(
            id = videoId,
            title = md.title?.toString()?.takeIf { it.isNotBlank() } ?: "YouTube Music",
            artist = md.artist?.toString().orEmpty(),
            album = md.albumTitle?.toString(),
            thumbnailUrl = md.artworkUri?.toString()
        )
    }

    private suspend fun resolveTrackStream(track: Track): Pair<ResolvedStream, Boolean> {
        downloadManager.reloadFromDisk()
        val local = downloadManager.getLocalFile(track.id)
        if (local != null) {
            val localUri = Uri.fromFile(File(local.localPath)).toString()
            return ResolvedStream(
                url = localUri,
                fallbackHlsUrl = null,
                userAgent = InnerTubeClient.VISIONOS_UA,
                isHls = false,
                isLive = false,
                durationMs = (track.durationSec ?: 0) * 1000L,
                codecLabel = "OFFLINE • ${local.formatLabel}"
            ) to true
        }
        val settings = currentSettings()
        val cached = headlessPrefetchCache.get(track.id, settings.audioQuality, settings.preferHls)
        if (cached != null) return cached to false

        val fresh = InnerTubeClient.resolveStream(
            videoId = track.id,
            quality = settings.audioQuality,
            preferHls = settings.preferHls
        )
        if (!fresh.isLive) {
            headlessPrefetchCache.put(track.id, settings.audioQuality, settings.preferHls, fresh)
        }
        return fresh to false
    }

    private fun syncQueueWithResolvedSelection(
        tracks: List<Track>,
        index: Int,
        stream: ResolvedStream,
        isOffline: Boolean,
        autoRadio: Boolean
    ) {
        val handler = externalPlaybackHandler
        if (handler != null) {
            handler.onSyncExternalPlayback(tracks, index, stream, isOffline, autoRadio)
            return
        }
        headlessQueue.setQueue(tracks, index)
        headlessStream = stream
        headlessIsOffline = isOffline
        headlessUsedHlsFallback = false
        headlessRecoveryAttempts = 0

        if (autoRadio && tracks.size == 1 && currentSettings().autoPlayRadio) {
            val seed = tracks[0]
            serviceScope.launch(Dispatchers.IO) {
                val res = runCatching {
                    InnerTubeClient.fetchRadioWithChips(seed.id, authStore.session.value)
                }.getOrNull() ?: return@launch
                val hideExplicit = currentSettings().hideExplicit
                val usable = if (hideExplicit) res.tracks.filterNot { it.explicit } else res.tracks
                if (usable.isNotEmpty()) {
                    withContext(Dispatchers.Main.immediate) {
                        if (headlessQueue.currentTrack?.id == seed.id) {
                            headlessQueue.appendUnique(usable)
                        }
                    }
                }
            }
        }
    }

    private fun headlessSkipNext(): Boolean {
        val unplayedOnly = currentSettings().shuffleUnplayedOnly
        val next = headlessQueue.nextIndex(fromTrackEnd = false, unplayedOnly = unplayedOnly) ?: return false
        val track = headlessQueue.jumpTo(next) ?: return false
        playHeadlessTrack(track)
        return true
    }

    private fun headlessSkipPrevious(): Boolean {
        val pos = exoPlayer?.currentPosition?.coerceAtLeast(0L) ?: 0L
        val cur = headlessQueue.currentTrack
        if (headlessStream?.isLive != true && pos > 3_000L && cur != null) {
            exoPlayer?.seekTo(0L)
            return true
        }
        val prev = headlessQueue.stepBack(pos, forcePrevious = true)
        if (prev == null) {
            if (headlessStream?.isLive != true) exoPlayer?.seekTo(0L)
            return true
        }
        playHeadlessTrack(prev)
        return true
    }

    private fun advanceHeadlessOnEnd() {
        val s = currentSettings()
        val next = headlessQueue.nextIndex(fromTrackEnd = true, unplayedOnly = s.shuffleUnplayedOnly)
        if (next != null) {
            val track = headlessQueue.jumpTo(next) ?: return
            playHeadlessTrack(track)
            return
        }
        if (s.autoPlayRadio && headlessQueue.repeatMode == RepeatMode.OFF) {
            val seed = headlessQueue.currentTrack ?: return
            headlessPlayJob?.cancel()
            headlessPlayJob = serviceScope.launch {
                val res = withContext(Dispatchers.IO) {
                    runCatching { InnerTubeClient.fetchRadioWithChips(seed.id, authStore.session.value) }.getOrNull()
                } ?: return@launch
                val usable = if (s.hideExplicit) res.tracks.filterNot { it.explicit } else res.tracks
                if (headlessQueue.currentTrack?.id == seed.id && usable.isNotEmpty()) {
                    val prevSize = headlessQueue.queue.size
                    headlessQueue.appendUnique(usable)
                    if (headlessQueue.queue.size > prevSize) {
                        headlessQueue.jumpTo(prevSize)?.let { playHeadlessTrack(it) }
                    }
                }
            }
        }
    }

    private fun recoverHeadlessError() {
        val track = headlessQueue.currentTrack ?: return
        val stream = headlessStream
        val player = exoPlayer ?: return
        val resumePos = if (stream?.isLive == true) 0L else player.currentPosition.coerceAtLeast(0L)
        if (downloadManager.getLocalFile(track.id) != null) return
        headlessPrefetchCache.evict(track.id)

        val action = nextStreamRecoveryAction(
            hasFallbackHls = stream?.fallbackHlsUrl != null,
            usedHlsFallback = headlessUsedHlsFallback,
            recoveryAttempts = headlessRecoveryAttempts
        )
        when (action) {
            StreamRecoveryAction.SWITCH_TO_FALLBACK_HLS -> {
                val hlsUrl = stream?.fallbackHlsUrl ?: return
                headlessUsedHlsFallback = true
                val nextStream = stream.copy(url = hlsUrl, fallbackHlsUrl = null, isHls = true, codecLabel = "HLS • AAC")
                headlessStream = nextStream
                activeStreamUserAgent = nextStream.userAgent
                val item = buildPlayableStreamItem(track, nextStream.url, isHls = true, settings = currentSettings())
                if (nextStream.isLive) player.setMediaItem(item) else player.setMediaItem(item, resumePos)
                player.prepare()
                player.play()
            }
            StreamRecoveryAction.RE_RESOLVE_STREAM, StreamRecoveryAction.RE_RESOLVE_HLS -> {
                val attempt = headlessRecoveryAttempts
                headlessRecoveryAttempts++
                val preferHls = action == StreamRecoveryAction.RE_RESOLVE_HLS || currentSettings().preferHls
                headlessPlayJob?.cancel()
                headlessPlayJob = serviceScope.launch {
                    delay(if (attempt == 0) 600L else 1500L)
                    val s = currentSettings()
                    val fresh = withContext(Dispatchers.IO) {
                        runCatching { InnerTubeClient.resolveStream(track.id, s.audioQuality, preferHls) }.getOrNull()
                    } ?: return@launch
                    if (headlessQueue.currentTrack?.id != track.id) return@launch
                    headlessStream = fresh
                    activeStreamUserAgent = fresh.userAgent
                    val item = buildPlayableStreamItem(track, fresh.url, fresh.isHls, s)
                    if (fresh.isLive) player.setMediaItem(item) else player.setMediaItem(item, resumePos)
                    player.prepare()
                    player.play()
                }
            }
            StreamRecoveryAction.GIVE_UP -> Unit
        }
    }

    private fun playHeadlessTrack(track: Track) {
        headlessPlayJob?.cancel()
        headlessPrefetchJob?.cancel()
        headlessUsedHlsFallback = false
        headlessRecoveryAttempts = 0
        headlessStream = null
        lastPlayedStore.save(track)

        headlessPlayJob = serviceScope.launch {
            val resolved = runCatching {
                withContext(Dispatchers.IO) { resolveTrackStream(track) }
            }.getOrNull() ?: return@launch
            if (headlessQueue.currentTrack?.id != track.id) return@launch
            val (stream, offline) = resolved
            headlessStream = stream
            headlessIsOffline = offline
            activeStreamUserAgent = stream.userAgent
            val player = exoPlayer ?: return@launch
            val item = buildPlayableStreamItem(track, stream.url, stream.isHls, currentSettings())
            if (stream.isLive) player.setMediaItem(item) else player.setMediaItem(item, 0L)
            player.prepare()
            player.play()
        }
    }

    private fun scheduleHeadlessPrefetch() {
        val cur = headlessQueue.currentTrack ?: return
        val s = currentSettings()
        val nextIdx = headlessQueue.nextIndex(fromTrackEnd = true, unplayedOnly = s.shuffleUnplayedOnly) ?: return
        val nextTrack = headlessQueue.queue.getOrNull(nextIdx) ?: return
        if (nextTrack.id == cur.id) return
        if (downloadManager.getLocalFile(nextTrack.id) != null) return
        if (headlessPrefetchCache.get(nextTrack.id, s.audioQuality, s.preferHls) != null) return

        headlessPrefetchJob?.cancel()
        headlessPrefetchJob = serviceScope.launch {
            delay(1_200L)
            if (headlessQueue.currentTrack?.id != cur.id) return@launch
            withContext(Dispatchers.IO) {
                runCatching {
                    InnerTubeClient.resolveStream(nextTrack.id, s.audioQuality, s.preferHls)
                }.onSuccess { stream ->
                    if (!stream.isLive) {
                        headlessPrefetchCache.put(nextTrack.id, s.audioQuality, s.preferHls, stream)
                    }
                }
            }
        }
    }

    private fun buildRootTabs(): List<MediaItem> = listOf(
        browsableTab(
            id = AndroidAutoMediaTree.TAB_HOME,
            title = "Home",
            iconRes = R.drawable.ic_auto_home,
            gridChildren = false
        ),
        browsableTab(
            id = AndroidAutoMediaTree.TAB_PLAYLISTS,
            title = "Playlists",
            iconRes = R.drawable.ic_auto_playlists,
            gridChildren = true
        ),
        browsableTab(
            id = AndroidAutoMediaTree.TAB_LIBRARY,
            title = "Library",
            iconRes = R.drawable.ic_auto_library,
            gridChildren = false
        ),
        browsableTab(
            id = AndroidAutoMediaTree.TAB_DOWNLOADS,
            title = "Downloads",
            iconRes = R.drawable.ic_auto_downloads,
            gridChildren = false
        )
    )

    private fun buildLibraryCategoryItems(): List<MediaItem> = listOf(
        browsableFolder(
            id = AndroidAutoMediaTree.NODE_LIKED,
            title = "Liked Songs",
            subtitle = "Your liked YouTube Music tracks",
            iconRes = R.drawable.ic_auto_liked
        ),
        browsableFolder(
            id = AndroidAutoMediaTree.NODE_HISTORY,
            title = "Recently Played",
            subtitle = "Listening history",
            iconRes = R.drawable.ic_auto_history
        ),
        browsableFolder(
            id = AndroidAutoMediaTree.NODE_ALBUMS,
            title = "Saved Albums",
            subtitle = "Your library albums",
            iconRes = R.drawable.ic_auto_album,
            gridChildren = true
        )
    )

    private suspend fun buildHomeItems(
        settings: AppSettings,
        session: com.ytmandroid.app.data.auth.GoogleSession?
    ): List<MediaItem> {
        val page = runCatching { InnerTubeClient.fetchHome(session = session) }.getOrNull()
        if (page == null) {
            return buildDownloadsItems(settings)
        }
        val items = mutableListOf<MediaItem>()
        for ((shelfIdx, shelf) in page.shelves.withIndex()) {
            if (shelf.songs.isNotEmpty()) {
                val filtered = if (settings.hideExplicit) shelf.songs.filterNot { it.explicit } else shelf.songs
                val ctxKey = "home_songs_$shelfIdx"
                autoCache.putContext(ctxKey, filtered)
                for (track in filtered) {
                    items.add(trackToMediaItem(track, ctxKey, settings, groupTitle = shelf.title))
                }
            } else if (shelf.cards.isNotEmpty()) {
                val songCards = shelf.cards.mapNotNull { (it.target as? BrowseTarget.Song)?.track }
                    .let { if (settings.hideExplicit) it.filterNot { t -> t.explicit } else it }
                if (songCards.isNotEmpty()) {
                    val ctxKey = "home_cards_$shelfIdx"
                    autoCache.putContext(ctxKey, songCards)
                }
                for (card in shelf.cards) {
                    when (val target = card.target) {
                        is BrowseTarget.Song -> {
                            if (!settings.hideExplicit || !target.track.explicit) {
                                items.add(
                                    trackToMediaItem(
                                        target.track,
                                        "home_cards_$shelfIdx",
                                        settings,
                                        groupTitle = shelf.title
                                    )
                                )
                            }
                        }
                        is BrowseTarget.Playlist -> {
                            items.add(
                                browsableCollectionItem(
                                    nodeId = AndroidAutoMediaTree.playlistNodeId(target.playlistId),
                                    title = card.title,
                                    subtitle = card.subtitle.ifBlank { "Playlist" },
                                    thumbUrl = card.thumbnailUrl,
                                    mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST,
                                    settings = settings,
                                    groupTitle = shelf.title
                                )
                            )
                        }
                        is BrowseTarget.Album -> {
                            items.add(
                                browsableCollectionItem(
                                    nodeId = AndroidAutoMediaTree.albumNodeId(target.browseId),
                                    title = card.title,
                                    subtitle = card.subtitle.ifBlank { "Album" },
                                    thumbUrl = card.thumbnailUrl,
                                    mediaType = MediaMetadata.MEDIA_TYPE_ALBUM,
                                    settings = settings,
                                    groupTitle = shelf.title
                                )
                            )
                        }
                        else -> Unit
                    }
                }
            }
        }
        return if (items.isNotEmpty()) items else buildDownloadsItems(settings)
    }

    private suspend fun buildPlaylistsItems(
        settings: AppSettings,
        session: com.ytmandroid.app.data.auth.GoogleSession?
    ): List<MediaItem> {
        if (session == null) {
            return listOf(infoNoticeItem("Sign in on phone to view your playlists"))
        }
        val cards = runCatching { InnerTubeClient.fetchSavedPlaylists(session) }.getOrNull().orEmpty()
        return cards.mapNotNull { card ->
            val pl = card.target as? BrowseTarget.Playlist ?: return@mapNotNull null
            browsableCollectionItem(
                nodeId = AndroidAutoMediaTree.playlistNodeId(pl.playlistId),
                title = card.title,
                subtitle = card.subtitle.ifBlank { "Playlist" },
                thumbUrl = card.thumbnailUrl,
                mediaType = MediaMetadata.MEDIA_TYPE_PLAYLIST,
                settings = settings
            )
        }
    }

    private suspend fun buildLikedSongsItems(
        settings: AppSettings,
        session: com.ytmandroid.app.data.auth.GoogleSession?
    ): List<MediaItem> {
        if (session == null) {
            return listOf(infoNoticeItem("Sign in on phone to view Liked Songs"))
        }
        val raw = runCatching { InnerTubeClient.fetchLikedSongs(session) }.getOrNull().orEmpty()
        val tracks = if (settings.hideExplicit) raw.filterNot { it.explicit } else raw
        autoCache.putContext("liked", tracks)
        return tracks.map { trackToMediaItem(it, "liked", settings) }
    }

    private suspend fun buildHistoryItems(
        settings: AppSettings,
        session: com.ytmandroid.app.data.auth.GoogleSession?
    ): List<MediaItem> {
        if (session == null) {
            return listOf(infoNoticeItem("Sign in on phone to view history"))
        }
        val raw = runCatching { InnerTubeClient.fetchHistory(session) }.getOrNull().orEmpty()
        val tracks = if (settings.hideExplicit) raw.filterNot { it.explicit } else raw
        autoCache.putContext("history", tracks)
        return tracks.map { trackToMediaItem(it, "history", settings) }
    }

    private suspend fun buildSavedAlbumsItems(
        settings: AppSettings,
        session: com.ytmandroid.app.data.auth.GoogleSession?
    ): List<MediaItem> {
        if (session == null) {
            return listOf(infoNoticeItem("Sign in on phone to view saved albums"))
        }
        val cards = runCatching { InnerTubeClient.fetchSavedAlbums(session) }.getOrNull().orEmpty()
        return cards.mapNotNull { card ->
            val alb = card.target as? BrowseTarget.Album ?: return@mapNotNull null
            browsableCollectionItem(
                nodeId = AndroidAutoMediaTree.albumNodeId(alb.browseId),
                title = card.title,
                subtitle = card.subtitle.ifBlank { "Album" },
                thumbUrl = card.thumbnailUrl,
                mediaType = MediaMetadata.MEDIA_TYPE_ALBUM,
                settings = settings
            )
        }
    }

    private fun buildDownloadsItems(settings: AppSettings): List<MediaItem> {
        val raw = downloadManager.reloadFromDisk().map { it.toTrack() }
        val tracks = if (settings.hideExplicit) raw.filterNot { it.explicit } else raw
        autoCache.putContext("downloads", tracks)
        return tracks.map { trackToMediaItem(it, "downloads", settings) }
    }

    private suspend fun buildPlaylistTracks(
        playlistId: String,
        settings: AppSettings,
        session: com.ytmandroid.app.data.auth.GoogleSession?
    ): List<MediaItem> {
        val page = runCatching { InnerTubeClient.fetchPlaylist(playlistId, session) }.getOrNull()
            ?: return emptyList()
        val tracks = if (settings.hideExplicit) page.tracks.filterNot { it.explicit } else page.tracks
        val ctx = "playlist:$playlistId"
        autoCache.putContext(ctx, tracks)
        return tracks.map { trackToMediaItem(it, ctx, settings) }
    }

    private suspend fun buildAlbumTracks(
        browseId: String,
        settings: AppSettings,
        session: com.ytmandroid.app.data.auth.GoogleSession?
    ): List<MediaItem> {
        val page = runCatching { InnerTubeClient.fetchAlbum(browseId, session) }.getOrNull()
            ?: return emptyList()
        val tracks = if (settings.hideExplicit) page.tracks.filterNot { it.explicit } else page.tracks
        val ctx = "album:$browseId"
        autoCache.putContext(ctx, tracks)
        return tracks.map { trackToMediaItem(it, ctx, settings) }
    }

    private suspend fun performAutoSearch(query: String): List<Track> {
        val clean = query.trim()
        if (clean.isEmpty()) return emptyList()
        val settings = currentSettings()
        val localMatches = downloadManager.reloadFromDisk()
            .filter {
                it.title.contains(clean, ignoreCase = true) ||
                    it.artist.contains(clean, ignoreCase = true) ||
                    (it.album?.contains(clean, ignoreCase = true) == true)
            }
            .map { it.toTrack() }

        val online = runCatching {
            InnerTubeClient.search(clean, SearchFilter.SONGS, session = authStore.session.value).tracks
        }.getOrDefault(emptyList())

        val combined = LinkedHashMap<String, Track>()
        for (t in localMatches + online) {
            if (!settings.hideExplicit || !t.explicit) {
                combined.putIfAbsent(t.id, t)
            }
        }
        return combined.values.toList()
    }

    private fun drawableUri(@DrawableRes resId: Int): Uri {
        return Uri.parse("android.resource://$packageName/$resId")
    }

    private fun browsableTab(
        id: String,
        title: String,
        @DrawableRes iconRes: Int,
        gridChildren: Boolean
    ): MediaItem {
        val extras = Bundle().apply {
            putInt(
                MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
                if (gridChildren) MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM
                else MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
            )
            putInt(
                MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE,
                MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
            )
        }
        return MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                    .setArtworkUri(drawableUri(iconRes))
                    .setExtras(extras)
                    .build()
            )
            .build()
    }

    private fun browsableFolder(
        id: String,
        title: String,
        subtitle: String,
        @DrawableRes iconRes: Int,
        gridChildren: Boolean = false
    ): MediaItem {
        val extras = Bundle().apply {
            putInt(
                MediaConstants.EXTRAS_KEY_CONTENT_STYLE_BROWSABLE,
                if (gridChildren) MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_GRID_ITEM
                else MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
            )
            putInt(
                MediaConstants.EXTRAS_KEY_CONTENT_STYLE_PLAYABLE,
                MediaConstants.EXTRAS_VALUE_CONTENT_STYLE_LIST_ITEM
            )
        }
        return MediaItem.Builder()
            .setMediaId(id)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                    .setArtworkUri(drawableUri(iconRes))
                    .setExtras(extras)
                    .build()
            )
            .build()
    }

    private fun browsableCollectionItem(
        nodeId: String,
        title: String,
        subtitle: String,
        thumbUrl: String?,
        mediaType: Int,
        settings: AppSettings,
        groupTitle: String? = null
    ): MediaItem {
        val art = ArtworkUtils.heroArtwork(thumbUrl, settings.highResArtwork)
        val extras = Bundle().apply {
            if (!groupTitle.isNullOrBlank()) {
                putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, groupTitle)
            }
        }
        return MediaItem.Builder()
            .setMediaId(nodeId)
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setIsBrowsable(true)
                    .setIsPlayable(false)
                    .setMediaType(mediaType)
                    .setArtworkUri(if (!art.isNullOrBlank()) Uri.parse(art) else drawableUri(R.drawable.ic_auto_playlists))
                    .setExtras(extras)
                    .build()
            )
            .build()
    }

    private fun infoNoticeItem(message: String): MediaItem {
        return MediaItem.Builder()
            .setMediaId("auto_info_${message.hashCode()}")
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(message)
                    .setIsBrowsable(false)
                    .setIsPlayable(false)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_FOLDER_MIXED)
                    .build()
            )
            .build()
    }

    private fun trackToMediaItem(
        track: Track,
        contextKey: String,
        settings: AppSettings,
        groupTitle: String? = null
    ): MediaItem {
        val art = ArtworkUtils.heroArtwork(track.thumbnailUrl, settings.highResArtwork)
        val extras = Bundle().apply {
            if (!groupTitle.isNullOrBlank()) {
                putString(MediaConstants.EXTRAS_KEY_CONTENT_STYLE_GROUP_TITLE, groupTitle)
            }
        }
        return MediaItem.Builder()
            .setMediaId(AndroidAutoMediaTree.playableId(contextKey, track.id))
            .setMediaMetadata(
                MediaMetadata.Builder()
                    .setTitle(track.title)
                    .setArtist(track.artist)
                    .setAlbumTitle(track.album)
                    .setIsBrowsable(false)
                    .setIsPlayable(true)
                    .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                    .setArtworkUri(if (!art.isNullOrBlank()) Uri.parse(art) else drawableUri(R.drawable.ic_auto_music_note))
                    .setExtras(extras)
                    .build()
            )
            .build()
    }

    private fun buildPlayableStreamItem(
        track: Track,
        uri: String,
        isHls: Boolean,
        settings: AppSettings
    ): MediaItem {
        val art = ArtworkUtils.heroArtwork(track.thumbnailUrl, settings.highResArtwork)
        val metadata = MediaMetadata.Builder()
            .setTitle(track.title)
            .setArtist(track.artist)
            .setAlbumTitle(track.album)
            .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
            .apply {
                if (!art.isNullOrBlank()) {
                    setArtworkUri(Uri.parse(art))
                }
            }
            .build()
        return MediaItem.Builder()
            .setMediaId(track.id)
            .setUri(uri)
            .setMediaMetadata(metadata)
            .apply {
                if (isHls) setMimeType(MimeTypes.APPLICATION_M3U8)
            }
            .build()
    }

    @OptIn(UnstableApi::class)
    private fun applyAudioSettingsInternal(settings: AppSettings) {
        val player = exoPlayer ?: return
        player.applicationLooper.let { looper ->
            android.os.Handler(looper).post {
                val sessionId = player.audioSessionId
                val nextState = AudioFxState(
                    playbackSpeed = settings.playbackSpeed.coerceIn(0.5f, 2.0f),
                    skipSilence = settings.skipSilence,
                    eqEnabled = settings.eqEnabled,
                    eqBandsMb = settings.eqBandsMb,
                    bassBoostStrength = settings.bassBoostStrength.coerceIn(0, 1000),
                    volumeNormalization = settings.volumeNormalization,
                    audioQuality = settings.audioQuality,
                    sessionId = sessionId
                )
                if (lastAppliedFxState == nextState) return@post

                if (lastAppliedFxState?.audioQuality != nextState.audioQuality) {
                    trackSelector?.let { ts ->
                        runCatching {
                            ts.parameters = buildQualityTrackParameters(
                                ts.buildUponParameters(),
                                nextState.audioQuality
                            ).build()
                        }
                    }
                }

                if (lastAppliedFxState?.playbackSpeed != nextState.playbackSpeed ||
                    lastAppliedFxState?.skipSilence != nextState.skipSilence
                ) {
                    runCatching {
                        player.playbackParameters = PlaybackParameters(nextState.playbackSpeed)
                        player.skipSilenceEnabled = nextState.skipSilence
                    }
                }

                if (sessionId == C.AUDIO_SESSION_ID_UNSET || sessionId <= 0) {
                    lastAppliedFxState = nextState
                    return@post
                }

                if (fxSessionId != sessionId) {
                    releaseAudioEffects()
                    fxSessionId = sessionId
                }

                if (nextState.eqEnabled) {
                    runCatching {
                        val eq = equalizer ?: Equalizer(0, sessionId).also { equalizer = it }
                        eq.enabled = true
                        val numBands = eq.numberOfBands.toInt()
                        val minLevel = eq.bandLevelRange[0].toInt()
                        val maxLevel = eq.bandLevelRange[1].toInt()
                        for (b in 0 until numBands) {
                            val idx = if (numBands <= 5) b else (b * 5) / numBands
                            val targetMb = nextState.eqBandsMb.getOrElse(idx) { 0 }.coerceIn(minLevel, maxLevel)
                            eq.setBandLevel(b.toShort(), targetMb.toShort())
                        }
                    }
                } else {
                    runCatching { equalizer?.enabled = false }
                }

                if (nextState.bassBoostStrength > 0) {
                    runCatching {
                        val bb = bassBoost ?: BassBoost(0, sessionId).also { bassBoost = it }
                        bb.enabled = true
                        bb.setStrength(nextState.bassBoostStrength.toShort())
                    }
                } else {
                    runCatching { bassBoost?.enabled = false }
                }

                if (nextState.volumeNormalization) {
                    runCatching {
                        val le = loudnessEnhancer ?: LoudnessEnhancer(sessionId).also { loudnessEnhancer = it }
                        le.enabled = true
                        le.setTargetGain(350)
                    }
                } else {
                    runCatching { loudnessEnhancer?.enabled = false }
                }

                lastAppliedFxState = nextState
            }
        }
    }

    private fun releaseAudioEffects() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        runCatching { loudnessEnhancer?.release() }
        equalizer = null
        bassBoost = null
        loudnessEnhancer = null
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? {
        return mediaLibrarySession
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        val hasExternalController = mediaLibrarySession?.connectedControllers?.any {
            it.packageName != packageName
        } == true
        if (!hasExternalController) {
            mediaLibrarySession?.player?.let { player ->
                player.pause()
                player.stop()
                player.clearMediaItems()
            }
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
        super.onTaskRemoved(rootIntent)
    }

    override fun onDestroy() {
        instance = null
        serviceScope.cancel()
        releaseAudioEffects()
        mediaLibrarySession?.run {
            player.release()
            release()
        }
        mediaLibrarySession = null
        exoPlayer = null
        trackSelector = null
        super.onDestroy()
    }

    @OptIn(UnstableApi::class)
    private fun buildQualityTrackParameters(
        builder: DefaultTrackSelector.Parameters.Builder,
        quality: AudioQuality
    ): DefaultTrackSelector.Parameters.Builder {
        return when (quality) {
            AudioQuality.HIGH -> builder
                .setForceHighestSupportedBitrate(true)
                .setMaxAudioBitrate(Int.MAX_VALUE)
            AudioQuality.MEDIUM -> builder
                .setForceHighestSupportedBitrate(false)
                .setMaxAudioBitrate(160_000)
            AudioQuality.LOW -> builder
                .setForceHighestSupportedBitrate(false)
                .setMaxAudioBitrate(64_000)
        }
    }
}
