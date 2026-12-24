package id.smartagro.app

import java.lang.ref.WeakReference
import java.time.LocalTime
import android.content.res.AssetManager
import android.graphics.BitmapFactory
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.InfiniteAnimationPolicy
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/*
 * The opening page's one subject: the app icon's porcelain sprout, standing on terracotta while the sun goes round behind
 * it, so its shadow swings over the ground like a sundial's. Forty positions of the sun are rendered in Blender
 * (design-previews/ikon-2026-12-23/masuk.py); the page dissolves between the two nearest ones.
 */

/** The page's own colours, the same in both appearances: cream on terracotta; at night the scene is dimmed under them. */
internal val Terracotta = Color(0xFFA9512F)
internal val TerracottaNight = Color(0xFF75361F)
internal val WelcomePalette = DarkPalette.copy(canvas = Terracotta, ink = Color(0xFFFFF6EA), secondary = Color(0xFFFFF1E2),
    tint = Color(0xFFFFF6EA), soft = Color(0x33FFF6EA), onSoft = Color(0xFFFFF6EA), fill = Color(0x33FFF6EA), pressed = Color(0x24FFF6EA))

private const val SUNS = 40
private const val SCENE_W = 720f
private const val SCENE_H = 1600f

/** The sprout's box in the scene, as fractions of the picture (printed by masuk_kemas.py). */
internal val sproutInScene = Rect(0.14167f, 0.25917f, 0.86019f, 0.63292f)

/** How the scene covers a page: scaled to fill it; what does not fit is taken a third from the top and the rest from the ground. */
internal fun sceneRect(w: Float, h: Float): Rect {
    val k = maxOf(w / SCENE_W, h / SCENE_H)
    return Rect(Offset((w - SCENE_W * k) / 2, (h - SCENE_H * k) * .34f), Size(SCENE_W * k, SCENE_H * k))
}

/** Where the sprout stands on a page of this size; the launch brings the splash's sprout here. */
internal fun sproutRect(w: Float, h: Float): Rect = sceneRect(w, h).let { s ->
    Rect(s.left + sproutInScene.left * s.width, s.top + sproutInScene.top * s.height,
        s.left + sproutInScene.right * s.width, s.top + sproutInScene.bottom * s.height)
}

/** Where the sprout ends up: small, its foot in the soil of the pot on Hari ini. */
internal fun plantedRect(w: Float, h: Float): Rect = sproutRect(w, h).let { s ->
    val wide = w * .15f
    val tall = wide * s.height / s.width
    Rect((w - wide) / 2, h * .468f - tall, (w + wide) / 2, h * .468f)
}

/** Two neighbouring positions of the sun; the page shows a mix of them. */
internal class SunPair(val from: Int, val a: ImageBitmap, val b: ImageBitmap)

/** Where the light stands now: the sun from six in the morning to six in the evening, then the moon over the same way. */
internal fun sunNow(time: LocalTime = LocalTime.now()): Float = ((time.toSecondOfDay() / 3600f + 18f) % 12f / 12f).coerceIn(.06f, .94f)

@Stable internal class WelcomeSun(private val assets: AssetManager, start: Float) {
    /** 0: low on the left; .5: straight behind the sprout; 1: low on the right. */
    val at = Animatable(start)
    var held by mutableStateOf(false)
    var shown by mutableStateOf<SunPair?>(null)
        private set
    // The last few pictures only: each is 4.6 MB once decoded.
    private val kept = object : LinkedHashMap<Int, ImageBitmap>(8, .75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<Int, ImageBitmap>?) = size > 5
    }

    private fun picture(i: Int) = kept.getOrPut(i) {
        assets.open("masuk/%02d.webp".format(i)).use { requireNotNull(BitmapFactory.decodeStream(it)) }.asImageBitmap()
    }

    suspend fun follow() = snapshotFlow { (at.value * (SUNS - 1)).toInt().coerceIn(0, SUNS - 2) }
        .distinctUntilChanged().conflate().collect { i ->
            shown = withContext(Dispatchers.IO) { SunPair(i, picture(i), picture(i + 1)) }
        }

    companion object {
        /** The opening page's own light, so the loading screen after sign-in goes on from where it stands. */
        var onPage: WeakReference<WelcomeSun>? = null
    }
}

private val Drift = CubicBezierEasing(.37f, 0f, .63f, 1f)

/**
 * [running]: the shadow swings in to the present hour, as a sundial's would stand, and stays there with a breath of
 * movement. A finger takes it round the day; let go, it comes back to now.
 */
@Composable internal fun rememberWelcomeSun(running: Boolean): WelcomeSun {
    val assets = LocalContext.current.assets
    val sun = remember { val now = sunNow(); WelcomeSun(assets, if (now > .5f) now - .2f else now + .2f).also { WelcomeSun.onPage = WeakReference(it) } }
    LaunchedEffect(sun) { sun.follow() }
    LaunchedEffect(running, sun.held) {
        if (!running || sun.held) return@LaunchedEffect
        suspend fun drift() {
            delay(500)
            var side = .018f
            sun.at.animateTo(sunNow(), tween((2_200 + 4_000 * abs(sunNow() - sun.at.value)).roundToInt(), easing = Drift))
            while (true) { sun.at.animateTo(sunNow() + side, tween(5_200, easing = Drift)); side = -side }
        }
        // Declared endless, as an infinite transition is, so a test does not wait for it to come to rest.
        val endless = coroutineContext[InfiniteAnimationPolicy]
        if (endless == null) drift() else endless.onInfiniteOperation { drift() }
    }
    return sun
}

/** Dragging sideways takes the sun round; when its shadow points straight at you there is a small tick. */
internal fun Modifier.turnsSun(sun: WelcomeSun, width: () -> Int, enabled: Boolean): Modifier = composed {
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    draggable(rememberDraggableState { dx ->
        scope.launch {
            val before = sun.at.value
            val next = (before + dx / width().coerceAtLeast(1) * .9f).coerceIn(0f, 1f)
            sun.at.snapTo(next)
            if ((before < .5f) != (next < .5f)) haptics.tick()
        }
    }, Orientation.Horizontal, enabled = enabled, onDragStarted = { sun.held = true }, onDragStopped = { v ->
        // It glides on a little, as a turned dial does, and only then drifts by itself again.
        val on = (sun.at.value + v / width().coerceAtLeast(1) * .12f).coerceIn(.04f, .96f)
        sun.at.animateTo(on, settle(.7f))
        sun.held = false
    })
}

@Composable internal fun WelcomeScene(sun: WelcomeSun, dark: () -> Float, modifier: Modifier = Modifier) {
    val porcelain = painterResource(R.drawable.porcelain_sprout)
    Canvas(modifier) {
        val night = dark()
        val tint = if (night == 0f) null else ColorFilter.tint(lerp(Color.White, Color(0xFFB08C7A), night), BlendMode.Modulate)
        drawRect(lerp(Terracotta, TerracottaNight, night))
        val pair = sun.shown
        if (pair != null) {
            val r = sceneRect(size.width, size.height)
            val at = IntOffset(r.left.roundToInt(), r.top.roundToInt())
            val to = IntSize(r.width.roundToInt() + 1, r.height.roundToInt() + 1)
            drawImage(pair.a, dstOffset = at, dstSize = to, colorFilter = tint, filterQuality = FilterQuality.Medium)
            val f = (sun.at.value * (SUNS - 1) - pair.from).coerceIn(0f, 1f)
            if (f > 0f) drawImage(pair.b, dstOffset = at, dstSize = to, alpha = f, colorFilter = tint, filterQuality = FilterQuality.Medium)
        }
        // At night the ground goes dark but the porcelain keeps its glow, as if the moon were on it.
        if (night > 0f && pair != null) sproutRect(size.width, size.height).let { b ->
            translate(b.left, b.top) { with(porcelain) { draw(b.size, alpha = .94f * night) } }
        }
        // The ground darkens towards the buttons, so the words on it read whatever the sun does.
        drawRect(Brush.verticalGradient(0f to Color.Transparent, 1f to Color(0xB34A2012), startY = size.height * .62f, endY = size.height))
    }
}
