package id.smartagro.app

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * The springs of glass-slide-to-confirm.tsx (Liquid Glass UI, MIT, (c) 2026 Bilal Abdullah Gürşen; see LiquidKit.kt), its
 * constants and its order of events: the thumb pulls a fill whose tail lags and pinches off, the track swells around the held
 * thumb like a membrane, the end confirms by itself, then the track draws in to a ring with a spinner, and a check or the way
 * home follows. In dp.
 */
internal class SlideMotion {
    var width = 0f
    var h = 56f
    val d get() = h - 8
    val travel get() = max(1f, width - h)
    val x = LiquidSpring()
    val tail = LiquidSpring()
    val press = LiquidSpring()
    private val swell = LiquidSpring()
    val collapse = LiquidSpring()
    val spin = LiquidSpring()
    val dissolve = LiquidSpring()
    val morph = LiquidSpring()
    private val popX = LiquidSpring()
    private val popY = LiquidSpring()
    private var dragging = false
    private var dragGoal = 0f
    private var homing = false
    private var arrived = false
    private var reopening = false
    private var greeted = false
    var locked = false
        private set
    var onArrive: () -> Unit = {}

    val progress get() = clamp(x.x / travel)
    val drawn get() = clamp(collapse.x)
    val off get() = drawn * travel
    private val speed get() = clamp(abs(x.v) / (22 * d))
    private val squash get() = min(.2f, 1.15f * (if (dragging) 0f else max(0f, -x.x)) / d)
    /** Where the thumb sits: past the start it leans in only as far as its squashed edge stays inside the track. */
    val shown get() = max(x.x, -(4 + d / 2 * squash))
    /** Against the start the wall gives a little; past the end the track stretches after the thumb. */
    val lead get() = min(16f, .75f * min(4f, max(0f, -shown)))
    val stretch get() = min(16f, .78f * max(0f, shown - travel))
    val stretchX get() = (1 + .2f * speed) * (1 - squash) * (1 + .12f * popX.x)
    val stretchY get() = (1 - .12f * speed) * (1 + .6f * squash) * (1 + .12f * popY.x)
    val fade get() = (1 - .7f * progress) * (1 - ramp(0f, 1f / 3, drawn))
    /** The membrane: how far the held thumb pushes the track outward. */
    val amp get() = max(0f, swell.x) * .043f * h * (1 + .8f * speed)

    fun drag(goal: Float) { if (!locked) { dragging = true; homing = false; dragGoal = goal; if (goal >= travel) commit() } }
    /** The source also confirms on a flick from half way. Here the slide deletes an account, so it must be a full one. */
    fun release() {
        if (!dragging) return
        dragging = false
        if (dragGoal / travel >= .9f) commit()
    }
    fun commit() { locked = true; dragging = false }
    /** The action ended without a success, or never may start: the track opens and the thumb goes home. */
    fun reopen() { if (arrived) { arrived = false; reopening = true } else if (!reopening) locked = false }

    fun step(dt: Float, still: Boolean, busy: Boolean): Boolean {
        val goal = if (locked) travel else if (dragging) (if (dragGoal < 0) 4 * dragGoal / (d / 2 - dragGoal) else min(dragGoal, travel)) else 0f
        var moving = false
        if (still) { x.snap(goal); tail.snap(goal); swell.snap(0f); press.snap(0f) } else {
            val a = if (dragging) x.step(goal, 40f, .999f, dt) else if (homing) x.step(goal, 22f, .75f, dt) else x.step(goal, 14f, .75f, dt)
            if (!a) homing = false
            val open = dragging || abs(x.x - goal) > d * .06f
            val b = press.step(if (open) 1f else 0f, 16f, .6f, dt)
            val c = tail.step(x.x, 17f, .8f, dt)
            val e = swell.step(if (dragging) 1f else 0f, 24f, .32f, dt)
            moving = a || b || c || e
        }
        if (locked && !arrived && !reopening && width > 0f && abs(x.x - travel) <= d * .06f) { arrived = true; onArrive(); moving = true }
        val to = if (arrived) 1f else 0f
        if (still) collapse.snap(to) else moving = collapse.step(to, 13.4f, 1f, dt) || moving
        if (reopening && collapse.x <= .09f) { reopening = false; locked = false; homing = true; moving = true }
        // A success shows only once the track has drawn in around the thumb.
        val confirmed = arrived && !busy && collapse.x > .99f
        if (confirmed && !greeted && !still) { popX.v += 29f; popY.v += 18.7f }
        greeted = confirmed
        val spinTo = if (busy && collapse.x > .6f) 1f else 0f
        val white = if (confirmed || (reopening && dissolve.x > .5f && collapse.x > .75f)) 1f else 0f
        val check = if (confirmed) 1f else 0f
        if (still) { spin.snap(spinTo); dissolve.snap(white); morph.snap(check); popX.snap(0f); popY.snap(0f) } else {
            val a = spin.step(spinTo, if (spinTo > 0) 18f else 40f, 1f, dt)
            val b = dissolve.step(white, 40f, 1f, dt)
            val c = morph.step(check, 20f, 1f, dt)
            val e = popX.step(0f, 17f, .42f, dt)
            val f = popY.step(0f, 12f, .34f, dt)
            moving = a || b || c || e || f || moving
        }
        return moving
    }

    /** The track's outline: a pill whose long edges rise in a bell around the thumb. In px. */
    fun track(path: Path, u: Float) {
        val left = off - lead
        val wide = width - off + lead + stretch
        val centre = 4 + shown + d / 2
        belled(path, left + h / 2, left + wide - h / 2, h / 2, h / 2, u) { rise(amp, it - centre) }
        path.close()
    }
    /** The fill's outline: the tail's pill and the thumb's disc, joined by a bridge that thins as they part. In px. */
    fun fill(path: Path, u: Float) {
        val r = d / 2
        val start = off + min(0f, shown + r * squash) + 4 + r
        val a = max(start, tail.x + 4 + r)
        val b = max(start, shown + 4 + r)
        val lift = { at: Float -> rise(amp * .8f, at - b) }
        belled(path, start, a, r, h / 2, u, if (b - a > .5f) b else null, lift)
        path.close()
    }
    val fillShown get() = between(clamp(press.x), 1f, clamp((max(tail.x, shown) - off - .5f) / 6))
    private fun rise(tall: Float, away: Float): Float { val q = away / (1.35f * d / 2); return tall * exp(-q * q) }

    private fun belled(path: Path, from: Float, to: Float, r: Float, mid: Float, u: Float, neckTo: Float? = null, rise: (Float) -> Float) {
        path.rewind()
        val steps = max(1, ((to - from) / 6).roundToInt())
        path.moveTo(from * u, (mid - r - rise(from)) * u)
        for (i in 1..steps) { val at = from + (to - from) * i / steps; path.lineTo(at * u, (mid - r - rise(at)) * u) }
        var end = to
        if (neckTo != null) {
            val gap = neckTo - to
            val waist = min(.2f * gap, .74f * r)
            val half = to + gap / 2
            path.cubicTo(half * u, (mid - r + waist) * u, half * u, (mid - r + waist) * u, neckTo * u, (mid - r - rise(neckTo)) * u)
            end = neckTo
        }
        val last = rise(end)
        path.arcTo(Rect((end - r) * u, (mid - r - last) * u, (end + r) * u, (mid + r + last) * u), -90f, 180f, false)
        if (neckTo != null) {
            val gap = neckTo - to
            val waist = min(.2f * gap, .74f * r)
            val half = to + gap / 2
            path.cubicTo(half * u, (mid + r - waist) * u, half * u, (mid + r - waist) * u, to * u, (mid + r + rise(to)) * u)
        }
        for (i in steps downTo 0) { val at = from + (to - from) * i / steps; path.lineTo(at * u, (mid + r + rise(at)) * u) }
        val first = rise(from)
        path.arcTo(Rect((from - r) * u, (mid - r - first) * u, (from + r) * u, (mid + r + first) * u), 90f, 180f, false)
    }
}

private val CHEVRON = floatArrayOf(9.5f, 5.5f, 16f, 12f, 9.5f, 18.5f)
private val CHECK = floatArrayOf(4.5f, 12.75f, 10.5f, 18.75f, 19.5f, 5.25f)

/** Slide to confirm, with Liquid Glass UI's own motion ([SlideMotion]). TalkBack confirms through a named action instead. */
@Composable internal fun SlideToConfirm(label: String, busyLabel: String, onConfirm: () -> Unit, enabled: Boolean, busy: Boolean,
                                       modifier: Modifier = Modifier) {
    val p = palette
    val context = LocalContext.current
    val haptics = rememberHaptics()
    val still = LocalReducedMotion.current
    val u = LocalDensity.current.density
    val tall = if (largeText()) 76f else 56f
    val action by rememberUpdatedState(onConfirm)
    val working by rememberUpdatedState(busy)
    var locked by remember(busy) { mutableStateOf(busy) }
    val active = enabled && !busy && !locked
    val motion = remember { SlideMotion() }
    motion.h = tall
    motion.onArrive = { if (!working) { haptics.tick(); UiSounds.play(context, UiSounds.Cue.Confirm); action() } }
    val clock = rememberLiquidClock { motion.step(it, still, working) }
    LaunchedEffect(busy, enabled) {
        if (busy) motion.commit() else motion.reopen()
        clock.wake()
    }
    fun confirm(): Boolean {
        if (!active) return false
        locked = true
        motion.commit(); clock.wake()
        return true
    }
    val glass = if (liquidGlassSupported) rememberLayerBackdrop() else null
    val thumb = { _: Size ->
        clock.frame
        val grown = 1 + .12f * Lens.swell(motion.press.x)
        val w = motion.d * grown * motion.stretchX * u
        val h = motion.d * grown * motion.stretchY * u
        Rect(Offset((4 + motion.shown + motion.d / 2) * u - w / 2, tall / 2 * u - h / 2), Size(w, h))
    }
    val clear = { clock.frame; clamp(motion.press.x) }
    val outline = remember { Path() }
    val fill = remember { Path() }
    val mark = remember { Path() }
    // Only ever drawn, and only while the label shows: one band of light crosses it every two seconds.
    val band = if (still || !active) null else rememberInfiniteTransition(label = "Kilau").animateFloat(0f, 1f, infiniteRepeatable(tween(2000, easing = LinearEasing), RepeatMode.Restart), label = "Kilau")
    val style = T.subhead.copy(fontSize = capped(15, 1.6f), lineHeight = capped(19, 1.6f))
    val words = Modifier.fillMaxWidth().padding(start = (tall + 4).dp, end = 16.dp)
    Box(modifier.fillMaxWidth().height(tall.dp)
        .onSizeChanged { motion.width = it.width / u; clock.wake() }
        .semantics(mergeDescendants = true) {
            if (active) customActions = listOf(CustomAccessibilityAction("Hapus akun", ::confirm)) else disabled()
            stateDescription = when { busy -> busyLabel; locked -> "Dikonfirmasi"; !enabled -> "Belum tersedia"; else -> "Belum digeser" }
        }
        .pointerInput(active, u) {
            if (!active) return@pointerInput
            awaitEachGesture {
                val first = awaitFirstDown()
                val from = motion.x.x
                val spot = first.position.x / u - 4 - from
                if (spot < -4 || spot > motion.d + 4) return@awaitEachGesture
                var moved = false
                try {
                    while (!motion.locked) {
                        val c = awaitPointerEvent().changes.firstOrNull { it.id == first.id } ?: break
                        if (c.isConsumed) break
                        val way = c.position - first.position
                        if (!moved && abs(way.y) > viewConfiguration.touchSlop && abs(way.y) > abs(way.x)) break   // the page scrolls
                        if (moved || abs(way.x) > viewConfiguration.touchSlop / 2) { moved = true; c.consume(); motion.drag(from + way.x / u); clock.wake() }
                        if (!c.pressed) break
                    }
                } finally {
                    motion.release()
                    if (motion.locked) locked = true
                    clock.wake()
                }
            }
        }) {
        Box(Modifier.fillMaxSize().openUnder { if (glass != null) thumb(it) else null }.backdropSource(glass), contentAlignment = Alignment.CenterStart) {
            Canvas(Modifier.fillMaxSize()) {
                clock.frame
                motion.track(outline, u)
                drawPath(outline, p.fill, alpha = 1 - clamp(motion.dissolve.x))
            }
            val said = if (busy) Modifier.clearAndSetSemantics { } else Modifier
            // The label is dim, and the lit copy shows through a band two dp wide for every letter.
            Text(label, words.then(said).graphicsLayer { clock.frame; alpha = motion.fade * if (band == null) 1f else .55f; translationX = 12 * motion.progress * u }, style = style, color = p.warn, textAlign = TextAlign.Center, maxLines = 2)
            if (band != null) Text(label, words.clearAndSetSemantics { }.graphicsLayer { clock.frame; alpha = motion.fade; translationX = 12 * motion.progress * u; compositingStrategy = CompositingStrategy.Offscreen }
                .drawWithContent {
                    drawContent()
                    val reach = 2f * label.length * u
                    val at = (-.25f + 1.5f * band.value) * size.width
                    drawRect(Brush.horizontalGradient(listOf(Color.Transparent, Color.Black, Color.Transparent), at - reach, at + reach), blendMode = BlendMode.DstIn)
                }, style = style, color = p.warn, textAlign = TextAlign.Center, maxLines = 2)
            Box(Modifier.fillMaxSize().drawBehind {
                clock.frame
                motion.fill(fill, u)
                drawPath(fill, p.warn, alpha = motion.fillShown)
            }.drawWithContent { clock.frame; if (motion.fillShown > .01f) clipPath(fill) { this@drawWithContent.drawContent() } }, contentAlignment = Alignment.CenterStart) {
                Text(label, words.clearAndSetSemantics { }.graphicsLayer { clock.frame; alpha = motion.fade * motion.fillShown; translationX = 12 * motion.progress * u }, style = style, color = Color.White, textAlign = TextAlign.Center, maxLines = 2)
            }
            Text(busyLabel, Modifier.fillMaxWidth().padding(start = 16.dp, end = (tall + 8).dp).then(if (busy) Modifier else Modifier.clearAndSetSemantics { })
                .graphicsLayer { clock.frame; alpha = ramp(.5f, 1f, motion.drawn) }, style = style, color = p.warn, textAlign = TextAlign.End, maxLines = 2)
        }
        Box(Modifier.matchParentSize()) {
            val face = { clock.frame; lerp(Color.White, p.warn, clamp(motion.dissolve.x)).copy(alpha = 1 - clear()) }
            Box(Modifier.lensAt(thumb).then(if (glass != null) Modifier.liquidLens(glass, p, clear, { 1 + .12f * clear() }, rest = .12f, frost = face)
                else Modifier.background(Color.White, CircleShape).drawBehind { clock.frame; drawCircle(p.warn, alpha = clamp(motion.dissolve.x)) })) {
                val turn = if (still || !busy) null else rememberInfiniteTransition(label = "Putar").animateFloat(0f, 360f, infiniteRepeatable(tween(900, easing = LinearEasing)), label = "Putar")
                Canvas(Modifier.fillMaxSize()) {
                    clock.frame
                    val k = clamp(motion.morph.x)
                    val s = clamp(motion.spin.x)
                    val ink = lerp(p.warn, Color.White, max(if (glass == null) 0f else clear(), clamp(motion.dissolve.x)))
                    val unit = 22.dp.toPx() / 24
                    val stroke = Stroke(2.5f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                    fun at(i: Int) = CHEVRON[i] + (CHECK[i] - CHEVRON[i]) * k
                    mark.rewind()
                    mark.moveTo(center.x - 12 + at(0), center.y - 12 + at(1)); mark.lineTo(center.x - 12 + at(2), center.y - 12 + at(3)); mark.lineTo(center.x - 12 + at(4), center.y - 12 + at(5))
                    scale(unit, unit) {
                        drawPath(mark, ink, alpha = 1 - s, style = stroke)
                        if (s > 0f) rotate(turn?.value ?: 0f) { drawArc(ink, 0f, 290f, false, center - Offset(9f, 9f), Size(18f, 18f), alpha = s, style = stroke) }
                    }
                }
            }
        }
    }
}
