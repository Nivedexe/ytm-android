package com.ytmandroid.app.data.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class AudioQuality(val label: String, val description: String) {
    HIGH("High", "Best Opus / AAC (up to 160 kbps)"),
    MEDIUM("Medium", "AAC 128 kbps"),
    LOW("Low", "Data saver (~48 kbps)")
}

enum class LyricsSource(val label: String) {
    AUTO("Auto"),
    UNISON("Unison"),
    LRCLIB("LRCLib"),
    YOUTUBE("YouTube Music")
}

enum class LyricsFontSize(val label: String, val sp: Int) {
    SMALL("Small", 17),
    MEDIUM("Medium", 21),
    LARGE("Large", 26)
}

enum class DownloadFormat(val label: String, val extension: String) {
    M4A_AAC("AAC (.m4a)", "m4a"),
    OPUS_WEBM("Opus (.webm)", "webm")
}

enum class DownloadLyricsMode(val label: String) {
    OFF("Off"),
    TIMED("Timed (.lrc)"),
    PLAIN("Plain (.txt)")
}

enum class AppThemeId(val label: String, val isLight: Boolean) {
    YTM_RS("ytm-rs", false),
    APPLE_MUSIC("Apple Music", false),
    SPICY("Spicy", false),
    MATERIAL_3("Material 3", false),
    CLASSIC_OLED("Classic OLED", false),
    OCEAN_GLASS("Ocean Glass", false),
    EMERALD("Emerald", false),
    LIGHT_FROSTED("Light Frosted", true)
}

enum class GlassIntensity(val label: String) {
    OFF("Off"),
    SUBTLE("Subtle"),
    FULL("Full")
}

enum class LiquidGlassStyle(val label: String, val description: String) {
    CLEAR("Clear", "Crystal lens reflection, light 2.5dp blur & strong RGB chromatic edge dispersion"),
    REGULAR("Regular", "Frosted iOS 26.4 adaptive surface tint, 5.2dp+ height-scaled blur & hairline rim")
}

enum class StartPage(val label: String) {
    HOME("Home"),
    SEARCH("Search"),
    LIBRARY("Library")
}

enum class CrossfadeStyle(val label: String) {
    LINEAR("Linear"),
    SMOOTH("Smooth"),
    BASS_SWAP("Bass swap")
}

enum class EqPreset(val label: String, val bandsMb: List<Int>) {
    FLAT("Flat", listOf(0, 0, 0, 0, 0)),
    BASS_BOOST("Bass Boost", listOf(550, 350, 0, 100, 200)),
    POP("Pop", listOf(-100, 250, 400, 200, -100)),
    ROCK("Rock", listOf(450, 200, -150, 250, 450)),
    JAZZ("Jazz", listOf(300, 150, -150, 200, 350)),
    CLASSICAL("Classical", listOf(350, 200, -100, 250, 400)),
    VOCAL("Vocal", listOf(-200, -100, 400, 350, 100)),
    ELECTRONIC("Electronic", listOf(500, 300, 0, 250, 500)),
    CUSTOM("Custom", listOf(0, 0, 0, 0, 0))
}

data class AppSettings(
    // Listening -> Playback
    val audioQuality: AudioQuality = AudioQuality.HIGH,
    val preferHls: Boolean = false,
    val autoPlayRadio: Boolean = true,
    val playbackSpeed: Float = 1.0f,
    val skipSilence: Boolean = false,
    val keepScreenOn: Boolean = false,
    val crossfadeEnabled: Boolean = false,
    val crossfadeSeconds: Int = 5,
    val crossfadeStyle: CrossfadeStyle = CrossfadeStyle.SMOOTH,
    val shuffleUnplayedOnly: Boolean = false,
    // Listening -> Sound & Equalizer
    val volumeNormalization: Boolean = false,
    val eqEnabled: Boolean = false,
    val eqPreset: EqPreset = EqPreset.FLAT,
    val eqBandsMb: List<Int> = listOf(0, 0, 0, 0, 0),
    val bassBoostStrength: Int = 0,
    // Listening -> Lyrics
    val lyricsSource: LyricsSource = LyricsSource.AUTO,
    val lyricsFontSize: LyricsFontSize = LyricsFontSize.MEDIUM,
    val lyricsOffsetMs: Long = 0L,
    val lyricsAutoScroll: Boolean = true,
    val lyricsShowTranslation: Boolean = false,
    val lyricsTranslationLang: String = "en",
    val lyricsShowRomanization: Boolean = false,
    val lyricsBlurInactive: Boolean = true,
    // Listening -> Music videos & Content
    val sponsorBlockEnabled: Boolean = false,
    val hideExplicit: Boolean = false,
    val restrictedMode: Boolean = false,
    // Look -> Themes & Appearance
    val themeId: AppThemeId = AppThemeId.OCEAN_GLASS,
    val accentFollowsArtwork: Boolean = false,
    val glassIntensity: GlassIntensity = GlassIntensity.FULL,
    val glassStyle: LiquidGlassStyle = LiquidGlassStyle.CLEAR,
    val animatedBackground: Boolean = true,
    val highResArtwork: Boolean = true,
    val showVisualizer: Boolean = true,
    val pillOpacity: Float = 0.34f,
    // App -> General & Downloads
    val startPage: StartPage = StartPage.HOME,
    val shareYoutubeLinks: Boolean = false,
    val downloadFormat: DownloadFormat = DownloadFormat.M4A_AAC,
    val downloadLikedSongs: Boolean = false,
    val downloadsSeparateFolders: Boolean = true,
    val downloadLyricsMode: DownloadLyricsMode = DownloadLyricsMode.TIMED,
    val saveToPublicMusic: Boolean = true,
    val recentSearches: List<String> = emptyList(),
    val hiddenHomeSections: List<String> = emptyList()
)

class SettingsStore(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("ytm_settings", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(load())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun load(): AppSettings {
        val rawBands = prefs.getString("eq_bands_mb", null)
            ?.split(',')
            ?.mapNotNull { it.trim().toIntOrNull() }
            ?.takeIf { it.size == 5 }
            ?: listOf(0, 0, 0, 0, 0)

        val recent = prefs.getString("recent_searches", null)
            ?.split("\u001F")
            ?.filter { it.isNotBlank() }
            .orEmpty()

        val rawHidden = prefs.getString("hidden_home_sections", "").orEmpty()
        val hiddenHome = if (rawHidden.isBlank()) emptyList() else rawHidden.split("\u001F").filter { it.isNotBlank() }
        return AppSettings(
            audioQuality = enumOrDefault(prefs.getString("audio_quality", null), AudioQuality.HIGH),
            preferHls = prefs.getBoolean("prefer_hls", false),
            autoPlayRadio = prefs.getBoolean("auto_play_radio", true),
            playbackSpeed = prefs.getFloat("playback_speed", 1.0f).coerceIn(0.5f, 2.0f),
            skipSilence = prefs.getBoolean("skip_silence", false),
            keepScreenOn = prefs.getBoolean("keep_screen_on", false),
            crossfadeEnabled = prefs.getBoolean("crossfade_enabled", false),
            crossfadeSeconds = prefs.getInt("crossfade_seconds", 5).coerceIn(1, 12),
            crossfadeStyle = enumOrDefault(prefs.getString("crossfade_style", null), CrossfadeStyle.SMOOTH),
            shuffleUnplayedOnly = prefs.getBoolean("shuffle_unplayed_only", false),
            volumeNormalization = prefs.getBoolean("volume_normalization", false),
            eqEnabled = prefs.getBoolean("eq_enabled", false),
            eqPreset = enumOrDefault(prefs.getString("eq_preset", null), EqPreset.FLAT),
            eqBandsMb = rawBands,
            bassBoostStrength = prefs.getInt("bass_boost", 0).coerceIn(0, 1000),
            lyricsSource = enumOrDefault(prefs.getString("lyrics_source", null), LyricsSource.AUTO),
            lyricsFontSize = enumOrDefault(prefs.getString("lyrics_font_size", null), LyricsFontSize.MEDIUM),
            lyricsOffsetMs = prefs.getLong("lyrics_offset_ms", 0L).coerceIn(-3000L, 3000L),
            lyricsAutoScroll = prefs.getBoolean("lyrics_auto_scroll", true),
            lyricsShowTranslation = prefs.getBoolean("lyrics_show_translation", false),
            lyricsTranslationLang = prefs.getString("lyrics_trans_lang", "en") ?: "en",
            lyricsShowRomanization = prefs.getBoolean("lyrics_show_romanization", false),
            lyricsBlurInactive = prefs.getBoolean("lyrics_blur_inactive", true),
            sponsorBlockEnabled = if (prefs.getBoolean("sponsor_block_user_selected", false)) {
                prefs.getBoolean("sponsor_block", false)
            } else {
                false
            },
            hideExplicit = prefs.getBoolean("hide_explicit", false),
            restrictedMode = prefs.getBoolean("restricted_mode", false),
            themeId = if (prefs.getBoolean("theme_user_selected", false)) {
                enumOrDefault(prefs.getString("theme_id", null), AppThemeId.OCEAN_GLASS)
            } else {
                AppThemeId.OCEAN_GLASS
            },
            accentFollowsArtwork = if (prefs.getBoolean("accent_user_selected", false)) {
                prefs.getBoolean("accent_follows_artwork", false)
            } else {
                false
            },
            glassIntensity = enumOrDefault(prefs.getString("glass_intensity", null), GlassIntensity.FULL),
            glassStyle = enumOrDefault(prefs.getString("glass_style", null), LiquidGlassStyle.CLEAR),
            animatedBackground = prefs.getBoolean("animated_background", true),
            highResArtwork = prefs.getBoolean("high_res_artwork", true),
            showVisualizer = prefs.getBoolean("show_visualizer", true),
            pillOpacity = if (prefs.getBoolean("pill_opacity_user_selected", false)) {
                prefs.getFloat("pill_opacity", 0.34f).coerceIn(0.10f, 1.0f)
            } else {
                0.34f
            },
            startPage = enumOrDefault(prefs.getString("start_page", null), StartPage.HOME),
            shareYoutubeLinks = prefs.getBoolean("share_youtube_links", false),
            downloadFormat = enumOrDefault(prefs.getString("download_format", null), DownloadFormat.M4A_AAC),
            downloadLikedSongs = prefs.getBoolean("download_liked_songs", false),
            downloadsSeparateFolders = prefs.getBoolean("downloads_separate_folders", true),
            downloadLyricsMode = enumOrDefault(prefs.getString("download_lyrics_mode", null), DownloadLyricsMode.TIMED),
            saveToPublicMusic = prefs.getBoolean("save_to_public_music", true),
            recentSearches = recent,
            hiddenHomeSections = hiddenHome
        )
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(name: String?, fallback: T): T {
        if (name == null) return fallback
        return runCatching { enumValueOf<T>(name) }.getOrDefault(fallback)
    }

    private fun update(transform: (AppSettings) -> AppSettings) {
        val next = transform(_settings.value)
        _settings.value = next
        prefs.edit()
            .putString("audio_quality", next.audioQuality.name)
            .putBoolean("prefer_hls", next.preferHls)
            .putBoolean("auto_play_radio", next.autoPlayRadio)
            .putFloat("playback_speed", next.playbackSpeed)
            .putBoolean("skip_silence", next.skipSilence)
            .putBoolean("keep_screen_on", next.keepScreenOn)
            .putBoolean("crossfade_enabled", next.crossfadeEnabled)
            .putInt("crossfade_seconds", next.crossfadeSeconds)
            .putString("crossfade_style", next.crossfadeStyle.name)
            .putBoolean("shuffle_unplayed_only", next.shuffleUnplayedOnly)
            .putBoolean("volume_normalization", next.volumeNormalization)
            .putBoolean("eq_enabled", next.eqEnabled)
            .putString("eq_preset", next.eqPreset.name)
            .putString("eq_bands_mb", next.eqBandsMb.joinToString(","))
            .putInt("bass_boost", next.bassBoostStrength)
            .putString("lyrics_source", next.lyricsSource.name)
            .putString("lyrics_font_size", next.lyricsFontSize.name)
            .putLong("lyrics_offset_ms", next.lyricsOffsetMs)
            .putBoolean("lyrics_auto_scroll", next.lyricsAutoScroll)
            .putBoolean("lyrics_show_translation", next.lyricsShowTranslation)
            .putString("lyrics_trans_lang", next.lyricsTranslationLang)
            .putBoolean("lyrics_show_romanization", next.lyricsShowRomanization)
            .putBoolean("lyrics_blur_inactive", next.lyricsBlurInactive)
            .putBoolean("sponsor_block", next.sponsorBlockEnabled)
            .putBoolean("hide_explicit", next.hideExplicit)
            .putBoolean("restricted_mode", next.restrictedMode)
            .putString("theme_id", next.themeId.name)
            .putBoolean("accent_follows_artwork", next.accentFollowsArtwork)
            .putString("glass_intensity", next.glassIntensity.name)
            .putString("glass_style", next.glassStyle.name)
            .putBoolean("animated_background", next.animatedBackground)
            .putBoolean("high_res_artwork", next.highResArtwork)
            .putBoolean("show_visualizer", next.showVisualizer)
            .putFloat("pill_opacity", next.pillOpacity)
            .putString("start_page", next.startPage.name)
            .putBoolean("share_youtube_links", next.shareYoutubeLinks)
            .putString("download_format", next.downloadFormat.name)
            .putBoolean("download_liked_songs", next.downloadLikedSongs)
            .putBoolean("downloads_separate_folders", next.downloadsSeparateFolders)
            .putString("download_lyrics_mode", next.downloadLyricsMode.name)
            .putBoolean("save_to_public_music", next.saveToPublicMusic)
            .putString("recent_searches", next.recentSearches.joinToString("\u001F"))
            .putString("hidden_home_sections", next.hiddenHomeSections.joinToString("\u001F"))
            .apply()
    }

    fun setAudioQuality(q: AudioQuality) = update { it.copy(audioQuality = q) }
    fun setPreferHls(on: Boolean) = update { it.copy(preferHls = on) }
    fun setAutoPlayRadio(on: Boolean) = update { it.copy(autoPlayRadio = on) }
    fun setPlaybackSpeed(speed: Float) = update { it.copy(playbackSpeed = speed.coerceIn(0.5f, 2.0f)) }
    fun setSkipSilence(on: Boolean) = update { it.copy(skipSilence = on) }
    fun setKeepScreenOn(on: Boolean) = update { it.copy(keepScreenOn = on) }
    fun setCrossfadeEnabled(on: Boolean) = update { it.copy(crossfadeEnabled = on) }
    fun setCrossfadeSeconds(sec: Int) = update { it.copy(crossfadeSeconds = sec.coerceIn(1, 12)) }
    fun setCrossfadeStyle(style: CrossfadeStyle) = update { it.copy(crossfadeStyle = style) }
    fun setShuffleUnplayedOnly(on: Boolean) = update { it.copy(shuffleUnplayedOnly = on) }
    fun setVolumeNormalization(on: Boolean) = update { it.copy(volumeNormalization = on) }
    fun setEqEnabled(on: Boolean) = update { it.copy(eqEnabled = on) }
    fun setEqPreset(preset: EqPreset) = update {
        if (preset == EqPreset.CUSTOM) it.copy(eqPreset = preset)
        else it.copy(eqPreset = preset, eqBandsMb = preset.bandsMb)
    }
    fun setEqBand(index: Int, levelMb: Int) = update { cur ->
        if (index !in 0..4) cur else {
            val nextBands = cur.eqBandsMb.toMutableList().apply { this[index] = levelMb.coerceIn(-1200, 1200) }
            cur.copy(eqPreset = EqPreset.CUSTOM, eqBandsMb = nextBands)
        }
    }
    fun setBassBoost(strength: Int) = update { it.copy(bassBoostStrength = strength.coerceIn(0, 1000)) }
    fun setLyricsSource(src: LyricsSource) = update { it.copy(lyricsSource = src) }
    fun setLyricsFontSize(size: LyricsFontSize) = update { it.copy(lyricsFontSize = size) }
    fun setLyricsOffsetMs(offsetMs: Long) = update { it.copy(lyricsOffsetMs = offsetMs.coerceIn(-3000L, 3000L)) }
    fun setLyricsAutoScroll(on: Boolean) = update { it.copy(lyricsAutoScroll = on) }
    fun setLyricsShowTranslation(on: Boolean) = update { it.copy(lyricsShowTranslation = on) }
    fun setLyricsTranslationLang(lang: String) = update { it.copy(lyricsTranslationLang = lang) }
    fun setLyricsShowRomanization(on: Boolean) = update { it.copy(lyricsShowRomanization = on) }
    fun setLyricsBlurInactive(on: Boolean) = update { it.copy(lyricsBlurInactive = on) }
    fun setSponsorBlockEnabled(on: Boolean) {
        prefs.edit().putBoolean("sponsor_block_user_selected", true).apply()
        update { it.copy(sponsorBlockEnabled = on) }
    }
    fun setHideExplicit(on: Boolean) = update { it.copy(hideExplicit = on) }
    fun setRestrictedMode(on: Boolean) = update { it.copy(restrictedMode = on) }
    fun setThemeId(id: AppThemeId) {
        prefs.edit().putBoolean("theme_user_selected", true).apply()
        update { it.copy(themeId = id) }
    }
    fun setAccentFollowsArtwork(on: Boolean) {
        prefs.edit().putBoolean("accent_user_selected", true).apply()
        update { it.copy(accentFollowsArtwork = on) }
    }
    fun setGlassIntensity(intensity: GlassIntensity) = update { it.copy(glassIntensity = intensity) }
    fun setGlassStyle(style: LiquidGlassStyle) = update { it.copy(glassStyle = style) }
    fun setAnimatedBackground(on: Boolean) = update { it.copy(animatedBackground = on) }
    fun setHighResArtwork(on: Boolean) = update { it.copy(highResArtwork = on) }
    fun setShowVisualizer(on: Boolean) = update { it.copy(showVisualizer = on) }
    fun setPillOpacity(opacity: Float) {
        prefs.edit().putBoolean("pill_opacity_user_selected", true).apply()
        update { it.copy(pillOpacity = opacity.coerceIn(0.10f, 1.0f)) }
    }
    fun setStartPage(page: StartPage) = update { it.copy(startPage = page) }
    fun setShareYoutubeLinks(on: Boolean) = update { it.copy(shareYoutubeLinks = on) }
    fun setDownloadFormat(fmt: DownloadFormat) = update { it.copy(downloadFormat = fmt) }
    fun setDownloadLikedSongs(on: Boolean) = update { it.copy(downloadLikedSongs = on) }
    fun setDownloadsSeparateFolders(on: Boolean) = update { it.copy(downloadsSeparateFolders = on) }
    fun setDownloadLyricsMode(mode: DownloadLyricsMode) = update { it.copy(downloadLyricsMode = mode) }
    fun setSaveToPublicMusic(on: Boolean) = update { it.copy(saveToPublicMusic = on) }

    fun addRecentSearch(query: String) {
        val clean = query.trim()
        if (clean.isEmpty()) return
        update { cur ->
            val next = (listOf(clean) + cur.recentSearches.filterNot { it.equals(clean, ignoreCase = true) }).take(10)
            cur.copy(recentSearches = next)
        }
    }

    fun removeRecentSearch(query: String) = update { cur ->
        cur.copy(recentSearches = cur.recentSearches.filterNot { it == query })
    }

    fun hideHomeSection(title: String) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        update { cur ->
            if (clean in cur.hiddenHomeSections) cur
            else cur.copy(hiddenHomeSections = cur.hiddenHomeSections + clean)
        }
    }

    fun unhideHomeSection(title: String) = update { cur ->
        cur.copy(hiddenHomeSections = cur.hiddenHomeSections.filterNot { it == title })
    }

    fun clearRecentSearches() = update { it.copy(recentSearches = emptyList()) }
}
