package com.ytmandroid.app.ui.components

import android.graphics.RenderEffect as AndroidRenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.ytmandroid.app.data.settings.GlassIntensity
import com.ytmandroid.app.data.settings.LiquidGlassStyle
import com.ytmandroid.app.ui.theme.LocalGlassTokens
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.HazeStyle
import dev.chrisbanes.haze.HazeTint
import dev.chrisbanes.haze.hazeChild
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

val LocalHazeState = compositionLocalOf<HazeState?> { null }

// Smooth Kawarp domain-warp shader over the pre-blurred 64x64 mist texture (zero hard edges!)
private const val KAWARP_AGSL = """
uniform shader image;
uniform float2 u_resolution;
uniform float u_time;
uniform float u_intensity;
uniform float u_scale;

float3 mod289_3(float3 x) { return x - floor(x * (1.0 / 289.0)) * 289.0; }
float2 mod289_2(float2 x) { return x - floor(x * (1.0 / 289.0)) * 289.0; }
float3 permute3(float3 x) { return mod289_3(((x * 34.0) + 1.0) * x); }

float snoise(float2 v) {
    float4 C = float4(0.211324865405187, 0.366025403784439, -0.577350269189626, 0.024390243902439);
    float2 i = floor(v + dot(v, C.yy));
    float2 x0 = v - i + dot(i, C.xx);
    float2 i1 = (x0.x > x0.y) ? float2(1.0, 0.0) : float2(0.0, 1.0);
    float4 x12 = x0.xyxy + C.xxzz;
    x12.xy -= i1;
    i = mod289_2(i);
    float3 p = permute3(permute3(i.y + float3(0.0, i1.y, 1.0)) + i.x + float3(0.0, i1.x, 1.0));
    float3 m = max(0.5 - float3(dot(x0, x0), dot(x12.xy, x12.xy), dot(x12.zw, x12.zw)), 0.0);
    m = m * m;
    m = m * m;
    float3 x = 2.0 * fract(p * C.www) - 1.0;
    float3 h = abs(x) - 0.5;
    float3 ox = floor(x + 0.5);
    float3 a0 = x - ox;
    m *= 1.79284291400159 - 0.85373472095314 * (a0 * a0 + h * h);
    float3 g;
    g.x = a0.x * x0.x + h.x * x0.y;
    g.yz = a0.yz * x12.xz + h.yz * x12.yw;
    return 130.0 * dot(m, g);
}

half4 main(float2 fragCoord) {
    float2 res = max(u_resolution, float2(1.0, 1.0));
    float2 v_uv = fragCoord / res;
    float2 res = max(u_resolution, float2(1.0, 1.0));
    float2 v_uv = fragCoord / res;
    // Zoom generously into the pre-blurred mist so edges can never enter frame
    float2 uv = (v_uv - 0.5) / max(u_scale, 1.0) + 0.5;

    float2 warp = float2(0.0, 0.0);
    if (u_intensity > 0.0) {
        float t = u_time;
        float n1 = snoise(uv * 1.15 + float2(t, -t * 0.7));
        float n2 = snoise(uv * 1.15 + float2(-t * 0.8, t) + float2(50.0, 50.0));
        warp = float2(n1, n2) * u_intensity;
    }

    float2 safeUv = clamp(uv + warp, 0.06, 0.94);
    half4 tex = image.eval(safeUv * res);
    float3 color = tex.rgb;

    float2 c = v_uv - 0.5;
    color *= 1.0 - dot(c, c) * 0.25;
    float gray = dot(color, float3(0.299, 0.587, 0.114));
    color = mix(float3(gray), color, 1.24);
    color = clamp(color * 0.86, 0.0, 1.0);
    return half4(color, 1.0);
}
"""

/**
 * iOS 26.4 Liquid Glass AGSL backdrop effect shader (Android 13+ RuntimeShader).
 *
 * Glass refraction, superellipse continuous corner SDF, Schlick Fresnel, chromatic RGB edge
 * separation, saturation vibrancy, and tint model ported from `arya3d/liquid-glass-webgpu` (MIT)
 * via `kagantemizkan/expo-android-glass-view` (Apache 2.0), adapted for Jetpack Compose Haze
 * backdrop capture (`content`).
 */
private const val LIQUID_GLASS_AGSL = """
uniform shader content;
uniform float2 size;
uniform float4 cornerExtent;
uniform float4 cornerPower;

uniform float lensRefraction;
uniform float sharp;
uniform float f0;
uniform float dispersion;
uniform float specPower;
uniform float edgeHighlight;
uniform float rimStrength;
uniform float fresnelAmount;
uniform float tintR;
uniform float tintG;
uniform float tintB;
uniform float tintA;
uniform float gain;
uniform float bendSplit;
uniform float maskSharpness;
uniform float ringSharpness;
uniform float ringStrength;
uniform float saturation;
uniform float ringPixels;
uniform float ringFalloff;
uniform float lensMirror;
uniform float lift;
uniform float lensCurve;
uniform float lensXRatio;

const float FACE_ON_SPREAD_CUT = 0.909;
const float RIM_POWER = 3.0;
const float SPECULAR_ON_RING = 0.5;
const float3 VIEW_DIRECTION = float3(0.0, 0.0, 1.0);
const float3 KEY_LIGHT = float3(0.3, -0.5, 1.0);

half4 samplePage(float2 position) {
    float2 px = clamp(position * size.y + size * 0.5, float2(0.5), size - float2(0.5));
    return content.eval(px);
}

float safePow(float x, float y) {
    return x > 0.0001 ? pow(x, y) : 0.0;
}

float cornerBox(float2 pt, float2 halfSize, float e, float n) {
    float2 q = abs(pt) - halfSize + e;
    if (q.x <= 0.0 || q.y <= 0.0 || e <= 0.0 || n == 2.0) {
        return length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - e;
    }
    float m = max(q.x, q.y);
    float2 a = q / max(m, 0.0001);
    float f = max(m * safePow(safePow(a.x, n) + safePow(a.y, n), 1.0 / n), 0.0001);
    float2 g = float2(safePow(q.x / f, n - 1.0), safePow(q.y / f, n - 1.0));
    return (f - e) / max(length(g), 0.0001);
}

float glassEdgeDistance(float2 position) {
    float4 extents = cornerExtent / size.y;
    float e;
    float n;
    if (position.x < 0.0) {
        e = position.y < 0.0 ? extents.x : extents.w;
        n = position.y < 0.0 ? cornerPower.x : cornerPower.w;
    } else {
        e = position.y < 0.0 ? extents.y : extents.z;
        n = position.y < 0.0 ? cornerPower.y : cornerPower.z;
    }
    return cornerBox(position, size * 0.5 / size.y, e, n);
}

float coverage(float edgeDistance, float sharpness) {
    return clamp(-edgeDistance / sharp * sharpness, 0.0, 1.0);
}

float lensBend(float edgeDistance) {
    const float QUARTER_TURN = 1.57;
    float depth = clamp(-edgeDistance / max(lensRefraction, 0.001), 0.0, 1.0);
    return safePow(depth, lensCurve) * QUARTER_TURN;
}

float lensBendX(float edgeDistance) {
    const float FLAT_TOP_POWER = 0.25;
    const float QUARTER_TURN = 1.57;
    float depth = clamp(-edgeDistance / max(lensRefraction * lensXRatio, 0.001), 0.0, 1.0);
    return safePow(depth, FLAT_TOP_POWER) * QUARTER_TURN;
}

float2 edgeGradient(float2 position) {
    const float2 PROBE_X = float2(0.001, 0.0);
    const float2 PROBE_Y = float2(0.0, 0.001);
    float slopeX = glassEdgeDistance(position + PROBE_X) - glassEdgeDistance(position - PROBE_X);
    float slopeY = glassEdgeDistance(position + PROBE_Y) - glassEdgeDistance(position - PROBE_Y);
    return float2(slopeX, slopeY);
}

float schlickFresnel(float facingViewer) {
    float g = 1.0 - facingViewer;
    return f0 + (1.0 - f0) * (g * g * g * g * g);
}

float2 lensScale(float2 bend) {
    return float2(sin(bend.x), sin(bend.y) * (1.0 + lensMirror) - lensMirror);
}

half4 refractPage(float2 rel, float2 bend, float edgeCurve, float2 outNorm, float facingViewer) {
    // Chromatic aberration concentrated right around the curved glass edges:
    // center stays zero-shift crisp while red and blue split visibly around bent meniscus edges.
    float spread = dispersion * ((1.0 - facingViewer * FACE_ON_SPREAD_CUT) + 2.6 * edgeCurve * edgeCurve);
    float RED_BEND = 1.0 - 0.030 * bendSplit;
    float BLUE_BEND = 1.0 + 0.030 * bendSplit;
    float2 bentLookup = rel * lensScale(bend);
    float2 channelOffset = bentLookup * spread + outNorm * (edgeCurve * dispersion * 0.85);
    float2 redLookup = (rel - channelOffset) * lensScale(bend * RED_BEND);
    float2 blueLookup = (rel + channelOffset) * lensScale(bend * BLUE_BEND);
    return half4(
        samplePage(redLookup).r,
        samplePage(bentLookup).g,
        samplePage(blueLookup).b,
        1.0
    );
}

float ringWidthIn() {
    return ringPixels > 0.0 ? ringPixels / size.y : 0.016;
}

float edgeRing(float edgeDistance) {
    float band = ringWidthIn();
    if (band > 0.0) {
        return clamp(1.0 + edgeDistance / band, 0.0, 1.0) * step(edgeDistance, 0.0);
    }
    float onePixel = 1.0 / size.y;
    return coverage(edgeDistance - onePixel, ringSharpness) - coverage(edgeDistance, ringSharpness);
}

float specular(float3 normal) {
    float3 lightDirection = normalize(KEY_LIGHT);
    float3 halfway = normalize(lightDirection + VIEW_DIRECTION);
    return safePow(max(dot(normal, halfway), 0.0), specPower);
}

half4 main(float2 coord) {
    float2 position = (coord - size * 0.5) / size.y;
    float edgeDistance = glassEdgeDistance(position);
    float glassCoverage = coverage(edgeDistance, maskSharpness);
    if (glassCoverage <= 0.0) {
        return content.eval(coord);
    }

    float2 innerScale = lensScale(float2(1.57));
    float ringBand = ringWidthIn();
    if (edgeDistance < -max(lensRefraction, ringBand) && glassCoverage >= 1.0) {
        float3 inner = float3(samplePage(position * innerScale).rgb);
        float innerLuma = dot(inner, float3(0.2126, 0.7152, 0.0722));
        inner = clamp(mix(float3(innerLuma), inner, saturation), 0.0, 1.0);
        float3 innerSurface = mix(min(inner * gain, float3(1.0)), float3(tintR, tintG, tintB), tintA);
        float3 innerLit = clamp(innerSurface + lift, 0.0, 1.0);
        return half4(half3(innerLit * (1.0 + f0 * fresnelAmount)), 1.0);
    }

    float2 grad = edgeGradient(position);
    float2 outNorm = length(grad) > 0.00001 ? normalize(grad) : float2(0.0, -1.0);
    float3 normal = normalize(float3(grad.x, grad.y, 1.0));
    float facingViewer = max(dot(normal, VIEW_DIRECTION), 0.0);
    float fresnel = schlickFresnel(facingViewer);

    float edgeCurve = clamp(1.0 + edgeDistance / max(lensRefraction, 0.001), 0.0, 1.0);
    float2 bend = lensXRatio == 1.0
        ? float2(lensBend(edgeDistance))
        : float2(lensBendX(edgeDistance), lensBend(edgeDistance));
    half4 refracted = refractPage(position, bend, edgeCurve, outNorm, facingViewer);

    float topBias = clamp(dot(outNorm, normalize(float2(-0.68, -0.95))), -1.0, 1.0);
    float crescentHighlight = 0.65 + 0.65 * safePow(max(topBias, 0.0), 1.6) + 0.35 * safePow(max(-topBias, 0.0), 2.2);
    float ring = edgeRing(edgeDistance) * (1.0 - ringFalloff * clamp(position.y + 0.5, 0.0, 1.0)) * crescentHighlight;
    float edgeLight = ring * ringStrength * (1.0 + fresnel * edgeHighlight);
    float shine = specular(normal) * ring * SPECULAR_ON_RING;
    float rim = (edgeCurve * edgeCurve * edgeCurve) * glassCoverage * rimStrength;

    float3 backdrop = float3(refracted.rgb);
    float luma = dot(backdrop, float3(0.2126, 0.7152, 0.0722));
    backdrop = clamp(mix(float3(luma), backdrop, saturation), 0.0, 1.0);
    float3 surface = mix(min(backdrop * gain, float3(1.0)), float3(tintR, tintG, tintB), tintA);
    float3 lit = clamp(surface + lift + edgeLight + shine + rim, 0.0, 1.0);
    half4 glass = half4(half3(lit * (1.0 + fresnel * fresnelAmount)), 1.0);

    return mix(content.eval(coord), glass, half(smoothstep(0.0, 1.0, glassCoverage)));
}
"""

/**
 * Apple iOS continuous squircle shape matching `GlassShape.kt` (`CONTINUOUS_EXTENT = 1.5287`,
 * `CONTINUOUS_POWER = 3.34`), automatically easing back to circular corners on capsules.
 */
class ContinuousGlassShape(private val cornerRadius: Dp) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val w = size.width
        val h = size.height
        if (w <= 0f || h <= 0f) return Outline.Generic(Path())
        val rPx = with(density) { cornerRadius.toPx() }
        val (extent, power) = resolveContinuousCorners(w, h, rPx, continuous = true)
        val e = extent[0]
        val n = power[0]
        val k = 2f / n
        val halfPi = (PI / 2.0).toFloat()
        val steps = 20

        fun appendCorner(path: Path, cx: Float, cy: Float, sx: Float, sy: Float, fromVertical: Boolean) {
            if (e <= 0f) return
            for (i in 1..steps) {
                val t = i.toFloat() / steps
                val theta = (if (fromVertical) 1f - t else t) * halfPi
                val u = e * cos(theta).coerceAtLeast(0f).pow(k)
                val v = e * sin(theta).coerceAtLeast(0f).pow(k)
                path.lineTo(cx + sx * u, cy + sy * v)
            }
        }

        val path = Path().apply {
            moveTo(e, 0f)
            lineTo(w - e, 0f)
            appendCorner(this, w - e, e, 1f, -1f, fromVertical = true)
            lineTo(w, h - e)
            appendCorner(this, w - e, h - e, 1f, 1f, fromVertical = false)
            lineTo(e, h)
            appendCorner(this, e, h - e, -1f, 1f, fromVertical = true)
            lineTo(0f, e)
            appendCorner(this, e, e, -1f, -1f, fromVertical = false)
            close()
        }
        return Outline.Generic(path)
    }
}

internal fun resolveContinuousCorners(
    width: Float,
    height: Float,
    radiusPx: Float,
    continuous: Boolean
): Pair<FloatArray, FloatArray> {
    val half = (min(width, height) / 2f).coerceAtLeast(0f)
    val r = radiusPx.coerceIn(0f, half)
    val continuousExtent = 1.52866483f
    val continuousPower = 3.34f
    val smoothing = if (continuous && r > 0f) {
        ((half - r) / ((continuousExtent - 1f) * r)).coerceIn(0f, 1f)
    } else {
        0f
    }
    val ext = r * (1f + (continuousExtent - 1f) * smoothing)
    val powVal = 2f + (continuousPower - 2f) * smoothing
    return floatArrayOf(ext, ext, ext, ext) to floatArrayOf(powVal, powVal, powVal, powVal)
}

internal data class LiquidStylePreset(
    val blurDp: Dp,
    val lensBandDp: Float,
    val lensXRatio: Float,
    val lensMirror: Float,
    val lensCurve: Float,
    val dispersion: Float,
    val bendSplit: Float,
    val saturation: Float,
    val gain: Float,
    val lift: Float,
    val edgeHighlight: Float,
    val rimStrength: Float,
    val fresnelAmount: Float,
    val ringStrength: Float,
    val tintColor: Color
)

internal fun resolveLiquidStylePreset(
    style: LiquidGlassStyle,
    intensity: GlassIntensity,
    isLight: Boolean,
    heightDp: Float,
    pillOpacity: Float,
    strongTint: Boolean
): LiquidStylePreset {
    val isSubtle = intensity == GlassIntensity.SUBTLE
    val mirror = if (isSubtle) 0.55f else 1.0f
    val edgeDispScale = if (isSubtle) 0.55f else 1.0f

    if (style == LiquidGlassStyle.CLEAR) {
        // Fitted directly to expo-android-glass-view GlassEffectStyle.CLEAR:
        // crystal 2.5dp Gaussian blur, cylindrical vertical mirror rim (20dp), 7.6% bright lift,
        // and crisp chromatic RGB separation around bent edges.
        val opacityBoost = ((pillOpacity - 0.10f) * 0.44f).coerceIn(0f, 0.36f)
        val effectiveAlpha = if (strongTint) (opacityBoost + 0.16f).coerceIn(0.14f, 0.48f) else opacityBoost
        val tintBase = if (isLight) Color(0xFFFFFFFF) else Color(0xFF141C28)
        return LiquidStylePreset(
            blurDp = if (isSubtle) 1.8.dp else 2.5.dp,
            lensBandDp = 20f,
            lensXRatio = 0.25f,
            lensMirror = mirror,
            lensCurve = 0.5f,
            dispersion = 0.0085f * edgeDispScale,
            bendSplit = 1.0f,
            saturation = 1.16f,
            gain = 1.03f,
            lift = 0.076f,
            edgeHighlight = 1.5f,
            rimStrength = 0.05f,
            fresnelAmount = 0.20f,
            ringStrength = if (isLight) 0.17f else 0.22f,
            tintColor = tintBase.copy(alpha = effectiveAlpha)
        )
    }

    // Fitted directly to expo-android-glass-view GlassEffectStyle.REGULAR:
    // height-adaptive blur (5.2dp -> 8.6dp -> 12dp), iOS neutral #E0E1E0/#292E2B surface tint,
    // vibrancy saturation, 18dp cylindrical rim & chromatic edge dispersion.
    val largeT = ((heightDp - 64f) / (88f - 64f)).coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }
    val blurValue = when {
        heightDp <= 90f -> 5.2f
        heightDp <= 120f -> 5.2f + (8.6f - 5.2f) * (heightDp - 90f) / 30f
        heightDp <= 180f -> 8.6f + (12f - 8.6f) * (heightDp - 120f) / 60f
        else -> 12f
    }
    val smallRgb = if (isLight) Color(0xFFE0E1E0) else Color(0xFF292E2B)
    val largeRgb = if (isLight) Color(0xFFF8FAF7) else Color(0xFF272926)
    val baseAlpha = if (isLight) 0.72f else (0.57f + (0.78f - 0.57f) * largeT)
    val opacityScale = (pillOpacity / 0.34f).coerceIn(0.45f, 1.35f)
    val finalAlpha = (baseAlpha * opacityScale + if (strongTint) 0.08f else 0f).coerceIn(0.22f, 0.88f)
    val mixRgb = Color(
        red = smallRgb.red + (largeRgb.red - smallRgb.red) * largeT,
        green = smallRgb.green + (largeRgb.green - smallRgb.green) * largeT,
        blue = smallRgb.blue + (largeRgb.blue - smallRgb.blue) * largeT,
        alpha = finalAlpha
    )
    val smallSat = if (isLight) 1.4f else 0.9f
    val sat = smallSat + (2.0f - smallSat) * largeT

    return LiquidStylePreset(
        blurDp = if (isSubtle) (blurValue * 0.75f).dp else blurValue.dp,
        lensBandDp = 18f,
        lensXRatio = 0.50f,
        lensMirror = mirror,
        lensCurve = 0.5f,
        dispersion = 0.0065f * edgeDispScale,
        bendSplit = 0.85f,
        saturation = sat,
        gain = 1.0f,
        lift = 0.0f,
        edgeHighlight = 1.2f,
        rimStrength = 0.03f,
        fresnelAmount = 0.15f,
        ringStrength = if (isLight) 0.15f else 0.20f,
        tintColor = mixRgb
    )
}

/**
 * Velvety blurred desktop ytm-rs Kawarp backdrop:
 * Uses the 64x64 3-pass box-blurred bitmap from ArtworkPalette (zero sharp shapes/lines!)
 * + gentle organic Kawarp domain-warp flow and soft theme/album aurora wash.
 */
@Composable
fun AnimatedGlassBackdrop(
    artworkUrl: String?,
    strongMode: Boolean,
    isPlaying: Boolean = true,
    modifier: Modifier = Modifier
) {
    val tokens = LocalGlassTokens.current
    val baseBg = MaterialTheme.colorScheme.background
    val blurredBmp = tokens.blurredBackdrop

    var timeSec by remember { mutableFloatStateOf(0f) }
    var viewSize by remember { mutableStateOf(IntSize.Zero) }

    val animEnabled = tokens.intensity != GlassIntensity.OFF && tokens.animatedBackground
    val speedMul = if (isPlaying) {
        if (strongMode) 0.22f else 0.14f
    } else {
        0.04f
    }

    LaunchedEffect(animEnabled, speedMul) {
        if (!animEnabled) return@LaunchedEffect
        var lastNanos = withFrameNanos { it }
        while (true) {
            val now = withFrameNanos { it }
            val dt = ((now - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.1f)
            lastNanos = now
            timeSec += dt * speedMul
        }
    }

    val kawarpShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(KAWARP_AGSL) }.getOrNull()
        } else {
            null
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(baseBg)
            .onSizeChanged { viewSize = it }
    ) {
        if (animEnabled) {
            // 1. Pre-dissolved 64x64 3x-box-blurred cover mist (smooth Gaussian-like wash, zero sharp edges)
            if (blurredBmp != null) {
                val mistAlpha = when {
                    strongMode && tokens.intensity == GlassIntensity.FULL -> 0.88f
                    strongMode -> 0.56f
                    tokens.intensity == GlassIntensity.FULL -> 0.44f
                    else -> 0.24f
                }

                Crossfade(
                    targetState = blurredBmp,
                    animationSpec = tween(durationMillis = 1000),
                    label = "mist_crossfade",
                    modifier = Modifier.fillMaxSize()
                ) { bmp ->
                    val driftScale = (if (strongMode) 1.38f else 1.28f) + 0.06f * sin(timeSec * 0.8f)

                    val shaderMod = if (
                        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                        kawarpShader != null &&
                        viewSize.width > 0 &&
                        viewSize.height > 0
                    ) {
                        Modifier.graphicsLayer {
                            kawarpShader.setFloatUniform(
                                "u_resolution",
                                viewSize.width.toFloat(),
                                viewSize.height.toFloat()
                            )
                            kawarpShader.setFloatUniform("u_time", timeSec)
                            kawarpShader.setFloatUniform("u_intensity", if (strongMode) 0.14f else 0.09f)
                            kawarpShader.setFloatUniform("u_scale", driftScale)
                            renderEffect = AndroidRenderEffect
                                .createRuntimeShaderEffect(kawarpShader, "image")
                                .asComposeRenderEffect()
                        }
                    } else {
                        Modifier.graphicsLayer {
                            scaleX = driftScale
                            scaleY = driftScale
                            translationX = cos(timeSec * 0.7f) * 28f
                            translationY = sin(timeSec * 0.6f) * 24f
                        }
                    }

                    val extraBlurMod = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                        Modifier.blur(36.dp)
                    } else {
                        Modifier
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .then(shaderMod)
                            .alpha(mistAlpha)
                    ) {
                        Image(
                            bitmap = bmp,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            filterQuality = FilterQuality.High,
                            modifier = Modifier
                                .fillMaxSize()
                                .then(extraBlurMod)
                        )
                    }
                }
            }

            // 2. Soft orbiting aurora glow when no cover bitmap is loaded yet (or subtle top tint on Ocean Glass)
            val orbAlpha = when {
                blurredBmp != null && strongMode -> 0.30f
                blurredBmp != null -> 0.36f
                strongMode && tokens.intensity == GlassIntensity.FULL -> 0.65f
                tokens.intensity == GlassIntensity.FULL -> 0.56f
                else -> 0.30f
            }
            val phase = timeSec * 1.3f

            Canvas(modifier = Modifier.fillMaxSize()) {
                val w = size.width
                val h = size.height
                val r1 = w * 1.05f
                val r2 = w * 0.95f
                val r3 = w * 0.98f

                val c1 = Offset(
                    x = w * (0.20f + 0.20f * cos(phase)),
                    y = h * (0.16f + 0.14f * sin(phase))
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(tokens.orb1.copy(alpha = orbAlpha), Color.Transparent),
                        center = c1,
                        radius = r1
                    ),
                    radius = r1,
                    center = c1
                )

                val c2 = Offset(
                    x = w * (0.82f + 0.16f * sin(phase * 0.8f)),
                    y = h * (0.48f + 0.16f * cos(phase * 0.7f))
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(tokens.orb2.copy(alpha = orbAlpha * 0.82f), Color.Transparent),
                        center = c2,
                        radius = r2
                    ),
                    radius = r2,
                    center = c2
                )

                val c3 = Offset(
                    x = w * (0.36f + 0.18f * sin(phase + 1.8f)),
                    y = h * (0.85f + 0.10f * cos(phase + 1.2f))
                )
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(tokens.orb3.copy(alpha = orbAlpha * 0.75f), Color.Transparent),
                        center = c3,
                        radius = r3
                    ),
                    radius = r3,
                    center = c3
                )
            }

            // 3. Soft velvety darkening veil for crisp text readability
            val scrimBrush = if (strongMode) {
                Brush.verticalGradient(
                    colors = listOf(
                        baseBg.copy(alpha = 0.22f),
                        baseBg.copy(alpha = 0.38f),
                        baseBg.copy(alpha = 0.62f)
                    )
                )
            } else {
                Brush.verticalGradient(
                    colors = listOf(
                        baseBg.copy(alpha = 0.24f),
                        baseBg.copy(alpha = 0.46f),
                        baseBg.copy(alpha = 0.66f)
                    )
                )
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(scrimBrush)
            )
        }
    }
}

/**
 * Control-Center / iOS 26.4 Liquid Glass optical surface matching `expo-android-glass-view`
 * (`CLEAR` and `REGULAR` presets).
 *
 * When [useBackdropBlur] is true and a sibling [LocalHazeState] is active, captures pure un-tinted
 * blurred backdrop pixels via Haze and executes the AGSL meniscus shader (vertical cylindrical edge
 * reflection `lensMirror`, RGB chromatic edge dispersion, height-adaptive tint/saturation, and
 * `0.75dp` hairline rim) on an independent layer behind sharp, un-warped foreground content.
 */
@Composable
fun GlassSurface(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(20.dp),
    borderWidth: Dp = 0.75.dp,
    strongTint: Boolean = false,
    opacityOverride: Float? = null,
    useBackdropBlur: Boolean = false,
    cornerRadius: Dp? = null,
    refractionStrength: Float = 1.0f,
    styleOverride: LiquidGlassStyle? = null,
    contentAlignment: Alignment = Alignment.TopStart,
    content: @Composable BoxScope.() -> Unit
) {
    val tokens = LocalGlassTokens.current
    val hazeState = if (useBackdropBlur) LocalHazeState.current else null
    val contentColor = MaterialTheme.colorScheme.onSurface
    val density = LocalDensity.current

    var pillSize by remember { mutableStateOf(IntSize.Zero) }
    val heightDp = with(density) {
        if (pillSize.height > 0) pillSize.height.toDp().value else 54f
    }

    val effectiveOpacity = (opacityOverride ?: tokens.pillOpacity).coerceIn(0.10f, 1.0f)
    val resolvedStyle = styleOverride ?: tokens.glassStyle
    val preset = resolveLiquidStylePreset(
        style = resolvedStyle,
        intensity = tokens.intensity,
        isLight = tokens.isLight,
        heightDp = heightDp,
        pillOpacity = effectiveOpacity,
        strongTint = strongTint
    )

    val borderBrush = when (tokens.intensity) {
        GlassIntensity.OFF -> Brush.linearGradient(
            listOf(
                MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                MaterialTheme.colorScheme.outline.copy(alpha = 0.25f)
            )
        )
        GlassIntensity.SUBTLE -> Brush.linearGradient(
            colorStops = arrayOf(
                0.0f to Color.White.copy(alpha = if (tokens.isLight) 0.78f else 0.28f),
                0.45f to Color.White.copy(alpha = if (tokens.isLight) 0.22f else 0.08f),
                1.0f to Color.White.copy(alpha = if (tokens.isLight) 0.54f else 0.20f)
            )
        )
        GlassIntensity.FULL -> Brush.linearGradient(
            colorStops = arrayOf(
                0.0f to Color.White.copy(alpha = if (tokens.isLight) 0.90f else 0.42f),
                0.35f to Color.White.copy(alpha = if (tokens.isLight) 0.32f else 0.12f),
                0.68f to Color.White.copy(alpha = if (tokens.isLight) 0.24f else 0.10f),
                1.0f to Color.White.copy(alpha = if (tokens.isLight) 0.68f else 0.30f)
            )
        )
    }

    val liquidShader = remember {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            runCatching { RuntimeShader(LIQUID_GLASS_AGSL) }.getOrNull()
        } else {
            null
        }
    }

    val shaderActive = hazeState != null &&
        tokens.intensity != GlassIntensity.OFF &&
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
        liquidShader != null &&
        pillSize.width > 8 &&
        pillSize.height > 8 &&
        refractionStrength > 0.01f

    val surfaceFillModifier = if (hazeState != null && tokens.intensity != GlassIntensity.OFF) {
        if (shaderActive) {
            val activeShader = checkNotNull(liquidShader)
            // Feed PURE un-tinted blurred pixels to LIQUID_GLASS_AGSL so the shader computes exact
            // RGB edge dispersion, lensMirror reflection, saturation, tint, and 0.75dp rim cleanly.
            val pureBlurStyle = HazeStyle(
                backgroundColor = Color.Transparent,
                tints = emptyList(),
                blurRadius = preset.blurDp,
                noiseFactor = 0f
            )
            val fallbackCornerPx = with(density) { 20.dp.toPx() }
            val tallThresholdPx = with(density) { 78.dp.toPx() }
            val explicitCornerPx = cornerRadius?.let { with(density) { it.toPx() } }
            val isContinuous = shape is ContinuousGlassShape
            val tintArgb = preset.tintColor.toArgb()

            val shaderMod = Modifier.graphicsLayer {
                clip = true
                this.shape = shape
                val wPx = pillSize.width.toFloat()
                val hPx = pillSize.height.toFloat()
                val minSide = min(wPx, hPx)
                val isCircleOrCapsule = shape == CircleShape || (explicitCornerPx == null && minSide <= tallThresholdPx)
                val targetCornerPx = explicitCornerPx ?: if (isCircleOrCapsule) minSide * 0.5f else fallbackCornerPx
                val (ext, pwr) = resolveContinuousCorners(
                    width = wPx,
                    height = hPx,
                    radiusPx = targetCornerPx,
                    continuous = isContinuous && !isCircleOrCapsule
                )
                val dens = density.density
                val band = ((preset.lensBandDp * dens / hPx) * refractionStrength).coerceIn(0.02f, 0.5f)
                val ringPx = 0.75f * dens

                activeShader.setFloatUniform("size", wPx, hPx)
                activeShader.setFloatUniform("cornerExtent", ext[0], ext[1], ext[2], ext[3])
                activeShader.setFloatUniform("cornerPower", pwr[0], pwr[1], pwr[2], pwr[3])
                activeShader.setFloatUniform("lensRefraction", band)
                activeShader.setFloatUniform("sharp", 0.5f)
                activeShader.setFloatUniform("f0", 0.04f)
                activeShader.setFloatUniform("dispersion", preset.dispersion * refractionStrength)
                activeShader.setFloatUniform("specPower", 32.0f)
                activeShader.setFloatUniform("edgeHighlight", preset.edgeHighlight)
                activeShader.setFloatUniform("rimStrength", preset.rimStrength)
                activeShader.setFloatUniform("fresnelAmount", preset.fresnelAmount)
                activeShader.setFloatUniform("tintR", android.graphics.Color.red(tintArgb) / 255f)
                activeShader.setFloatUniform("tintG", android.graphics.Color.green(tintArgb) / 255f)
                activeShader.setFloatUniform("tintB", android.graphics.Color.blue(tintArgb) / 255f)
                activeShader.setFloatUniform("tintA", android.graphics.Color.alpha(tintArgb) / 255f)
                activeShader.setFloatUniform("gain", preset.gain)
                activeShader.setFloatUniform("bendSplit", preset.bendSplit)
                activeShader.setFloatUniform("maskSharpness", 100f)
                activeShader.setFloatUniform("ringSharpness", 16f)
                activeShader.setFloatUniform("ringStrength", preset.ringStrength)
                activeShader.setFloatUniform("saturation", preset.saturation)
                activeShader.setFloatUniform("ringPixels", ringPx)
                activeShader.setFloatUniform("ringFalloff", 0f)
                activeShader.setFloatUniform("lensMirror", preset.lensMirror * refractionStrength.coerceIn(0.5f, 1.0f))
                activeShader.setFloatUniform("lift", preset.lift)
                activeShader.setFloatUniform("lensCurve", preset.lensCurve)
                activeShader.setFloatUniform("lensXRatio", preset.lensXRatio)

                renderEffect = AndroidRenderEffect
                    .createRuntimeShaderEffect(activeShader, "content")
                    .asComposeRenderEffect()
            }

            Modifier
                .then(shaderMod)
                .hazeChild(state = hazeState, style = pureBlurStyle)
        } else {
            val hazeStyle = HazeStyle(
                backgroundColor = Color.Transparent,
                tints = listOf(HazeTint(preset.tintColor)),
                blurRadius = preset.blurDp,
                noiseFactor = 0f
            )
            Modifier.hazeChild(state = hazeState, style = hazeStyle)
        }
    } else {
        val baseFillColor = when {
            tokens.intensity == GlassIntensity.OFF -> {
                if (tokens.isLight) Color(0xFFF2F2F7) else Color(0xFF1C1C1E)
            }
            resolvedStyle == LiquidGlassStyle.REGULAR -> preset.tintColor
            tokens.isLight -> Color.White.copy(alpha = (effectiveOpacity * 0.72f).coerceIn(0.24f, 0.88f))
            else -> Color(0xFF141D2B).copy(alpha = (effectiveOpacity * 0.76f).coerceIn(0.20f, 0.86f))
        }
        val sheenBrush = if (tokens.intensity == GlassIntensity.OFF) {
            null
        } else {
            Brush.verticalGradient(
                colorStops = arrayOf(
                    0.0f to Color.White.copy(alpha = if (tokens.isLight) 0.36f else 0.14f),
                    0.45f to Color.White.copy(alpha = if (tokens.isLight) 0.10f else 0.04f),
                    1.0f to Color.White.copy(alpha = if (tokens.isLight) 0.22f else 0.08f)
                )
            )
        }
        Modifier
            .background(baseFillColor)
            .let { m -> if (sheenBrush != null) m.background(sheenBrush) else m }
    }

    CompositionLocalProvider(LocalContentColor provides contentColor) {
        Box(
            modifier = modifier
                .clip(shape)
                .onSizeChanged { pillSize = it },
            contentAlignment = contentAlignment
        ) {
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .then(surfaceFillModifier)
            )
            content()
            if (!shaderActive && borderWidth > 0.dp) {
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .border(width = borderWidth, brush = borderBrush, shape = shape)
                )
            }
        }
    }
}

@Composable
fun AudioVisualizer(
    isPlaying: Boolean,
    accentColor: Color,
    modifier: Modifier = Modifier
) {
    val barCount = 18
    val infinite = rememberInfiniteTransition(label = "visualizer")
    val t by infinite.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "viz_phase"
    )

    Row(
        modifier = modifier.height(26.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        for (i in 0 until barCount) {
            val fraction = if (isPlaying) {
                val wave1 = sin(t * 2f + i * 0.65f)
                val wave2 = cos(t * 3f - i * 0.42f)
                (0.22f + 0.78f * ((wave1 + wave2 + 2f) / 4f)).coerceIn(0.15f, 1f)
            } else {
                0.18f
            }
            Box(
                modifier = Modifier
                    .width(3.dp)
                    .fillMaxHeight(fraction)
                    .clip(RoundedCornerShape(99.dp))
                    .background(accentColor.copy(alpha = if (isPlaying) 0.85f else 0.3f))
            )
        }
    }
}
