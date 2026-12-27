package com.ytmandroid.app.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shuffle
import android.graphics.Color as AndroidColor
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.ytmandroid.app.data.api.ArtworkUtils
import com.ytmandroid.app.data.api.ShareLinkUtils
import com.ytmandroid.app.data.model.BrowseTarget
import com.ytmandroid.app.data.model.Track
import com.ytmandroid.app.ui.DetailContent
import com.ytmandroid.app.ui.DetailUiState
import com.ytmandroid.app.ui.components.GlassSurface
import com.ytmandroid.app.ui.components.MediaCard
import com.ytmandroid.app.ui.components.TrackRow
import com.ytmandroid.app.ui.theme.LocalGlassTokens

@Composable
fun DetailScreen(
    state: DetailUiState,
    currentTrackId: String?,
    downloadedIds: Set<String>,
    downloadProgress: Map<String, Float>,
    highResArtwork: Boolean,
    onBack: () -> Unit,
    onRetry: () -> Unit,
    onPlayTracks: (List<Track>, Int, Boolean) -> Unit,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onDownloadTrack: (Track, String?) -> Unit,
    onDeleteDownload: (String) -> Unit,
    onOpenTarget: (BrowseTarget) -> Unit,
    modifier: Modifier = Modifier,
    showInlineHeader: Boolean = true
) {
    val accent = MaterialTheme.colorScheme.primary
    val topReserve = if (showInlineHeader) {
        0.dp
    } else {
        WindowInsets.statusBars.asPaddingValues().calculateTopPadding() + 56.dp
    }

    Column(modifier = modifier.fillMaxSize()) {
        if (showInlineHeader) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                }
                val title = when (val c = state.content) {
                    is DetailContent.Collection -> c.page.title
                    is DetailContent.Artist -> c.page.name
                    is DetailContent.Explore -> c.page.title
                    null -> (state.target as? BrowseTarget.Explore)?.title.orEmpty()
                }
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        when {
            state.isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = accent)
                }
            }
            state.error != null -> {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(state.error, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(modifier = Modifier.height(12.dp))
                    Button(
                        onClick = onRetry,
                        colors = ButtonDefaults.buttonColors(containerColor = accent)
                    ) {
                        Text("Retry")
                    }
                }
            }
            state.content is DetailContent.Explore -> {
                val page = state.content.page
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val isWide = maxWidth >= 600.dp
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = topReserve, bottom = 104.dp)
                    ) {
                        for (shelf in page.shelves) {
                            if (shelf.songs.isEmpty() && shelf.cards.isEmpty()) continue
                            item {
                                Text(
                                    text = shelf.title,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(
                                        start = 16.dp,
                                        end = 16.dp,
                                        top = 18.dp,
                                        bottom = 8.dp
                                    )
                                )
                            }
                            if (shelf.songs.isNotEmpty()) {
                                itemsIndexed(shelf.songs) { idx, track ->
                                    TrackRow(
                                        track = track,
                                        isCurrent = track.id == currentTrackId,
                                        highResArtwork = highResArtwork,
                                        isDownloaded = track.id in downloadedIds,
                                        downloadProgress = downloadProgress[track.id],
                                        onClick = { onPlayTracks(shelf.songs, idx, false) },
                                        onPlayNext = { onPlayNext(track) },
                                        onAddToQueue = { onAddToQueue(track) },
                                        onDownload = { onDownloadTrack(track, null) },
                                        onDeleteDownload = { onDeleteDownload(track.id) }
                                    )
                                }
                            } else {
                                item {
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        items(shelf.cards) { card ->
                                            MediaCard(
                                                card = card,
                                                width = if (isWide) 172.dp else 148.dp,
                                                highResArtwork = highResArtwork,
                                                onClick = { onOpenTarget(card.target) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
            state.content is DetailContent.Collection -> {
                val page = state.content.page
                val heroUrl = remember(page.thumbnailUrl, highResArtwork) {
                    ArtworkUtils.heroArtwork(page.thumbnailUrl, highResArtwork)
                }
                val hiResPreviewUrl = remember(page.thumbnailUrl) {
                    ArtworkUtils.heroArtwork(page.thumbnailUrl, highResEnabled = true)
                }
                var showCoverPreview by remember(page.id) { mutableStateOf(false) }

                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val isWide = maxWidth >= 600.dp
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = topReserve, bottom = 104.dp)
                    ) {
                        item {
                            CollectionHeader(
                                title = page.title,
                                subtitle = page.subtitle,
                                thumbnailUrl = heroUrl,
                                isWide = isWide,
                                isRound = false,
                                canPlay = page.tracks.isNotEmpty(),
                                onPlay = { onPlayTracks(page.tracks, 0, false) },
                                onShuffle = { onPlayTracks(page.tracks, 0, true) },
                                onDownloadAll = {
                                    page.tracks.filterNot { it.id in downloadedIds }
                                        .forEach { onDownloadTrack(it, page.title) }
                                },
                                onCoverClick = if (!hiResPreviewUrl.isNullOrBlank()) {
                                    { showCoverPreview = true }
                                } else {
                                    null
                                }
                            )
                        }
                        itemsIndexed(page.tracks) { idx, track ->
                            TrackRow(
                                track = track,
                                isCurrent = track.id == currentTrackId,
                                highResArtwork = highResArtwork,
                                isDownloaded = track.id in downloadedIds,
                                downloadProgress = downloadProgress[track.id],
                                onClick = { onPlayTracks(page.tracks, idx, false) },
                                onPlayNext = { onPlayNext(track) },
                                onAddToQueue = { onAddToQueue(track) },
                                onDownload = { onDownloadTrack(track, page.title) },
                                onDeleteDownload = { onDeleteDownload(track.id) }
                            )
                        }
                    }
                }

                if (showCoverPreview && !hiResPreviewUrl.isNullOrBlank()) {
                    CoverPreviewDialog(
                        title = page.title,
                        imageUrl = hiResPreviewUrl,
                        onDismiss = { showCoverPreview = false }
                    )
                }
            }
            state.content is DetailContent.Artist -> {
                val artist = state.content.page
                val heroUrl = remember(artist.thumbnailUrl, highResArtwork) {
                    ArtworkUtils.heroArtwork(artist.thumbnailUrl, highResArtwork)
                }
                val statsLine = remember(artist.subscribersText, artist.monthlyAudienceText) {
                    listOfNotNull(artist.subscribersText, artist.monthlyAudienceText).joinToString(" • ")
                }
                val artistSubtitle = remember(statsLine, artist.description) {
                    listOfNotNull(
                        statsLine.takeIf { it.isNotBlank() },
                        artist.description?.takeIf { it.isNotBlank() }
                    ).joinToString("\n")
                }
                BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                    val isWide = maxWidth >= 600.dp
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(top = topReserve, bottom = 104.dp)
                    ) {
                        item {
                            CollectionHeader(
                                title = artist.name,
                                subtitle = artistSubtitle,
                                thumbnailUrl = heroUrl,
                                isWide = isWide,
                                isRound = true,
                                canPlay = artist.topSongs.isNotEmpty(),
                                onPlay = { onPlayTracks(artist.topSongs, 0, false) },
                                onShuffle = { onPlayTracks(artist.topSongs, 0, true) },
                                onDownloadAll = null
                            )
                        }
                        if (artist.topSongs.isNotEmpty()) {
                            item {
                                Text(
                                    text = "Top songs",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                                )
                            }
                            itemsIndexed(artist.topSongs) { idx, track ->
                                TrackRow(
                                    track = track,
                                    isCurrent = track.id == currentTrackId,
                                    highResArtwork = highResArtwork,
                                    isDownloaded = track.id in downloadedIds,
                                    downloadProgress = downloadProgress[track.id],
                                    onClick = { onPlayTracks(artist.topSongs, idx, false) },
                                    onPlayNext = { onPlayNext(track) },
                                    onAddToQueue = { onAddToQueue(track) },
                                    onDownload = { onDownloadTrack(track, null) },
                                    onDeleteDownload = { onDeleteDownload(track.id) }
                                )
                            }
                        }
                        for (shelf in artist.shelves) {
                            item {
                                Text(
                                    text = shelf.title,
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(
                                        start = 16.dp,
                                        end = 16.dp,
                                        top = 20.dp,
                                        bottom = 8.dp
                                    )
                                )
                            }
                            if (shelf.cards.isNotEmpty()) {
                                item {
                                    LazyRow(
                                        contentPadding = PaddingValues(horizontal = 12.dp),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        items(shelf.cards) { card ->
                                            MediaCard(
                                                card = card,
                                                width = if (isWide) 172.dp else 148.dp,
                                                highResArtwork = highResArtwork,
                                                onClick = { onOpenTarget(card.target) }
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

@Composable
private fun CollectionHeader(
    title: String,
    subtitle: String,
    thumbnailUrl: String?,
    isWide: Boolean,
    isRound: Boolean,
    canPlay: Boolean,
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onDownloadAll: (() -> Unit)?,
    onCoverClick: (() -> Unit)? = null
) {
    val shape = if (isRound) CircleShape else RoundedCornerShape(14.dp)
    if (isWide) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ArtworkBox(thumbnailUrl, title, shape, sizeDp = 180, onClick = onCoverClick)
            Spacer(modifier = Modifier.width(24.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Bold
                )
                if (subtitle.isNotBlank()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (canPlay) {
                    Spacer(modifier = Modifier.height(16.dp))
                    ActionButtons(onPlay = onPlay, onShuffle = onShuffle, onDownloadAll = onDownloadAll)
                }
            }
        }
    } else {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            ArtworkBox(thumbnailUrl, title, shape, sizeDp = 196, onClick = onCoverClick)
            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            if (subtitle.isNotBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                    maxLines = 4,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (canPlay) {
                Spacer(modifier = Modifier.height(16.dp))
                ActionButtons(onPlay = onPlay, onShuffle = onShuffle, onDownloadAll = onDownloadAll)
            }
        }
    }
}

@Composable
private fun ArtworkBox(
    url: String?,
    contentDescription: String,
    shape: androidx.compose.ui.graphics.Shape,
    sizeDp: Int,
    onClick: (() -> Unit)? = null
) {
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
        contentAlignment = Alignment.Center
    ) {
        if (!url.isNullOrBlank()) {
            AsyncImage(
                model = url,
                contentDescription = contentDescription,
                contentScale = ContentScale.Crop,
                modifier = Modifier.matchParentSize()
            )
        } else {
            Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                modifier = Modifier.size(56.dp),
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ActionButtons(
    onPlay: () -> Unit,
    onShuffle: () -> Unit,
    onDownloadAll: (() -> Unit)?
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        DetailBlurCircleButton(onClick = onShuffle) {
            Icon(
                Icons.Rounded.Shuffle,
                contentDescription = "Shuffle",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp)
            )
        }
        Button(
            onClick = onPlay,
            shape = CircleShape,
            contentPadding = PaddingValues(horizontal = 28.dp, vertical = 12.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = Color.White,
                contentColor = Color.Black
            )
        ) {
            Icon(Icons.Rounded.PlayArrow, contentDescription = null)
            Spacer(modifier = Modifier.width(6.dp))
            Text("Play", fontWeight = FontWeight.SemiBold)
        }
        if (onDownloadAll != null) {
            DetailBlurCircleButton(onClick = onDownloadAll) {
                Icon(
                    Icons.Rounded.Download,
                    contentDescription = "Download all",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
    }
}

@Composable
private fun DetailBlurCircleButton(
    onClick: () -> Unit,
    content: @Composable () -> Unit
) {
    val isLight = LocalGlassTokens.current.isLight
    val baseTint = if (isLight) Color.White.copy(alpha = 0.56f) else Color.Black.copy(alpha = 0.22f)
    val frostOverlay = if (isLight) Color.Black.copy(alpha = 0.04f) else Color.White.copy(alpha = 0.12f)
    val edgeColor = if (isLight) Color.Black.copy(alpha = 0.08f) else Color.White.copy(alpha = 0.09f)
    Box(
        modifier = Modifier
            .size(46.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .background(baseTint)
            .background(frostOverlay)
            .border(width = 0.5.dp, color = edgeColor, shape = CircleShape),
        contentAlignment = Alignment.Center
    ) {
        content()
    }
}

/**
 * Floating iOS 26 Liquid Glass detail bar:
 * left circular `< Back` glass button and right `[ Share | ••• ]` glass action pill
 * rendered above `Modifier.haze(...)` so scrolling track rows & artwork refract underneath.
 */
@Composable
fun DetailTopGlassOverlay(
    state: DetailUiState,
    shareYoutubeLinks: Boolean,
    useBackdropBlur: Boolean,
    onBack: () -> Unit,
    onPlayTracks: (List<Track>, Int, Boolean) -> Unit,
    onDownloadAll: ((List<Track>, String?) -> Unit)?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var showMenu by remember { mutableStateOf(false) }

    val (shareTitle, shareUrl, allTracks, collectionTitle) = when (val c = state.content) {
        is DetailContent.Collection -> {
            val url = when (val t = state.target) {
                is BrowseTarget.Album -> ShareLinkUtils.albumUrl(t.browseId, c.page.id, shareYoutubeLinks)
                is BrowseTarget.Playlist -> ShareLinkUtils.playlistUrl(t.playlistId, shareYoutubeLinks)
                else -> ShareLinkUtils.playlistUrl(c.page.id, shareYoutubeLinks)
            }
            Quad(c.page.title, url, c.page.tracks, c.page.title)
        }
        is DetailContent.Artist -> Quad(
            c.page.name,
            ShareLinkUtils.artistUrl(c.page.id, shareYoutubeLinks),
            c.page.topSongs,
            c.page.name
        )
        is DetailContent.Explore -> Quad(c.page.title, null, emptyList(), c.page.title)
        null -> Quad((state.target as? BrowseTarget.Explore)?.title.orEmpty(), null, emptyList(), null)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        GlassSurface(
            shape = CircleShape,
            useBackdropBlur = useBackdropBlur,
            refractionStrength = 0.88f,
            modifier = Modifier
                .size(40.dp)
                .clip(CircleShape)
                .clickable(onClick = onBack)
        ) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(20.dp)
                )
            }
        }

        if (shareUrl != null || allTracks.isNotEmpty()) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (shareUrl != null) {
                    GlassSurface(
                        shape = CircleShape,
                        useBackdropBlur = useBackdropBlur,
                        refractionStrength = 0.88f,
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable { ShareLinkUtils.shareLink(context, shareTitle, shareUrl) }
                    ) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Rounded.Share,
                                contentDescription = "Share",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
                if (allTracks.isNotEmpty()) {
                    Box {
                        GlassSurface(
                            shape = CircleShape,
                            useBackdropBlur = useBackdropBlur,
                            refractionStrength = 0.88f,
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .clickable { showMenu = true }
                        ) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Rounded.MoreHoriz,
                                    contentDescription = "More options",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }

                        DropdownMenu(
                            expanded = showMenu,
                            onDismissRequest = { showMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text("Play all") },
                                leadingIcon = { Icon(Icons.Rounded.PlayArrow, null) },
                                onClick = {
                                    showMenu = false
                                    onPlayTracks(allTracks, 0, false)
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Shuffle") },
                                leadingIcon = { Icon(Icons.Rounded.Shuffle, null) },
                                onClick = {
                                    showMenu = false
                                    onPlayTracks(allTracks, 0, true)
                                }
                            )
                            if (onDownloadAll != null) {
                                DropdownMenuItem(
                                    text = { Text("Download all") },
                                    leadingIcon = { Icon(Icons.Rounded.Download, null) },
                                    onClick = {
                                        showMenu = false
                                        onDownloadAll(allTracks, collectionTitle)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Full-screen 3D tilt album/playlist cover preview modal ported from upstream `ytm-rs` #839.
 */
@Composable
private fun CoverPreviewDialog(
    title: String,
    imageUrl: String,
    onDismiss: () -> Unit
) {
    var tiltX by remember { mutableFloatStateOf(0f) }
    var tiltY by remember { mutableFloatStateOf(0f) }
    val animRotX by animateFloatAsState(
        targetValue = tiltX,
        animationSpec = tween(durationMillis = 180),
        label = "cover_tilt_x"
    )
    val animRotY by animateFloatAsState(
        targetValue = tiltY,
        animationSpec = tween(durationMillis = 180),
        label = "cover_tilt_y"
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.78f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                )
                .padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(20.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.88f)
                        .clip(RoundedCornerShape(22.dp))
                        .graphicsLayer {
                            rotationX = animRotX
                            rotationY = animRotY
                            cameraDistance = 16f * density
                        }
                        .pointerInput(Unit) {
                            detectDragGestures(
                                onDrag = { _, dragAmount ->
                                    tiltY = (tiltY + dragAmount.x * 0.08f).coerceIn(-14f, 14f)
                                    tiltX = (tiltX - dragAmount.y * 0.08f).coerceIn(-14f, 14f)
                                },
                                onDragEnd = {
                                    tiltX = 0f
                                    tiltY = 0f
                                },
                                onDragCancel = {
                                    tiltX = 0f
                                    tiltY = 0f
                                }
                            )
                        }
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        )
                ) {
                    AsyncImage(
                        model = imageUrl,
                        contentDescription = title,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxWidth()
                            .size(320.dp)
                    )
                }

                GlassSurface(
                    shape = CircleShape,
                    useBackdropBlur = false,
                    modifier = Modifier.clickable(onClick = onDismiss)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Close",
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Close",
                            color = Color.White,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)
