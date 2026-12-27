package com.ytmandroid.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import coil3.compose.AsyncImage
import com.ytmandroid.app.data.api.ArtworkUtils
import com.ytmandroid.app.data.model.RadioChip
import com.ytmandroid.app.playback.PlayerUiState
import com.ytmandroid.app.ui.components.formatDuration

@Composable
fun QueueScreen(
    state: PlayerUiState,
    highResArtwork: Boolean = true,
    onJumpToIndex: (Int) -> Unit,
    onMoveItem: (Int, Int) -> Unit,
    onRemoveAt: (Int) -> Unit,
    onAddToPlaylist: () -> Unit,
    onSelectRadioChip: (RadioChip) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = MaterialTheme.colorScheme.primary
    val listState = rememberLazyListState()
    val density = LocalDensity.current
    val rowHeightPx = with(density) { 64.dp.toPx() }

    var draggingIndex by remember { mutableIntStateOf(-1) }
    var dragOffsetY by remember { mutableFloatStateOf(0f) }

    val latestQueue by rememberUpdatedState(state.queue)
    val latestOnMove by rememberUpdatedState(onMoveItem)

    Column(modifier = modifier.fillMaxSize()) {
        // Exact Screenshot 3 Header: "<Song> Mix" on left + Add to Playlist icon on right (NO Clear/Delete!)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = state.currentTrack?.let { "${it.title} Mix" } ?: "Up next",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            IconButton(onClick = onAddToPlaylist) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.PlaylistAdd,
                    contentDescription = "Add to playlist",
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }

        // Screenshot 3 Filter Chips: Familiar, Popular, Discover, Deep cuts, Party, Chill
        if (state.radioChips.isNotEmpty()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                items(state.radioChips, key = { it.title }) { chip ->
                    val selected = state.selectedRadioChip == chip.title
                    if (selected) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .background(Color.White)
                                .clickable { onSelectRadioChip(chip) }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = chip.title,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = Color.Black
                            )
                        }
                    } else {
                        val chipShape = RoundedCornerShape(10.dp)
                        Box(
                            modifier = Modifier
                                .clip(chipShape)
                                .background(Color.White.copy(alpha = 0.13f))
                                .border(0.5.dp, Color.White.copy(alpha = 0.12f), chipShape)
                                .clickable { onSelectRadioChip(chip) }
                                .padding(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = chip.title,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }
                if (state.isLoadingRadioFilter) {
                    item {
                        CircularProgressIndicator(
                            color = accent,
                            modifier = Modifier
                                .padding(horizontal = 8.dp)
                                .size(18.dp),
                            strokeWidth = 2.dp
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
        }

        if (state.queue.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Queue is empty. Play a song from Home or Search.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 28.dp)
            ) {
                itemsIndexed(
                    items = state.queue,
                    key = { idx, track -> "${track.id}_$idx" }
                ) { index, track ->
                    val isCurrent = index == state.currentIndex
                    val isDragging = index == draggingIndex
                    var swipeOffsetX by remember(track.id, index) { mutableFloatStateOf(0f) }
                    val thumbUrl = remember(track.thumbnailUrl, highResArtwork) {
                        ArtworkUtils.upgradeThumbnail(track.thumbnailUrl, targetPx = 256, highResEnabled = highResArtwork)
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .zIndex(if (isDragging) 2f else 0f)
                            .graphicsLayer {
                                translationY = if (isDragging) dragOffsetY else 0f
                                translationX = if (!isDragging) swipeOffsetX.coerceAtMost(0f) else 0f
                                scaleX = if (isDragging) 1.02f else 1f
                                scaleY = if (isDragging) 1.02f else 1f
                                shadowElevation = if (isDragging) 14f else 0f
                            }
                            .padding(horizontal = 8.dp, vertical = 2.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(
                                when {
                                    isDragging -> Color.White.copy(alpha = 0.16f)
                                    isCurrent -> Color.White.copy(alpha = 0.10f)
                                    else -> Color.Transparent
                                }
                            )
                            .pointerInput(track.id, index) {
                                detectHorizontalDragGestures(
                                    onDragEnd = {
                                        if (swipeOffsetX < -180f) {
                                            onRemoveAt(index)
                                        }
                                        swipeOffsetX = 0f
                                    },
                                    onDragCancel = { swipeOffsetX = 0f },
                                    onHorizontalDrag = { _, dragAmount ->
                                        swipeOffsetX = (swipeOffsetX + dragAmount).coerceIn(-260f, 0f)
                                    }
                                )
                            }
                            .clickable { onJumpToIndex(index) }
                            .padding(start = 10.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            if (!thumbUrl.isNullOrBlank()) {
                                AsyncImage(
                                    model = thumbUrl,
                                    contentDescription = track.title,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.matchParentSize()
                                )
                            } else {
                                Icon(
                                    Icons.Rounded.MusicNote,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (isCurrent) {
                                Box(
                                    modifier = Modifier
                                        .matchParentSize()
                                        .background(Color.Black.copy(alpha = 0.48f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Rounded.GraphicEq,
                                        contentDescription = "Playing",
                                        tint = accent
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = track.title,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isCurrent) FontWeight.SemiBold else FontWeight.Medium,
                                color = if (isCurrent) accent else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (track.explicit) {
                                    Surface(
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.26f),
                                        shape = RoundedCornerShape(3.dp),
                                        modifier = Modifier.padding(end = 5.dp)
                                    ) {
                                        Text(
                                            text = "E",
                                            fontSize = 9.sp,
                                            fontWeight = FontWeight.Bold,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                        )
                                    }
                                }
                                val sub = listOfNotNull(
                                    track.artist.takeIf { it.isNotBlank() },
                                    track.durationSec?.let { formatDuration(it) }
                                ).joinToString(" • ")
                                Text(
                                    text = sub.ifBlank { "YouTube Music" },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        // Touch drag-to-reorder handle (=)
                        Box(
                            modifier = Modifier
                                .size(44.dp)
                                .pointerInput(track.id) {
                                    detectDragGestures(
                                        onDragStart = {
                                            val startIdx = latestQueue.indexOfFirst { it.id == track.id }
                                            draggingIndex = if (startIdx >= 0) startIdx else index
                                            dragOffsetY = 0f
                                        },
                                        onDragEnd = {
                                            draggingIndex = -1
                                            dragOffsetY = 0f
                                        },
                                        onDragCancel = {
                                            draggingIndex = -1
                                            dragOffsetY = 0f
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            if (draggingIndex < 0) return@detectDragGestures
                                            dragOffsetY += dragAmount.y
                                            while (dragOffsetY > rowHeightPx * 0.72f && draggingIndex < latestQueue.lastIndex) {
                                                val next = draggingIndex + 1
                                                latestOnMove(draggingIndex, next)
                                                draggingIndex = next
                                                dragOffsetY -= rowHeightPx
                                            }
                                            while (dragOffsetY < -rowHeightPx * 0.72f && draggingIndex > 0) {
                                                val prev = draggingIndex - 1
                                                latestOnMove(draggingIndex, prev)
                                                draggingIndex = prev
                                                dragOffsetY += rowHeightPx
                                            }
                                        }
                                    )
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DragHandle,
                                contentDescription = "Drag to reorder",
                                tint = if (isDragging) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}
