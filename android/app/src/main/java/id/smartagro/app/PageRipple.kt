package id.smartagro.app

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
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
import kotlin.math.PI
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The page answers what happens on it, as Liquid Glass UI's pages do. Two waves, both played once and never on a loop:
 *
 * - [play], the island arriving (glass-gather.ts, MIT, after GlimmScope by Noman Ijaz): for 360 ms the screen around the
 *   point is drawn in towards it and softens in a ring, then it lets go in 220 ms and one crest runs outwards for 1.1 s,
 *   pushing the page on by 22 dp with a trough behind pulling it back by 8, a blur behind the crest and a hairline of
 *   colour either side.
 * - [sweep], a watering note saved ([Flood], after Distortion Waves by Jakub Antalik, MIT, which the kit's sweep plays):
 *   the page leans towards the button, then a soft ring of light crosses it and leaves colour on the screen's edges. That
 *   colour is not faded as a whole: it is let go from the button outwards, so it drains into the far corners and is
 *   already gone when the wave ends.
 *
 * The timing is the originals' own. Their push and blur are weaker here: at full strength the page's words bent out of
 * shape while people were reading them (Maliq 23 Dec). Android 13+ only (an AGSL shader over the screens' layer); without
 * it the caller keeps its own plain ring, or none.
 */
@Stable internal class PageRipple(private val dp: Float) {
    private val gather = if (Build.VERSION.SDK_INT >= 33 && Build.FINGERPRINT != "robolectric") runCatching { Gather() }.getOrNull() else null
    private val flood = if (Build.VERSION.SDK_INT >= 33 && gather != null) runCatching { Flood() }.getOrNull() else null
    val supported get() = gather != null
    /** The wave of a saved watering has left its button. */
    val leaving get() = t >= Sweep.lean && t < Sweep.total && wave === Sweep

    private var wave = Arrive
    private var t by mutableFloatStateOf(Arrive.total)
    private var point = Offset.Zero
    private var origin = Offset.Zero
    private var tint = Color.Transparent
    private var night = false
    private var run = 0
    private var warming by mutableIntStateOf(0)

    /**
     * Draws the shader once with nothing to show, so the GPU builds it while the screen is calm. Built on first use
     * instead, it held the first sweep still for most of a second on the emulator and then jumped.
     */
    suspend fun warm() {
        if (gather == null || t < wave.total) return
        try { for (each in 1..2) { warming = each; repeat(2) { withFrameMillis { } } } } finally { warming = 0 }
    }

    /** The island arriving at [at] (root px). It never cuts a sweep short. */
    suspend fun play(at: Offset) {
        if (wave === Sweep && t < Sweep.total) return
        run(at, Arrive, Color.Transparent)
    }

    /** A watering note saved by the button at [at] (root px); [color] is the deepest of the wave's blues. [dark]: the page under it. */
    suspend fun sweep(at: Offset, color: Color, dark: Boolean) { night = dark; run(at, Sweep, color) }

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
        val w = when (warming) { 0 -> wave; 1 -> Arrive; else -> Sweep }
        val now = if (warming > 0) 0f else t
        renderEffect = if (g == null || now >= w.total || Build.VERSION.SDK_INT < 33) null else {
            val at = point - origin
            val lean = w.hold * if (now < w.lean) (now / w.lean).let { p -> p * p * (3 - 2 * p) * p }
                else (1 - (now - w.lean) / w.release).coerceAtLeast(0f).pow(2)
            if (w === Sweep) flood?.effect(at, dp, size.width, size.height, lean, now - w.lean, tint, night)?.asComposeRenderEffect()
            else {
                val span = min(SPAN * dp, min(size.width, size.height))
                val reach = REACH * span
                val k = ((now - w.lean) / w.run).coerceIn(0f, 1f)
                val ring = if (now < w.lean) 0f else (1 - k).pow(1.2f) * min(1f, (now - w.lean) / RAMP)
                g.effect(at, dp, size.width, size.height, span, reach, min(1f, span / (600 * dp)), lean,
                    front = reach * (PEEK + (1 - PEEK) * (1 - (1 - k).pow(2.4f))), width = reach * .5f / sqrt(TIGHT), ring = ring, wave = w)
                    .asComposeRenderEffect()
            }
        }
    }

    /** One wave's timing (ms) and strength (dp). */
    class Wave(val lean: Float, val release: Float, val run: Float, val hold: Float, val crest: Float, val trough: Float) {
        val total = lean + max(run, release)
    }

    companion object {
        val Arrive = Wave(lean = 360f, release = 220f, run = 1100f, hold = .25f, crest = 5f, trough = 2f)
        /** It lasts until the hairline on the edges, the last thing to go, has drained away. */
        val Sweep = Wave(lean = 360f, release = 700f, run = 3620f, hold = .55f, crest = 0f, trough = 0f)
        const val IN = 360f
        private const val STEP = 34L
        private const val RAMP = 140f
        private const val SPAN = 420f
        private const val REACH = 1.15f
        private const val PEEK = .08f
        private const val TIGHT = 28f
    }
}

/** The screens' layer, for a ripple to run through. Null outside the shell. */
internal val LocalPageRipple = staticCompositionLocalOf<PageRipple?> { null }

internal fun Modifier.pageRipple(ripple: PageRipple?): Modifier = if (ripple?.supported != true) this else with(ripple) { layer() }

private fun smooth(a: Float, b: Float, x: Float) = ((x - a) / (b - a)).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }

@RequiresApi(33)
private class Gather {
    private val shader = RuntimeShader(AGSL)
    fun effect(at: Offset, dp: Float, w: Float, h: Float, span: Float, reach: Float, scale: Float, lean: Float, front: Float,
               width: Float, ring: Float, wave: PageRipple.Wave): RenderEffect {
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
        shader.setFloatUniform("uPush", wave.crest * dp, wave.trough * dp)
        return RenderEffect.createRuntimeShaderEffect(shader, "content")
    }
}

/**
 * The wave of a saved watering, after Distortion Waves (libraries.dev/waves, MIT, Copyright (c) 2026 Jakub Antalik): its
 * ring, with its own timeline. Lengths are dp, times ms since the wave left the button.
 */
@RequiresApi(33)
private class Flood {
    private val shader = RuntimeShader(FLOOD)
    private val lumps = FloatArray(LUMPS * 3)
    private val out = CubicBezierEasing(.22f, 1f, .36f, 1f)
    private val through = CubicBezierEasing(.42f, 0f, .58f, 1f)

    fun effect(at: Offset, dp: Float, wPx: Float, hPx: Float, lean: Float, since: Float, tint: Color, dark: Boolean): RenderEffect {
        val x = at.x / dp; val y = at.y / dp; val w = wPx / dp; val h = hPx / dp
        val corner = hypot(max(x, w - x), max(y, h - y))
        val k = (since / TRAVEL).coerceIn(0f, 1f)
        val moved = out.transform(k)
        val settling = 1 - smooth(.2f, .55f, k)
        val swell = SWELL * smooth(0f, .3f, moved)
        val from = START - SOFT; val to = corner + SOFT + SWELL
        fun cleared(wait: Float, time: Float) = from + (to - from) * through.transform(((since - wait) / time).coerceIn(0f, 1f))
        val time = since / 1000f
        shader.setFloatUniform("uO", x, y)
        shader.setFloatUniform("uSize", w, h)
        shader.setFloatUniform("uDp", dp)
        shader.setFloatUniform("uTime", time)
        shader.setFloatUniform("uGather", lean)
        shader.setFloatUniform("uFront", START + (corner + SWELL + 160 - START) * moved, swell)
        // How strong the lens, the light on the ring and the colour on the edges are, and the specks behind the ring.
        shader.setFloatUniform("uOn", smooth(0f, .05f, k) * settling, smooth(0f, .07f, k) * settling, smooth(0f, .1f, k),
            smooth(.02f, .1f, k) * (1 - smooth(.12f, .6f, k)))
        // How far out from the button the edges have let go of their colour, and of their hairline.
        shader.setFloatUniform("uGone", cleared(-350f, 2510f), cleared(610f, 3000f))
        shader.setFloatUniform("uDeep", tint.red, tint.green, tint.blue)
        shader.setFloatUniform("uNight", if (dark) 1f else 0f)
        lumps(time, w, h)
        shader.setFloatUniform("uLumps", lumps)
        return RenderEffect.createRuntimeShaderEffect(shader, "content")
    }

    /** The colour on the edges is not even: seven slow swells along them, each a centre, a length and a depth. */
    private fun lumps(time: Float, w: Float, h: Float) {
        fun hash(i: Int, a: Double, b: Double) = (sin(i * a + b) * 43758.5453).let { (it - floor(it)).toFloat() }
        val around = 4 * (w / 2 - CORNER + h / 2 - CORNER + .5f * PI.toFloat() * CORNER)
        for (i in 0 until LUMPS) {
            val a = hash(i, 12.9898, 1.3); val b = hash(i, 78.233, 4.1); val c = hash(i, 39.425, 2.7)
            lumps[i * 3] = around * (i + .35f * a) / LUMPS + time * (-22 + 44 * b) * 2.2f
            lumps[i * 3 + 1] = around / LUMPS * (.2f + .25f * c)
            lumps[i * 3 + 2] = (.2f + 2.6f * b) * (1 + .43f * sin(time * (1.1f + 1.2f * a) * 1.6f + i * 2.4f))
        }
    }

    private companion object {
        const val TRAVEL = 3430f
        const val START = 28f
        const val SWELL = 13.2f
        const val SOFT = 205.8f
        const val CORNER = 48f
        const val LUMPS = 7
    }
}

/** glass-gather.ts's fragment shader in AGSL, without its blur and colour split. */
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
uniform float2 uPush;

half4 main(float2 px) {
    float2 d = px - uO;
    float dist = length(d);
    if (dist >= uReach) return content.eval(px);
    float2 dir = dist > 0.001 ? d / dist : float2(0.0);
    // Gather: read further out near the point, so the page there is drawn in towards it.
    float2 move = d * uGather * 0.16 * exp(-dist / (0.45 * uSpan));
    // The crest pushes the page on as it passes and a weaker trough behind it pulls back.
    float u = (dist - uFront) / uWidth;
    float v = (u + 2.6) / 1.4;
    move -= dir * (exp(-u * u) * uPush.x - exp(-v * v) * uPush.y) * uRing * uScale;
    move *= 1.0 - smoothstep(0.6 * uReach, uReach, dist);
    return content.eval(clamp(px + move, float2(0.5), uSize - 0.5));
}
"""

/**
 * The ring: a lens that bends and softens the page along it, light with a pale core and deep blue behind it, and colour
 * left along the screen's edges in uneven depth. What is neither under the ring nor at an edge returns early.
 */
private const val FLOOD = """
uniform shader content;
uniform float2 uO;
uniform float2 uSize;
uniform float uDp;
uniform float uTime;
uniform float uGather;
uniform float2 uFront;
uniform float4 uOn;
uniform float2 uGone;
uniform float3 uDeep;
uniform float uNight;
uniform float3 uLumps[7];

const float PI = 3.14159265;
const float R = 48.0;

float3 page(float2 p) { return float3(content.eval(clamp(p, float2(0.5), uSize - 0.5) * uDp).rgb); }

float3 soft(float2 p, float r) {
    float3 acc = page(p);
    for (int i = 1; i < 14; i++) {
        float fi = float(i);
        float a = fi * 2.39996;
        acc += page(p + float2(cos(a), sin(a)) * sqrt(fi / 14.0) * r);
    }
    return acc / 14.0;
}

// Where along the screen's edge this point lies, clockwise from the middle of the top.
float2 along(float2 p) {
    float2 e = uSize * 0.5 - R;
    float arc = 0.5 * PI * R;
    float all = 4.0 * (e.x + e.y + arc);
    float2 a = abs(p);
    if (a.x > e.x && a.y > e.y) {
        float2 v = p - sign(p) * e;
        float t; float base;
        if (p.x >= 0.0 && p.y < 0.0) { t = atan(v.x, -v.y); base = e.x; }
        else if (p.x >= 0.0) { t = atan(v.y, v.x); base = e.x + arc + 2.0 * e.y; }
        else if (p.y >= 0.0) { t = atan(-v.x, v.y); base = 3.0 * e.x + 2.0 * arc + 2.0 * e.y; }
        else { t = atan(-v.y, -v.x); base = 3.0 * e.x + 3.0 * arc + 4.0 * e.y; }
        return float2(base + R * clamp(t, 0.0, 0.5 * PI), all);
    }
    bool side = a.x > e.x || (a.y <= e.y && uSize.x * 0.5 - a.x < uSize.y * 0.5 - a.y);
    if (side) return float2(p.x >= 0.0 ? e.x + arc + p.y + e.y : 3.0 * e.x + 3.0 * arc + 2.0 * e.y + e.y - p.y, all);
    return float2(p.y < 0.0 ? (p.x >= 0.0 ? p.x : all + p.x) : e.x + 2.0 * arc + 2.0 * e.y + e.x - p.x, all);
}

// Deep, vivid and light blue run into one another and round again.
float3 blue(float u) {
    float3 vivid = mix(uDeep, float3(0.10, 0.46, 1.0), 0.72);
    float3 light = mix(vivid, float3(0.52, 0.86, 1.0), 0.62);
    float x = fract(u) * 3.0;
    float m = smoothstep(0.0, 1.0, fract(x));
    return x < 1.0 ? mix(vivid, light, m) : (x < 2.0 ? mix(light, uDeep, m) : mix(uDeep, vivid, m));
}

half4 main(float2 px) {
    half4 base = content.eval(px);
    float2 p = px / uDp;
    float2 raw = p - uO;
    float dist = max(length(raw), 0.001);
    float2 dir = raw / dist;
    float turn = atan(raw.y, raw.x);
    // Behind the ring d is negative. The ring is not a perfect circle: it breathes as it runs.
    float bent = uFront.y * (0.62 * sin(2.0 * turn + uTime * 1.1) + 0.38 * sin(3.0 * turn - uTime * 1.5 + 1.7));
    float d = dist - uFront.x + bent;
    float held = smoothstep(25.0, 50.0, dist);

    float2 q = abs(p - uSize * 0.5) - (uSize * 0.5 - R);
    float inset = max(R - length(max(q, 0.0)) - min(max(q.x, q.y), 0.0), 0.0);
    bool edge = uOn.z > 0.0 && inset < 110.0;
    bool lit = uOn.y > 0.0 && d < 78.0 && d > -234.0;
    bool lens = uOn.x > 0.0 && abs(d + 40.0) < 260.0;
    if (!edge && !lit && !lens && uGather <= 0.0) return base;

    float3 col = float3(base.rgb);
    float u = d / (d > 0.0 ? 76.0 : 135.0);
    float2 move = raw * uGather * 0.16 * exp(-dist / 180.0) - dir * uOn.x * mix(9.0, 15.0, uNight) * exp(-u * u) * held;
    float b = d / (d > 0.0 ? 40.0 : 84.0);
    float blur = uOn.x * mix(4.0, 9.0, uNight) * exp(-b * b) * held;
    if (blur > 0.4) col = soft(p + move, blur);
    else if (dot(move, move) > 0.01) col = page(p + move);

    // The light on the ring: a soft shoulder ahead, a long tail behind whose length wanders round the ring.
    float band = 0.0;
    if (lit) {
        if (d >= 0.0) { float k = 1.0 - d / 78.0; band = k * k * k * (k * (k * 6.0 - 15.0) + 10.0); }
        else {
            float lobes = 0.5 + 0.5 * sin(2.0 * turn + uTime * 1.4) * cos(turn - uTime * 0.7 + 1.2);
            band = pow(1.0 - clamp(-d / (180.0 * mix(0.6, 1.3, lobes)), 0.0, 1.0), 2.3);
        }
        band *= uOn.y * 0.84 * mix(0.7, 1.0, exp(-inset / 140.0)) * held;
    }
    // The colour on the edges stays where the ring has passed, and is let go from the button outwards.
    float rim = 0.0; float hair = 0.0; float shimmer = 0.5;
    float3 rimCol = uDeep;
    if (edge) {
        float2 c = p - uSize * 0.5;
        float2 at = along(c);
        float thick = 0.08;
        for (int i = 0; i < 7; i++) {
            float s = at.x - uLumps[i].x;
            s -= at.y * floor(s / at.y + 0.5);
            float k = s / uLumps[i].y;
            thick += uLumps[i].z * exp(-k * k);
        }
        thick = max(thick, 0.3) / (1.0 + 0.18 * thick);
        float reached = 1.0 - smoothstep(-54.6, 39.0, d);
        float way = dist + bent;
        shimmer = 0.5 + 0.5 * sin(uTime * 3.4 - at.x / at.y * 4.0 * PI);
        float hug = inset / (19.0 * thick);
        rim = exp(-hug * hug) * reached * smoothstep(-205.8, 205.8, way - uGone.x) * uOn.z * 0.86 * mix(1.0, 0.7 + 0.3 * shimmer, 0.6);
        hair = (1.0 - smoothstep(0.75, 1.5, inset)) * reached * smoothstep(-205.8, 205.8, way - uGone.y) * uOn.z * 0.6
            * smoothstep(0.1, 1.5, thick) * (0.6 + 0.4 * shimmer);
        rimCol = blue(atan(c.y / uSize.y, c.x / uSize.x) / (2.0 * PI) + uTime * 0.27 + inset * 0.0012);
    }
    float all = 1.0 - (1.0 - band) * (1.0 - rim);
    if (all > 0.0005) {
        float ahead = (d - 30.0) / 50.0;
        float behind = (d + 84.0) / 72.0;
        float core = (d + 8.0) / 26.0;
        float3 light = blue(0.62 + turn / (2.0 * PI) + uTime * 0.13 + d * 0.0015);
        light = mix(light, float3(0.62, 0.86, 1.0), mix(0.22, 0.5, uNight) * exp(-ahead * ahead));
        light = mix(light, uDeep, mix(0.8, 0.6, uNight) * exp(-behind * behind));
        light = mix(light, float3(0.97, 0.99, 1.0), mix(0.3, 0.7, uNight) * exp(-core * core));
        col = mix(col, mix(light, rimCol, rim / (rim + band + 0.0001)), all);
    }
    col = mix(col, mix(rimCol, float3(1.0), 0.5 + 0.4 * shimmer), hair);
    // Specks of light in the wake.
    if (uOn.w > 0.0 && d < 0.0 && d > -220.0 && dist > 40.0) {
        float2 id = floor(p / 26.0);
        float h = fract(sin(dot(id, float2(12.9898, 78.233))) * 43758.5453);
        if (h > 0.84) {
            float2 at = (id + 0.5 + (float2(fract(h * 13.7), fract(h * 71.3)) - 0.5) * 0.7) * 26.0;
            float speck = (1.0 - smoothstep(0.5, 1.7, length(p - at))) * smoothstep(0.0, 40.0, -d) * (1.0 - smoothstep(90.0, 220.0, -d));
            col = mix(col, float3(0.86, 0.95, 1.0), speck * 0.85 * uOn.w);
        }
    }
    // A grain finer than one step of brightness, so the long fades do not show bands.
    col += (fract(52.9829189 * fract(dot(px, float2(0.06711056, 0.00583715)))) - 0.5) / 255.0 * min(1.0, 40.0 * (all + hair));
    return half4(half3(clamp(col, 0.0, 1.0)), base.a);
}
"""
