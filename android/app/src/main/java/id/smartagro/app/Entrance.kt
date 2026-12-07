package id.smartagro.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.geometry.lerp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.animation.core.VectorConverter
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.math.roundToInt
import kotlin.math.sign
import kotlin.math.sqrt
import kotlin.math.tanh
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/*
 * The two signature moves (spec 2026-12-05). Entering the app: the mark on the system splash flies to its place on the
 * first screen while that screen's blocks rise in. Signing in: the same block reveal runs on Hari ini.
 */

/** The Tane mark (BrandMark.kt, generated with the splash drawable): Nagi peeking under his caping. */
private fun markPath(data: String): Path = PathParser().parsePathString(data).toPath()
private val markFill: Path by lazy { markPath(MARK_FILL) }
private val markStem: Path by lazy { markPath(MARK_STEM) }
private val markFace: Path by lazy { markPath(MARK_FACE) }
private val markEyes: Path by lazy { markPath(MARK_EYES) }
private val markBrim: Path by lazy { markPath(MARK_BRIM) }
const val MARK_RATIO = MARK_W / MARK_H

/**
 * Where the mark sits inside the splash icon view, as fractions of its side; `res/drawable/ic_splash_mark.xml` draws it
 * at [SPLASH_MARK_X], [SPLASH_MARK_Y] in its 108 grid. The splash draws its icon like an adaptive-icon foreground: only
 * the middle 72 of the 108 units fill the view (measured on API 35: a 108-based guess drew the Compose mark 1.47× too small).
 */
internal val splashMarkFraction = Rect((SPLASH_MARK_X - 18f) / 72f, (SPLASH_MARK_Y - 18f) / 72f,
    (SPLASH_MARK_X + MARK_W * SPLASH_MARK_SCALE - 18f) / 72f, (SPLASH_MARK_Y + MARK_H * SPLASH_MARK_SCALE - 18f) / 72f)

/**
 * The mark alone, filling a box of ratio [MARK_RATIO]; the same shapes and colours the splash shows (brand_colors.xml),
 * so the handoff is invisible. Caping, face, eyes and brim keep their own colours in each appearance, so the mark never
 * melts into one silhouette or into the canvas.
 */
@Composable fun BrandMark(modifier: Modifier = Modifier) {
    val (hat, face, eye, brim) = if (palette.dark) MARK_DARK else MARK_LIGHT
    Canvas(modifier.aspectRatio(MARK_RATIO).semantics { contentDescription = "Tane" }) {
        val s = size.width / MARK_W
        scale(s, s, Offset.Zero) {
            drawPath(markFace, face)
            drawPath(markEyes, eye)
            drawPath(markFill, hat)
            drawPath(markStem, hat, style = Stroke(MARK_STEM_WIDTH, cap = StrokeCap.Round))
            drawPath(markBrim, brim, style = Stroke(MARK_BRIM_WIDTH, cap = StrokeCap.Round))
        }
    }
}

/** The splash icon's leaf in window pixels, a way to take the system splash away once Compose draws the leaf, and whether it has gone. */
class LaunchHandoff(val from: Rect, val release: () -> Unit, val gone: () -> Boolean = { true })

/**
 * The launch: [flying] while the splash mark is in the air (the first screen's blocks wait to rise in until it lands);
 * [curtainUp] turns true once the system splash is gone, so a slow cold start does not play anything unseen behind it.
 */
class MarkTarget {
    var flying by mutableStateOf(false)
    var curtainUp by mutableStateOf(false)
}
val LocalMarkTarget = staticCompositionLocalOf<MarkTarget?> { null }

/**
 * Where the mark lies on Nagi's own drawing: Mascots.kt draws his 240-unit art from (26, 16) in a box of 188 by 174 units,
 * and the mark is the same art cut under his eyes (BrandMark.kt). Its bottom is where he is cut when he peeks.
 */
internal val markOnNagi = Rect((MARK_X0 - 26f) / 188f, (MARK_Y0 - 16f) / 174f, (MARK_X0 + MARK_W - 26f) / 188f, (MARK_Y0 + MARK_H - 16f) / 174f)

/** The part of a Nagi box [nagi] the mark covers. */
internal fun markIn(nagi: Rect) = Rect(nagi.left + markOnNagi.left * nagi.width, nagi.top + markOnNagi.top * nagi.height,
    nagi.left + markOnNagi.right * nagi.width, nagi.top + markOnNagi.bottom * nagi.height)

/** The Nagi box whose caping is the mark drawn at [mark]. */
internal fun nagiAround(mark: Rect): Rect {
    val w = mark.width / markOnNagi.width
    val h = mark.height / markOnNagi.height
    return Rect(Offset(mark.left - markOnNagi.left * w, mark.top - markOnNagi.top * h), Size(w, h))
}

/**
 * One Nagi between screens (12b). Each screen's Nagi reports where he stands ([nagiSeat]: the Welcome stage, the
 * introduction, his perch on the tab bar, or the brand mark he is cut from). On a change of screen he leaves his seat, and
 * one Nagi drawn over everything flies on an arc to the next seat, following it while it still moves. Landing, he hands
 * over in two steps, the seat showing under him first and then he fading, so two half-seen Nagis never overlap. The launch
 * mark lands on a seat the same way. The cards of the arriving screen come in under his path ([wake]).
 */
@Stable class NagiFlight(launching: Boolean) {
    internal val seats = mutableStateMapOf<String, Rect>()
    /** The seat he flies to, [ANY] while the launch mark has not chosen one yet; seats show again once he has faded. */
    internal var heading by mutableStateOf(if (launching) ANY else null)
    internal var leaving by mutableStateOf<String?>(null)
    internal var lift by mutableStateOf<Rect?>(null)
    internal var look = 0f
    internal val progress = Animatable(0f)
    internal val landing = Animatable(0f)     // the seat he lands on, under him
    internal val shown = Animatable(1f)       // the flying Nagi himself
    // Which flight the cards wait for: [plan] is counted while composing the change of screen (plain, so the arriving
    // screen's cards see it in the same pass); [aloft] and [landed] say which flight is in the air and which is down.
    internal var plan = if (launching) 1 else 0
    internal var aloft by mutableIntStateOf(0)
    internal var landed by mutableIntStateOf(0)
    internal var sweep by mutableFloatStateOf(0f)
    /** A finger on the screen: everything still waiting for him comes in now (the touch itself goes where it was meant). */
    fun hurry() { landed = plan }
    companion object { const val ANY = "*" }
}
val LocalNagiFlight = staticCompositionLocalOf<NagiFlight?> { null }

/**
 * Where this screen's Nagi stands, by [key]; hidden while he flies from or to it. [aroundMark]: the element is the brand
 * mark, and the seat is the Nagi it is cut from. Measured through every layer above it (the introduction's camera), and
 * unclipped, so a seat half outside a stage still has its true size.
 */
fun Modifier.nagiSeat(key: String, aroundMark: Boolean = false): Modifier = composed {
    val flight = LocalNagiFlight.current ?: return@composed this
    DisposableEffect(key) { onDispose { flight.seats.remove(key) } }
    onGloballyPositioned {
        val seen = Rect(it.localToWindow(Offset.Zero), it.localToWindow(Offset(it.size.width.toFloat(), it.size.height.toFloat())))
        val box = if (aroundMark) nagiAround(seen) else seen
        if (flight.seats[key] != box) flight.seats[key] = box
    }.graphicsLayer {
        alpha = when (flight.heading) {
            null -> 1f
            NagiFlight.ANY -> 0f
            key -> flight.landing.value
            else -> if (key == flight.leaving) 0f else 1f
        }
    }
}

/** Seats the launch mark lands on, best first: Nagi himself where he stands on the first screen, else the header's mark. */
private val LANDINGS = listOf("login", "intro", "perch", "brand")

/**
 * Draws the leaf at the splash icon, releases the splash in the next frame, then glides the leaf onto Nagi's caping on the
 * first screen (or the header's mark) on the screen spring; there the mark becomes him. If no seat reports in time, the
 * leaf stays put and fades as the splash goes.
 */
@Composable fun LaunchMark(handoff: LaunchHandoff, target: MarkTarget, flight: NagiFlight, onDone: () -> Unit) {
    val progress = remember(handoff) { Animatable(0f) }
    val fade = remember(handoff) { Animatable(1f) }
    var seat by remember(handoff) { mutableStateOf<String?>(null) }
    LaunchedEffect(handoff) {
        target.flying = true
        flight.heading = NagiFlight.ANY
        if (flight.plan == 0) flight.plan = 1
        try {
            withFrameNanos { }          // this frame draws our leaf over the splash leaf
            withFrameNanos { }
            handoff.release()
            // The splash leaves asynchronously; flying before it has gone would start the flight unseen (measured on API 35:
            // the first visible frame already tilted and shrunk). Wait for it, then rest a beat before lifting off.
            withTimeoutOrNull(600) { while (!handoff.gone()) withFrameNanos { } }
            withFrameNanos { }
            delay(120)
            withTimeoutOrNull(800) { snapshotFlow { LANDINGS.any { it in flight.seats } }.first { it } }
            withFrameNanos { }          // one more frame, for a better seat that reports just after the first
            seat = LANDINGS.firstOrNull { it in flight.seats }
            val key = seat
            if (key != null) {
                flight.landing.snapTo(0f)
                flight.heading = key
                flight.sweep = 0f
                flight.aloft = flight.plan
                progress.animateTo(1f, Motion.screen()) { flight.sweep = value }
                flight.landed = flight.plan
                flight.landing.animateTo(1f, tween(140, easing = LinearEasing))   // his seat shows under the mark…
                target.flying = false
                fade.animateTo(0f, tween(180, easing = LinearEasing))               // …then the mark gives way to him
            } else fade.animateTo(0f, Motion.fade(200))   // nowhere to land: the leaf fades, it never just vanishes
        } finally {
            target.flying = false
            flight.heading = null
            flight.landed = flight.plan
            onDone()
        }
    }
    // A gliding leaf, not a shrinking icon: it drifts sideways first, then rises to its place on a curve, tilting once
    // and levelling out as it lands. The tilt follows the same monotonic progress, so it never swings back.
    val density = LocalDensity.current
    val from = handoff.from
    val dest = seat?.let { flight.seats[it] }?.let(::markIn) ?: from
    val p = progress.value
    val size = androidx.compose.ui.geometry.lerp(from.size, dest.size, p)
    val bend = Offset(from.center.x * .35f + dest.center.x * .65f, from.center.y)
    val center = from.center * (1 - p) * (1 - p) + bend * (2 * p * (1 - p)) + dest.center * (p * p)
    Box(Modifier.graphicsLayer {
        translationX = center.x - size.width / 2
        translationY = center.y - size.height / 2
        rotationZ = -14f * sin(PI * p).toFloat()
        alpha = fade.value
    }) {
        with(density) { BrandMark(Modifier.size(size.width.toDp(), size.height.toDp())) }
    }
}

/**
 * Before the handoff: the leaf where the API 31+ splash draws it (a 192 dp icon in the window centre), so a frame of our
 * window between the system's splash and its copy in our window looks the same. If no handoff comes in 1.5 s (a start
 * without a splash), the stand-in hands its own leaf to [LaunchMark], which flies it onto Nagi as after a splash.
 */
@Composable fun SplashStandIn(target: MarkTarget, flight: NagiFlight, onLaunch: (LaunchHandoff) -> Unit) {
    val at = remember { arrayOfNulls<Rect>(1) }     // where the leaf is in the window; read once, so not state
    LaunchedEffect(Unit) {
        delay(1500)
        target.curtainUp = true
        val from = at[0]
        if (from != null) onLaunch(LaunchHandoff(from, release = {}))
        else { target.flying = false; flight.heading = null; flight.hurry() }
    }
    BoxWithConstraints(Modifier.fillMaxSize().clearAndSetSemantics { }) {
        val side = 192.dp
        val f = splashMarkFraction
        BrandMark(Modifier.offset(maxWidth / 2 - side / 2 + side * f.left, maxHeight / 2 - side / 2 + side * f.top)
            .size(side * f.width, side * f.height)
            .onGloballyPositioned { at[0] = Rect(it.localToWindow(Offset.Zero), it.localToWindow(Offset(it.size.width.toFloat(), it.size.height.toFloat()))) })
    }
}

/**
 * The leaf as a toy: a tap turns it gently (with a tick), a drag pulls it along with growing resistance and lets it
 * glide home on a critically damped spring. The release speed toward home is capped at ω·distance, which keeps the
 * spring from crossing its rest point: the leaf comes back, it never bounces past.
 */
fun Modifier.leafPlay(onTap: () -> Unit = {}): Modifier = composed {
    if (LocalReducedMotion.current) return@composed pointerInput(onTap) { detectTapGestures { onTap() } }
    val haptics = rememberHaptics()
    val tapped by rememberUpdatedState(onTap)
    val scope = rememberCoroutineScope()
    val shown = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    val turn = remember { Animatable(0f) }
    val limit = with(LocalDensity.current) { 36.dp.toPx() }
    val omega = sqrt(380f)
    fun soft(v: Float) = limit * tanh(v / limit)
    fun home(velocity: Offset) {
        val x = shown.value
        fun cap(v: Float, at: Float) = if (v * at < 0) v.coerceIn(-omega * abs(at), omega * abs(at)) else v
        scope.launch { shown.animateTo(Offset.Zero, spring(dampingRatio = 1f, stiffness = 380f), Offset(cap(velocity.x, x.x), cap(velocity.y, x.y))) }
    }
    graphicsLayer {
        translationX = shown.value.x
        translationY = shown.value.y
        rotationZ = turn.value + shown.value.x / limit * 12f
    }.pointerInput(Unit) {
        detectTapGestures {
            haptics.tick()
            tapped()
            scope.launch { turn.animateTo(-18f, tween(220, easing = Motion.Emphasized)); turn.animateTo(0f, Motion.element()) }
        }
    }.pointerInput(Unit) {
        var raw = Offset.Zero
        val tracker = VelocityTracker()
        detectDragGestures(
            onDragStart = { raw = shown.value; tracker.resetTracking(); scope.launch { shown.stop() } },
            onDragEnd = { val v = tracker.calculateVelocity(); home(Offset(v.x, v.y) * .5f) },
            onDragCancel = { home(Offset.Zero) },
        ) { change, drag ->
            change.consume()
            raw += drag
            tracker.addPosition(change.uptimeMillis, raw)
            scope.launch { shown.snapTo(Offset(soft(raw.x), soft(raw.y))) }
        }
    }
}

/** True while a signature move is on: blocks composed now rise in instead of appearing at once. */
val LocalEntrance = compositionLocalOf { false }

/**
 * One block of a screen rises 8 dp and fades in, [order] × 40 ms after the move's first 200 ms. Outside the two
 * signature moves, or with reduced motion, the block is simply there.
 */
fun Modifier.reveal(order: Int, rise: Dp = 8.dp): Modifier = composed {
    val entering = LocalEntrance.current && !LocalReducedMotion.current
    val shown = remember { Animatable(if (entering) 0f else 1f) }
    val target = LocalMarkTarget.current
    LaunchedEffect(Unit) {
        if (shown.value < 1f) {
            // Wait for the splash to lift, then for the launch mark to land on Nagi (12b: he comes first and the screen
            // builds around him), each at most 1.5 s so content can never stay hidden; then rise in.
            if (target != null) withTimeoutOrNull(1500) { snapshotFlow { target.curtainUp }.first { it } }
            val landed = target != null && target.flying && withTimeoutOrNull(1500) { snapshotFlow { target.flying }.first { !it } } != null
            delay((if (landed) 60L else 200L) + 40L * order)
            shown.animateTo(1f, Motion.fade(320))
        }
    }
    // A positive rise comes up from below; a negative one comes down from above (Ritsu dropping in on Welcome).
    val travel = with(LocalDensity.current) { rise.toPx() }
    graphicsLayer { alpha = shown.value; translationY = (1f - shown.value) * travel }
}

/**
 * Where the flying Nagi is at [p] (0 at [from], 1 at [to]), as a box: his size eases from one seat's to the other's, and
 * his centre takes an arc that rises [hop] over the higher of the two before it comes down, never above [ceiling].
 */
internal fun flightFrame(from: Rect, to: Rect, p: Float, hop: Float, ceiling: Float): Rect {
    val size = Size(from.width + (to.width - from.width) * p, from.height + (to.height - from.height) * p)
    val a = from.center
    val b = to.center
    val bend = Offset((a.x + b.x) / 2f, maxOf(minOf(a.y, b.y) - hop, ceiling))
    val c = a * ((1 - p) * (1 - p)) + bend * (2 * p * (1 - p)) + b * (p * p)
    return Rect(Offset(c.x - size.width / 2f, c.y - size.height / 2f), size)
}

/** How long he flies: longer for a longer way, between 0.62 and 0.98 s, so a short hop is not a slow drift. */
internal fun flightMs(from: Rect, to: Rect, density: Float) =
    (520f + .42f * (to.center - from.center).getDistance() / density).roundToInt().coerceIn(620, 980)

/**
 * Flies Nagi from the seat [from] to the seat [to] (12b). He waits at most 0.9 s for the new seat to report (its screen
 * composes first); with none, he fades where he is. A newer flight cancels this one, which then lets go of every seat.
 */
internal suspend fun NagiFlight.fly(from: String, to: String, density: Float) {
    val start = seats[from] ?: run { landed = plan; return }
    try {
        lift = start; leaving = from
        // sweep still holds the last flight's 1: reset it before aloft names this flight, or the cards wake at once.
        landing.snapTo(0f); shown.snapTo(1f); progress.snapTo(0f); sweep = 0f
        heading = to
        val end = withTimeoutOrNull(900) { snapshotFlow { seats[to] }.first { it != null } }
        if (end == null) { shown.animateTo(0f, tween(200)); return }
        look = sign(end.center.x - start.center.x) * .85f
        aloft = plan
        progress.animateTo(1f, tween(flightMs(start, end, density), easing = GLIDE)) { sweep = value }
        landed = plan
        landing.animateTo(1f, tween(140, easing = LinearEasing))   // the seat shows under him…
        shown.animateTo(0f, tween(180, easing = LinearEasing))      // …then he gives way to it
    } finally {
        heading = null; leaving = null; lift = null; landed = plan
    }
}

/**
 * The Nagi in the air between two seats, over everything and out of TalkBack's way (the screens say where he went). Placed
 * and sized in the layout phase from the live seat, so a moving seat (the introduction's camera) never recomposes him.
 * He leans into the way he flies and is upright at both ends; he looks where he goes.
 */
@Composable internal fun NagiFlier(flight: NagiFlight) {
    val start = flight.lift ?: return
    val key = flight.heading ?: return
    val density = LocalDensity.current
    val hop = with(density) { 40.dp.toPx() }
    val ceiling = with(density) { 56.dp.toPx() }
    Box(Modifier.fillMaxSize().clearAndSetSemantics { }) {
        Nagi(Modifier.layout { measurable, _ ->
            val end = flight.seats[key] ?: start
            val p = flight.progress.value
            val r = flightFrame(start, end, p, hop + abs(end.center.x - start.center.x) * .12f, ceiling)
            val placeable = measurable.measure(Constraints.fixed(r.width.roundToInt().coerceAtLeast(1), r.height.roundToInt().coerceAtLeast(1)))
            layout(placeable.width, placeable.height) {
                placeable.placeWithLayer(r.left.roundToInt(), r.top.roundToInt()) {
                    rotationZ = sign(end.center.x - start.center.x) * 8f * sin(PI * p).toFloat()
                    alpha = flight.shown.value
                }
            }
        }, face = Face.Happy, look = flight.look, draggable = false)
    }
}

/**
 * A card that arrives with Nagi (12b): it waits, unseen, until he has flown past its place (its top as a share of the
 * window, so cards come in top to bottom while he crosses the screen) and then rises in. If his flight never starts, or a
 * finger touches the screen, it comes in at once; it never waits more than 2.4 s.
 */
@Composable internal fun Modifier.wake(flight: NagiFlight): Modifier {
    val waits = remember { if (flight.landed < flight.plan) flight.plan else 0 }
    if (waits == 0) return this
    val shown = remember { Animatable(0f) }
    var share by remember { mutableFloatStateOf(Float.NaN) }
    LaunchedEffect(Unit) {
        withTimeoutOrNull(2_400) {
            snapshotFlow { flight.landed >= waits || flight.aloft >= waits && !share.isNaN() && flight.sweep >= share }.first { it }
        }
        shown.animateTo(1f, tween(420, easing = Motion.Emphasized))
    }
    val rise = with(LocalDensity.current) { 14.dp.toPx() }
    return onGloballyPositioned {
        val top = it.localToWindow(Offset.Zero).y
        share = (top / it.findRootCoordinates().size.height).coerceIn(0f, 1f) * .9f
    }.graphicsLayer { alpha = shown.value; translationY = (1f - shown.value) * rise }
}
