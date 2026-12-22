package id.smartagro.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalTime
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/**
 * What Nagi and Ritsu are doing on Welcome, shared by the garden, Ritsu and the Nagi that AuthFlow draws over it: now and
 * then they look at each other, and Ritsu waters the sprout beside him (a tap on Ritsu asks him to). Calm by design: one
 * small act every 5 to 9 s, eased, nothing sprung, nothing blinking.
 */
@Stable internal class WelcomeBeat {
    var nagiLook by mutableStateOf<Float?>(null)
    var ritsuLook by mutableStateOf<Float?>(null)
    var nagiFace by mutableStateOf(Face.Neutral)
    var ritsuFace by mutableStateOf(Face.Neutral)
    /** Where a finger last touched the garden, for Nagi to look at (-1 left of him, 1 right). */
    var noticed by mutableStateOf<Float?>(null)
    /** 0 to 1 while the drops fall from Ritsu to the sprout. */
    val drops = Animatable(0f)
    /** The watered sprout: a seedling at .3, its flower open at 1. */
    val growth = Animatable(.3f)
    /** The watered sprout perking up as the water lands. */
    val perk = Animatable(0f)
    val asks = Channel<Unit>(Channel.CONFLATED)

    fun rest() { nagiLook = null; ritsuLook = null; nagiFace = Face.Neutral; ritsuFace = Face.Neutral }

    suspend fun glance() { nagiLook = .9f; ritsuLook = -.9f; delay(1_500); rest() }

    suspend fun water() = coroutineScope {
        ritsuLook = 1f; ritsuFace = Face.Focus; nagiLook = 1f
        delay(350)
        drops.snapTo(0f)
        launch {
            delay(800)
            growth.animateTo((growth.value + .24f).coerceAtMost(1f), tween(900, easing = Motion.Emphasized))
        }
        launch { delay(800); perk.animateTo(1f, tween(220, easing = FastOutSlowInEasing)); perk.animateTo(0f, spring(1f, Spring.StiffnessVeryLow)) }
        drops.animateTo(1f, tween(1_300, easing = LinearEasing))
        ritsuFace = Face.Happy; nagiFace = Face.Happy
        delay(1_200)
        rest()
    }
}

/** The beat runs only while Welcome is the page in front, and never under reduced motion. */
@Composable internal fun rememberWelcomeBeat(running: Boolean): WelcomeBeat {
    val beat = remember { WelcomeBeat() }
    LaunchedEffect(running) {
        beat.rest()
        beat.drops.snapTo(0f)
        if (!running) { beat.growth.snapTo(1f); return@LaunchedEffect }
        try {
            delay(2_400)   // after the entrance
            while (true) {
                val asked = withTimeoutOrNull(Random.nextLong(5_000, 9_000)) { beat.asks.receive() } != null
                if (asked || Random.nextBoolean()) beat.water() else beat.glance()
            }
        } finally { beat.rest() }
    }
    return beat
}

private class Sprout(val layer: Int, val x: Float, val size: Float)
private val SPROUTS = listOf(Sprout(0, .30f, .7f), Sprout(0, .74f, .75f), Sprout(1, .09f, 1f), Sprout(1, .24f, .85f),
    Sprout(1, .86f, 1f), Sprout(2, .04f, 1.15f), Sprout(2, .95f, 1.1f))
// Each hill: its base and amplitude above the bottom (dp), the waves across the width, and their phase. In dp from the bottom,
// so the hills sit at the same height behind Nagi whatever space the screen leaves the garden.
private val HILLS = arrayOf(floatArrayOf(92f, 30f, 1.1f, .15f), floatArrayOf(60f, 20f, .8f, .55f), floatArrayOf(24f, 12f, 1.3f, .3f))
private fun ridge(layer: Int, x: Float, w: Float, h: Float, dp: Float): Float {
    val (base, amp, waves, phase) = HILLS[layer]
    return h - (base + amp * (.5f + .5f * sin(2f * PI.toFloat() * (x / w * waves + phase)))) * dp
}

/**
 * Welcome's small garden behind Nagi and Ritsu: soft hills with sprouts that sway in a slow breeze, two clouds crossing in
 * about a minute and a half, and the sun (or the moon and a few still stars) where it really is at this hour. Everything is
 * drawn from the palette, so it sits on the canvas in both appearances, and every moving value is read in the draw phase
 * only. A tap leans the nearest sprout and Nagi looks that way.
 *
 * The canvas is the size of the row the pair stands in, and the garden reaches [above] px further up, into the free space
 * over the row: the row keeps its own height (Nagi never shrinks with large text), and the sky takes whatever is left.
 */
@Composable internal fun WelcomeGarden(beat: WelcomeBeat, above: () -> Float = { 0f }, modifier: Modifier = Modifier) {
    val p = palette
    val still = LocalReducedMotion.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    // One clock for the whole garden. 90 s per lap; cloud speeds and sway counts are whole multiples of the lap, so the
    // wrap from 1 back to 0 lands every element exactly where it was.
    val clock = if (still) null else rememberInfiniteTransition(label = "Kebun")
        .animateFloat(0f, 1f, infiniteRepeatable(tween(90_000, easing = LinearEasing)), label = "Waktu kebun")
    val kicks = remember { List(SPROUTS.size) { Animatable(0f) } }
    val hour = remember { LocalTime.now().let { it.hour + it.minute / 60f } }
    val notice = remember { arrayOf<Job?>(null) }
    val hillPath = remember { Path() }
    val moon = remember { arrayOf(Path(), Path(), Path()) } // disc, shadow, crescent: reused every frame
    Canvas(modifier.pointerInput(still) {
        detectTapGestures { tap ->
            val w = size.width.toFloat()
            val h = size.height + above()
            val at = tap + Offset(0f, above())
            val i = SPROUTS.indices.minBy { val s = SPROUTS[it]; abs(s.x * w - at.x) + abs(ridge(s.layer, s.x * w, w, h, 1.dp.toPx()) - at.y) }
            val side = if (at.x < SPROUTS[i].x * w) 1f else -1f
            haptics.tick()
            scope.launch {
                if (!still) kicks[i].animateTo(side, tween(220, easing = FastOutSlowInEasing))
                kicks[i].animateTo(0f, spring(1f, Spring.StiffnessVeryLow))
            }
            notice[0]?.cancel()
            // Nagi stands left of the row's middle (his 212 dp beside Ritsu and the sprout): 48 dp left of center.
            notice[0] = scope.launch { beat.noticed = if (at.x < w / 2 - 48.dp.toPx()) -1f else 1f; delay(1_400); beat.noticed = null }
        }
    }) {
        val lift = above()
        if (lift == 0f) garden(this@Canvas.size.width, size.height, clock?.value ?: 0f, kicks, hour, p, hillPath, moon)
        else translate(0f, -lift) { garden(this@Canvas.size.width, size.height + lift, clock?.value ?: 0f, kicks, hour, p, hillPath, moon) }
    }
}

internal fun meadowForeground(p: Palette): Color {
    val base = if (p.dark) lerp(p.canvas, p.water, .1f) else p.canvas
    return lerp(base, p.leaf, if (p.dark) .3f else .42f)
}

private fun DrawScope.garden(w: Float, h: Float, t: Float, kicks: List<Animatable<Float, *>>, hour: Float, p: Palette, hillPath: Path, moonPaths: Array<Path>) {
    val dp = 1.dp.toPx()
    val sky = (h - 110.dp.toPx()).coerceAtLeast(36.dp.toPx())
    // The dark appearance is always a real night (Maliq 12 Des: it read as an eclipse): a deep blue sky that fades in
    // from the canvas above (no edge) and back into it where the hills begin. Light keeps the real hour.
    val day = hour in 6f..18f && !p.dark
    if (p.dark) drawRect(Brush.verticalGradient(0f to Color.Transparent, .3f to lerp(p.canvas, p.water, .28f),
        .75f to lerp(p.canvas, p.water, .1f), 1f to Color.Transparent), size = Size(w, sky + 60.dp.toPx()))
    drawRect(Brush.verticalGradient(0f to Color.Transparent, 1f to p.soft.copy(alpha = if (p.dark) .5f else .75f)), size = Size(w, h))

    // The sun crosses from 6 to 18, low and warm at its ends; the moon crosses the night (high on the right when the
    // dark appearance brings night in the daytime).
    val f = when { day -> (hour - 6f) / 12f; hour in 6f..18f -> .68f; else -> ((hour + 6f) % 24f) / 12f }
    val arc = sin(PI.toFloat() * f)
    val sunTop = 34.dp.toPx().coerceAtMost(sky)
    val c = Offset(w * (.12f + .76f * f), sky - (sky - sunTop) * arc)
    if (day) {
        val low = (1f - arc / .4f).coerceIn(0f, 1f)
        val sun = lerp(lerp(p.sun, p.raised, if (p.dark) .2f else .55f), p.warn, .25f * low)
        drawCircle(Brush.radialGradient(listOf(sun.copy(alpha = .38f), Color.Transparent), c, 54.dp.toPx()), 54.dp.toPx(), c)
        drawCircle(sun, 13.dp.toPx(), c)
    } else {
        val moon = if (p.dark) lerp(p.ink, p.sun, .14f) else lerp(p.tertiary, p.canvas, .25f)
        // Stars; in the dark appearance twice as many, and every third one breathes, slowly (15 s, never a blink).
        for (i in 0 until if (p.dark) 18 else 9) {
            val sx = ((i * 37 + 11) % 100) / 100f * w
            val sy = 14.dp.toPx() + ((i * 53 + 7) % 100) / 100f * (sky - 40.dp.toPx()).coerceAtLeast(1f)
            val breath = if (p.dark && i % 3 == 0) .5f + .5f * sin(2f * PI.toFloat() * (t * 6f + i * .37f)) else .5f
            drawCircle(moon.copy(alpha = if (p.dark) .3f + .45f * breath else .5f), (if (i % 3 == 0) 1.6f else 1.1f).dp.toPx(), Offset(sx, sy))
        }
        // Moonlight first, then only the lit crescent (the disc minus its shadow), so nothing dark ever covers the glow.
        val r = 11.dp.toPx()
        drawCircle(Brush.radialGradient(listOf(moon.copy(alpha = if (p.dark) .22f else .14f), Color.Transparent), c, r * 4f), r * 4f, c)
        val (disc, shadow, crescent) = moonPaths
        disc.reset(); disc.addOval(Rect(c, r))
        shadow.reset(); shadow.addOval(Rect(c + Offset(r * .48f, -r * .28f), r * .9f))
        crescent.reset(); crescent.op(disc, shadow, PathOperation.Difference)
        drawPath(crescent, moon)
    }

    // Two clouds; the far one crosses at half the speed of the near one.
    val cloud = if (p.dark) lerp(p.raised, p.water, .18f).copy(alpha = .42f) else p.raised.copy(alpha = .9f)
    listOf(floatArrayOf(.06f, .22f, 1f, 1.4f), floatArrayOf(.6f, .42f, .72f, 2.8f)).forEach { (x0, y, s, laps) ->
        val cw = w * .3f * s
        val x = ((x0 + t * laps) % 1.4f - .2f) * w
        val cy = 16.dp.toPx() + (sky - 16.dp.toPx()).coerceAtLeast(1f) * y
        drawCircle(cloud, cw * .2f, Offset(x + cw * .2f, cy))
        drawCircle(cloud, cw * .27f, Offset(x + cw * .45f, cy - cw * .09f))
        drawCircle(cloud, cw * .18f, Offset(x + cw * .72f, cy + cw * .02f))
        drawRoundRect(cloud, Offset(x + cw * .02f, cy), Size(cw * .9f, cw * .2f), CornerRadius(cw * .1f))
    }

    // Hills back to front, each with its sprouts swaying in the same slow breeze (18 sways a lap: 5 s each).
    val ground = if (p.dark) lerp(p.canvas, p.water, .1f) else p.canvas
    val hillInk = listOf(lerp(ground, p.leaf2, if (p.dark) .16f else .22f), lerp(ground, p.leaf2, if (p.dark) .24f else .34f),
        meadowForeground(p))
    for (layer in 0..2) {
        hillPath.reset()
        hillPath.moveTo(0f, h)
        for (k in 0..48) { val x = w * k / 48f; hillPath.lineTo(x, ridge(layer, x, w, h, dp)) }
        hillPath.lineTo(w, h); hillPath.close()
        drawPath(hillPath, hillInk[layer])
        SPROUTS.forEachIndexed { i, s ->
            if (s.layer != layer) return@forEachIndexed
            val x = s.x * w
            val angle = sin(2f * PI.toFloat() * (t * 18f + i * .137f)) * 3f + kicks[i].value * 16f
            val fade = (2 - layer) * .22f
            sprout(Offset(x, ridge(layer, x, w, h, dp) + 2.dp.toPx()), s.size, 1f, angle,
                lerp(p.leaf, hillInk[layer], fade), lerp(p.leaf2, hillInk[layer], fade), lerp(p.leaf, hillInk[layer], fade + .1f))
        }
    }

    // Fireflies over the meadow at night: warm, slow drifts (30 s a loop), each glowing softly. Drawn last so the hills
    // never hide them; two faint rings instead of a per-frame brush.
    if (p.dark) for (i in 0 until 5) {
        val ph = i * .21f
        val fx = w * (.14f + .18f * i + .05f * sin(2f * PI.toFloat() * (t * 3f + ph)))
        val fy = sky + (16f + 15f * (i % 3)) * dp + 8f * dp * sin(2f * PI.toFloat() * (t * 4f + ph * 1.7f))
        val glow = .55f + .45f * sin(2f * PI.toFloat() * (t * 5f + ph * 2.3f))
        drawCircle(p.sun.copy(alpha = .12f * glow), 10f * dp, Offset(fx, fy))
        drawCircle(p.sun.copy(alpha = .24f * glow), 5f * dp, Offset(fx, fy))
        drawCircle(lerp(p.sun, p.ink, .45f).copy(alpha = .7f + .3f * glow), 2f * dp, Offset(fx, fy))
    }
}

/** A stem and two leaves from [base] (and a small flower at the top once [grown] passes .9), turned [angle] degrees. */
private fun DrawScope.sprout(base: Offset, scale: Float, grown: Float, angle: Float, stem: Color, leafA: Color, leafB: Color, flower: Color? = null,
                             heart: Color? = null) {
    val u = 1.dp.toPx() * scale
    rotate(angle, base) {
        val top = Offset(base.x, base.y - (8f + 12f * grown) * u)
        drawLine(stem, base, top, 2.2f * u, StrokeCap.Round)
        val len = (5f + 5f * grown) * u
        rotate(-32f, top) { drawOval(leafA, Offset(top.x, top.y - len * .22f), Size(len, len * .44f)) }
        rotate(212f, top) { drawOval(leafB, Offset(top.x, top.y - len * .22f), Size(len, len * .44f)) }
        if (flower != null && heart != null && grown > .9f) {
            val k = ((grown - .9f) / .1f).coerceIn(0f, 1f)
            val bud = top + Offset(0f, -2.5f * u)
            for (j in 0 until 5) {
                val a = 2f * PI.toFloat() * j / 5f
                drawCircle(flower, 2.4f * u * k, bud + Offset(kotlin.math.cos(a) * 2.6f * u * k, sin(a) * 2.6f * u * k))
            }
            drawCircle(heart, 1.6f * u * k, bud)
        }
    }
}

/**
 * The sprout beside Ritsu, which he waters: three drops leave his side in an arc and land on it, it perks up and grows a
 * little, and after a few waterings it flowers. The drops are drawn past the left of this small canvas, from Ritsu.
 */
@Composable internal fun WaterSprout(beat: WelcomeBeat, modifier: Modifier = Modifier) {
    val p = palette
    Canvas(modifier) {
        val g = beat.growth.value
        val base = Offset(size.width * .5f, size.height - 3.dp.toPx())
        drawOval(p.soilWet.copy(alpha = .8f), Offset(base.x - 10.dp.toPx(), base.y - 3.dp.toPx()), Size(20.dp.toPx(), 6.dp.toPx()))
        sprout(base, 1.15f, g, -6f * beat.perk.value, p.leaf, p.leaf2, p.leaf, p.raised, p.sun)
        val d = beat.drops.value
        if (d > 0f && d < 1f) {
            val from = Offset(-8.dp.toPx(), size.height - 46.dp.toPx())
            val to = Offset(base.x - 2.dp.toPx(), base.y - (10f + 12f * g).dp.toPx())
            for (i in 0 until 3) {
                val q = ((d - i * .18f) / .64f).coerceIn(0f, 1f)
                if (q <= 0f || q >= 1f) continue
                val at = Offset(from.x + (to.x - from.x) * q, from.y + (to.y - from.y) * q * q - 10.dp.toPx() * sin(PI.toFloat() * q))
                drawCircle(p.water.copy(alpha = minOf(1f, q * 6f, (1f - q) * 6f)), 2.6.dp.toPx(), at)
            }
        }
    }
}
