package com.ytmandroid.app.ui

import android.app.Application
import android.webkit.CookieManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.ytmandroid.app.BuildConfig
import com.ytmandroid.app.data.api.ExternalLinkResolver
import com.ytmandroid.app.data.api.InnerTubeClient
import com.ytmandroid.app.data.api.ParsedMusicLink
import com.ytmandroid.app.data.api.ResolvedExternalLink
import com.ytmandroid.app.data.auth.AuthStore
import com.ytmandroid.app.data.auth.GoogleSession
import com.ytmandroid.app.data.downloads.DownloadManager
import com.ytmandroid.app.data.importer.FileImportStateStorage
import com.ytmandroid.app.data.importer.ImportProgressManager
import com.ytmandroid.app.data.importer.InnerTubePlaylistWriter
import com.ytmandroid.app.data.importer.InnerTubeSearchAdapter
import com.ytmandroid.app.data.importer.KeystoreSpotifyTokenStore
import com.ytmandroid.app.data.importer.PlaylistImportManager
import com.ytmandroid.app.data.importer.SpotifyAuthManager
import com.ytmandroid.app.data.importer.SpotifyOAuthCallbackBus
import com.ytmandroid.app.data.importer.SpotifyPlaylistService
import com.ytmandroid.app.data.importer.TrackMatchingEngine
import com.ytmandroid.app.data.lyrics.LyricsClient
import com.ytmandroid.app.data.lyrics.LyricsData
import com.ytmandroid.app.data.model.ArtistPage
import com.ytmandroid.app.data.model.BrowseTarget
import com.ytmandroid.app.data.model.CardItem
import com.ytmandroid.app.data.model.Chip
import com.ytmandroid.app.data.model.CollectionPage
import com.ytmandroid.app.data.model.DownloadedTrack
import com.ytmandroid.app.data.model.ExplorePage
import com.ytmandroid.app.data.model.SearchFilter
import com.ytmandroid.app.data.model.SearchResult
import com.ytmandroid.app.data.model.Shelf
import com.ytmandroid.app.data.model.SongComment
import com.ytmandroid.app.data.model.SongRating
import com.ytmandroid.app.data.model.Track
import com.ytmandroid.app.data.settings.AppSettings
import com.ytmandroid.app.data.settings.LyricsSource
import com.ytmandroid.app.data.settings.SettingsStore
import com.ytmandroid.app.data.settings.StartPage
import com.ytmandroid.app.playback.PlayerController
import com.ytmandroid.app.playback.PlayerUiState
import com.ytmandroid.app.ui.screens.SettingsCategory
import com.ytmandroid.app.ui.theme.ArtworkPalette
import com.ytmandroid.app.ui.theme.DynamicPalette
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class MainTab(val label: String) {
    HOME("Home"),
    SEARCH("Search"),
    LIBRARY("Library")
}

enum class NavDirection {
    TAB,
    PUSH,
    POP
}

enum class LibraryTab(val label: String) {
    DOWNLOADS("Downloads"),
    PLAYLISTS("Playlists"),
    SONGS("Songs"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    HISTORY("History")
}

data class HomeUiState(
    val isLoading: Boolean = true,
    val isLoadingMore: Boolean = false,
    val chips: List<Chip> = emptyList(),
    val shelves: List<Shelf> = emptyList(),
    val continuation: String? = null,
    val error: String? = null
)

data class SearchUiState(
    val query: String = "",
    val filter: SearchFilter = SearchFilter.SONGS,
    val isLoading: Boolean = false,
    val suggestions: List<String> = emptyList(),
    val resolvingLinkMessage: String? = null,
    val result: SearchResult = SearchResult(),
    val error: String? = null
)

data class LibraryUiState(
    val selectedTab: LibraryTab = LibraryTab.DOWNLOADS,
    val isLoading: Boolean = false,
    val likedSongs: List<Track> = emptyList(),
    val playlists: List<CardItem> = emptyList(),
    val albums: List<CardItem> = emptyList(),
    val artists: List<CardItem> = emptyList(),
    val history: List<Track> = emptyList(),
    val error: String? = null
)

data class LyricsUiState(
    val trackId: String? = null,
    val isLoading: Boolean = false,
    val data: LyricsData? = null,
    val error: String? = null
)

data class TrackWatchUiState(
    val trackId: String? = null,
    val rating: SongRating = SongRating.INDIFFERENT,
    val likeCountText: String? = null,
    val commentCountText: String? = null,
    val commentsContinuation: String? = null,
    val comments: List<SongComment> = emptyList(),
    val commentsLoading: Boolean = false,
    val commentsLoaded: Boolean = false,
    val commentsError: String? = null
)

sealed interface DetailContent {
    data class Collection(val page: CollectionPage) : DetailContent
    data class Artist(val page: ArtistPage) : DetailContent
    data class Explore(val page: ExplorePage) : DetailContent
}

data class DetailUiState(
    val target: BrowseTarget,
    val isLoading: Boolean = true,
    val content: DetailContent? = null,
    val error: String? = null
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    val settingsStore = SettingsStore(application)
    val authStore = AuthStore(application)
    val downloadManager = DownloadManager(application)
    val player = PlayerController(application, settingsStore, authStore, downloadManager)

    val settings: StateFlow<AppSettings> = settingsStore.settings
    val session: StateFlow<GoogleSession?> = authStore.session
    val downloads: StateFlow<List<DownloadedTrack>> = downloadManager.downloads
    val downloadProgress: StateFlow<Map<String, Float>> = downloadManager.activeProgress
    val playerState: StateFlow<PlayerUiState> = player.uiState

    private val _selectedTab = MutableStateFlow(
        when (settingsStore.settings.value.startPage) {
            StartPage.HOME -> MainTab.HOME
            StartPage.SEARCH -> MainTab.SEARCH
            StartPage.LIBRARY -> MainTab.LIBRARY
        }
    )
    val selectedTab: StateFlow<MainTab> = _selectedTab.asStateFlow()

    private val _nowPlayingExpanded = MutableStateFlow(false)
    val nowPlayingExpanded: StateFlow<Boolean> = _nowPlayingExpanded.asStateFlow()

    private val _queueSheetOpen = MutableStateFlow(false)
    val queueSheetOpen: StateFlow<Boolean> = _queueSheetOpen.asStateFlow()

    private val _showAccountSheet = MutableStateFlow(false)
    val showAccountSheet: StateFlow<Boolean> = _showAccountSheet.asStateFlow()

    private val _showSettings = MutableStateFlow(false)
    val showSettings: StateFlow<Boolean> = _showSettings.asStateFlow()

    private val _settingsInitialCategory = MutableStateFlow<SettingsCategory?>(null)
    val settingsInitialCategory: StateFlow<SettingsCategory?> = _settingsInitialCategory.asStateFlow()

    private val _showLoginDialog = MutableStateFlow(false)
    val showLoginDialog: StateFlow<Boolean> = _showLoginDialog.asStateFlow()

    private val _showCookieLoginDialog = MutableStateFlow(false)
    val showCookieLoginDialog: StateFlow<Boolean> = _showCookieLoginDialog.asStateFlow()

    private val _signInPromptMessage = MutableStateFlow<String?>(null)
    val signInPromptMessage: StateFlow<String?> = _signInPromptMessage.asStateFlow()

    private val _showAddToPlaylistSheet = MutableStateFlow(false)
    val showAddToPlaylistSheet: StateFlow<Boolean> = _showAddToPlaylistSheet.asStateFlow()

    private val _playlistSaveStatus = MutableStateFlow<String?>(null)
    val playlistSaveStatus: StateFlow<String?> = _playlistSaveStatus.asStateFlow()

    private val _showPlaylistImport = MutableStateFlow(false)
    val showPlaylistImport: StateFlow<Boolean> = _showPlaylistImport.asStateFlow()

    val spotifyAuthManager = SpotifyAuthManager(
        tokenStore = KeystoreSpotifyTokenStore(application),
        defaultClientId = BuildConfig.SPOTIFY_CLIENT_ID,
        redirectUri = BuildConfig.SPOTIFY_REDIRECT_URI
    )
    private val spotifyPlaylistService = SpotifyPlaylistService(spotifyAuthManager)
    private val ytmSearchAdapter = InnerTubeSearchAdapter(sessionProvider = { authStore.session.value })
    private val ytmPlaylistWriter = InnerTubePlaylistWriter(sessionProvider = { authStore.session.value })
    private val importProgressManager = ImportProgressManager(FileImportStateStorage(application))
    val playlistImportManager = PlaylistImportManager(
        scope = viewModelScope,
        authManager = spotifyAuthManager,
        playlistService = spotifyPlaylistService,
        matchingEngine = TrackMatchingEngine(ytmSearchAdapter),
        searchAdapter = ytmSearchAdapter,
        playlistWriter = ytmPlaylistWriter,
        progressManager = importProgressManager,
        onLibraryRefreshNeeded = {
            loadLibraryTab(LibraryTab.PLAYLISTS, force = true)
        }
    )

    private val _loginVerifying = MutableStateFlow(false)
    val loginVerifying: StateFlow<Boolean> = _loginVerifying.asStateFlow()

    private val _loginError = MutableStateFlow<String?>(null)
    val loginError: StateFlow<String?> = _loginError.asStateFlow()

    private val _homeState = MutableStateFlow(HomeUiState())
    val homeState: StateFlow<HomeUiState> = _homeState.asStateFlow()

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    private val _exploreShelves = MutableStateFlow<List<Shelf>>(emptyList())
    val exploreShelves: StateFlow<List<Shelf>> = _exploreShelves.asStateFlow()

    private val _libraryState = MutableStateFlow(
        LibraryUiState(
            selectedTab = if (authStore.session.value != null) LibraryTab.PLAYLISTS else LibraryTab.DOWNLOADS
        )
    )
    val libraryState: StateFlow<LibraryUiState> = _libraryState.asStateFlow()

    private val _lyricsState = MutableStateFlow(LyricsUiState())
    val lyricsState: StateFlow<LyricsUiState> = _lyricsState.asStateFlow()

    private val _trackWatchState = MutableStateFlow(TrackWatchUiState())
    val trackWatchState: StateFlow<TrackWatchUiState> = _trackWatchState.asStateFlow()

    private val _detailStack = MutableStateFlow<List<DetailUiState>>(emptyList())
    val detailStack: StateFlow<List<DetailUiState>> = _detailStack.asStateFlow()

    private val _navDirection = MutableStateFlow(NavDirection.TAB)
    val navDirection: StateFlow<NavDirection> = _navDirection.asStateFlow()

    private val _dynamicPalette = MutableStateFlow<DynamicPalette?>(null)
    val dynamicPalette: StateFlow<DynamicPalette?> = _dynamicPalette.asStateFlow()

    private val paletteCache = object : LinkedHashMap<String, DynamicPalette>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DynamicPalette>?): Boolean = size > 12
    }

    private var lyricsJob: Job? = null
    private var watchInfoJob: Job? = null
    private var commentsJob: Job? = null
    private var suggestionsJob: Job? = null
    private var exploreLoaded = false

    init {
        InnerTubeClient.restrictedModeEnabled = settingsStore.settings.value.restrictedMode
        InnerTubeClient.onCookieRotated = { updatedCookie ->
            authStore.updateCookie(updatedCookie)
        }
        loadHome(params = null)
        loadExploreShelvesIfNeeded()
        if (_selectedTab.value == MainTab.LIBRARY && _libraryState.value.selectedTab != LibraryTab.DOWNLOADS) {
            loadLibraryTab(_libraryState.value.selectedTab)
        }
        if (settingsStore.settings.value.downloadLikedSongs && authStore.session.value != null) {
            syncLikedDownloads()
        }

        viewModelScope.launch {
            SpotifyOAuthCallbackBus.callbacks.collect { uri ->
                _showPlaylistImport.value = true
                playlistImportManager.handleSpotifyCallback(uri)
            }
        }

        viewModelScope.launch {
            playerState
                .map { it.currentTrack }
                .distinctUntilChanged { a, b -> a?.id == b?.id }
                .collect { track ->
                    if (track != null) {
                        loadLyricsFor(track)
                        loadWatchInfoFor(track)
                    } else {
                        _lyricsState.value = LyricsUiState()
                        _trackWatchState.value = TrackWatchUiState()
                    }
                }
        }

        viewModelScope.launch {
            val detailThumbFlow = _detailStack.map { stack ->
                when (val c = stack.lastOrNull()?.content) {
                    is DetailContent.Collection -> c.page.thumbnailUrl
                    is DetailContent.Artist -> c.page.thumbnailUrl
                    else -> null
                }
            }
            val trackThumbFlow = playerState.map { it.currentTrack?.thumbnailUrl }
            combine(trackThumbFlow, detailThumbFlow, _nowPlayingExpanded) { trackUrl, detailUrl, expanded ->
                if (!expanded) detailUrl ?: trackUrl else trackUrl
            }
                .distinctUntilChanged()
                .collect { url ->
                    if (url.isNullOrBlank()) {
                        _dynamicPalette.value = null
                    } else {
                        val cached = paletteCache[url]
                        if (cached != null) {
                            _dynamicPalette.value = cached
                        } else {
                            val loaded = ArtworkPalette.loadArtworkPalette(getApplication(), url)
                            if (loaded != null) paletteCache[url] = loaded
                            _dynamicPalette.value = loaded
                        }
                    }
                }
        }
    }

    fun selectTab(tab: MainTab) {
        _navDirection.value = NavDirection.TAB
        _selectedTab.value = tab
        _detailStack.value = emptyList()
        if (tab == MainTab.SEARCH) {
            loadExploreShelvesIfNeeded()
        } else if (tab == MainTab.LIBRARY && _libraryState.value.selectedTab != LibraryTab.DOWNLOADS) {
            loadLibraryTab(_libraryState.value.selectedTab)
        }
    }

    fun setNowPlayingExpanded(expanded: Boolean) {
        _nowPlayingExpanded.value = expanded
    }

    fun setQueueSheetOpen(open: Boolean) {
        _queueSheetOpen.value = open
    }

    fun openAccountSheet() {
        _showAccountSheet.value = true
    }

    fun closeAccountSheet() {
        _showAccountSheet.value = false
    }

    fun openSettings(category: SettingsCategory? = null) {
        _showAccountSheet.value = false
        _settingsInitialCategory.value = category
        _showSettings.value = true
    }

    fun closeSettings() {
        _showSettings.value = false
    }

    fun openPlaylistImport() {
        _showAccountSheet.value = false
        _showSettings.value = false
        _showPlaylistImport.value = true
    }

    fun closePlaylistImport() {
        _showPlaylistImport.value = false
    }

    fun openHistoryShortcut() {
        _navDirection.value = NavDirection.TAB
        _showAccountSheet.value = false
        _showSettings.value = false
        _nowPlayingExpanded.value = false
        _detailStack.value = emptyList()
        _selectedTab.value = MainTab.LIBRARY
        selectLibraryTab(LibraryTab.HISTORY)
    }

    fun openDownloadsShortcut() {
        _navDirection.value = NavDirection.TAB
        _showAccountSheet.value = false
        _showSettings.value = false
        _nowPlayingExpanded.value = false
        _detailStack.value = emptyList()
        _selectedTab.value = MainTab.LIBRARY
        selectLibraryTab(LibraryTab.DOWNLOADS)
    }

    fun openLoginDialog() {
        _loginError.value = null
        _showLoginDialog.value = true
    }

    fun closeLoginDialog() {
        _showLoginDialog.value = false
        _loginVerifying.value = false
        _loginError.value = null
    }

    fun openCookieLoginDialog() {
        _loginError.value = null
        _showCookieLoginDialog.value = true
    }

    fun closeCookieLoginDialog() {
        _showCookieLoginDialog.value = false
        _loginVerifying.value = false
        _loginError.value = null
    }

    fun completeLoginWithCookie(cookie: String) {
        if (_loginVerifying.value) return
        _loginVerifying.value = true
        _loginError.value = null
        viewModelScope.launch {
            runCatching { InnerTubeClient.verifySession(cookie) }
                .onSuccess { newSession ->
                    authStore.save(newSession)
                    _loginVerifying.value = false
                    _showLoginDialog.value = false
                    _showCookieLoginDialog.value = false
                    loadHome(params = null)
                    exploreLoaded = false
                    loadExploreShelvesIfNeeded()
                    if (_libraryState.value.selectedTab == LibraryTab.DOWNLOADS) {
                        _libraryState.update { it.copy(selectedTab = LibraryTab.PLAYLISTS) }
                    }
                    loadLibraryTab(_libraryState.value.selectedTab, force = true)
                    if (settingsStore.settings.value.downloadLikedSongs) {
                        syncLikedDownloads()
                    }
                }
                .onFailure { err ->
                    _loginVerifying.value = false
                    _loginError.value = err.message ?: "Sign-in verification failed"
                }
        }
    }

    fun signOut() {
        authStore.clear()
        CookieManager.getInstance().removeAllCookies(null)
        CookieManager.getInstance().flush()
        _libraryState.update {
            it.copy(
                likedSongs = emptyList(),
                playlists = emptyList(),
                albums = emptyList(),
                artists = emptyList(),
                history = emptyList(),
                error = null
            )
        }
        loadHome(params = null)
    }

    fun loadHome(params: String? = null) {
        viewModelScope.launch {
            _homeState.update { it.copy(isLoading = true, error = null) }
            runCatching { InnerTubeClient.fetchHome(params = params, session = authStore.session.value) }
                .onSuccess { page ->
                    _homeState.value = HomeUiState(
                        isLoading = false,
                        chips = page.chips,
                        shelves = page.shelves,
                        continuation = page.continuation
                    )
                }
                .onFailure { err ->
                    _homeState.update {
                        it.copy(
                            isLoading = false,
                            error = err.message ?: "Failed to load Home feed"
                        )
                    }
                }
        }
    }

    fun loadMoreHome() {
        val cont = _homeState.value.continuation ?: return
        if (_homeState.value.isLoadingMore) return
        viewModelScope.launch {
            _homeState.update { it.copy(isLoadingMore = true) }
            runCatching { InnerTubeClient.fetchHome(continuation = cont, session = authStore.session.value) }
                .onSuccess { page ->
                    _homeState.update {
                        it.copy(
                            isLoadingMore = false,
                            shelves = it.shelves + page.shelves,
                            continuation = page.continuation
                        )
                    }
                }
                .onFailure {
                    _homeState.update { it.copy(isLoadingMore = false) }
                }
        }
    }

    private fun loadExploreShelvesIfNeeded() {
        if (exploreLoaded) return
        exploreLoaded = true
        viewModelScope.launch {
            runCatching {
                InnerTubeClient.fetchExplorePage(
                    browseId = "FEmusic_explore",
                    title = "Explore",
                    params = null,
                    session = authStore.session.value
                )
            }.onSuccess { page ->
                _exploreShelves.value = page.shelves
            }.onFailure {
                exploreLoaded = false
            }
        }
    }

    fun updateSearchQuery(query: String) {
        val textChanged = query != _searchState.value.query
        suggestionsJob?.cancel()
        if (query.isBlank()) {
            _searchState.update {
                it.copy(
                    query = query,
                    suggestions = emptyList(),
                    resolvingLinkMessage = null,
                    result = SearchResult(),
                    error = null
                )
            }
            return
        }
        val trimmed = query.trim()
        val isUrl = ExternalLinkResolver.parseUrl(trimmed) != null
        _searchState.update {
            it.copy(
                query = query,
                suggestions = if (isUrl) emptyList() else it.suggestions,
                resolvingLinkMessage = null,
                result = if (textChanged) SearchResult() else it.result,
                error = if (textChanged) null else it.error
            )
        }
        if (isUrl || trimmed.length < 2) return
        suggestionsJob = viewModelScope.launch {
            delay(220L)
            val list = runCatching {
                InnerTubeClient.fetchSearchSuggestions(trimmed, authStore.session.value)
            }.getOrDefault(emptyList())
            if (_searchState.value.query.trim() == trimmed) {
                _searchState.update { it.copy(suggestions = list) }
            }
        }
    }

    fun selectSearchFilter(filter: SearchFilter) {
        val q = _searchState.value.query.trim()
        _searchState.update { it.copy(filter = filter) }
        if (q.isNotEmpty()) {
            submitSearch(q)
        }
    }

    fun submitSearch(queryOverride: String? = null) {
        val q = (queryOverride ?: _searchState.value.query).trim()
        if (q.isEmpty()) return
        suggestionsJob?.cancel()

        val parsedLink = ExternalLinkResolver.parseUrl(q)
        if (parsedLink != null) {
            if (parsedLink is ParsedMusicLink.SpotifyPlaylist) {
                _searchState.update {
                    it.copy(
                        query = q,
                        isLoading = false,
                        suggestions = emptyList(),
                        resolvingLinkMessage = null,
                        error = null
                    )
                }
                _showPlaylistImport.value = true
                playlistImportManager.importSpotifyPlaylistUrl(parsedLink.originalUrl)
                return
            }
            _searchState.update {
                it.copy(
                    query = q,
                    isLoading = true,
                    suggestions = emptyList(),
                    resolvingLinkMessage = "Resolving music link...",
                    error = null
                )
            }
            viewModelScope.launch {
                val resolved = runCatching {
                    ExternalLinkResolver.resolve(parsedLink, authStore.session.value)
                }
                resolved.onSuccess { outcome ->
                    when (outcome) {
                        is ResolvedExternalLink.PlayTrack -> {
                            _searchState.update { it.copy(isLoading = false, resolvingLinkMessage = null) }
                            playSingleWithRadio(outcome.track)
                        }
                        is ResolvedExternalLink.OpenAlbum -> {
                            _searchState.update { it.copy(isLoading = false, resolvingLinkMessage = null) }
                            openTarget(BrowseTarget.Album(outcome.browseId))
                        }
                        is ResolvedExternalLink.OpenPlaylist -> {
                            _searchState.update { it.copy(isLoading = false, resolvingLinkMessage = null) }
                            openTarget(BrowseTarget.Playlist(outcome.playlistId))
                        }
                        is ResolvedExternalLink.ImportSpotifyPlaylist -> {
                            _searchState.update { it.copy(isLoading = false, resolvingLinkMessage = null) }
                            _showPlaylistImport.value = true
                            playlistImportManager.importSpotifyPlaylistUrl(outcome.url)
                        }
                        is ResolvedExternalLink.FallbackSearch -> {
                            _searchState.update { it.copy(resolvingLinkMessage = null) }
                            executePlainSearch(outcome.query)
                        }
                        is ResolvedExternalLink.Message -> {
                            _searchState.update {
                                it.copy(isLoading = false, resolvingLinkMessage = null, error = outcome.text)
                            }
                        }
                    }
                }.onFailure { err ->
                    _searchState.update {
                        it.copy(
                            isLoading = false,
                            resolvingLinkMessage = null,
                            error = err.message ?: "Failed to resolve music link"
                        )
                    }
                }
            }
            return
        }

        executePlainSearch(q)
    }

    private fun executePlainSearch(q: String) {
        _searchState.update {
            it.copy(
                query = q,
                isLoading = true,
                suggestions = emptyList(),
                resolvingLinkMessage = null,
                error = null
            )
        }
        settingsStore.addRecentSearch(q)
        val filter = _searchState.value.filter
        viewModelScope.launch {
            runCatching { InnerTubeClient.search(q, filter, session = authStore.session.value) }
                .onSuccess { res ->
                    _searchState.update {
                        it.copy(isLoading = false, result = res, error = null)
                    }
                }
                .onFailure { err ->
                    _searchState.update {
                        it.copy(isLoading = false, error = err.message ?: "Search failed")
                    }
                }
        }
    }

    fun selectLibraryTab(tab: LibraryTab) {
        _libraryState.update { it.copy(selectedTab = tab, error = null) }
        if (tab != LibraryTab.DOWNLOADS) {
            loadLibraryTab(tab)
        }
    }

    fun refreshCurrentLibraryTab() {
        val tab = _libraryState.value.selectedTab
        if (tab != LibraryTab.DOWNLOADS) {
            loadLibraryTab(tab, force = true)
        }
    }

    private fun loadLibraryTab(tab: LibraryTab, force: Boolean = false) {
        val activeSession = authStore.session.value ?: return
        val cur = _libraryState.value
        val alreadyLoaded = when (tab) {
            LibraryTab.DOWNLOADS -> true
            LibraryTab.SONGS -> cur.likedSongs.isNotEmpty()
            LibraryTab.PLAYLISTS -> cur.playlists.isNotEmpty()
            LibraryTab.ALBUMS -> cur.albums.isNotEmpty()
            LibraryTab.ARTISTS -> cur.artists.isNotEmpty()
            LibraryTab.HISTORY -> cur.history.isNotEmpty()
        }
        if (alreadyLoaded && !force) return

        viewModelScope.launch {
            _libraryState.update { it.copy(isLoading = true, error = null) }
            runCatching {
                when (tab) {
                    LibraryTab.DOWNLOADS -> Unit
                    LibraryTab.SONGS -> {
                        val songs = InnerTubeClient.fetchLikedSongs(activeSession)
                        _libraryState.update { it.copy(isLoading = false, likedSongs = songs) }
                        if (settingsStore.settings.value.downloadLikedSongs) {
                            enqueueLikedDownloads(songs)
                        }
                    }
                    LibraryTab.PLAYLISTS -> {
                        val lists = InnerTubeClient.fetchSavedPlaylists(activeSession)
                        _libraryState.update { it.copy(isLoading = false, playlists = lists) }
                    }
                    LibraryTab.ALBUMS -> {
                        val albs = InnerTubeClient.fetchSavedAlbums(activeSession)
                        _libraryState.update { it.copy(isLoading = false, albums = albs) }
                    }
                    LibraryTab.ARTISTS -> {
                        val arts = InnerTubeClient.fetchSubscribedArtists(activeSession)
                        _libraryState.update { it.copy(isLoading = false, artists = arts) }
                    }
                    LibraryTab.HISTORY -> {
                        val hist = InnerTubeClient.fetchHistory(activeSession)
                        _libraryState.update { it.copy(isLoading = false, history = hist) }
                    }
                }
            }.onFailure { err ->
                _libraryState.update {
                    it.copy(isLoading = false, error = err.message ?: "Failed to load library")
                }
            }
        }
    }

    private fun syncLikedDownloads() {
        val activeSession = authStore.session.value ?: return
        viewModelScope.launch {
            runCatching { InnerTubeClient.fetchLikedSongs(activeSession) }
                .onSuccess { songs ->
                    _libraryState.update { it.copy(likedSongs = songs) }
                    enqueueLikedDownloads(songs)
                }
        }
    }

    private fun enqueueLikedDownloads(songs: List<Track>) {
        val s = settingsStore.settings.value
        val folder = if (s.downloadsSeparateFolders) "Liked Music" else null
        songs.filterNot { downloadManager.isDownloaded(it.id) }.take(25).forEach { track ->
            downloadManager.downloadTrack(
                track = track,
                format = s.downloadFormat,
                saveToPublicMusic = s.saveToPublicMusic,
                lyricsMode = s.downloadLyricsMode,
                subfolderName = folder
            )
        }
    }

    fun loadLyricsFor(track: Track, immediate: Boolean = false) {
        val s = settingsStore.settings.value
        lyricsJob?.cancel()
        _lyricsState.value = LyricsUiState(trackId = track.id, isLoading = true)
        lyricsJob = viewModelScope.launch {
            if (!immediate) {
                delay(350L)
            }
            runCatching {
                LyricsClient.fetchLyrics(
                    track = track,
                    source = s.lyricsSource,
                    wantRomanization = s.lyricsShowRomanization,
                    wantTranslation = s.lyricsShowTranslation,
                    targetLang = s.lyricsTranslationLang
                )
            }.onSuccess { data ->
                if (playerState.value.currentTrack?.id == track.id) {
                    _lyricsState.value = LyricsUiState(
                        trackId = track.id,
                        isLoading = false,
                        data = data
                    )
                }
            }.onFailure { err ->
                if (playerState.value.currentTrack?.id == track.id) {
                    _lyricsState.value = LyricsUiState(
                        trackId = track.id,
                        isLoading = false,
                        error = err.message ?: "Failed to fetch lyrics"
                    )
                }
            }
        }
    }

    fun changeLyricsSource(source: LyricsSource) {
        settingsStore.setLyricsSource(source)
        playerState.value.currentTrack?.let { loadLyricsFor(it) }
    }

    fun changeLyricsShowTranslation(on: Boolean) {
        settingsStore.setLyricsShowTranslation(on)
        playerState.value.currentTrack?.let { loadLyricsFor(it) }
    }

    fun changeLyricsTranslationLang(lang: String) {
        settingsStore.setLyricsTranslationLang(lang)
        if (settingsStore.settings.value.lyricsShowTranslation) {
            playerState.value.currentTrack?.let { loadLyricsFor(it) }
        }
    }

    fun changeLyricsShowRomanization(on: Boolean) {
        settingsStore.setLyricsShowRomanization(on)
        playerState.value.currentTrack?.let { loadLyricsFor(it) }
    }

    fun changeRestrictedMode(on: Boolean) {
        settingsStore.setRestrictedMode(on)
        InnerTubeClient.restrictedModeEnabled = on
        loadHome(params = null)
    }

    fun changeDownloadLikedSongs(on: Boolean) {
        settingsStore.setDownloadLikedSongs(on)
        if (on && authStore.session.value != null) {
            syncLikedDownloads()
        }
    }

    fun clearLyricsCache() {
        LyricsClient.clearCache()
    }

    private fun loadWatchInfoFor(track: Track) {
        watchInfoJob?.cancel()
        commentsJob?.cancel()
        _trackWatchState.value = TrackWatchUiState(trackId = track.id)
        watchInfoJob = viewModelScope.launch {
            runCatching {
                InnerTubeClient.fetchTrackWatchInfo(track.id, authStore.session.value)
            }.onSuccess { info ->
                if (playerState.value.currentTrack?.id == track.id) {
                    _trackWatchState.update { cur ->
                        cur.copy(
                            rating = info.rating,
                            likeCountText = info.likeCountText,
                            commentCountText = info.commentCountText,
                            commentsContinuation = info.commentsContinuation
                        )
                    }
                }
            }
        }
    }

    fun toggleLikeCurrent() {
        val activeSession = authStore.session.value
        if (activeSession == null) {
            _signInPromptMessage.value = "Sign in with your Google account to like songs."
            return
        }
        val track = playerState.value.currentTrack ?: return
        val cur = _trackWatchState.value
        val next = if (cur.rating == SongRating.LIKE) SongRating.INDIFFERENT else SongRating.LIKE
        _trackWatchState.update { it.copy(rating = next) }
        viewModelScope.launch {
            runCatching { InnerTubeClient.rateTrack(track.id, next, activeSession) }
        }
    }

    fun toggleDislikeCurrent() {
        val activeSession = authStore.session.value
        if (activeSession == null) {
            _signInPromptMessage.value = "Sign in with your Google account to dislike songs."
            return
        }
        val track = playerState.value.currentTrack ?: return
        val cur = _trackWatchState.value
        val next = if (cur.rating == SongRating.DISLIKE) SongRating.INDIFFERENT else SongRating.DISLIKE
        _trackWatchState.update { it.copy(rating = next) }
        viewModelScope.launch {
            runCatching { InnerTubeClient.rateTrack(track.id, next, activeSession) }
        }
    }

    fun dismissSignInPrompt() {
        _signInPromptMessage.value = null
    }

    fun openAddToPlaylist() {
        val activeSession = authStore.session.value
        if (activeSession == null) {
            _signInPromptMessage.value = "Sign in with your Google account to add songs to playlists."
            return
        }
        _playlistSaveStatus.value = null
        _showAddToPlaylistSheet.value = true
        if (_libraryState.value.playlists.isEmpty()) {
            loadLibraryTab(LibraryTab.PLAYLISTS, force = true)
        }
    }

    fun closeAddToPlaylist() {
        _showAddToPlaylistSheet.value = false
        _playlistSaveStatus.value = null
    }

    fun addCurrentTrackToPlaylist(playlistId: String, playlistTitle: String) {
        val activeSession = authStore.session.value ?: return
        val track = playerState.value.currentTrack ?: return
        viewModelScope.launch {
            _playlistSaveStatus.value = "Saving to $playlistTitle..."
            runCatching {
                InnerTubeClient.addVideoToPlaylist(playlistId, track.id, activeSession)
            }.onSuccess {
                _playlistSaveStatus.value = "Saved to $playlistTitle"
            }.onFailure { err ->
                _playlistSaveStatus.value = err.message ?: "Failed to save to playlist"
            }
        }
    }

    fun loadCommentsForCurrent(force: Boolean = false) {
        val track = playerState.value.currentTrack ?: return
        val cur = _trackWatchState.value
        if (cur.commentsLoading || (cur.commentsLoaded && !force)) return
        commentsJob?.cancel()
        commentsJob = viewModelScope.launch {
            _trackWatchState.update { it.copy(commentsLoading = true, commentsError = null) }
            runCatching {
                val cont = cur.commentsContinuation
                    ?: InnerTubeClient.fetchTrackWatchInfo(track.id, authStore.session.value).commentsContinuation
                if (cont.isNullOrBlank()) {
                    emptyList()
                } else {
                    InnerTubeClient.fetchComments(cont, authStore.session.value)
                }
            }.onSuccess { list ->
                if (playerState.value.currentTrack?.id == track.id) {
                    _trackWatchState.update {
                        it.copy(
                            comments = list,
                            commentsLoading = false,
                            commentsLoaded = true,
                            commentsError = null
                        )
                    }
                }
            }.onFailure { err ->
                if (playerState.value.currentTrack?.id == track.id) {
                    _trackWatchState.update {
                        it.copy(
                            commentsLoading = false,
                            commentsError = err.message ?: "Unable to load comments"
                        )
                    }
                }
            }
        }
    }

    fun downloadTrack(track: Track, subfolderName: String? = null) {
        val s = settingsStore.settings.value
        val resolvedSubfolder = if (s.downloadsSeparateFolders) subfolderName else null
        downloadManager.downloadTrack(
            track = track,
            format = s.downloadFormat,
            saveToPublicMusic = s.saveToPublicMusic,
            lyricsMode = s.downloadLyricsMode,
            subfolderName = resolvedSubfolder
        )
    }

    fun deleteDownload(videoId: String) {
        viewModelScope.launch {
            downloadManager.deleteDownload(videoId)
        }
    }

    fun clearAllDownloads() {
        viewModelScope.launch {
            downloadManager.deleteAllDownloads()
        }
    }

    fun openTarget(target: BrowseTarget) {
        if (target is BrowseTarget.Song) {
            player.playTracks(listOf(target.track), startIndex = 0, autoRadio = true)
            return
        }
        _navDirection.value = NavDirection.PUSH
        val entry = DetailUiState(target = target, isLoading = true)
        _detailStack.update { it + entry }
        val stackIndex = _detailStack.value.lastIndex
        loadDetailAt(stackIndex, target)
    }

    fun retryTopDetail() {
        val top = _detailStack.value.lastOrNull() ?: return
        val idx = _detailStack.value.lastIndex
        _detailStack.update { stack ->
            stack.mapIndexed { i, item ->
                if (i == idx) item.copy(isLoading = true, error = null) else item
            }
        }
        loadDetailAt(idx, top.target)
    }

    fun popDetail(): Boolean {
        if (_detailStack.value.isEmpty()) return false
        _navDirection.value = NavDirection.POP
        _detailStack.update { it.dropLast(1) }
        return true
    }

    private fun loadDetailAt(stackIndex: Int, target: BrowseTarget) {
        val activeSession = authStore.session.value
        viewModelScope.launch {
            val loaded = runCatching {
                when (target) {
                    is BrowseTarget.Album -> DetailContent.Collection(InnerTubeClient.fetchAlbum(target.browseId, activeSession))
                    is BrowseTarget.Playlist -> DetailContent.Collection(InnerTubeClient.fetchPlaylist(target.playlistId, activeSession))
                    is BrowseTarget.Artist -> DetailContent.Artist(InnerTubeClient.fetchArtist(target.channelId, activeSession))
                    is BrowseTarget.Explore -> DetailContent.Explore(
                        InnerTubeClient.fetchExplorePage(target.browseId, target.title, target.params, activeSession)
                    )
                    is BrowseTarget.Song -> error("Song has no detail page")
                }
            }
            _detailStack.update { stack ->
                if (stackIndex !in stack.indices) return@update stack
                stack.mapIndexed { i, item ->
                    if (i != stackIndex) {
                        item
                    } else {
                        loaded.fold(
                            onSuccess = { item.copy(isLoading = false, content = it, error = null) },
                            onFailure = { item.copy(isLoading = false, error = it.message ?: "Failed to load page") }
                        )
                    }
                }
            }
        }
    }

    fun playSingleWithRadio(track: Track) {
        player.playTracks(listOf(track), startIndex = 0, autoRadio = true)
    }

    fun playList(tracks: List<Track>, startIndex: Int = 0, shuffle: Boolean = false) {
        if (tracks.isEmpty()) return
        val ordered = if (shuffle) tracks.shuffled() else tracks
        player.playTracks(ordered, startIndex = if (shuffle) 0 else startIndex, autoRadio = false)
    }

    override fun onCleared() {
        player.release()
        super.onCleared()
    }
}
