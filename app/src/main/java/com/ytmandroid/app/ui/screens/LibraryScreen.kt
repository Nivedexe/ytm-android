package com.ytmandroid.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.ViewList
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.ThumbUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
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
import coil3.compose.AsyncImage
import com.ytmandroid.app.data.api.ArtworkUtils
import com.ytmandroid.app.data.auth.GoogleSession
import com.ytmandroid.app.data.model.BrowseTarget
import com.ytmandroid.app.data.model.CardItem
import com.ytmandroid.app.data.model.DownloadedTrack
import com.ytmandroid.app.data.model.Track
import com.ytmandroid.app.ui.LibraryTab
import com.ytmandroid.app.ui.LibraryUiState
import com.ytmandroid.app.ui.components.AccountAvatarButton
import com.ytmandroid.app.ui.components.GlassSurface
import com.ytmandroid.app.ui.components.MediaCard
import com.ytmandroid.app.ui.components.TrackRow

@Composable
fun LibraryScreen(
    state: LibraryUiState,
    session: GoogleSession?,
    downloads: List<DownloadedTrack>,
    downloadProgress: Map<String, Float>,
    currentTrackId: String?,
    highResArtwork: Boolean,
    onOpenAccount: () -> Unit,
    onOpenImportPlaylists: () -> Unit = {},
    onOpenSearch: () -> Unit,
    onSelectTab: (LibraryTab) -> Unit,
    onRefresh: () -> Unit,
    onSignInClick: () -> Unit,
    onPlayTracks: (List<Track>, Int, Boolean) -> Unit,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onDownloadTrack: (Track) -> Unit,
    onDeleteDownload: (String) -> Unit,
    onOpenTarget: (BrowseTarget) -> Unit,
    modifier: Modifier = Modifier
) {
    val downloadedIds = downloads.mapTo(HashSet()) { it.id }
    val accent = MaterialTheme.colorScheme.primary
    var gridMode by remember { mutableStateOf(false) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val isWide = maxWidth >= 600.dp

        Column(modifier = Modifier.fillMaxSize()) {
            // Top bar matching Screenshot 3: Library ... History, Search, Avatar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Library",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    GlassSurface(
                        shape = CircleShape,
                        modifier = Modifier
                            .size(38.dp)
                            .clickable { onSelectTab(LibraryTab.HISTORY) }
                    ) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.History,
                                contentDescription = "History",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    GlassSurface(
                        shape = CircleShape,
                        modifier = Modifier
                            .size(38.dp)
                            .clickable(onClick = onOpenSearch)
                    ) {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = "Search",
                                tint = MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    if (state.selectedTab != LibraryTab.DOWNLOADS && session != null) {
                        GlassSurface(
                            shape = CircleShape,
                            modifier = Modifier
                                .size(38.dp)
                                .clickable(onClick = onRefresh)
                        ) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Rounded.Refresh,
                                    contentDescription = "Refresh",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                    AccountAvatarButton(session = session, onClick = onOpenAccount)
                }
            }

            // iOS Liquid Glass filter pills
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(LibraryTab.entries) { tab ->
                    val selected = state.selectedTab == tab
                    GlassSurface(
                        shape = CircleShape,
                        strongTint = selected,
                        modifier = Modifier.clickable { onSelectTab(tab) }
                    ) {
                        Box(
                            modifier = Modifier
                                .background(if (selected) accent.copy(alpha = 0.78f) else Color.Transparent)
                                .padding(horizontal = 16.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = tab.label,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
            }

            // Sub-header ("Recent activity" + List/Grid toggle like Screenshot 3)
            if (state.selectedTab in listOf(LibraryTab.PLAYLISTS, LibraryTab.ALBUMS, LibraryTab.ARTISTS)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Recent activity",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        if (state.selectedTab == LibraryTab.PLAYLISTS) {
                            OutlinedButton(
                                onClick = onOpenImportPlaylists,
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Import playlists")
                            }
                        }
                        IconButton(onClick = { gridMode = !gridMode }) {
                            Icon(
                                imageVector = if (gridMode) Icons.AutoMirrored.Rounded.ViewList else Icons.Rounded.GridView,
                                contentDescription = "Toggle layout",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            if (state.selectedTab == LibraryTab.DOWNLOADS) {
                DownloadsTabContent(
                    downloads = downloads,
                    currentTrackId = currentTrackId,
                    highResArtwork = highResArtwork,
                    onPlayTracks = onPlayTracks,
                    onPlayNext = onPlayNext,
                    onAddToQueue = onAddToQueue,
                    onDeleteDownload = onDeleteDownload
                )
                return@Column
            }

            if (session == null) {
                SignInPrompt(onSignInClick = onSignInClick)
                return@Column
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
                            onClick = onRefresh,
                            colors = ButtonDefaults.buttonColors(containerColor = accent)
                        ) {
                            Text("Retry")
                        }
                    }
                }
                state.selectedTab == LibraryTab.SONGS -> {
                    TrackListTab(
                        tracks = state.likedSongs,
                        emptyText = "No liked songs yet",
                        currentTrackId = currentTrackId,
                        downloadedIds = downloadedIds,
                        downloadProgress = downloadProgress,
                        highResArtwork = highResArtwork,
                        onPlayTracks = onPlayTracks,
                        onPlayNext = onPlayNext,
                        onAddToQueue = onAddToQueue,
                        onDownloadTrack = onDownloadTrack,
                        onDeleteDownload = onDeleteDownload
                    )
                }
                state.selectedTab == LibraryTab.HISTORY -> {
                    TrackListTab(
                        tracks = state.history,
                        emptyText = "No listening history",
                        currentTrackId = currentTrackId,
                        downloadedIds = downloadedIds,
                        downloadProgress = downloadProgress,
                        highResArtwork = highResArtwork,
                        onPlayTracks = onPlayTracks,
                        onPlayNext = onPlayNext,
                        onAddToQueue = onAddToQueue,
                        onDownloadTrack = onDownloadTrack,
                        onDeleteDownload = onDeleteDownload
                    )
                }
                state.selectedTab == LibraryTab.PLAYLISTS -> {
                    CollectionTab(
                        cards = state.playlists,
                        showLikedMusicPin = true,
                        onOpenLikedMusic = { onSelectTab(LibraryTab.SONGS) },
                        emptyText = "No saved playlists",
                        gridMode = gridMode,
                        isWide = isWide,
                        highResArtwork = highResArtwork,
                        onOpenTarget = onOpenTarget
                    )
                }
                state.selectedTab == LibraryTab.ALBUMS -> {
                    CollectionTab(
                        cards = state.albums,
                        showLikedMusicPin = false,
                        onOpenLikedMusic = {},
                        emptyText = "No saved albums",
                        gridMode = gridMode,
                        isWide = isWide,
                        highResArtwork = highResArtwork,
                        onOpenTarget = onOpenTarget
                    )
                }
                state.selectedTab == LibraryTab.ARTISTS -> {
                    CollectionTab(
                        cards = state.artists,
                        showLikedMusicPin = false,
                        onOpenLikedMusic = {},
                        emptyText = "No subscribed artists",
                        gridMode = gridMode,
                        isWide = isWide,
                        highResArtwork = highResArtwork,
                        onOpenTarget = onOpenTarget
                    )
                }
            }
        }
    }
}

@Composable
private fun LikedMusicPinnedRow(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF4A48FF), Color(0xFFA044FF), Color(0xFFFF5EC4))
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.ThumbUp,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(26.dp)
            )
        }
        Spacer(modifier = Modifier.width(14.dp))
        Column {
            Text(
                text = "Liked Music",
                style = MaterialTheme.typography.bodyLarge,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "Auto playlist",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun CollectionTab(
    cards: List<CardItem>,
    showLikedMusicPin: Boolean,
    onOpenLikedMusic: () -> Unit,
    emptyText: String,
    gridMode: Boolean,
    isWide: Boolean,
    highResArtwork: Boolean,
    onOpenTarget: (BrowseTarget) -> Unit
) {
    if (cards.isEmpty() && !showLikedMusicPin) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(emptyText, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }

    if (gridMode) {
        val cols = if (isWide) 4 else 2
        val rows = cards.chunked(cols)
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, top = 8.dp, end = 12.dp, bottom = 104.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (showLikedMusicPin) {
                item { LikedMusicPinnedRow(onClick = onOpenLikedMusic) }
            }
            items(rows) { rowCards ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    for (card in rowCards) {
                        Box(modifier = Modifier.weight(1f)) {
                            MediaCard(
                                card = card,
                                width = 180.dp,
                                highResArtwork = highResArtwork,
                                onClick = { onOpenTarget(card.target) }
                            )
                        }
                    }
                    repeat(cols - rowCards.size) {
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }
            }
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 104.dp)
        ) {
            if (showLikedMusicPin) {
                item { LikedMusicPinnedRow(onClick = onOpenLikedMusic) }
            }
            items(cards) { card ->
                val thumbUrl = remember(card.thumbnailUrl, highResArtwork) {
                    ArtworkUtils.upgradeThumbnail(card.thumbnailUrl, targetPx = 256, highResEnabled = highResArtwork)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onOpenTarget(card.target) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(56.dp)
                            .clip(if (card.isRound) CircleShape else RoundedCornerShape(8.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!thumbUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = thumbUrl,
                                contentDescription = card.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.matchParentSize()
                            )
                        } else {
                            Icon(Icons.Rounded.MusicNote, contentDescription = null)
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

@Composable
private fun DownloadsTabContent(
    downloads: List<DownloadedTrack>,
    currentTrackId: String?,
    highResArtwork: Boolean,
    onPlayTracks: (List<Track>, Int, Boolean) -> Unit,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onDeleteDownload: (String) -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    if (downloads.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                text = "No offline downloads yet.\nTap ⋮ on any song or Download in Now Playing.",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(24.dp)
            )
        }
        return
    }

    val tracks = downloads.map { it.toTrack() }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 104.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = { onPlayTracks(tracks, 0, false) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color.Black
                    )
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Play all (${downloads.size})", fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(onClick = { onPlayTracks(tracks, 0, true) }) {
                    Icon(Icons.Rounded.Shuffle, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Shuffle")
                }
            }
        }

        itemsIndexed(downloads, key = { _, item -> item.id }) { idx, item ->
            val track = item.toTrack()
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.weight(1f)) {
                    TrackRow(
                        track = track.copy(
                            artist = "${track.artist.ifBlank { "YouTube Music" }} • ${item.formatLabel} ${formatSizeMb(item.sizeBytes)}"
                        ),
                        isCurrent = track.id == currentTrackId,
                        highResArtwork = highResArtwork,
                        isDownloaded = true,
                        onClick = { onPlayTracks(tracks, idx, false) },
                        onPlayNext = { onPlayNext(track) },
                        onAddToQueue = { onAddToQueue(track) }
                    )
                }
                IconButton(onClick = { onDeleteDownload(item.id) }) {
                    Icon(
                        imageVector = Icons.Rounded.Delete,
                        contentDescription = "Delete download",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun SignInPrompt(onSignInClick: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        GlassSurface(shape = RoundedCornerShape(18.dp), strongTint = true) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = "Sign in to YouTube Music",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "See your Liked Music, saved playlists, albums, artists, and history.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(16.dp))
                Button(
                    onClick = onSignInClick,
                    colors = ButtonDefaults.buttonColors(containerColor = accent)
                ) {
                    Text("Sign in with Google")
                }
            }
        }
    }
}

@Composable
private fun TrackListTab(
    tracks: List<Track>,
    emptyText: String,
    currentTrackId: String?,
    downloadedIds: Set<String>,
    downloadProgress: Map<String, Float>,
    highResArtwork: Boolean,
    onPlayTracks: (List<Track>, Int, Boolean) -> Unit,
    onPlayNext: (Track) -> Unit,
    onAddToQueue: (Track) -> Unit,
    onDownloadTrack: (Track) -> Unit,
    onDeleteDownload: (String) -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    if (tracks.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(emptyText, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 104.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = { onPlayTracks(tracks, 0, false) },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color.Black
                    )
                ) {
                    Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Play all", fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(onClick = { onPlayTracks(tracks, 0, true) }) {
                    Icon(Icons.Rounded.Shuffle, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Shuffle")
                }
            }
        }
        itemsIndexed(tracks) { idx, track ->
            TrackRow(
                track = track,
                isCurrent = track.id == currentTrackId,
                highResArtwork = highResArtwork,
                isDownloaded = track.id in downloadedIds,
                downloadProgress = downloadProgress[track.id],
                onClick = { onPlayTracks(tracks, idx, false) },
                onPlayNext = { onPlayNext(track) },
                onAddToQueue = { onAddToQueue(track) },
                onDownload = { onDownloadTrack(track) },
                onDeleteDownload = { onDeleteDownload(track.id) }
            )
        }
    }
}

private fun formatSizeMb(bytes: Long): String {
    val mb = bytes.toDouble() / (1024.0 * 1024.0)
    return "%.1f MB".format(mb)
}
