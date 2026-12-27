package com.ytmandroid.app.ui.screens

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.PlaylistAdd
import androidx.compose.material.icons.automirrored.rounded.PlaylistPlay
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.ytmandroid.app.data.auth.GoogleSession
import com.ytmandroid.app.data.importer.ImportStage
import com.ytmandroid.app.data.importer.ImportSummaryReport
import com.ytmandroid.app.data.importer.ImportUiState
import com.ytmandroid.app.data.importer.MatchConfidence
import com.ytmandroid.app.data.importer.PlaylistImportDraft
import com.ytmandroid.app.data.importer.PlaylistImportManager
import com.ytmandroid.app.data.importer.TrackReviewItem
import com.ytmandroid.app.data.model.Track
import com.ytmandroid.app.ui.components.AnimatedGlassBackdrop
import com.ytmandroid.app.ui.components.GlassSurface
import com.ytmandroid.app.ui.components.formatDuration
import kotlinx.coroutines.launch

private enum class ImportHubSourceTab(val label: String) {
    URL("Playlist URL"),
    SPOTIFY("Spotify Account"),
    CSV("CSV")
}

private enum class ReviewFilter(val label: String) {
    ALL("All"),
    REVIEW("Needs Review"),
    MATCHED("Matched"),
    UNAVAILABLE("Unavailable"),
    DUPLICATES("Duplicates")
}

@Composable
fun PlaylistImportScreen(
    manager: PlaylistImportManager,
    googleSession: GoogleSession?,
    artworkUrl: String?,
    onClose: () -> Unit,
    onPreviewTrack: (Track) -> Unit,
    onOpenCreatedPlaylist: (String) -> Unit,
    onRequireGoogleSignIn: () -> Unit,
    modifier: Modifier = Modifier
) {
    val state by manager.uiState.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accent = MaterialTheme.colorScheme.primary

    var selectedHubTab by remember { mutableStateOf(ImportHubSourceTab.URL) }
    var playlistUrlText by remember { mutableStateOf("") }
    var csvNameText by remember { mutableStateOf("") }
    var csvBodyText by remember { mutableStateOf("") }
    var manualSearchTarget by remember { mutableStateOf<Pair<String, TrackReviewItem>?>(null) }

    val csvFileLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            runCatching {
                context.contentResolver.openInputStream(uri)?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }
            }.onSuccess { content ->
                if (!content.isNullOrBlank()) {
                    csvBodyText = content
                    if (csvNameText.isBlank()) {
                        val segment = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.')
                        csvNameText = segment?.takeIf { it.isNotBlank() } ?: "Imported Spotify CSV"
                    }
                    selectedHubTab = ImportHubSourceTab.CSV
                }
            }
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AnimatedGlassBackdrop(artworkUrl = artworkUrl, strongMode = false)

        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(
                        onClick = {
                            if (state.stage == ImportStage.REVIEW ||
                                state.stage == ImportStage.COMPLETED ||
                                state.stage == ImportStage.FAILED
                            ) {
                                manager.backToHub()
                            } else {
                                onClose()
                            }
                        }
                    ) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Import playlists",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close")
                }
            }

            if (state.errorMessage != null) {
                ErrorBanner(
                    message = state.errorMessage.orEmpty(),
                    showCsvSwitch = state.suggestCsvFallback,
                    onSwitchToCsv = {
                        manager.clearError()
                        manager.backToHub()
                        selectedHubTab = ImportHubSourceTab.CSV
                    },
                    onDismiss = manager::clearError,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            if (state.infoMessage != null) {
                GlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = state.infoMessage.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            when (state.stage) {
                ImportStage.IDLE, ImportStage.CANCELLED -> {
                    ImportHubContent(
                        state = state,
                        selectedTab = selectedHubTab,
                        playlistUrlText = playlistUrlText,
                        csvNameText = csvNameText,
                        csvBodyText = csvBodyText,
                        accent = accent,
                        onSelectTab = { selectedHubTab = it },
                        onUrlChange = { playlistUrlText = it },
                        onCsvNameChange = { csvNameText = it },
                        onCsvBodyChange = { csvBodyText = it },
                        onSaveClientId = manager::setSpotifyClientId,
                        onConnectSpotify = {
                            manager.startSpotifySignIn().onSuccess { authUrl ->
                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(authUrl))
                                runCatching { context.startActivity(intent) }
                            }
                        },
                        onRefreshSpotifyPlaylists = manager::loadSpotifyPlaylists,
                        onDisconnectSpotify = manager::disconnectSpotify,
                        onTogglePlaylistSelection = manager::toggleSpotifyPlaylistSelection,
                        onMatchSelectedPlaylists = { manager.importSelectedSpotifyPlaylists() },
                        onFetchUrl = { manager.importSpotifyPlaylistUrl(playlistUrlText) },
                        onPickCsvFile = { csvFileLauncher.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "*/*")) },
                        onImportCsv = { manager.importCsvPlaylist(csvNameText, csvBodyText) },
                        onResumeSaved = manager::resumePersistedSession,
                        onDiscardSaved = manager::discardPersistedSession
                    )
                }

                ImportStage.FETCHING_SOURCE, ImportStage.MATCHING -> {
                    ProgressStageContent(
                        title = if (state.stage == ImportStage.FETCHING_SOURCE) "Loading Spotify Playlist" else "Matching on YouTube Music",
                        label = state.progressLabel,
                        current = state.progressCurrent,
                        total = state.progressTotal,
                        accent = accent,
                        onCancel = manager::cancelActiveJob
                    )
                }

                ImportStage.REVIEW -> {
                    ReviewStageContent(
                        state = state,
                        googleSession = googleSession,
                        accent = accent,
                        onSelectDraft = manager::selectActiveDraft,
                        onRenameTarget = manager::updateTargetName,
                        onKeepDuplicatesChange = manager::setKeepDuplicates,
                        onToggleSkip = manager::toggleSkipTrack,
                        onSelectCandidate = manager::selectCandidate,
                        onPreviewTrack = onPreviewTrack,
                        onOpenManualSearch = { draftId, item -> manualSearchTarget = draftId to item },
                        onBack = manager::backToHub,
                        onImport = {
                            if (googleSession == null) {
                                onRequireGoogleSignIn()
                            } else {
                                manager.startImport()
                            }
                        }
                    )
                }

                ImportStage.CREATING_PLAYLIST -> {
                    ProgressStageContent(
                        title = "Creating YouTube Music Playlists",
                        label = state.progressLabel,
                        current = state.progressCurrent,
                        total = state.progressTotal,
                        accent = accent,
                        onCancel = manager::cancelActiveJob
                    )
                }

                ImportStage.COMPLETED, ImportStage.FAILED -> {
                    ResultStageContent(
                        reports = state.reports,
                        hasFailure = state.stage == ImportStage.FAILED,
                        accent = accent,
                        onOpenPlaylist = onOpenCreatedPlaylist,
                        onRetryFailed = { manager.retryFailedAdditions() },
                        onImportMore = {
                            manager.discardPersistedSession()
                            manager.backToHub()
                        }
                    )
                }
            }
        }
    }

    val searchPair = manualSearchTarget
    if (searchPair != null) {
        val (draftId, reviewItem) = searchPair
        ManualMatchSearchDialog(
            initialQuery = listOf(reviewItem.source.title, reviewItem.source.primaryArtist)
                .filter { it.isNotBlank() }
                .joinToString(" "),
            accent = accent,
            onSearch = { q ->
                var results: List<Track> = emptyList()
                var error: String? = null
                manager.manualSearchTracks(q)
                    .onSuccess { results = it }
                    .onFailure { error = it.message ?: "Search failed" }
                results to error
            },
            onPreviewTrack = onPreviewTrack,
            onSelectTrack = { track ->
                manager.selectManualTrack(draftId, reviewItem.source.playlistPosition, track)
                manualSearchTarget = null
            },
            onDismiss = { manualSearchTarget = null }
        )
    }
}

@Composable
private fun ErrorBanner(
    message: String,
    showCsvSwitch: Boolean,
    onSwitchToCsv: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    GlassSurface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        strongTint = true
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Icon(
                    imageVector = Icons.Rounded.ErrorOutline,
                    contentDescription = null,
                    tint = Color(0xFFFF8A80),
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = onDismiss, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Rounded.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                }
            }
            if (showCsvSwitch) {
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedButton(onClick = onSwitchToCsv) {
                    Text("Use CSV Import Fallback")
                }
            }
        }
    }
}

@Composable
private fun ImportHubContent(
    state: ImportUiState,
    selectedTab: ImportHubSourceTab,
    playlistUrlText: String,
    csvNameText: String,
    csvBodyText: String,
    accent: Color,
    onSelectTab: (ImportHubSourceTab) -> Unit,
    onUrlChange: (String) -> Unit,
    onCsvNameChange: (String) -> Unit,
    onCsvBodyChange: (String) -> Unit,
    onSaveClientId: (String) -> Unit,
    onConnectSpotify: () -> Unit,
    onRefreshSpotifyPlaylists: () -> Unit,
    onDisconnectSpotify: () -> Unit,
    onTogglePlaylistSelection: (String) -> Unit,
    onMatchSelectedPlaylists: () -> Unit,
    onFetchUrl: () -> Unit,
    onPickCsvFile: () -> Unit,
    onImportCsv: () -> Unit,
    onResumeSaved: () -> Unit,
    onDiscardSaved: () -> Unit
) {
    var showClientSetup by remember(state.configuredClientId) { mutableStateOf(state.configuredClientId.isBlank()) }
    var clientIdInput by remember(state.configuredClientId) { mutableStateOf(state.configuredClientId) }

    Column(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (state.hasResumableSession) {
                item {
                    GlassSurface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        strongTint = true
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Text(
                                text = "Resume interrupted import",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "An earlier playlist import is saved locally. Resume review or retry without duplicating your YouTube Music playlist.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Button(
                                    onClick = onResumeSaved,
                                    colors = ButtonDefaults.buttonColors(containerColor = accent)
                                ) {
                                    Text("Resume")
                                }
                                OutlinedButton(onClick = onDiscardSaved) {
                                    Text("Discard")
                                }
                            }
                        }
                    }
                }
            }

            item {
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.Top
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Reads only playlist metadata (titles, artists, albums, duration, ISRC) you authorize. No Spotify audio is copied, tokens stay encrypted on device, and track matching runs locally.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    ImportHubSourceTab.entries.forEach { tab ->
                        FilterChip(
                            selected = selectedTab == tab,
                            onClick = { onSelectTab(tab) },
                            label = { Text(tab.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accent,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
            }

            when (selectedTab) {
                ImportHubSourceTab.SPOTIFY -> {
                    item {
                        GlassSurface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                if (!state.spotifyConnected) {
                                    Text(
                                        text = "Connect Spotify account",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = "Uses official Spotify OAuth 2.0 PKCE with read-only playlist access. No client secret or password is stored.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Spacer(modifier = Modifier.height(10.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Button(
                                            onClick = onConnectSpotify,
                                            enabled = !state.isAuthorizingSpotify,
                                            colors = ButtonDefaults.buttonColors(containerColor = accent)
                                        ) {
                                            if (state.isAuthorizingSpotify) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(16.dp),
                                                    color = Color.White,
                                                    strokeWidth = 2.dp
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                            }
                                            Text("Connect Spotify")
                                        }
                                        TextButton(onClick = { showClientSetup = !showClientSetup }) {
                                            Text(if (showClientSetup) "Hide API setup" else "API Client ID")
                                        }
                                    }
                                    if (showClientSetup) {
                                        Spacer(modifier = Modifier.height(10.dp))
                                        Text(
                                            text = "Redirect URI to register in Spotify Developer Dashboard:\n${state.redirectUri}",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        OutlinedTextField(
                                            value = clientIdInput,
                                            onValueChange = { clientIdInput = it },
                                            label = { Text("Spotify Client ID (public)") },
                                            singleLine = true,
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        OutlinedButton(onClick = { onSaveClientId(clientIdInput) }) {
                                            Text("Save Client ID")
                                        }
                                    }
                                } else {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = state.spotifyProfile?.displayName ?: "Spotify connected",
                                                style = MaterialTheme.typography.titleMedium,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                            Text(
                                                text = "${state.spotifyPlaylists.size} accessible playlists",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Row {
                                            IconButton(onClick = onRefreshSpotifyPlaylists) {
                                                Icon(Icons.Rounded.Refresh, contentDescription = "Refresh playlists")
                                            }
                                            TextButton(onClick = onDisconnectSpotify) {
                                                Text("Disconnect")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (state.spotifyConnected) {
                        if (state.isLoadingSpotifyPlaylists) {
                            item {
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(24.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(color = accent)
                                }
                            }
                        } else if (state.spotifyPlaylists.isEmpty()) {
                            item {
                                Text(
                                    text = "No accessible Spotify playlists found. Tap Refresh or import via URL/CSV.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 12.dp)
                                )
                            }
                        } else {
                            items(state.spotifyPlaylists, key = { it.id }) { pl ->
                                val selected = pl.id in state.selectedSpotifyPlaylistIds
                                GlassSurface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { onTogglePlaylistSelection(pl.id) },
                                    shape = RoundedCornerShape(14.dp),
                                    strongTint = selected
                                ) {
                                    Row(
                                        modifier = Modifier.padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Checkbox(
                                            checked = selected,
                                            onCheckedChange = { onTogglePlaylistSelection(pl.id) }
                                        )
                                        Box(
                                            modifier = Modifier
                                                .size(48.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(MaterialTheme.colorScheme.surfaceVariant),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (!pl.imageUrl.isNullOrBlank()) {
                                                AsyncImage(
                                                    model = pl.imageUrl,
                                                    contentDescription = pl.name,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize()
                                                )
                                            } else {
                                                Icon(Icons.AutoMirrored.Rounded.PlaylistPlay, contentDescription = null)
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = pl.name,
                                                style = MaterialTheme.typography.bodyLarge,
                                                fontWeight = FontWeight.SemiBold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = "${pl.ownerName} • ${pl.trackCount} songs" +
                                                    if (pl.collaborative) " • Collaborative" else "",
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

                ImportHubSourceTab.URL -> {
                    item {
                        GlassSurface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.Link, contentDescription = null, tint = accent)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Import using Spotify playlist URL",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Paste any public Spotify playlist link and tap Fetch Playlist — no Spotify login or Client ID needed.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                OutlinedTextField(
                                    value = playlistUrlText,
                                    onValueChange = onUrlChange,
                                    label = { Text("Spotify playlist URL or URI") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Button(
                                    onClick = onFetchUrl,
                                    enabled = playlistUrlText.isNotBlank(),
                                    colors = ButtonDefaults.buttonColors(containerColor = accent)
                                ) {
                                    Text("Fetch Playlist")
                                }
                            }
                        }
                    }
                }

                ImportHubSourceTab.CSV -> {
                    item {
                        GlassSurface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Rounded.FileOpen, contentDescription = null, tint = accent)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "Import using CSV",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Select a playlist CSV file (such as an Exportify export with Track Name, Artist Name(s), Album Name, Duration, ISRC columns) or paste CSV rows below.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                OutlinedButton(onClick = onPickCsvFile) {
                                    Icon(Icons.Rounded.FileOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Choose CSV File")
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                OutlinedTextField(
                                    value = csvNameText,
                                    onValueChange = onCsvNameChange,
                                    label = { Text("Playlist name") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                OutlinedTextField(
                                    value = csvBodyText,
                                    onValueChange = onCsvBodyChange,
                                    label = { Text("CSV content") },
                                    minLines = 4,
                                    maxLines = 8,
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Spacer(modifier = Modifier.height(10.dp))
                                Button(
                                    onClick = onImportCsv,
                                    enabled = csvBodyText.isNotBlank(),
                                    colors = ButtonDefaults.buttonColors(containerColor = accent)
                                ) {
                                    Text("Parse & Match CSV")
                                }
                            }
                        }
                    }
                }
            }
        }

        if (selectedTab == ImportHubSourceTab.SPOTIFY && state.spotifyConnected && state.selectedSpotifyPlaylistIds.isNotEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                Button(
                    onClick = onMatchSelectedPlaylists,
                    colors = ButtonDefaults.buttonColors(containerColor = accent),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Match Selected (${state.selectedSpotifyPlaylistIds.size})")
                }
            }
        }
    }
}

@Composable
private fun ProgressStageContent(
    title: String,
    label: String,
    current: Int,
    total: Int,
    accent: Color,
    onCancel: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        GlassSurface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            strongTint = true
        ) {
            Column(
                modifier = Modifier.padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = label.ifBlank { "Working..." },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(14.dp))
                if (total > 0) {
                    LinearProgressIndicator(
                        progress = { (current.toFloat() / total.toFloat()).coerceIn(0f, 1f) },
                        color = accent,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "$current / $total",
                        style = MaterialTheme.typography.labelLarge
                    )
                } else {
                    CircularProgressIndicator(color = accent)
                }
                Spacer(modifier = Modifier.height(16.dp))
                OutlinedButton(onClick = onCancel) {
                    Text("Cancel")
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReviewStageContent(
    state: ImportUiState,
    googleSession: GoogleSession?,
    accent: Color,
    onSelectDraft: (Int) -> Unit,
    onRenameTarget: (String, String) -> Unit,
    onKeepDuplicatesChange: (String, Boolean) -> Unit,
    onToggleSkip: (String, Int) -> Unit,
    onSelectCandidate: (String, Int, com.ytmandroid.app.data.importer.TrackMatchCandidate) -> Unit,
    onPreviewTrack: (Track) -> Unit,
    onOpenManualSearch: (String, TrackReviewItem) -> Unit,
    onBack: () -> Unit,
    onImport: () -> Unit
) {
    val draft = state.activeDraft ?: return
    var filter by remember(draft.draftId) { mutableStateOf(ReviewFilter.ALL) }
    var expandedPos by remember(draft.draftId) { mutableIntStateOf(-1) }

    val filteredItems = remember(draft, filter) {
        draft.items.filter { item ->
            when (filter) {
                ReviewFilter.ALL -> true
                ReviewFilter.REVIEW -> item.source.isMatchable && !item.skipped &&
                    (item.confidence != MatchConfidence.HIGH || item.selectedCandidate == null)
                ReviewFilter.MATCHED -> item.source.isMatchable && item.selectedCandidate != null &&
                    item.confidence == MatchConfidence.HIGH && !item.skipped
                ReviewFilter.UNAVAILABLE -> !item.source.isMatchable
                ReviewFilter.DUPLICATES -> item.isDuplicate
            }
        }
    }

    val totalSelectedAcrossDrafts = remember(state.drafts) {
        state.drafts.sumOf { it.selectedToImportItems().size }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        if (state.drafts.size > 1) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(state.drafts, key = { _, d -> d.draftId }) { idx, d ->
                    FilterChip(
                        selected = idx == state.activeDraftIndex,
                        onClick = { onSelectDraft(idx) },
                        label = { Text("${d.targetName} (${d.selectedToImportItems().size}/${d.totalCount})") },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = accent,
                            selectedLabelColor = Color.White
                        )
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                GlassSurface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        if (draft.duplicateWarning != null) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 8.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.WarningAmber,
                                    contentDescription = null,
                                    tint = Color(0xFFFFCA28),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = draft.duplicateWarning,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFFFFE082)
                                )
                            }
                        }

                        OutlinedTextField(
                            value = draft.targetName,
                            onValueChange = { onRenameTarget(draft.draftId, it) },
                            label = { Text("YouTube Music playlist name") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Spacer(modifier = Modifier.height(10.dp))

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            StatPill("Total: ${draft.totalCount}", Color.White.copy(alpha = 0.12f))
                            StatPill("Matched: ${draft.matchedHighCount}", Color(0xFF2E7D32).copy(alpha = 0.45f))
                            StatPill("Review: ${draft.needsReviewCount}", Color(0xFFF57C00).copy(alpha = 0.45f))
                            StatPill("Unavailable: ${draft.unavailableCount}", Color(0xFFC62828).copy(alpha = 0.42f))
                            StatPill("Duplicates: ${draft.duplicateCount}", Color(0xFF546E7A).copy(alpha = 0.45f))
                        }

                        if (draft.duplicateCount > 0) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Retain duplicate Spotify tracks",
                                    style = MaterialTheme.typography.bodyMedium
                                )
                                Switch(
                                    checked = draft.keepDuplicates,
                                    onCheckedChange = { onKeepDuplicatesChange(draft.draftId, it) },
                                    colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = accent)
                                )
                            }
                        }
                    }
                }
            }

            item {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(ReviewFilter.entries) { f ->
                        FilterChip(
                            selected = filter == f,
                            onClick = { filter = f },
                            label = { Text(f.label) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = accent,
                                selectedLabelColor = Color.White
                            )
                        )
                    }
                }
            }

            items(filteredItems, key = { it.source.playlistPosition }) { item ->
                val isExpanded = expandedPos == item.source.playlistPosition
                TrackReviewCard(
                    item = item,
                    keepDuplicates = draft.keepDuplicates,
                    expanded = isExpanded,
                    accent = accent,
                    onToggleExpand = {
                        expandedPos = if (isExpanded) -1 else item.source.playlistPosition
                    },
                    onToggleSkip = { onToggleSkip(draft.draftId, item.source.playlistPosition) },
                    onPreviewTrack = onPreviewTrack,
                    onSelectCandidate = { cand ->
                        onSelectCandidate(draft.draftId, item.source.playlistPosition, cand)
                        expandedPos = -1
                    },
                    onManualSearch = { onOpenManualSearch(draft.draftId, item) }
                )
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.55f))
                .padding(horizontal = 16.dp, vertical = 12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(onClick = onBack) {
                    Text("Back")
                }
                Button(
                    onClick = onImport,
                    enabled = totalSelectedAcrossDrafts > 0 || googleSession == null,
                    colors = ButtonDefaults.buttonColors(containerColor = accent),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.AutoMirrored.Rounded.PlaylistAdd, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        if (googleSession == null) {
                            "Sign in to Google to Import"
                        } else {
                            "Import ($totalSelectedAcrossDrafts songs)"
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun StatPill(text: String, bg: Color) {
    Box(
        modifier = Modifier
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.Medium,
            color = Color.White
        )
    }
}

@Composable
private fun TrackReviewCard(
    item: TrackReviewItem,
    keepDuplicates: Boolean,
    expanded: Boolean,
    accent: Color,
    onToggleExpand: () -> Unit,
    onToggleSkip: () -> Unit,
    onPreviewTrack: (Track) -> Unit,
    onSelectCandidate: (com.ytmandroid.app.data.importer.TrackMatchCandidate) -> Unit,
    onManualSearch: () -> Unit
) {
    val src = item.source
    val selected = item.selectedCandidate
    val dupAutoSkipped = item.isDuplicate && !keepDuplicates
    val statusBadge = when {
        !src.isMatchable -> "Unavailable" to Color(0xFFC62828)
        item.skipped -> "Skipped" to Color(0xFF546E7A)
        dupAutoSkipped -> "Duplicate skipped" to Color(0xFF546E7A)
        selected == null -> "Manual search needed" to Color(0xFFE65100)
        item.confidence == MatchConfidence.HIGH -> "High match (${(selected.score * 100).toInt()}%)" to Color(0xFF2E7D32)
        item.confidence == MatchConfidence.MEDIUM -> "Review (${(selected.score * 100).toInt()}%)" to Color(0xFFEF6C00)
        else -> "Low match" to Color(0xFFC62828)
    }

    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "#${src.playlistPosition + 1} • ${src.title}",
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .background(statusBadge.second.copy(alpha = 0.72f))
                        .padding(horizontal = 8.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = statusBadge.first,
                        style = MaterialTheme.typography.labelSmall,
                        fontSize = 10.sp,
                        color = Color.White
                    )
                }
            }

            val metaParts = buildList {
                if (src.allArtistsLabel.isNotBlank()) add(src.allArtistsLabel)
                if (!src.albumName.isNullOrBlank()) add(src.albumName)
                src.durationMs?.let { add(formatDuration((it / 1000L).toInt())) }
                if (!src.isrc.isNullOrBlank()) add("ISRC ${src.isrc}")
            }.joinToString(" • ")

            if (metaParts.isNotBlank()) {
                Text(
                    text = metaParts,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (!src.isMatchable) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = src.unavailableReason ?: "Track unavailable for matching.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFFFAB91)
                )
                return@Column
            }

            Spacer(modifier = Modifier.height(8.dp))
            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
            Spacer(modifier = Modifier.height(8.dp))

            if (selected != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(RoundedCornerShape(6.dp))
                            .background(MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = Alignment.Center
                    ) {
                        if (!selected.thumbnailUrl.isNullOrBlank()) {
                            AsyncImage(
                                model = selected.thumbnailUrl,
                                contentDescription = selected.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(Icons.Rounded.MusicNote, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = selected.title,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val candSub = buildList {
                            if (selected.artist.isNotBlank()) add(selected.artist)
                            selected.durationSec?.let { add(formatDuration(it)) }
                            if (selected.matchNotes.isNotEmpty()) add(selected.matchNotes.first())
                        }.joinToString(" • ")
                        Text(
                            text = candSub,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { onPreviewTrack(selected.toTrack()) }) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = "Preview match", tint = accent)
                    }
                }
            } else {
                Text(
                    text = "No safe automatic match found on YouTube Music.",
                    style = MaterialTheme.typography.bodySmall,
                    color = Color(0xFFFFCC80)
                )
            }

            Spacer(modifier = Modifier.height(6.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (item.candidates.isNotEmpty()) {
                    TextButton(onClick = onToggleExpand, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                        Icon(Icons.Rounded.ExpandMore, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Options (${item.candidates.size})")
                    }
                }
                TextButton(onClick = onManualSearch, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                    Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Search")
                }
                Spacer(modifier = Modifier.weight(1f))
                TextButton(onClick = onToggleSkip, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp)) {
                    Icon(
                        if (item.skipped) Icons.Rounded.SwapHoriz else Icons.Rounded.VisibilityOff,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(if (item.skipped) "Restore" else "Skip")
                }
            }

            if (expanded && item.candidates.isNotEmpty()) {
                Spacer(modifier = Modifier.height(6.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    item.candidates.forEach { cand ->
                        val isChosen = cand.videoId == selected?.videoId
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .background(if (isChosen) accent.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.06f))
                                .border(
                                    width = 0.5.dp,
                                    color = if (isChosen) accent else Color.White.copy(alpha = 0.12f),
                                    shape = RoundedCornerShape(10.dp)
                                )
                                .clickable { onSelectCandidate(cand) }
                                .padding(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(cand.title, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${cand.artist} • ${(cand.score * 100).toInt()}% • ${cand.matchNotes.joinToString(", ")}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            IconButton(onClick = { onPreviewTrack(cand.toTrack()) }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Preview", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ResultStageContent(
    reports: List<ImportSummaryReport>,
    hasFailure: Boolean,
    accent: Color,
    onOpenPlaylist: (String) -> Unit,
    onRetryFailed: () -> Unit,
    onImportMore: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        items(reports, key = { it.draftId }) { rep ->
            GlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp),
                strongTint = true
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = if (rep.failedCount > 0) Icons.Rounded.WarningAmber else Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = if (rep.failedCount > 0) Color(0xFFFFCA28) else Color(0xFF66BB6A)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = rep.playlistTitle,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Added: ${rep.addedCount} • Skipped: ${rep.skippedCount} • Unavailable: ${rep.unavailableCount} • Failed: ${rep.failedCount}",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    if (rep.ytmPlaylistId != null) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = { onOpenPlaylist(rep.ytmPlaylistId) },
                            colors = ButtonDefaults.buttonColors(containerColor = accent)
                        ) {
                            Text("Open Playlist in YouTube Music")
                        }
                    }
                }
            }
        }

        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (hasFailure) {
                    Button(
                        onClick = onRetryFailed,
                        colors = ButtonDefaults.buttonColors(containerColor = accent)
                    ) {
                        Text("Retry Failed Additions")
                    }
                }
                OutlinedButton(onClick = onImportMore) {
                    Text("Import Another Playlist")
                }
            }
        }
    }
}

@Composable
private fun ManualMatchSearchDialog(
    initialQuery: String,
    accent: Color,
    onSearch: suspend (String) -> Pair<List<Track>, String?>,
    onPreviewTrack: (Track) -> Unit,
    onSelectTrack: (Track) -> Unit,
    onDismiss: () -> Unit
) {
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf(initialQuery) }
    var isSearching by remember { mutableStateOf(false) }
    var results by remember { mutableStateOf<List<Track>>(emptyList()) }
    var errorText by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface,
        title = { Text("Search YouTube Music", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        modifier = Modifier.weight(1f),
                        label = { Text("Song or artist") }
                    )
                    Button(
                        onClick = {
                            scope.launch {
                                isSearching = true
                                errorText = null
                                val (res, err) = onSearch(query)
                                results = res
                                errorText = err
                                isSearching = false
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = accent)
                    ) {
                        Text("Go")
                    }
                }
                if (isSearching) {
                    LinearProgressIndicator(color = accent, modifier = Modifier.fillMaxWidth())
                }
                if (errorText != null) {
                    Text(errorText.orEmpty(), color = Color(0xFFFF8A80), style = MaterialTheme.typography.bodySmall)
                }
                LazyColumn(modifier = Modifier.height(260.dp)) {
                    items(results, key = { it.id }) { track ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectTrack(track) }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(track.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val sub = listOfNotNull(
                                    track.artist.takeIf { it.isNotBlank() },
                                    track.durationSec?.let { formatDuration(it) }
                                ).joinToString(" • ")
                                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { onPreviewTrack(track) }) {
                                Icon(Icons.Rounded.PlayArrow, contentDescription = "Preview", tint = accent)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}
