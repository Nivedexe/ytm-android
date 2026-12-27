package com.ytmandroid.app.ui.theme

import android.content.Context
import android.graphics.Bitmap
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.allowHardware
import coil3.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.min

data class DynamicPalette(
    val accentArgb: Int,
    val orb1Argb: Int,
    val orb2Argb: Int,
    val orb3Argb: Int,
    val isGreyscale: Boolean,
    val blurredBackdrop: ImageBitmap? = null
)

object ArtworkPalette {
    private const val HUE_BINS = 12
    private const val VIVID_SCORE = 0.05f
    private const val VIVID_SHARE = 0.015f
    private const val GREYSCALE_THRESHOLD = 0.05f
    private const val BACKDROP_SIZE = 64

    /**
     * Pure-JVM palette extractor inspired by ytm-rs/src/art.rs:
     * hue-bins vivid pixels so noise on near-black covers never floods the UI,
     * lifts dark vivid colors to readable luma, and returns 3 soft orb colors.
     */
    fun extractPaletteFromArgb(pixels: IntArray): DynamicPalette {
        if (pixels.isEmpty()) {
            return DynamicPalette(
                accentArgb = 0xFFFF4E45.toInt(),
                orb1Argb = 0xFF6B1E24.toInt(),
                orb2Argb = 0xFF2B1B3D.toInt(),
                orb3Argb = 0xFF1A2A3A.toInt(),
                isGreyscale = true
            )
        }

        val binWeight = FloatArray(HUE_BINS)
        val binR = FloatArray(HUE_BINS)
        val binG = FloatArray(HUE_BINS)
        val binB = FloatArray(HUE_BINS)
        val binCount = IntArray(HUE_BINS)
        var totalChroma = 0f

        for (px in pixels) {
            val r = ((px ushr 16) and 0xFF) / 255f
            val g = ((px ushr 8) and 0xFF) / 255f
            val b = (px and 0xFF) / 255f
            val mx = max(r, max(g, b))
            val mn = min(r, min(g, b))
            val chroma = mx - mn
            totalChroma += chroma
            if (mx < 0.08f) continue
            val score = chroma * mx
            if (score <= VIVID_SCORE) continue

            val hue = when {
                chroma < 1e-4f -> 0f
                mx == r -> ((g - b) / chroma) % 6f
                mx == g -> ((b - r) / chroma) + 2f
                else -> ((r - g) / chroma) + 4f
            }
            val normHue = if (hue < 0f) hue + 6f else hue
            val bin = ((normHue / 6f) * HUE_BINS).toInt().coerceIn(0, HUE_BINS - 1)
            binWeight[bin] += score
            binR[bin] += r * score
            binG[bin] += g * score
            binB[bin] += b * score
            binCount[bin]++
        }

        val avgChroma = totalChroma / pixels.size
        val minCount = max(1, (pixels.size * VIVID_SHARE).toInt())

        val sortedBins = (0 until HUE_BINS)
            .filter { binCount[it] >= minCount && binWeight[it] > 0f }
            .sortedByDescending { binWeight[it] }

        if (avgChroma < GREYSCALE_THRESHOLD || sortedBins.isEmpty()) {
            return DynamicPalette(
                accentArgb = 0xFFE5E5EC.toInt(),
                orb1Argb = 0xFF3A3A46.toInt(),
                orb2Argb = 0xFF262632.toInt(),
                orb3Argb = 0xFF1C1C26.toInt(),
                isGreyscale = true
            )
        }

        fun binColor(bin: Int, targetLuma: Float, satBoost: Float): Int {
            val w = binWeight[bin]
            val r = (binR[bin] / w).coerceIn(0f, 1f)
            val g = (binG[bin] / w).coerceIn(0f, 1f)
            val b = (binB[bin] / w).coerceIn(0f, 1f)
            return adjustLumaAndSat(r, g, b, targetLuma, satBoost)
        }

        val primaryBin = sortedBins[0]
        val secondBin = sortedBins.firstOrNull { binDistance(it, primaryBin) >= 2 } ?: primaryBin
        val thirdBin = sortedBins.firstOrNull {
            binDistance(it, primaryBin) >= 2 && binDistance(it, secondBin) >= 2
        } ?: secondBin

        val accent = binColor(primaryBin, targetLuma = 0.56f, satBoost = 1.15f)
        val orb1 = binColor(primaryBin, targetLuma = 0.36f, satBoost = 1.25f)
        val orb2 = binColor(secondBin, targetLuma = 0.28f, satBoost = 1.15f)
        val orb3 = binColor(thirdBin, targetLuma = 0.22f, satBoost = 1.05f)

        return DynamicPalette(
            accentArgb = accent,
            orb1Argb = orb1,
            orb2Argb = orb2,
            orb3Argb = orb3,
            isGreyscale = false
        )
    }

    /**
     * Exact port of ytm-rs/src/art.rs backdrop pipeline:
     * 1. Pull very dark pixels gently toward a dimmed accent tint (scaled by chroma so B&W stays neutral).
     * 2. Run 3 box-blur passes (radius = 7) on 64x64 pixels so every sharp line/edge dissolves into
     *    a silky, continuous misty gradient wash (matching desktop ytm-rs & Screenshot 2/3).
     */
    fun blurBackdropArgb(pixels: IntArray, size: Int, palette: DynamicPalette): IntArray {
        val len = pixels.size
        if (len != size * size) return pixels

        val tintBase = if (palette.isGreyscale) 0xFF282830.toInt() else palette.orb1Argb
        val tr = ((tintBase ushr 16) and 0xFF).toFloat() * 0.85f
        val tg = ((tintBase ushr 8) and 0xFF).toFloat() * 0.85f
        val tb = (tintBase and 0xFF).toFloat() * 0.85f

        var rf = FloatArray(len)
        var gf = FloatArray(len)
        var bf = FloatArray(len)
        val tintStrength = if (palette.isGreyscale) 0.18f else 0.42f

        for (i in 0 until len) {
            val px = pixels[i]
            val r = ((px ushr 16) and 0xFF).toFloat()
            val g = ((px ushr 8) and 0xFF).toFloat()
            val b = (px and 0xFF).toFloat()
            val luma = (0.299f * r + 0.587f * g + 0.114f * b) / 255f
            val darkFactor = (1f - luma * 1.4f).coerceIn(0f, 1f) * tintStrength
            rf[i] = r * (1f - darkFactor) + tr * darkFactor
            gf[i] = g * (1f - darkFactor) + tg * darkFactor
            bf[i] = b * (1f - darkFactor) + tb * darkFactor
        }

        // 3 separable box-blur passes radius = 7 over 64x64 -> equivalent to ultra-wide Gaussian mist
        val tmpR = FloatArray(len)
        val tmpG = FloatArray(len)
        val tmpB = FloatArray(len)
        val radius = 7
        repeat(3) {
            // Horizontal pass
            for (y in 0 until size) {
                val rowOff = y * size
                for (x in 0 until size) {
                    var sr = 0f
                    var sg = 0f
                    var sb = 0f
                    var cnt = 0
                    val x0 = max(0, x - radius)
                    val x1 = min(size - 1, x + radius)
                    for (kx in x0..x1) {
                        val idx = rowOff + kx
                        sr += rf[idx]
                        sg += gf[idx]
                        sb += bf[idx]
                        cnt++
                    }
                    val outIdx = rowOff + x
                    tmpR[outIdx] = sr / cnt
                    tmpG[outIdx] = sg / cnt
                    tmpB[outIdx] = sb / cnt
                }
            }
            // Vertical pass
            for (y in 0 until size) {
                val y0 = max(0, y - radius)
                val y1 = min(size - 1, y + radius)
                val cnt = (y1 - y0 + 1).toFloat()
                for (x in 0 until size) {
                    var sr = 0f
                    var sg = 0f
                    var sb = 0f
                    for (ky in y0..y1) {
                        val idx = ky * size + x
                        sr += tmpR[idx]
                        sg += tmpG[idx]
                        sb += tmpB[idx]
                    }
                    val outIdx = y * size + x
                    rf[outIdx] = sr / cnt
                    gf[outIdx] = sg / cnt
                    bf[outIdx] = sb / cnt
                }
            }
        }

        val out = IntArray(len)
        for (i in 0 until len) {
            val ri = rf[i].toInt().coerceIn(0, 255)
            val gi = gf[i].toInt().coerceIn(0, 255)
            val bi = bf[i].toInt().coerceIn(0, 255)
            out[i] = (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
        }
        return out
    }

    private fun binDistance(a: Int, b: Int): Int {
        val d = kotlin.math.abs(a - b)
        return min(d, HUE_BINS - d)
    }

    private fun adjustLumaAndSat(rIn: Float, gIn: Float, bIn: Float, targetLuma: Float, satBoost: Float): Int {
        val luma = 0.2126f * rIn + 0.7152f * gIn + 0.0722f * bIn
        var r = luma + (rIn - luma) * satBoost
        var g = luma + (gIn - luma) * satBoost
        var b = luma + (bIn - luma) * satBoost
        val curLuma = (0.2126f * r + 0.7152f * g + 0.0722f * b).coerceAtLeast(0.05f)
        val scale = (targetLuma / curLuma).coerceIn(0.45f, 2.2f)
        r = (r * scale).coerceIn(0f, 1f)
        g = (g * scale).coerceIn(0f, 1f)
        b = (b * scale).coerceIn(0f, 1f)
        val ri = (r * 255f).toInt().coerceIn(0, 255)
        val gi = (g * 255f).toInt().coerceIn(0, 255)
        val bi = (b * 255f).toInt().coerceIn(0, 255)
        return (0xFF shl 24) or (ri shl 16) or (gi shl 8) or bi
    }

    fun extractPaletteFromBitmap(bitmap: Bitmap): DynamicPalette {
        val scaled = Bitmap.createScaledBitmap(bitmap, BACKDROP_SIZE, BACKDROP_SIZE, true)
        val pixels = IntArray(BACKDROP_SIZE * BACKDROP_SIZE)
        scaled.getPixels(pixels, 0, BACKDROP_SIZE, 0, 0, BACKDROP_SIZE, BACKDROP_SIZE)
        if (scaled !== bitmap) scaled.recycle()

        val palette = extractPaletteFromArgb(pixels)
        val blurredPixels = blurBackdropArgb(pixels, BACKDROP_SIZE, palette)
        val backdropBmp = Bitmap.createBitmap(BACKDROP_SIZE, BACKDROP_SIZE, Bitmap.Config.ARGB_8888)
        backdropBmp.setPixels(blurredPixels, 0, BACKDROP_SIZE, 0, 0, BACKDROP_SIZE, BACKDROP_SIZE)
        return palette.copy(blurredBackdrop = backdropBmp.asImageBitmap())
    }

    suspend fun loadArtworkPalette(context: Context, imageUrl: String?): DynamicPalette? {
        if (imageUrl.isNullOrBlank()) return null
        return withContext(Dispatchers.IO) {
            runCatching {
                val loader = SingletonImageLoader.get(context)
                val req = ImageRequest.Builder(context)
                    .data(imageUrl)
                    .size(96)
                    .allowHardware(false)
                    .build()
                val res = loader.execute(req)
                val bmp = res.image?.toBitmap() ?: return@runCatching null
                extractPaletteFromBitmap(bmp)
            }.getOrNull()
        }
    }
}
