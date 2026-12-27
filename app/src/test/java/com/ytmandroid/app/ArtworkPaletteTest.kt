package com.ytmandroid.app

import com.ytmandroid.app.ui.theme.ArtworkPalette
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtworkPaletteTest {

    @Test
    fun extractsVividRedAccentFromRedCover() {
        val pixels = IntArray(48 * 48) { 0xFFD81B3A.toInt() }
        val palette = ArtworkPalette.extractPaletteFromArgb(pixels)
        assertFalse(palette.isGreyscale)
        val r = (palette.accentArgb ushr 16) and 0xFF
        val g = (palette.accentArgb ushr 8) and 0xFF
        val b = palette.accentArgb and 0xFF
        assertTrue("Expected red channel to dominate (r=$r, g=$g, b=$b)", r > g + 40 && r > b + 40)
    }

    @Test
    fun extractsDistinctOrbsFromMultiColorCover() {
        val pixels = IntArray(48 * 48) { idx ->
            when {
                idx < 1000 -> 0xFF1D4ED8.toInt() // vivid blue
                idx < 1800 -> 0xFF16A34A.toInt() // vivid green
                else -> 0xFF101014.toInt()       // dark background
            }
        }
        val palette = ArtworkPalette.extractPaletteFromArgb(pixels)
        assertFalse(palette.isGreyscale)
        assertTrue(palette.orb1Argb != palette.orb2Argb)
    }

    @Test
    fun detectsGreyscaleCover() {
        val pixels = IntArray(48 * 48) { idx ->
            val v = (idx % 180) + 20
            (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        val palette = ArtworkPalette.extractPaletteFromArgb(pixels)
        assertTrue(palette.isGreyscale)
    }

    @Test
    fun blurBackdropDissolvesHardEdges() {
        val size = 32
        val pixels = IntArray(size * size) { idx ->
            if (idx % size < size / 2) 0xFF00A8FF.toInt() else 0xFF08080C.toInt()
        }
        val palette = ArtworkPalette.extractPaletteFromArgb(pixels)
        val blurred = ArtworkPalette.blurBackdropArgb(pixels, size, palette)
        val left = blurred[size * 16 + (size / 2 - 1)]
        val right = blurred[size * 16 + (size / 2)]
        val bDiff = kotlin.math.abs((left and 0xFF) - (right and 0xFF))
        assertTrue("Expected blurred boundary delta to be smooth (diff=$bDiff)", bDiff < 25)
    }
}
