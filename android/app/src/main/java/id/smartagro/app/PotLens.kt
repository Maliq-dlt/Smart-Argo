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
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.graphics.drawscope.translate
import kotlin.math.ceil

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

/** The pot whose rain was heard last. */
private var heardAt: String? = null

/** One pot on the stage. [level] is read while drawing: the water in the soil, 0..1, or null when nothing measures it. */
internal class LensPot(val id: String, val art: PotArt, val air: () -> Air = { Air.None }, val minute: () -> Int = { 720 }, val level: () -> Float?)

/** [wet] is the same picture from [wetTop] down only: wet soil is never shown above the soil's own surface. */
internal class PotPictures(val closed: ImageBitmap, val dry: ImageBitmap, val wet: ImageBitmap, val wetTop: Int) {
    private fun shader(image: ImageBitmap, top: Int = 0) = BitmapShader(image.asAndroidBitmap(), Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
        // Inside a runtime shader the paint's own filter flag is not used: without this the bent roots are jagged.
        if (Build.VERSION.SDK_INT >= 33) filterMode = BitmapShader.FILTER_MODE_LINEAR
        if (top > 0) setLocalMatrix(android.graphics.Matrix().apply { setTranslate(0f, top.toFloat()) })
    }
    val closedShader by lazy { shader(closed) }
    val dryShader by lazy { shader(dry) }
    val wetShader by lazy { shader(wet, wetTop) }
}

internal val lensShaderSupported: Boolean get() = Build.VERSION.SDK_INT >= 33 && Build.FINGERPRINT != "robolectric"

// The pot in view and its neighbours; about 13 MB each.
private val pictures = LruCache<Int, PotPictures>(4)

private fun load(res: Resources, art: PotArt): PotPictures = pictures[art.closed] ?: run {
    val options = BitmapFactory.Options().apply {
        inScaled = false
        if (Build.FINGERPRINT != "robolectric") inPreferredConfig = android.graphics.Bitmap.Config.HARDWARE
    }
    fun image(@DrawableRes id: Int) = requireNotNull(BitmapFactory.decodeResource(res, id, options)).asImageBitmap()
    // A little above the soil: rain and the ragged waterline reach .05 past it.
    val dry = image(art.dry)
    val top = ((art.hi - .06f) * dry.height).toInt()
    // openRawResource also reads drawable files; lint only knows res/raw.
    @Suppress("DEPRECATION", "ResourceType")
    val wet = res.openRawResource(art.wet).use { requireNotNull(android.graphics.BitmapRegionDecoder.newInstance(it, false)) }
        .let { decoder -> decoder.decodeRegion(android.graphics.Rect(0, top, dry.width, dry.height), options).also { decoder.recycle() } }
    PotPictures(image(art.closed), dry, wet.asImageBitmap(), top).also { pictures.put(art.closed, it) }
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
                         val foot: Float, private val inGlass: Float, private val density: Float, private val open: Float) {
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
 * The page, up to three pots, the weather over each, and the glass. [dark] 0..1 follows the appearance; the
 * light comes from the hour each pot stands in.
 */
@Composable internal fun LensCanvas(pots: List<LensPot>, stage: LensStage, dark: () -> Float, modifier: Modifier = Modifier) {
    val arts = remember(pots) { pots.map { it.art } }
    val at by remember(stage, pots) { derivedStateOf { floor(stage.page.value).toInt().coerceIn(0, (pots.size - 1).coerceAtLeast(0)) } }
    // The pot in view, the one it may move to, and one on either side, so a swipe never meets an empty place.
    val loaded = (at - 1..at + 2).associateWith { i -> key(arts.getOrNull(i)?.closed) { rememberPotPictures(arts.getOrNull(i)) } }
    val ready = loaded[at] != null
    val still = LocalReducedMotion.current
    LaunchedEffect(ready, still) { if (ready) stage.show.animateTo(1f, if (still) snap() else settle(.5f)) }
    val glassSheet = rememberGraphicsLayer()
    val glass = remember(glassSheet) { if (lensShaderSupported) LensGlass(glassSheet) else null }
    // Leaves are never quite still: a breath of wind now and then, a nod when water arrives, a trail after a swipe.
    val breeze = remember { Breeze() }
    val leaves = remember { LeafMesh() }
    var wind by remember { mutableLongStateOf(0L) }
    // The sky passes from one pot's weather to the next as the row moves; Rincian is for reading, so only its light stays.
    fun air(): Air {
        if (pots.isEmpty()) return Air.None
        val page = stage.page.value.coerceIn(0f, (pots.size - 1).toFloat())
        val a = floor(page).toInt()
        return lerp(pots[a].air(), pots[min(a + 1, pots.size - 1)].air(), smooth(0f, 1f, page - a))
    }
    fun aired() = (1f - stage.opened * 1.6f).coerceIn(0f, 1f) * stage.show.value
    val cloudSheet = rememberGraphicsLayer()
    val painter = remember(cloudSheet) { AirPainter(cloudSheet) }
    val wet = remember { WetGlass() }
    val host = LocalContext.current
    val pace = remember(host) { Pace(host.getSystemService(android.os.PowerManager::class.java)) }
    var clock by remember { mutableFloatStateOf(20f) }
    // Clouds travel with the wind, so their way is added up: a change of wind turns them, it never makes them jump.
    var drift by remember { mutableFloatStateOf(0f) }
    val chance = remember { kotlin.random.Random.nextFloat() * 40f }
    val live by remember(stage, pots) { derivedStateOf { air().live && stage.opened < .62f } }
    val falling by remember(stage, pots) { derivedStateOf { air().rain > .01f || air().wind > .35f } }
    if (!still && live) LaunchedEffect(stage, pots) {
        var last = withInfiniteAnimationFrameNanos { it }
        while (true) {
            // Clouds alone are slow enough for a third of the frames.
            if (!falling) delay(40)
            val now = withInfiniteAnimationFrameNanos { it }
            // Rain at 120 pictures a second looks no better than at 60 and costs twice the battery.
            if (now - last < pace.gap(now)) continue
            val dt = ((now - last) / 1e9f).coerceAtMost(.1f)
            clock += dt
            drift += dt * air().let { (if (it.way < 0f) -1f else 1f) * (.6f + 2.6f * it.wind) }
            last = now
        }
    }
    // Rain is heard once on arriving under it, and the first lightning there is followed by its thunder; coming back to the same pot is silent.
    val context = LocalContext.current
    if (!still) LaunchedEffect(stage, pots) {
        snapshotFlow { if (stage.page.isRunning || pots.isEmpty()) null else pots[stage.page.value.roundToInt().coerceIn(pots.indices)] }
            .filterNotNull().distinctUntilChanged().collectLatest { pot ->
                snapshotFlow { pot.air().rain > .2f }.first { it }
                if (heardAt == pot.id) return@collectLatest
                heardAt = pot.id
                UiSounds.play(context, UiSounds.Cue.Rain)
                if (pot.air().storm < .5f) return@collectLatest
                snapshotFlow { boltAt(clock) != null }.first { it }
                delay(900)
                UiSounds.play(context, UiSounds.Cue.Thunder)
            }
    }
    if (!still) LaunchedEffect(stage, pots) {
        val wake = MutableStateFlow(0)
        launch { while (true) { breeze.gust(); wake.value++; delay(7_400) } }
        launch { snapshotFlow { stage.drop.value > .8f }.collect { if (it) { breeze.nudge(.9f); wake.value++ } } }
        launch { snapshotFlow { stage.page.isRunning || abs(stage.page.velocity) > .05f }.collect { if (it) wake.value++ } }
        launch { snapshotFlow { air().wind > .15f }.collect { if (it) wake.value++ } }
        wake.collectLatest {
            var last = 0L
            do {
                var now = withInfiniteAnimationFrameNanos { it }
                while (now - last < pace.gap(now)) now = withInfiniteAnimationFrameNanos { it }
                breeze.advance(if (last == 0L) .016f else (now - last) / 1e9f, stage.page.velocity, air().push, air().wind)
                last = now
                wind = now
            } while (!breeze.asleep || stage.page.isRunning || air().wind > .15f)
        }
    }
    val outline = remember { Path() }
    val keep = remember { Path() }
    val dry = remember { FloatArray(5) }
    fun squash() = (abs(stage.page.velocity) * .012f).coerceIn(0f, .075f) * (1f - stage.opened)
    fun lensInto(frame: LensFrame) {
        dry[0] = frame.centre.x; dry[1] = frame.centre.y; dry[4] = frame.radius
        dry[2] = frame.half.width * (1f + squash()); dry[3] = frame.half.height * (1f - .6f * squash())
    }
    Canvas(modifier.graphicsLayer {
        val sky = air()
        val much = aired()
        renderEffect = if (sky.rain * much < .01f || stage.rowHeight == 0f) null else {
            val around = stage.frame(size, density, arts)
            val foot = around.foot - stage.scroll()
            lensInto(around)
            // Each pot has drops of its own: they fade on the way out and other ones stand there on the way in.
            val page = stage.page.value
            val nearest = page.roundToInt()
            val drops = 1f - smooth(.12f, .45f, abs(page - nearest))
            wet.effect(size, density, sky, chance + nearest * 3.7f, drops, clock, foot, stage.titleBottom, foot + 6f * density, much, !still, dry)
        }
    }) {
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
        val shown = stage.show.value
        val sky = air()
        val much = aired()
        // Two pots may stand in different hours: the light passes over, and the sun or moon of one is gone before the other's comes.
        val hours = pots[a].minute() to pots[b].minute()
        val light = lerp(lightOf(hours.first, sky, d), lightOf(hours.second, sky, d), mix)
        val sun = if (hours.first == hours.second) 1f else smooth(.05f, .45f, abs(page - a - .5f))
        if (much > 0f) painter.behind(this, sky, clock, drift, if (page - a < .5f) hours.first else hours.second, sun, d, much, !still)
        for (i in a - 1..a + 2) {
            val images = loaded[i] ?: continue
            val x = frame.potX(i)
            if (abs(x - size.width / 2) > size.width / 2 + frame.unit * PotArt.PIC_W / 2) continue
            drawPlant(images.closed, arts[i], Offset(x, frame.potY(arts[i]) - stage.scroll()), frame.unit, shown, d, breeze, i, leaves)
        }
        // Last of all the hour's light, over page, pot and glass alike, then what falls in front of the plant.
        fun finish() {
            drawRect(light, blendMode = BlendMode.Modulate)
            if (much > 0f && !still && (sky.rain > .01f || sky.wind > .35f || sky.storm > .5f)) {
                // Nothing falls across the lens: it lies on top, and it is there to be read.
                lensInto(frame)
                keep.rewind()
                keep.addRoundRect(RoundRect(dry[0] - dry[2], dry[1] - dry[3], dry[0] + dry[2], dry[1] + dry[3], CornerRadius(dry[4])))
                clipPath(keep, ClipOp.Difference) { painter.front(this, sky, clock, frame.foot - stage.scroll(), much) }
            }
        }
        val first = loaded[a] ?: return@Canvas finish()
        val second = loaded[b].takeIf { b != a && page > a }
        val low = pots[a].level()
        val next = pots[b].level()
        fun place(i: Int) = Offset(frame.potX(i), frame.potY(arts[i]) - stage.scroll())
        if (glass != null && Build.VERSION.SDK_INT >= 33) glass.draw(this, frame, stage, first, second, pots[a], pots[b], place(a), place(b), low, next, top, bottom, d, (sky.rain * 4f).coerceAtMost(1f))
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
                    if (level != null) clipRectBelow(line) { drawPicture(images.wet, art, c, frame.unit, shown, d, images.wetTop) }
                }
            }
            drawPath(outline, Brush.linearGradient(listOf(Color.White.copy(alpha = .85f), Color.White.copy(alpha = .12f), Color.White.copy(alpha = .5f)),
                box.topLeft, box.bottomRight), alpha = shown, style = Stroke(1.5.dp.toPx()))
        }
        finish()
    }
}

private inline fun DrawScope.clipRectBelow(y: Float, block: DrawScope.() -> Unit) =
    withTransform({ clipRect(top = y.coerceIn(0f, size.height)) }) { block() }

private fun DrawScope.drawPicture(image: ImageBitmap, art: PotArt, centre: Offset, unit: Float, alpha: Float, dark: Float, top: Int = 0) {
    val tall = image.height + top
    val k = unit * PotArt.PIC_H / tall
    withTransform({
        translate(centre.x - image.width * k / 2, centre.y - ((art.lo + art.hi) / 2 * tall - top) * k)
        scale(k, k, Offset.Zero)
    }) {
        // drawImage(topLeft) has no filter argument that keeps mipmaps, so ask for them by the full form.
        drawImage(image, dstSize = androidx.compose.ui.unit.IntSize(image.width, image.height), alpha = alpha,
            colorFilter = if (dark > 0f) ColorFilter.tint(lerp(Color.White, Color(0xFFEDEDED), dark), BlendMode.Modulate) else null, filterQuality = FilterQuality.Medium)
    }
}

/** The least time between two pictures of rain and leaves: 60 a second, and 30 only while the phone saves its battery or has grown hot. */
private class Pace(private val power: android.os.PowerManager?) {
    private var asked = 0L
    private var gap = FULL
    fun gap(now: Long): Long {
        if (asked == 0L || now - asked > 2_000_000_000L) {
            asked = now
            val hot = Build.VERSION.SDK_INT >= 29 && (power?.currentThermalStatus ?: 0) >= android.os.PowerManager.THERMAL_STATUS_MODERATE
            gap = if (hot || power?.isPowerSaveMode == true) HALF else FULL
        }
        return gap
    }
    private companion object { const val FULL = 10_000_000L; const val HALF = 27_000_000L }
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

    /** [swipe] is the speed of the row of pots, in pots per second: leaves stay behind and catch up. [gale] 0..1 is the wind of the real weather, [push] the same with its direction. */
    fun advance(dt: Float, swipe: Float, push: Float = 0f, gale: Float = 0f) {
        var left = dt.coerceIn(0f, .05f)
        while (left > 0f) {
            val d = min(left, .008f); left -= d
            clock += d; since += d
            val puff = if (since < GUST) sin(since / GUST * PI.toFloat()).let { it * it } else 0f
            val goal = (swipe * .018f).coerceIn(-.05f, .05f) + puff * (.017f + .009f * sin(clock * 1.9f)) +
                push * (.018f + .012f * sin(clock * .83f) + .010f * sin(clock * 1.7f + 1.3f)) + gale * .004f * sin(clock * 1.1f)
            // Springy as a stem is, and tired within two sways.
            speed += ((goal - lean) * 42f - speed * 5.2f) * d
            lean += speed * d
            flutter += (max(max(puff * .8f, gale), (abs(swipe) * .5f).coerceAtMost(1f)) - flutter) * (1f - exp(-d * 2.6f))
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

/**
 * The glass: bends what lies behind it toward its rim, splits the colours a little there, gathers light under it, and swallows the
 * drop. While it stands still its picture is kept in [sheet]: leaves and rain move around it for whole minutes, the glass does not.
 */
@RequiresApi(33) private class LensGlass(private val sheet: GraphicsLayer) {
    private val shader = RuntimeShader(LENS)
    private val paint = Paint()
    private var bound: Pair<PotPictures, PotPictures?>? = null
    private val key = ArrayList<Float>(48)
    private var last = emptyList<Float>()
    private var kept = false
    private fun put(name: String, a: Float) { key += a; shader.setFloatUniform(name, a) }
    private fun put(name: String, a: Float, b: Float) { key += a; key += b; shader.setFloatUniform(name, a, b) }
    private fun put(name: String, a: Float, b: Float, c: Float) { key += a; key += b; key += c; shader.setFloatUniform(name, a, b, c) }
    private fun put(name: String, a: Float, b: Float, c: Float, d: Float) { key += a; key += b; key += c; key += d; shader.setFloatUniform(name, a, b, c, d) }

    fun draw(scope: DrawScope, f: LensFrame, stage: LensStage, first: PotPictures, second: PotPictures?, a: LensPot, b: LensPot, at: Offset, next: Offset,
             level: Float?, nextLevel: Float?, top: Color, bottom: Color, dark: Float, rain: Float) = with(scope) {
        val dp = density
        if (bound?.first !== first || bound?.second !== second) {
            bound = first to second
            last = emptyList()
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
        val size0 = 24f * smooth(0f, .16f, w) * (1f - smooth(.72f, .99f, w))
        val swallow = 1f + .03f * smooth(.6f, .9f, w) * (1f - smooth(.9f, 1f, w))
        val squash = (abs(stage.page.velocity) * .012f).coerceIn(0f, .075f) * (1f - r)
        key.clear()
        put("uS", size.width / dp, size.height / dp)
        put("uD", dp)
        put("uR", f.radius / dp)
        put("uDark", dark)
        put("uRain", rain)
        put("uShow", stage.show.value)
        put("uPress", stage.press.value)
        put("uSq", squash)
        put("uG", if (a.id == stage.soaking) (abs(stage.soak.velocity) * 1.5f).coerceIn(0f, 1f) else 0f)
        put("uL", f.centre.x / dp, f.centre.y / dp, f.half.width * swallow / dp, f.half.height / dp)
        put("uT", drop.x / dp, drop.y / dp, size0)
        put("uB0", at.x / dp, at.y / dp, f.unit / dp, level ?: -1f)
        put("uB1", next.x / dp, next.y / dp, f.unit / dp, nextLevel ?: -1f)
        put("uC0", a.art.lo, a.art.hi, stage.soakOf(a), 1f)
        put("uC1", b.art.lo, b.art.hi, stage.soakOf(b), if (second == null) 0f else 1f)
        put("uA", top.red, top.green, top.blue)
        put("uZ", bottom.red, bottom.green, bottom.blue)
        paint.shader = shader
        // Only the glass, its shadow and the drop: the rest of the page is already there.
        val edge = 96 * dp
        var box = Rect(f.centre.x - f.half.width * 1.12f - edge, f.centre.y - f.half.height - edge, f.centre.x + f.half.width * 1.12f + edge, f.centre.y + f.half.height + edge + 20 * dp)
        if (size0 > 0f) box = Rect(min(box.left, drop.x - edge), min(box.top, drop.y - edge), max(box.right, drop.x + edge), max(box.bottom, drop.y + edge))
        box = box.intersect(Rect(Offset.Zero, size))
        if (box.isEmpty) return@with
        if (key != last) {
            // Moving: straight to the page. It is only worth keeping once the same picture is asked for again.
            last = key.toList(); kept = false
            drawContext.canvas.nativeCanvas.drawRect(box.left, box.top, box.right, box.bottom, paint)
            return@with
        }
        if (!kept) {
            kept = true
            val left = floor(box.left).toInt(); val above = floor(box.top).toInt()
            sheet.compositingStrategy = CompositingStrategy.Offscreen
            sheet.topLeft = IntOffset(left, above)
            sheet.record(IntSize(ceil(box.right).toInt() - left, ceil(box.bottom).toInt() - above)) {
                translate(-left.toFloat(), -above.toFloat()) { drawContext.canvas.nativeCanvas.drawRect(box.left, box.top, box.right, box.bottom, paint) }
            }
        }
        drawLayer(sheet)
    }
}

/*
 * Distances in dp. uL: centre and half size of the glass. uT: the drop. uB: middle of the soil, dp per unit, water 0..1 (below 0:
 * not measured). uC: floor and top of the soil in the picture, how deep new water sank, whether the pot is there.
 */
private const val LENS = """
uniform float2 uS; uniform float uD; uniform float uR; uniform float uDark; uniform float uShow; uniform float uPress; uniform float uSq; uniform float uG; uniform float uRain;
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
  float m=mix(k.x,k.y,b.w);
  // The ragged edge reaches .035 at most: further away the soil is simply wet or dry, which is so for nearly all of the glass.
  // Rain wets the skin of the soil only: how deep it went is for the sensor to say, and the waterline follows that alone.
  float skin=0.;
  if(uRain>.01&&u.y<k.y+.05)skin=uRain*.8*(1.-smoothstep(.004,.026,u.y-k.y+(n2(u*float2(38.,30.))-.5)*.022));
  if(k.z<.002&&abs(u.y-m)>.036)return max(step(m,u.y),skin);
  float y=u.y+(n2(u*float2(16.,20.))-.5)*.030+(n2(u*float2(54.,64.))-.5)*.013+(n2(u*float2(150.,170.))-.5)*.004;
  if(k.z<.002)return max(smoothstep(-.011,.011,y-m),skin);
  // New water runs ahead in fingers between the roots and evens out as it slows.
  float f=mix(k.y-.03,k.x,k.z);
  if(uG>0.)f+=(n2(float2(u.x*26.,k.y*9.))-.42)*.13*uG;
  return max(max(smoothstep(-.011,.011,y-m),skin),(1.-smoothstep(-.013,.013,y-f))*step(.002,k.z));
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
  return c;
}
float3 front(float2 p){float3 c=ground(p);float2 u=place(p,uB0,uC0);if(inside(u)>.5)c=lay(c,closed0.eval(u*uPic));return c;}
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
