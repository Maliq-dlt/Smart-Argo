package id.smartagro.app

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sign
import kotlin.math.sin
import androidx.compose.animation.core.FastOutSlowInEasing
import kotlin.random.Random
import kotlin.math.abs
import kotlin.math.roundToInt
import androidx.compose.animation.core.withInfiniteAnimationFrameNanos

/** The pot Hari ini puts first, reported by that screen so Nagi talks about the pot the owner is looking at. */
internal val LocalGardenReaction = staticCompositionLocalOf<MutableState<GardenReaction?>?> { null }
internal val LocalMascotSubject = staticCompositionLocalOf<MutableState<String?>?> { null }

/**
 * Things on the current screen Nagi may stroll under and look up at from the tab bar (section 18): the nearest visible
 * pot on Hari ini, or chart on Aktivitas. Stored as window bounds keyed by id so leaving composition clears them.
 */
@Stable internal class NagiInterest {
    internal var scrubbing by mutableStateOf(false)
    internal val targets = mutableStateMapOf<String, Rect>()
    /** The visible target closest to the tab bar ([barTop] in window px), or null when none stands above it. */
    internal fun nearest(barTop: Float): Rect? = targets.values
        .filter { it.width > 1f && it.height > 1f && it.bottom > 0f && it.top < barTop }
        .maxByOrNull { minOf(it.bottom, barTop) }
}
internal val LocalNagiInterest = staticCompositionLocalOf<NagiInterest?> { null }

// Observe the chart without consuming the gesture its picker or list needs.
internal fun Modifier.nagiScrub() = composed {
    val interest = LocalNagiInterest.current ?: return@composed this
    pointerInput(interest) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            interest.scrubbing = true
            try {
                while (awaitPointerEvent(PointerEventPass.Initial).changes.any { it.pressed }) Unit
            } finally {
                interest.scrubbing = false
            }
        }
    }
}

/** Reports this composable as a point of interest Nagi may stop under and gaze at from the tab bar (section 18). */
internal fun Modifier.nagiInterest(key: String): Modifier = composed {
    val interest = LocalNagiInterest.current ?: return@composed this
    DisposableEffect(key) { onDispose { interest.targets.remove(key) } }
    onGloballyPositioned {
        val box = Rect(it.localToWindow(Offset.Zero), it.localToWindow(Offset(it.size.width.toFloat(), it.size.height.toFloat())))
        if (interest.targets[key] != box) interest.targets[key] = box
    }
}

/** Where Nagi stops on the bar to inspect a target, and his upward-sideways gaze (-1..1). */
internal data class InterestStop(val x: Float, val lookX: Float, val lookY: Float)

/** Picks a perch x slightly beside [target] so Nagi looks up and sideways toward it, clamped to [margin]..[maxX]. */
internal fun interestStopFor(target: Rect, nagiWidth: Float, margin: Float, maxX: Float): InterestStop {
    val offset = nagiWidth * .45f
    val leftSide = target.center.x - offset - nagiWidth / 2f
    val rightSide = target.center.x + offset - nagiWidth / 2f
    val x = when {
        leftSide in margin..maxX -> leftSide
        rightSide in margin..maxX -> rightSide
        else -> (target.center.x - nagiWidth / 2f).coerceIn(margin, maxX)
    }
    val dx = target.center.x - (x + nagiWidth / 2f)
    val lookX = (dx / (nagiWidth * .6f)).coerceIn(-.9f, .9f).let {
        if (abs(it) < .25f) .45f * (if (dx < 0f) -1f else 1f) else it
    }
    return InterestStop(x, lookX, -.9f)
}

/** How long Nagi waits, left off the tab bar and untouched, before he goes home to it (section 18). */
internal const val NAGI_HOME_AFTER_MS = 45_000L
/** How long Nagi glances down toward the tab bar before walking home to it (section 18). */
internal const val NAGI_HOME_LOOK_MS = 450L
/** Whether a saved place ([FloatingNagi]'s `left`, x and y as shares of the room) is on the bar; null is his perch. */
internal fun onBarNow(left: FloatArray?) = left?.let { it[1] > .999f } ?: true
/** How long Nagi sits in full view when he has something to show, before he slips behind the bar (38f). */
internal const val NAGI_SEEN_MS = 2_000L
private const val GREETING = "Hai, aku Nagi. Ketuk aku untuk kabar pot, ketuk dua kali untuk bertanya. Geser aku ke mana saja."

/**
 * Nagi over the whole app (spec 2026-12-06): he perches on the tab bar's top edge, his feet behind the glass, and can be
 * carried anywhere with one finger. Carried, he hangs from where he is held and leans against the motion (a critically
 * damped spring, so he comes back upright without swinging past it), lifts a little, smiles and looks where he goes. Let go
 * near the bar and he settles back onto it; anywhere else he stays. One tap: a line about the pot; two taps: ask him.
 */
@Composable internal fun FloatingNagi(model: AgroViewModel, state: AppState, subject: String?, scrolled: () -> Float, visible: Boolean) {
    val unit = (when (state.screen) {
        Screen.Products -> state.units.firstOrNull { it.id == subject }
        // In Aktivitas he speaks about the pot chosen there.
        Screen.History -> state.units.firstOrNull { it.id == state.activityPot } ?: state.selectedUnit ?: state.units.firstOrNull()
        else -> null
    })
        ?: state.selectedUnit ?: state.units.firstOrNull { it.id == subject } ?: state.units.firstOrNull()
    val now = rememberNow()
    val still = LocalReducedMotion.current
    val interest = LocalNagiInterest.current
    val context = LocalContext.current
    AnimatedVisibility(visible, Modifier.fillMaxSize(),
        enter = if (still) EnterTransition.None else fadeIn(tween(300, 150, Motion.Emphasized)),
        exit = if (still) ExitTransition.None else fadeOut(tween(150))) {
        // The hello is said once on this phone, the first time he is on screen.
        val greeting = remember { context.getSharedPreferences("mascot", Context.MODE_PRIVATE).let { prefs ->
            if (prefs.getBoolean("greeted", false)) null else GREETING.also { prefs.edit().putBoolean("greeted", true).apply() }
        } }
        var hostTop by remember { mutableFloatStateOf(0f) }
        BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().onGloballyPositioned { hostTop = it.localToWindow(Offset.Zero).y }) {
            val density = LocalDensity.current
            val haptics = rememberHaptics()
            val scope = rememberCoroutineScope()
            val nav = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val width = 78.dp
            val (w, h, margin, near) = with(density) { listOf(width.toPx(), (width / NAGI_RATIO).toPx(), 10.dp.toPx(), 64.dp.toPx()) }
            val maxX = constraints.maxWidth - w - margin
            // The capsule's top edge (10 dp under it, 62 dp tall). He sits on it: the edge hides only his feet, so his whole
            // face shows (cut under the eyes, as on the icon, he read as stuck behind the bar; Maliq 6 Des).
            val barTop = constraints.maxHeight - with(density) { (nav + 72.dp).toPx() }
            val perch = Offset(maxX - with(density) { 22.dp.toPx() }, barTop - h * .92f)
            // Where he was left, as a share of the room, so it survives rotation; null while he sits on his perch.
            var left by rememberSaveable { mutableStateOf<FloatArray?>(null) }
            fun placed() = left?.let { Offset(it[0] * maxX, it[1] * perch.y) } ?: perch
            val at = remember { Animatable(placed(), Offset.VectorConverter) }
            LaunchedEffect(maxX, perch) { at.snapTo(placed()) }
            var held by remember { mutableStateOf(false) }
            var talking by remember { mutableStateOf(false) }
            var activity by remember { mutableIntStateOf(0) }
            var dismissBubble by remember { mutableIntStateOf(0) }
            var lean by remember { mutableFloatStateOf(0f) }
            val tilt by animateFloatAsState(if (still) 0f else lean, spring(1f, Spring.StiffnessLow), label = "Nagi condong")
            val lift by animateFloatAsState(if (held && !still) 1.08f else 1f, tween(220, easing = Motion.Emphasized), label = "Nagi terangkat")
            // Alive at rest, never a sticker: a slow breath from the bar's edge up, and now and then a look across the
            // screen. Both ease in and out (no spring, nothing to overshoot) and both stop while he is carried or under
            // reduced motion. The breath is read in the layer, so it redraws one layer and never recomposes.
            // It rises a few points in 3.6 seconds: 30 pictures a second are smooth, and the phone rests in between.
            val breath = remember { mutableFloatStateOf(0f) }
            if (!still) LaunchedEffect(Unit) {
                while (true) { delay(27); withInfiniteAnimationFrameNanos { breath.floatValue = (it / 1e9 / 3.6 % 1.0 * 2 * PI).toFloat() } }
            }
            val alive by animateFloatAsState(if (still || held) 0f else 1f, tween(400, easing = Motion.Emphasized), label = "Nagi hidup")
            var glance by remember { mutableStateOf<Float?>(null) }
            var homeGaze by remember { mutableStateOf<Offset?>(null) }
            var interestGaze by remember { mutableStateOf<Offset?>(null) }
            val onBar = onBarNow(left)
            val scroll by rememberUpdatedState(scrolled)
            var busy by remember { mutableStateOf(false) }
            // 38f: in full view he covers the words above the bar, so he rests behind it with only his caping showing. He
            // comes out when there is something to show (this pot was watered or its state changed) or when he is touched.
            var rest by rememberSaveable { mutableStateOf(greeting == null) }
            val facts = remember(state, unit, now) { unit?.let { potFacts(state, it, now) } }
            val watered = unit != null && state.pendingCare?.unitId == unit.id
            val mood = moodFace(facts)
            var known by remember { mutableStateOf(unit?.id to mood) }
            // Between the big number and the button, so he never stands on Urungkan (Maliq 23 Dec).
            val gap = (maxX * .4f).coerceIn(margin, maxX)
            LaunchedEffect(unit?.id, mood, watered) {
                val news = state.screen in listOf(Screen.Products, Screen.History) && (watered || known.first == unit?.id && known.second != mood)
                known = unit?.id to mood
                if (!news) return@LaunchedEffect
                if (state.screen == Screen.Products && onBarNow(left) && !held && !talking) {
                    val to = Offset(gap, perch.y)
                    if (still) at.snapTo(to) else at.animateTo(to, tween(420, easing = FastOutSlowInEasing))
                    left = floatArrayOf(gap / maxX, 1f)
                }
                rest = false
            }
            LaunchedEffect(talking, held) { if (talking || held) rest = false }
            // The first visit to Aktivitas: he comes along, looks over the bar, then only his leaves stay up.
            var cameAlong by rememberSaveable { mutableStateOf(false) }
            LaunchedEffect(state.screen) {
                if (state.screen != Screen.History || cameAlong) return@LaunchedEffect
                delay(450)
                cameAlong = true
                rest = false
            }
            LaunchedEffect(rest, talking, held, onBar, mood, watered) {
                if (rest || talking || held || !onBar) return@LaunchedEffect
                delay(NAGI_SEEN_MS)
                rest = true
            }
            LaunchedEffect(interest) {
                var last = scroll()
                snapshotFlow { scroll() to (interest?.scrubbing == true) }.collectLatest { (position, scrubbing) ->
                    if (position != last || scrubbing) { busy = true; rest = true }
                    last = position
                    if (!scrubbing && busy) {
                        delay(700)
                        busy = false
                    }
                }
            }
            // The newest reading stands at the end of a chart, just where he sits: over a chart he only peeks.
            val overChart by remember(interest, barTop, h) { derivedStateOf {
                interest?.targets?.any { (key, box) -> key.startsWith("chart-") && box.top < hostTop + barTop && box.bottom > hostTop + barTop - h } == true
            } }
            val hide = (busy || rest || overChart) && onBar && !talking && !held
            val sink = animateFloatAsState(if (hide) 1f else 0f, when {
                still -> tween(Motion.REDUCED_FADE, easing = Motion.Emphasized)
                hide -> Motion.element()
                else -> Motion.screen()
            }, label = "Nagi mengintip")
            // How much of the caping shows while he rests: on Hari ini its tip, on a page of text nothing, or it would cover words.
            val tip by animateFloatAsState(if (state.screen != Screen.Account) with(density) { 22.dp.toPx() } else 0f, tween(300, easing = Motion.Emphasized), label = "Ujung caping")
            val depth = h * .92f
            // Now and then, while he sits on the bar, he gets up and walks along it to another seat: eased start and stop,
            // a step every 16 dp as a smooth up-and-down (one cosine per step, nothing sprung), leaning and looking the way
            // he goes. When the screen reports a pot or chart above the bar, he stops under it and looks up for a moment.
            var walkFrom by remember { mutableFloatStateOf(Float.NaN) }
            var walkYFrom by remember { mutableFloatStateOf(Float.NaN) }
            var walkDir by remember { mutableFloatStateOf(0f) }
            val stride = with(density) { 16.dp.toPx() }
            val stepUp = with(density) { 2.5.dp.toPx() }
            LaunchedEffect(still, held, talking) {
                glance = null
                if (!still && !held && !talking) while (true) {
                    delay(Random.nextLong(6_000, 10_000))
                    if (homeGaze == null && interestGaze == null && walkDir == 0f) {
                        glance = if (Random.nextBoolean()) -.85f else .85f
                        delay(1_500); glance = null
                    }
                }
            }
            // Left somewhere off the bar and untouched for a while (section 18), he looks down toward the bar first, then
            // walks smoothly home to it (eased tween, no spring/bounce). Dragging, tapping or talking restarts the wait;
            // under reduced motion he stays where he was put.
            LaunchedEffect(still, held, talking, activity, onBar, left) {
                homeGaze = null
                if (still || held || talking || onBar) return@LaunchedEffect
                delay(NAGI_HOME_AFTER_MS)
                val to = Offset(at.value.x.coerceIn(margin, maxX), perch.y)
                homeGaze = Offset(sign(perch.x - at.value.x) * .35f, 1f)
                delay(NAGI_HOME_LOOK_MS)
                val pace = with(density) { 90.dp.toPx() }
                val ms = (abs(to.y - at.value.y) / pace * 1000).toInt().coerceIn(700, 2200)
                walkYFrom = at.value.y
                try { at.animateTo(to, tween(ms, easing = FastOutSlowInEasing)) }
                finally { walkYFrom = Float.NaN; homeGaze = null }
                left = if (abs(to.x - perch.x) < 1f) null else floatArrayOf(to.x / maxX, 1f)
            }
            LaunchedEffect(still, held, talking, onBar, maxX, perch, busy) {
                interestGaze = null
                if (still || held || talking || !onBar || busy) return@LaunchedEffect
                val pace = with(density) { 52.dp.toPx() }
                while (true) {
                    delay(Random.nextLong(12_000, 22_000))
                    val from = at.value.x
                    val span = maxX - margin
                    val target = interest?.nearest(hostTop + barTop)
                    val stop = target?.let { interestStopFor(it, w, margin, maxX) }
                    val to = if (stop != null && abs(stop.x - from) >= with(density) { 12.dp.toPx() }) stop.x else {
                        var pick = margin + Random.nextFloat() * span
                        if (abs(pick - from) < span * .25f) pick = if (from > margin + span / 2) from - span * .4f else from + span * .4f
                        pick.coerceIn(margin, maxX)
                    }
                    walkFrom = from; walkDir = sign(to - from)
                    try { at.animateTo(Offset(to, perch.y), tween((abs(to - from) / pace * 1000).toInt().coerceIn(900, 4000), easing = FastOutSlowInEasing)) }
                    finally { walkDir = 0f; walkFrom = Float.NaN }
                    left = if (abs(to - perch.x) < 1f) null else floatArrayOf(to / maxX, 1f)
                    val seen = interest?.nearest(hostTop + barTop)
                    if (seen != null) {
                        val dx = seen.center.x - (to + w / 2f)
                        val gx = (dx / (w * 1.1f)).coerceIn(-.9f, .9f).let { if (abs(it) < .2f) .4f * (if (dx < 0f) -1f else 1f) else it }
                        interestGaze = Offset(gx, -.9f)
                        delay(3_200)
                        interestGaze = null
                    }
                }
            }
            // Under reduced motion Nagi neither walks nor goes home; only his gaze shifts quietly to the nearest target.
            val stillGaze = if (still && onBar && !held) interest?.nearest(hostTop + barTop)?.let { seen ->
                val dx = seen.center.x - (at.value.x + w / 2f)
                val gx = (dx / (w * 1.4f)).coerceIn(-.9f, .9f).let { if (abs(it) < .2f) .4f * (if (dx < 0f) -1f else 1f) else it }
                Offset(gx, -.9f)
            } else null
            val walkLean by animateFloatAsState(if (still) 0f else walkDir * 4f, tween(300, easing = Motion.Emphasized), label = "Nagi berjalan")
            // Reduced motion: he fades out, changes place unseen, and fades back in.
            fun sunk() = if (still) (if (sink.value > .5f) 1f else 0f) else sink.value
            val carry = Modifier
                .offset { IntOffset(at.value.x.roundToInt(), at.value.y.roundToInt()) }
                .width(width)
                .nagiSeat("perch")
                .graphicsLayer {
                    translationY = sunk() * (depth - tip)
                    alpha = if (still) abs(2f * sink.value - 1f) else 1f
                }
                .drawWithContent {
                    if (sunk() == 0f) drawContent()
                    else clipRect(bottom = size.height - sunk() * (size.height - tip)) {
                        this@drawWithContent.drawContent()
                    }
                }
                .graphicsLayer { rotationZ = tilt; scaleX = lift; scaleY = lift; transformOrigin = TransformOrigin(.5f, .2f) }
                .graphicsLayer {
                    val b = sin(breath.floatValue) * alive
                    scaleX = 1f - .008f * b; scaleY = 1f + .018f * b; transformOrigin = TransformOrigin(.5f, NAGI_PEEK)
                    val walked = when {
                        !walkFrom.isNaN() -> abs(at.value.x - walkFrom)
                        !walkYFrom.isNaN() -> abs(at.value.y - walkYFrom)
                        else -> Float.NaN
                    }
                    val bob = if (walked.isNaN()) 0f else (1f - cos(2f * PI.toFloat() * walked / stride)) / 2f * stepUp
                    rotationZ = walkLean
                    if (!held) translationY = -bob
                }
                .pointerInput(maxX, perch) {
                    var last = 0L
                    fun settle() {
                        held = false; lean = 0f
                        val home = abs(at.value.y - perch.y) < near
                        val target = if (home) Offset(at.value.x, perch.y) else at.value
                        left = if (home && abs(target.x - perch.x) < 1f) null else floatArrayOf(target.x / maxX, target.y / perch.y)
                        scope.launch { at.animateTo(target, spring(1f, Spring.StiffnessMediumLow)) }
                        if (home) haptics.tick()
                    }
                    detectDragGestures(
                        onDragStart = { held = true; dismissBubble++; interestGaze = null; homeGaze = null; last = 0L; haptics.tick(); scope.launch { at.stop() } },
                        onDragEnd = ::settle, onDragCancel = ::settle,
                    ) { change, amount ->
                        change.consume()
                        val dt = if (last == 0L) .016f else ((change.uptimeMillis - last).coerceIn(8L, 64L)) / 1000f
                        last = change.uptimeMillis
                        // Held near his caping, he swings like something carried: moving right, his feet trail left.
                        lean = lean * .6f + (amount.x / dt / 1400f * 14f).coerceIn(-14f, 14f) * .4f
                        val next = Offset((at.value.x + amount.x).coerceIn(margin, maxX), (at.value.y + amount.y).coerceIn(0f, perch.y))
                        scope.launch { at.snapTo(next) }
                    }
                }
            val activeGaze = homeGaze ?: interestGaze ?: stillGaze
            TalkingMascot(model, unit?.id, Speaker.Nagi, { unit?.let { potFacts(state, it, now) } }, carry,
                reaction = LocalGardenReaction.current?.value.takeIf { state.screen == Screen.Products },
                face = if (held || watered) Face.Happy else mood,
                look = when { held -> (lean / 14f).coerceIn(-1f, 1f); walkDir != 0f -> walkDir * .9f; activeGaze != null -> activeGaze.x; else -> glance },
                lookY = if (held || walkDir != 0f) null else activeGaze?.y,
                draggable = false, greeting = greeting, dismissBubble = dismissBubble,
                onActivity = { activity++; interestGaze = null },
                onTalkingChange = { talking = it })
        }
    }
}
