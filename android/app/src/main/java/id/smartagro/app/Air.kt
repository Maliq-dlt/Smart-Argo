package id.smartagro.app

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.util.lerp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.IntSize
import kotlin.math.ceil

/*
 * The weather around a pot on Hari ini (Maliq 2026-12-24): each pot stands under the sky of its own place, lit by the hour.
 * Clouds, far rain and lightning lie behind the plant, near rain in front of it. On Android 13+ the page is also seen
 * through a wet window (drops that turn the scene upside down, as real ones do) and the wet floor mirrors the pot; older
 * phones get the same weather without those two. Words are drawn above all of this and are never bent.
 */

/** One sky as amounts from 0 to 1, so that swiping between two pots passes smoothly from one weather to the other. [way] is
 *  where the wind blows across the screen: -1 to the left, 1 to the right, near 0 when it comes towards or from behind the window. */
@Immutable internal data class Air(val cloud: Float = 0f, val rain: Float = 0f, val wind: Float = 0f, val storm: Float = 0f, val open: Float = 0f, val way: Float = 0f) {
    val live get() = cloud > .02f || rain > .01f || wind > .15f
    operator fun times(k: Float) = Air(cloud * k, rain * k, wind * k, storm * k, open * k, way)
    /** Wind across the screen, with its direction. */
    val push get() = wind * way
    companion object {
        /** Indoors, or nothing known: only the hour's light. */
        val None = Air()
    }
}

internal fun lerp(a: Air, b: Air, t: Float) = Air(lerp(a.cloud, b.cloud, t), lerp(a.rain, b.rain, t), lerp(a.wind, b.wind, t), lerp(a.storm, b.storm, t), lerp(a.open, b.open, t),
    // A pot without weather has no direction of its own.
    if (a.open < .01f) b.way else if (b.open < .01f) a.way else lerp(a.way, b.way, t))

internal fun airOf(w: WeatherSnapshot?): Air {
    if (w == null) return Air.None
    val storm = w.condition == "badai"
    val cloud = when (w.condition) { "cerah" -> (w.cloud / 100 * .3).toFloat(); "berawan" -> .5f; "mendung" -> .85f; "hujan" -> .9f; else -> 1f }
    // A drizzle is about .3 mm an hour, a downpour 8 and more.
    val rain = if (!storm && w.condition != "hujan") 0f else (.2 + .8 * (w.rainMm / 8).coerceIn(0.0, 1.0).pow(.55)).toFloat().coerceAtLeast(if (storm) .8f else 0f)
    val wind = ((w.windMs - 1.5) / 9).coerceIn(0.0, 1.0).toFloat()
    return Air(cloud, rain, if (storm) max(wind, .7f) else wind, if (storm) 1f else 0f, 1f, windWay(w.windFrom))
}

/** The window looks north, so an east wind (from 90 degrees) blows to the left. Without a known direction: gently to the right. */
internal fun windWay(from: Double?): Float = if (from == null) .6f else -sin(Math.toRadians(from)).toFloat()


/** pagi, siang, sore or malam. */
internal fun partOfDay(minute: Int): String = when (Math.floorMod(minute, 1440)) { in 270 until 600 -> "pagi"; in 600 until 900 -> "siang"; in 900 until 1095 -> "sore"; else -> "malam" }

/** The sky in a word or two. */
internal fun skyWords(w: WeatherSnapshot): String = when {
    w.condition == "badai" -> "Hujan petir"
    w.condition == "hujan" -> if (w.rainMm < 1.0) "Gerimis" else if (w.rainMm < 4.0) "Hujan" else "Hujan deras"
    w.windMs >= 8.0 -> "Berangin"
    else -> conditionLabel(w.condition)
}

// ---------------------------------------------------------------- The hour's light

private class Light(val at: Int, val r: Float, val g: Float, val b: Float)
private val hours = listOf(Light(0, .74f, .78f, .95f), Light(270, .74f, .78f, .95f), Light(345, 1f, .87f, .82f), Light(450, 1f, .965f, .90f), Light(600, 1f, 1f, .98f),
    Light(840, 1f, 1f, .98f), Light(960, 1f, .95f, .85f), Light(1065, 1f, .83f, .70f), Light(1125, .86f, .78f, .84f), Light(1200, .74f, .78f, .95f), Light(1440, .74f, .78f, .95f))

/**
 * What the light of [minute] under [air] does to every colour on the page (multiplied). It never takes away so much that the
 * dark words lose their contrast: AirTest checks that against every pot's page.
 */
internal fun lightOf(minute: Int, air: Air, dark: Float): Color {
    val m = Math.floorMod(minute, 1440)
    val i = hours.indexOfLast { it.at <= m }.coerceAtMost(hours.size - 2)
    val a = hours[i]
    val b = hours[i + 1]
    val t = ((m - a.at) / (b.at - a.at).toFloat()).let { it * it * (3 - 2 * it) }
    val grey = air.cloud * .55f + air.storm * .45f
    val r = lerp(a.r, b.r, t) * lerp(1f, .80f, grey)
    val g = lerp(a.g, b.g, t) * lerp(1f, .845f, grey)
    val u = lerp(a.b, b.b, t) * lerp(1f, .91f, grey)
    val lift = max(1f, DARKEST / (.30f * r + .59f * g + .11f * u))
    // The dark page is dim already: about half of it is enough there.
    fun soft(v: Float) = lerp((v * lift).coerceAtMost(1f), 1f, .45f * dark)
    return Color(soft(r), soft(g), soft(u))
}
private const val DARKEST = .77f

// ---------------------------------------------------------------- Drawing

private fun rnd(n: Int): Float { val v = sin(n * 127.1f + 11.7f) * 4375.8547f; return v - floor(v) }
private fun smooth(a: Float, b: Float, v: Float): Float { val u = ((v - a) / (b - a)).coerceIn(0f, 1f); return u * u * (3 - 2 * u) }

/** One flash of lightning, [age] seconds old. What it looks like comes from its [number]. */
internal class Bolt(val number: Int, val age: Float) {
    /** It swells and dies away once: never a flicker. */
    val glow get() = smooth(0f, .14f, age) * (1f - smooth(.16f, 1.5f, age))
}
private const val ROUND = 14f
/** At most one flash in every fourteen seconds, at an uneven moment. */
internal fun boltAt(clock: Float): Bolt? {
    val n = floor(clock / ROUND).toInt()
    val age = clock - n * ROUND - (2.5f + 7f * rnd(n + 5))
    return if (age in 0f..1.6f) Bolt(n, age) else null
}

/** [cloudSheet] holds the clouds, drawn small. */
internal class AirPainter(private val cloudSheet: GraphicsLayer) {
    private val lines = FloatArray(4 * 90)
    private val pen = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG).apply { strokeCap = android.graphics.Paint.Cap.ROUND; style = android.graphics.Paint.Style.STROKE }
    private val path = Path()
    private val clouds = if (lensShaderSupported && Build.VERSION.SDK_INT >= 33) CloudShader() else null

    /** The sky: sun or moon light on the page, clouds, lightning, then the rain that falls behind the plant. */
    fun behind(scope: DrawScope, air: Air, clock: Float, drift: Float, minute: Int, sun: Float, dark: Float, shown: Float, moving: Boolean) = with(scope) {
        val m = Math.floorMod(minute, 1440)
        val day = plotSky(m).daylight
        // The light travels from left to right through the day, and the moon does the same through the night.
        val t = (if (m in 345..1095) (m - 345) / 750f else Math.floorMod(m - 1095, 1440) / 690f).coerceIn(0f, 1f)
        val high = sin(t * PI.toFloat())
        val spot = Offset(size.width * (.08f + .84f * t), size.height * (.42f - .24f * high))
        val warm = if (day > .5f) lerp(Color(0xFFFFFBEA), Color(0xFFFFCF9A), (1f - high) * (1f - high)) else Color(0xFFDDE7FF)
        val power = shown * sun * air.open * (1f - .85f * air.cloud) * lerp(.34f, .55f, day) * lerp(1f, .4f, dark)
        if (power > .01f) {
            val r = size.width * .78f
            drawCircle(Brush.radialGradient(0f to warm.copy(alpha = power), .22f to warm.copy(alpha = power * .55f), .6f to warm.copy(alpha = power * .14f), 1f to warm.copy(alpha = 0f), center = spot, radius = r), r, spot)
        }
        if (air.cloud > .02f) {
            if (clouds != null && Build.VERSION.SDK_INT >= 33) clouds.draw(this, cloudSheet, air, drift, dark, day, shown)
            else for (i in 0 until 6) {
                val w = size.width * (.5f + .35f * rnd(i))
                val x = ((rnd(i + 20) * (size.width + w * 2) + clock * (3f + 14f * air.wind) * density * (if (air.way < 0f) -1f else 1f)).mod(size.width + w * 2)) - w
                val at = Offset(x, size.height * (.05f + .30f * rnd(i + 40)))
                val c = lerp(Color(0xFFF6F4F1), Color(0xFFBFC3C9), air.storm).copy(alpha = air.cloud * shown * lerp(.34f, .12f, dark))
                withTransform({ scale(1f, .34f, at) }) { drawCircle(Brush.radialGradient(listOf(c, c.copy(alpha = c.alpha * .5f), c.copy(alpha = 0f)), at, w / 2), w / 2, at) }
            }
        }
        if (moving && air.storm > .5f) boltAt(clock)?.let { bolt(it, air.storm * shown) }
        if (moving && air.rain > .01f) rain(clock, air, shown, near = false)
    }

    /** In front of the plant: the rain closest to the window, splashes on the floor at [foot], leaves on a strong wind. */
    fun front(scope: DrawScope, air: Air, clock: Float, foot: Float, shown: Float) = with(scope) {
        if (air.rain > .01f) { splashes(clock, air, foot, shown); rain(clock, air, shown, near = true) }
        // One thing leads in every weather: leaves in wind and storm, never in plain rain.
        val lead = max(1f - smooth(.03f, .25f, air.rain), smooth(.3f, .8f, air.storm))
        if (air.wind > .35f && lead > .01f) leaves(clock, air, shown * lead)
        if (air.storm > .5f) boltAt(clock)?.let { drawRect(Color(0xFFEAF1FF), alpha = .20f * it.glow * air.storm * shown) }
    }

    private fun DrawScope.rain(clock: Float, air: Air, shown: Float, near: Boolean) {
        val count = ((if (near) 20 else 64) * air.rain * air.rain * (1f - .3f * air.storm)).toInt().coerceAtLeast(if (near) 0 else 6)
        val fall = (if (near) 980f else 640f) * density * lerp(.72f, 1.1f, air.rain)
        val long = (if (near) 34f else 17f) * density * lerp(.5f, 1.15f, air.rain)
        // Gusts: the slant breathes a little, never the same twice.
        val lean = air.push * (.40f + .07f * sin(clock * .7f) + .05f * sin(clock * 1.63f + 2f))
        val high = size.height + long * 2
        val wide = size.width + high * abs(lean)
        var n = 0
        for (i in 0 until count) {
            val key = i + if (near) 500 else 0
            val way = rnd(key + 200) * high + clock * fall * (.8f + .4f * rnd(key + 90))
            val turn = floor(way / high).toInt()
            val y = way - turn * high - long
            // Each time round it falls somewhere else, so no pattern repeats.
            val x = rnd(key * 7 + turn * 31) * wide - (if (lean > 0f) high * lean else 0f) + (y + long) * lean
            lines[n++] = x; lines[n++] = y; lines[n++] = x + long * lean; lines[n++] = y + long
        }
        pen.strokeWidth = (if (near) 1.5f else 1f) * density
        pen.color = Color(0xFFF6FAFF).copy(alpha = shown * (if (near) .34f else .42f) * lerp(.75f, 1f, air.rain)).toArgb()
        drawContext.canvas.nativeCanvas.drawLines(lines, 0, n, pen)
    }

    /** Where drops meet the floor: a flat ring that widens, and a few beads thrown up from it. */
    private fun DrawScope.splashes(clock: Float, air: Air, foot: Float, shown: Float) {
        for (i in 0 until (14 * air.rain * (1f - .3f * air.storm)).toInt().coerceAtLeast(1)) {
            val way = clock / (.55f + .35f * rnd(i + 300)) + rnd(i + 330)
            val turn = floor(way).toInt()
            val t = way - turn
            val key = i * 13 + turn * 29
            val depth = rnd(key + 1)
            val at = Offset(size.width * rnd(key), foot + (-4f + 74f * depth) * density)
            val s = lerp(.6f, 1.15f, depth) * density
            val r = (2f + 12f * (1f - (1f - t) * (1f - t))) * s
            drawOval(Color.White, Offset(at.x - r, at.y - r * .3f), Size(r * 2, r * .6f), alpha = .42f * (1f - t) * shown, style = Stroke(density))
            if (t < .62f) for (k in 0..2) {
                val u = t / .62f
                drawCircle(Color.White, (1.2f - .5f * u) * s, Offset(at.x + (rnd(key + k * 3 + 5) - .5f) * 18f * s * u, at.y - (9f + 8f * rnd(key + k)) * s * 4f * u * (1f - u)), alpha = .6f * (1f - u) * shown)
            }
        }
    }

    private fun DrawScope.leaves(clock: Float, air: Air, shown: Float) {
        for (i in 0 until 6) {
            val way = clock / (5.5f + 3f * rnd(i + 610)) + rnd(i + 620)
            val turn = floor(way).toInt()
            val t = way - turn
            val key = i * 17 + turn * 23
            val at = Offset(size.width * (if (air.way < 0f) 1.1f - 1.2f * t else -.1f + 1.2f * t), size.height * (.22f + .42f * rnd(key)) + (sin(t * 9f + i) * 26f + 46f * t) * density)
            val s = (4.5f + 3.5f * rnd(key + 2)) * density
            withTransform({ translate(at.x, at.y); rotate(clock * (70f + 50f * rnd(i)) + i * 60f, Offset.Zero); scale(1f, .35f + .65f * abs(sin(clock * 2.1f + i)), Offset.Zero) }) {
                path.rewind()
                path.moveTo(-s, 0f)
                path.quadraticTo(0f, -s * .8f, s, 0f)
                path.quadraticTo(0f, s * .8f, -s, 0f)
                drawPath(path, if (i % 2 == 0) Color(0xFF7C8A3C) else Color(0xFFB9803A), alpha = .8f * smooth(.35f, .8f, air.wind) * shown * smooth(0f, .08f, t) * (1f - smooth(.92f, 1f, t)))
            }
        }
    }

    private fun DrawScope.bolt(b: Bolt, amount: Float) {
        val x0 = size.width * (.18f + .64f * rnd(b.number + 700))
        val top = size.height * .02f
        val end = size.height * (.34f + .12f * rnd(b.number + 710))
        val sky = Offset(x0, size.height * .16f)
        drawCircle(Brush.radialGradient(listOf(Color(0xFFEFF4FF).copy(alpha = .55f * b.glow * amount), Color(0x00EFF4FF)), sky, size.width * .8f), size.width * .8f, sky)
        path.rewind()
        fun arm(from: Offset, to: Offset, seed: Int, steps: Int) {
            path.moveTo(from.x, from.y)
            for (k in 1..steps) {
                val t = k / steps.toFloat()
                path.lineTo(lerp(from.x, to.x, t) + if (k == steps) 0f else (rnd(seed + k * 3) - .5f) * size.width * .13f, lerp(from.y, to.y, t))
            }
        }
        val tip = Offset(x0 + (rnd(b.number + 720) - .5f) * size.width * .3f, end)
        arm(Offset(x0, top), tip, b.number * 41, 9)
        val fork = Offset(lerp(x0, tip.x, .45f), lerp(top, end, .45f))
        arm(fork, Offset(fork.x + size.width * .2f * (if (rnd(b.number) > .5f) 1 else -1), lerp(top, end, .8f)), b.number * 41 + 60, 5)
        for ((w, a) in listOf(9f to .12f, 4f to .25f, 1.4f to .95f)) drawPath(path, Color(0xFFF7FAFF), alpha = a * b.glow * amount, style = Stroke(w * density, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/**
 * Clouds are soft and slow, so they are painted at a sixth of the width and height (1/36 of the points) and enlarged: their finest
 * curl is still six points wide. The small sheet is only painted again once they moved by a visible amount.
 */
@RequiresApi(33) private class CloudShader {
    private val shader = RuntimeShader(CLOUDS)
    private val paint = android.graphics.Paint()
    private val had = FloatArray(9) { Float.NaN }
    private val now = FloatArray(9)
    fun draw(scope: DrawScope, sheet: GraphicsLayer, air: Air, drift: Float, dark: Float, day: Float, shown: Float) = with(scope) {
        now[0] = drift; now[1] = air.cloud; now[2] = air.storm; now[3] = dark; now[4] = day; now[5] = shown; now[6] = size.width; now[7] = size.height; now[8] = density
        val same = abs(now[0] - had[0]) < .04f && (1..8).all { now[it] == had[it] }
        if (!same) { now.copyInto(had); paint(sheet, air, drift, dark, day, shown) }
        drawLayer(sheet)
    }

    private fun DrawScope.paint(sheet: GraphicsLayer, air: Air, drift: Float, dark: Float, day: Float, shown: Float) {
        shader.setFloatUniform("uS", size.width / density, size.height / density)
        shader.setFloatUniform("uD", density / SHRINK)
        shader.setFloatUniform("uT", drift)
        shader.setFloatUniform("uA", air.cloud, air.storm, dark, shown)
        shader.setFloatUniform("uDay", day)
        paint.shader = shader
        sheet.compositingStrategy = CompositingStrategy.Offscreen
        sheet.record(IntSize(ceil(size.width / SHRINK).toInt(), ceil(size.height * .62f / SHRINK).toInt())) {
            drawContext.canvas.nativeCanvas.drawRect(0f, 0f, size.width, size.height, paint)
        }
        sheet.pivotOffset = Offset.Zero
        sheet.scaleX = SHRINK
        sheet.scaleY = SHRINK
    }
}

private const val SHRINK = 6f

private const val NOISE = """
float h(float2 p){p=fract(p*float2(123.34,456.21));p+=dot(p,p+45.32);return fract(p.x*p.y);}
float n2(float2 p){float2 i=floor(p);float2 f=fract(p);f=f*f*(3.-2.*f);return mix(mix(h(i),h(i+float2(1.,0.)),f.x),mix(h(i+float2(0.,1.)),h(i+float2(1.,1.)),f.x),f.y);}
"""

private const val CLOUDS = """
uniform float2 uS; uniform float uD; uniform float uT; uniform float4 uA; uniform float uDay;
$NOISE
float f(float2 p){float v=.5*n2(p);p=p*2.03+17.1;v+=.25*n2(p);p=p*2.01+9.2;v+=.125*n2(p);p=p*2.02+3.7;v+=.0625*n2(p);return v/.9375;}
half4 main(float2 xy){
  float2 u=xy/uD/uS.x;
  float2 q=float2(u.x*1.9-uT*.012,u.y*3.4);
  float2 w=float2(f(q*.8+abs(uT)*.004),f(q*.8+5.2))-.5;
  float need=mix(.66,.30,uA.x);
  float body=smoothstep(need,need+.26,f(q+w*.9));
  // Light comes from above: where more cloud lies overhead, the under side is greyer.
  float over=smoothstep(need,need+.34,f(q+w*.9+float2(-.10,-.34)));
  float y=xy.y/uD/uS.y;
  float fade=1.-smoothstep(mix(.20,.34,uA.x),.60,y);
  float a=body*fade*mix(.50,.86,uA.x)*mix(1.,.62,uA.z)*uA.w;
  float3 lit=mix(mix(float3(1.,.99,.97),float3(.86,.87,.89),uA.y),mix(float3(.46,.48,.53),float3(.34,.36,.41),uA.y),uA.z);
  float3 under=mix(mix(float3(.85,.85,.86),float3(.70,.72,.76),max(uA.y,uA.x*.4)),mix(float3(.30,.32,.37),float3(.21,.23,.28),uA.y),uA.z);
  float3 c=mix(lit,under,over)*mix(.94,1.,uDay);
  return half4(half3(c*a),half(a));
}
"""

/** The wet window and the wet floor, laid over the finished page. */
internal class WetGlass {
    private val shader: RuntimeShader? = if (lensShaderSupported && Build.VERSION.SDK_INT >= 33) RuntimeShader(WET) else null

    /** [dry] is the lens over the soil: its middle, half width and height, and corner. [foot] is where the pots stand; no words lie between [quietTop] and [quietBottom], so most drops land there. All in pixels. */
    fun effect(size: Size, density: Float, air: Air, seed: Float, drops: Float, clock: Float, foot: Float, quietTop: Float, quietBottom: Float, amount: Float, moving: Boolean, dry: FloatArray): androidx.compose.ui.graphics.RenderEffect? {
        val s = shader
        if (s == null || Build.VERSION.SDK_INT < 33 || air.rain * amount < .01f || size.minDimension < 1f) return null
        s.setFloatUniform("uS", size.width / density, size.height / density)
        s.setFloatUniform("uD", density)
        s.setFloatUniform("uT", clock)
        s.setFloatUniform("uW", air.rain, amount * min(1f, air.rain * 5f), if (moving) 1f else 0f)
        s.setFloatUniform("uSeed", seed)
        s.setFloatUniform("uDrops", drops * amount * min(1f, air.rain * 5f), air.push * .34f)
        s.setFloatUniform("uFoot", foot / density)
        s.setFloatUniform("uFew", 1f - .45f * air.storm)
        s.setFloatUniform("uDry", dry[0] / density, dry[1] / density, dry[2] / density, dry[3] / density)
        s.setFloatUniform("uDryR", dry[4] / density)
        s.setFloatUniform("uQ", quietTop / density, quietBottom / density)
        return RenderEffect.createRuntimeShaderEffect(s, "page").asComposeRenderEffect()
    }
}

/*
 * A drop is a small lens: what stands behind it appears in it small and upside down, darker along its upper edge where it shows
 * the floor, bright along the lower one where it shows the sky. No two have one outline: each is an uneven blob, heavier below,
 * often run together with a smaller one, and they gather in patches. [uSeed] makes every pot and every visit different, and
 * [uDrops] holds how much of them shows and how far the wind pushes them aside. Distances in dp.
 */
private const val WET = """
uniform float2 uS; uniform float uD; uniform float uT; uniform float3 uW; uniform float uFoot; uniform float2 uQ; uniform float uSeed; uniform float2 uDrops; uniform float uFew; uniform float4 uDry; uniform float uDryR;
uniform shader page;
$NOISE
float3 at(float2 p){return float3(page.eval(clamp(p,float2(1.),uS-1.)*uD).rgb);}
float room(float y){return mix(.10,1.,smoothstep(uQ.x-10.,uQ.x+40.,y)*(1.-smoothstep(uQ.y-30.,uQ.y+10.,y)));}
// One blob around 0, its edge near length 1: an uneven outline, narrow above and heavy below. xy keeps the direction from its middle.
float2 blob(float2 q,float a,float rough){
  q.x/=mix(.74,1.10,smoothstep(-1.1,.7,q.y));
  float l=length(q);
  float2 e=q/max(l,.001);
  float edge=1.+rough*(n2(e*1.15+a*31.+4.)-.5)+rough*.45*(n2(e*2.7+a*57.+9.)-.5);
  return q/edge;
}
// xy: place inside the drop (edge at length 1), z: its radius, 0 when there is none.
float3 bead(float2 p,float cell,float seed,float life,float many,float rough){
  seed+=uSeed;
  float2 id=floor(p/cell);
  float a=h(id+seed);
  float w=uT/(life*(.8+.4*a))+a*7.;
  float k=floor(w); float t=w-k;
  // Most of the window is dry: two cheap questions settle that before anything is worked out. Room and crowd never pass 1.5 together.
  float keep=h(id+seed*2.+k*1.3);
  if(keep>many*1.5)return float3(0.);
  float2 r=float2(h(id*1.7+seed+k*3.1),h(id*2.3+seed+k*5.7+11.));
  float big=.07+.17*r.x*r.x*r.y+.05*r.y;
  // The bigger the drop, the nearer it keeps to the middle of its cell, so none is ever cut off at an edge.
  float2 c=(id+.5+(r-.5)*(.92-3.4*big))*cell;
  float s=cell*big*smoothstep(0.,.035,t)*(1.-smoothstep(.72,1.,t));
  // No outline, not even of two drops run together, reaches further than 2.05 radii.
  float2 far=p-c;
  if(s<.3||dot(far,far)>4.41*s*s)return float3(0.);
  // They gather: some patches of the window stay nearly dry.
  float crowd=smoothstep(.30,.72,n2(c*.012+seed*1.3));
  if(keep>many*room(c.y)*mix(.25,1.5,crowd))return float3(0.);
  float2 q=(p-c)/s;
  float2 m=blob(q*float2(1.,mix(.72,1.02,r.y)),a,rough);
  float d=length(m);
  float2 n=m/max(d,.001);
  // A smaller one beside it, already touching: the two share one skin.
  if(r.x>.45){
    float g=a*6.283; float2 o=float2(cos(g),sin(g)*.8)*(.80+.25*r.y);
    float2 m2=blob((q-o)/(.42+.25*r.y),a+.37,rough);
    float d2=length(m2);
    float f=clamp(.5+.5*(d2-d)/.42,0.,1.);
    n=normalize(mix(m2/max(d2,.001),n,f)+.0001);
    d=mix(d2,d,f)-.42*f*(1.-f);
  }
  return float3(n*max(d,0.),s);
}
// A heavy drop that runs down, aslant when the wind pushes it, and leaves a thin broken track above it, in w.
float4 run(float2 p,float many){
  p.x-=uDrops.y*p.y; p+=float2(uSeed*13.,uSeed*7.);
  float2 cell=float2(58.,300.);
  float col=floor(p.x/cell.x); float o=h(float2(col,3.))*300.;
  float2 id=float2(col,floor((p.y+o)/cell.y));
  float a=h(id+41.);
  float w=uT/(7.+5.*a)+a*9.; float k=floor(w); float t=w-k;
  if(h(id+k*2.9+7.)>many)return float4(0.);
  float2 r=float2(h(id+k*1.9),h(id+k*4.1+2.));
  // It waits, gives way, and waits again.
  float go=t+.038*sin(t*25.)*(1.-t);
  float y=id.y*cell.y-o+mix(18.,cell.y-22.,go);
  float base=(col+.5+(r.x-.5)*.45)*cell.x;
  float s=(3.6+3.2*r.y)*smoothstep(0.,.05,t)*(1.-smoothstep(.90,1.,t));
  float2 q=p-float2(base+3.*sin(y*.035+a*9.),y); q.y*=q.y<0.?.58:.95;
  float side=p.x-base-3.*sin(p.y*.035+a*9.);
  float len=y-p.y;
  float track=0.;
  if(len>0.&&abs(side)<s*.62)track=exp(-len/52.)*(1.-smoothstep(s*.25,s*.62,abs(side)))*smoothstep(0.,.05,t)*(1.-smoothstep(.85,1.,t))*smoothstep(.30,.55,n2(float2(p.y*.16,a*40.)));
  track*=side<0.?-1.:1.;
  if(dot(q,q)>3.24*s*s)return float4(0.,0.,0.,track);
  return float4(blob(q/max(s,.01),a,.5),s,track);
}
float3 lens(float3 c,float2 p,float3 b,float m){
  float d=length(b.xy);
  if(b.z<.3||d>1.12||m<.01)return c;
  float2 mid=p-b.xy*b.z;
  float3 i=at(mid-b.xy*b.z*(4.2+3.4*d*d));
  i=mix(i,c,.10);
  i*=1.-.42*smoothstep(.45,1.,d)*smoothstep(-.2,1.,-b.y);
  i+=.30*smoothstep(.55,.95,d)*smoothstep(.1,1.,b.y);
  // The window itself, small in the upper part, softer on small drops.
  float2 g=abs((b.xy-float2(-.30,-.40))*float2(1.,1.35)+float2(b.y*.12,0.));
  i+=mix(.35,.62,smoothstep(1.5,6.,b.z))*(1.-smoothstep(.06,.24,max(g.x,g.y)));
  float e=min(.35,1./max(b.z,.5));
  return mix(c,i,(1.-smoothstep(1.-e,1.+e*.3,d))*m);
}
half4 main(float2 xy){
  float2 p=xy/uD;
  float3 c=at(p);
  float down=p.y-uFoot;
  if(down>0.){
    // The wet floor: the pot stands on its own mirror image, broken a little by the drops that land.
    float2 bend=(float2(n2(float2(p.x*.10,p.y*.32-uT*.9)),n2(float2(p.x*.12+7.,p.y*.30+uT*.7)))-.5)*float2(7.,5.)*(.4+down*.02);
    float3 r=at(float2(p.x+bend.x,uFoot-down*1.05+bend.y));
    float f=uW.y*mix(.30,.52,uW.x)*exp(-down/92.)*smoothstep(0.,5.,down);
    c=mix(c,r,f)+f*.05;
  }
  float much=uDrops.x;
  // The glass over the soil lies on top of the window: it is always dry, so the roots can be read in any weather.
  float2 g0=abs(p-uDry.xy)-uDry.zw+uDryR;
  much*=smoothstep(-.4,.4,length(max(g0,0.))+min(max(g0.x,g0.y),0.)-uDryR);
  if(much<.01)return half4(half3(clamp(c,0.,1.)),1.);
  // A drizzle leaves a few; only a downpour covers the window.
  float many=mix(.05,.40,uW.x*uW.x)*uFew;
  c=lens(c,p,bead(p,19.,3.,9.,many*.75,.38),much);
  c=lens(c,p,bead(p+9.,38.,19.,12.,many,.42),much);
  // Below a real shower there are neither large ones nor runners.
  if(uW.x<.45)return half4(half3(clamp(c,0.,1.)),1.);
  // The large ones only gather when it really pours, and stay smooth: water pulls itself together.
  c=lens(c,p,bead(p+21.,62.,57.,14.,many*.5*smoothstep(.45,.85,uW.x),.34),much);
  float4 g=run(p,uW.z*mix(0.,.45,smoothstep(.45,.95,uW.x)));
  float line=abs(g.w);
  if(line>.01)c=mix(c,at(p+float2(g.w*7.,0.))*1.03,line*.8*much);
  c=lens(c,p,g.xyz,much);
  return half4(half3(clamp(c,0.,1.)),1.);
}
"""
