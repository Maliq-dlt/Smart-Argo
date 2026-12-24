package id.smartagro.app

import kotlin.math.*

/**
 * The water in the jug as a real, small body of water: a round surface of springs that hands every push on to its
 * neighbours. Drops fall in, throw up a few beads and leave rings; tilting the phone makes it lean and slosh. Lengths are in
 * half-widths of the surface, time in seconds. It knows nothing of the screen, so it can be tested by itself.
 */
internal class JugFluid {
    companion object {
        const val N = 24
        private const val SPEED = 3f        // one slosh from side to side and back takes about 1.1 s
        private const val STEP = 1f / 60
        private const val FALL = 7.5f       // how fast beads fall back
        const val BEADS = 48
    }
    private val cells = N * N
    private val h = FloatArray(cells)
    private val v = FloatArray(cells)
    private val push = FloatArray(cells)
    private val at = FloatArray(N) { -1f + (it + .5f) * 2f / N }
    private val inside = BooleanArray(cells) { at[it % N].pow(2) + at[it / N].pow(2) <= 1f }
    private val wet = (0 until cells).filter { inside[it] }.toIntArray()
    private val across = FloatArray(cells) { at[it % N] }
    private val deep = FloatArray(cells) { at[it / N] }
    /** The four neighbours of every cell; beyond the glass a cell is its own neighbour, so no water leaves. */
    private val beside = IntArray(cells * 4) { n ->
        val i = n / 4; val col = i % N; val row = i / N
        val j = when (n % 4) { 0 -> if (col > 0) i - 1 else i; 1 -> if (col < N - 1) i + 1 else i; 2 -> if (row > 0) i - N else i; else -> if (row < N - 1) i + N else i }
        if (inside[j]) j else i
    }
    /** For a cell beyond the glass, the nearest one within, so reading the surface at the rim finds water. */
    private val rim = IntArray(cells) { i ->
        if (inside[i]) i else wet.minBy { (at[it % N] - at[i % N]).pow(2) + (at[it / N] - at[i / N]).pow(2) }
    }

    /** How full the jug is, 0..1, on its way to [target]. */
    var level = 0f; private set
    var target = 0f
    private var rising = 0f
    /** The lean of the phone: positive when the right side is up. */
    var lean = 0f
    private var left = 0f
    var calm = 0f; private set
    var clock = 0f; private set

    /**
     * Water running from a tap high above: it falls faster and faster, stays one thread while the tap is open, and its tail
     * comes down after it. [seconds] is how long the tap runs and [adds] what that is in the jug.
     */
    class Stream(val x: Float, val fall: Float, val seconds: Float, val adds: Float) {
        var time = 0f
        var heard = false
        /** Where water is that left the tap [since] seconds ago: 0 at the tap, 1 at the surface. */
        fun way(since: Float): Float { val t = (since / fall).coerceIn(0f, 1f); return .3f * t + .7f * t * t }
        val head get() = way(time)
        val tail get() = way(time - seconds)
        /** 0..1: how much of its water has reached the jug. */
        val given get() = ((time - fall) / seconds).coerceIn(0f, 1f)
        val over get() = time > fall + seconds
        val lands get() = time > fall && !over
    }
    var stream: Stream? = null

    /** Falling drops: where across, how big, when each lets go, and what it adds to the level. */
    class Drop(val x: Float, val size: Float, var wait: Float, val adds: Float, val day: Int) { var fallen = 0f }
    val drops = ArrayList<Drop>()
    // Beads thrown up by a drop and bubbles pulled down by it: x, height over the surface, depth, speeds, size.
    val bx = FloatArray(BEADS); val by = FloatArray(BEADS); val bz = FloatArray(BEADS); val size = FloatArray(BEADS)
    private val vx = FloatArray(BEADS); private val vy = FloatArray(BEADS); private val vz = FloatArray(BEADS)
    private var next = 0
    private var seed = 7

    private fun chance(): Float { seed = seed * 1103515245 + 12345; return ((seed ushr 8) and 0xffff) / 65535f }

    fun fill(to: Float) { target = to; level = to; rising = 0f }

    /** A push down at a place on the surface; the water it displaces rises everywhere else. */
    fun press(x: Float, z: Float, strength: Float, width: Float = .16f) {
        var sum = 0f
        for (i in wet) {
            val dx = across[i] - x; val dz = deep[i] - z
            val near = 1f - (dx * dx + dz * dz) / (6f * width * width)
            push[i] = if (near > 0f) near * near * near else 0f; sum += push[i]
        }
        val mean = sum / wet.size
        for (i in wet) v[i] -= strength * (push[i] - mean)
        calm = 0f
    }

    /** A finger drawn through the water: it piles up ahead and leaves a hollow behind. */
    fun stir(x: Float, by: Float) { press(x - .12f * sign(by), .35f, (abs(by) * 7f).coerceAtMost(1.6f), .2f); press(x + .16f * sign(by), .35f, -(abs(by) * 6f).coerceAtMost(1.3f), .2f) }

    private fun land(d: Drop) {
        val z = -.05f
        press(d.x, z, 1.1f + d.size * 9f, .10f + d.size * .5f)
        target += d.adds
        if (level < .015f) return // The first drop only wets the floor.
        repeat(5 + (d.size * 40).toInt().coerceAtMost(5)) {
            bead(d.x, z, d.size)
        }
        repeat(4) { bubble(d.x) }
    }

    private fun bead(x: Float, z: Float, from: Float) {
        val i = next; next = (next + 1) % BEADS
        val a = chance() * 2 * PI.toFloat(); val out = .25f + .5f * chance()
        bx[i] = x + cos(a) * from; bz[i] = z + sin(a) * from; by[i] = .01f
        vx[i] = cos(a) * out; vz[i] = sin(a) * out; vy[i] = .9f + 1.3f * chance()
        size[i] = .012f + .022f * chance()
    }

    private fun bubble(x: Float) {
        val i = next; next = (next + 1) % BEADS
        bx[i] = x + (chance() - .5f) * .3f; bz[i] = (chance() - .5f) * .6f; by[i] = -.12f - .35f * chance()
        vx[i] = 0f; vz[i] = 0f; vy[i] = .22f + .2f * chance(); size[i] = .010f + .016f * chance()
    }

    /** Moves on by [dt] seconds and tells of every drop that landed. [fall] is the seconds a drop needs from letting go to the water. */
    fun advance(dt: Float, fall: Float, landed: (Drop) -> Unit) {
        // Water keeps real time: on a slow phone it takes bigger strides instead of turning to slow motion.
        left += dt.coerceAtMost(.25f)
        while (left >= STEP) { left -= STEP; step(fall, landed) }
    }

    private fun step(fall: Float, landed: (Drop) -> Unit) {
        clock += STEP
        // The level follows its goal like a weight in oil: no overshoot.
        rising += ((target - level) * 36f - rising * 12f) * STEP
        level = (level + rising * STEP).coerceIn(0f, 1f)
        val k = SPEED * SPEED * STEP * N * N / 4f
        for (i in wet) {
            val a = beside[i * 4]; val b = beside[i * 4 + 1]; val c = beside[i * 4 + 2]; val d = beside[i * 4 + 3]
            val sum = h[a] + h[b] + h[c] + h[d] - 4 * h[i] + lean * (across[a] + across[b] - 2 * across[i])
            // Small ripples die sooner than the slow sway, as in water.
            push[i] = sum * k + (v[a] + v[b] + v[c] + v[d] - 4 * v[i]) * .045f - v[i] * 1.5f * STEP
        }
        var most = 0f
        for (i in wet) { v[i] += push[i]; h[i] = (h[i] + v[i] * STEP).coerceIn(-.4f, .4f); most = max(most, abs(v[i])) }
        for (i in 0 until cells) if (!inside[i]) h[i] = h[rim[i]]
        for (i in 0 until BEADS) if (size[i] > 0f) {
            bx[i] += vx[i] * STEP; bz[i] += vz[i] * STEP; by[i] += vy[i] * STEP
            if (vy[i] > 0f && by[i] < 0f) { bx[i] += sin(clock * 9f + i) * .0012f; if (by[i] > -.012f) size[i] = 0f }
            else {
                vy[i] -= FALL * STEP
                if (by[i] <= 0f) { if (bx[i] * bx[i] + bz[i] * bz[i] < 1f) press(bx[i], bz[i], size[i] * 9f, .08f); size[i] = 0f }
            }
        }
        stream?.let { s ->
            val before = s.given
            s.time += STEP
            target += (s.given - before) * s.adds
            if (s.lands && level > .012f) {
                // The thread bores in, and its foot wanders a little.
                press(s.x + .05f * sin(clock * 13f), .1f + .05f * cos(clock * 9f), .16f + .10f * chance(), .11f)
                if (chance() < .5f) bead(s.x, .1f, .06f)
                if (chance() < .3f) bubble(s.x)
            }
            if (s.over) stream = null
        }
        val each = drops.iterator()
        while (each.hasNext()) {
            val d = each.next()
            if (d.wait > 0f) { d.wait -= STEP; continue }
            d.fallen += STEP / fall
            if (d.fallen >= 1f) { each.remove(); land(d); landed(d) }
        }
        val moving = most > .012f || stream != null || drops.isNotEmpty() || abs(target - level) > .0008f || size.any { it > 0f }
        calm = if (moving) 0f else calm + STEP
    }

    /** The surface at a place, over its own middle. */
    fun height(x: Float, z: Float): Float {
        val c = ((x + 1) * N / 2 - .5f).coerceIn(0f, N - 1.001f); val r = ((z + 1) * N / 2 - .5f).coerceIn(0f, N - 1.001f)
        val i = r.toInt() * N + c.toInt(); val a = c - c.toInt(); val b = r - r.toInt()
        return (h[i] * (1 - a) + h[i + 1] * a) * (1 - b) + (h[i + N] * (1 - a) + h[i + N + 1] * a) * b
    }
}
