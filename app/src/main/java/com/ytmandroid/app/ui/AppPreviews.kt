package com.ytmandroid.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.ytmandroid.app.data.lyrics.LyricsData
import com.ytmandroid.app.data.lyrics.LyricsLine
import com.ytmandroid.app.data.model.Chip
import com.ytmandroid.app.data.model.Shelf
import com.ytmandroid.app.data.model.Track
import com.ytmandroid.app.data.settings.AppSettings
import com.ytmandroid.app.data.settings.AppThemeId
import com.ytmandroid.app.playback.PlayerUiState
import com.ytmandroid.app.ui.components.AnimatedGlassBackdrop
import com.ytmandroid.app.ui.screens.HomeScreen
import com.ytmandroid.app.ui.screens.NowPlayingScreen
import com.ytmandroid.app.ui.theme.YtmMobileTheme

private val sampleTracks = listOf(
    Track("t1", "Blood In Your Eyes (from GTAVI)", "Tove Lo & Grand Theft Auto VI", durationSec = 161, explicit = true),
    Track("t2", "Flower In A Hurricane", "Justice, Tame Impala, SZA", durationSec = 204),
    Track("t3", "WE ON GO", "BIA • 89M plays", durationSec = 152, explicit = true),
    Track("t4", "Veezha Veera", "Sai Abhyankkar, Tippu", durationSec = 219)
)

@Preview(name = "Home - Ocean Glass", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun HomeScreenPreview() {
    YtmMobileTheme(themeId = AppThemeId.OCEAN_GLASS) {
        Box(modifier = Modifier.fillMaxSize()) {
            AnimatedGlassBackdrop(artworkUrl = null, strongMode = false)
            HomeScreen(
                state = HomeUiState(
                    isLoading = false,
                    chips = listOf(
                        Chip("Podcasts", null, false),
                        Chip("Romance", null, false),
                        Chip("Feel good", null, false),
                        Chip("Relax", null, false)
                    ),
                    shelves = listOf(
                        Shelf("Song mixes", null, songs = sampleTracks),
                        Shelf("Heard in Shorts", null, songs = sampleTracks.reversed())
                    )
                ),
                session = null,
                currentTrackId = "t1",
                downloadedIds = emptySet(),
                downloadProgress = emptyMap(),
                highResArtwork = true,
                hideExplicit = false,
                onOpenAccount = {},
                onOpenHistory = {},
                onSelectChip = {},
                onLoadMore = {},
                onRetry = {},
                onPlayTrack = {},
                onPlayAll = {},
                onPlayNext = {},
                onAddToQueue = {},
                onDownloadTrack = {},
                onDeleteDownload = {},
                onOpenTarget = {}
            )
        }
    }
}

@Preview(name = "Now Playing - Bottom Sheet", showBackground = true, widthDp = 412, heightDp = 915)
@Composable
fun NowPlayingScreenPreview() {
    YtmMobileTheme(themeId = AppThemeId.OCEAN_GLASS) {
        NowPlayingScreen(
            state = PlayerUiState(
                currentTrack = sampleTracks.first(),
                queue = sampleTracks,
                currentIndex = 0,
                isPlaying = true,
                positionMs = 89_000L,
                durationMs = 161_000L,
                codecLabel = "OPUS • 132 kbps"
            ),
            lyricsState = LyricsUiState(
                trackId = "t1",
                isLoading = false,
                data = LyricsData(
                    sourceName = "LRCLib",
                    isSynced = true,
                    lines = listOf(
                        LyricsLine(80_000L, 88_000L, "Ladies and gentlemen"),
                        LyricsLine(88_000L, 95_000L, "You are not ready for this"),
                        LyricsLine(95_000L, 102_000L, "Lights down, turn the speakers up")
                    )
                )
            ),
            watchState = TrackWatchUiState(
                trackId = "t1",
                likeCountText = "132K",
                commentCountText = "376"
            ),
            settings = AppSettings(themeId = AppThemeId.OCEAN_GLASS),
            isCurrentDownloaded = false,
            currentDownloadProgress = null,
            onCollapse = {},
            onOpenEqualizer = {},
            onOpenLyricsSettings = {},
            onSetSleepTimer = {},
            onPlaybackSpeedChange = {},
            onToggleLike = {},
            onToggleDislike = {},
            onLoadComments = {},
            onTogglePlayPause = {},
            onSeekTo = {},
            onSkipNext = {},
            onSkipPrev = {},
            onToggleShuffle = {},
            onCycleRepeat = {},
            onRetryStream = {},
            onDownloadCurrent = {},
            onRetryLyrics = {},
            onLyricsSourceChange = {},
            onLyricsOffsetChange = {},
            onLyricsFontSizeChange = {},
            onLyricsShowTranslationChange = {},
            onLyricsShowRomanizationChange = {},
            onJumpToQueueIndex = {},
            onMoveQueueItem = { _, _ -> },
            onRemoveQueueItem = {},
            onAddToPlaylist = {},
            onSelectRadioChip = {}
        )
    }
}
