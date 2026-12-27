package com.ytmandroid.app

import com.ytmandroid.app.data.settings.GlassIntensity
import com.ytmandroid.app.data.settings.LiquidGlassStyle
import com.ytmandroid.app.ui.components.resolveContinuousCorners
import com.ytmandroid.app.ui.components.resolveLiquidStylePreset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LiquidGlassStyleTest {

    @Test
    fun clearPresetMatchesExpoAndroidGlassViewCrystalOptics() {
        val clearDark = resolveLiquidStylePreset(
            style = LiquidGlassStyle.CLEAR,
            intensity = GlassIntensity.FULL,
            isLight = false,
            heightDp = 54f,
            pillOpacity = 0.10f,
            strongTint = false
        )
        assertEquals(2.5f, clearDark.blurDp.value, 0.01f)
        assertEquals(20f, clearDark.lensBandDp, 0.01f)
        assertEquals(0.25f, clearDark.lensXRatio, 0.01f)
        assertEquals(1.0f, clearDark.lensMirror, 0.01f)
        assertEquals(1.03f, clearDark.gain, 0.005f)
        assertEquals(0.076f, clearDark.lift, 0.002f)
        assertEquals(0f, clearDark.tintColor.alpha, 0.001f)
        assertTrue("Expected vivid RGB edge dispersion", clearDark.dispersion >= 0.008f)
        assertEquals(1.0f, clearDark.bendSplit, 0.01f)
    }

    @Test
    fun regularPresetScalesBlurTintAndSaturationWithHeight() {
        val compact = resolveLiquidStylePreset(
            style = LiquidGlassStyle.REGULAR,
            intensity = GlassIntensity.FULL,
            isLight = false,
            heightDp = 54f,
            pillOpacity = 0.34f,
            strongTint = false
        )
        val tall = resolveLiquidStylePreset(
            style = LiquidGlassStyle.REGULAR,
            intensity = GlassIntensity.FULL,
            isLight = false,
            heightDp = 180f,
            pillOpacity = 0.34f,
            strongTint = false
        )
        assertEquals(5.2f, compact.blurDp.value, 0.05f)
        assertEquals(12.0f, tall.blurDp.value, 0.05f)
        assertEquals(18f, compact.lensBandDp, 0.01f)
        assertEquals(0.50f, compact.lensXRatio, 0.01f)
        assertTrue("Tall Regular cards should frost stronger than compact pills", tall.tintColor.alpha > compact.tintColor.alpha)
        assertTrue("Tall Regular cards should boost saturation", tall.saturation > compact.saturation)
    }

    @Test
    fun continuousSquircleCornersEaseToCircularOnCapsules() {
        val (cardExt, cardPow) = resolveContinuousCorners(
            width = 300f,
            height = 200f,
            radiusPx = 20f,
            continuous = true
        )
        assertEquals(20f * 1.52866483f, cardExt[0], 0.05f)
        assertEquals(3.34f, cardPow[0], 0.01f)

        val (capsuleExt, capsulePow) = resolveContinuousCorners(
            width = 300f,
            height = 100f,
            radiusPx = 50f,
            continuous = true
        )
        assertEquals(50f, capsuleExt[0], 0.05f)
        assertEquals(2.0f, capsulePow[0], 0.01f)
    }
}
