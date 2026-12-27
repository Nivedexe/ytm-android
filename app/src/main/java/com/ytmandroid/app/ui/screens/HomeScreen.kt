package com.ytmandroid.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.ytmandroid.app.data.api.ArtworkUtils
import com.ytmandroid.app.data.auth.GoogleSession
import com.ytmandroid.app.data.model.BrowseTarget
import com.ytmandroid.app.data.model.CardItem
import com.ytmandroid.app.data.model.Chip
import com.ytmandroid.app.data.model.Track
import com.ytmandroid.app.ui.HomeUiState
import com.ytmandroid.app.ui.components.AccountAvatarButton
import com.ytmandroid.app.ui.components.GlassSurface
import com.ytmandroid.app.ui.components.MediaCard
import com.ytmandroid.app.ui.components.TrackRow
import com.ytmandroid.app.ui.theme.LocalGlassTokens

@Composable
fun HomeScreen(
    state: HomeUiState,
    session: GoogleSession?,
    currentTrackId: String?,
    downloadedIds: Set<String>,
    downloadProgress: Map<String, Float>,
    highResArtwork: Boolean,
    hideExplicit: Boolean,
    onOpenAccount: () -> Unit,
    onOpenHistory: () -> Unit,
    onSelectChip: (String?) -> Unit,
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onPlayTrack: (Track) -> Unit,
    onPlayAll: (List<Track>) -> Unit,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onDownloadTrack: (Track) -> Unit,
    onDeleteDownload: (String) -> Unit,
    onOpenTarget: (BrowseTarget) -> Unit,
    modifier: Modifier = Modifier,
    showInlineHeader: Boolean = true,
    hiddenSections: Set<String> = emptySet(),
    onHideSection: (String) -> Unit = {}
) {
    val accent = MaterialTheme.colorScheme.primary

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWide = maxWidth >= 600.dp
        val cardWidth = if (isWide) 172.dp else 148.dp
        val songPageWidth = if (isWide) 356.dp else (maxWidth - 44.dp).coerceIn(280.dp, 350.dp)

        when {
            state.isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = accent)
                }
            }
            state.error != null && state.shelves.isEmpty() -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = state.error,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = onRetry,
                        colors = ButtonDefaults.buttonColors(containerColor = accent)
                    ) {
                        Text("Retry")
                    }
                }
            }
            else -> {
                var shownSpeedDial = false
                val listState = rememberLazyListState()
                val shouldAutoLoadMore by remember(state.continuation, state.isLoadingMore) {
                    derivedStateOf {
                        if (state.continuation == null || state.isLoadingMore) return@derivedStateOf false
                        val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                        val total = listState.layoutInfo.totalItemsCount
                        total > 0 && lastVisible >= total - 3
                    }
                }
                LaunchedEffect(shouldAutoLoadMore, state.shelves.size) {
                    if (shouldAutoLoadMore || (state.shelves.size < 4 && state.continuation != null && !state.isLoadingMore)) {
                        onLoadMore()
                    }
                }
                val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                val headerTopReserve = if (showInlineHeader) {
                    0.dp
                } else {
                    statusTop + if (state.chips.isNotEmpty()) 104.dp else 56.dp
                }
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(
                        top = headerTopReserve,
                        bottom = if (isWide) 96.dp else 104.dp
                    )
                ) {
                    if (showInlineHeader) {
                        item {
                            HomeTopGlassOverlay(
                                chips = state.chips,
                                session = session,
                                useBackdropBlur = false,
                                onOpenHistory = onOpenHistory,
                                onOpenAccount = onOpenAccount,
                                onSelectChip = onSelectChip
                            )
                        }
                    }

                    for (shelf in state.shelves) {
                        if (shelf.title in hiddenSections) continue
                        val visibleSongs = if (hideExplicit) shelf.songs.filterNot { it.explicit } else shelf.songs
                        if (visibleSongs.isEmpty() && shelf.cards.isEmpty()) continue

                        val isSpeedDialShelf = !shownSpeedDial &&
                            shelf.cards.size >= 6 &&
                            (shelf.title.contains("speed dial", ignoreCase = true) ||
                                shelf.title.contains("listen again", ignoreCase = true) ||
                                shelf.title.contains("mixed", ignoreCase = true))
                        if (isSpeedDialShelf) shownSpeedDial = true

                        item(key = "header_${shelf.title}") {
                            var menuExpanded by remember { mutableStateOf(false) }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 16.dp, end = 8.dp, top = 20.dp, bottom = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    if (!shelf.strapline.isNullOrBlank()) {
                                        Text(
                                            text = shelf.strapline.uppercase(),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Text(
                                        text = shelf.title,
                                        style = MaterialTheme.typography.titleLarge,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    if (visibleSongs.isNotEmpty()) {
                                        val isLight = LocalGlassTokens.current.isLight
                                        val baseTint = if (isLight) Color.White.copy(alpha = 0.56f) else Color.Black.copy(alpha = 0.22f)
                                        val frostOverlay = if (isLight) Color.Black.copy(alpha = 0.04f) else Color.White.copy(alpha = 0.12f)
                                        val edgeColor = if (isLight) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.09f)
                                        Box(
                                            modifier = Modifier
                                                .clip(CircleShape)
                                                .clickable { onPlayAll(visibleSongs) }
                                                .background(baseTint)
                                                .background(frostOverlay)
                                                .border(width = 0.5.dp, color = edgeColor, shape = CircleShape)
                                                .padding(horizontal = 14.dp, vertical = 6.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Text(
                                                text = "Play all",
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = FontWeight.Medium,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                    Box {
                                        IconButton(
                                            onClick = { menuExpanded = true },
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.MoreVert,
                                                contentDescription = "Section options",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = menuExpanded,
                                            onDismissRequest = { menuExpanded = false }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("Hide this section") },
                                                leadingIcon = {
                                                    Icon(Icons.Rounded.VisibilityOff, contentDescription = null)
                                                },
                                                onClick = {
                                                    menuExpanded = false
                                                    onHideSection(shelf.title)
                                                }
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (visibleSongs.isNotEmpty()) {
                            // 4-row paged horizontal song columns just like Screenshot 2!
                            val pages = visibleSongs.chunked(4)
                            item(key = "songs_${shelf.title}") {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 8.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(pages) { pageTracks ->
                                        Column(modifier = Modifier.width(songPageWidth)) {
                                            for (track in pageTracks) {
                                                val isPlayingTrack = track.id == currentTrackId
                                                val rowMod = if (isPlayingTrack) {
                                                    Modifier
                                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                                        .clip(RoundedCornerShape(12.dp))
                                                        .background(Color.White.copy(alpha = 0.09f))
                                                } else {
                                                    Modifier
                                                }
                                                TrackRow(
                                                    track = track,
                                                    isCurrent = isPlayingTrack,
                                                    highResArtwork = highResArtwork,
                                                    isDownloaded = track.id in downloadedIds,
                                                    downloadProgress = downloadProgress[track.id],
                                                    compactPadding = true,
                                                    onClick = { onPlayTrack(track) },
                                                    onPlayNext = { onPlayNext(track) },
                                                    onAddToQueue = { onAddToQueue(track) },
                                                    onDownload = { onDownloadTrack(track) },
                                                    onDeleteDownload = { onDeleteDownload(track.id) },
                                                    modifier = rowMod
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        } else if (isSpeedDialShelf) {
                            val gridCols = if (isWide) 6 else 3
                            val gridCards = shelf.cards.take(if (isWide) 12 else 6)
                            val rows = gridCards.chunked(gridCols)
                            item(key = "speeddial_${shelf.title}") {
                                Column(
                                    modifier = Modifier.padding(horizontal = 14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    for (rowCards in rows) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            for (card in rowCards) {
                                                SpeedDialTile(
                                                    card = card,
                                                    highResArtwork = highResArtwork,
                                                    onClick = { onOpenTarget(card.target) },
                                                    modifier = Modifier.weight(1f)
                                                )
                                            }
                                            repeat(gridCols - rowCards.size) {
                                                Spacer(modifier = Modifier.weight(1f))
                                            }
                                        }
                                    }
                                }
                            }
                        } else {
                            item(key = "cards_${shelf.title}") {
                                LazyRow(
                                    contentPadding = PaddingValues(horizontal = 12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    items(shelf.cards) { card ->
                                        MediaCard(
                                            card = card,
                                            width = cardWidth,
                                            highResArtwork = highResArtwork,
                                            onClick = { onOpenTarget(card.target) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    if (state.isLoadingMore) {
                        item(key = "loading_more_footer") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 18.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                CircularProgressIndicator(
                                    color = accent,
                                    modifier = Modifier.size(24.dp),
                                    strokeWidth = 2.5.dp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SpeedDialTile(
    card: CardItem,
    highResArtwork: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val thumbUrl = remember(card.thumbnailUrl, highResArtwork) {
        ArtworkUtils.upgradeThumbnail(card.thumbnailUrl, targetPx = 544, highResEnabled = highResArtwork)
    }
    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(onClick = onClick)
    ) {
        if (!thumbUrl.isNullOrBlank()) {
            AsyncImage(
                model = thumbUrl,
                contentDescription = card.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                modifier = Modifier.align(Alignment.Center),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomStart)
                .background(
                    Brush.verticalGradient(
                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                    )
                )
                .padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = card.title,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    color = Color.White,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.85f),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

/**
 * Floating iOS 26 Liquid Glass Home header + mood/genre chips.
 * Positioned as a sibling OVER `Modifier.haze(...)` on phones so scrolling album covers
 * bend and refract cleanly underneath every pill and circular button.
 */
@Composable
fun HomeTopGlassOverlay(
    chips: List<Chip>,
    session: GoogleSession?,
    useBackdropBlur: Boolean,
    onOpenHistory: () -> Unit,
    onOpenAccount: () -> Unit,
    onSelectChip: (String?) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = MaterialTheme.colorScheme.primary
    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 14.dp, end = 14.dp, top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            GlassSurface(
                shape = CircleShape,
                useBackdropBlur = useBackdropBlur,
                refractionStrength = 0.80f
            ) {
                Row(
                    modifier = Modifier.padding(start = 6.dp, end = 14.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFF272A)),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(15.dp)
                                .clip(CircleShape)
                                .border(1.4.dp, Color.White, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(11.dp)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Music",
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = (-0.4).sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                GlassSurface(
                    shape = CircleShape,
                    useBackdropBlur = useBackdropBlur,
                    refractionStrength = 0.88f,
                    modifier = Modifier
                        .size(40.dp)
                        .clickable(onClick = onOpenHistory)
                ) {
                    Box(
                        modifier = Modifier.fillMaxSize(),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.History,
                            contentDescription = "History",
                            tint = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                AccountAvatarButton(
                    session = session,
                    onClick = onOpenAccount,
                    useBackdropBlur = useBackdropBlur,
                    modifier = Modifier.size(40.dp)
                )
            }
        }

        if (chips.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(chips) { chip ->
                    GlassSurface(
                        shape = CircleShape,
                        strongTint = chip.selected,
                        useBackdropBlur = useBackdropBlur,
                        refractionStrength = 0.85f,
                        modifier = Modifier.clickable { onSelectChip(chip.params) }
                    ) {
                        Box(
                            modifier = Modifier
                                .background(
                                    if (chip.selected) accent.copy(alpha = 0.44f) else Color.Transparent
                                )
                                .padding(horizontal = 16.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = chip.title,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (chip.selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (chip.selected) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }
        }
    }
}
