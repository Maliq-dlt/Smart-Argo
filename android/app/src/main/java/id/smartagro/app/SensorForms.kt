package id.smartagro.app

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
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
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.Duration
import kotlin.math.*
import kotlin.random.Random

internal fun phStep(value: Double) = ((value - 4) * 5).roundToInt().coerceIn(0, 25)

internal fun phShares(segments: List<List<Reading>>) = phDurations(segments, { it.at.toEpochMilli() }, { requireNotNull(it.value) })

internal fun <T> phDurations(segments: List<List<T>>, time: (T) -> Long, value: (T) -> Double): DoubleArray {
    val bins = DoubleArray(26)
    for (segment in segments) for (i in 1 until segment.size) {
        val a = segment[i - 1]
        bins[phStep(value(a))] += (time(segment[i]) - time(a)).coerceAtLeast(0).toDouble()
    }
    val total = bins.sum()
    if (total > 0) for (i in bins.indices) bins[i] /= total
    return bins
}

// Harmonic tangent for equally spaced samples. A break or extremum has a flat tangent.
internal fun tangent(a: Float, b: Float): Float =
    if (a * b > 0f) 2f * a * b / (a + b) else 0f

/** The dry top of the soil block: sand light enough for the water line to read on it in both themes. */
internal fun drySoil(p: Palette) = lerp(p.cell, p.soilDry, .5f)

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

internal fun plotSlots(window: HistoryWindow) = if (Duration.between(window.from, window.to).toHours() > 36) 42 else 48

@Composable internal fun SensorFormPlot(sensor: Sensor, segments: List<List<Reading>>, window: HistoryWindow,
    ref: Reference?, height: Dp, modifier: Modifier, pot: String, picked: Reading?, finger: State<Float>,
    touching: Boolean, gap: Boolean = false, reveal: () -> Float = { 1f }) {
    val p = palette
    val still = LocalReducedMotion.current
    val soil = sensor == Sensor.Moisture
    val scale = scaleOf(sensor)
    val count = plotSlots(window)
    val chart = rememberChartMorph(remember(segments, window, ref, sensor) {
        val slots = slotsOf(segments, window, count)
        val links = slotLinks(segments, count) { slotIndex(it.at, window, count) }
        Array(count + 1) { i ->
            if (i == count) chartBand(bandOf(sensor, ref))
            else ChartMark(slots.mean[i], high = if (links[i]) 1.0 else 0.0)
        }
    })
    val light = animateFloatAsState(if (touching) 1f else 0f,
        if (touching || still) snap() else Motion.fade(150), label = "Sorot suhu")
    val grain = remember(pot) { val random = Random(pot.hashCode()); FloatArray(80) { random.nextFloat() } }
    var lastPick by remember(segments) { mutableStateOf<Reading?>(null) }
    if (picked != null) SideEffect { lastPick = picked }
    val cursor = picked ?: lastPick
    val opacity = animateFloatAsState(if (picked == null) 0f else 1f,
        if (still || gap || picked != null) snap() else Motion.fade(150), label = "Penunjuk")
    val marker = cursor?.let { slotIndex(it.at, window, count) }
    val ink = cursor?.value?.let { zoneInk(sensor, it, ref, p) }
    Spacer(modifier.fillMaxWidth().height(height).then(if (soil) Modifier.clip(RoundedCornerShape(12.dp)) else Modifier)
        .drawWithCache {
            val inset = 5.dp.toPx()
            val h = size.height
            val w = size.width
            val line = Path()
            val block = Path()
            val warm = Brush.verticalGradient(listOf(p.warn, p.sun, p.water), endY = h)
            val stroke = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round)
            val near = Stroke(6.dp.toPx(), cap = StrokeCap.Round)
            val far = Stroke(10.dp.toPx(), cap = StrokeCap.Round)
            val water = Stroke(2.5.dp.toPx(), cap = StrokeCap.Round)
            val dash = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()))
            val dry = drySoil(p)
            val damp = Brush.verticalGradient(listOf(lerp(p.soilDry, p.soilWet, .38f), lerp(p.soilDry, p.soilWet, .7f)), endY = h)
            val part = Path()
            val partBlock = Path()
            // Where the open run of the soil block starts and ends; no run while the start is NaN.
            val run = floatArrayOf(Float.NaN, 0f)
            fun closeRun() {
                if (run[0].isNaN()) return
                block.lineTo(run[1], h); block.lineTo(run[0], h); block.close()
                run[0] = Float.NaN
            }
            val ys = FloatArray(48)
            val links = FloatArray(48)
            fun y(v: Double) = h - inset - tapeFraction(v, scale) * (h - inset * 2)
            fun DrawScope.paint(line: Path, block: Path, alpha: Float, glow: Float, at: Float) {
                if (soil) {
                    drawPath(block, damp, alpha)
                    clipPath(block) {
                        for (g in grain.indices step 2) drawCircle(p.soilWet, 1.dp.toPx(), Offset(grain[g] * w, grain[g + 1] * h), alpha = .5f * alpha)
                    }
                    drawPath(line, p.water, alpha, style = water)
                    return
                }
                drawPath(line, warm, alpha * (1f - glow * .65f), style = stroke)
                val radius = 28.dp.toPx()
                if (glow > 0) clipRect(at - radius, 0f, at + radius, h) {
                    drawPath(line, warm, alpha * glow * .10f, style = far)
                    drawPath(line, warm, alpha * glow * .22f, style = near)
                    drawPath(line, warm, alpha * glow, style = stroke)
                }
            }
            onDrawBehind {
                val t = chart.progress.value
                val n = chart.count
                val step = (w - 2 * inset) / n
                val glow = light.value
                val at = finger.value
                val radius = 28.dp.toPx()
                val shown = w * reveal()
                if (soil) {
                    drawRect(dry)
                    for (g in grain.indices step 2) drawCircle(p.soilWet, 1.dp.toPx(),
                        Offset(grain[g] * w, grain[g + 1] * h), alpha = .22f)
                }
                if (chart.alpha(n, t) > 0) {
                    val top = y(chart.high(n, t))
                    val base = y(chart.low(n, t))
                    if (!soil) drawRoundRect(p.band, Offset(0f, top), Size(w, base - top), CornerRadius(8.dp.toPx()), alpha = chart.alpha(n, t))
                }
                var last = -1
                for (i in 0 until n) {
                    val alpha = chart.alpha(i, t)
                    ys[i] = if (alpha > 0f) y(chart.mean(i, t)) else Float.NaN
                    links[i] = if (i == n - 1) 0f else minOf(alpha, chart.alpha(i + 1, t), chart.high(i, t).toFloat())
                    if (alpha > 0f) last = i
                }
                line.rewind(); block.rewind(); run[0] = Float.NaN
                clipRect(right = shown) {
                    for (i in 0 until n) {
                        val a = ys[i]
                        if (!a.isFinite()) { closeRun(); continue }
                        val x = inset + (i + .5f) * step
                        val left = i > 0 && links[i - 1] > 0f
                        val right = links[i] > 0f
                        if (!right && left) { closeRun(); continue }
                        val alpha = if (right) links[i] else chart.alpha(i, t)
                        val b = if (right) ys[i + 1] else a
                        val x0 = if (right) x else x - step * .22f
                        val x1 = if (right) x + step else x + step * .22f
                        val m0 = if (left) tangent(a - ys[i - 1], b - a) else 0f
                        val m1 = if (right && links[i + 1] > 0f) tangent(b - a, ys[i + 2] - b) else 0f
                        if (alpha < .999f) {
                            // A span being born or leaving is drawn alone, at its own strength.
                            closeRun()
                            part.rewind()
                            part.moveTo(x0, a)
                            part.cubicTo(x0 + (x1 - x0) / 3, a + m0 / 3, x1 - (x1 - x0) / 3, b - m1 / 3, x1, b)
                            partBlock.rewind()
                            partBlock.addPath(part)
                            partBlock.lineTo(x1, h); partBlock.lineTo(x0, h); partBlock.close()
                            paint(part, partBlock, alpha, glow, at)
                            continue
                        }
                        // Full spans share one path: no seam in the soil and no bead on the line where two of them meet.
                        if (run[0].isNaN()) {
                            run[0] = if (soil && i == 0) 0f else x0
                            line.moveTo(run[0], a); block.moveTo(run[0], a)
                            if (run[0] != x0) { line.lineTo(x0, a); block.lineTo(x0, a) }
                        }
                        line.cubicTo(x0 + (x1 - x0) / 3, a + m0 / 3, x1 - (x1 - x0) / 3, b - m1 / 3, x1, b)
                        block.cubicTo(x0 + (x1 - x0) / 3, a + m0 / 3, x1 - (x1 - x0) / 3, b - m1 / 3, x1, b)
                        run[1] = x1
                        if (soil && right && i == n - 2) { run[1] = w; line.lineTo(w, b); block.lineTo(w, b) }
                        if (!right) closeRun()
                    }
                    closeRun()
                    paint(line, block, 1f, glow, at)
                    if (!soil && last >= 0) {
                        val x = inset + (last + .5f) * step
                        drawCircle(warm, 4.dp.toPx(), Offset(x, ys[last]),
                            alpha = chart.alpha(last, t) * if (abs(at - x) < radius) 1f else 1f - glow * .65f)
                    }
                }
                if (soil && chart.alpha(n, t) > 0) for (j in 0..1) {
                    val pos = y(if (j == 0) chart.high(n, t) else chart.low(n, t))
                    drawLine(p.ink, Offset(0f, pos), Offset(w, pos), 1.dp.toPx(), pathEffect = dash, alpha = .34f * chart.alpha(n, t))
                }
                if (marker != null && ink != null && opacity.value > 0f) {
                    val dot = Offset(inset + (marker + .5f) * step, y(requireNotNull(cursor.value)))
                    drawLine(p.secondary, Offset(dot.x, 0f), Offset(dot.x, h), alpha = .4f * opacity.value)
                    drawCircle(p.cell, 4.dp.toPx(), dot, alpha = opacity.value)
                    drawCircle(ink, 4.dp.toPx(), dot, alpha = opacity.value, style = water)
                }
            }
        })
}

@Composable internal fun PhRule(shares: DoubleArray, latest: Double, ref: Reference?, step: Int?, modifier: Modifier,
    shared: Boolean = false, reading: Double? = null, reveal: () -> Float) {
    val still = LocalReducedMotion.current
    val override = step?.let { 4.0 + it / 5.0 } ?: reading
    val pointer = animateFloatAsState((override ?: latest).toFloat(),
        if (still || override != null) snap() else Motion.fade(150), label = "Penunjuk pH")
    val p = palette
    val chart = rememberChartMorph(remember(shares, latest, ref) {
        Array(28) { when (it) {
            26 -> ChartMark(latest)
            27 -> chartBand(bandOf(Sensor.Ph, ref))
            else -> ChartMark(shares[it])
        } }
    })
    val litmus = remember(p) { Brush.horizontalGradient(0f to p.warn, .22f to p.sun, .42f to p.leaf, .58f to p.leaf, 1f to p.water) }
    val ring = with(androidx.compose.ui.platform.LocalDensity.current) { remember(density) { Stroke(2.5.dp.toPx()) } }
    Column(modifier.fillMaxWidth().height(84.dp)) {
        Canvas(Modifier.weight(1f).fillMaxWidth()) {
            val t = chart.progress.value
            val dx = (size.width - 24.dp.toPx()) / 25
            val y = size.height - 15.dp.toPx()
            val strip = 10.dp.toPx()
            fun x(v: Double) = 12.dp.toPx() + ((v - 4) * 5).toFloat().coerceIn(0f, 25f) * dx
            // Litmus: sour on the left, sweet on the right. The stretch that suits the plant keeps its full colour.
            drawLine(litmus, Offset(x(4.0), y), Offset(x(9.0), y), strip, StrokeCap.Round, alpha = .3f)
            if (chart.alpha(27, t) > 0f) clipRect(x(chart.low(27, t)), 0f, x(chart.high(27, t)), size.height) {
                drawLine(litmus, Offset(x(4.0), y), Offset(x(9.0), y), strip, alpha = .75f * chart.alpha(27, t))
            }
            for (i in 0..25) {
                val pos = 12.dp.toPx() + i * dx
                val bottom = y - 12.dp.toPx()
                val height = chart.mean(i, t).toFloat() * bottom
                if (height > 1f) drawRoundRect(p.leaf, Offset(pos - dx * .36f, bottom - height), Size(dx * .72f, height), CornerRadius(dx * .2f),
                    alpha = if (step == null) .55f else if (i == step) 1f else .3f)
                drawLine(p.secondary, Offset(pos, y + strip * .8f), Offset(pos, y + strip * .8f + if (i % 5 == 0) 6.dp.toPx() else 3.dp.toPx()), 1.dp.toPx(), alpha = .7f)
            }
            if (shared && override == null) return@Canvas
            val pos = center.x + (x(pointer.value.toDouble()) - center.x) * reveal()
            drawCircle(p.cell, 8.dp.toPx(), Offset(pos, y))
            drawCircle(p.ink, 8.dp.toPx(), Offset(pos, y), style = ring)
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            for (i in 4..9) Text("$i", Modifier.width(24.dp), style = T.caption, color = p.secondary,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}
