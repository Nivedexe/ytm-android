package com.ytmandroid.app.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import com.ytmandroid.app.data.settings.AppThemeId
import com.ytmandroid.app.data.settings.GlassIntensity
import com.ytmandroid.app.data.settings.LiquidGlassStyle

val YtmBackground = Color(0xFF0A0A0D)
val YtmSurface = Color(0xFF14141A)
val YtmSurfaceVariant = Color(0xFF1E1E27)
val YtmPrimary = Color(0xFFFF4E45)
val YtmOnPrimary = Color(0xFFFFFFFF)
val YtmOnSurface = Color(0xFFF4F4F6)
val YtmOnSurfaceVariant = Color(0xFFA2A2B2)
val YtmOutline = Color(0xFF2D2D3A)

data class ThemePaletteSpec(
    val id: AppThemeId,
    val background: Color,
    val surface: Color,
    val surfaceVariant: Color,
    val accent: Color,
    val onSurface: Color,
    val onSurfaceVariant: Color,
    val outline: Color,
    val orb1: Color,
    val orb2: Color,
    val orb3: Color
)

object AppThemes {
    val specs: Map<AppThemeId, ThemePaletteSpec> = mapOf(
        AppThemeId.YTM_RS to ThemePaletteSpec(
            id = AppThemeId.YTM_RS,
            background = Color(0xFF09090C),
            surface = Color(0xFF14141A),
            surfaceVariant = Color(0xFF1F1F29),
            accent = Color(0xFFFF4E45),
            onSurface = Color(0xFFF5F5F7),
            onSurfaceVariant = Color(0xFFA1A1B2),
            outline = Color(0xFF2D2D3A),
            orb1 = Color(0xFF5A1B22),
            orb2 = Color(0xFF1E1C3A),
            orb3 = Color(0xFF122836)
        ),
        AppThemeId.APPLE_MUSIC to ThemePaletteSpec(
            id = AppThemeId.APPLE_MUSIC,
            background = Color(0xFF0D0C10),
            surface = Color(0xFF1A1820),
            surfaceVariant = Color(0xFF26232E),
            accent = Color(0xFFFA2D48),
            onSurface = Color(0xFFFFFFFF),
            onSurfaceVariant = Color(0xFFB0AABF),
            outline = Color(0xFF353142),
            orb1 = Color(0xFF69182A),
            orb2 = Color(0xFF3B1A48),
            orb3 = Color(0xFF192440)
        ),
        AppThemeId.SPICY to ThemePaletteSpec(
            id = AppThemeId.SPICY,
            background = Color(0xFF100812),
            surface = Color(0xFF1C1020),
            surfaceVariant = Color(0xFF2A1830),
            accent = Color(0xFFFF5E7E),
            onSurface = Color(0xFFFFF4F7),
            onSurfaceVariant = Color(0xFFC2A3BA),
            outline = Color(0xFF422848),
            orb1 = Color(0xFF7D1942),
            orb2 = Color(0xFF5A1D52),
            orb3 = Color(0xFF6B2A1A)
        ),
        AppThemeId.MATERIAL_3 to ThemePaletteSpec(
            id = AppThemeId.MATERIAL_3,
            background = Color(0xFF111218),
            surface = Color(0xFF1B1C24),
            surfaceVariant = Color(0xFF272935),
            accent = Color(0xFFA8C7FA),
            onSurface = Color(0xFFE6E6EE),
            onSurfaceVariant = Color(0xFFA3A5B5),
            outline = Color(0xFF3A3C4A),
            orb1 = Color(0xFF23395D),
            orb2 = Color(0xFF322854),
            orb3 = Color(0xFF1B3B44)
        ),
        AppThemeId.CLASSIC_OLED to ThemePaletteSpec(
            id = AppThemeId.CLASSIC_OLED,
            background = Color(0xFF000000),
            surface = Color(0xFF0F0F0F),
            surfaceVariant = Color(0xFF1B1B1B),
            accent = Color(0xFFFF0033),
            onSurface = Color(0xFFFFFFFF),
            onSurfaceVariant = Color(0xFFAAAAAA),
            outline = Color(0xFF282828),
            orb1 = Color(0xFF3D0C14),
            orb2 = Color(0xFF141418),
            orb3 = Color(0xFF241016)
        ),
        AppThemeId.OCEAN_GLASS to ThemePaletteSpec(
            id = AppThemeId.OCEAN_GLASS,
            background = Color(0xFF060E18),
            surface = Color(0xFF0E1D30),
            surfaceVariant = Color(0xFF172C45),
            accent = Color(0xFF38BDF8),
            onSurface = Color(0xFFFFFFFF),
            onSurfaceVariant = Color(0xFFA9C3DA),
            outline = Color(0xFF2B496B),
            orb1 = Color(0xFF0E6899),
            orb2 = Color(0xFF1B3F7A),
            orb3 = Color(0xFF0C6B6E)
        ),
        AppThemeId.EMERALD to ThemePaletteSpec(
            id = AppThemeId.EMERALD,
            background = Color(0xFF07110C),
            surface = Color(0xFF0F1D16),
            surfaceVariant = Color(0xFF182C22),
            accent = Color(0xFF22C55E),
            onSurface = Color(0xFFF1FBF5),
            onSurfaceVariant = Color(0xFF94B5A2),
            outline = Color(0xFF254234),
            orb1 = Color(0xFF124D2E),
            orb2 = Color(0xFF103B3D),
            orb3 = Color(0xFF1F3D19)
        ),
        AppThemeId.LIGHT_FROSTED to ThemePaletteSpec(
            id = AppThemeId.LIGHT_FROSTED,
            background = Color(0xFFF4F5F8),
            surface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFFE9ECF2),
            accent = Color(0xFFE63946),
            onSurface = Color(0xFF121318),
            onSurfaceVariant = Color(0xFF5A5D6C),
            outline = Color(0xFFD2D6E0),
            orb1 = Color(0xFFFFCBD1),
            orb2 = Color(0xFFD6E4FF),
            orb3 = Color(0xFFE7D9FF)
        )
    )

    fun specFor(id: AppThemeId): ThemePaletteSpec = specs[id] ?: specs.getValue(AppThemeId.YTM_RS)
}

data class GlassTokens(
    val intensity: GlassIntensity = GlassIntensity.FULL,
    val glassStyle: LiquidGlassStyle = LiquidGlassStyle.CLEAR,
    val animatedBackground: Boolean = true,
    val isLight: Boolean = false,
    val pillOpacity: Float = 0.34f,
    val shareYoutubeLinks: Boolean = false,
    val blurredBackdrop: ImageBitmap? = null,
    val orb1: Color = Color(0xFF5A1B22),
    val orb2: Color = Color(0xFF1E1C3A),
    val orb3: Color = Color(0xFF122836)
)

val LocalGlassTokens = staticCompositionLocalOf { GlassTokens() }

@Composable
fun YtmMobileTheme(
    themeId: AppThemeId = AppThemeId.OCEAN_GLASS,
    dynamicPalette: DynamicPalette? = null,
    accentFollowsArtwork: Boolean = true,
    glassIntensity: GlassIntensity = GlassIntensity.FULL,
    glassStyle: LiquidGlassStyle = LiquidGlassStyle.CLEAR,
    animatedBackground: Boolean = true,
    pillOpacity: Float = 0.34f,
    shareYoutubeLinks: Boolean = false,
    content: @Composable () -> Unit
) {
    val spec = AppThemes.specFor(themeId)
    val rawAccent = if (accentFollowsArtwork && dynamicPalette != null && !dynamicPalette.isGreyscale && !themeId.isLight) {
        Color(dynamicPalette.accentArgb)
    } else {
        spec.accent
    }
    val animatedAccent by animateColorAsState(
        targetValue = rawAccent,
        animationSpec = tween(700),
        label = "accent"
    )

    val orb1 by animateColorAsState(
        targetValue = if (dynamicPalette != null && !themeId.isLight) Color(dynamicPalette.orb1Argb) else spec.orb1,
        animationSpec = tween(900),
        label = "orb1"
    )
    val orb2 by animateColorAsState(
        targetValue = if (dynamicPalette != null && !themeId.isLight) Color(dynamicPalette.orb2Argb) else spec.orb2,
        animationSpec = tween(900),
        label = "orb2"
    )
    val orb3 by animateColorAsState(
        targetValue = if (dynamicPalette != null && !themeId.isLight) Color(dynamicPalette.orb3Argb) else spec.orb3,
        animationSpec = tween(900),
        label = "orb3"
    )

    val colorScheme = if (themeId.isLight) {
        lightColorScheme(
            primary = animatedAccent,
            onPrimary = Color.White,
            secondary = animatedAccent,
            onSecondary = Color.White,
            background = spec.background,
            onBackground = spec.onSurface,
            surface = spec.surface,
            onSurface = spec.onSurface,
            surfaceVariant = spec.surfaceVariant,
            onSurfaceVariant = spec.onSurfaceVariant,
            outline = spec.outline
        )
    } else {
        darkColorScheme(
            primary = animatedAccent,
            onPrimary = Color.White,
            secondary = animatedAccent,
            onSecondary = Color.White,
            background = spec.background,
            onBackground = spec.onSurface,
            surface = spec.surface,
            onSurface = spec.onSurface,
            surfaceVariant = spec.surfaceVariant,
            onSurfaceVariant = spec.onSurfaceVariant,
            outline = spec.outline
        )
    }

    val glassTokens = GlassTokens(
        intensity = glassIntensity,
        glassStyle = glassStyle,
        animatedBackground = animatedBackground,
        isLight = themeId.isLight,
        pillOpacity = pillOpacity.coerceIn(0.10f, 1.0f),
        shareYoutubeLinks = shareYoutubeLinks,
        blurredBackdrop = if (!themeId.isLight) dynamicPalette?.blurredBackdrop else null,
        orb1 = orb1,
        orb2 = orb2,
        orb3 = orb3
    )

    CompositionLocalProvider(LocalGlassTokens provides glassTokens) {
        MaterialTheme(colorScheme = colorScheme) {
            CompositionLocalProvider(LocalContentColor provides colorScheme.onSurface) {
                content()
            }
        }
    }
}
