package id.smartagro.app

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.GraphicsLayerScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.channels.Channel
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tanh

/*
 * The motion of Liquid Glass UI (https://liquidglass.onemorethink.dev), ported from its source, not from its looks:
 * engine.ts (stepSpring, SPRINGS, PULL, MENU, MORPH), glass-lens.tsx, glass-tab-bar-motion.ts, controls/Switch.tsx and
 * glass-popup.tsx at commit 38ed8b9. No drawing here: numbers in, numbers out. The numbers are the original's; do not tune
 * them casually. Its px are our dp.
 *
 * MIT License. Copyright (c) 2026 Bilal Abdullah Gürşen (liquid-glass).
 * The tab bar and the pull: Copyright (c) 2026 Glass HQ, unzoid; Copyright (c) 2024-2026 ktiays (UiUi, IPR, Respring).
 * The full notice is in docs/ACKNOWLEDGMENTS.md.
 */

internal fun clamp(v: Float, a: Float = 0f, b: Float = 1f) = max(a, min(b, v))
internal fun ramp(a: Float, b: Float, v: Float): Float { val u = clamp((v - a) / (b - a)); return u * u * (3 - 2 * u) }
private fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
private fun omegaOf(seconds: Float) = 2 * PI.toFloat() / max(seconds, .05f)

/** `stepSpring`: the exact solution of a damped spring over one frame, so its path does not depend on the frame rate. */
internal class LiquidSpring(var x: Float = 0f) {
    var v = 0f
    fun snap(to: Float) { x = to; v = 0f }
    fun step(target: Float, omega: Float, zeta: Float, dt: Float): Boolean {
        val d = x - target
        if (zeta > .9995f) {
            val b = v + omega * d
            val e = exp(-omega * dt)
            x = target + (d + b * dt) * e
            v = (v - omega * b * dt) * e
        } else {
            val wd = omega * sqrt(1 - zeta * zeta)
            val b = (v + zeta * omega * d) / wd
            val e = exp(-zeta * omega * dt)
            val c = cos(wd * dt)
            val s = sin(wd * dt)
            val at = (d * c + b * s) * e
            x = target + at
            v = e * wd * (b * c - d * s) - zeta * omega * at
        }
        if (abs(x - target) < 5e-4f * max(1f, abs(target)) && abs(v) < .005f) { snap(target); return false }
        return true
    }
    /** A spring given as its period in seconds and its bounce. */
    fun step(target: Float, by: Period, dt: Float) = step(target, omegaOf(by.response), by.damping, dt)
}

internal class Period(val response: Float, val damping: Float)

/** Steps a component's springs once a frame while they move, and sleeps once they rest. Read [frame] where they are drawn. */
internal class LiquidClock {
    private val wakes = Channel<Unit>(Channel.CONFLATED)
    var frame by mutableIntStateOf(0)
        private set
    fun wake() { wakes.trySend(Unit) }
    suspend fun run(step: (Float) -> Boolean) {
        for (wake in wakes) {
            var last = withFrameNanos { it }
            var dt = 1f / 60
            while (true) {
                val moving = step(dt)
                frame++
                if (!moving) break
                val now = withFrameNanos { it }
                dt = min((now - last) / 1e9f, 1f / 30)
                last = now
            }
        }
    }
}

@Composable internal fun rememberLiquidClock(step: (dt: Float) -> Boolean): LiquidClock {
    val now by rememberUpdatedState(step)
    val clock = remember { LiquidClock() }
    LaunchedEffect(clock) { clock.run { now(it) } }
    return clock
}

/** `pressedLens`: how a resting pill and the clear lens of a press morph into each other. */
internal object Lens {
    const val PRESS = 16f
    const val PRESS_DAMPING = .6f
    const val SLIDE = 14f
    const val SLIDE_DAMPING = .75f
    const val DRAG = 40f
    const val DRAG_DAMPING = .999f
    fun swell(press: Float) = clamp(press, -.12f, 1.15f)
}

/** An option on a track: its centre and its width. */
internal data class LensSlot(val x: Float, val w: Float)

/**
 * GlassLens: the glass over the chosen option of a row. It rests as a flat pill; under a press, a drag or on its way to
 * another option it is a clear lens, and it frosts again within 6 % of its place. Held on another option, glass buds there.
 */
internal class SlidingLens {
    val x = LiquidSpring()
    val w = LiquidSpring()
    private val press = LiquidSpring()
    private val bud = LiquidSpring(1f)
    private var slots: List<LensSlot> = emptyList()
    var selected = -1
        private set
    private var pressed = false
    private var finger: Float? = null
    private var landedAt = 0f
    private var apart = false
    private var leaving = false
    private var active = false
    private var hold = 0f
    private var grace = 0f
    private var gone = 0f

    /** How clear the glass is, 0 (flat pill) to 1. */
    val clear get() = if (active) clamp(press.x) else 0f
    val swell get() = if (active) Lens.swell(press.x) else 0f
    val size get() = clamp(bud.x, 0f, 1.15f)
    /** The flat pill: where it lies and how much of it shows. */
    val pill get() = if (apart) slots.getOrNull(selected) ?: LensSlot(x.x, w.x) else LensSlot(x.x, w.x)
    val pillAlpha get() = if (apart) (1 - gone) * (1 - gone) else 1 - clear

    private fun nearest(at: Float) = slots.indices.minByOrNull { abs(slots[it].x - at) } ?: -1
    private fun place(at: LensSlot) { x.snap(at.x); w.snap(at.w) }
    private fun rest() {
        active = false; apart = false; leaving = false; gone = 0f
        press.snap(0f); bud.snap(1f)
        slots.getOrNull(selected)?.let(::place)
    }
    private fun start() { if (!active && selected in slots.indices) { place(slots[selected]); active = true } }

    fun layout(next: List<LensSlot>, chosen: Int) {
        if (next == slots && chosen == selected) return
        val first = slots.size != next.size || selected < 0
        slots = next
        if (first || !active) { if (first || chosen == selected) { selected = chosen; rest() } else select(chosen) }
    }
    fun select(index: Int) {
        if (index == selected) return
        if (apart) { apart = false; leaving = false; grace = 0f }
        else if (selected >= 0) start()
        selected = index
        if (!active) rest()
    }
    fun press(at: Float) {
        if (slots.isEmpty() || selected < 0) return
        if (leaving) rest()
        pressed = true; landedAt = at; finger = null; grace = 0f
        if (!active && nearest(at) != selected) hold = HOLD else { hold = 0f; start() }
    }
    /** Glass grows out of a press held on another option; nothing is chosen until it is let go. */
    private fun appear() {
        hold = 0f
        if (!pressed || active) return
        val at = finger ?: landedAt
        val near = slots.getOrNull(nearest(at)) ?: return
        place(LensSlot(within(at), near.w))
        bud.snap(0f); press.snap(1f)
        apart = true; active = true; gone = 0f; finger = at
    }
    private fun within(at: Float) = clamp(at, slots.minOf { it.x }, slots.maxOf { it.x })
    fun drag(at: Float) { if (pressed) { finger = at; if (hold > 0f) appear() } }
    /** Let go. The option a drag chose, or -1: a tap is the option's own. */
    fun release(choose: Boolean): Int {
        if (!pressed) return -1
        pressed = false; hold = 0f
        val at = finger
        finger = null
        val near = if (choose && at != null && !(apart && at == landedAt)) nearest(at) else -1
        if (near == selected) apart = false
        if (apart) grace = if (choose) GRACE else 1e-4f
        return if (near >= 0 && near != selected) near else -1
    }
    fun step(dt: Float): Boolean {
        if (hold > 0f) { hold -= dt; if (hold <= 0f) appear() }
        if (grace > 0f) { grace -= dt; if (grace <= 0f && apart && !pressed) leaving = true }
        val target = slots.getOrNull(selected)
        if (!active || target == null) return hold > 0f
        val at = finger
        val goal = if (at != null) LensSlot(within(at), slots[nearest(at)].w) else if (apart) LensSlot(x.x, w.x) else target
        val omega = if (at != null) Lens.DRAG else Lens.SLIDE
        val zeta = if (at != null) Lens.DRAG_DAMPING else Lens.SLIDE_DAMPING
        val a = x.step(goal.x, omega, zeta, dt)
        val b = w.step(goal.w, omega, zeta, dt)
        val travelling = at == null && abs(x.x - goal.x) > target.w * .06f
        val c = press.step(if (pressed || travelling || apart) 1f else 0f, Lens.PRESS, Lens.PRESS_DAMPING, dt)
        val d = bud.step(if (leaving) 0f else 1f, Lens.PRESS, Lens.PRESS_DAMPING, dt)
        val was = gone
        if (apart) gone = clamp(gone + (if (leaving) -dt else dt) / .14f)
        if (leaving && bud.x < .02f) { rest(); return false }
        val moving = a || b || c || d || grace > 0f || gone != was
        if (!moving && !pressed && !apart) rest()
        return moving
    }
    fun still(index: Int) { selected = index; pressed = false; finger = null; hold = 0f; grace = 0f; rest() }

    private companion object { const val HOLD = .1f; const val GRACE = .08f }
}

/** Switch.tsx: a frosted knob that swells into the clear lens while it is held or crosses its track. */
internal class SwitchMotion(on: Boolean) {
    private val at = LiquidSpring(if (on) 1f else 0f)
    private val press = LiquidSpring()
    var pressed = false
    var drag: Float? = null
    val x get() = at.x
    val swell get() = Lens.swell(press.x)
    val clear get() = clamp(press.x)
    fun still(on: Boolean) { at.snap(drag ?: if (on) 1f else 0f); press.snap(0f) }
    fun step(on: Boolean, dt: Float): Boolean {
        val held = drag
        val target = held ?: if (on) 1f else 0f
        val travelling = held == null && abs(at.x - target) > .08f
        val a = if (held != null) at.step(target, 40f, 1f, dt) else at.step(target, 15f, .7f, dt)
        val b = press.step(if (pressed || travelling) 1f else 0f, Lens.PRESS, Lens.PRESS_DAMPING, dt)
        return a || b
    }
}

/* ---------------------------------------------------------------- The tab bar (glass-tab-bar-motion.ts) */

private object TabBar {
    val settle = Period(.4f, .85f)
    val follow = Period(.2f, .85f)
    val size = Period(.25f, 1f)
    const val LIFT = 16f
    val rise = Period(.25f, 1f)
    val fade = Period(.4f, 1f)
    const val HANG = .22f
    const val NEAR = 8f
    const val PULL = 32f
}

/** Within a hundredth of a px, and nearly still, it rests. [unit]: how many px one of the spring's own units is on screen. */
private fun LiquidSpring.settle(target: Float, by: Period, dt: Float, unit: Float = 1f): Boolean {
    val moving = step(target, by, dt)
    if (!moving || abs(x - target) * unit >= .01f || abs(v) * unit >= .2f) return moving
    snap(target)
    return false
}

/** Past [low] and [high] a value goes on only a little further, and ever less. */
private fun soft(x: Float, low: Float, high: Float): Float {
    val edge = clamp(x, low, high)
    val tail = (high - low) / 3
    return if (tail > 0) edge + tail * tanh(.55f * (x - edge) / tail) else edge
}

/** The lens gives way to its own speed: speeding up it lengthens and thins, slowing down it gathers. */
private class Flex {
    val width = LiquidSpring(1f)
    val height = LiquidSpring(1f)
    val drift = LiquidSpring()
    private var at = Float.NaN
    private var speed = 0f
    private var change = 0f
    private var sampled = false
    private var since = 0f
    private var toW = 1f
    private var toH = 1f
    private var toX = 0f
    private var by = Period(.444f, .56f)
    fun reset() {
        at = Float.NaN; sampled = false; speed = 0f; change = 0f; since = 0f
        width.snap(1f); height.snap(1f); drift.snap(0f)
        toW = 1f; toH = 1f; toX = 0f
    }
    /** [x]: the lens's centre on the page; [w], [h]: the size it is on its way to. */
    fun step(dt: Float, x: Float, w: Float, h: Float): Boolean {
        since += dt
        val drawn = x + drift.x * width.x
        if (at.isNaN() || since > .05f + 1e-6f) {
            sampled = false; at = drawn; speed = 0f; change = 0f; since = 0f
        } else if (since >= .4f / 120) {
            val next = at + .3f * (drawn - at)
            val weight = if (sampled) .3f else 1f
            val now = speed + weight * ((next - at) / since - speed)
            change += weight * ((abs(now) - abs(speed)) / since - change)
            speed = now; at = next; sampled = true; since = 0f
        }
        val a = width.settle(toW, by, dt, w)
        val b = height.settle(toH, by, dt, h)
        val c = drift.settle(toX, by, dt)
        val t = clamp((min(w, h) - 37) / 33)
        val room = 10 + 90 * t
        val low = .9f - .15f * t
        val high = 1.1f + .05f * t
        val push = if (abs(change) < .001f) 0f else change / (2000 + 500 * t)
        val widest = min(high, 1 + room / w)
        val thinnest = max(low, 1 - room / h)
        val sx = soft(1 + push * (widest - 1), max(low, 1 - room / w), widest)
        val sy = soft(1 + push * (thinnest - 1), thinnest, min(high, 1 + room / h))
        toW = sx; toH = sy; toX = (1 - sx) * w / 2 * if (speed < -.001f) -1 else 1
        by = Period(.444f + .056f * t, .56f + .34f * t)
        return a || b || c || abs(sx - width.x) > 1e-4f || abs(sy - height.x) > 1e-4f
    }
}

/** The selection that lifts into a lens and follows the finger, and the bar that swells and stretches after it. In dp. */
internal class TabBarMotion {
    private var wide = 0f
    private var high = 0f
    private var slots: List<LensSlot> = emptyList()
    var index = 0
        private set
    private val x = LiquidSpring()
    private val w = LiquidSpring()
    private var goal = 0f
    private var goalW = 0f
    private var how = TabBar.settle
    private val lift = LiquidSpring()
    private val glass = LiquidSpring()
    private var raised = false
    private var raisedFor = 0f
    private var lowering = false
    private var arriving = false
    private val flex = Flex()
    private var bending = false
    private val grow = LiquidSpring(1f)
    private val pullX = LiquidSpring()
    private val pullY = LiquidSpring()
    private val strain = LiquidSpring()
    private var toGrow = 1f
    private var toX = 0f
    private var toY = 0f
    private var toStrain = 0f
    private var from: Offset? = null
    private var held = 0
    var over = 0
        private set
    private var dragged = false

    // The bar's swell and pull, by its size: longer bars swell less, taller ones are heavier.
    private var scale = 1f
    private var threshold = 6000f
    private var holding = Period(.262f, .625f)
    private var releasing = Period(.4f, .375f)

    val barX get() = pullX.x * barSx
    val barY get() = pullY.x * barSy
    val barSx get() = max(.01f, grow.x + strain.x)
    val barSy get() = max(.01f, grow.x - strain.x)
    val lensX get() = x.x + flex.drift.x * flex.width.x
    val lensW get() = (w.x + TabBar.LIFT * lift.x) * flex.width.x
    val lensH get() = (high - 8 + TabBar.LIFT * lift.x) * flex.height.x
    /** How far the glass is up (0 to 1), and its size with it. */
    val up get() = clamp(glass.x)
    val size get() = lift.x

    private fun centre(i: Int) = slots.getOrNull(i)?.x ?: (wide / 2)
    private fun inside(i: Int, at: Float) = slots.getOrNull(i)?.let { at >= it.x - it.w / 2 && at < it.x + it.w / 2 } ?: false
    private fun tabAt(at: Float) = if (inside(index, at)) index else slots.indices.firstOrNull { inside(it, at) } ?: -1
    private fun nearest(at: Float) = slots.indices.minByOrNull { abs(slots[it].x - at) } ?: 0
    private fun travel(i: Int, target: Float, by: Period) { goal = target; goalW = slots.getOrNull(i)?.w ?: goalW; how = by }

    fun layout(width: Float, height: Float, next: List<LensSlot>, chosen: Int) {
        if (width == wide && height == high && next == slots) return
        wide = width; high = height; slots = next
        val long = max(width, height)
        val small = long < 120
        val t = if (small) 0f else clamp((min(width, height) - 44) / 116)
        val s = if (small) 0f else clamp((long - 44) / 116)
        scale = if (long > 0) 1 + (16 - 12 * t) / long else 1f
        threshold = if (small) 2000f else 6000 + 18000 * t
        holding = Period(.262f + .052f * s, .625f)
        releasing = Period(.4f - .04f * s, .375f + .225f * s)
        if (from == null) rest(chosen)
    }
    /** At rest, everything where it lies. */
    fun rest(i: Int) {
        index = i
        travel(i, centre(i), TabBar.settle)
        x.snap(goal); w.snap(goalW)
        lift.snap(0f); glass.snap(0f); grow.snap(1f); pullX.snap(0f); pullY.snap(0f); strain.snap(0f)
        toGrow = 1f; toX = 0f; toY = 0f; toStrain = 0f
        raised = false; lowering = false; arriving = false; bending = false; from = null
        flex.reset()
    }
    private fun pullTo(at: Offset) {
        val start = from ?: return
        // Within the bar only a quarter of the way counts; past its edge, all of it.
        fun along(now: Float, first: Float, length: Float): Float {
            val way = now - first
            val within = clamp(now, 0f, length) - clamp(first, 0f, length)
            return sign(way) * min(TabBar.PULL / max(1f, length), (abs(way) - .75f * abs(within)) / threshold)
        }
        val dx = along(at.x, start.x, wide)
        val dy = along(at.y, start.y, high)
        toGrow = scale; toX = dx * wide; toY = dy * high; toStrain = abs(dx) - abs(dy)
    }
    fun press(at: Offset) {
        val i = tabAt(at.x)
        if (i < 0) return
        arriving = false; lowering = false
        from = at; held = i; over = i; dragged = false
        pullTo(at)
        travel(i, centre(i), TabBar.settle)
        raised = true; raisedFor = 0f
    }
    fun move(at: Offset) {
        val start = from ?: return
        val way = at.x - start.x
        over = tabAt(at.x).takeIf { it >= 0 } ?: nearest(at.x)
        pullTo(at)
        if (way == 0f && !dragged) return
        dragged = true
        val half = (slots.getOrNull(over)?.w ?: goalW) / 2
        travel(over, clamp(centre(held) + way, half, max(half, wide - half)), TabBar.follow)
    }
    /** Let go: the selection lands on the tab under the finger, or (not [choose]) goes back. The tab it lands on. */
    fun release(choose: Boolean): Int {
        if (from == null) return index
        from = null
        toGrow = 1f; toX = 0f; toY = 0f; toStrain = 0f
        if (choose && over in slots.indices) index = over
        travel(index, centre(index), TabBar.settle)
        arriving = abs(x.x - goal) >= TabBar.NEAR
        lowering = !arriving
        return index
    }
    /** Chosen from outside: the pill slides there, and stays a pill. */
    fun select(i: Int) {
        if (from != null || i == index) return
        index = i
        travel(i, centre(i), TabBar.settle)
    }
    fun step(dt: Float): Boolean {
        val a = x.settle(goal, how, dt)
        val b = w.settle(goalW, TabBar.size, dt)
        if (arriving && abs(x.x - goal) < TabBar.NEAR) { arriving = false; lowering = true }
        raisedFor += dt
        if (lowering && raisedFor >= TabBar.HANG) { raised = false; lowering = false }
        val to = if (raised) 1f else 0f
        val c = lift.settle(to, TabBar.rise, dt, TabBar.LIFT)
        val d = glass.settle(to, if (raised) TabBar.rise else TabBar.fade, dt, 2f)
        val by = if (from != null) holding else releasing
        val e = grow.settle(toGrow, by, dt, wide)
        val f = pullX.settle(toX, by, dt)
        val g = pullY.settle(toY, by, dt)
        val h = strain.settle(toStrain, by, dt, wide)
        val more = if (raised) TabBar.LIFT else 0f
        if (raised || c || d || bending) bending = flex.step(dt, wide / 2 + pullX.x * barSx + (x.x - wide / 2) * barSx, goalW + more, high - 8 + more)
        else flex.reset()
        return a || b || c || d || e || f || g || h || bending || arriving || lowering
    }
}

/* ---------------------------------------------------------------- Buttons (GlassLayer's press and PULL) */

/** A button swells under a press, follows the finger that holds it, stretches with the pull and swings back like gel. In px. */
internal class ButtonMotion(private val density: Float) {
    private val press = LiquidSpring()
    private val pullX = LiquidSpring()
    private val pullY = LiquidSpring()
    var enabled = true
    private var down: Offset? = null
    private var at = Offset.Zero
    var width = 1f
    var height = 1f
    lateinit var clock: LiquidClock
    val pressed get() = clamp(press.x)

    fun press(point: Offset) { if (enabled) { down = point; at = point; clock.wake() } }
    fun move(point: Offset) { if (down != null) { at = point; clock.wake() } }
    fun release() { if (down != null) { down = null; clock.wake() } }

    private fun band(d: Float, limit: Float) = sign(d) * limit * (1 - 1 / (abs(d) * .55f / limit + 1))
    fun step(dt: Float, still: Boolean): Boolean {
        if (still) { press.snap(0f); pullX.snap(0f); pullY.snap(0f); return false }
        val held = down
        val size = max(width, height) / density
        var tx = 0f
        var ty = 0f
        if (held != null) {
            // Small glass follows from the point it was pressed at; larger only once the finger is past its edge.
            val small = size <= 72f
            val dx = if (small) at.x - held.x else at.x - clamp(at.x, 0f, width)
            val dy = if (small) at.y - held.y else at.y - clamp(at.y, 0f, height)
            val limit = if (small) 4f + .15f * size else min(10f, 3f + .04f * size)
            tx = band(dx / density, limit); ty = band(dy / density, limit)
        }
        val omega = omegaOf(if (held != null) .18f + 5e-4f * size else .5f)
        val zeta = if (held != null) 1f else .58f
        val a = press.step(if (held != null) 1f else 0f, Lens.PRESS, Lens.PRESS_DAMPING, dt)
        val b = pullX.step(tx, omega, zeta, dt)
        val c = pullY.step(ty, omega, zeta, dt)
        return a || b || c
    }
    val layer: GraphicsLayerScope.() -> Unit = {
        clock.frame
        val w = max(width / density, 1f)
        val h = max(height / density, 1f)
        val most = if (max(w, h) <= 72f) .2f else .12f
        val kx = min(most, .5f * abs(pullX.x) / w + 7e-5f * abs(pullX.v))
        val ky = min(most, .5f * abs(pullY.x) / h + 7e-5f * abs(pullY.v))
        // PRESS_SCALE 1.08, and never more than MAX_GROW_PX (6) on either side of a wide button.
        val grown = mix(1f, min(1.08f, 1 + 2 * MAX_GROW / w), Lens.swell(press.x))
        scaleX = grown * (1 + kx) / sqrt(1 + ky)
        scaleY = grown * (1 + ky) / sqrt(1 + kx)
        translationX = pullX.x * density
        translationY = pullY.x * density
    }
    private companion object { const val MAX_GROW = 6f }
}

@Composable internal fun rememberButtonMotion(enabled: Boolean = true): ButtonMotion {
    val density = androidx.compose.ui.platform.LocalDensity.current.density
    val still = LocalReducedMotion.current
    val motion = remember(density) { ButtonMotion(density) }
    motion.enabled = enabled
    motion.clock = rememberLiquidClock { motion.step(it, still) }
    return motion
}

/** Watches the finger without taking it: the click stays the button's own, and a scroll that takes over lets the glass go. */
internal fun Modifier.follows(motion: ButtonMotion): Modifier = pointerInput(motion) {
    awaitEachGesture {
        val first = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        motion.press(first.position)
        try {
            while (true) {
                val change = awaitPointerEvent(PointerEventPass.Final).changes.firstOrNull { it.id == first.id } ?: break
                if (!change.pressed || change.isConsumed) break
                motion.move(change.position)
            }
        } finally { motion.release() }
    }
}

/* ---------------------------------------------------------------- The droplet (glass-layer.tsx, engine.ts) */

/** A droplet as tall as its button leaves the body's end (slow, one small overshoot) and melts back in. */
internal class DropMotion {
    private val drop = LiquidSpring()
    /** How much it is on its way in: the bridge is held flat then, or it would swell the body's end. */
    private var closing = 1f
    /** 0 one body, 1 apart. */
    val apart get() = clamp(drop.x, 0f, 1.06f)
    fun snap(to: Float) { drop.snap(to); closing = 1 - to }
    fun step(goal: Float, dt: Float): Boolean {
        val out = goal > 0f
        closing = clamp(closing + (if (out) -1 else 1) * dt * 12)
        return if (out) drop.step(1f, 5f, .72f, dt) else drop.step(0f, 13f, .7f, dt)
    }
    /** The softness of the bridge, for a button [h] tall: it opens as the droplet leaves and closes once it has snapped. */
    fun bridge(h: Float): Float {
        val t = apart
        val soft = h * .34f * ramp(0f, .15f, t) * (1 - ramp(.8f, 1f, t))
        val dip = hypot(h / 2, h * (1 + DROPLET_GAP) * t / 2) - h / 2
        return mix(soft, min(soft, 4 * dip), closing)
    }
}

/** Between the body and its droplet, in button heights. */
internal const val DROPLET_GAP = .25f

/** `melt`: two distances joined with a bridge of softness [k]. */
internal fun melt(a: Float, b: Float, k: Float): Float {
    val h = clamp(.5f + .5f * (a - b) / k)
    return mix(a, b, h) - k * h * (1 - h)
}

/* ---------------------------------------------------------------- Surfaces that open (glass-popup.tsx) */

/** MENU (`opening: 'grow'`): the control's outline grows into the menu, thrown towards the side the menu lies on. */
internal class MenuMotion {
    private val open = LiquidSpring()
    private val edge = LiquidSpring()
    private val size = LiquidSpring()
    private val edgeAcross = LiquidSpring()
    private val sizeAcross = LiquidSpring()
    private var opening = false
    val pace get() = clamp(open.x)
    val reach get() = edge.x
    val extent get() = size.x
    val reachAcross get() = edgeAcross.x
    val extentAcross get() = sizeAcross.x
    /** The words come in over .3 to .7 of the way; going back they are gone within .12 s. */
    var words = 0f
        private set
    /** 1.22 until .45 of the way, then down to 1. */
    val zoom get() = 1 + .22f * Math.pow((1 - clamp((pace - .45f) / .55f)).toDouble(), 1.5).toFloat().let { if (pace <= .45f) 1f else it }
    /** The + on the control is gone after .12 of the way. */
    val label get() = 1 - ramp(.01f, .12f, pace)
    /** The corner, given the shorter half side, the control's corner and the menu's own. */
    fun corner(half: Float, control: Float, panel: Float): Float {
        val own = mix(control, min(panel, half), pace)
        val round = min(half, max(own, half))
        return min(half, mix(own, round, 1 - ramp(.55f, .85f, pace)))
    }
    fun snap(to: Float) { for (s in listOf(open, edge, size, edgeAcross, sizeAcross)) s.snap(to); words = to }
    fun step(goal: Float, dt: Float): Boolean {
        opening = goal > 0f
        val back = Period(.56f, .9f)
        fun own(response: Float, damping: Float) = if (opening) Period(response, damping) else back
        val a = open.step(goal, own(.94f, .82f), dt)
        val b = edge.step(goal, own(.43f, .53f), dt)
        val c = size.step(goal, own(.33f, 1f), dt)
        val d = edgeAcross.step(goal, own(.54f, .72f), dt)
        val e = sizeAcross.step(goal, own(.58f, .8f), dt)
        words = if (opening) max(words, ramp(.3f, .7f, pace)) else max(0f, words - dt / .12f)
        if (!opening && open.x <= .012f && abs(open.v) <= .15f) { snap(0f); return false }
        return a || b || c || d || e
    }
}

/** MORPH: the control is thrown down by the press, then becomes the surface, its two sides on two springs. */
internal class MorphMotion {
    private val open = LiquidSpring()
    private val cross = LiquidSpring()
    private val calm = LiquidSpring()
    private val fall = LiquidSpring()
    private val recoil = LiquidSpring()
    private var waited = 0f
    private var goal = 0f
    /** The side that has further to go leads; the other follows. */
    val lead get() = open.x
    val follow get() = cross.x
    /** How far the throw carries the control, in dp, and how far above its place the surface still is. */
    val thrown get() = 80f * recoil.x
    val above get() = 60f * (clamp(open.x) - min(fall.x, clamp(open.x)))
    val corners get() = ramp(.3f, 1f, clamp(calm.x))
    var words = 0f
        private set
    val label get() = 1 - ramp(0f, .02f, clamp(calm.x))
    val frost get() = 1 - clamp(calm.x)
    fun snap(to: Float) { goal = to; for (s in listOf(open, cross, calm, fall)) s.snap(to); recoil.snap(0f); words = to }
    fun step(to: Float, dt: Float): Boolean {
        if (to > 0f && goal == 0f) {
            if (open.x > .02f) waited = .2f else { waited = 0f; recoil.v += 1f }   // kick 8 over weight 8
        }
        goal = to
        val held = to > 0f && waited < .1f
        if (to > 0f) waited += dt
        val a = held || if (to > 0f) open.step(1f, 30f, 1f, dt) else open.step(0f, 14f, 1f, dt)
        val b = held || if (to > 0f) cross.step(1f, 16f, .58f, dt) else cross.step(0f, 14f, 1f, dt)
        val c = held || if (to > 0f) calm.step(1f, 12f, 1f, dt) else calm.step(0f, 14f, 1f, dt)
        val falls = to > 0f && waited >= .2f
        val d = (to > 0f && !falls) || if (falls) fall.step(1f, 9f, 1f, dt) else fall.step(0f, 14f, 1f, dt)
        var e = recoil.step(0f, if (to > 0f) 17.5f / sqrt(8f) else 14f, if (to > 0f) .6f else 1f, dt)
        if (e && abs(recoil.x) < .006f && abs(recoil.v) < .02f) { recoil.snap(0f); e = false }
        words = if (to > 0f) ramp(0f, .75f, clamp(calm.x)) else max(0f, words - dt / .12f)
        if (to == 0f && max(open.x, max(cross.x, calm.x)) < .004f) { snap(0f); return false }
        return a || b || c || d || e
    }
}
