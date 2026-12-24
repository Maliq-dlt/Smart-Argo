package id.smartagro.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp

/**
 * One motion system for every screen (spec 2026-12-05): motion only shows where something came from and where it goes.
 * Springs are critically damped (no overshoot, no bounce); fades decelerate; nothing scales above 1.
 */
object Motion {
    val EaseOut = CubicBezierEasing(.22f, 1f, .36f, 1f)
    /** Material "emphasized decelerate": fast start, long soft landing. */
    val Emphasized = CubicBezierEasing(.05f, .7f, .1f, 1f)
    /** Position and size of controls, cards and rows. */
    fun <T> element(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = 380f)
    /** Whole screens and the two signature moves; slower, so the eye can follow. */
    fun <T> screen(): SpringSpec<T> = spring(dampingRatio = 1f, stiffness = 260f)
    /**
     * Glass that swells, morphs or glides (switch knob, segment thumb, button press). Slow and soft: it passes its
     * place by at most 1.5 % once, about a third of a second in, and is still by half a second. Maliq (12 Des) allows
     * a spring that settles smoothly; only a fast, stiff bounce is out.
     */
    fun <T> liquid(): SpringSpec<T> = spring(dampingRatio = .75f, stiffness = 196f) // Liquid Glass UI's SPRINGS.slide: speed 14

    /** A control under the finger: SPRINGS.press, speed 16. */
    fun <T> press(): SpringSpec<T> = spring(dampingRatio = .6f, stiffness = 256f)
    fun <T> fade(ms: Int = 220, delay: Int = 0): TweenSpec<T> = tween(ms, delay, Emphasized)
    /** Reduced motion: every change of screen is this cross-fade, and the signature moves are skipped. */
    const val REDUCED_FADE = 150
}

/** True when the system asks for less motion (animator scale 0 or the accessibility "remove animations" switch). */
val LocalReducedMotion = staticCompositionLocalOf { false }

/** When a screen arrived, and how many of its cards have already been given a place in its entrance. */
class Arrival(val at: Long = android.os.SystemClock.uptimeMillis()) { val order = java.util.concurrent.atomic.AtomicInteger(0) }
val LocalArrival = staticCompositionLocalOf<Arrival?> { null }

/**
 * One visit to a page through the menu. Whatever builds itself up (a number, the soil, the jug) asks here first and does it
 * once: scrolled off the page and back it is simply there (Maliq 24 Dec). [plays] is false when the page was only returned to.
 */
class Visit(private var plays: Boolean = true) {
    private val seen = HashMap<String, Any>()
    /** True the first time [part] asks, and again when it asks for another [version] of itself. */
    fun first(part: String, version: Any = Unit): Boolean { val before = seen.put(part, version); return if (before == null) plays else before != version }
    /** Another chapter of the same page was chosen: it builds itself too. */
    fun turn() { seen.clear(); plays = true }
}
val LocalVisit = staticCompositionLocalOf<Visit?> { null }
@Composable internal fun rememberFirst(part: String, version: Any = Unit): Boolean {
    val visit = LocalVisit.current
    val still = LocalReducedMotion.current
    return remember { visit?.first(part, version) ?: true } && !still
}

/**
 * A card that is on screen when its screen arrives fades in and rises 14 dp, 45 ms after the card above it (at most
 * 270 ms late), so a tab comes in top to bottom. Cards that scroll into view later are simply there.
 */
@Composable internal fun Modifier.arrive(): Modifier {
    // Arriving with Nagi's flight (12b), the card waits for him to pass instead.
    LocalNagiFlight.current?.takeIf { !LocalReducedMotion.current }?.let { flight -> wake(flight).let { if (it !== this) return it } }
    val arrival = LocalArrival.current ?: return this
    if (LocalEntrance.current) return this
    val still = LocalReducedMotion.current
    val wait = remember { if (still || android.os.SystemClock.uptimeMillis() - arrival.at > 450) -1L else (arrival.order.getAndIncrement() * 45L).coerceAtMost(270L) }
    if (wait < 0) return this
    val shown = remember { Animatable(0f) }
    LaunchedEffect(Unit) { kotlinx.coroutines.delay(wait); shown.animateTo(1f, tween(460, easing = Motion.Emphasized)) }
    val rise = with(androidx.compose.ui.platform.LocalDensity.current) { 14.dp.toPx() }
    return graphicsLayer { alpha = shown.value; translationY = (1f - shown.value) * rise }
}

/** A quiet press cue without a ripple or overshoot; Compose honors the system animation scale. */
internal fun Modifier.pressFeedback(): Modifier = composed {
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (pressed) .98f else 1f, Motion.element(), label = "Tekan")
    graphicsLayer { scaleX = scale; scaleY = scale }.pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false)
            pressed = true
            try { waitForUpOrCancellation() } finally { pressed = false }
        }
    }
}
