package com.ytmandroid.app.ui

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.LibraryMusic
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.ytmandroid.app.data.auth.GoogleSession
import com.ytmandroid.app.data.model.BrowseTarget
import com.ytmandroid.app.data.model.DownloadedTrack
import com.ytmandroid.app.data.model.Shelf
import com.ytmandroid.app.data.settings.AppSettings
import com.ytmandroid.app.data.settings.GlassIntensity
import com.ytmandroid.app.playback.PlayerUiState
import com.ytmandroid.app.ui.components.AnimatedGlassBackdrop
import com.ytmandroid.app.ui.components.CompactDockMiniPlayer
import com.ytmandroid.app.ui.components.GlassSurface
import com.ytmandroid.app.ui.components.LocalHazeState
import com.ytmandroid.app.ui.components.MiniPlayerBar
import com.ytmandroid.app.ui.screens.AccountSheet
import com.ytmandroid.app.ui.screens.CookieLoginDialog
import com.ytmandroid.app.ui.screens.DetailScreen
import com.ytmandroid.app.ui.screens.DetailTopGlassOverlay
import com.ytmandroid.app.ui.screens.GoogleLoginDialog
import com.ytmandroid.app.ui.screens.HomeScreen
import com.ytmandroid.app.ui.screens.HomeTopGlassOverlay
import com.ytmandroid.app.ui.screens.LibraryScreen
import com.ytmandroid.app.ui.screens.NowPlayingScreen
import com.ytmandroid.app.ui.screens.PlaylistImportScreen
import com.ytmandroid.app.ui.screens.QueueScreen
import com.ytmandroid.app.ui.screens.SearchScreen
import com.ytmandroid.app.ui.screens.SettingsCategory
import com.ytmandroid.app.ui.screens.SettingsScreen
import com.ytmandroid.app.ui.theme.LocalGlassTokens
import com.ytmandroid.app.ui.theme.YtmMobileTheme
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.haze

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun YtmMobileApp(viewModel: MainViewModel = viewModel()) {
    val selectedTab by viewModel.selectedTab.collectAsState()
    val nowPlayingExpanded by viewModel.nowPlayingExpanded.collectAsState()
    val queueSheetOpen by viewModel.queueSheetOpen.collectAsState()
    val showAccountSheet by viewModel.showAccountSheet.collectAsState()
    val showSettings by viewModel.showSettings.collectAsState()
    val settingsInitialCategory by viewModel.settingsInitialCategory.collectAsState()
    val showLoginDialog by viewModel.showLoginDialog.collectAsState()
    val showCookieLoginDialog by viewModel.showCookieLoginDialog.collectAsState()
    val signInPromptMessage by viewModel.signInPromptMessage.collectAsState()
    val showAddToPlaylistSheet by viewModel.showAddToPlaylistSheet.collectAsState()
    val playlistSaveStatus by viewModel.playlistSaveStatus.collectAsState()
    val showPlaylistImport by viewModel.showPlaylistImport.collectAsState()
    val loginVerifying by viewModel.loginVerifying.collectAsState()
    val loginError by viewModel.loginError.collectAsState()

    val settings by viewModel.settings.collectAsState()
    val session by viewModel.session.collectAsState()
    val downloads by viewModel.downloads.collectAsState()
    val downloadProgress by viewModel.downloadProgress.collectAsState()
    val dynamicPalette by viewModel.dynamicPalette.collectAsState()

    val homeState by viewModel.homeState.collectAsState()
    val searchState by viewModel.searchState.collectAsState()
    val exploreShelves by viewModel.exploreShelves.collectAsState()
    val libraryState by viewModel.libraryState.collectAsState()
    val lyricsState by viewModel.lyricsState.collectAsState()
    val trackWatchState by viewModel.trackWatchState.collectAsState()
    val detailStack by viewModel.detailStack.collectAsState()
    val navDirection by viewModel.navDirection.collectAsState()
    val playerState by viewModel.playerState.collectAsState()

    val view = LocalView.current
    val keepScreenOn = settings.keepScreenOn && playerState.isPlaying
    DisposableEffect(view, keepScreenOn) {
        view.keepScreenOn = keepScreenOn
        onDispose { view.keepScreenOn = false }
    }

    val isLightTheme = settings.themeId.isLight
    SideEffect {
        val window = (view.context as? Activity)?.window
        if (window != null) {
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = isLightTheme
            controller.isAppearanceLightNavigationBars = isLightTheme
        }
    }

    YtmMobileTheme(
        themeId = settings.themeId,
        dynamicPalette = dynamicPalette,
        accentFollowsArtwork = settings.accentFollowsArtwork,
        glassIntensity = settings.glassIntensity,
        glassStyle = settings.glassStyle,
        animatedBackground = settings.animatedBackground,
        pillOpacity = settings.pillOpacity,
        shareYoutubeLinks = settings.shareYoutubeLinks
    ) {
        val tokens = LocalGlassTokens.current
        val navContainerColor = when (tokens.intensity) {
            GlassIntensity.OFF -> MaterialTheme.colorScheme.surface
            GlassIntensity.SUBTLE -> MaterialTheme.colorScheme.surface.copy(alpha = 0.86f)
            GlassIntensity.FULL -> MaterialTheme.colorScheme.surface.copy(alpha = if (tokens.isLight) 0.74f else 0.56f)
        }
        val accent = MaterialTheme.colorScheme.primary
        val mainHazeState = remember { HazeState() }
        val detailArtworkUrl = if (!nowPlayingExpanded) {
            when (val c = detailStack.lastOrNull()?.content) {
                is DetailContent.Collection -> c.page.thumbnailUrl
                is DetailContent.Artist -> c.page.thumbnailUrl
                else -> null
            }
        } else {
            null
        }
        val activeBackdropUrl = detailArtworkUrl ?: playerState.currentTrack?.thumbnailUrl

        BackHandler(
            enabled = showLoginDialog ||
                showCookieLoginDialog ||
                showPlaylistImport ||
                showSettings ||
                showAccountSheet ||
                queueSheetOpen ||
                nowPlayingExpanded ||
                detailStack.isNotEmpty()
        ) {
            when {
                showLoginDialog -> viewModel.closeLoginDialog()
                showCookieLoginDialog -> viewModel.closeCookieLoginDialog()
                showSettings -> viewModel.closeSettings()
                showAccountSheet -> viewModel.closeAccountSheet()
                queueSheetOpen -> viewModel.setQueueSheetOpen(false)
                nowPlayingExpanded -> viewModel.setNowPlayingExpanded(false)
                else -> viewModel.popDetail()
            }
        }

        CompositionLocalProvider(LocalHazeState provides mainHazeState) {
            Box(modifier = Modifier.fillMaxSize()) {
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val isWide = maxWidth >= 600.dp

                    if (isWide) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .haze(state = mainHazeState)
                            ) {
                                AnimatedGlassBackdrop(
                                    artworkUrl = activeBackdropUrl,
                                    strongMode = detailArtworkUrl != null,
                                    isPlaying = playerState.isPlaying || detailArtworkUrl != null
                                )
                                Row(modifier = Modifier.fillMaxSize()) {
                                    NavigationRail(
                                        containerColor = navContainerColor,
                                        contentColor = MaterialTheme.colorScheme.onSurface,
                                        modifier = Modifier
                                            .fillMaxHeight()
                                            .statusBarsPadding()
                                    ) {
                                        MainTab.entries.forEach { tab ->
                                            val isSelected = selectedTab == tab && detailStack.isEmpty()
                                            NavigationRailItem(
                                                selected = isSelected,
                                                onClick = { viewModel.selectTab(tab) },
                                                icon = { Icon(tabIcon(tab, isSelected), contentDescription = tab.label) },
                                                label = { Text(tab.label) },
                                                colors = NavigationRailItemDefaults.colors(
                                                    selectedIconColor = MaterialTheme.colorScheme.onSurface,
                                                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    indicatorColor = accent.copy(alpha = 0.22f)
                                                )
                                            )
                                        }
                                    }

                                    MainContentArea(
                                        selectedTab = selectedTab,
                                        homeState = homeState,
                                        searchState = searchState,
                                        exploreShelves = exploreShelves,
                                        libraryState = libraryState,
                                        detailStack = detailStack,
                                        navDirection = navDirection,
                                        playerState = playerState,
                                        settings = settings,
                                        session = session,
                                        downloads = downloads,
                                        downloadProgress = downloadProgress,
                                        isWide = true,
                                        viewModel = viewModel,
                                        modifier = Modifier
                                            .weight(1f)
                                            .fillMaxHeight()
                                            .statusBarsPadding()
                                    )
                                }
                            }

                            MiniPlayerBar(
                                state = playerState,
                                highResArtwork = settings.highResArtwork,
                                onExpand = { viewModel.setNowPlayingExpanded(true) },
                                onOpenQueue = { viewModel.setQueueSheetOpen(true) },
                                onTogglePlayPause = viewModel.player::togglePlayPause,
                                onSkipNext = viewModel.player::skipNext,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .navigationBarsPadding()
                                    .padding(bottom = 8.dp)
                            )
                        }
                    } else {
                        // Full-bleed scrolling layer marked as Haze source so album covers glide
                        // directly behind top Liquid Glass buttons & merged bottom dock and
                        // optically refract through AGSL + Haze in real time.
                        Box(modifier = Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .haze(state = mainHazeState)
                            ) {
                                AnimatedGlassBackdrop(
                                    artworkUrl = activeBackdropUrl,
                                    strongMode = detailArtworkUrl != null,
                                    isPlaying = playerState.isPlaying || detailArtworkUrl != null
                                )
                                MainContentArea(
                                    selectedTab = selectedTab,
                                    homeState = homeState,
                                    searchState = searchState,
                                    exploreShelves = exploreShelves,
                                    libraryState = libraryState,
                                    detailStack = detailStack,
                                    navDirection = navDirection,
                                    playerState = playerState,
                                    settings = settings,
                                    session = session,
                                    downloads = downloads,
                                    downloadProgress = downloadProgress,
                                    isWide = false,
                                    viewModel = viewModel,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            val topDetailOverlay = detailStack.lastOrNull()
                            val overlayRoute = when {
                                topDetailOverlay != null -> TopOverlayKey.Detail(detailStack.size, topDetailOverlay.target)
                                selectedTab == MainTab.HOME -> TopOverlayKey.Home
                                else -> TopOverlayKey.None
                            }
                            AnimatedContent(
                                targetState = overlayRoute,
                                transitionSpec = {
                                    val slideEase = CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f)
                                    when (navDirection) {
                                        NavDirection.PUSH -> (
                                            slideInHorizontally(tween(320, easing = slideEase)) { it / 2 } +
                                                fadeIn(tween(220))
                                            ) togetherWith (
                                            slideOutHorizontally(tween(320, easing = slideEase)) { -it / 4 } +
                                                fadeOut(tween(180))
                                            )
                                        NavDirection.POP -> (
                                            slideInHorizontally(tween(320, easing = slideEase)) { -it / 4 } +
                                                fadeIn(tween(220))
                                            ) togetherWith (
                                            slideOutHorizontally(tween(320, easing = slideEase)) { it / 2 } +
                                                fadeOut(tween(180))
                                            )
                                        NavDirection.TAB -> fadeIn(tween(220)) togetherWith fadeOut(tween(180))
                                    }
                                },
                                label = "top_overlay_transition",
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .statusBarsPadding()
                            ) { key ->
                                when (key) {
                                    is TopOverlayKey.Detail -> {
                                        val live = detailStack.getOrNull(key.depth - 1)?.takeIf { it.target == key.target }
                                        var cached by remember(key) { mutableStateOf(live) }
                                        if (live != null) cached = live
                                        val stateToRender = live ?: cached
                                        if (stateToRender != null) {
                                            DetailTopGlassOverlay(
                                                state = stateToRender,
                                                shareYoutubeLinks = settings.shareYoutubeLinks,
                                                useBackdropBlur = true,
                                                onBack = { viewModel.popDetail() },
                                                onPlayTracks = { tracks, idx, shuffle ->
                                                    viewModel.playList(tracks, idx, shuffle)
                                                },
                                                onDownloadAll = { tracks, title ->
                                                    val downloadedIds = downloads.mapTo(HashSet()) { it.id }
                                                    tracks.filterNot { it.id in downloadedIds }
                                                        .forEach { viewModel.downloadTrack(it, title) }
                                                }
                                            )
                                        }
                                    }
                                    TopOverlayKey.Home -> HomeTopGlassOverlay(
                                        chips = homeState.chips,
                                        session = session,
                                        useBackdropBlur = true,
                                        onOpenHistory = viewModel::openHistoryShortcut,
                                        onOpenAccount = viewModel::openAccountSheet,
                                        onSelectChip = { params -> viewModel.loadHome(params) }
                                    )
                                    TopOverlayKey.None -> Spacer(modifier = Modifier.fillMaxWidth().height(1.dp))
                                }
                            }

                            MergedLiquidGlassDock(
                                playerState = playerState,
                                highResArtwork = settings.highResArtwork,
                                selectedTab = selectedTab,
                                hasDetailOpen = detailStack.isNotEmpty(),
                                onSelectTab = viewModel::selectTab,
                                onExpandPlayer = { viewModel.setNowPlayingExpanded(true) },
                                onTogglePlayPause = viewModel.player::togglePlayPause,
                                onSkipNext = viewModel.player::skipNext,
                                onSkipPrevious = viewModel.player::skipPrev,
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                            )
                        }
                    }
                }

                if (queueSheetOpen) {
                    ModalBottomSheet(
                        onDismissRequest = { viewModel.setQueueSheetOpen(false) },
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ) {
                        QueueScreen(
                            state = playerState,
                            highResArtwork = settings.highResArtwork,
                            onJumpToIndex = viewModel.player::jumpToQueueIndex,
                            onMoveItem = viewModel.player::moveQueueItem,
                            onRemoveAt = viewModel.player::removeFromQueue,
                            onAddToPlaylist = viewModel::openAddToPlaylist,
                            onSelectRadioChip = viewModel.player::applyRadioFilter,
                            modifier = Modifier.fillMaxHeight(0.75f)
                        )
                    }
                }

                AnimatedVisibility(
                    visible = nowPlayingExpanded,
                    enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { it }) + fadeOut()
                ) {
                    val currentId = playerState.currentTrack?.id
                    NowPlayingScreen(
                        state = playerState,
                        lyricsState = lyricsState,
                        watchState = trackWatchState,
                        settings = settings,
                        isCurrentDownloaded = currentId != null && downloads.any { it.id == currentId },
                        currentDownloadProgress = currentId?.let { downloadProgress[it] },
                        onCollapse = { viewModel.setNowPlayingExpanded(false) },
                        onOpenEqualizer = { viewModel.openSettings(SettingsCategory.EQUALIZER) },
                        onOpenLyricsSettings = { viewModel.openSettings(SettingsCategory.LYRICS) },
                        onSetSleepTimer = viewModel.player::setSleepTimer,
                        onPlaybackSpeedChange = viewModel.settingsStore::setPlaybackSpeed,
                        onToggleLike = viewModel::toggleLikeCurrent,
                        onToggleDislike = viewModel::toggleDislikeCurrent,
                        onLoadComments = { viewModel.loadCommentsForCurrent() },
                        onTogglePlayPause = viewModel.player::togglePlayPause,
                        onSeekTo = viewModel.player::seekTo,
                        onSkipNext = viewModel.player::skipNext,
                        onSkipPrev = viewModel.player::skipPrev,
                        onToggleShuffle = viewModel.player::toggleShuffle,
                        onCycleRepeat = viewModel.player::cycleRepeat,
                        onRetryStream = viewModel.player::retryCurrent,
                        onDownloadCurrent = { track -> viewModel.downloadTrack(track) },
                        onRetryLyrics = { track -> viewModel.loadLyricsFor(track, immediate = true) },
                        onLyricsSourceChange = viewModel::changeLyricsSource,
                        onLyricsOffsetChange = viewModel.settingsStore::setLyricsOffsetMs,
                        onLyricsFontSizeChange = viewModel.settingsStore::setLyricsFontSize,
                        onLyricsShowTranslationChange = viewModel::changeLyricsShowTranslation,
                        onLyricsShowRomanizationChange = viewModel::changeLyricsShowRomanization,
                        onJumpToQueueIndex = viewModel.player::jumpToQueueIndex,
                        onMoveQueueItem = viewModel.player::moveQueueItem,
                        onRemoveQueueItem = viewModel.player::removeFromQueue,
                        onAddToPlaylist = viewModel::openAddToPlaylist,
                        onSelectRadioChip = viewModel.player::applyRadioFilter
                    )
                }

                AnimatedVisibility(
                    visible = showAccountSheet,
                    enter = slideInVertically(initialOffsetY = { it / 2 }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { it / 2 }) + fadeOut()
                ) {
                    AccountSheet(
                        session = session,
                        artworkUrl = playerState.currentTrack?.thumbnailUrl,
                        onClose = viewModel::closeAccountSheet,
                        onSignIn = {
                            viewModel.closeAccountSheet()
                            viewModel.openLoginDialog()
                        },
                        onSignInCookies = {
                            viewModel.closeAccountSheet()
                            viewModel.openCookieLoginDialog()
                        },
                        onSignOut = viewModel::signOut,
                        onOpenDownloads = viewModel::openDownloadsShortcut,
                        onOpenImportPlaylists = viewModel::openPlaylistImport,
                        onOpenHistory = viewModel::openHistoryShortcut,
                        onOpenEqualizer = { viewModel.openSettings(SettingsCategory.EQUALIZER) },
                        onOpenThemes = { viewModel.openSettings(SettingsCategory.THEMES) },
                        onOpenSettings = { viewModel.openSettings(null) }
                    )
                }

                AnimatedVisibility(
                    visible = showSettings,
                    enter = slideInVertically(initialOffsetY = { it / 3 }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { it / 3 }) + fadeOut()
                ) {
                    SettingsScreen(
                        initialCategory = settingsInitialCategory,
                        settings = settings,
                        session = session,
                        downloads = downloads,
                        artworkUrl = playerState.currentTrack?.thumbnailUrl,
                        sleepTimerRemainingMs = playerState.sleepTimerRemainingMs,
                        onClose = viewModel::closeSettings,
                        onSignInClick = viewModel::openLoginDialog,
                        onSignInCookiesClick = viewModel::openCookieLoginDialog,
                        onSignOutClick = viewModel::signOut,
                        onOpenImportPlaylists = viewModel::openPlaylistImport,
                        onAudioQualityChange = viewModel.settingsStore::setAudioQuality,
                        onPreferHlsChange = viewModel.settingsStore::setPreferHls,
                        onAutoPlayRadioChange = viewModel.settingsStore::setAutoPlayRadio,
                        onPlaybackSpeedChange = viewModel.settingsStore::setPlaybackSpeed,
                        onSkipSilenceChange = viewModel.settingsStore::setSkipSilence,
                        onKeepScreenOnChange = viewModel.settingsStore::setKeepScreenOn,
                        onCrossfadeEnabledChange = viewModel.settingsStore::setCrossfadeEnabled,
                        onCrossfadeSecondsChange = viewModel.settingsStore::setCrossfadeSeconds,
                        onCrossfadeStyleChange = viewModel.settingsStore::setCrossfadeStyle,
                        onShuffleUnplayedOnlyChange = viewModel.settingsStore::setShuffleUnplayedOnly,
                        onSetSleepTimer = viewModel.player::setSleepTimer,
                        onVolumeNormChange = viewModel.settingsStore::setVolumeNormalization,
                        onBassBoostChange = viewModel.settingsStore::setBassBoost,
                        onEqEnabledChange = viewModel.settingsStore::setEqEnabled,
                        onEqPresetChange = viewModel.settingsStore::setEqPreset,
                        onEqBandChange = viewModel.settingsStore::setEqBand,
                        onLyricsSourceChange = viewModel::changeLyricsSource,
                        onLyricsFontSizeChange = viewModel.settingsStore::setLyricsFontSize,
                        onLyricsOffsetChange = viewModel.settingsStore::setLyricsOffsetMs,
                        onLyricsAutoScrollChange = viewModel.settingsStore::setLyricsAutoScroll,
                        onLyricsShowTranslationChange = viewModel::changeLyricsShowTranslation,
                        onLyricsTranslationLangChange = viewModel::changeLyricsTranslationLang,
                        onLyricsShowRomanizationChange = viewModel::changeLyricsShowRomanization,
                        onLyricsBlurInactiveChange = viewModel.settingsStore::setLyricsBlurInactive,
                        onSponsorBlockChange = viewModel.settingsStore::setSponsorBlockEnabled,
                        onHideExplicitChange = viewModel.settingsStore::setHideExplicit,
                        onRestrictedModeChange = viewModel::changeRestrictedMode,
                        onThemeChange = viewModel.settingsStore::setThemeId,
                        onAccentFollowsArtworkChange = viewModel.settingsStore::setAccentFollowsArtwork,
                        onGlassIntensityChange = viewModel.settingsStore::setGlassIntensity,
                        onGlassStyleChange = viewModel.settingsStore::setGlassStyle,
                        onAnimatedBackgroundChange = viewModel.settingsStore::setAnimatedBackground,
                        onHighResArtworkChange = viewModel.settingsStore::setHighResArtwork,
                        onShowVisualizerChange = viewModel.settingsStore::setShowVisualizer,
                        onPillOpacityChange = viewModel.settingsStore::setPillOpacity,
                        onStartPageChange = viewModel.settingsStore::setStartPage,
                        onShareYoutubeLinksChange = viewModel.settingsStore::setShareYoutubeLinks,
                        onClearRecentSearches = viewModel.settingsStore::clearRecentSearches,
                        onUnhideHomeSection = viewModel.settingsStore::unhideHomeSection,
                        onDownloadFormatChange = viewModel.settingsStore::setDownloadFormat,
                        onDownloadLikedSongsChange = viewModel::changeDownloadLikedSongs,
                        onDownloadsSeparateFoldersChange = viewModel.settingsStore::setDownloadsSeparateFolders,
                        onDownloadLyricsModeChange = viewModel.settingsStore::setDownloadLyricsMode,
                        onSaveToPublicMusicChange = viewModel.settingsStore::setSaveToPublicMusic,
                        onClearAllDownloads = viewModel::clearAllDownloads,
                        onClearLyricsCache = viewModel::clearLyricsCache
                    )
                }

                AnimatedVisibility(
                    visible = showPlaylistImport,
                    enter = slideInVertically(initialOffsetY = { it / 3 }) + fadeIn(),
                    exit = slideOutVertically(targetOffsetY = { it / 3 }) + fadeOut()
                ) {
                    PlaylistImportScreen(
                        manager = viewModel.playlistImportManager,
                        googleSession = session,
                        artworkUrl = playerState.currentTrack?.thumbnailUrl,
                        onClose = viewModel::closePlaylistImport,
                        onPreviewTrack = viewModel::playSingleWithRadio,
                        onOpenCreatedPlaylist = { playlistId ->
                            viewModel.closePlaylistImport()
                            viewModel.openTarget(BrowseTarget.Playlist(playlistId))
                        },
                        onRequireGoogleSignIn = viewModel::openLoginDialog
                    )
                }

                if (showLoginDialog) {
                    GoogleLoginDialog(
                        isVerifying = loginVerifying,
                        errorText = loginError,
                        onDismiss = viewModel::closeLoginDialog,
                        onCookieCaptured = viewModel::completeLoginWithCookie
                    )
                }

                if (showCookieLoginDialog) {
                    CookieLoginDialog(
                        isVerifying = loginVerifying,
                        errorText = loginError,
                        onDismiss = viewModel::closeCookieLoginDialog,
                        onSubmitCookie = viewModel::completeLoginWithCookie
                    )
                }

                if (signInPromptMessage != null) {
                    AlertDialog(
                        onDismissRequest = viewModel::dismissSignInPrompt,
                        containerColor = MaterialTheme.colorScheme.surface,
                        titleContentColor = MaterialTheme.colorScheme.onSurface,
                        textContentColor = MaterialTheme.colorScheme.onSurfaceVariant,
                        title = { Text("Sign in required", fontWeight = FontWeight.Bold) },
                        text = { Text(signInPromptMessage.orEmpty()) },
                        confirmButton = {
                            Button(
                                onClick = {
                                    viewModel.dismissSignInPrompt()
                                    viewModel.openLoginDialog()
                                },
                                colors = ButtonDefaults.buttonColors(containerColor = accent)
                            ) {
                                Text("Sign in")
                            }
                        },
                        dismissButton = {
                            TextButton(onClick = viewModel::dismissSignInPrompt) {
                                Text("Not now")
                            }
                        }
                    )
                }

                if (showAddToPlaylistSheet) {
                    ModalBottomSheet(
                        onDismissRequest = viewModel::closeAddToPlaylist,
                        containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                        contentColor = MaterialTheme.colorScheme.onSurface
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(0.62f)
                                .navigationBarsPadding()
                        ) {
                            Text(
                                text = "Save to playlist",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)
                            )
                            if (!playlistSaveStatus.isNullOrBlank()) {
                                Text(
                                    text = playlistSaveStatus.orEmpty(),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = accent,
                                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 4.dp)
                                )
                            }
                            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                            val playlists = libraryState.playlists.filter { it.target is BrowseTarget.Playlist }
                            when {
                                libraryState.isLoading && playlists.isEmpty() -> {
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        CircularProgressIndicator(color = accent)
                                    }
                                }
                                playlists.isEmpty() -> {
                                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Text(
                                            text = "No editable playlists found on your account.",
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                else -> {
                                    LazyColumn(modifier = Modifier.fillMaxSize()) {
                                        items(playlists) { card ->
                                            val plTarget = card.target as BrowseTarget.Playlist
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .clickable {
                                                        viewModel.addCurrentTrackToPlaylist(plTarget.playlistId, card.title)
                                                    }
                                                    .padding(horizontal = 20.dp, vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(46.dp)
                                                        .clip(RoundedCornerShape(8.dp))
                                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    if (!card.thumbnailUrl.isNullOrBlank()) {
                                                        AsyncImage(
                                                            model = card.thumbnailUrl,
                                                            contentDescription = card.title,
                                                            contentScale = ContentScale.Crop,
                                                            modifier = Modifier.fillMaxSize()
                                                        )
                                                    } else {
                                                        Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null)
                                                    }
                                                }
                                                Spacer(modifier = Modifier.width(14.dp))
                                                Column(modifier = Modifier.weight(1f)) {
                                                    Text(
                                                        text = card.title,
                                                        style = MaterialTheme.typography.bodyLarge,
                                                        fontWeight = FontWeight.Medium,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    if (card.subtitle.isNotBlank()) {
                                                        Text(
                                                            text = card.subtitle,
                                                            style = MaterialTheme.typography.bodySmall,
                                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Single-row Apple Music / iOS 26 Liquid Glass bottom dock:
 * - When a track is loaded: merges `[ Home | Library ]` capsule + compact `[Cover | Title | ▶/❚❚]`
 *   MiniPlayer pill + circular `[ Search ]` button into ONE sleek `54.dp` horizontal row.
 * - When idle (no track): falls back to the centered 3-tab Liquid Glass capsule.
 */
@Composable
private fun MergedLiquidGlassDock(
    playerState: PlayerUiState,
    highResArtwork: Boolean,
    selectedTab: MainTab,
    hasDetailOpen: Boolean,
    onSelectTab: (MainTab) -> Unit,
    onExpandPlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (playerState.currentTrack == null) {
        FloatingGlassNavBar(
            selectedTab = selectedTab,
            hasDetailOpen = hasDetailOpen,
            onSelectTab = onSelectTab,
            modifier = modifier
        )
        return
    }

    val tokens = LocalGlassTokens.current

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DockCircleTabButton(
            tab = MainTab.HOME,
            selected = selectedTab == MainTab.HOME && !hasDetailOpen,
            isLight = tokens.isLight,
            pillOpacity = tokens.pillOpacity,
            onClick = { onSelectTab(MainTab.HOME) }
        )

        CompactDockMiniPlayer(
            state = playerState,
            highResArtwork = highResArtwork,
            onExpand = onExpandPlayer,
            onTogglePlayPause = onTogglePlayPause,
            onSkipNext = onSkipNext,
            onSkipPrevious = onSkipPrevious,
            modifier = Modifier.weight(1f)
        )

        DockCircleTabButton(
            tab = MainTab.SEARCH,
            selected = selectedTab == MainTab.SEARCH && !hasDetailOpen,
            isLight = tokens.isLight,
            pillOpacity = tokens.pillOpacity,
            onClick = { onSelectTab(MainTab.SEARCH) }
        )
    }
}

@Composable
private fun DockCircleTabButton(
    tab: MainTab,
    selected: Boolean,
    isLight: Boolean,
    pillOpacity: Float,
    onClick: () -> Unit
) {
    val onSurface = MaterialTheme.colorScheme.onSurface
    val mutedIcon = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
    val bgColor by animateColorAsState(
        targetValue = when {
            selected && isLight -> Color.Black.copy(alpha = 0.12f)
            selected -> Color.White.copy(alpha = 0.24f)
            else -> Color.Transparent
        },
        animationSpec = tween(220),
        label = "dock_circle_bg"
    )
    val iconTint by animateColorAsState(
        targetValue = if (selected) onSurface else mutedIcon,
        animationSpec = tween(220),
        label = "dock_circle_tint"
    )

    GlassSurface(
        shape = CircleShape,
        strongTint = false,
        borderWidth = 0.85.dp,
        opacityOverride = pillOpacity,
        useBackdropBlur = true,
        refractionStrength = 0.92f,
        modifier = Modifier
            .size(54.dp)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                role = Role.Tab,
                onClick = onClick
            )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(5.dp)
                .clip(CircleShape)
                .background(bgColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = tabIcon(tab, selected),
                contentDescription = tab.label,
                tint = iconTint,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

/**
 * Floating curved Control-Center + iOS 26 Liquid Glass dock pill:
 * genuinely refracts scrolling album art passing underneath via Haze + AGSL meniscus shader,
 * with a crisp frosted button bubble on the active tab.
 */
@Composable
private fun FloatingGlassNavBar(
    selectedTab: MainTab,
    hasDetailOpen: Boolean,
    onSelectTab: (MainTab) -> Unit,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGlassTokens.current
    val onSurface = MaterialTheme.colorScheme.onSurface
    val mutedIcon = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.68f)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 36.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        GlassSurface(
            shape = CircleShape,
            strongTint = false,
            borderWidth = 0.85.dp,
            opacityOverride = tokens.pillOpacity,
            useBackdropBlur = true,
            refractionStrength = 0.90f,
            modifier = Modifier
                .fillMaxWidth()
                .height(58.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 7.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                MainTab.entries.forEach { tab ->
                    val selected = selectedTab == tab && !hasDetailOpen
                    val pillBg by animateColorAsState(
                        targetValue = when {
                            selected && tokens.isLight -> Color.Black.copy(alpha = 0.11f)
                            selected -> Color.White.copy(alpha = 0.22f)
                            else -> Color.Transparent
                        },
                        animationSpec = tween(220),
                        label = "dock_pill"
                    )
                    val pillBorder by animateColorAsState(
                        targetValue = if (selected) {
                            Color.White.copy(alpha = if (tokens.isLight) 0.55f else 0.30f)
                        } else {
                            Color.Transparent
                        },
                        animationSpec = tween(220),
                        label = "dock_border"
                    )
                    val iconTint by animateColorAsState(
                        targetValue = if (selected) onSurface else mutedIcon,
                        animationSpec = tween(220),
                        label = "dock_tint"
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(pillBg)
                            .border(width = 0.75.dp, color = pillBorder, shape = CircleShape)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null,
                                role = Role.Tab,
                                onClick = { onSelectTab(tab) }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = tabIcon(tab, selected),
                            contentDescription = tab.label,
                            tint = iconTint,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                }
            }
        }
    }
}

private sealed interface NavRouteKey {
    data class Tab(val tab: MainTab) : NavRouteKey
    data class Detail(val depth: Int, val target: BrowseTarget) : NavRouteKey
}

private sealed interface TopOverlayKey {
    data object Home : TopOverlayKey
    data object None : TopOverlayKey
    data class Detail(val depth: Int, val target: BrowseTarget) : TopOverlayKey
}

@Composable
private fun MainContentArea(
    selectedTab: MainTab,
    homeState: HomeUiState,
    searchState: SearchUiState,
    exploreShelves: List<Shelf>,
    libraryState: LibraryUiState,
    detailStack: List<DetailUiState>,
    navDirection: NavDirection,
    playerState: PlayerUiState,
    settings: AppSettings,
    session: GoogleSession?,
    downloads: List<DownloadedTrack>,
    downloadProgress: Map<String, Float>,
    isWide: Boolean,
    viewModel: MainViewModel,
    modifier: Modifier = Modifier
) {
    val downloadedIds = downloads.mapTo(HashSet()) { it.id }
    val topDetail = detailStack.lastOrNull()
    val targetRoute: NavRouteKey = if (topDetail != null) {
        NavRouteKey.Detail(depth = detailStack.size, target = topDetail.target)
    } else {
        NavRouteKey.Tab(selectedTab)
    }
    val pushEase = remember { CubicBezierEasing(0.22f, 1.0f, 0.36f, 1.0f) }

    AnimatedContent(
        targetState = targetRoute,
        transitionSpec = {
            when (navDirection) {
                NavDirection.PUSH -> {
                    val enter = slideInHorizontally(
                        animationSpec = tween(durationMillis = 340, easing = pushEase)
                    ) { fullWidth -> fullWidth } + fadeIn(tween(durationMillis = 250, easing = LinearOutSlowInEasing))
                    val exit = slideOutHorizontally(
                        animationSpec = tween(durationMillis = 340, easing = pushEase)
                    ) { fullWidth -> -fullWidth / 4 } + fadeOut(tween(durationMillis = 240))
                    val targetZ = (targetState as? NavRouteKey.Detail)?.depth?.toFloat() ?: 0f
                    enter.togetherWith(exit).apply { targetContentZIndex = targetZ }
                }
                NavDirection.POP -> {
                    val enter = slideInHorizontally(
                        animationSpec = tween(durationMillis = 340, easing = pushEase)
                    ) { fullWidth -> -fullWidth / 4 } + fadeIn(tween(durationMillis = 260))
                    val exit = slideOutHorizontally(
                        animationSpec = tween(durationMillis = 340, easing = pushEase)
                    ) { fullWidth -> fullWidth } + fadeOut(tween(durationMillis = 220))
                    val targetZ = ((targetState as? NavRouteKey.Detail)?.depth?.toFloat() ?: 0f) - 10f
                    // Keep exiting screen above incoming screen while sliding away to the right
                    enter.togetherWith(exit).apply { targetContentZIndex = targetZ }
                }
                NavDirection.TAB -> {
                    val enter = slideInVertically(
                        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing)
                    ) { it / 16 } + fadeIn(tween(durationMillis = 220))
                    val exit = fadeOut(tween(durationMillis = 180))
                    enter.togetherWith(exit)
                }
            }
        },
        label = "main_page_transition",
        modifier = modifier
    ) { route ->
        when (route) {
            is NavRouteKey.Detail -> {
                val live = detailStack.getOrNull(route.depth - 1)?.takeIf { it.target == route.target }
                var cached by remember(route) { mutableStateOf(live) }
                if (live != null) cached = live
                val detailState = live ?: cached
                if (detailState != null) {
                    DetailScreen(
                        state = detailState,
                        currentTrackId = playerState.currentTrack?.id,
                        downloadedIds = downloadedIds,
                        downloadProgress = downloadProgress,
                        highResArtwork = settings.highResArtwork,
                        onBack = { viewModel.popDetail() },
                        onRetry = { viewModel.retryTopDetail() },
                        onPlayTracks = { tracks, idx, shuffle ->
                            viewModel.playList(tracks, idx, shuffle)
                        },
                        onPlayNext = viewModel.player::playNext,
                        onAddToQueue = viewModel.player::addToQueue,
                        onDownloadTrack = { track, subfolder -> viewModel.downloadTrack(track, subfolder) },
                        onDeleteDownload = viewModel::deleteDownload,
                        onOpenTarget = viewModel::openTarget,
                        showInlineHeader = isWide,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
            is NavRouteKey.Tab -> when (route.tab) {
                MainTab.HOME -> HomeScreen(
                    state = homeState,
                    session = session,
                    currentTrackId = playerState.currentTrack?.id,
                    downloadedIds = downloadedIds,
                    downloadProgress = downloadProgress,
                    highResArtwork = settings.highResArtwork,
                    hideExplicit = settings.hideExplicit,
                    onOpenAccount = viewModel::openAccountSheet,
                    onOpenHistory = viewModel::openHistoryShortcut,
                    onSelectChip = { params -> viewModel.loadHome(params) },
                    onLoadMore = { viewModel.loadMoreHome() },
                    onRetry = { viewModel.loadHome(null) },
                    onPlayTrack = viewModel::playSingleWithRadio,
                    onPlayAll = { tracks -> viewModel.playList(tracks, startIndex = 0, shuffle = false) },
                    onPlayNext = viewModel.player::playNext,
                    onAddToQueue = viewModel.player::addToQueue,
                    onDownloadTrack = { track -> viewModel.downloadTrack(track) },
                    onDeleteDownload = viewModel::deleteDownload,
                    onOpenTarget = viewModel::openTarget,
                    showInlineHeader = isWide,
                    hiddenSections = settings.hiddenHomeSections.toSet(),
                    onHideSection = viewModel.settingsStore::hideHomeSection,
                    modifier = Modifier.fillMaxSize()
                )
                MainTab.SEARCH -> SearchScreen(
                    state = searchState,
                    recentSearches = settings.recentSearches,
                    exploreShelves = exploreShelves,
                    currentTrackId = playerState.currentTrack?.id,
                    downloadedIds = downloadedIds,
                    downloadProgress = downloadProgress,
                    highResArtwork = settings.highResArtwork,
                    hideExplicit = settings.hideExplicit,
                    onQueryChange = viewModel::updateSearchQuery,
                    onSubmitSearch = { q -> viewModel.submitSearch(q) },
                    onSelectFilter = viewModel::selectSearchFilter,
                    onPlayTrack = viewModel::playSingleWithRadio,
                    onPlayNext = viewModel.player::playNext,
                    onAddToQueue = viewModel.player::addToQueue,
                    onDownloadTrack = { track -> viewModel.downloadTrack(track) },
                    onDeleteDownload = viewModel::deleteDownload,
                    onOpenTarget = viewModel::openTarget,
                    modifier = if (isWide) Modifier.fillMaxSize() else Modifier.fillMaxSize().statusBarsPadding()
                )
                MainTab.LIBRARY -> LibraryScreen(
                    state = libraryState,
                    session = session,
                    downloads = downloads,
                    downloadProgress = downloadProgress,
                    currentTrackId = playerState.currentTrack?.id,
                    highResArtwork = settings.highResArtwork,
                    onOpenAccount = viewModel::openAccountSheet,
                    onOpenImportPlaylists = viewModel::openPlaylistImport,
                    onOpenSearch = { viewModel.selectTab(MainTab.SEARCH) },
                    onSelectTab = viewModel::selectLibraryTab,
                    onRefresh = viewModel::refreshCurrentLibraryTab,
                    onSignInClick = viewModel::openLoginDialog,
                    onPlayTracks = { tracks, idx, shuffle ->
                        viewModel.playList(tracks, idx, shuffle)
                    },
                    onPlayNext = viewModel.player::playNext,
                    onAddToQueue = viewModel.player::addToQueue,
                    onDownloadTrack = { track -> viewModel.downloadTrack(track) },
                    onDeleteDownload = viewModel::deleteDownload,
                    onOpenTarget = viewModel::openTarget,
                    modifier = if (isWide) Modifier.fillMaxSize() else Modifier.fillMaxSize().statusBarsPadding()
                )
            }
        }
    }
}

private fun tabIcon(tab: MainTab, selected: Boolean): ImageVector = when (tab) {
    MainTab.HOME -> if (selected) Icons.Rounded.Home else Icons.Outlined.Home
    MainTab.SEARCH -> Icons.Rounded.Search
    MainTab.LIBRARY -> if (selected) Icons.Rounded.LibraryMusic else Icons.Outlined.LibraryMusic
}
