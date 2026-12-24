package id.smartagro.app

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInRoot
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sqrt

/**
 * The page answers what happens on it, as Liquid Glass UI's pages do. Two waves, both played once and never on a loop:
 *
 * - [play], the island arriving (glass-gather.ts, MIT, after GlimmScope by Noman Ijaz): for 360 ms the screen around the
 *   point is drawn in towards it and softens in a ring, then it lets go in 220 ms and one crest runs outwards for 1.1 s,
 *   pushing the page on by 22 dp with a trough behind pulling it back by 8, a blur behind the crest and a hairline of
 *   colour either side.
 * - [sweep], a watering note saved (glass-sweep.ts, `from: 'center'`): the page leans towards the button and snaps back
 *   in 700 ms while one ring crosses the whole screen in 2.7 s, carrying a band of the given colour, a bright hairline,
 *   specks of light in its wake and a glow left on the screen's edges.
 *
 * The timing is the kit's own. The push is a quarter of it, with no blur and no colour split: at full strength the page's
 * words bent out of shape while people were reading them (Maliq 23 Dec). Android 13+ only (an AGSL shader over the screens' layer);
 * without it the caller keeps its own plain ring, or none.
 */
@Stable internal class PageRipple(private val dp: Float) {
    private val gather = if (Build.VERSION.SDK_INT >= 33 && Build.FINGERPRINT != "robolectric") runCatching { Gather() }.getOrNull() else null
    val supported get() = gather != null

    private var wave = Arrive
    private var t by mutableFloatStateOf(Arrive.total)
    private var point = Offset.Zero
    private var origin = Offset.Zero
    private var tint = Color.Transparent
    private var run = 0
    private var warming by mutableStateOf(false)

    /**
     * Draws the shader once with nothing to show, so the GPU builds it while the screen is calm. Built on first use
     * instead, it held the first sweep still for most of a second on the emulator and then jumped.
     */
    suspend fun warm() {
        if (gather == null || t < wave.total) return
        warming = true
        try { repeat(2) { withFrameMillis { } } } finally { warming = false }
    }

    /** The island arriving at [at] (root px). It never cuts a sweep short. */
    suspend fun play(at: Offset) {
        if (wave === Sweep && t < Sweep.total) return
        run(at, Arrive, Color.Transparent)
    }

    /** A watering note saved by the button at [at] (root px); [color] fills the ring's band, its specks and the edge glow. */
    suspend fun sweep(at: Offset, color: Color) = run(at, Sweep, color)

    private suspend fun run(at: Offset, kind: Wave, color: Color) {
        if (gather == null) return
        val mine = ++run
        point = at
        t = 0f // before the wave changes: the last one's end time is in the middle of a longer one, and flashed for a frame
        wave = kind
        tint = color
        try {
            // Time runs by the frames drawn, at most two 60 Hz frames per step: a stalled frame pauses the wave instead
            // of letting it jump ahead.
            var last = withFrameMillis { it }
            var played = 0f
            do {
                val now = withFrameMillis { it }
                played += (now - last).coerceAtMost(STEP).toFloat()
                last = now
                t = played.coerceAtMost(kind.total)
            } while (t < kind.total)
        } finally { if (run == mine) t = kind.total }
    }

    fun Modifier.layer(): Modifier = onPlaced { origin = it.positionInRoot() }.graphicsLayer {
        val g = gather
        val w = if (warming) Arrive else wave
        val now = if (warming) 0f else t
        renderEffect = if (g == null || now >= w.total || Build.VERSION.SDK_INT < 33) null else {
            val at = point - origin
            val span = min(SPAN * dp, min(size.width, size.height))
            val width = w.width?.let { it * dp } ?: (REACH * span * .5f / sqrt(TIGHT))
            // The arrival fades out past its reach; the sweep reaches the farthest corner and leaves the screen.
            val far = max(hypot(at.x, at.y), max(hypot(size.width - at.x, at.y), max(hypot(at.x, size.height - at.y),
                hypot(size.width - at.x, size.height - at.y)))) + 3 * width
            val reach = if (w.width == null) REACH * span else far / .6f
            val lean = w.hold * if (now < w.lean) (now / w.lean).let { p -> p * p * (3 - 2 * p) * p }
                else (1 - (now - w.lean) / w.release).coerceAtLeast(0f).pow(2)
            val k = ((now - w.lean) / w.run).coerceIn(0f, 1f)
            val ring = if (now < w.lean) 0f else (1 - k).pow(1.2f) * min(1f, (now - w.lean) / RAMP)
            val travel = if (w.width == null) PEEK + (1 - PEEK) * (1 - (1 - k).pow(2.4f)) else Travel.transform(k)
            val after = if (w.width == null) 0f else 1f
            g.effect(at, dp, size.width, size.height, span, reach, min(1f, span / (600 * dp)), lean,
                front = if (w.width == null) reach * travel else 12 * dp + (far - 12 * dp) * travel, width = width, ring = ring,
                wave = w, tint = tint, glow = after * smooth(.08f, .3f, k) * (1 - k).pow(1.5f),
                specks = after * smooth(.02f, .15f, k) * (1 - k).pow(1.2f))
                .asComposeRenderEffect()
        }
    }

    /** One wave's timing (ms) and strength (dp); [width] null means the arrival's own ring width from its reach. */
    class Wave(val lean: Float, val release: Float, val run: Float, val hold: Float, val crest: Float, val trough: Float,
               val wake: Float, val width: Float?, val band: Float) {
        val total = lean + max(run, release)
    }

    companion object {
        val Arrive = Wave(lean = 360f, release = 220f, run = 1100f, hold = .25f, crest = 5f, trough = 2f, wake = 0f, width = null, band = 0f)
        /** glass-sweep.ts's timing and band; its push is half the kit's, so words under the wave stay readable. */
        val Sweep = Wave(lean = 360f, release = 700f, run = 2700f, hold = .55f, crest = 11f, trough = 4f, wake = 0f, width = 45f, band = 1.1f)
        const val IN = 360f
        private const val STEP = 34L
        private const val RAMP = 140f
        private const val SPAN = 420f
        private const val REACH = 1.15f
        private const val PEEK = .08f
        private const val TIGHT = 28f
        private val Travel = CubicBezierEasing(.22f, 1f, .36f, 1f)
        private fun smooth(a: Float, b: Float, x: Float) = ((x - a) / (b - a)).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
    }
}

/** The screens' layer, for a ripple to run through. Null outside the shell. */
internal val LocalPageRipple = staticCompositionLocalOf<PageRipple?> { null }

internal fun Modifier.pageRipple(ripple: PageRipple?): Modifier = if (ripple?.supported != true) this else with(ripple) { layer() }

@RequiresApi(33)
private class Gather {
    private val shader = RuntimeShader(AGSL)
    fun effect(at: Offset, dp: Float, w: Float, h: Float, span: Float, reach: Float, scale: Float, lean: Float, front: Float,
               width: Float, ring: Float, wave: PageRipple.Wave, tint: Color, glow: Float, specks: Float): RenderEffect {
        shader.setFloatUniform("uO", at.x, at.y)
        shader.setFloatUniform("uSize", w, h)
        shader.setFloatUniform("uDp", dp)
        shader.setFloatUniform("uSpan", span)
        shader.setFloatUniform("uReach", reach)
        shader.setFloatUniform("uScale", scale)
        shader.setFloatUniform("uGather", lean)
        shader.setFloatUniform("uFront", front)
        shader.setFloatUniform("uWidth", width)
        shader.setFloatUniform("uRing", ring)
        // The haze, the crest, the trough and the wake (dp), and the colour split at the crest.
        shader.setFloatUniform("uWave", 0f, wave.crest * dp, wave.trough * dp, wave.wake * dp)
        shader.setFloatUniform("uSplit", 0f)
        // The sweep's colour: its band behind the crest (strength), and how much edge glow and specks are left.
        shader.setFloatUniform("uTint", tint.red, tint.green, tint.blue, wave.band * .4f)
        shader.setFloatUniform("uAfter", glow, specks)
        return RenderEffect.createRuntimeShaderEffect(shader, "content")
    }
}

/**
 * glass-gather.ts's fragment shader in AGSL, with glass-sweep.ts's colour on top. No mip levels here, so the blur reads
 * 16 points on a golden-angle spiral.
 */
private const val AGSL = """
uniform shader content;
uniform float2 uO;
uniform float2 uSize;
uniform float uDp;
uniform float uSpan;
uniform float uReach;
uniform float uScale;
uniform float uGather;
uniform float uFront;
uniform float uWidth;
uniform float uRing;
uniform float4 uWave;
uniform float uSplit;
uniform float4 uTint;
uniform float2 uAfter;

float4 page(float2 p) { return float4(content.eval(p)); }

float4 soft(float2 p, float r) {
    float4 acc = page(p);
    for (int i = 1; i < 16; i++) {
        float fi = float(i);
        float a = fi * 2.39996;
        acc += page(p + float2(cos(a), sin(a)) * sqrt(fi / 16.0) * r);
    }
    return acc / 16.0;
}

half4 main(float2 px) {
    float4 base = page(px);
    float2 d = px - uO;
    float dist = length(d);
    float2 dir = dist > 0.001 ? d / dist : float2(0.0);
    float within = 1.0 - smoothstep(0.6 * uReach, uReach, dist);
    float4 col = base;
    if (within > 0.0) {
        // Gather: read further out near the point, so the page there is drawn in towards it, softening in a ring around it.
        float near = exp(-dist / (0.45 * uSpan));
        float2 move = d * uGather * 0.16 * near;
        float blur = uGather * uWave.x * uScale * near * near * smoothstep(48.0 * uDp, 48.0 * uDp + 0.22 * uSpan, dist);
        // The crest pushes the page on as it passes and a weaker trough behind it pulls back.
        float u = (dist - uFront) / uWidth;
        float crest = exp(-u * u);
        float v = (u + 2.6) / 1.4;
        float trough = exp(-v * v);
        move -= dir * (crest * uWave.y - trough * uWave.z) * uRing * uScale;
        float w = (u * 0.5 + 0.2) / 0.9;
        blur += uWave.w * uScale * uRing * exp(-w * w);
        move *= within;
        blur *= within;
        float shown = smoothstep(0.2 * uDp, 1.2 * uDp, length(move) + blur);
        if (shown > 0.0) {
            float2 sp = clamp(px + move, float2(0.5), uSize - 0.5);
            float4 moved = blur < 0.4 * uDp ? page(sp) : soft(sp, blur);
            float split = crest * uRing * uSplit * uScale * within;
            if (split > 0.3 * uDp) {
                moved.r = page(sp + dir * split).r;
                moved.b = page(sp - dir * split).b;
            }
            col = mix(base, moved, shown);
        }
    }
    if (uTint.a > 0.0) {
        float3 light = mix(uTint.rgb, float3(1.0), 0.65);
        float e = dist - uFront;
        // A band of colour from 180 dp behind the crest to 78 ahead of it, and a 1.5 dp bright line on the crest.
        float band = smoothstep(-180.0 * uDp, 0.0, e) * (1.0 - smoothstep(0.0, 78.0 * uDp, e));
        col.rgb = mix(col.rgb, uTint.rgb, band * uTint.a * uRing);
        float line = exp(-(e * e) / (0.56 * uDp * uDp));
        col.rgb = mix(col.rgb, light, line * uRing * 0.5);
        // Behind the crest: a glow on the screen's edges (30 dp) and specks of light, both fading.
        float behind = 1.0 - smoothstep(uFront - 60.0 * uDp, uFront + 30.0 * uDp, dist);
        float edge = min(min(px.x, px.y), min(uSize.x - px.x, uSize.y - px.y));
        col.rgb = mix(col.rgb, uTint.rgb, exp(-max(edge, 0.0) / (30.0 * uDp)) * 0.75 * uAfter.x * behind);
        float cell = 26.0 * uDp;
        float2 id = floor(px / cell);
        float h = fract(sin(dot(id, float2(12.9898, 78.233))) * 43758.5453);
        if (h > 0.86 && dist > 24.0 * uDp) {
            float2 c = (id + 0.5 + (float2(fract(h * 13.7), fract(h * 71.3)) - 0.5) * 0.7) * cell;
            float speck = 1.0 - smoothstep(0.5 * uDp, 1.6 * uDp, length(px - c));
            col.rgb = mix(col.rgb, light, speck * 0.8 * uAfter.y * behind);
        }
    }
    return half4(col);
}
"""
