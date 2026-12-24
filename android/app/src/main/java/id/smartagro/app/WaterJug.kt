package id.smartagro.app

import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.*

/*
 * A glass jug that holds the water of a week. Two renders of the same jug, empty and full, share one camera
 * (design-previews/ikon-2026-12-23/benda.py prints the numbers below); the surface cuts from one to the other.
 */

private const val JUG_X = .4412f        // middle of the water, as a part of the picture
private const val JUG_BASE = .8532f     // the surface when empty
private const val JUG_BRIM = .1957f     // the surface when filled to the brim of the render
private const val JUG_RX = .2941f       // half the width of the surface
private const val JUG_RY = .0578f
internal const val JUG_RATIO = 3.4f / 3.6f

/** How much the jug holds and how far apart its marks stand, so the fullest week still fits under the brim. */
internal fun jugScale(mostMl: Double): Pair<Double, Double> {
    val step = listOf(100.0, 200.0, 250.0, 500.0, 1000.0, 1500.0, 2000.0, 2500.0, 5000.0, 10_000.0, 20_000.0).firstOrNull { mostMl <= it * 4.2 } ?: (ceil(mostMl / 40_000) * 10_000)
    return step * 4.6 to step
}

/** What lies in the water: soft nets of light that wander over the glass, and are gone at the edges. */
private const val CAUSTICS = """
uniform float2 uAt; uniform float2 uSize; uniform float uT; uniform float uLean;
half4 main(float2 xy){
  float2 p=(xy-uAt)/uSize.x*5.2;
  float v=0.;
  for(int i=0;i<3;i++){
    float k=float(i);
    float2 q=float2(p.x*(.8+.2*k)+p.y*(.35-.3*k),p.y*(.7+.12*k)-p.x*.3*k);
    q+=.55*float2(sin(q.y*1.7+uT*.62+k*2.1),cos(q.x*1.5-uT*.5+k*1.3+uLean*3.));
    v+=pow(1.-abs(sin(q.x+sin(q.y*1.2+uT*.4))),5.);
  }
  float2 u=(xy-uAt)/uSize;
  float a=clamp(v*.42,0.,1.)*smoothstep(1.,.72,abs(u.x))*smoothstep(0.,.10,u.y);
  return half4(half3(.80,.95,1.)*a,a)*.34;
}"""

private val GlintLight = Color(0xFFE6F6FA)

/** Everything the jug's surface is drawn from, made once: a net of rings over the round surface, coloured by its slope. */
private class JugSurface {
    val rings = 9
    val spokes = 48
    private val count = (rings + 1) * (spokes + 1)
    val verts = FloatArray(count * 2)
    val colors = IntArray(count)
    private val round = FloatArray((spokes + 1) * 2) { i -> val a = (i / 2) * 2 * PI.toFloat() / spokes; if (i % 2 == 0) cos(a) else sin(a) }
    /** Every shade the water can have, mixed once: 128 steps from deep to light, each in 33 steps of shine. */
    private val shades = Array(128 * 33) { i -> lerp(lerp(Color(0xFF3F7D98), Color(0xFFB9DDE8), i / 33 / 127f), Color.White, i % 33 / 32f).toArgb() and 0xFFFFFF }.toIntArray()
    val order = ShortArray(rings * spokes * 6).also { o ->
        var k = 0
        for (r in 0 until rings) for (s in 0 until spokes) {
            val a = r * (spokes + 1) + s; val b = a + spokes + 1
            for (n in intArrayOf(a, b, a + 1, a + 1, b, b + 1)) o[k++] = n.toShort()
        }
    }
    val paint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)
    val caustics = if (android.os.Build.VERSION.SDK_INT >= 33) android.graphics.RuntimeShader(CAUSTICS) else null

    fun shape(f: JugFluid, cx: Float, cy: Float, rx: Float, ry: Float, alpha: Float) {
        var i = 0
        val cover = (255 * .93f * alpha).roundToInt().coerceIn(0, 255) shl 24
        for (r in 0..rings) for (s in 0..spokes) {
            val q = r / rings.toFloat()
            val x = q * round[s * 2]; val z = q * round[s * 2 + 1]
            verts[i * 2] = cx + x * rx
            verts[i * 2 + 1] = cy + z * ry - f.height(x, z) * rx
            // The slope towards the window at the upper left takes its light, the other side shows the depth.
            val sx = f.height(x + .05f, z) - f.height(x - .05f, z)
            val sz = f.height(x, z + .05f) - f.height(x, z - .05f)
            val light = (.56f - x * .20f - z * .24f + (sx * 5.5f + sz * 4f)).coerceIn(0f, 1f)
            val shine = ((sx * 9f + sz * 6f) - .32f).coerceIn(0f, 1f)
            colors[i++] = shades[(light * 127f).roundToInt() * 33 + (shine * 32f).roundToInt()] or cover
        }
    }
}

/**
 * The thread of water between the top edge of the phone, [above] the jug, and the surface. It narrows as it speeds up, sways
 * a little, and shows what clear water shows: a bright rim on both sides, a lighter heart, and streaks that run down with it.
 */
private fun DrawScope.tapWater(s: JugFluid.Stream, path: Path, cx: Float, cy: Float, rx: Float, ry: Float, above: Float, clock: Float) {
    val top = -above - 12.dp.toPx()
    val end = cy + ry * .1f
    val head = top + (end - top) * s.head
    val tail = top + (end - top) * s.tail
    if (head - tail < 2f) return
    val x = cx + s.x * rx
    val wide = 8.5.dp.toPx()
    val n = 28
    fun half(y: Float): Float {
        val down = ((y - top) / (end - top)).coerceIn(0f, 1f)
        val slim = wide / sqrt(1f + 1.5f * down)
        // Rounded where it begins and ends, like any falling water.
        val lead = ((head - y) / (wide * 1.6f)).coerceIn(0f, 1f); val rear = if (s.tail > 0f) ((y - tail) / (wide * 5f)).coerceIn(0f, 1f) else 1f
        return slim * (1f + .10f * sin(y * .045f - clock * 26f)) * (if (s.head < 1f) sqrt(1f - (1f - lead) * (1f - lead)) else 1f) * sqrt(rear)
    }
    fun mid(y: Float) = x + 1.6.dp.toPx() * sin(y * .012f - clock * 9f) * ((y - top) / (end - top))
    path.rewind()
    for (i in 0..n) { val y = tail + (head - tail) * i / n; if (i == 0) path.moveTo(mid(y) - half(y), y) else path.lineTo(mid(y) - half(y), y) }
    for (i in n downTo 0) { val y = tail + (head - tail) * i / n; path.lineTo(mid(y) + half(y), y) }
    path.close()
    drawPath(path, Brush.horizontalGradient(0f to Color(0xE6FFFFFF), .13f to Color(0xC46FAFC6), .34f to Color(0x4CCDE9F2), .56f to Color(0x5E8FC4D6), .80f to Color(0xD03F7F9A), .92f to Color(0xB05E9DB5), 1f to Color(0xF0F2FBFD), startX = x - wide, endX = x + wide))
    clipPath(path) {
        for (i in 0 until 7) {
            val run = ((clock * (1.5f + .17f * i) + i * .37f) % 1f)
            val y = tail + (head - tail) * run * run
            val at = x + wide * (-.55f + .18f * i)
            drawLine(Color.White, Offset(at, y), Offset(at, y + 34.dp.toPx() * (.4f + run)), 1.4.dp.toPx(), StrokeCap.Round, alpha = .5f)
        }
    }
    if (s.lands) {
        // Where it goes in the surface is torn open: a pale, restless ring.
        for (i in 0 until 3) {
            val g = (clock * 2.2f + i / 3f) % 1f
            drawOval(Color.White, Offset(x - rx * (.08f + .2f * g), end - ry * (.10f + .25f * g)), Size(rx * (.16f + .4f * g), ry * (.2f + .5f * g)), alpha = .55f * (1f - g), style = Stroke(1.4.dp.toPx()))
        }
    }
}

/**
 * The water of [days], in a jug whose marks fit [mostMl]. It runs in from a tap above the phone, and [onDay] tells when
 * the water of a day is in; from then on the jug follows the total. The surface is real: it ripples, leans with the phone,
 * and can be stirred or tapped. Once it lies still nothing is drawn any more.
 */
@Composable internal fun WaterJug(days: List<Double>, mostMl: Double, modifier: Modifier = Modifier, onPour: (Float) -> Unit = {}, onDay: (Int) -> Unit = {}) {
    val p = palette
    val still = LocalReducedMotion.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val haptics = rememberHaptics()
    val empty = ImageBitmap.imageResource(R.drawable.jug_empty)
    val full = ImageBitmap.imageResource(R.drawable.jug_full)
    val (holds, step) = jugScale(mostMl)
    val fluid = remember { JugFluid() }
    val surface = remember { JugSurface() }
    val tilt = rememberTilt(true)
    var frame by remember { mutableLongStateOf(0L) }
    var wakes by remember { mutableIntStateOf(0) }
    // Poured once per visit to the page. Scrolled away and back, the jug simply stands there, full.
    val pours = rememberFirst("Kendi")
    var begun by remember { mutableStateOf(!pours) }
    // How far the jug stands under the top edge of the phone: that is where the tap is.
    var under by remember { mutableFloatStateOf(0f) }
    val tell by rememberUpdatedState(onDay)
    val poured by rememberUpdatedState(onPour)
    val goal by rememberUpdatedState(days)
    fun part(ml: Double) = (ml / holds).toFloat()
    val total = part(days.sum()).coerceIn(0f, .92f)
    LaunchedEffect(days, holds, still) {
        if (still) { fluid.stream = null; fluid.drops.clear(); fluid.fill(total); days.indices.forEach(tell); frame++; begun = true; return@LaunchedEffect }
        if (!begun) {
            begun = true
            if (total > 0f) fluid.stream = JugFluid.Stream(-.08f, .55f, 1.1f + 1.1f * total, total)
            else { days.indices.forEach(tell); poured(1f) }
        } else {
            days.indices.forEach(tell); poured(1f)
            if (fluid.clock == 0f) { fluid.fill(total); frame++; return@LaunchedEffect }
            // Water still in the air belongs to the week before.
            fluid.stream = null
            fluid.drops.clear()
            val more = total - fluid.target
            if (more > .002f) fluid.stream = JugFluid.Stream(-.08f, .45f, .5f + more, more)
            else { fluid.target = total; if (more < 0f) fluid.press(-.5f, 0f, 1.1f, .4f) }
        }
        wakes++
    }
    LaunchedEffect(still, tilt) { if (!still) snapshotFlow { tilt.floatValue }.collect { fluid.lean = it * .16f; if (abs(it) > .01f) wakes++ } }
    LaunchedEffect(still) {
        if (still) return@LaunchedEffect
        snapshotFlow { wakes }.collectLatest {
            var last = 0L
            var heard = 0L
            // The light keeps wandering a little after the water has come to rest, then everything sleeps.
            var idle = 0f
            while (idle < 9f) {
                val now = withInfiniteAnimationFrameNanos { it }
                val dt = if (last == 0L) .016f else (now - last) / 1e9f
                last = now
                val ran = fluid.stream
                if (ran != null && !ran.heard && ran.time > ran.fall - .04f) { ran.heard = true; UiSounds.play(context, if (ran.seconds > 1f) UiSounds.Cue.Pour else UiSounds.Cue.PourShort) }
                fluid.advance(dt, .46f) {
                    if (now - heard > 300_000_000L) { heard = now; UiSounds.play(context, UiSounds.Cue.Ripple); haptics.tick() }
                }
                // Every day fills when the water of that day has gone in.
                if (ran != null) { poured(ran.given); var sum = 0.0; val all = goal.sum().coerceAtLeast(1.0); goal.forEachIndexed { i, ml -> sum += ml; if (sum / all <= ran.given + .001) tell(i) } }
                idle = fluid.calm
                frame = now
            }
        }
    }
    val texts = rememberTextMeasurer()
    val caption = T.caption
    val marks = remember(step, caption) { List(4) { i -> texts.measure(litres(step * (i + 1)).replace(" liter", " L"), caption) } }
    val below = remember { Path() }
    val above = remember { Path() }
    val falling = remember { Path() }
    val touch = if (still) Modifier else Modifier
        .pointerInput(fluid) { detectTapGestures { at ->
            // A tap lets one bead fall where the finger was. It is play: the jug holds no more than before.
            val x = ((at.x - size.width * JUG_X) / (size.width * JUG_RX)).coerceIn(-.75f, .75f)
            if (fluid.drops.size < 6) { fluid.drops += JugFluid.Drop(x, .045f, 0f, 0f, -1); wakes++ }
        } }
        .pointerInput(fluid) { detectHorizontalDragGestures { change, by ->
            change.consume()
            val rx = size.width * JUG_RX
            fluid.stir(((change.position.x - size.width * JUG_X) / rx).coerceIn(-.85f, .85f), by / rx); wakes++
        } }
    val thread = remember { Path() }
    Canvas(modifier.onGloballyPositioned { under = it.positionInRoot().y }.then(touch).clearAndSetSemantics { }) {
        frame // Read here only: a moving surface redraws, it never recomposes.
        val target = IntSize(size.width.roundToInt(), size.height.roundToInt())
        val cx = size.width * JUG_X
        fun y(f: Float) = size.height * (JUG_BASE + (JUG_BRIM - JUG_BASE) * f)
        val f = fluid.level
        // The foot of the jug is round, so the surface is smaller when little water is left.
        val k = (f * 2.42f / .24f).coerceIn(0f, 1f)
        val narrow = .76f + .24f * sqrt(1f - (1f - k) * (1f - k))
        val rx = size.width * JUG_RX * narrow
        val ry = size.height * JUG_RY * narrow
        val cy = y(f)
        val shown = (f / .012f).coerceIn(0f, 1f)
        // Drops on their way, behind the glass once they are inside. They swell, let go and gather speed.
        for (d in fluid.drops) {
            if (d.wait > .16f) continue
            val grown = 1f - (d.wait / .16f).coerceIn(0f, 1f)
            val r = d.size * size.width * JUG_RX * grown
            val x = cx + d.x * rx
            val from = -46.dp.toPx()
            val tip = from + (cy - from) * d.fallen * d.fallen
            falling.drop(x, tip + r * .4f, r)
            withTransform({ scale(1f - .22f * d.fallen, 1f + .45f * d.fallen, Offset(x, tip)) }) {
                drawPath(falling, Brush.linearGradient(listOf(Color(0xFFBFE3ED), Color(0xFF5F9FB8), Color(0xFF3B7893)), Offset(x - r, tip - 2 * r), Offset(x + r, tip + r)))
                drawCircle(Color.White, r * .2f, Offset(x - r * .36f, tip - r * .75f), alpha = .85f)
            }
        }
        if (shown <= 0f) { drawImage(empty, dstSize = target, filterQuality = FilterQuality.Medium); fluid.stream?.let { tapWater(it, thread, cx, cy, rx, ry, under, fluid.clock) } }
        else {
            // The front edge of the living surface parts the full picture from the empty one.
            below.rewind(); above.rewind()
            fun front(u: Float) = cy + ry * sqrt((1f - u * u).coerceAtLeast(0f)) - fluid.height(u, sqrt((1f - u * u).coerceAtLeast(0f))) * rx
            below.moveTo(-1f, front(-1f)); above.moveTo(-1f, front(-1f))
            for (i in 0..56) {
                val u = -cos(i / 56f * PI.toFloat())
                below.lineTo(cx + u * rx, front(u)); above.lineTo(cx + u * rx, front(u))
            }
            below.lineTo(size.width + 1, front(1f)); above.lineTo(size.width + 1, front(1f))
            below.lineTo(size.width + 1, size.height); below.lineTo(-1f, size.height); below.close()
            above.lineTo(size.width + 1, 0f); above.lineTo(-1f, 0f); above.close()
            clipPath(above) { drawImage(empty, dstOffset = IntOffset.Zero, dstSize = target, filterQuality = FilterQuality.Medium) }
            clipPath(below) {
                if (shown < 1f) drawImage(empty, dstSize = target, alpha = 1f - shown, filterQuality = FilterQuality.Medium)
                drawImage(full, dstSize = target, alpha = shown, filterQuality = FilterQuality.Medium)
                val floor = y(0f) + size.height * JUG_RY * .7f
                if (android.os.Build.VERSION.SDK_INT >= 33) surface.caustics?.let { light ->
                    light.setFloatUniform("uAt", cx, cy); light.setFloatUniform("uSize", rx, (floor - cy).coerceAtLeast(1f))
                    light.setFloatUniform("uT", fluid.clock); light.setFloatUniform("uLean", fluid.lean)
                    surface.paint.shader = light
                    drawContext.canvas.nativeCanvas.drawRect(cx - rx, cy, cx + rx, floor, surface.paint)
                    surface.paint.shader = null
                }
                // Bubbles pulled down by a drop, on their way back up.
                for (i in 0 until JugFluid.BEADS) if (fluid.size[i] > 0f && fluid.by[i] < 0f) {
                    val at = Offset(cx + fluid.bx[i] * rx * .9f, cy + ry - fluid.by[i] * rx)
                    if (at.y < floor) { drawCircle(GlintLight, fluid.size[i] * rx, at, alpha = .28f); drawCircle(GlintLight, fluid.size[i] * rx, at, alpha = .8f, style = Stroke(.8.dp.toPx())) }
                }
            }
            surface.shape(fluid, cx, cy, rx, ry, shown)
            drawContext.canvas.nativeCanvas.drawVertices(android.graphics.Canvas.VertexMode.TRIANGLES, surface.verts.size, surface.verts, 0, null, 0, surface.colors, 0, surface.order, 0, surface.order.size, surface.paint)
            // Water climbs the glass a hair: a bright line all round.
            falling.rewind()
            val ring = surface.rings * (surface.spokes + 1)
            for (n in 0..surface.spokes) { val vx = surface.verts[(ring + n) * 2]; val vy = surface.verts[(ring + n) * 2 + 1]; if (n == 0) falling.moveTo(vx, vy) else falling.lineTo(vx, vy) }
            falling.close()
            drawPath(falling, Color.White, alpha = .6f * shown, style = Stroke(1.25.dp.toPx()))
            fluid.stream?.let { tapWater(it, thread, cx, cy, rx, ry, under, fluid.clock) }
            for (i in 0 until JugFluid.BEADS) if (fluid.size[i] > 0f && fluid.by[i] >= 0f) {
                val at = Offset(cx + fluid.bx[i] * rx, cy + fluid.bz[i] * ry - fluid.by[i] * rx); val r = fluid.size[i] * rx
                drawCircle(Color(0xFF6FA9BF), r, at); drawCircle(Color.White, r * .38f, at - Offset(r * .3f, r * .35f), alpha = .9f)
            }
        }
        // Marks etched in the glass: ink over air, pale over water.
        marks.forEachIndexed { i, text ->
            val at = (step * (i + 1) / holds).toFloat()
            // At the very edge the surface narrows to a point, so a mark and the water meet at one height, not at the front or the back.
            val u = -.97f
            val my = y(at) + size.height * JUG_RY * sqrt(1f - u * u)
            val wet = my > cy + ry
            val ink = if (wet || p.dark) Color(0xFFFFF6EA) else p.ink
            val x = cx + u * size.width * JUG_RX
            drawLine(ink, Offset(x, my), Offset(x + 14.dp.toPx(), my + 2.5.dp.toPx()), 1.5.dp.toPx(), StrokeCap.Round, alpha = .75f)
            drawText(text, ink, Offset(x + 19.dp.toPx(), my + 2.dp.toPx() - text.size.height / 2f), alpha = .85f)
        }
    }
}
