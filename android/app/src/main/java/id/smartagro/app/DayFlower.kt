package id.smartagro.app

import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.ZoneId
import kotlin.math.*

internal fun flowerAngle(i: Int, count: Int) = 90f + 360f * i / count
internal fun flowerIndex(angle: Float, count: Int) = Math.floorMod(((angle - 90f) * count / 360f).roundToInt(), count)
internal fun flowerGroup(hour: Int) = (hour * 7f / 24).roundToInt()

internal fun flowerHours(samples: List<Pair<Int, Double>>): DoubleArray {
    val sums = DoubleArray(24)
    val counts = IntArray(24)
    for ((hour, value) in samples) {
        sums[hour] += value
        counts[hour]++
    }
    return DoubleArray(24) { if (counts[it] == 0) Double.NaN else sums[it] / counts[it] }
}

@Composable internal fun DayFlower(readings: List<Reading>, window: HistoryWindow, sensor: Sensor, ref: Reference?,
                                   week: Boolean, visited: MutableState<Boolean>, share: Float?) {
    val p = palette
    val still = LocalReducedMotion.current
    val haptics = rememberHaptics()
    val zone = ZoneId.systemDefault()
    val end = window.to.minusMillis(1).atZone(zone)
    val values = remember(readings, window, sensor, week, zone) {
        if (week) dayRows(readings, sensor, window, 1, zone).map { it.values[0] }.toDoubleArray()
        else flowerHours(plottedReadings(readings, sensor, window).flatten().map { it.at.atZone(zone).hour to requireNotNull(it.value) })
    }
    val count = values.size
    val ink = sensorColor(sensor)
    val band = bandOf(sensor, ref)
    // Keep 24 paths. Each group converges on one day, with only its nearest path remaining opaque.
    val chart = rememberChartMorph(remember(values, ref, ink, p, sensor) {
        val scale = scaleOf(sensor)
        fun length(v: Double) = .48 + .52 * tapeFraction(v, scale)
        Array(25) { i ->
            if (i == 24) band?.let { ChartMark(length(it.start), high = length(it.endInclusive)) } ?: ChartMark()
            else {
                val group = if (week) flowerGroup(i) else i
                val v = values[group % count]
                val primary = !week || i == (group * 24f / 7).roundToInt()
                val color = when {
                    v.isNaN() -> p.separator
                    ref != null && zoneOf(sensor, v, ref) != 0 -> zoneInk(sensor, v, ref, p)
                    else -> ink
                }
                ChartMark(if (v.isNaN()) .42 else length(v), flowerAngle(group, count).toDouble(),
                    if (v.isNaN()) .08 else if (week) .36 else .17, color,
                    if (!primary) 0f else if (v.isNaN()) .32f else 1f)
            }
        }
    }, fadeOnly = true)
    val bloom = remember { Array(24) { Animatable(if (still || visited.value) 1f else 0f) } }
    LaunchedEffect(still) {
        if (visited.value && !still) return@LaunchedEffect
        visited.value = true
        bloom.forEachIndexed { i, a ->
            if (still) a.snapTo(1f) else launch {
                delay(22L * if (week) flowerGroup(i) else i)
                a.animateTo(1f, Motion.element())
            }
        }
    }
    var picked by remember(values) { mutableIntStateOf(-1) }
    val emphasis = List(24) { i ->
        val selected = picked == (if (week) flowerGroup(i) % 7 else i)
        animateFloatAsState(if (picked < 0) 0f else if (selected) 1f else -1f,
            if (still) Motion.fade(Motion.REDUCED_FADE) else Motion.element(), label = "Kelopak")
    }
    val current = if (week) 6 else end.hour
    val value = values.getOrNull(picked)
    val time = when {
        picked < 0 -> "pas"
        week -> shortDay(end.toLocalDate().minusDays(6L - picked))
        else -> picked.toString().padStart(2, '0') + ".00"
    }
    val text = when {
        value == null -> share?.let { "${(it * 100).roundToInt()}%" } ?: "—"
        value.isNaN() -> "—"
        else -> formatValue(sensor, value) + unitOf(sensor)
    }
    val spoken = when {
        value == null -> if (share != null) "$text waktu pas" else "Belum ada acuan atau bacaan"
        value.isNaN() -> "$time, belum ada bacaan"
        ref == null || band == null -> "$time, $text"
        else -> "$time, $text, " + when (zoneOf(sensor, value, ref)) { -1 -> "rendah"; 1 -> "tinggi"; else -> "pas" }
    }
    val path = remember { Path() }
    val stroke = with(LocalDensity.current) { remember(density) { Stroke(.65.dp.toPx()) } }
    Box(Modifier.size(220.dp).clearAndSetSemantics {
        contentDescription = "Bunga ${sensor.label.lowercase()} " + if (week) "7 hari" else "24 jam"
        stateDescription = spoken
        progressBarRangeInfo = ProgressBarRangeInfo((if (picked < 0) current else picked).toFloat(), 0f..(count - 1).toFloat(), count - 2)
        setProgress { target ->
            if (!target.isFinite()) return@setProgress false
            val next = target.roundToInt().coerceIn(values.indices)
            if (picked == next) false else { picked = next; haptics.tick(); true }
        }
    }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().nagiScrub().pointerInput(values) {
            awaitEachGesture {
                val down = awaitFirstDown()
                val c = Offset(size.width / 2f, size.height / 2f)
                fun pick(at: Offset) {
                    val d = at - c
                    val next = flowerIndex(Math.toDegrees(atan2(d.y, d.x).toDouble()).toFloat(), count)
                    if (picked != next) { picked = next; haptics.tick() }
                }
                try {
                    var at = down.position
                    val claimed = withTimeoutOrNull(180L) {
                        while (true) {
                            val change = awaitPointerEvent().changes.first()
                            if (change.isConsumed || !change.pressed) return@withTimeoutOrNull false
                            at = change.position
                            val d = at - down.position
                            if (d.getDistance() < viewConfiguration.touchSlop) continue
                            val r = down.position - c
                            val turns = abs(d.x) > .2f * abs(d.y) && abs(r.x * d.y - r.y * d.x) > .88f * r.getDistance() * d.getDistance()
                            if (abs(d.x) < abs(d.y) && !turns) return@withTimeoutOrNull false
                            change.consume()
                            break
                        }
                        true
                    }
                    if (claimed == false) return@awaitEachGesture
                    pick(at)
                    while (true) {
                        val change = awaitPointerEvent().changes.first()
                        if (change.isConsumed || !change.pressed) break
                        change.consume()
                        pick(change.position)
                    }
                } finally { picked = -1 }
            }
        }) {
            val radius = size.minDimension * .46f
            val t = chart.progress.value
            val cx = center.x
            val cy = center.y
            fun paint(f: Float, opacity: Float) {
                for (i in 0 until 24) {
                    val a = chart.alpha(i, f) * opacity
                    if (a <= 0f) continue
                    val emphasis = emphasis[i].value
                    val angle = Math.toRadians(chart.low(i, f))
                    val length = radius * chart.mean(i, f).toFloat() * bloom[i].value *
                        (1f + if (still) 0f else .06f * max(0f, emphasis))
                    val x = cos(angle).toFloat() * length
                    val y = sin(angle).toFloat() * length
                    val width = chart.high(i, f).toFloat() * 1.34f
                    path.reset()
                    path.moveTo(cx, cy)
                    path.cubicTo(cx + x * .46f - y * width, cy + y * .46f + x * width,
                        cx + x - y * width, cy + y + x * width, cx + x, cy + y)
                    path.cubicTo(cx + x + y * width, cy + y - x * width,
                        cx + x * .46f + y * width, cy + y * .46f - x * width, cx, cy)
                    path.close()
                    val color = chart.ink(i, f)
                    val alpha = a * (1f + min(0f, emphasis) * .7f)
                    drawPath(path, color, alpha = alpha * (.55f + .45f * max(0f, emphasis)))
                    if (!week && i == current) drawCircle(p.ink, 2.dp.toPx(), Offset(cx + x, cy + y), alpha = alpha)
                }
                val a = chart.alpha(24, f) * opacity
                if (a > 0f) {
                    drawCircle(p.secondary, radius * chart.low(24, f).toFloat(), alpha = .5f * a, style = stroke)
                    drawCircle(p.secondary, radius * chart.high(24, f).toFloat(), alpha = .5f * a, style = stroke)
                }
            }
            if (still && t < 1f) { paint(0f, 1f - t); paint(1f, t) } else paint(t, 1f)
            drawCircle(p.cell, 36.dp.toPx())
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text, style = T.headline.copy(fontFeatureSettings = "tnum", fontSize = capped(17, 1.05f),
                lineHeight = capped(22, 1.1f)), color = p.ink)
            Text(time, style = T.caption.copy(fontSize = capped(12, 1.2f), lineHeight = capped(16, 1.2f)), color = p.secondary)
        }
    }
}
