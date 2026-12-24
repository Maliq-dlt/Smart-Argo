package id.smartagro.app

import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.foundation.layout.*
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.res.painterResource
import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/*
 * The two loading screens. AppLaunchLoading takes over from Android's splash without a jump and opens onto the first
 * screen; GardenOpening plays between sign-in and the garden. Both are skipped under reduced motion.
 */

internal val AppleEase = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)
private val BarEase = CubicBezierEasing(0.42f, 0f, 0.2f, 1f)


/**
 * Takes over from the system splash, which shows the porcelain sprout on terracotta: same colour, same sprout, same place,
 * so nothing jumps. If the first screen is the opening page the sprout grows into its place there and the page's ground,
 * sun and shadow come up under it; on any other screen it comes down into the pot's soil while the page dissolves in. Nothing is shown for its own sake: no logo time.
 */
@Composable internal fun AppLaunchLoading(
    handoff: LaunchHandoff?,
    target: MarkTarget,
    flight: NagiFlight,
    isRestoring: () -> Boolean = { false },
    toWelcome: () -> Boolean = { false },
    onDone: () -> Unit,
) {
    val sprout = painterResource(R.drawable.porcelain_sprout)
    val grow = remember { Animatable(0f) }
    val gone = remember { Animatable(0f) }
    val currentHandoff by rememberUpdatedState(handoff)
    val currentRestoring by rememberUpdatedState(isRestoring)
    val welcome by rememberUpdatedState(toWelcome)
    val currentOnDone by rememberUpdatedState(onDone)

    // Whenever Android 12+ delivers its splash view: two frames drawn underneath it, then it goes.
    LaunchedEffect(handoff) {
        val h = handoff ?: return@LaunchedEffect
        withFrameNanos { }
        withFrameNanos { }
        h.release()
    }
    DisposableEffect(handoff) { onDispose { handoff?.release() } }
    LaunchedEffect(Unit) {
        target.flying = true
        try {
            // At most 220 ms for the splash view to arrive, or until the fallback says there is none.
            val settled = currentHandoff ?: if (Build.VERSION.SDK_INT >= 31 && !target.curtainUp) withTimeoutOrNull(220) {
                while (currentHandoff == null && !target.curtainUp) withFrameNanos { }
                currentHandoff
            } else null
            if (settled != null) withTimeoutOrNull(250) { while (!settled.gone()) withFrameNanos { } } else target.curtainUp = true
            // The session is normally back within 5 ms; never waited for longer than 500.
            if (currentRestoring()) withTimeoutOrNull(500) { while (currentRestoring()) withFrameNanos { } }
            repeat(3) { withFrameNanos { } } // the first screen's heaviest frames, behind the cover
            // The page starts to show while the sprout eases into its last few pixels: waiting for the spring's tail read as a stop.
            if (welcome()) { launch { grow.animateTo(1f, settle(.5f)) }; kotlinx.coroutines.delay(430) } else kotlinx.coroutines.delay(120)
            target.flying = false
            flight.heading = null
            flight.landed = flight.plan
            if (!welcome()) launch { grow.animateTo(1f, tween(420, easing = BarEase)) }
            gone.animateTo(1f, tween(420, easing = BarEase))
        } finally {
            currentHandoff?.release()
            target.flying = false
            target.curtainUp = true
            flight.heading = null
            flight.landed = flight.plan
            currentOnDone()
        }
    }
    Canvas(Modifier.fillMaxSize().clearAndSetSemantics { }.graphicsLayer { alpha = 1f - gone.value; compositingStrategy = CompositingStrategy.ModulateAlpha }) {
        drawRect(Terracotta)
        val side = 192.dp.toPx()
        val from = handoff?.from ?: splashSprout.let { f ->
            Rect(size.width / 2 - side / 2 + side * f.left, size.height / 2 - side / 2 + side * f.top,
                size.width / 2 - side / 2 + side * f.right, size.height / 2 - side / 2 + side * f.bottom)
        }
        val at = androidx.compose.ui.geometry.lerp(from, if (welcome()) sproutRect(size.width, size.height) else plantedRect(size.width, size.height), grow.value)
        withTransform({ translate(at.left, at.top) }) { with(sprout) { draw(at.size) } }
    }
}

/**
 * Sign-in -> first screen, without leaving the opening page's scene: its words fade, the garden is made ready (the
 * light goes round the porcelain sprout for as long as readings are awaited), then the sprout comes down into the pot's soil as the page dissolves in around it.
 */
@Composable internal fun GardenOpening(waiting: () -> Boolean, onCovered: () -> Unit = {}, onLeaving: () -> Unit = {}, onDone: () -> Unit) {
    val night = if (palette.dark) 1f else 0f
    val assets = LocalContext.current.assets
    val sun = remember { WelcomeSun(assets, WelcomeSun.onPage?.get()?.at?.value ?: sunNow()) }
    val sprout = painterResource(R.drawable.porcelain_sprout)
    val cover = remember { Animatable(0f) }
    val words = remember { Animatable(0f) }
    val plant = remember { Animatable(0f) }
    val picture = remember { Animatable(1f) }
    var leaving by remember { mutableStateOf(false) }
    val stillWaiting by rememberUpdatedState(waiting)
    val behind by rememberUpdatedState(onCovered)
    val lifting by rememberUpdatedState(onLeaving)
    val done by rememberUpdatedState(onDone)
    LaunchedEffect(sun) { sun.follow() }
    LaunchedEffect(Unit) {
        try {
            // The same picture the page shows, so only the page's words and buttons are seen to go.
            var frames = 0
            while (sun.shown == null && frames++ < 40) withFrameNanos { }
            launch { words.animateTo(1f, tween(260, 160, AppleEase)) }
            cover.animateTo(1f, tween(280, easing = AppleEase))
            // The garden is built now, while the picture is at rest: that work would make a moving shadow stutter.
            behind()
            // So is its first drawing, which only happens once the cover lets something through: an all but solid one.
            cover.snapTo(.996f)
            repeat(6) { withFrameNanos { } }
            val swing = launch {
                var goal = if (sun.at.value > .5f) .15f else .85f
                while (true) { sun.at.animateTo(goal, tween(2600, easing = BarEase)); goal = 1f - goal }
            }
            withTimeoutOrNull(2500) { snapshotFlow { stillWaiting() }.first { !it } }
            swing.cancel()
            // From here on a tap already reaches the garden.
            leaving = true
            lifting()
            launch { words.animateTo(0f, tween(160, easing = AppleEase)) }
            // The pictured sprout is gone before the one that travels leaves its place, so there are never two.
            picture.animateTo(0f, tween(200, easing = AppleEase))
            launch { plant.animateTo(1f, tween(760, easing = BarEase)) }
            kotlinx.coroutines.delay(240)
            cover.animateTo(0f, tween(520, easing = BarEase))
        } finally { done() }
    }
    Box(
        Modifier.fillMaxSize().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }
            .then(if (leaving) Modifier else Modifier.pointerInput(Unit) { awaitPointerEventScope { while (true) awaitPointerEvent().changes.forEach { it.consume() } } })
    ) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = cover.value }.drawBehind { drawRect(lerp(Terracotta, TerracottaNight, night)) }) {
            // The pictured sprout and its shadow give way to the one that travels.
            WelcomeScene(sun, { night }, Modifier.fillMaxSize().graphicsLayer { alpha = picture.value })
        }
        Canvas(Modifier.fillMaxSize()) {
            val t = plant.value
            if (picture.value == 1f) return@Canvas
            val at = androidx.compose.ui.geometry.lerp(sproutRect(size.width, size.height), plantedRect(size.width, size.height), t)
            translate(at.left, at.top) { with(sprout) { draw(at.size, alpha = 1f - ((t - .8f) / .2f).coerceIn(0f, 1f)) } }
        }
        Text("Menyiapkan kebun", Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(bottom = 96.dp).graphicsLayer { alpha = words.value },
            style = T.subhead, color = WelcomePalette.secondary)
    }
}
