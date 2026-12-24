package id.smartagro.app

import androidx.compose.animation.core.withInfiniteAnimationFrameNanos
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.roundToInt
import android.content.res.Resources
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Paint
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min

/*
 * The pot and the piece of clear glass in front of it (plan 2026-12-23). Through the glass the wall of the pot is gone and
 * the soil shows, wet up to the measured moisture. The page and the pots are ordinary drawing; only the glass itself runs
 * a shader (Android 13+). Older phones get a clear window without the bending. Nothing here draws while nothing moves.
 */

/** The page's colour: one hue per pot, light at the top left where the window is. */
@androidx.compose.runtime.Immutable class Ground internal constructor(val top: Color, val bottom: Color, val darkTop: Color, val darkBottom: Color) {
    /** For pages that are read: the same light at the top as behind the pot, but it settles into warm paper instead of deepening,
     *  so small pots, words and glass stand clear of it (Maliq 2026-12-23). */
    internal val reading: Ground by lazy { Ground(top, lerp(bottom, Color(0xFFFFFAF3), .93f), lerp(darkTop, Color(0xFF1C140F), .45f), Color(0xFF15100C)) }
    companion object {
        val Terakota = Ground(Color(0xFFF9E6D5), Color(0xFFE3A37B), Color(0xFF40241A), Color(0xFF170B07))
        val Seladon = Ground(Color(0xFFEEF0E0), Color(0xFFB9C9A4), Color(0xFF26352A), Color(0xFF0D1610))
        val Biru = Ground(Color(0xFFEAF0F4), Color(0xFFA4BFD6), Color(0xFF243443), Color(0xFF0B131B))
        val Gandum = Ground(Color(0xFFFAF0DC), Color(0xFFDFBF88), Color(0xFF3A2C18), Color(0xFF150F07))
        val Mawar = Ground(Color(0xFFF9E8E3), Color(0xFFDDAA9E), Color(0xFF3F2420), Color(0xFF170B0A))
    }
}

/** Three pictures of one pot: closed, cut open with dry soil, and cut open with wet soil. [lo] and [hi] are the soil's floor and top in the picture. */
internal class PotArt(@DrawableRes val closed: Int, @DrawableRes val dry: Int, @DrawableRes val wet: Int, val lo: Float, val hi: Float, val ground: Ground) {
    /** From the middle of the soil down to the pot's foot, in picture units. */
    val foot get() = (FOOT - (lo + hi) / 2) * PIC_H

    companion object {
        /** The picture spans 4.4 by 4.9 units; a unit is about half a pot's width. */
        const val PIC_W = 4.4f
        const val PIC_H = 4.9f
        const val FOOT = .908f
        val Cabai = PotArt(R.drawable.pot_cabai_closed, R.drawable.pot_cabai_dry, R.drawable.pot_cabai_wet, .8837f, .5503f, Ground.Terakota)
        val Bawang = PotArt(R.drawable.pot_bawang_closed, R.drawable.pot_bawang_dry, R.drawable.pot_bawang_wet, .8857f, .6794f, Ground.Seladon)
        val Berbunga = PotArt(R.drawable.pot_berbunga_closed, R.drawable.pot_berbunga_dry, R.drawable.pot_berbunga_wet, .8857f, .6702f, Ground.Biru)

        // The six rendered later stand in the same bowl (`design-previews/app-kaca/blender/bentuk.py`), so their soil sits at one height.
        private fun bowl(@DrawableRes closed: Int, @DrawableRes dry: Int, @DrawableRes wet: Int, ground: Ground) = PotArt(closed, dry, wet, .8857f, .6794f, ground)
        val Perdu = bowl(R.drawable.pot_perdu_closed, R.drawable.pot_perdu_dry, R.drawable.pot_perdu_wet, Ground.Gandum)
        val DaunLebar = bowl(R.drawable.pot_lebar_closed, R.drawable.pot_lebar_dry, R.drawable.pot_lebar_wet, Ground.Seladon)
        val DaunTegak = bowl(R.drawable.pot_tegak_closed, R.drawable.pot_tegak_dry, R.drawable.pot_tegak_wet, Ground.Gandum)
        val Menjuntai = bowl(R.drawable.pot_juntai_closed, R.drawable.pot_juntai_dry, R.drawable.pot_juntai_wet, Ground.Terakota)
        val Berdaging = bowl(R.drawable.pot_daging_closed, R.drawable.pot_daging_dry, R.drawable.pot_daging_wet, Ground.Mawar)
        val Anggrek = bowl(R.drawable.pot_anggrek_closed, R.drawable.pot_anggrek_dry, R.drawable.pot_anggrek_wet, Ground.Mawar)

        val Peoni = bowl(R.drawable.pot_peoni_closed, R.drawable.pot_peoni_dry, R.drawable.pot_peoni_wet, Ground.Mawar)

        /** By species number, as in [SpeciesCatalog]. */
        fun of(speciesId: Int) = when (speciesId) {
            1 -> Cabai; 2 -> Bawang; 3 -> Anggrek; 4 -> Peoni
            101 -> Perdu; 102 -> DaunLebar; 103 -> DaunTegak; 104 -> Menjuntai; 105 -> Berdaging
            else -> Berbunga
        }
    }
}

/** One pot on the stage. [level] is read while drawing: the water in the soil, 0..1, or null when nothing measures it. */
internal class LensPot(val id: String, val art: PotArt, val level: () -> Float?)

internal class PotPictures(val closed: ImageBitmap, val dry: ImageBitmap, val wet: ImageBitmap) {
    private fun shader(image: ImageBitmap) = BitmapShader(image.asAndroidBitmap(), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
        // Inside a runtime shader the paint's own filter flag is not used: without this the bent roots are jagged.
        if (Build.VERSION.SDK_INT >= 33) filterMode = BitmapShader.FILTER_MODE_LINEAR
    }
    val closedShader by lazy { shader(closed) }
    val dryShader by lazy { shader(dry) }
    val wetShader by lazy { shader(wet) }
}

internal val lensShaderSupported: Boolean get() = Build.VERSION.SDK_INT >= 33 && Build.FINGERPRINT != "robolectric"

// The pot in view and its neighbours; about 16 MB each.
private val pictures = LruCache<Int, PotPictures>(4)

private fun load(res: Resources, art: PotArt): PotPictures = pictures[art.closed] ?: run {
    val options = BitmapFactory.Options().apply {
        inScaled = false
        if (Build.FINGERPRINT != "robolectric") inPreferredConfig = android.graphics.Bitmap.Config.HARDWARE
    }
    fun image(@DrawableRes id: Int) = requireNotNull(BitmapFactory.decodeResource(res, id, options)).asImageBitmap()
    PotPictures(image(art.closed), image(art.dry), image(art.wet)).also { pictures.put(art.closed, it) }
}

private val closedPots = LruCache<Int, ImageBitmap>(12)

/** The closed pot alone at half its size, for lists and pickers. */
@Composable internal fun rememberClosedPot(art: PotArt): ImageBitmap? {
    val res = LocalContext.current.resources
    return produceState(closedPots[art.closed], art) {
        value = closedPots[art.closed] ?: withContext(Dispatchers.IO) {
            val options = BitmapFactory.Options().apply { inScaled = false; inSampleSize = 2 }
            requireNotNull(BitmapFactory.decodeResource(res, art.closed, options)).asImageBitmap().also { closedPots.put(art.closed, it) }
        }
    }.value
}

/** Decoded away from the main thread; null until then. */
@Composable internal fun rememberPotPictures(art: PotArt?): PotPictures? {
    val res = LocalContext.current.resources
    return produceState(art?.let { pictures[it.closed] }, art) {
        value = art?.let { pictures[it.closed] ?: withContext(Dispatchers.IO) { load(res, it) } }
    }.value
}

/** Critically damped, settling in about [seconds]. */
internal fun settle(seconds: Float): AnimationSpec<Float> = (6.283f / seconds).let { spring(dampingRatio = 1f, stiffness = it * it, visibilityThreshold = .0005f) }

/** Everything on the stage that moves. All of it is read while drawing, never in composition. */
@Stable internal class LensStage(page: Int, open: Boolean) {
    /** Which pot stands in the middle; halfway between two while a finger drags. */
    val page = Animatable(page.toFloat())
    /** 0 on Hari ini, 1 in Rincian. */
    val open = Animatable(if (open) 1f else 0f)
    /** How far a back gesture has already closed Rincian, 0..1. */
    var closing by mutableFloatStateOf(0f)
    val press = Animatable(0f)
    /** The drop on its way from the button to the glass. */
    val drop = Animatable(0f)
    /** How deep the new water has sunk, and in which pot. */
    val soak = Animatable(0f)
    var soaking by mutableStateOf<String?>(null)
    fun soakOf(pot: LensPot) = if (pot.id == soaking) soak.value else 0f
    val show = Animatable(0f)

    // Measured from the real words, so large text never runs into the pot. In pixels.
    var titleBottom by mutableFloatStateOf(0f)
    var backBottom by mutableFloatStateOf(0f)
    var homeRow by mutableFloatStateOf(0f)
    var detailRow by mutableFloatStateOf(0f)
    var rowHeight by mutableFloatStateOf(0f)
    /** The centre of the watering button, from the left edge and from the row's bottom. */
    var button by mutableStateOf(Offset.Zero)
    var scroll: () -> Int = { 0 }

    val opened get() = (open.value * (1f - .4f * closing)).coerceIn(0f, 1f)

    suspend fun toPage(to: Int, still: Boolean, velocity: Float = 0f) { page.animateTo(to.toFloat(), if (still) snap() else settle(.62f), velocity) }
    suspend fun setOpen(to: Boolean, still: Boolean) {
        if (closing > 0f) { open.snapTo(opened); closing = 0f }
        open.animateTo(if (to) 1f else 0f, if (still) snap() else settle(.72f))
    }
}

/** Where things stand for one frame, in pixels. */
internal class LensFrame(val centre: Offset, val half: Size, val radius: Float, val unit: Float, val apart: Float, private val stage: LensStage, private val size: Size,
                         private val foot: Float, private val inGlass: Float, private val density: Float, private val open: Float) {
    fun potX(i: Int) = size.width / 2 + (i - stage.page.value) * apart
    fun potY(art: PotArt) = lerp(foot - art.foot * unitHome, inGlass - art.foot * unitOpen, open)
    var unitHome = unit
    var unitOpen = unit
}

internal fun LensStage.frame(size: Size, density: Float, arts: List<PotArt>): LensFrame {
    val r = opened
    val w = size.width
    val gap = 16f * density
    val foot = homeRow - rowHeight - gap
    val unitHome = max(46f * density, min((foot - titleBottom - 4f * density) / 4.02f, w * .268f))
    val halfH = max(70f * density, (detailRow - rowHeight - gap - backBottom - 18f * density) / 2)
    val halfW = min(w / 2 - gap, halfH * 1.45f)
    val openY = backBottom + gap + halfH
    val unitOpen = min(halfH * 2 * .70f / 1.24f, halfW * 2 / 2.05f)
    val at = page.value.coerceIn(0f, (arts.size - 1).coerceAtLeast(0).toFloat())
    val a = floor(at).toInt().coerceIn(0, (arts.size - 1).coerceAtLeast(0))
    val b = min(a + 1, arts.size - 1).coerceAtLeast(0)
    val homeY = foot - lerp(arts.getOrNull(a)?.foot ?: 0f, arts.getOrNull(b)?.foot ?: 0f, at - a) * unitHome
    val breath = 1f + .035f * press.value
    val half = Size(lerp(unitHome * .80f, halfW, r) * breath, lerp(unitHome * .74f, halfH, r) * breath)
    val unit = lerp(unitHome, unitOpen, r)
    return LensFrame(Offset(w / 2, lerp(homeY, openY, r) - scroll()), half, min(min(half.width, half.height), lerp(unitHome * .56f, 46f * density, r)), unit,
        max(w * .77f, unitHome * 2.85f) * unit / unitHome, this, size, foot, openY + halfH - 30f * density, density, r)
        .also { it.unitHome = unitHome; it.unitOpen = unitOpen }
}

private fun smooth(a: Float, b: Float, v: Float): Float { val u = ((v - a) / (b - a)).coerceIn(0f, 1f); return u * u * (3 - 2 * u) }

/**
 * The page, up to three pots, and the glass. [dark] 0..1 follows the appearance, [night] 0..1 the hour that is being looked
 * at, [sun] is that hour's light: where it falls from (0..1 across and down) and how strong it is.
 */
@Composable internal fun LensCanvas(pots: List<LensPot>, stage: LensStage, dark: () -> Float, night: () -> Float, modifier: Modifier = Modifier) {
    val arts = remember(pots) { pots.map { it.art } }
    val at by remember(stage, pots) { derivedStateOf { floor(stage.page.value).toInt().coerceIn(0, (pots.size - 1).coerceAtLeast(0)) } }
    // The pot in view, the one it may move to, and one on either side, so a swipe never meets an empty place.
    val loaded = (at - 1..at + 2).associateWith { i -> key(arts.getOrNull(i)?.closed) { rememberPotPictures(arts.getOrNull(i)) } }
    val ready = loaded[at] != null
    val still = LocalReducedMotion.current
    LaunchedEffect(ready, still) { if (ready) stage.show.animateTo(1f, if (still) snap() else settle(.5f)) }
    val glass = remember { if (lensShaderSupported) LensGlass() else null }
    // Leaves are never quite still: a breath of wind now and then, a nod when water arrives, a trail after a swipe.
    val breeze = remember { Breeze() }
    val leaves = remember { LeafMesh() }
    var wind by remember { mutableLongStateOf(0L) }
    if (!still) LaunchedEffect(stage) {
        val wake = MutableStateFlow(0)
        launch { while (true) { breeze.gust(); wake.value++; delay(7_400) } }
        launch { snapshotFlow { stage.drop.value > .8f }.collect { if (it) { breeze.nudge(.9f); wake.value++ } } }
        launch { snapshotFlow { stage.page.isRunning || abs(stage.page.velocity) > .05f }.collect { if (it) wake.value++ } }
        wake.collectLatest {
            var last = 0L
            do {
                val now = withInfiniteAnimationFrameNanos { it }
                breeze.advance(if (last == 0L) .016f else (now - last) / 1e9f, stage.page.velocity)
                last = now
                wind = now
            } while (!breeze.asleep || stage.page.isRunning)
        }
    }
    val outline = remember { Path() }
    Canvas(modifier) {
        if (pots.isEmpty() || stage.rowHeight == 0f) return@Canvas
        wind // Read while drawing: wind redraws the page, it never recomposes it.
        val frame = stage.frame(size, density, arts)
        val page = stage.page.value.coerceIn(0f, (pots.size - 1).toFloat())
        val a = floor(page).toInt().coerceIn(0, pots.size - 1)
        val b = min(a + 1, pots.size - 1)
        val mix = smooth(0f, 1f, page - a)
        val d = dark()
        val top = lerp(lerp(arts[a].ground.top, arts[a].ground.darkTop, d), lerp(arts[b].ground.top, arts[b].ground.darkTop, d), mix)
        val bottom = lerp(lerp(arts[a].ground.bottom, arts[a].ground.darkBottom, d), lerp(arts[b].ground.bottom, arts[b].ground.darkBottom, d), mix)
        drawGround(top, bottom, d)
        val dim = night() * stage.opened
        val shown = stage.show.value
        for (i in a - 1..a + 2) {
            val images = loaded[i] ?: continue
            val x = frame.potX(i)
            if (abs(x - size.width / 2) > size.width / 2 + frame.unit * PotArt.PIC_W / 2) continue
            drawPlant(images.closed, arts[i], Offset(x, frame.potY(arts[i]) - stage.scroll()), frame.unit, shown, d, breeze, i, leaves)
        }
        if (dim > 0f) drawRect(Color.Black, alpha = .2f * dim)
        val first = loaded[a] ?: return@Canvas
        val second = loaded[b].takeIf { b != a && page > a }
        val low = pots[a].level()
        val next = pots[b].level()
        fun place(i: Int) = Offset(frame.potX(i), frame.potY(arts[i]) - stage.scroll())
        if (glass != null && Build.VERSION.SDK_INT >= 33) glass.draw(this, frame, stage, first, second, pots[a], pots[b], place(a), place(b), low, next, top, bottom, d, dim)
        else {
            // The clear window: the same soil, a flat waterline, a soft rim.
            val box = Rect(frame.centre.x - frame.half.width, frame.centre.y - frame.half.height, frame.centre.x + frame.half.width, frame.centre.y + frame.half.height)
            outline.rewind()
            outline.addRoundRect(RoundRect(box, CornerRadius(frame.radius)))
            clipPath(outline) {
                drawGround(top, bottom, d)
                for ((images, i, level) in listOf(Triple(first, a, low), Triple(second, b, next))) {
                    if (images == null) continue
                    val art = arts[i]
                    val c = place(i)
                    val line = c.y + (lerp(art.lo, art.hi, level ?: 0f) - (art.lo + art.hi) / 2) * PotArt.PIC_H * frame.unit
                    drawPicture(images.dry, art, c, frame.unit, shown, d)
                    if (level != null) clipRectBelow(line) { drawPicture(images.wet, art, c, frame.unit, shown, d) }
                }
                if (dim > 0f) drawRect(Color.Black, alpha = .2f * dim)
            }
            drawPath(outline, Brush.linearGradient(listOf(Color.White.copy(alpha = .85f), Color.White.copy(alpha = .12f), Color.White.copy(alpha = .5f)),
                box.topLeft, box.bottomRight), alpha = shown, style = Stroke(1.5.dp.toPx()))
        }
    }
}

private inline fun DrawScope.clipRectBelow(y: Float, block: DrawScope.() -> Unit) =
    withTransform({ clipRect(top = y.coerceIn(0f, size.height)) }) { block() }

private fun DrawScope.drawPicture(image: ImageBitmap, art: PotArt, centre: Offset, unit: Float, alpha: Float, dark: Float) {
    val k = unit * PotArt.PIC_H / image.height
    withTransform({
        translate(centre.x - image.width * k / 2, centre.y - (art.lo + art.hi) / 2 * image.height * k)
        scale(k, k, Offset.Zero)
    }) {
        // drawImage(topLeft) has no filter argument that keeps mipmaps, so ask for them by the full form.
        drawImage(image, dstSize = androidx.compose.ui.unit.IntSize(image.width, image.height), alpha = alpha,
            colorFilter = if (dark > 0f) ColorFilter.tint(lerp(Color.White, Color(0xFFEDEDED), dark), BlendMode.Modulate) else null, filterQuality = FilterQuality.Medium)
    }
}

/** The air around the pots. [lean] is where the tops of the plants stand, in parts of the picture's width. */
internal class Breeze {
    var lean = 0f; private set
    var flutter = 0f; private set
    var clock = 0f; private set
    private var speed = 0f
    private var since = 99f
    val asleep get() = since > GUST && abs(lean) < .0006f && abs(speed) < .002f && flutter < .01f

    fun gust() { since = 0f }
    fun nudge(strength: Float) { speed += .10f * strength; flutter = max(flutter, .8f * strength) }

    /** [swipe] is the speed of the row of pots, in pots per second: leaves stay behind and catch up. */
    fun advance(dt: Float, swipe: Float) {
        var left = dt.coerceIn(0f, .05f)
        while (left > 0f) {
            val d = min(left, .008f); left -= d
            clock += d; since += d
            val puff = if (since < GUST) sin(since / GUST * PI.toFloat()).let { it * it } else 0f
            val goal = (swipe * .018f).coerceIn(-.05f, .05f) + puff * (.017f + .009f * sin(clock * 1.9f))
            // Springy as a stem is, and tired within two sways.
            speed += ((goal - lean) * 42f - speed * 5.2f) * d
            lean += speed * d
            flutter += (max(puff * .8f, (abs(swipe) * .5f).coerceAtMost(1f)) - flutter) * (1f - exp(-d * 2.6f))
        }
    }
    private companion object { const val GUST = 3.6f }
}

/** A net over a pot's picture. Below the rim nothing moves; above it the plant bends more the higher it stands. */
private class LeafMesh {
    val across = 8
    val down = 20
    val verts = FloatArray((across + 1) * (down + 1) * 2)
    val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
}

private fun DrawScope.drawPlant(image: ImageBitmap, art: PotArt, centre: Offset, unit: Float, alpha: Float, dark: Float, air: Breeze, which: Int, mesh: LeafMesh) {
    if (air.lean == 0f && air.flutter == 0f) return drawPicture(image, art, centre, unit, alpha, dark)
    val h = unit * PotArt.PIC_H
    val w = h * image.width / image.height
    val left = centre.x - w / 2
    val top = centre.y - (art.lo + art.hi) / 2 * h
    val rim = art.hi - .06f
    var n = 0
    for (row in 0..mesh.down) for (col in 0..mesh.across) {
        val v = row / mesh.down.toFloat()
        val u = col / mesh.across.toFloat()
        val high = ((rim - v) / rim).coerceAtLeast(0f)
        val far = high * high * (3f - 2f * high)
        val shiver = air.flutter * sin(air.clock * 5.2f + u * 5f + v * 8f + which * 1.7f) * .0045f
        val bend = air.lean * (1f + .2f * sin(which * 2.3f)) + shiver
        mesh.verts[n++] = left + (u + bend * far) * w
        mesh.verts[n++] = top + (v + (abs(bend) * .22f + shiver * (u - .5f) * 1.4f) * far) * h
    }
    mesh.paint.alpha = (alpha * 255).roundToInt().coerceIn(0, 255)
    mesh.paint.colorFilter = if (dark > 0f) android.graphics.PorterDuffColorFilter(lerp(Color.White, Color(0xFFEDEDED), dark).toArgb(), android.graphics.PorterDuff.Mode.MULTIPLY) else null
    drawContext.canvas.nativeCanvas.drawBitmapMesh(image.asAndroidBitmap(), mesh.across, mesh.down, mesh.verts, 0, null, 0, mesh.paint)
}

/** One hue from light to deep, tipped a little, with the window's light on the upper left. The shader below draws the same page. */
internal fun DrawScope.drawGround(top: Color, bottom: Color, dark: Float) {
    val stops = Array(9) { i -> val v = i / 8f; v to lerp(top, bottom, smooth(-.05f, 1.02f, v)) }
    // The shade changes along .86 y - .10 x (in page units); these two points are where it is 0 and 1.
    val tilt = Offset(-.1f / size.width, .86f / size.height)
    val n = tilt.x * tilt.x + tilt.y * tilt.y
    val start = Offset(size.width, size.height * (-.06f / .86f))
    drawRect(Brush.linearGradient(*stops, start = start, end = start + Offset(tilt.x / n, tilt.y / n)))
    val centre = Offset(size.width * .30f, size.height * .24f)
    val glow = List(7) { i -> val q = i / 6f; Color.White.copy(alpha = .055f * exp(-3.2f * (q * 1.15f) * (q * 1.15f)) * (1f - q * q) * (1f - .1f * dark)) }
    withTransform({ scale(1f, size.height * 1.5f / (size.width * 1.15f), centre) }) {
        val radius = size.width * 1.15f / 1.5f
        drawCircle(Brush.radialGradient(glow, centre, radius), radius, centre)
    }
}

/** The glass: bends what lies behind it toward its rim, splits the colours a little there, gathers light under it, and swallows the drop. */
@RequiresApi(33) private class LensGlass {
    private val shader = RuntimeShader(LENS)
    private val paint = Paint()
    private var bound: Pair<PotPictures, PotPictures?>? = null

    fun draw(scope: DrawScope, f: LensFrame, stage: LensStage, first: PotPictures, second: PotPictures?, a: LensPot, b: LensPot, at: Offset, next: Offset,
             level: Float?, nextLevel: Float?, top: Color, bottom: Color, dark: Float, night: Float) = with(scope) {
        val dp = density
        if (bound?.first !== first || bound?.second !== second) {
            bound = first to second
            shader.setInputShader("closed0", first.closedShader); shader.setInputShader("dry0", first.dryShader); shader.setInputShader("wet0", first.wetShader)
            val other = second ?: first
            shader.setInputShader("dry1", other.dryShader); shader.setInputShader("wet1", other.wetShader)
            shader.setFloatUniform("uPic", first.closed.width.toFloat(), first.closed.height.toFloat())
        }
        val r = stage.opened
        val w = stage.drop.value
        // From the button up along a bend, then into the right shoulder of the glass.
        val from = Offset(stage.button.x, lerp(stage.homeRow, stage.detailRow, r) - stage.scroll() - stage.button.y)
        val into = Offset(f.centre.x + f.half.width * .62f, f.centre.y - f.half.height * .55f)
        val bend = Offset(min(size.width - 26 * dp, into.x + f.half.width * .5f + 34 * dp), lerp(from.y, into.y, .55f))
        val drop = lerp(lerp(from, bend, w), lerp(bend, into, w), w)
        val size0 = 19f * smooth(0f, .16f, w) * (1f - smooth(.72f, .99f, w))
        val swallow = 1f + .03f * smooth(.6f, .9f, w) * (1f - smooth(.9f, 1f, w))
        val squash = (abs(stage.page.velocity) * .012f).coerceIn(0f, .075f) * (1f - r)
        shader.setFloatUniform("uS", size.width / dp, size.height / dp)
        shader.setFloatUniform("uD", dp)
        shader.setFloatUniform("uR", f.radius / dp)
        shader.setFloatUniform("uDark", dark)
        shader.setFloatUniform("uShow", stage.show.value)
        shader.setFloatUniform("uNight", night)
        shader.setFloatUniform("uPress", stage.press.value)
        shader.setFloatUniform("uSq", squash)
        shader.setFloatUniform("uG", if (a.id == stage.soaking) (abs(stage.soak.velocity) * 1.5f).coerceIn(0f, 1f) else 0f)
        shader.setFloatUniform("uL", f.centre.x / dp, f.centre.y / dp, f.half.width * swallow / dp, f.half.height / dp)
        shader.setFloatUniform("uT", drop.x / dp, drop.y / dp, size0)
        shader.setFloatUniform("uB0", at.x / dp, at.y / dp, f.unit / dp, level ?: -1f)
        shader.setFloatUniform("uB1", next.x / dp, next.y / dp, f.unit / dp, nextLevel ?: -1f)
        shader.setFloatUniform("uC0", a.art.lo, a.art.hi, stage.soakOf(a), 1f)
        shader.setFloatUniform("uC1", b.art.lo, b.art.hi, stage.soakOf(b), if (second == null) 0f else 1f)
        shader.setFloatUniform("uA", top.red, top.green, top.blue)
        shader.setFloatUniform("uZ", bottom.red, bottom.green, bottom.blue)
        paint.shader = shader
        // Only the glass, its shadow and the drop: the rest of the page is already there.
        val edge = 96 * dp
        var box = Rect(f.centre.x - f.half.width * 1.12f - edge, f.centre.y - f.half.height - edge, f.centre.x + f.half.width * 1.12f + edge, f.centre.y + f.half.height + edge + 20 * dp)
        if (size0 > 0f) box = Rect(min(box.left, drop.x - edge), min(box.top, drop.y - edge), max(box.right, drop.x + edge), max(box.bottom, drop.y + edge))
        box = box.intersect(Rect(Offset.Zero, size))
        if (!box.isEmpty) drawContext.canvas.nativeCanvas.drawRect(box.left, box.top, box.right, box.bottom, paint)
    }
}

/*
 * Distances in dp. uL: centre and half size of the glass. uT: the drop. uB: middle of the soil, dp per unit, water 0..1 (below 0:
 * not measured). uC: floor and top of the soil in the picture, how deep new water sank, whether the pot is there.
 */
private const val LENS = """
uniform float2 uS; uniform float uD; uniform float uR; uniform float uDark; uniform float uShow; uniform float uNight; uniform float uPress; uniform float uSq; uniform float uG;
uniform float4 uL; uniform float3 uT; uniform float4 uB0; uniform float4 uB1; uniform float4 uC0; uniform float4 uC1; uniform float2 uPic; uniform float3 uA; uniform float3 uZ;
uniform shader closed0; uniform shader dry0; uniform shader wet0; uniform shader dry1; uniform shader wet1;
float h(float2 p){p=fract(p*float2(123.34,456.21));p+=dot(p,p+45.32);return fract(p.x*p.y);}
float n2(float2 p){float2 i=floor(p);float2 f=fract(p);f=f*f*(3.-2.*f);return mix(mix(h(i),h(i+float2(1.,0.)),f.x),mix(h(i+float2(0.,1.)),h(i+float2(1.,1.)),f.x),f.y);}
float glassBox(float2 p){float2 s=float2(1.+uSq,1.-uSq*.6);float2 q=abs((p-uL.xy)/s)-uL.zw+uR;return length(max(q,0.))+min(max(q.x,q.y),0.)-uR;}
float field(float2 p){float d=glassBox(p);if(uT.z<.5)return d;float e=length(p-uT.xy)-uT.z;float q=max(38.-abs(d-e),0.)/38.;return min(d,e)-q*q*38.*.25;}
float3 ground(float2 p){float2 u=p/uS;float a=smoothstep(-.05,1.02,u.y*.86+(1.-u.x)*-.10+.06);float2 g=(u-float2(.30,.24))*float2(1.5,1.15);return mix(uA,uZ,a)+exp(-dot(g,g)*3.2)*.055*(1.-.1*uDark);}
float2 place(float2 p,float4 b,float4 k){return float2((p.x-b.x)/(b.z*4.4)+.5,(p.y-b.y)/(b.z*4.9)+(k.x+k.y)*.5);}
float inside(float2 u){return step(0.,u.x)*step(u.x,1.)*step(0.,u.y)*step(u.y,1.);}
float wetness(float2 u,float4 b,float4 k){
  if(b.w<0.)return .35;
  float y=u.y+(n2(u*float2(16.,20.))-.5)*.030+(n2(u*float2(54.,64.))-.5)*.013+(n2(u*float2(150.,170.))-.5)*.004;
  float m=mix(k.x,k.y,b.w);
  // New water runs ahead in fingers between the roots and evens out as it slows.
  float f=mix(k.y-.03,k.x,k.z)+(n2(float2(u.x*26.,k.y*9.))-.42)*.13*uG;
  return max(smoothstep(-.011,.011,y-m),(1.-smoothstep(-.013,.013,y-f))*step(.002,k.z));
}
float sheen(float2 u,float4 k){
  float f=mix(k.y-.03,k.x,k.z)+(n2(float2(u.x*26.,k.y*9.))-.42)*.13*uG;
  float y=u.y+(n2(u*float2(16.,20.))-.5)*.030;
  float edge=exp(-pow((y-f)/.013,2.));
  float runs=pow(n2(float2(u.x*70.,u.y*11.-k.z*9.)),3.)*smoothstep(f,f-.10,y)*step(k.y-.03,y);
  return (edge*(.35+.65*n2(u*float2(90.,40.)))+runs*.9)*uG*step(.002,k.z);
}
float3 lay(float3 c,float4 t){t*=uShow;return c*(1.-t.a)+t.rgb*mix(1.,.93,uDark);}
float3 soil(float2 p){
  float3 c=ground(p);
  float2 u=place(p,uB0,uC0);
  if(inside(u)>.5)c=lay(c,mix(dry0.eval(u*uPic),wet0.eval(u*uPic),wetness(u,uB0,uC0)));
  if(uG>.004&&inside(u)>.5)c+=float3(.52,.74,.82)*sheen(u,uC0)*dry0.eval(u*uPic).a*uShow;
  if(uC1.w>.5){float2 v=place(p,uB1,uC1);if(inside(v)>.5)c=lay(c,mix(dry1.eval(v*uPic),wet1.eval(v*uPic),wetness(v,uB1,uC1)));}
  return c*mix(1.,.80,uNight);
}
float3 front(float2 p){float3 c=ground(p);float2 u=place(p,uB0,uC0);if(inside(u)>.5)c=lay(c,closed0.eval(u*uPic));return c*mix(1.,.80,uNight);}
half4 main(float2 xy){
  float2 p=xy/uD;
  float d=field(p);
  float away=mix(1.,1.5,uPress);
  float by=field(p-float2(5.,15.)*away);
  float out0=step(0.,d);
  float shade=uShow*mix(.26,.42,uDark)*max(exp(-max(by,0.)/(17.*away))-.006,0.)*out0;
  float2 from=normalize(p-uL.xy+.001);
  float3 light=uShow*out0*exp(-pow(max(by,0.)/9.,2.))*smoothstep(0.,1.,dot(from,normalize(float2(.5,.85))))*float3(.13,.115,.09)*(1.-uDark*.5);
  if(d>=1.)return half4(half3(light),shade);
  float2 n=normalize(float2(field(p+float2(.75,0.))-field(p-float2(.75,0.)),field(p+float2(0.,.75))-field(p-float2(0.,.75)))+.00001);
  float rim=min(34.,min(uL.z,uL.w)*.32);
  float t=clamp(-d/rim,0.,1.);
  float k=pow(1.-t,2.4);
  float bend=k*rim*mix(.72,.62,smoothstep(90.,160.,uL.z));
  float2 a=uL.xy+(p-uL.xy)/mix(1.13,1.02,smoothstep(80.,170.,uL.z));
  float body=1.-smoothstep(-6.,12.,glassBox(p));
  float3 i=float3(0.);
  if(body>.01){
    i=soil(a-n*bend);
    if(k>.02){i.r=soil(a-n*bend*.94).r;i.b=soil(a-n*bend*1.06).b;}
  }
  if(body<.99)i=mix(front(p-n*k*16.)*float3(.93,.99,1.03),i,body);
  float s=dot(n,normalize(float2(-.6,-.8)));
  i=mix(i,float3(1.,.985,.96),pow(1.-t,3.2)*mix(.13,.05,uDark));
  i*=1.-.20*pow(1.-t,2.2)*max(-s,0.);
  i+=pow(1.-t,4.)*.20*max(s,0.);
  float2 g=(p-uL.xy)/uL.zw;
  i+=.055*(1.-smoothstep(0.,.55,abs(g.x*.55+g.y*.83+.62)))*(1.-smoothstep(.2,1.1,length(g)));
  float shine=mix(.82,.62,uDark);
  i+=(1.-smoothstep(.2,2.,abs(d+1.25)))*(.03+shine*pow(max(s,0.),1.8)+shine*.55*pow(max(-s,0.),3.));
  float m=(1.-smoothstep(-.6,.6,d))*uShow;
  float3 c=light*(1.-m)+clamp(i+(h(xy)-.5)/255.,0.,1.)*m;
  return half4(half3(c),1.-(1.-shade)*(1.-m));
}
"""
