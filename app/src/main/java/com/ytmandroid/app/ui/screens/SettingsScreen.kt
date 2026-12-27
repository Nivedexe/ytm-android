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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lyrics
import androidx.compose.material.icons.rounded.OndemandVideo
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.ytmandroid.app.data.auth.GoogleSession
import com.ytmandroid.app.data.model.DownloadedTrack
import com.ytmandroid.app.data.settings.AppSettings
import com.ytmandroid.app.data.settings.AppThemeId
import com.ytmandroid.app.data.settings.AudioQuality
import com.ytmandroid.app.data.settings.CrossfadeStyle
import com.ytmandroid.app.data.settings.DownloadFormat
import com.ytmandroid.app.data.settings.DownloadLyricsMode
import com.ytmandroid.app.data.settings.EqPreset
import com.ytmandroid.app.data.settings.GlassIntensity
import com.ytmandroid.app.data.settings.LiquidGlassStyle
import com.ytmandroid.app.data.settings.LyricsFontSize
import com.ytmandroid.app.data.settings.LyricsSource
import com.ytmandroid.app.data.settings.StartPage
import com.ytmandroid.app.ui.components.AnimatedGlassBackdrop
import com.ytmandroid.app.ui.components.GlassSurface
import com.ytmandroid.app.ui.theme.AppThemes
import kotlin.math.roundToInt
import kotlin.math.roundToLong

enum class SettingsCategory(
    val group: String,
    val title: String,
    val icon: ImageVector,
    val keywords: String
) {
    PLAYBACK("Listening", "Playback", Icons.Rounded.PlayArrow, "quality stream speed silence sleep timer radio autoplay hls crossfade shuffle unplayed"),
    SOUND("Listening", "Sound", Icons.Rounded.GraphicEq, "normalization loudness bass boost audio"),
    EQUALIZER("Listening", "Equalizer", Icons.Rounded.Equalizer, "eq bands preset frequency bass treble"),
    LYRICS("Listening", "Lyrics", Icons.Rounded.Lyrics, "karaoke synced offset source translation romanization font blur"),
    MUSIC_VIDEOS("Listening", "Music videos", Icons.Rounded.OndemandVideo, "sponsorblock skip non-music segments"),
    CONTENT("Listening", "Content & ratings", Icons.Rounded.Shield, "explicit restricted safe mode"),
    THEMES("Look", "Themes", Icons.Rounded.Palette, "theme color apple music spicy material oled ocean emerald light"),
    APPEARANCE("Look", "Appearance", Icons.Rounded.Tune, "glassmorphism liquid glass clear regular chromatic aberration rgb frosted animated background artwork thumbnail visualizer pill opacity mini player"),
    ACCOUNT("Accounts", "Account", Icons.Rounded.AccountCircle, "google sign in sign out profile cookies browser spotify import playlists csv"),
    GENERAL("App", "General", Icons.Rounded.Settings, "start page default search history share youtube links import playlists spotify"),
    DOWNLOADS("App", "Downloads", Icons.Rounded.Download, "offline folder format m4a opus liked songs lyrics lrc"),
    ADVANCED("App", "Advanced", Icons.Rounded.Build, "hls cache clear diagnostics"),
    ABOUT("App", "About", Icons.Rounded.Info, "version license ytm-rs open source")
}

@Composable
fun SettingsScreen(
    initialCategory: SettingsCategory?,
    settings: AppSettings,
    session: GoogleSession?,
    downloads: List<DownloadedTrack>,
    artworkUrl: String?,
    sleepTimerRemainingMs: Long?,
    onClose: () -> Unit,
    onSignInClick: () -> Unit,
    onSignInCookiesClick: () -> Unit,
    onSignOutClick: () -> Unit,
    onOpenImportPlaylists: () -> Unit = {},
    onAudioQualityChange: (AudioQuality) -> Unit,
    onPreferHlsChange: (Boolean) -> Unit,
    onAutoPlayRadioChange: (Boolean) -> Unit,
    onPlaybackSpeedChange: (Float) -> Unit,
    onSkipSilenceChange: (Boolean) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
    onCrossfadeEnabledChange: (Boolean) -> Unit,
    onCrossfadeSecondsChange: (Int) -> Unit,
    onCrossfadeStyleChange: (CrossfadeStyle) -> Unit,
    onShuffleUnplayedOnlyChange: (Boolean) -> Unit,
    onSetSleepTimer: (Int) -> Unit,
    onVolumeNormChange: (Boolean) -> Unit,
    onBassBoostChange: (Int) -> Unit,
    onEqEnabledChange: (Boolean) -> Unit,
    onEqPresetChange: (EqPreset) -> Unit,
    onEqBandChange: (Int, Int) -> Unit,
    onLyricsSourceChange: (LyricsSource) -> Unit,
    onLyricsFontSizeChange: (LyricsFontSize) -> Unit,
    onLyricsOffsetChange: (Long) -> Unit,
    onLyricsAutoScrollChange: (Boolean) -> Unit,
    onLyricsShowTranslationChange: (Boolean) -> Unit,
    onLyricsTranslationLangChange: (String) -> Unit,
    onLyricsShowRomanizationChange: (Boolean) -> Unit,
    onLyricsBlurInactiveChange: (Boolean) -> Unit,
    onSponsorBlockChange: (Boolean) -> Unit,
    onHideExplicitChange: (Boolean) -> Unit,
    onRestrictedModeChange: (Boolean) -> Unit,
    onThemeChange: (AppThemeId) -> Unit,
    onAccentFollowsArtworkChange: (Boolean) -> Unit,
    onGlassIntensityChange: (GlassIntensity) -> Unit,
    onGlassStyleChange: (LiquidGlassStyle) -> Unit,
    onAnimatedBackgroundChange: (Boolean) -> Unit,
    onHighResArtworkChange: (Boolean) -> Unit,
    onShowVisualizerChange: (Boolean) -> Unit,
    onPillOpacityChange: (Float) -> Unit,
    onStartPageChange: (StartPage) -> Unit,
    onShareYoutubeLinksChange: (Boolean) -> Unit,
    onClearRecentSearches: () -> Unit,
    onUnhideHomeSection: (String) -> Unit,
    onDownloadFormatChange: (DownloadFormat) -> Unit,
    onDownloadLikedSongsChange: (Boolean) -> Unit,
    onDownloadsSeparateFoldersChange: (Boolean) -> Unit,
    onDownloadLyricsModeChange: (DownloadLyricsMode) -> Unit,
    onSaveToPublicMusicChange: (Boolean) -> Unit,
    onClearAllDownloads: () -> Unit,
    onClearLyricsCache: () -> Unit,
    modifier: Modifier = Modifier
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember(initialCategory) { mutableStateOf(initialCategory) }

    val filteredCategories = remember(searchQuery) {
        val q = searchQuery.trim().lowercase()
        if (q.isEmpty()) SettingsCategory.entries
        else SettingsCategory.entries.filter {
            it.title.lowercase().contains(q) ||
                it.group.lowercase().contains(q) ||
                it.keywords.contains(q)
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        AnimatedGlassBackdrop(artworkUrl = artworkUrl, strongMode = false)

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
            val isWide = maxWidth >= 680.dp
            val activeCategory = selectedCategory ?: SettingsCategory.PLAYBACK

            if (isWide) {
                // Desktop ytm-rs split-pane layout (Screenshot 5!)
                Row(modifier = Modifier.fillMaxSize()) {
                    SettingsSidebar(
                        searchQuery = searchQuery,
                        onSearchQueryChange = { searchQuery = it },
                        categories = filteredCategories,
                        selected = activeCategory,
                        onSelect = { selectedCategory = it },
                        modifier = Modifier
                            .width(250.dp)
                            .fillMaxHeight()
                    )
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Settings  ›  ${activeCategory.title}",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            IconButton(onClick = onClose) {
                                Icon(Icons.Rounded.Close, contentDescription = "Close Settings")
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                        SettingsDetailContent(
                            category = activeCategory,
                            settings = settings,
                            session = session,
                            downloads = downloads,
                            sleepTimerRemainingMs = sleepTimerRemainingMs,
                            onSignInClick = onSignInClick,
                            onSignInCookiesClick = onSignInCookiesClick,
                            onSignOutClick = onSignOutClick,
                            onOpenImportPlaylists = onOpenImportPlaylists,
                            onAudioQualityChange = onAudioQualityChange,
                            onPreferHlsChange = onPreferHlsChange,
                            onAutoPlayRadioChange = onAutoPlayRadioChange,
                            onPlaybackSpeedChange = onPlaybackSpeedChange,
                            onSkipSilenceChange = onSkipSilenceChange,
                            onKeepScreenOnChange = onKeepScreenOnChange,
                            onCrossfadeEnabledChange = onCrossfadeEnabledChange,
                            onCrossfadeSecondsChange = onCrossfadeSecondsChange,
                            onCrossfadeStyleChange = onCrossfadeStyleChange,
                            onShuffleUnplayedOnlyChange = onShuffleUnplayedOnlyChange,
                            onSetSleepTimer = onSetSleepTimer,
                            onVolumeNormChange = onVolumeNormChange,
                            onBassBoostChange = onBassBoostChange,
                            onEqEnabledChange = onEqEnabledChange,
                            onEqPresetChange = onEqPresetChange,
                            onEqBandChange = onEqBandChange,
                            onLyricsSourceChange = onLyricsSourceChange,
                            onLyricsFontSizeChange = onLyricsFontSizeChange,
                            onLyricsOffsetChange = onLyricsOffsetChange,
                            onLyricsAutoScrollChange = onLyricsAutoScrollChange,
                            onLyricsShowTranslationChange = onLyricsShowTranslationChange,
                            onLyricsTranslationLangChange = onLyricsTranslationLangChange,
                            onLyricsShowRomanizationChange = onLyricsShowRomanizationChange,
                            onLyricsBlurInactiveChange = onLyricsBlurInactiveChange,
                            onSponsorBlockChange = onSponsorBlockChange,
                            onHideExplicitChange = onHideExplicitChange,
                            onRestrictedModeChange = onRestrictedModeChange,
                            onThemeChange = onThemeChange,
                            onAccentFollowsArtworkChange = onAccentFollowsArtworkChange,
                            onGlassIntensityChange = onGlassIntensityChange,
                            onGlassStyleChange = onGlassStyleChange,
                            onAnimatedBackgroundChange = onAnimatedBackgroundChange,
                            onHighResArtworkChange = onHighResArtworkChange,
                            onShowVisualizerChange = onShowVisualizerChange,
                            onPillOpacityChange = onPillOpacityChange,
                            onStartPageChange = onStartPageChange,
                            onShareYoutubeLinksChange = onShareYoutubeLinksChange,
                            onClearRecentSearches = onClearRecentSearches,
                            onUnhideHomeSection = onUnhideHomeSection,
                            onDownloadFormatChange = onDownloadFormatChange,
                            onDownloadLikedSongsChange = onDownloadLikedSongsChange,
                            onDownloadsSeparateFoldersChange = onDownloadsSeparateFoldersChange,
                            onDownloadLyricsModeChange = onDownloadLyricsModeChange,
                            onSaveToPublicMusicChange = onSaveToPublicMusicChange,
                            onClearAllDownloads = onClearAllDownloads,
                            onClearLyricsCache = onClearLyricsCache
                        )
                    }
                }
            } else {
                // Compact phone layout: Categorized Desktop Settings menu -> drill into page with breadcrumb
                val current = selectedCategory
                if (current == null) {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = onClose) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                                }
                                Text(
                                    text = "Settings",
                                    style = MaterialTheme.typography.titleLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        SettingsSidebar(
                            searchQuery = searchQuery,
                            onSearchQueryChange = { searchQuery = it },
                            categories = filteredCategories,
                            selected = null,
                            onSelect = { selectedCategory = it },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(onClick = { selectedCategory = null }) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "All Settings")
                                }
                                Text(
                                    text = "Settings  ›  ${current.title}",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            IconButton(onClick = onClose) {
                                Icon(Icons.Rounded.Close, contentDescription = "Close Settings")
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
                        SettingsDetailContent(
                            category = current,
                            settings = settings,
                            session = session,
                            downloads = downloads,
                            sleepTimerRemainingMs = sleepTimerRemainingMs,
                            onSignInClick = onSignInClick,
                            onSignInCookiesClick = onSignInCookiesClick,
                            onSignOutClick = onSignOutClick,
                            onOpenImportPlaylists = onOpenImportPlaylists,
                            onAudioQualityChange = onAudioQualityChange,
                            onPreferHlsChange = onPreferHlsChange,
                            onAutoPlayRadioChange = onAutoPlayRadioChange,
                            onPlaybackSpeedChange = onPlaybackSpeedChange,
                            onSkipSilenceChange = onSkipSilenceChange,
                            onKeepScreenOnChange = onKeepScreenOnChange,
                            onCrossfadeEnabledChange = onCrossfadeEnabledChange,
                            onCrossfadeSecondsChange = onCrossfadeSecondsChange,
                            onCrossfadeStyleChange = onCrossfadeStyleChange,
                            onShuffleUnplayedOnlyChange = onShuffleUnplayedOnlyChange,
                            onSetSleepTimer = onSetSleepTimer,
                            onVolumeNormChange = onVolumeNormChange,
                            onBassBoostChange = onBassBoostChange,
                            onEqEnabledChange = onEqEnabledChange,
                            onEqPresetChange = onEqPresetChange,
                            onEqBandChange = onEqBandChange,
                            onLyricsSourceChange = onLyricsSourceChange,
                            onLyricsFontSizeChange = onLyricsFontSizeChange,
                            onLyricsOffsetChange = onLyricsOffsetChange,
                            onLyricsAutoScrollChange = onLyricsAutoScrollChange,
                            onLyricsShowTranslationChange = onLyricsShowTranslationChange,
                            onLyricsTranslationLangChange = onLyricsTranslationLangChange,
                            onLyricsShowRomanizationChange = onLyricsShowRomanizationChange,
                            onLyricsBlurInactiveChange = onLyricsBlurInactiveChange,
                            onSponsorBlockChange = onSponsorBlockChange,
                            onHideExplicitChange = onHideExplicitChange,
                            onRestrictedModeChange = onRestrictedModeChange,
                            onThemeChange = onThemeChange,
                            onAccentFollowsArtworkChange = onAccentFollowsArtworkChange,
                            onGlassIntensityChange = onGlassIntensityChange,
                            onGlassStyleChange = onGlassStyleChange,
                            onAnimatedBackgroundChange = onAnimatedBackgroundChange,
                            onHighResArtworkChange = onHighResArtworkChange,
                            onShowVisualizerChange = onShowVisualizerChange,
                            onPillOpacityChange = onPillOpacityChange,
                            onStartPageChange = onStartPageChange,
                            onShareYoutubeLinksChange = onShareYoutubeLinksChange,
                            onClearRecentSearches = onClearRecentSearches,
                            onUnhideHomeSection = onUnhideHomeSection,
                            onDownloadFormatChange = onDownloadFormatChange,
                            onDownloadLikedSongsChange = onDownloadLikedSongsChange,
                            onDownloadsSeparateFoldersChange = onDownloadsSeparateFoldersChange,
                            onDownloadLyricsModeChange = onDownloadLyricsModeChange,
                            onSaveToPublicMusicChange = onSaveToPublicMusicChange,
                            onClearAllDownloads = onClearAllDownloads,
                            onClearLyricsCache = onClearLyricsCache
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsSidebar(
    searchQuery: String,
    onSearchQueryChange: (String) -> Unit,
    categories: List<SettingsCategory>,
    selected: SettingsCategory?,
    onSelect: (SettingsCategory) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = MaterialTheme.colorScheme.primary
    val groups = listOf("Listening", "Look", "Accounts", "App")

    LazyColumn(
        modifier = modifier.padding(horizontal = 12.dp),
        contentPadding = PaddingValues(top = 6.dp, bottom = 28.dp)
    ) {
        item {
            GlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp),
                shape = RoundedCornerShape(12.dp),
                strongTint = true
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Search,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Box(modifier = Modifier.weight(1f)) {
                        if (searchQuery.isEmpty()) {
                            Text(
                                text = "Search settings",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 14.sp
                            )
                        }
                        BasicTextField(
                            value = searchQuery,
                            onValueChange = onSearchQueryChange,
                            singleLine = true,
                            textStyle = TextStyle(
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 14.sp
                            ),
                            cursorBrush = SolidColor(accent),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (searchQuery.isNotEmpty()) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Clear",
                            modifier = Modifier
                                .size(18.dp)
                                .clickable { onSearchQueryChange("") }
                        )
                    }
                }
            }
        }

        for (groupName in groups) {
            val itemsInGroup = categories.filter { it.group == groupName }
            if (itemsInGroup.isEmpty()) continue
            item {
                Text(
                    text = groupName,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 10.dp, top = 12.dp, bottom = 6.dp)
                )
            }
            items(itemsInGroup) { cat ->
                val isSel = cat == selected
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .background(
                            if (isSel) MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
                            else Color.Transparent
                        )
                        .clickable { onSelect(cat) }
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = cat.icon,
                        contentDescription = null,
                        tint = if (isSel) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Text(
                        text = cat.title,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = if (isSel) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isSel) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f)
                    )
                    if (selected == null) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SettingsDetailContent(
    category: SettingsCategory,
    settings: AppSettings,
    session: GoogleSession?,
    downloads: List<DownloadedTrack>,
    sleepTimerRemainingMs: Long?,
    onSignInClick: () -> Unit,
    onSignInCookiesClick: () -> Unit,
    onSignOutClick: () -> Unit,
    onOpenImportPlaylists: () -> Unit = {},
    onAudioQualityChange: (AudioQuality) -> Unit,
    onPreferHlsChange: (Boolean) -> Unit,
    onAutoPlayRadioChange: (Boolean) -> Unit,
    onPlaybackSpeedChange: (Float) -> Unit,
    onSkipSilenceChange: (Boolean) -> Unit,
    onKeepScreenOnChange: (Boolean) -> Unit,
    onCrossfadeEnabledChange: (Boolean) -> Unit,
    onCrossfadeSecondsChange: (Int) -> Unit,
    onCrossfadeStyleChange: (CrossfadeStyle) -> Unit,
    onShuffleUnplayedOnlyChange: (Boolean) -> Unit,
    onSetSleepTimer: (Int) -> Unit,
    onVolumeNormChange: (Boolean) -> Unit,
    onBassBoostChange: (Int) -> Unit,
    onEqEnabledChange: (Boolean) -> Unit,
    onEqPresetChange: (EqPreset) -> Unit,
    onEqBandChange: (Int, Int) -> Unit,
    onLyricsSourceChange: (LyricsSource) -> Unit,
    onLyricsFontSizeChange: (LyricsFontSize) -> Unit,
    onLyricsOffsetChange: (Long) -> Unit,
    onLyricsAutoScrollChange: (Boolean) -> Unit,
    onLyricsShowTranslationChange: (Boolean) -> Unit,
    onLyricsTranslationLangChange: (String) -> Unit,
    onLyricsShowRomanizationChange: (Boolean) -> Unit,
    onLyricsBlurInactiveChange: (Boolean) -> Unit,
    onSponsorBlockChange: (Boolean) -> Unit,
    onHideExplicitChange: (Boolean) -> Unit,
    onRestrictedModeChange: (Boolean) -> Unit,
    onThemeChange: (AppThemeId) -> Unit,
    onAccentFollowsArtworkChange: (Boolean) -> Unit,
    onGlassIntensityChange: (GlassIntensity) -> Unit,
    onGlassStyleChange: (LiquidGlassStyle) -> Unit,
    onAnimatedBackgroundChange: (Boolean) -> Unit,
    onHighResArtworkChange: (Boolean) -> Unit,
    onShowVisualizerChange: (Boolean) -> Unit,
    onPillOpacityChange: (Float) -> Unit,
    onStartPageChange: (StartPage) -> Unit,
    onShareYoutubeLinksChange: (Boolean) -> Unit,
    onClearRecentSearches: () -> Unit,
    onUnhideHomeSection: (String) -> Unit,
    onDownloadFormatChange: (DownloadFormat) -> Unit,
    onDownloadLikedSongsChange: (Boolean) -> Unit,
    onDownloadsSeparateFoldersChange: (Boolean) -> Unit,
    onDownloadLyricsModeChange: (DownloadLyricsMode) -> Unit,
    onSaveToPublicMusicChange: (Boolean) -> Unit,
    onClearAllDownloads: () -> Unit,
    onClearLyricsCache: () -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        when (category) {
            SettingsCategory.PLAYBACK -> {
                item {
                    DesktopGlassPanel {
                        Text("Streaming quality", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Spacer(modifier = Modifier.height(6.dp))
                        AudioQuality.entries.forEach { q ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onAudioQualityChange(q) }
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RadioButton(
                                    selected = settings.audioQuality == q,
                                    onClick = { onAudioQualityChange(q) },
                                    colors = RadioButtonDefaults.colors(selectedColor = accent)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Column {
                                    Text(q.label, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                    Text(q.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                        }

                        PanelDivider()
                        SettingsSwitchRow(
                            "Share as youtube.com links",
                            "Share regular youtube.com links instead of music.youtube.com links",
                            settings.shareYoutubeLinks,
                            onShareYoutubeLinksChange
                        )
                        PanelDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Playback speed: ${"%.2fx".format(settings.playbackSpeed)}", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            if (settings.playbackSpeed != 1.0f) {
                                TextButton(onClick = { onPlaybackSpeedChange(1.0f) }) { Text("Reset") }
                            }
                        }
                        Slider(
                            value = settings.playbackSpeed,
                            onValueChange = { raw ->
                                val snapped = (raw * 20f).roundToInt() / 20f
                                onPlaybackSpeedChange(snapped)
                            },
                            valueRange = 0.5f..2.0f,
                            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
                        )

                        PanelDivider()
                        Text(
                            text = if (sleepTimerRemainingMs != null) {
                                "Sleep timer (${(sleepTimerRemainingMs / 60_000L) + 1} min left)"
                            } else {
                                "Sleep timer"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(listOf(0, 15, 30, 45, 60)) { mins ->
                                FilterChip(
                                    selected = (mins == 0 && sleepTimerRemainingMs == null),
                                    onClick = { onSetSleepTimer(mins) },
                                    label = { Text(if (mins == 0) "Off" else "${mins}m") },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = accent,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                        }

                        PanelDivider()
                        SettingsSwitchRow("Auto-play song radio", "Queue similar songs automatically when playing a track", settings.autoPlayRadio, onAutoPlayRadioChange)
                        PanelDivider()
                        SettingsSwitchRow(
                            "Shuffle only unplayed tracks",
                            "When shuffle is on, keep already-played songs out of rotation until the queue finishes",
                            settings.shuffleUnplayedOnly,
                            onShuffleUnplayedOnlyChange
                        )
                        PanelDivider()
                        SettingsSwitchRow(
                            "Crossfade songs",
                            "Blend the end of each song smoothly into the start of the next",
                            settings.crossfadeEnabled,
                            onCrossfadeEnabledChange
                        )
                        if (settings.crossfadeEnabled) {
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                "Crossfade length: ${settings.crossfadeSeconds}s",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            Slider(
                                value = settings.crossfadeSeconds.toFloat(),
                                onValueChange = { onCrossfadeSecondsChange(it.roundToInt()) },
                                valueRange = 1f..12f,
                                steps = 10,
                                colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("Crossfade style", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Spacer(modifier = Modifier.height(6.dp))
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(CrossfadeStyle.entries) { style ->
                                    FilterChip(
                                        selected = settings.crossfadeStyle == style,
                                        onClick = { onCrossfadeStyleChange(style) },
                                        label = { Text(style.label) },
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = accent,
                                            selectedLabelColor = Color.White
                                        )
                                    )
                                }
                            }
                        }
                        PanelDivider()
                        SettingsSwitchRow("Skip silence", "Jump over silent sections automatically", settings.skipSilence, onSkipSilenceChange)
                        PanelDivider()
                        SettingsSwitchRow("Keep screen on while playing", "Prevent display sleep during playback", settings.keepScreenOn, onKeepScreenOnChange)
                    }
                }
            }

            SettingsCategory.SOUND -> {
                item {
                    DesktopGlassPanel {
                        SettingsSwitchRow(
                            "Volume normalization",
                            "Apply gentle loudness leveling across quiet and loud tracks",
                            settings.volumeNormalization,
                            onVolumeNormChange
                        )
                        PanelDivider()
                        Text(
                            text = "Bass boost: ${settings.bassBoostStrength / 10}%",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Slider(
                            value = settings.bassBoostStrength.toFloat(),
                            onValueChange = { onBassBoostChange(it.roundToInt()) },
                            valueRange = 0f..1000f,
                            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
                        )
                    }
                }
            }

            SettingsCategory.EQUALIZER -> {
                item {
                    DesktopGlassPanel {
                        SettingsSwitchRow(
                            "Enable Equalizer",
                            "Real-time 5-band audio equalizer applied to ExoPlayer output",
                            settings.eqEnabled,
                            onEqEnabledChange
                        )
                        PanelDivider()
                        Text("Presets", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Spacer(modifier = Modifier.height(6.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(EqPreset.entries) { preset ->
                                FilterChip(
                                    selected = settings.eqPreset == preset,
                                    onClick = { onEqPresetChange(preset) },
                                    label = { Text(preset.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = accent,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                        }
                        PanelDivider()
                        val labels = listOf("60 Hz", "230 Hz", "910 Hz", "3.6 kHz", "14 kHz")
                        labels.forEachIndexed { idx, hz ->
                            val db = settings.eqBandsMb.getOrElse(idx) { 0 } / 100.0
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(hz, style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(56.dp))
                                Slider(
                                    value = settings.eqBandsMb.getOrElse(idx) { 0 }.toFloat(),
                                    onValueChange = { onEqBandChange(idx, it.roundToInt()) },
                                    valueRange = -1200f..1200f,
                                    enabled = settings.eqEnabled,
                                    modifier = Modifier.weight(1f),
                                    colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
                                )
                                Text(
                                    text = "%+.1f dB".format(db),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.width(52.dp)
                                )
                            }
                        }
                    }
                }
            }

            SettingsCategory.LYRICS -> {
                item {
                    DesktopGlassPanel {
                        Text("Lyrics source order", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Spacer(modifier = Modifier.height(6.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(LyricsSource.entries) { src ->
                                FilterChip(
                                    selected = settings.lyricsSource == src,
                                    onClick = { onLyricsSourceChange(src) },
                                    label = { Text(src.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = accent,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                        }
                        PanelDivider()
                        Text("Font size", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LyricsFontSize.entries.forEach { size ->
                                FilterChip(
                                    selected = settings.lyricsFontSize == size,
                                    onClick = { onLyricsFontSizeChange(size) },
                                    label = { Text(size.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = accent,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                        }
                        PanelDivider()
                        SettingsSwitchRow(
                            "Share as youtube.com links",
                            "Share regular youtube.com links instead of music.youtube.com links",
                            settings.shareYoutubeLinks,
                            onShareYoutubeLinksChange
                        )
                        PanelDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("Timing offset: ${"%+.1fs".format(settings.lyricsOffsetMs / 1000.0)}", style = MaterialTheme.typography.bodyMedium)
                            if (settings.lyricsOffsetMs != 0L) {
                                TextButton(onClick = { onLyricsOffsetChange(0L) }) { Text("Reset") }
                            }
                        }
                        Slider(
                            value = settings.lyricsOffsetMs.toFloat(),
                            onValueChange = { raw ->
                                onLyricsOffsetChange(((raw / 100f).roundToLong() * 100L).coerceIn(-3000L, 3000L))
                            },
                            valueRange = -3000f..3000f,
                            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
                        )
                        PanelDivider()
                        SettingsSwitchRow("Auto-scroll synced lyrics", "Follow active lyric lines during playback", settings.lyricsAutoScroll, onLyricsAutoScrollChange)
                        PanelDivider()
                        SettingsSwitchRow("Blur inactive lines", "Apple Music / Better Lyrics depth focus on active line", settings.lyricsBlurInactive, onLyricsBlurInactiveChange)
                        PanelDivider()
                        SettingsSwitchRow("Show romanization", "Transliterate non-Latin lyrics (Japanese, Hindi, Malayalam, Korean...)", settings.lyricsShowRomanization, onLyricsShowRomanizationChange)
                        PanelDivider()
                        SettingsSwitchRow("Show translation", "Translate lyric lines underneath each line", settings.lyricsShowTranslation, onLyricsShowTranslationChange)
                        if (settings.lyricsShowTranslation) {
                            Spacer(modifier = Modifier.height(8.dp))
                            val langs = listOf("en" to "English", "hi" to "Hindi", "ml" to "Malayalam", "ta" to "Tamil", "es" to "Spanish", "fr" to "French", "ja" to "Japanese", "ko" to "Korean")
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                items(langs) { (code, label) ->
                                    FilterChip(
                                        selected = settings.lyricsTranslationLang == code,
                                        onClick = { onLyricsTranslationLangChange(code) },
                                        label = { Text(label) },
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
            }

            SettingsCategory.MUSIC_VIDEOS -> {
                item {
                    DesktopGlassPanel {
                        SettingsSwitchRow(
                            "SponsorBlock — skip non-music segments",
                            "Automatically skip talking, skits, intros, and sponsor breaks via sponsor.ajay.app (privacy-preserving hash prefix)",
                            settings.sponsorBlockEnabled,
                            onSponsorBlockChange
                        )
                    }
                }
            }

            SettingsCategory.CONTENT -> {
                item {
                    DesktopGlassPanel {
                        SettingsSwitchRow(
                            "Hide explicit songs",
                            "Leave tracks marked Explicit (E) out of shelves, search, and radio",
                            settings.hideExplicit,
                            onHideExplicitChange
                        )
                        PanelDivider()
                        SettingsSwitchRow(
                            "YouTube Restricted Mode",
                            "Ask YouTube Music to filter mature content on browse and search requests",
                            settings.restrictedMode,
                            onRestrictedModeChange
                        )
                    }
                }
            }

            SettingsCategory.THEMES -> {
                item {
                    Text(
                        text = "Pick a desktop-inspired theme. Each theme restyles the entire app and animated backdrop.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    val themeRows = AppThemeId.entries.chunked(2)
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        for (row in themeRows) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                for (t in row) {
                                    val spec = AppThemes.specFor(t)
                                    val selected = settings.themeId == t
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(90.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(
                                                Brush.linearGradient(
                                                    listOf(spec.orb1, spec.background, spec.orb2)
                                                )
                                            )
                                            .border(
                                                width = if (selected) 2.dp else 1.dp,
                                                color = if (selected) accent else Color.White.copy(alpha = 0.14f),
                                                shape = RoundedCornerShape(14.dp)
                                            )
                                            .clickable { onThemeChange(t) }
                                            .padding(12.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(16.dp)
                                                .clip(CircleShape)
                                                .background(spec.accent)
                                                .align(Alignment.TopEnd)
                                        )
                                        Text(
                                            text = t.label,
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Bold,
                                            color = spec.onSurface,
                                            modifier = Modifier.align(Alignment.BottomStart)
                                        )
                                    }
                                }
                                if (row.size == 1) Spacer(modifier = Modifier.weight(1f))
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    DesktopGlassPanel {
                        SettingsSwitchRow(
                            "Accent follows album art",
                            "Dynamically lift the highlight color from the current song's cover art",
                            settings.accentFollowsArtwork,
                            onAccentFollowsArtworkChange
                        )
                    }
                }
            }

            SettingsCategory.APPEARANCE -> {
                item {
                    DesktopGlassPanel {
                        Text("Liquid Glass style", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(
                            settings.glassStyle.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            LiquidGlassStyle.entries.forEach { style ->
                                FilterChip(
                                    selected = settings.glassStyle == style,
                                    onClick = { onGlassStyleChange(style) },
                                    label = { Text(style.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = accent,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                        }
                        PanelDivider()
                        Text("Glassmorphism / Frosted glass", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Text(
                            "Translucent frosted surfaces, specular borders, and ambient glow",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            GlassIntensity.entries.forEach { level ->
                                FilterChip(
                                    selected = settings.glassIntensity == level,
                                    onClick = { onGlassIntensityChange(level) },
                                    label = { Text(level.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = accent,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                        }
                        PanelDivider()
                        SettingsSwitchRow(
                            "Animated album-art background",
                            "Kawarp-style drifting blurred cover art & color mesh behind the app and Now Playing",
                            settings.animatedBackground,
                            onAnimatedBackgroundChange
                        )
                        PanelDivider()
                        SettingsSwitchRow(
                            "High-resolution thumbnails & covers",
                            "Load sharp 544px–1080px artwork just like the desktop app",
                            settings.highResArtwork,
                            onHighResArtworkChange
                        )
                        PanelDivider()
                        SettingsSwitchRow(
                            "Audio visualizer in Now Playing",
                            "Show animated equalizer bars beneath the album artwork",
                            settings.showVisualizer,
                            onShowVisualizerChange
                        )
                        PanelDivider()
                        Text(
                            "Mini player & dock pill opacity: ${(settings.pillOpacity * 100f).roundToInt()}%",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            "Lets the ocean glow & artwork behind the floating pill bars show through while keeping text and icons crisp",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Slider(
                            value = settings.pillOpacity,
                            onValueChange = { raw ->
                                val snapped = (raw * 20f).roundToInt() / 20f
                                onPillOpacityChange(snapped)
                            },
                            valueRange = 0.10f..1.0f,
                            colors = SliderDefaults.colors(thumbColor = accent, activeTrackColor = accent)
                        )
                    }
                }
            }

            SettingsCategory.ACCOUNT -> {
                item {
                    DesktopGlassPanel {
                        if (session != null) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .background(MaterialTheme.colorScheme.surfaceVariant),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (!session.accountPhotoUrl.isNullOrBlank()) {
                                            AsyncImage(
                                                model = session.accountPhotoUrl,
                                                contentDescription = session.accountName,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.matchParentSize()
                                            )
                                        } else {
                                            Icon(Icons.Rounded.AccountCircle, contentDescription = null)
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column {
                                        Text(session.accountName ?: "Signed in", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                        Text("YouTube Music connected", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    }
                                }
                                OutlinedButton(onClick = onSignOutClick) { Text("Sign out") }
                            }
                        } else {
                            Text(
                                "Sign in with Google to access your personalized Home feed, Liked Music, playlists, albums, artists, and history.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = onSignInClick,
                                colors = ButtonDefaults.buttonColors(containerColor = accent)
                            ) { Text("Sign in with Google") }
                        }
                        PanelDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Sign in with cookies", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                Text(
                                    "Paste the Cookie header from music.youtube.com if the sign-in window doesn't work",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            OutlinedButton(onClick = onSignInCookiesClick) { Text("Paste") }
                        }
                        PanelDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Import playlists", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                                Text(
                                    "Transfer Spotify playlists via OAuth PKCE, URL, or CSV",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            OutlinedButton(onClick = onOpenImportPlaylists) { Text("Open") }
                        }
                    }
                }
            }

            SettingsCategory.GENERAL -> {
                item {
                    DesktopGlassPanel {
                        Text("Start page", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            StartPage.entries.forEach { page ->
                                FilterChip(
                                    selected = settings.startPage == page,
                                    onClick = { onStartPageChange(page) },
                                    label = { Text(page.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = accent,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                        }
                        PanelDivider()
                        SettingsSwitchRow(
                            "Share as youtube.com links",
                            "Share regular youtube.com links instead of music.youtube.com links",
                            settings.shareYoutubeLinks,
                            onShareYoutubeLinksChange
                        )
                        PanelDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Search history", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "${settings.recentSearches.size} saved searches",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OutlinedButton(
                                onClick = onClearRecentSearches,
                                enabled = settings.recentSearches.isNotEmpty()
                            ) { Text("Clear") }
                        }
                    }
                    Spacer(modifier = Modifier.height(12.dp))
                    DesktopGlassPanel {
                        Text("Hidden Home sections", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            "Use the ⋮ menu on a Home shelf to hide it, or restore hidden shelves below.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        if (settings.hiddenHomeSections.isEmpty()) {
                            Text(
                                "No hidden Home sections",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            settings.hiddenHomeSections.forEachIndexed { idx, sectionTitle ->
                                if (idx > 0) PanelDivider()
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = sectionTitle,
                                        style = MaterialTheme.typography.bodyLarge,
                                        modifier = Modifier.weight(1f)
                                    )
                                    OutlinedButton(onClick = { onUnhideHomeSection(sectionTitle) }) {
                                        Text("Show")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            SettingsCategory.DOWNLOADS -> {
                item {
                    val totalMb = downloads.sumOf { it.sizeBytes }.toDouble() / (1024.0 * 1024.0)
                    Text(
                        text = "Download songs from their menu, or whole albums and playlists from their page. They're saved at the best quality and play from the file, even offline.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    DesktopGlassPanel {
                        Column {
                            Text("Download folder", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                            Text(
                                "Music/YTM Mobile (${downloads.size} songs • ${"%.1f".format(totalMb)} MB)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        PanelDivider()
                        SettingsSwitchRow(
                            "Download liked songs",
                            "Automatically download your liked songs when you open Library › Songs (signed in only)",
                            settings.downloadLikedSongs,
                            onDownloadLikedSongsChange
                        )
                        PanelDivider()
                        SettingsSwitchRow(
                            "Put albums and playlists in their own folder",
                            "Downloading an album or playlist saves its songs in a folder named after it",
                            settings.downloadsSeparateFolders,
                            onDownloadsSeparateFoldersChange
                        )
                        PanelDivider()
                        Text("Lyrics in the file", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        Text(
                            "Downloaded songs save companion lyrics (.lrc or .txt) alongside the audio",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DownloadLyricsMode.entries.forEach { mode ->
                                FilterChip(
                                    selected = settings.downloadLyricsMode == mode,
                                    onClick = { onDownloadLyricsModeChange(mode) },
                                    label = { Text(mode.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = accent,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                        }
                        PanelDivider()
                        Text("File format", style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
                        Text(
                            "AAC plays almost everywhere. Opus sounds slightly better at the same size.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            DownloadFormat.entries.forEach { fmt ->
                                FilterChip(
                                    selected = settings.downloadFormat == fmt,
                                    onClick = { onDownloadFormatChange(fmt) },
                                    label = { Text(fmt.label) },
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = accent,
                                        selectedLabelColor = Color.White
                                    )
                                )
                            }
                        }
                        PanelDivider()
                        SettingsSwitchRow(
                            "Save copy to device Music folder",
                            "Export downloaded audio into public Music/YTM Mobile",
                            settings.saveToPublicMusic,
                            onSaveToPublicMusicChange
                        )
                        if (downloads.isNotEmpty()) {
                            PanelDivider()
                            OutlinedButton(onClick = onClearAllDownloads) { Text("Delete all downloads") }
                        }
                    }
                }
            }

            SettingsCategory.ADVANCED -> {
                item {
                    DesktopGlassPanel {
                        SettingsSwitchRow(
                            "Prefer HLS audio stream",
                            "Use HLS segments instead of progressive audio when your network throttles direct URLs",
                            settings.preferHls,
                            onPreferHlsChange
                        )
                        PanelDivider()
                        SettingsSwitchRow(
                            "Share as youtube.com links",
                            "Share regular youtube.com links instead of music.youtube.com links",
                            settings.shareYoutubeLinks,
                            onShareYoutubeLinksChange
                        )
                        PanelDivider()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Lyrics cache", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    "Clear cached synced lyrics & translations",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            OutlinedButton(onClick = onClearLyricsCache) { Text("Clear") }
                        }
                    }
                }
            }

            SettingsCategory.ABOUT -> {
                item {
                    DesktopGlassPanel {
                        Text("YTM Mobile", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(4.dp))
                        Text("Version 6.1 • Native Android (Kotlin + Jetpack Compose + Media3 + Android Auto)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            "Inspired by ytm-rs (GPL-3.0). No Electron, no telemetry, direct YouTube Music InnerTube browsing, visionOS/iOS Producer audio streams, synced lyrics, SponsorBlock, and offline downloads.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopGlassPanel(content: @Composable () -> Unit) {
    GlassSurface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        strongTint = false
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            content()
        }
    }
}

@Composable
private fun PanelDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = 12.dp),
        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.45f)
    )
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    val accent = MaterialTheme.colorScheme.primary
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = Color.White,
                checkedTrackColor = accent
            )
        )
    }
}
