package com.ytmandroid.app.ui.screens

import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode as AnimRepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.ThumbDown
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.FastForward
import androidx.compose.material.icons.rounded.FastRewind
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.ThumbDown
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.ytmandroid.app.data.api.ArtworkUtils
import com.ytmandroid.app.data.api.ShareLinkUtils
import com.ytmandroid.app.data.lyrics.LyricsWord
import com.ytmandroid.app.data.model.RadioChip
import com.ytmandroid.app.data.model.SongComment
import com.ytmandroid.app.data.model.SongRating
import com.ytmandroid.app.data.model.Track
import kotlin.math.abs
import com.ytmandroid.app.data.settings.AppSettings
import com.ytmandroid.app.data.settings.LyricsFontSize
import com.ytmandroid.app.data.settings.LyricsSource
import com.ytmandroid.app.playback.PlayerUiState
import com.ytmandroid.app.playback.RepeatMode
import com.ytmandroid.app.ui.LyricsUiState
import com.ytmandroid.app.ui.TrackWatchUiState
import com.ytmandroid.app.ui.components.AnimatedGlassBackdrop
import com.ytmandroid.app.ui.components.AudioVisualizer
import com.ytmandroid.app.ui.components.GlassSurface
import com.ytmandroid.app.ui.components.LocalHazeState
import com.ytmandroid.app.ui.components.formatMillis
import com.ytmandroid.app.ui.theme.LocalGlassTokens
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.haze
import dev.chrisbanes.haze.hazeChild

private enum class BottomSheetTab(val label: String) {
    LYRICS("LYRICS"),
    UP_NEXT("UP NEXT")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NowPlayingScreen(
    state: PlayerUiState,
    lyricsState: LyricsUiState,
    watchState: TrackWatchUiState,
    settings: AppSettings,
    isCurrentDownloaded: Boolean,
    currentDownloadProgress: Float?,
    onCollapse: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenLyricsSettings: () -> Unit,
    onSetSleepTimer: (Int) -> Unit,
    onPlaybackSpeedChange: (Float) -> Unit,
    onToggleLike: () -> Unit,
    onToggleDislike: () -> Unit,
    onLoadComments: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrev: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onRetryStream: () -> Unit,
    onDownloadCurrent: (Track) -> Unit,
    onRetryLyrics: (Track) -> Unit,
    onLyricsSourceChange: (LyricsSource) -> Unit,
    onLyricsOffsetChange: (Long) -> Unit,
    onLyricsFontSizeChange: (LyricsFontSize) -> Unit,
    onLyricsShowTranslationChange: (Boolean) -> Unit,
    onLyricsShowRomanizationChange: (Boolean) -> Unit,
    onJumpToQueueIndex: (Int) -> Unit,
    onMoveQueueItem: (Int, Int) -> Unit,
    onRemoveQueueItem: (Int) -> Unit,
    onAddToPlaylist: () -> Unit,
    onSelectRadioChip: (RadioChip) -> Unit,
    modifier: Modifier = Modifier
) {
    val unusedRefs = listOf(onLyricsSourceChange, onLyricsShowTranslationChange, onLyricsShowRomanizationChange)
    remember(unusedRefs) { Unit }

    var sheetExpanded by remember { mutableStateOf(false) }
    var activeSheetTab by remember { mutableStateOf(BottomSheetTab.LYRICS) }
    var showMoreMenuSheet by remember { mutableStateOf(false) }
    var showCommentsSheet by remember { mutableStateOf(false) }

    val accent = MaterialTheme.colorScheme.primary
    val nowPlayingHaze = remember { HazeState() }
    val behindSheetBlur by animateDpAsState(
        targetValue = if (sheetExpanded) 28.dp else 0.dp,
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "behind_sheet_blur"
    )
    val context = LocalContext.current

    val heroUrl = remember(state.currentTrack?.thumbnailUrl, settings.highResArtwork) {
        ArtworkUtils.heroArtwork(state.currentTrack?.thumbnailUrl, settings.highResArtwork)
    }

    CompositionLocalProvider(LocalHazeState provides nowPlayingHaze) {
        Box(modifier = modifier.fillMaxSize()) {
            // Haze source layer: full-bleed animated album-art backdrop + main player
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .haze(state = nowPlayingHaze)
                    .then(if (behindSheetBlur > 0.dp) Modifier.blur(behindSheetBlur) else Modifier)
            ) {
                AnimatedGlassBackdrop(artworkUrl = heroUrl, strongMode = true, isPlaying = state.isPlaying)

                BoxWithConstraints(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                ) {
                    val isWide = maxWidth >= 600.dp

                    Column(modifier = Modifier.fillMaxSize()) {
                        // Top bar matching Screenshot 5: Collapse (v) left, 3-dot options menu right
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            IconButton(onClick = onCollapse) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                    contentDescription = "Collapse",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(30.dp)
                                )
                            }

                            IconButton(onClick = { showMoreMenuSheet = true }) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreVert,
                                    contentDescription = "Track options",
                                    tint = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }

                        if (isWide) {
                            Row(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(horizontal = 24.dp, vertical = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(24.dp)
                            ) {
                                PlayerControlsPane(
                                    state = state,
                                    watchState = watchState,
                                    heroUrl = heroUrl,
                                    settings = settings,
                                    isCurrentDownloaded = isCurrentDownloaded,
                                    currentDownloadProgress = currentDownloadProgress,
                                    onToggleLike = onToggleLike,
                                    onToggleDislike = onToggleDislike,
                                    onOpenLyricsTab = { activeSheetTab = BottomSheetTab.LYRICS },
                                    onOpenComments = {
                                        onLoadComments()
                                        showCommentsSheet = true
                                    },
                                    onShare = {
                                        state.currentTrack?.let { t ->
                                            ShareLinkUtils.shareLink(context, t.title, ShareLinkUtils.trackUrl(t.id, settings.shareYoutubeLinks))
                                        }
                                    },
                                    onTogglePlayPause = onTogglePlayPause,
                                    onSeekTo = onSeekTo,
                                    onSkipNext = onSkipNext,
                                    onSkipPrev = onSkipPrev,
                                    onToggleShuffle = onToggleShuffle,
                                    onCycleRepeat = onCycleRepeat,
                                    onRetry = onRetryStream,
                                    onDownloadCurrent = onDownloadCurrent,
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight()
                                )
                                GlassSurface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .fillMaxHeight(),
                                    shape = RoundedCornerShape(22.dp)
                                ) {
                                    Column(modifier = Modifier.fillMaxSize()) {
                                        Box(modifier = Modifier.weight(1f)) {
                                            when (activeSheetTab) {
                                                BottomSheetTab.LYRICS -> LyricsPane(
                                                    track = state.currentTrack,
                                                    positionMs = state.positionMs,
                                                    isPlaying = state.isPlaying,
                                                    lyricsState = lyricsState,
                                                    settings = settings,
                                                    onSeekTo = onSeekTo,
                                                    onRetry = onRetryLyrics,
                                                    onOffsetChange = onLyricsOffsetChange,
                                                    onFontSizeChange = onLyricsFontSizeChange,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                                BottomSheetTab.UP_NEXT -> QueueScreen(
                                                    state = state,
                                                    highResArtwork = settings.highResArtwork,
                                                    onJumpToIndex = onJumpToQueueIndex,
                                                    onMoveItem = onMoveQueueItem,
                                                    onRemoveAt = onRemoveQueueItem,
                                                    onAddToPlaylist = onAddToPlaylist,
                                                    onSelectRadioChip = onSelectRadioChip,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            }
                                        }
                                        BottomSheetTabBar(
                                            activeTab = activeSheetTab,
                                            expanded = true,
                                            onSelectTab = { activeSheetTab = it }
                                        )
                                    }
                                }
                            }
                        } else {
                            // Phone player pane with room for the bottom LYRICS | UP NEXT swipe-up tray
                            PlayerControlsPane(
                                state = state,
                                watchState = watchState,
                                heroUrl = heroUrl,
                                settings = settings,
                                isCurrentDownloaded = isCurrentDownloaded,
                                currentDownloadProgress = currentDownloadProgress,
                                onToggleLike = onToggleLike,
                                onToggleDislike = onToggleDislike,
                                onOpenLyricsTab = {
                                    activeSheetTab = BottomSheetTab.LYRICS
                                    sheetExpanded = true
                                },
                                onOpenComments = {
                                    onLoadComments()
                                    showCommentsSheet = true
                                },
                                onShare = {
                                    state.currentTrack?.let { t ->
                                        ShareLinkUtils.shareLink(context, t.title, ShareLinkUtils.trackUrl(t.id, settings.shareYoutubeLinks))
                                    }
                                },
                                onTogglePlayPause = onTogglePlayPause,
                                onSeekTo = onSeekTo,
                                onSkipNext = onSkipNext,
                                onSkipPrev = onSkipPrev,
                                onToggleShuffle = onToggleShuffle,
                                onCycleRepeat = onCycleRepeat,
                                onRetry = onRetryStream,
                                onDownloadCurrent = onDownloadCurrent,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(start = 22.dp, end = 22.dp, top = 2.dp, bottom = 92.dp)
                            )
                        }
                    }
                }
            }

            // Compact phone: minimal bottom drag handle ("<Song> Mix") for Up Next;
            // tapping the Lyrics pill opens Lyrics directly — no redundant LYRICS / UP NEXT text!
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val isCompact = maxWidth < 600.dp
                if (isCompact) {
                    if (!sheetExpanded) {
                        var dragAccum by remember { mutableFloatStateOf(0f) }
                        GlassSurface(
                            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                            strongTint = true,
                            useBackdropBlur = true,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .clickable {
                                    activeSheetTab = BottomSheetTab.UP_NEXT
                                    sheetExpanded = true
                                }
                                .pointerInput(Unit) {
                                    detectVerticalDragGestures(
                                        onDragStart = { dragAccum = 0f },
                                        onVerticalDrag = { _, dragAmount ->
                                            dragAccum += dragAmount
                                            if (dragAccum < -42f) {
                                                activeSheetTab = BottomSheetTab.UP_NEXT
                                                sheetExpanded = true
                                            }
                                        }
                                    )
                                }
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .navigationBarsPadding()
                                    .padding(horizontal = 14.dp, vertical = 8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .width(38.dp)
                                        .height(4.dp)
                                        .clip(CircleShape)
                                        .background(Color.White.copy(alpha = 0.36f))
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    IconButton(
                                        onClick = onToggleShuffle,
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Shuffle,
                                            contentDescription = "Shuffle",
                                            tint = if (state.shuffle) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                    Text(
                                        text = state.currentTrack?.let { "${it.title} Mix" } ?: "Up next",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f),
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                    IconButton(
                                        onClick = onCycleRepeat,
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (state.repeatMode == RepeatMode.ONE) {
                                                Icons.Rounded.RepeatOne
                                            } else {
                                                Icons.Rounded.Repeat
                                            },
                                            contentDescription = "Repeat",
                                            tint = if (state.repeatMode != RepeatMode.OFF) {
                                                accent
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(19.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    AnimatedVisibility(
                        visible = sheetExpanded,
                        enter = slideInVertically(initialOffsetY = { it }) + fadeIn(),
                        exit = slideOutVertically(targetOffsetY = { it }) + fadeOut(),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        var dismissDrag by remember { mutableFloatStateOf(0f) }
                        val sheetShape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
                        val isLyrics = activeSheetTab == BottomSheetTab.LYRICS
                        val sheetHazeStyle = HazeStyle(
                            backgroundColor = Color.Transparent,
                            tints = listOf(
                                HazeTint(Color(0xFF0E1117).copy(alpha = if (isLyrics) 0.34f else 0.56f))
                            ),
                            blurRadius = 30.dp,
                            noiseFactor = 0f
                        )
                        CompositionLocalProvider(LocalContentColor provides MaterialTheme.colorScheme.onSurface) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .statusBarsPadding()
                                    .padding(top = 12.dp)
                                    .clip(sheetShape)
                                    .hazeChild(state = nowPlayingHaze, style = sheetHazeStyle)
                                    .border(
                                        width = 0.75.dp,
                                        color = Color.White.copy(alpha = 0.14f),
                                        shape = sheetShape
                                    )
                            ) {
                                Box(modifier = Modifier.fillMaxSize()) {
                                    // Live swirling Kawarp album-art backdrop behind Lyrics & Queue sheets
                                    AnimatedGlassBackdrop(
                                        artworkUrl = heroUrl,
                                        strongMode = true,
                                        isPlaying = state.isPlaying,
                                        modifier = Modifier.alpha(if (isLyrics) 0.88f else 0.52f)
                                    )
                                    if (!isLyrics) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(Color(0xFF0A0C10).copy(alpha = 0.36f))
                                        )
                                    }
                                    Column(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .navigationBarsPadding()
                                    ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .pointerInput(Unit) {
                                            detectVerticalDragGestures(
                                                onDragStart = { dismissDrag = 0f },
                                                onVerticalDrag = { _, dragAmount ->
                                                    dismissDrag += dragAmount
                                                    if (dismissDrag > 64f) {
                                                        sheetExpanded = false
                                                    }
                                                }
                                            )
                                        }
                                        .padding(top = 8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(40.dp)
                                            .height(4.dp)
                                            .clip(CircleShape)
                                            .background(Color.White.copy(alpha = 0.36f))
                                    )
                                    state.currentTrack?.let { cur ->
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clickable { sheetExpanded = false }
                                                .padding(horizontal = 16.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(42.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .background(MaterialTheme.colorScheme.surfaceVariant),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                if (!heroUrl.isNullOrBlank()) {
                                                    AsyncImage(
                                                        model = heroUrl,
                                                        contentDescription = cur.title,
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                } else {
                                                    Icon(Icons.Rounded.MusicNote, contentDescription = null)
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(12.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = cur.title,
                                                    style = MaterialTheme.typography.titleSmall,
                                                    fontWeight = FontWeight.SemiBold,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = cur.artist.ifBlank { "YouTube Music" },
                                                    style = MaterialTheme.typography.bodySmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            IconButton(onClick = onTogglePlayPause) {
                                                Icon(
                                                    imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                                    contentDescription = if (state.isPlaying) "Pause" else "Play",
                                                    tint = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                            IconButton(onClick = { sheetExpanded = false }) {
                                                Icon(
                                                    imageVector = Icons.Rounded.KeyboardArrowDown,
                                                    contentDescription = "Back to player",
                                                    tint = MaterialTheme.colorScheme.onSurface
                                                )
                                            }
                                        }
                                    }
                                }

                                HorizontalDivider(color = Color.White.copy(alpha = 0.10f))

                                Box(modifier = Modifier.weight(1f)) {
                                    when (activeSheetTab) {
                                        BottomSheetTab.LYRICS -> LyricsPane(
                                            track = state.currentTrack,
                                            positionMs = state.positionMs,
                                            isPlaying = state.isPlaying,
                                            lyricsState = lyricsState,
                                            settings = settings,
                                            onSeekTo = onSeekTo,
                                            onRetry = onRetryLyrics,
                                            onOffsetChange = onLyricsOffsetChange,
                                            onFontSizeChange = onLyricsFontSizeChange,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                        BottomSheetTab.UP_NEXT -> QueueScreen(
                                            state = state,
                                            highResArtwork = settings.highResArtwork,
                                            onJumpToIndex = onJumpToQueueIndex,
                                            onMoveItem = onMoveQueueItem,
                                            onRemoveAt = onRemoveQueueItem,
                                            onAddToPlaylist = onAddToPlaylist,
                                            onSelectRadioChip = onSelectRadioChip,
                                            modifier = Modifier.fillMaxSize()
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

            // Top-right 3-dot Track Options Bottom Sheet
            if (showMoreMenuSheet) {
                ModalBottomSheet(
                    onDismissRequest = { showMoreMenuSheet = false },
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                    contentColor = MaterialTheme.colorScheme.onSurface
                ) {
                    TrackOptionsSheetContent(
                        track = state.currentTrack,
                        heroUrl = heroUrl,
                        state = state,
                        settings = settings,
                        isCurrentDownloaded = isCurrentDownloaded,
                        currentDownloadProgress = currentDownloadProgress,
                        onDownload = {
                            state.currentTrack?.let(onDownloadCurrent)
                            showMoreMenuSheet = false
                        },
                        onOpenEqualizer = {
                            showMoreMenuSheet = false
                            onOpenEqualizer()
                        },
                        onOpenLyricsSettings = {
                            showMoreMenuSheet = false
                            onOpenLyricsSettings()
                        },
                        onSetSleepTimer = onSetSleepTimer,
                        onPlaybackSpeedChange = onPlaybackSpeedChange,
                        onShare = {
                            showMoreMenuSheet = false
                            state.currentTrack?.let { t ->
                                ShareLinkUtils.shareLink(context, t.title, ShareLinkUtils.trackUrl(t.id, settings.shareYoutubeLinks))
                            }
                        }
                    )
                }
            }

            // Comments Bottom Sheet
            if (showCommentsSheet) {
                ModalBottomSheet(
                    onDismissRequest = { showCommentsSheet = false },
                    containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.96f),
                    contentColor = MaterialTheme.colorScheme.onSurface
                ) {
                    CommentsSheetContent(
                        watchState = watchState,
                        onRetry = onLoadComments
                    )
                }
            }
        }
    }
}

@Composable
private fun BottomSheetTabBar(
    activeTab: BottomSheetTab,
    expanded: Boolean,
    onSelectTab: (BottomSheetTab) -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        BottomSheetTab.entries.forEach { tab ->
            val selected = expanded && activeTab == tab
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable { onSelectTab(tab) }
                    .padding(vertical = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = tab.label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                    letterSpacing = 0.8.sp,
                    color = if (selected || !expanded) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
                Spacer(modifier = Modifier.height(5.dp))
                Box(
                    modifier = Modifier
                        .width(44.dp)
                        .height(2.5.dp)
                        .clip(CircleShape)
                        .background(if (selected) accent else Color.Transparent)
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class, ExperimentalFoundationApi::class)
@Composable
private fun PlayerControlsPane(
    state: PlayerUiState,
    watchState: TrackWatchUiState,
    heroUrl: String?,
    settings: AppSettings,
    isCurrentDownloaded: Boolean,
    currentDownloadProgress: Float?,
    onToggleLike: () -> Unit,
    onToggleDislike: () -> Unit,
    onOpenLyricsTab: () -> Unit,
    onOpenComments: () -> Unit,
    onShare: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onSeekTo: (Long) -> Unit,
    onSkipNext: () -> Unit,
    onSkipPrev: () -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onRetry: () -> Unit,
    onDownloadCurrent: (Track) -> Unit,
    modifier: Modifier = Modifier
) {
    val track = state.currentTrack
    val accent = MaterialTheme.colorScheme.primary
    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }

    val duration = state.durationMs.coerceAtLeast(1L)
    val liveFraction = (state.positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
    val sliderValue = if (dragging) dragFraction else liveFraction
    val displayedMs = if (dragging) (dragFraction * duration).toLong() else state.positionMs

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        GlassSurface(
            modifier = Modifier
                .widthIn(max = 340.dp)
                .fillMaxWidth(0.88f)
                .aspectRatio(1f)
                .pointerInput(track?.id) {
                    var artDrag = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { artDrag = 0f },
                        onHorizontalDrag = { _, delta -> artDrag += delta },
                        onDragEnd = {
                            if (artDrag < -80f) onSkipNext()
                            else if (artDrag > 80f) onSkipPrev()
                            artDrag = 0f
                        }
                    )
                },
            shape = RoundedCornerShape(16.dp),
            borderWidth = 0.75.dp
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                if (!heroUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = heroUrl,
                        contentDescription = track?.title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        imageVector = Icons.Rounded.MusicNote,
                        contentDescription = null,
                        modifier = Modifier.size(80.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (settings.showVisualizer) {
            Spacer(modifier = Modifier.height(12.dp))
            AudioVisualizer(
                isPlaying = state.isPlaying,
                accentColor = Color.White.copy(alpha = 0.65f)
            )
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Song Title & Artist (matching Screenshot 5)
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = track?.title ?: "Not playing",
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = track?.artist?.ifBlank { "YouTube Music" } ?: "",
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Spacer(modifier = Modifier.height(14.dp))

        // Screenshot 5 Pill Action Bar: [ 👍 Like | 👎 ] [ ❝ Lyrics ] [ 💬 Comments ] [ ⬇ Download ] [ ↗ Share ]
        LazyRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // 1. Combined Like / Dislike frosted pill
            item {
                val isLiked = watchState.rating == SongRating.LIKE
                val isDisliked = watchState.rating == SongRating.DISLIKE
                NormalBlurPill {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.height(38.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxHeight()
                                .clickable(onClick = onToggleLike)
                                .padding(start = 14.dp, end = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = if (isLiked) Icons.Rounded.ThumbUp else Icons.Outlined.ThumbUp,
                                contentDescription = "Like",
                                tint = if (isLiked) accent else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = watchState.likeCountText ?: if (isLiked) "Liked" else "Like",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                        Box(
                            modifier = Modifier
                                .width(1.dp)
                                .height(20.dp)
                                .background(Color.White.copy(alpha = 0.16f))
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .clickable(onClick = onToggleDislike)
                                .padding(horizontal = 13.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isDisliked) Icons.Rounded.ThumbDown else Icons.Outlined.ThumbDown,
                                contentDescription = "Dislike",
                                tint = if (isDisliked) accent else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            // 2. Lyrics quick pill
            item {
                ActionGlassPill(
                    icon = Icons.Rounded.FormatQuote,
                    label = "Lyrics",
                    onClick = onOpenLyricsTab
                )
            }

            // 3. Comments pill
            item {
                ActionGlassPill(
                    icon = Icons.Outlined.ChatBubbleOutline,
                    label = watchState.commentCountText ?: "Comments",
                    onClick = onOpenComments
                )
            }

            // 4. Download / Offline pill (hidden for live broadcasts)
            if (track != null && !state.isLive) {
                item {
                    when {
                        currentDownloadProgress != null -> {
                            NormalBlurPill {
                                Row(
                                    modifier = Modifier
                                        .height(38.dp)
                                        .padding(horizontal = 14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    CircularProgressIndicator(
                                        progress = { currentDownloadProgress },
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = accent
                                    )
                                    Text(
                                        text = "${(currentDownloadProgress * 100).toInt()}%",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                            }
                        }
                        isCurrentDownloaded -> {
                            ActionGlassPill(
                                icon = Icons.Rounded.CheckCircle,
                                label = "Saved",
                                iconTint = accent,
                                onClick = {}
                            )
                        }
                        else -> {
                            ActionGlassPill(
                                icon = Icons.Rounded.Download,
                                label = "Save",
                                onClick = { onDownloadCurrent(track) }
                            )
                        }
                    }
                }
            }

            // 5. Share pill
            item {
                ActionGlassPill(
                    icon = Icons.Rounded.Share,
                    label = "Share",
                    onClick = onShare
                )
            }
        }

        if (state.error != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = state.error,
                    color = accent,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f),
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                TextButton(onClick = onRetry) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null)
                    Text("Retry")
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        if (state.isLive) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFE53935).copy(alpha = 0.85f))
            )
            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFF453A))
                    )
                    Text(
                        text = "LIVE",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFFF6961)
                    )
                }
                Text(
                    text = state.codecLabel.ifBlank { "LIVE • HLS" },
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.72f)
                )
            }
        } else {
            // Apple Music / Screenshot 3 clean slim capsule progress bar (no bulky vertical M3 thumb)
            AppleGlassScrubber(
                fraction = sliderValue,
                onScrubStart = { f ->
                    dragging = true
                    dragFraction = f
                },
                onScrub = { f ->
                    dragging = true
                    dragFraction = f
                },
                onScrubEnd = { f ->
                    dragging = false
                    onSeekTo((f * duration).toLong())
                }
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = formatMillis(displayedMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.72f)
                )
                Text(
                    text = formatMillis(state.durationMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = Color.White.copy(alpha = 0.72f)
                )
            }
        }

        Spacer(modifier = Modifier.height(18.dp))

        // Clean 5-button white transport controls:
        // [ Prev ]  [ -5s ]  [ Pause / Play ]  [ +10s ]  [ Next ]
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onSkipPrev),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipPrevious,
                    contentDescription = "Previous song",
                    tint = Color.White.copy(alpha = 0.92f),
                    modifier = Modifier.size(32.dp)
                )
            }

            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(CircleShape)
                    .alpha(if (state.isLive) 0.32f else 1.0f)
                    .then(
                        if (state.isLive) {
                            Modifier
                        } else {
                            Modifier.combinedClickable(
                                onClick = { onSeekTo((state.positionMs - 5_000L).coerceAtLeast(0L)) },
                                onLongClick = onSkipPrev
                            )
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.FastRewind,
                    contentDescription = "Rewind 5 seconds (hold for previous)",
                    tint = Color.White,
                    modifier = Modifier.size(34.dp)
                )
            }

            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onTogglePlayPause),
                contentAlignment = Alignment.Center
            ) {
                if (state.isBuffering) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(34.dp),
                        color = Color.White,
                        strokeWidth = 3.dp
                    )
                } else {
                    Icon(
                        imageVector = if (state.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (state.isPlaying) "Pause" else "Play",
                        tint = Color.White,
                        modifier = Modifier.size(48.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(CircleShape)
                    .alpha(if (state.isLive) 0.32f else 1.0f)
                    .then(
                        if (state.isLive) {
                            Modifier
                        } else {
                            Modifier.combinedClickable(
                                onClick = {
                                    val maxDur = state.durationMs.coerceAtLeast(0L)
                                    val target = if (maxDur > 0L) (state.positionMs + 10_000L).coerceAtMost(maxDur) else state.positionMs + 10_000L
                                    onSeekTo(target)
                                },
                                onLongClick = onSkipNext
                            )
                        }
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.FastForward,
                    contentDescription = "Forward 10 seconds (hold for next)",
                    tint = Color.White,
                    modifier = Modifier.size(34.dp)
                )
            }

            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onSkipNext),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.SkipNext,
                    contentDescription = "Next song",
                    tint = Color.White.copy(alpha = 0.92f),
                    modifier = Modifier.size(32.dp)
                )
            }
        }
    }
}

@Composable
private fun AppleGlassScrubber(
    fraction: Float,
    onScrubStart: (Float) -> Unit,
    onScrub: (Float) -> Unit,
    onScrubEnd: (Float) -> Unit
) {
    var widthPx by remember { mutableIntStateOf(1) }
    var activeDrag by remember { mutableStateOf(false) }
    var currentFrac by remember { mutableFloatStateOf(fraction) }
    val barHeight by animateDpAsState(
        targetValue = if (activeDrag) 9.dp else 5.5.dp,
        animationSpec = tween(150),
        label = "scrubber_height"
    )
    val latestOnScrubStart by rememberUpdatedState(onScrubStart)
    val latestOnScrub by rememberUpdatedState(onScrub)
    val latestOnScrubEnd by rememberUpdatedState(onScrubEnd)

    val displayFraction = (if (activeDrag) currentFrac else fraction).coerceIn(0f, 1f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(30.dp)
            .onSizeChanged { widthPx = it.width.coerceAtLeast(1) }
            .pointerInput(Unit) {
                detectTapGestures { offset ->
                    val f = (offset.x / widthPx.toFloat()).coerceIn(0f, 1f)
                    latestOnScrubEnd(f)
                }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        activeDrag = true
                        val f = (offset.x / widthPx.toFloat()).coerceIn(0f, 1f)
                        currentFrac = f
                        latestOnScrubStart(f)
                    },
                    onDragEnd = {
                        activeDrag = false
                        latestOnScrubEnd(currentFrac)
                    },
                    onDragCancel = {
                        activeDrag = false
                        latestOnScrubEnd(currentFrac)
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val f = (change.position.x / widthPx.toFloat()).coerceIn(0f, 1f)
                        currentFrac = f
                        latestOnScrub(f)
                    }
                )
            },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(barHeight)
                .clip(CircleShape)
                .background(Color.White.copy(alpha = 0.24f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(displayFraction.coerceAtLeast(0.005f))
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(Color.White.copy(alpha = if (activeDrag) 1f else 0.90f))
            )
        }
    }
}

@Composable
private fun NormalBlurPill(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    content: @Composable () -> Unit
) {
    val isLight = LocalGlassTokens.current.isLight
    val baseTint = if (isLight) Color.White.copy(alpha = 0.56f) else Color.Black.copy(alpha = 0.22f)
    val frostOverlay = if (isLight) Color.Black.copy(alpha = 0.04f) else Color.White.copy(alpha = 0.12f)
    val edgeColor = if (isLight) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.09f)
    Box(
        modifier = modifier
            .clip(CircleShape)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .background(baseTint)
            .background(frostOverlay)
            .border(width = 0.5.dp, color = edgeColor, shape = CircleShape)
    ) {
        content()
    }
}

@Composable
private fun ActionGlassPill(
    icon: ImageVector,
    label: String,
    iconTint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    NormalBlurPill(onClick = onClick) {
        Row(
            modifier = Modifier
                .height(38.dp)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconTint,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun TrackOptionsSheetContent(
    track: Track?,
    heroUrl: String?,
    state: PlayerUiState,
    settings: AppSettings,
    isCurrentDownloaded: Boolean,
    currentDownloadProgress: Float?,
    onDownload: () -> Unit,
    onOpenEqualizer: () -> Unit,
    onOpenLyricsSettings: () -> Unit,
    onSetSleepTimer: (Int) -> Unit,
    onPlaybackSpeedChange: (Float) -> Unit,
    onShare: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(bottom = 18.dp)
    ) {
        if (track != null) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    if (!heroUrl.isNullOrBlank()) {
                        AsyncImage(
                            model = heroUrl,
                            contentDescription = track.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(Icons.Rounded.MusicNote, contentDescription = null)
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = track.title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    val meta = listOfNotNull(
                        track.artist.takeIf { it.isNotBlank() },
                        state.codecLabel.takeIf { it.isNotBlank() }
                    ).joinToString(" • ")
                    Text(
                        text = meta,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
        }

        SheetOptionRow(
            icon = if (isCurrentDownloaded) Icons.Rounded.CheckCircle else Icons.Rounded.Download,
            label = when {
                state.isLive -> "Downloads unavailable for live streams"
                currentDownloadProgress != null -> "Downloading (${(currentDownloadProgress * 100).toInt()}%)"
                isCurrentDownloaded -> "Downloaded for offline playback"
                else -> "Download song"
            },
            iconTint = if (isCurrentDownloaded) accent else MaterialTheme.colorScheme.onSurface.copy(alpha = if (state.isLive) 0.45f else 1f),
            onClick = { if (!state.isLive && !isCurrentDownloaded && currentDownloadProgress == null) onDownload() }
        )

        SheetOptionRow(
            icon = Icons.Rounded.Equalizer,
            label = if (settings.eqEnabled) "Equalizer & Sound (On)" else "Equalizer & Sound",
            iconTint = if (settings.eqEnabled) accent else MaterialTheme.colorScheme.onSurface,
            onClick = onOpenEqualizer
        )

        SheetOptionRow(
            icon = Icons.Rounded.Lyrics,
            label = "Lyrics settings (source, translation, romanization)",
            onClick = onOpenLyricsSettings
        )

        SheetOptionRow(
            icon = Icons.Rounded.Share,
            label = "Share",
            onClick = onShare
        )

        // Sleep timer quick chips
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Bedtime,
                    contentDescription = null,
                    tint = if (state.sleepTimerRemainingMs != null) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = if (state.sleepTimerRemainingMs != null) {
                        "Sleep timer (${(state.sleepTimerRemainingMs / 60_000L) + 1}m left)"
                    } else {
                        "Sleep timer"
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf(0, 15, 30, 45, 60)) { mins ->
                    FilterChip(
                        selected = (mins == 0 && state.sleepTimerRemainingMs == null),
                        onClick = { onSetSleepTimer(mins) },
                        label = { Text(if (mins == 0) "Off" else "${mins}m") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = accent,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }
        }

        // Playback speed quick chips
        Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Rounded.Speed,
                    contentDescription = null,
                    tint = if (settings.playbackSpeed != 1.0f) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = "Playback speed (${"%.2fx".format(settings.playbackSpeed)})",
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Medium
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)) { spd ->
                    FilterChip(
                        selected = kotlin.math.abs(settings.playbackSpeed - spd) < 0.03f,
                        onClick = { onPlaybackSpeedChange(spd) },
                        label = { Text("${spd}x") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = accent,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }
        }
    }
}

@Composable
private fun SheetOptionRow(
    icon: ImageVector,
    label: String,
    iconTint: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(16.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun CommentsSheetContent(
    watchState: TrackWatchUiState,
    onRetry: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .fillMaxHeight(0.72f)
            .navigationBarsPadding()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = if (!watchState.commentCountText.isNullOrBlank()) {
                    "Comments • ${watchState.commentCountText}"
                } else {
                    "Comments"
                },
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
        }
        HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

        when {
            watchState.commentsLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = accent)
                }
            }
            watchState.commentsError != null -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(watchState.commentsError, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(10.dp))
                    Button(
                        onClick = onRetry,
                        colors = ButtonDefaults.buttonColors(containerColor = accent)
                    ) { Text("Retry") }
                }
            }
            watchState.comments.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        text = "No comments available for this track.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 18.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    items(watchState.comments, key = { it.id }) { comment ->
                        CommentItemRow(comment)
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentItemRow(comment: SongComment) {
    Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            if (!comment.avatarUrl.isNullOrBlank()) {
                AsyncImage(
                    model = comment.avatarUrl,
                    contentDescription = comment.author,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Text(
                    text = comment.author.take(1).uppercase(),
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = comment.author,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (comment.publishedTime.isNotBlank()) {
                    Text(
                        text = " • ${comment.publishedTime}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                    )
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = comment.text,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (comment.likeCount.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Outlined.ThumbUp,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(13.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = comment.likeCount,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

/**
 * Better Lyrics / desktop ytm-rs karaoke view:
 * - 60fps interpolated clock for fluid word-by-word glow sweep & gentle word float
 * - Distance-graduated blur & opacity (`karaoke.rs` style) + active line scale ease
 * - Pulsing `♪` musical interlude indicators during long instrumental gaps
 * - Stacked romanization + translation captions below each line
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LyricsPane(
    track: Track?,
    positionMs: Long,
    isPlaying: Boolean,
    lyricsState: LyricsUiState,
    settings: AppSettings,
    onSeekTo: (Long) -> Unit,
    onRetry: (Track) -> Unit,
    onOffsetChange: (Long) -> Unit,
    onFontSizeChange: (LyricsFontSize) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = MaterialTheme.colorScheme.primary
    val listState = rememberLazyListState()
    val data = lyricsState.data

    // Smooth 60fps time interpolation between ExoPlayer position snapshots
    var smoothPosMs by remember(track?.id) { mutableLongStateOf(positionMs) }
    LaunchedEffect(track?.id, positionMs, isPlaying, settings.playbackSpeed) {
        smoothPosMs = positionMs
        if (!isPlaying) return@LaunchedEffect
        val basePos = positionMs
        val startNanos = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val elapsedMs = ((now - startNanos) / 1_000_000L)
            smoothPosMs = basePos + (elapsedMs * settings.playbackSpeed).toLong()
        }
    }

    // 115ms desktop LINE_OFFSET anticipation so highlights land right on the beat
    val adjustedPos = smoothPosMs + settings.lyricsOffsetMs + 115L

    val activeIdx = remember(data, adjustedPos) {
        if (data == null || !data.isSynced) {
            -1
        } else {
            data.lines.indexOfLast { it.startMs in 0..adjustedPos }
        }
    }

    LaunchedEffect(activeIdx, settings.lyricsAutoScroll) {
        if (settings.lyricsAutoScroll && activeIdx >= 0) {
            val target = (activeIdx - 1).coerceAtLeast(0)
            listState.animateScrollToItem(target)
        }
    }

    Column(modifier = modifier) {
        // Compact sync-seconds & font-size strip ONLY
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            GlassSurface(shape = CircleShape) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 4.dp)
                ) {
                    TextButton(
                        onClick = { onOffsetChange(settings.lyricsOffsetMs - 200L) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text("-0.2s", style = MaterialTheme.typography.labelMedium)
                    }
                    Text(
                        text = "%+.1fs".format(settings.lyricsOffsetMs / 1000.0),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    TextButton(
                        onClick = { onOffsetChange(settings.lyricsOffsetMs + 200L) },
                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                    ) {
                        Text("+0.2s", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                LyricsFontSize.entries.forEach { size ->
                    val selected = settings.lyricsFontSize == size
                    GlassSurface(
                        shape = CircleShape,
                        strongTint = selected,
                        modifier = Modifier.clickable { onFontSizeChange(size) }
                    ) {
                        Box(
                            modifier = Modifier
                                .background(if (selected) accent else Color.Transparent)
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = size.label.take(1),
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }

        when {
            track == null -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("Play a song to view lyrics", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            lyricsState.isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = accent)
                }
            }
            lyricsState.error != null || data == null -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = lyricsState.error ?: "No lyrics found for this song",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = { onRetry(track) },
                        colors = ButtonDefaults.buttonColors(containerColor = accent)
                    ) {
                        Text("Retry")
                    }
                }
            }
            else -> {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(horizontal = 24.dp, vertical = 22.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp)
                ) {
                    val introStart = data.lines.firstOrNull()?.startMs ?: 0L
                    if (data.isSynced && introStart >= 3000L) {
                        item(key = "intro_note") {
                            InterludeNoteIndicator(
                                active = adjustedPos in 0L until introStart
                            )
                        }
                    }

                    itemsIndexed(data.lines) { idx, line ->
                        val isActive = idx == activeIdx
                        val isPast = activeIdx >= 0 && idx < activeIdx
                        val dist = if (activeIdx < 0) 0 else abs(idx - activeIdx)
                        val fontSp = settings.lyricsFontSize.sp

                        val targetAlpha = when {
                            !data.isSynced -> 0.95f
                            activeIdx < 0 -> 0.80f
                            isActive -> 1.0f
                            dist == 1 -> if (isPast) 0.44f else 0.56f
                            else -> if (isPast) 0.25f else 0.34f
                        }
                        val targetBlur = when {
                            !data.isSynced || !settings.lyricsBlurInactive || activeIdx < 0 || isActive -> 0.dp
                            dist == 1 -> 1.0.dp
                            else -> 1.9.dp
                        }
                        val targetScale = if (data.isSynced && !isActive && activeIdx >= 0) 0.94f else 1.0f

                        val animAlpha by animateFloatAsState(
                            targetValue = targetAlpha,
                            animationSpec = tween(260, easing = FastOutSlowInEasing),
                            label = "lyr_alpha"
                        )
                        val animBlur by animateDpAsState(
                            targetValue = targetBlur,
                            animationSpec = tween(280, easing = FastOutSlowInEasing),
                            label = "lyr_blur"
                        )
                        val animScale by animateFloatAsState(
                            targetValue = targetScale,
                            animationSpec = tween(220, easing = FastOutSlowInEasing),
                            label = "lyr_scale"
                        )

                        Column(modifier = Modifier.fillMaxWidth()) {
                            val lineMod = Modifier
                                .fillMaxWidth()
                                .graphicsLayer {
                                    scaleX = animScale
                                    scaleY = animScale
                                    transformOrigin = TransformOrigin(0f, 0.5f)
                                    alpha = animAlpha
                                }
                                .clip(RoundedCornerShape(10.dp))
                                .clickable(enabled = data.isSynced && line.startMs >= 0L) {
                                    onSeekTo(line.startMs)
                                }
                                .let { m ->
                                    if (animBlur > 0.1.dp && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                        m.blur(animBlur)
                                    } else {
                                        m
                                    }
                                }
                                .padding(vertical = 4.dp)

                            Column(modifier = lineMod) {
                                if (data.isSynced && isActive) {
                                    KaraokeSweepLine(
                                        text = line.text,
                                        lineStartMs = line.startMs,
                                        lineEndMs = line.endMs,
                                        words = line.words,
                                        posMs = adjustedPos,
                                        fontSp = fontSp + 3
                                    )
                                } else {
                                    Text(
                                        text = line.text,
                                        fontSize = fontSp.sp,
                                        lineHeight = (fontSp + 10).sp,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White
                                    )
                                }
                                if (!line.romanized.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.height(5.dp))
                                    Box(
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .background(Color.White.copy(alpha = if (isActive) 0.11f else 0.06f))
                                            .padding(horizontal = 8.dp, vertical = 3.dp)
                                    ) {
                                        Text(
                                            text = line.romanized,
                                            fontSize = (fontSp - 5).coerceAtLeast(13).sp,
                                            fontStyle = FontStyle.Normal,
                                            color = Color.White.copy(alpha = if (isActive) 0.78f else 0.58f)
                                        )
                                    }
                                }
                                if (!line.translated.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = line.translated,
                                        fontSize = (fontSp - 3).coerceAtLeast(14).sp,
                                        fontWeight = FontWeight.Medium,
                                        color = Color.White.copy(alpha = if (isActive) 0.90f else 0.72f)
                                    )
                                }
                            }

                            // Show pulsing ♪ interlude indicator between lyrics when there's a long instrumental break
                            val nextStart = data.lines.getOrNull(idx + 1)?.startMs
                            val gapStart = line.endMs.takeIf { it > line.startMs } ?: (line.startMs + 2500L)
                            if (data.isSynced && nextStart != null && nextStart - gapStart >= 3500L && idx == activeIdx && adjustedPos >= gapStart - 200L) {
                                Spacer(modifier = Modifier.height(16.dp))
                                InterludeNoteIndicator(active = adjustedPos in gapStart until nextStart)
                            }
                        }
                    }

                    item {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Lyrics via ${data.sourceName}" + if (data.isSynced) " • Tap any line to seek" else "",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White.copy(alpha = 0.50f)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun KaraokeSweepLine(
    text: String,
    lineStartMs: Long,
    lineEndMs: Long,
    words: List<LyricsWord>,
    posMs: Long,
    fontSp: Int
) {
    val timedWords = remember(text, lineStartMs, lineEndMs, words) {
        if (words.isNotEmpty()) {
            words
        } else {
            val rawTokens = text.split(Regex("\\s+")).filter { it.isNotEmpty() }
            if (rawTokens.isEmpty()) {
                emptyList()
            } else {
                val safeEnd = (if (lineEndMs > lineStartMs + 400L) lineEndMs else lineStartMs + 4200L)
                // Pro-rate word timings by character length, finishing gently before end of line
                val activeSpan = ((safeEnd - lineStartMs) * 0.86).toLong().coerceAtLeast(350L)
                val totalChars = rawTokens.sumOf { it.length.coerceAtLeast(1) }.toFloat()
                var cur = lineStartMs
                rawTokens.map { token ->
                    val share = ((token.length.coerceAtLeast(1) / totalChars) * activeSpan).toLong().coerceAtLeast(80L)
                    val wEnd = (cur + share).coerceAtMost(safeEnd)
                    LyricsWord(startMs = cur, endMs = wEnd, text = token).also { cur = wEnd }
                }
            }
        }
    }

    FlowRow(
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        for (word in timedWords) {
            val dur = (word.endMs - word.startMs).coerceAtLeast(140L).toFloat()
            val lead = dur * 0.10f
            val sweepDur = dur * 1.35f
            val rawP = ((posMs - (word.startMs - lead)) / sweepDur).coerceIn(0f, 1f)
            val easedP = rawP * rawP * (3f - 2f * rawP)

            val wordFloatDp = if (rawP > 0f && rawP < 1f) {
                (-2.2f * kotlin.math.sin(rawP * Math.PI).toFloat()).dp
            } else {
                0.dp
            }

            val wordBrush = when {
                easedP >= 0.99f -> Brush.horizontalGradient(listOf(Color.White, Color.White))
                easedP <= 0.01f -> Brush.horizontalGradient(
                    listOf(Color.White.copy(alpha = 0.42f), Color.White.copy(alpha = 0.42f))
                )
                else -> {
                    val litStop = (easedP - 0.14f).coerceIn(0f, 1f)
                    val dimStop = (easedP + 0.14f).coerceIn(0f, 1f)
                    Brush.horizontalGradient(
                        0.0f to Color.White,
                        litStop to Color.White,
                        dimStop to Color.White.copy(alpha = 0.42f),
                        1.0f to Color.White.copy(alpha = 0.42f)
                    )
                }
            }

            Text(
                text = word.text,
                modifier = Modifier.graphicsLayer {
                    translationY = wordFloatDp.toPx()
                },
                style = TextStyle(
                    brush = wordBrush,
                    fontSize = fontSp.sp,
                    lineHeight = (fontSp + 10).sp,
                    fontWeight = FontWeight.Bold,
                    shadow = Shadow(
                        color = Color.White.copy(alpha = 0.55f * easedP),
                        blurRadius = 18f * easedP
                    )
                )
            )
        }
    }
}

@Composable
private fun InterludeNoteIndicator(active: Boolean) {
    val infinite = rememberInfiniteTransition(label = "interlude_note")
    val pulse by infinite.animateFloat(
        initialValue = 0.45f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = AnimRepeatMode.Reverse
        ),
        label = "note_pulse"
    )
    val lift by infinite.animateFloat(
        initialValue = 0f,
        targetValue = -4f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = AnimRepeatMode.Reverse
        ),
        label = "note_lift"
    )
    Icon(
        imageVector = Icons.Rounded.MusicNote,
        contentDescription = "Instrumental interlude",
        tint = Color.White.copy(alpha = if (active) pulse else 0.45f),
        modifier = Modifier
            .size(22.dp)
            .graphicsLayer {
                translationY = if (active) lift else 0f
            }
    )
}
