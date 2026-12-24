package id.smartagro.app

import android.content.res.Resources
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.time.Duration
import kotlin.math.*

// Harmonic tangent for equally spaced samples. A break or extremum has a flat tangent.
internal fun tangent(a: Float, b: Float): Float =
    if (a * b > 0f) 2f * a * b / (a + b) else 0f

// A slot shared by two strokes must not bridge their break.
internal inline fun <T> slotLinks(segments: List<List<T>>, count: Int, index: (T) -> Int): BooleanArray {
    val links = BooleanArray(count)
    var end = -1
    for (segment in segments) {
        var last = -1
        for (reading in segment) {
            val slot = index(reading)
            if (last < 0 && slot == end && slot > 0) links[slot - 1] = false
            if (last >= 0 && last + 1 == slot) links[last] = true
            last = slot
        }
        if (last >= 0) end = last
    }
    return links
}

internal fun plotSlots(window: HistoryWindow, sensor: Sensor = Sensor.Moisture): Int {
    val week = Duration.between(window.from, window.to).toHours() > 36
    return if (sensor == Sensor.Temperature) if (week) 7 else 24 else if (week) 42 else 48
}

@Volatile private var soilCache: Pair<ImageBitmap, ImageBitmap>? = null

/** The same slab of earth, dry and soaked (`design-previews/app-kaca/blender/lempeng.py`). */
internal fun soilPictures(res: Resources): Pair<ImageBitmap, ImageBitmap> = soilCache
    ?: Pair(ImageBitmap.imageResource(res, R.drawable.soil_dry), ImageBitmap.imageResource(res, R.drawable.soil_wet)).also { soilCache = it }

/**
 * Moisture as a slab of real earth: the soaked part stands as high as the reading, a pale pane marks the range that suits
 * the plant, and a pause in sending is a crack that shows the page. A finger brings the same round glass as on the pot.
 */
@Composable internal fun SoilSlab(segments: List<List<Reading>>, window: HistoryWindow, ref: Reference?, height: Dp, modifier: Modifier,
    picked: Reading?, finger: State<Float>, touching: Boolean, gap: Boolean = false, hours: Boolean = false, inset: Dp = 5.dp, reveal: () -> Float = { 1f }) {
    val p = palette
    val still = LocalReducedMotion.current
    val count = plotSlots(window)
    val context = LocalContext.current
    val soil = remember { soilPictures(context.resources) }
    val chart = rememberChartMorph(remember(segments, window, ref) {
        val slots = slotsOf(segments, window, count)
        val links = slotLinks(segments, count) { slotIndex(it.at, window, count) }
        Array(count + 1) { i ->
            if (i == count) chartBand(bandOf(Sensor.Moisture, ref)) else ChartMark(slots.mean[i], high = if (links[i]) 1.0 else 0.0)
        }
    })
    var lastPick by remember(segments) { mutableStateOf<Reading?>(null) }
    if (picked != null) SideEffect { lastPick = picked }
    val cursor = picked ?: lastPick
    val glass = animateFloatAsState(if (picked == null) 0f else 1f, if (still || gap) snap() else Motion.element(), label = "Kaca telusur")
    val marker = cursor?.let { slotIndex(it.at, window, count) }
    val texts = rememberTextMeasurer()
    val caption = T.caption
    val fits = remember(caption) { texts.measure("pas", caption) }
    // Where water went in: a drop above the rise, with the hour when one day is shown.
    val poured = remember(segments, window, hours, caption) {
        val at = segments.flatMap(::wateringMoments)
        at.map { slotIndex(it, window, count) to if (hours && at.size <= 2) texts.measure(chartTime(it, false), caption) else null }
    }
    val margin = inset
    Spacer(modifier.fillMaxWidth().height(height).clip(RoundedCornerShape(20.dp)).drawWithCache {
        val inset = margin.toPx()
        val h = size.height
        val w = size.width
        val line = Path()
        val block = Path()
        val slab = Path()
        val pour = Path()
        val round = Path()
        val water = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round)
        val shade = Stroke(5.dp.toPx(), cap = StrokeCap.Round)
        val rim = Stroke(1.5.dp.toPx())
        val foam = Color(0xFFD9EEF4)
        val cream = Color(0xFFFFF6EA)
        val night = if (p.dark) .3f else 0f
        val low = 6.dp.toPx()
        fun y(v: Double) = h - low - tapeFraction(v, MoistureScale) * (h - low * 2)
        val picture = soil.first
        val cut = IntSize(min(picture.width.toFloat(), picture.height * w / h).roundToInt(), picture.height)
        val target = IntSize(ceil(w).toInt(), ceil(h).toInt())
        fun DrawScope.earth(image: ImageBitmap) {
            drawImage(image, IntOffset(image.width - cut.width, 0), cut, IntOffset.Zero, target, filterQuality = FilterQuality.Medium)
            if (night > 0f) drawRect(Color.Black, alpha = night)
        }
        // Where the open run of earth starts and ends; no run while the start is NaN.
        val run = floatArrayOf(Float.NaN, 0f)
        fun closeRun() {
            if (run[0].isNaN()) return
            block.lineTo(run[1], h); block.lineTo(run[0], h); block.close()
            slab.addRect(Rect(run[0], 0f, run[1], h))
            run[0] = Float.NaN
        }
        val ys = FloatArray(48)
        fun DrawScope.scene(t: Float) {
            clipPath(slab) {
                earth(soil.first)
                clipPath(block) { earth(soil.second) }
                val band = chart.alpha(chart.count, t)
                if (band > 0f) {
                    val top = y(chart.high(chart.count, t))
                    val base = y(chart.low(chart.count, t))
                    drawRect(Color.White, Offset(0f, top), Size(w, base - top), alpha = .16f * band)
                    drawLine(Color.White, Offset(0f, top), Offset(w, top), 1.dp.toPx(), alpha = .5f * band)
                    drawLine(Color.White, Offset(0f, base), Offset(w, base), 1.dp.toPx(), alpha = .5f * band)
                    val under = ys[(chart.count * 24.dp.toPx() / w).toInt().coerceIn(0, chart.count - 1)]
                    // The word stands above the water line on dry earth, or below it on wet earth, never across it.
                    val tall = fits.size.height + 8.dp.toPx()
                    val dry = !under.isFinite() || under > top + tall
                    if (dry || base - under > tall) earthLabel(fits, Offset(14.dp.toPx(), if (dry) top + 5.dp.toPx() else base - tall + 3.dp.toPx()), band)
                }
            }
            drawPath(line, Color(0xFF1D100A), .35f, style = shade)
            drawPath(line, foam, style = water)
            for ((slot, hour) in poured) {
                val i = slot.coerceIn(0, chart.count - 1)
                val top = (i..(i + 2).coerceAtMost(chart.count - 1)).minOf { ys[it].let { v -> if (v.isFinite()) v else h } }
                val r = 4.5.dp.toPx()
                val x = inset + (slot + .5f) * (w - 2 * inset) / chart.count
                val base = (top - 7.dp.toPx()).coerceAtLeast(r * 3.4f)
                // It falls into its place while the ground is being drawn.
                val short = 1f - reveal().coerceIn(0f, 1f)
                pour.drop(x.coerceIn(r * 2, w - r * 2), base - 30.dp.toPx() * short * short, r)
                drawPath(pour, p.water, alpha = reveal())
                if (hour != null) {
                    val before = x - hour.size.width - 17.dp.toPx()
                    earthLabel(hour, Offset(if (before > 56.dp.toPx()) before else x + 17.dp.toPx(), (base - r - hour.size.height / 2f).coerceAtLeast(4.dp.toPx())), reveal())
                }
            }
        }
        onDrawBehind {
            val t = chart.progress.value
            val n = chart.count
            val step = (w - 2 * inset) / n
            val rise = reveal()
            for (i in 0 until n) ys[i] = if (chart.alpha(i, t) > .5f) h - (h - y(chart.mean(i, t))) * run {
                // The hours stand up one after another, from the oldest to now.
                val own = (rise * 1.7f - .7f * i / n).coerceIn(0f, 1f)
                own * own * (3f - 2f * own)
            } else Float.NaN
            fun linked(i: Int) = i in 0 until n - 1 && ys[i].isFinite() && ys[i + 1].isFinite() && chart.high(i, t) > .5
            line.rewind(); block.rewind(); slab.rewind(); run[0] = Float.NaN
            var last = -1
            for (i in 0 until n) {
                val a = ys[i]
                if (!a.isFinite()) { closeRun(); continue }
                last = i
                val x = inset + (i + .5f) * step
                val left = linked(i - 1)
                val right = linked(i)
                if (!right && left) { closeRun(); continue }
                val b = if (right) ys[i + 1] else a
                val x0 = if (right) x else x - step * .5f
                val x1 = if (right) x + step else x + step * .5f
                val m0 = if (left) tangent(a - ys[i - 1], b - a) else 0f
                val m1 = if (linked(i + 1)) tangent(b - a, ys[i + 2] - b) else 0f
                if (run[0].isNaN()) {
                    run[0] = if (i == 0) 0f else x0
                    line.moveTo(run[0], a); block.moveTo(run[0], a)
                    if (run[0] != x0) { line.lineTo(x0, a); block.lineTo(x0, a) }
                }
                line.cubicTo(x0 + (x1 - x0) / 3, a + m0 / 3, x1 - (x1 - x0) / 3, b - m1 / 3, x1, b)
                block.cubicTo(x0 + (x1 - x0) / 3, a + m0 / 3, x1 - (x1 - x0) / 3, b - m1 / 3, x1, b)
                run[1] = x1
                if (right && i == n - 2) { run[1] = w; line.lineTo(w, b); block.lineTo(w, b) }
                if (!right) closeRun()
            }
            closeRun()
            drawRect(p.fill)
            scene(t)
            val g = glass.value
            if (last >= 0) {
                val now = Offset(min(inset + (last + .5f) * step, w - 9.dp.toPx()), ys[last])
                drawCircle(cream, 5.dp.toPx(), now, alpha = 1f - g)
                drawCircle(Color(0xFF2C6F8A), 2.5.dp.toPx(), now, alpha = 1f - g)
            }
            if (g > .01f && marker != null) {
                val r = min(34.dp.toPx(), h * .36f)
                val at = Offset(if (touching) finger.value.coerceIn(0f, w) else inset + (marker + .5f) * step, y(requireNotNull(cursor.value)))
                val pad = r + 3.dp.toPx()
                val centre = Offset(at.x.coerceIn(pad, w - pad), at.y.coerceIn(pad, h - pad))
                val wide = r * (.6f + .4f * g)
                val below = centre + Offset(0f, 4.dp.toPx())
                round.rewind(); round.addOval(Rect(centre, wide))
                drawCircle(Brush.radialGradient(listOf(Color.Black.copy(alpha = .34f * g), Color.Transparent), below, wide * 1.3f), wide * 1.3f, below)
                clipPath(round) {
                    drawRect(p.cell, alpha = g)
                    withTransform({ scale(1f + .6f * g, 1f + .6f * g, at) }) { scene(t) }
                    drawCircle(Brush.radialGradient(.78f to Color.Transparent, 1f to Color.White.copy(alpha = .34f * g), center = centre, radius = wide), wide, centre)
                }
                drawCircle(cream, wide, centre, alpha = g, style = rim)
            }
        }
    })
}

/**
 * Soil temperature as glazed beads on strings that hang from the heat limit: a short string is a warm hour. A bead opens
 * into a capsule when the readings of its slot spread, so a week reads as seven days from cool to warm. The warmest and
 * the coolest slot carry their own number. Hours and days melt into each other when the range changes.
 */
@OptIn(androidx.compose.animation.ExperimentalAnimationApi::class)
@Composable internal fun HeatBeads(segments: List<List<Reading>>, window: HistoryWindow, ref: Reference?, height: Dp, modifier: Modifier,
    picked: Reading?, finger: State<Float>, touching: Boolean, gap: Boolean = false, reveal: () -> Float = { 1f }) {
    val count = plotSlots(window, Sensor.Temperature)
    val slots = remember(segments, window, count) { slotsOf(segments, window, count) }
    updateTransition(slots, label = "Rentang suhu").Crossfade(modifier, Motion.fade(320), contentKey = { it.mean.size }) { shown ->
        BeadRow(shown, picked?.let { slotIndex(it.at, window, shown.mean.size) }, ref?.hotC, height, finger, touching, gap, reveal)
    }
}

@Composable private fun BeadRow(slots: Slots, picked: Int?, limit: Double?, height: Dp, finger: State<Float>, touching: Boolean, gap: Boolean, reveal: () -> Float) {
    val p = palette
    val still = LocalReducedMotion.current
    val count = slots.mean.size
    val chart = rememberChartMorph(remember(slots) {
        Array(count + 1) { i -> if (i == count || slots.mean[i].isNaN()) ChartMark() else ChartMark(slots.mean[i], slots.low[i], slots.high[i]) }
    })
    val filled = remember(slots) { slots.mean.indices.filter { !slots.mean[it].isNaN() } }
    if (filled.isEmpty()) return
    val warmest = filled.maxBy { slots.high[it] }
    val coolest = filled.minBy { slots.low[it] }
    val axis: AnimationSpec<Float> = if (still) snap() else Motion.element()
    val hottest = max(limit ?: (slots.high[warmest] + 1), slots.high[warmest])
    val ceiling = animateFloatAsState(hottest.toFloat(), axis, label = "Batas atas")
    val ground = animateFloatAsState(min(slots.low[coolest], hottest - 6).toFloat(), axis, label = "Batas bawah")
    var lastPick by remember(slots) { mutableStateOf<Int?>(null) }
    if (picked != null) SideEffect { lastPick = picked }
    val marker = picked ?: lastPick
    val focus = animateFloatAsState(if (picked == null) 0f else 1f, if (still || gap) snap() else Motion.element(), label = "Sorot suhu")
    val texts = rememberTextMeasurer()
    val caption = T.caption
    val high = remember(slots, caption) { texts.measure(formatValue(Sensor.Temperature, slots.high[warmest]) + "°", caption) }
    val low = remember(slots, caption) { texts.measure(formatValue(Sensor.Temperature, slots.low[coolest]) + "°", caption) }
    val edge = remember(limit, caption) { limit?.let { texts.measure("Batas panas ${it.roundToInt()}°", caption) } }
    Canvas(Modifier.fillMaxWidth().height(height)) {
        val t = chart.progress.value
        val n = chart.count
        val pitch = size.width / n
        val bead = min(pitch * .64f, if (n < 12) 14.dp.toPx() else 11.dp.toPx())
        val top = high.size.height + 5.dp.toPx()
        val bottom = size.height - low.size.height - 4.dp.toPx() - bead
        fun y(v: Double) = top + (ceiling.value - v.toFloat()) / (ceiling.value - ground.value) * (bottom - top)
        fun x(i: Int) = (i + .5f) * pitch
        val lit = focus.value
        val at = if (touching) finger.value else marker?.let { x(it) } ?: 0f
        val open = reveal()
        for (i in 0 until n) {
            val f = ((open * (n + 8f) - i) / 8f).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
            val alpha = chart.alpha(i, t) * min(1f, f * 2f)
            if (alpha <= 0f) continue
            // Beads swell towards the finger like a fisheye, so the pick travels smoothly instead of jumping.
            val near = lit * exp(-((x(i) - at) / (min(pitch, 30.dp.toPx()) * 1.1f)).pow(2))
            val r = bead / 2 * (1f + .55f * near)
            val y0 = top + (y(chart.high(i, t)) - top) * f
            val y1 = max(y0, top + (y(chart.low(i, t)) - top) * f)
            val lead = i == warmest && t == 1f
            val dim = 1f - lit * .55f * (1f - near)
            drawLine(p.ink, Offset(x(i), top), Offset(x(i), max(top, y0 - r)), 1.dp.toPx(), alpha = alpha * dim * if (lead) .6f else .2f)
            val warmth = ((chart.mean(i, t) - ground.value) / (ceiling.value - ground.value)).toFloat().coerceIn(0f, 1f)
            drawRoundRect(lerp(p.pot, p.warn, warmth), Offset(x(i) - r, y0 - r), Size(r * 2, y1 - y0 + r * 2), CornerRadius(r), alpha = alpha * dim)
            drawCircle(Color.White, r * .3f, Offset(x(i) - r * .32f, y0 - r * .36f), alpha = alpha * dim * .5f)
        }
        drawLine(p.ink, Offset(0f, top), Offset(size.width, top), 1.5.dp.toPx(), StrokeCap.Round, alpha = .5f)
        val quiet = min(1f, open * 2f - 1f).coerceAtLeast(0f) * (1f - .7f * lit)
        val hx = (x(warmest) - high.size.width / 2f).coerceIn(0f, size.width - high.size.width)
        drawText(high, p.ink, Offset(hx, 0f), alpha = quiet)
        drawText(low, p.ink, Offset((x(coolest) - low.size.width / 2f).coerceIn(0f, size.width - low.size.width),
            y(slots.low[coolest]) + bead / 2 + 4.dp.toPx()), alpha = quiet)
        if (edge != null) drawText(edge, p.secondary, Offset(if (hx > edge.size.width + 8.dp.toPx()) 0f else size.width - edge.size.width, 0f))
    }
}

/** A word on the picture of earth: light on a small dark plate, so it reads as well on pale dry soil as on dark wet soil. */
private fun DrawScope.earthLabel(text: androidx.compose.ui.text.TextLayoutResult, at: Offset, alpha: Float) {
    val x = 7.dp.toPx()
    val y = 2.dp.toPx()
    val plate = Size(text.size.width + x * 2, text.size.height + y * 2)
    drawRoundRect(Color(0xFF26140B), at - Offset(x, y), plate, androidx.compose.ui.geometry.CornerRadius(plate.height / 2), alpha = .78f * alpha)
    drawText(text, Color(0xFFFFF6EA), at, alpha = alpha)
}
