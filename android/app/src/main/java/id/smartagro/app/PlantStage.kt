package id.smartagro.app

import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.ImageDecoder
import android.graphics.RuntimeShader
import android.os.Build
import android.util.LruCache
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.util.lerp
import androidx.compose.animation.animateColorAsState
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.asAndroidColorFilter
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * The stylized 3D renders (cabai and bawang, four growth stages each; style after Dribbble 8742747). All eight share one
 * canvas: the same pot, the same size, centered, its base on one line, so a stage change never moves the pot and only the
 * plant grows. [RIM] is the top of the pot (nothing below it ever moves); [top] is the plant's highest point, both as
 * fractions of the height, so a seedling bends at its own tip and a stage change can grow one plant into the next.
 */
internal enum class PlantRender(@param:DrawableRes val res: Int, val top: Float, val phase: String) {
    CabaiAwal(R.drawable.render_cabai_awal, .4992f, "awal tumbuh"),
    CabaiVegetatif(R.drawable.render_cabai_vegetatif, .2161f, "vegetatif"),
    CabaiBerbunga(R.drawable.render_cabai_berbunga, .1610f, "berbunga"),
    CabaiBerbuah(R.drawable.render_cabai_berbuah, .1085f, "berbuah"),
    BawangAwal(R.drawable.render_bawang_awal, .4983f, "awal tumbuh"),
    BawangVegetatif(R.drawable.render_bawang_vegetatif, .1729f, "vegetatif"),
    BawangUmbi(R.drawable.render_bawang_umbi, .2331f, "pembentukan umbi"),
    BawangMatang(R.drawable.render_bawang_matang, .3754f, "pematangan umbi");

    /** The plant's height above the rim, as a fraction of the canvas height. */
    val reach get() = RIM - top

    companion object {
        const val WIDTH = 1080f
        const val HEIGHT = 1180f
        const val POT_LEFT = .3519f
        const val POT_RIGHT = .6481f
        const val POT_BASE = .9746f
        const val RIM = .7195f
        /** The tallest plant's reach: a bend of [Sway.MAX] leans it fully, shorter plants lean in proportion. */
        const val FULL_REACH = RIM - .0381f
    }
}

/** The render for a plant on [day] (no planting date: the practice day 35); null for species drawn as a scene. */
internal fun renderFor(speciesId: Int, day: Int?): PlantRender? {
    val phases = SpeciesCatalog.all.firstOrNull { it.speciesId == speciesId }?.phases ?: return null
    val d = day ?: 35
    return when (speciesId) {
        1 -> when (phaseAt(phases, d)) {
            "Berbuah" -> PlantRender.CabaiBerbuah
            "Berbunga" -> PlantRender.CabaiBerbunga
            else -> if (d < 14) PlantRender.CabaiAwal else PlantRender.CabaiVegetatif
        }
        2 -> when (phaseAt(phases, d)) {
            "Pematangan umbi" -> PlantRender.BawangMatang
            "Pembentukan umbi" -> PlantRender.BawangUmbi
            else -> if (d < 10) PlantRender.BawangAwal else PlantRender.BawangVegetatif
        }
        else -> null
    }
}

/**
 * How far a plant leans, as a fraction of the render's width at its top. The stem follows a critically damped spring
 * (x(t) = (x0 + (v0 + w x0) t) e^(-w t): it never passes its rest, so nothing bounces); the leaves follow the stem through
 * a first-order lag (tau 90 ms), which gives the follow-through of something with weight. A finger holds it, a tap nudges
 * it, a breeze leans it and lets go. Frames run only while something moves.
 */
@Stable internal class Sway {
    var bend = 0f; private set
    var lag = 0f; private set
    private var velocity = 0f
    private var push = 0f
    private var gustSize = 0f
    private var gustAt = -1.0
    private var gustPending = false
    /** Read by the drawing, written once per frame while moving: the only state that changes per frame. */
    val frame = mutableLongStateOf(0L)
    val kick = Channel<Unit>(Channel.CONFLATED)

    fun hold(fraction: Float) { push = fraction.coerceIn(-MAX, MAX); kick.trySend(Unit) }
    fun release() { push = 0f; kick.trySend(Unit) }
    fun nudge(direction: Float) { velocity += .2f * direction; kick.trySend(Unit) }
    fun gust(size: Float) { gustSize = size; gustPending = true; kick.trySend(Unit) }

    /** Advances [dt] seconds at clock [t] (seconds); true while anything still moves. */
    fun step(dt: Float, t: Double): Boolean {
        if (gustPending) { gustAt = t; gustPending = false }
        val u = if (gustAt < 0) -1.0 else (t - gustAt) / GUST_SECONDS
        val gust = if (u in 0.0..1.0) gustSize * sin(PI * u).let { it * it }.toFloat() else 0f
        if (u > 1.0) gustAt = -1.0
        val x0 = bend - (push + gust)
        val e = exp(-OMEGA * dt)
        val x = (x0 + (velocity + OMEGA * x0) * dt) * e
        velocity = (velocity - OMEGA * (velocity + OMEGA * x0) * dt) * e
        bend = push + gust + x
        lag += (bend - lag) * (1 - exp(-dt / TAU))
        return gustAt >= 0 || push != 0f || abs(bend) > 2e-5f || abs(velocity) > 2e-4f || abs(lag - bend) > 2e-5f
    }

    companion object {
        const val OMEGA = 9f
        const val TAU = .09f
        const val GUST_SECONDS = 2.8
        const val MAX = .05f
    }
}

/** A [Sway] driven by the frame clock; with reduced motion it never moves. */
@Composable internal fun rememberSway(): Sway {
    val sway = remember { Sway() }
    val still = LocalReducedMotion.current
    LaunchedEffect(sway, still) {
        if (still) return@LaunchedEffect
        for (ignored in sway.kick) {
            var last = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                val moving = sway.step(((now - last) / 1e9f).coerceIn(0f, .05f), now / 1e9)
                last = now
                sway.frame.longValue = now
                if (!moving) break
            }
        }
    }
    return sway
}

/** Brushing the plant: a sideways drag leans it with the finger (vertical drags still scroll); a tap nudges it. */
@Composable internal fun Modifier.brushes(sway: Sway, tap: Boolean = true): Modifier {
    if (LocalReducedMotion.current) return this
    val haptics = rememberHaptics()
    return pointerInput(sway) {
        var total = 0f
        detectHorizontalDragGestures(
            onDragStart = { total = 0f; haptics.tick() },
            onDragEnd = { sway.release() }, onDragCancel = { sway.release() },
        ) { change, dx -> change.consume(); total += dx; sway.hold(total / size.width * .35f) }
    }.then(if (tap) Modifier.pointerInput(sway) {
        detectTapGestures { at -> sway.nudge(if (at.x < size.width / 2f) 1f else -1f) }
    } else Modifier)
}

private val renders = object : LruCache<String, ImageBitmap>(28 * 1024 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap) = value.width * value.height * 4
}

/** Decoded once at the size it is shown (rounded up to 64 px so nearby sizes share a bitmap), then kept in memory. */
private suspend fun loadRender(resources: Resources, render: PlantRender, width: Int): ImageBitmap {
    val key = "${render.name}@$width"
    renders.get(key)?.let { return it }
    return withContext(Dispatchers.IO) {
        val height = (width * PlantRender.HEIGHT / PlantRender.WIDTH).roundToInt()
        val bitmap = if (Build.VERSION.SDK_INT >= 28) ImageDecoder.decodeBitmap(ImageDecoder.createSource(resources, render.res)) { decoder, _, _ ->
            decoder.setTargetSize(width, height)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        } else BitmapFactory.decodeResource(resources, render.res, BitmapFactory.Options().apply { inScaled = false }).let { full ->
            if (full.width == width) full else Bitmap.createScaledBitmap(full, width, height, true).also { full.recycle() }
        }
        bitmap.prepareToDraw()
        bitmap.asImageBitmap().also { renders.put(key, it) }
    }
}

/** The bend as an AGSL pass (API 33+): x moves with height squared (a stem bends like a rod held at the soil), the leaves'
 *  lag adds a cubic term at the tips, and a dry plant's top sinks a little. A wilted one ([PlantStage]'s wilt) hangs: the
 *  farther a leaf reaches from the stem, the lower it falls, and the green goes out of it. Below the rim nothing moves. */
private const val BEND = """
uniform shader image;
uniform float2 origin;
uniform float2 size;
uniform float2 span;
uniform float3 motion;
uniform float wilt;
half4 main(float2 p) {
    float y = (p.y - origin.y) / size.y;
    float h = clamp((span.x - y) / (span.x - span.y), 0.0, 1.0);
    float h2 = h * h;
    float dx = (motion.x * h2 + motion.y * h2 * h) * size.x;
    float side = (p.x - origin.x) / size.x - 0.5;
    float dy = (motion.z * h2 + wilt * (0.07 * h2 + 0.62 * side * side * h)) * size.y;
    half4 c = image.eval(float2(p.x - dx - wilt * side * h * 0.1 * size.x, p.y - dy));
    half grey = dot(c.rgb, half3(0.35, 0.5, 0.15));
    half age = half(wilt * 0.62 * smoothstep(0.0, 0.1, h));
    return half4(mix(c.rgb, grey * half3(1.14, 0.98, 0.62), age), c.a);
}
"""

@RequiresApi(33)
private class Bender {
    val shader = RuntimeShader(BEND)
    val brush = object : ShaderBrush() { override fun createShader(size: Size): Shader = shader }
    fun bind(image: BitmapShader, dst: Rect, top: Float, bend: Float, trail: Float, droop: Float, wilt: Float) {
        shader.setInputShader("image", image)
        shader.setFloatUniform("origin", dst.left, dst.top)
        shader.setFloatUniform("size", dst.width, dst.height)
        shader.setFloatUniform("span", PlantRender.RIM, top)
        shader.setFloatUniform("motion", bend, trail, droop)
        shader.setFloatUniform("wilt", wilt)
    }
}

private class Shown(val render: PlantRender, val image: ImageBitmap)

/**
 * A pot as a photograph: the render for [render], fitted and standing on the bottom edge, with a soft contact shadow. It
 * fades in once loaded, cross-fades when the stage changes, leans with [sway], sinks a little when [dryness] is 1, and
 * (with [breeze]) takes a light gust every 7 to 11 s. With reduced motion it is a still picture.
 */
@Composable internal fun PlantStage(render: PlantRender, modifier: Modifier = Modifier, sway: Sway = rememberSway(),
                                    dryness: Float = 0f, breeze: Boolean = false, description: String? = null, light: Color = Color.White,
                                    wilt: () -> Float = { 0f }) {
    val p = palette
    val still = LocalReducedMotion.current
    val resources = LocalContext.current.resources
    // A shader compiler that rejects the program (the test runtime's does) gets the straight shear, never a crash.
    val bender = remember { if (Build.VERSION.SDK_INT >= 33) runCatching { Bender() }.getOrNull() else null }
    val droop by animateFloatAsState(if (still) 0f else dryness.coerceIn(0f, 1f) * .028f, tween(900, easing = Motion.Emphasized), label = "Layu")
    val lit by animateColorAsState(light, tween(900, easing = Motion.Emphasized), label = "Cahaya tanaman")
    if (breeze && !still) LaunchedEffect(sway) {
        val random = java.util.Random(render.ordinal.toLong())
        delay(1600)
        while (true) {
            sway.gust((if (random.nextBoolean()) 1 else -1) * (.006f + random.nextFloat() * .005f))
            delay(7000L + random.nextInt(4000))
        }
    }
    BoxWithConstraints(modifier.then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier)) {
        val fit = if (constraints.hasBoundedHeight) min(constraints.maxWidth / PlantRender.WIDTH, constraints.maxHeight / PlantRender.HEIGHT)
            else constraints.maxWidth / PlantRender.WIDTH
        val bucket = (((PlantRender.WIDTH * fit).roundToInt() + 63) / 64 * 64).coerceIn(64, PlantRender.WIDTH.toInt())
        var shown by remember { mutableStateOf<Shown?>(null) }
        var before by remember { mutableStateOf<Shown?>(null) }
        val fade = remember { Animatable(0f) }
        LaunchedEffect(render, bucket) {
            val next = Shown(render, loadRender(resources, render, bucket))
            val old = shown
            if (old != null && old.render == next.render) { shown = next; return@LaunchedEffect }
            before = old
            shown = next
            if (still) fade.snapTo(1f) else { fade.snapTo(0f); fade.animateTo(1f, tween(if (old == null) 420 else 560, easing = Motion.Emphasized)) }
            before = null
        }
        Spacer(Modifier.fillMaxSize().drawWithCache {
            val scale = min(size.width / PlantRender.WIDTH, size.height / PlantRender.HEIGHT)
            val dst = Rect(Offset((size.width - PlantRender.WIDTH * scale) / 2, size.height - PlantRender.HEIGHT * scale),
                Size(PlantRender.WIDTH * scale, PlantRender.HEIGHT * scale))
            val potWidth = (PlantRender.POT_RIGHT - PlantRender.POT_LEFT) * dst.width
            val base = Offset(dst.center.x, dst.top + PlantRender.POT_BASE * dst.height)
            val shadow = Brush.radialGradient(listOf(p.shadow, Color.Transparent), base, potWidth * .62f)
            val layers = listOfNotNull(before, shown).map { it to bitmapShaderFor(it, dst) }
            onDrawBehind {
                sway.frame.longValue
                val f = fade.value
                val filter = if (lit == Color.White) null else ColorFilter.tint(lit, BlendMode.Modulate)
                withTransform({ scale(1f, .17f, base) }) { drawCircle(shadow, potWidth * .62f, base, alpha = if (shown == null) 0f else 1f) }
                layers.forEach { (layer, image) ->
                    val incoming = layer === shown
                    val alpha = if (incoming) f else 1f - f
                    // A stage change grows one plant into the next: both are drawn at a size that meets in the middle,
                    // the young one swelling to the old one's height as it fades and the reverse, while the pot stays put.
                    val other = (if (incoming) before else shown)?.takeIf { it.render != layer.render }
                    val ratio = other?.let { (it.render.reach / layer.render.reach).coerceIn(.45f, 1.6f) } ?: 1f
                    val grow = if (incoming) lerp(ratio, 1f, f) else lerp(1f, ratio, f)
                    // A short plant leans less than a tall one under the same push: the bend scales with its height.
                    val k = layer.render.reach / PlantRender.FULL_REACH
                    if (alpha > 0f) drawRender(layer, image, dst, alpha, sway.bend * k, (sway.lag - sway.bend) * k, droop * k, grow, filter, bender, wilt())
                }
            }
        })
    }
}

private fun bitmapShaderFor(layer: Shown, dst: Rect): BitmapShader? = if (Build.VERSION.SDK_INT < 33) null else
    BitmapShader(layer.image.asAndroidBitmap(), android.graphics.Shader.TileMode.CLAMP, android.graphics.Shader.TileMode.CLAMP).apply {
        filterMode = BitmapShader.FILTER_MODE_LINEAR
        setLocalMatrix(android.graphics.Matrix().apply {
            setScale(dst.width / layer.image.width, dst.height / layer.image.height)
            postTranslate(dst.left, dst.top)
        })
    }

private fun DrawScope.drawRender(layer: Shown, image: BitmapShader?, dst: Rect, alpha: Float, bend: Float, trail: Float, droop: Float,
                                 grow: Float, filter: ColorFilter?, bender: Any?, wilt: Float = 0f) {
    if (grow != 1f) {
        // The plant (above the rim) is scaled about the middle of the rim; the pot below it is drawn as it is.
        val rimY = dst.top + PlantRender.RIM * dst.height
        clipRect(bottom = rimY) { scale(grow, Offset(dst.center.x, rimY)) { drawRender(layer, image, dst, alpha, bend, trail, droop, 1f, filter, bender, wilt) } }
        clipRect(top = rimY) { drawRender(layer, image, dst, alpha, 0f, 0f, 0f, 1f, filter, bender) }
        return
    }
    val moving = bend != 0f || trail != 0f || droop != 0f || wilt != 0f
    if (moving && Build.VERSION.SDK_INT >= 33 && bender is Bender && image != null) {
        bender.bind(image, dst, layer.render.top, bend, trail * .8f, droop, wilt)
        drawRect(bender.brush, dst.topLeft, dst.size, alpha, colorFilter = filter)
        return
    }
    val offset = IntOffset(dst.left.roundToInt(), dst.top.roundToInt())
    val drawn = IntSize(dst.width.roundToInt(), dst.height.roundToInt())
    if (!moving || bend == 0f) { drawImage(layer.image, dstOffset = offset, dstSize = drawn, alpha = alpha, colorFilter = filter); return }
    // Before API 33: the part above the rim is sheared about the rim line (straight instead of curved, and seamless at
    // the soil, where the shear is zero); the pot below it is drawn as it is.
    val rimY = dst.top + PlantRender.RIM * dst.height
    val shear = bend * dst.width / (rimY - (dst.top + layer.render.top * dst.height))
    drawIntoCanvas { canvas ->
        val native = canvas.nativeCanvas
        val paint = android.graphics.Paint(android.graphics.Paint.FILTER_BITMAP_FLAG).apply {
            this.alpha = (alpha * 255).roundToInt(); colorFilter = filter?.asAndroidColorFilter()
        }
        val target = android.graphics.RectF(dst.left, dst.top, dst.right, dst.bottom)
        val bitmap = layer.image.asAndroidBitmap()
        native.save(); native.clipRect(dst.left, rimY, dst.right, dst.bottom); native.drawBitmap(bitmap, null, target, paint); native.restore()
        native.save(); native.clipRect(0f, 0f, size.width, rimY)
        native.translate(0f, rimY); native.skew(-shear, 0f); native.translate(0f, -rimY)
        native.drawBitmap(bitmap, null, target, paint); native.restore()
    }
}
