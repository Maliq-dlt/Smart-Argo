package id.smartagro.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val dayHour = DateTimeFormatter.ofPattern("EEE HH.mm", Locale.forLanguageTag("id-ID"))

private fun Bar.localMinute() = at.atZone(ZoneId.systemDefault()).toLocalTime().toSecondOfDay() / 60

private fun Bar.partOfDay() = when (localMinute() / 60) {
    in 0..4 -> "dini hari"
    in 5..10 -> "pagi"
    in 11..14 -> "siang"
    in 15..17 -> "sore"
    else -> "malam"
}

/**
 * Detail's chart (Apple Health pattern): the moisture as thin bars over 24 hours or 7 days, on the pot's band, under the
 * latest value. A finger on the bars reads any one of them in that place (with a tick per bar); lifting it goes back to
 * the latest. The bars grow once from the left on first show (600 ms), then follow the data. The title opens the full
 * line chart with the other sensors' range control.
 */
@Composable internal fun MoistureCard(state: AppState, model: AgroViewModel, ref: Reference?, onOpen: () -> Unit,
                                      modifier: Modifier = Modifier) {
    val p = palette
    val haptics = rememberHaptics()
    val still = LocalReducedMotion.current
    val window = chartWindow(state)
    val week = state.historyRange == HistoryRange.Week
    val bars = remember(state.history, window, week) { window?.let { barsOver(state.history, Sensor.Moisture, it, if (week) 28 else 24) }.orEmpty() }
    val latest = bars.indexOfLast { it != null }
    val minutes = remember(bars, week) {
        if (week) null else IntArray(bars.size) { bars[it]?.localMinute() ?: -1 }
    }
    var picked by remember(bars) { mutableIntStateOf(latest) }
    var dragging by remember(bars) { mutableStateOf(false) }
    var touching by remember(bars) { mutableStateOf(false) }
    var finger by remember { mutableFloatStateOf(0f) }
    var minute by remember { mutableIntStateOf(0) }
    val grow = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(latest >= 0, still) {
        if (still) grow.snapTo(1f) else if (latest >= 0) grow.animateTo(1f, tween(600, easing = Motion.Emphasized))
    }
    fun label(bar: Bar) = if (week) dayHour.format(bar.at.atZone(ZoneId.systemDefault())) else hhmm(bar.at)
    fun pick(x: Float, width: Float) {
        if (latest < 0) return
        finger = x
        val slot = x / width * bars.size
        val index = slot.toInt().coerceIn(bars.indices)
        // An empty slice reads as the nearest bar before it, so the readout never goes blank under the finger.
        val found = (index downTo 0).firstOrNull { bars[it] != null } ?: (index..bars.lastIndex).first { bars[it] != null }
        // Interpolate the sky between bar centres. The reading itself stays on the picked bar.
        if (minutes != null) {
            val at = (slot - .5f).coerceIn(0f, bars.lastIndex.toFloat())
            var left = at.toInt()
            var right = left + 1
            while (left >= 0 && minutes[left] < 0) left--
            while (right < minutes.size && minutes[right] < 0) right++
            minute = if (left < 0 || right >= minutes.size) minutes[found] else {
                val span = Math.floorMod(minutes[right] - minutes[left], 1440)
                (minutes[left] + span * (at - left) / (right - left)).roundToInt() % 1440
            }
        }
        if (found != picked) { haptics.tick(); picked = found }
    }

    Column(modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(p.cell)
        .padding(start = 16.dp, end = 16.dp, top = 6.dp, bottom = 14.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
            .clickable(role = Role.Button, onClickLabel = "Buka grafik", onClick = onOpen), verticalAlignment = Alignment.CenterVertically) {
            Text("Kelembapan", Modifier.weight(1f), style = T.headline, color = p.ink)
            Icon(icon(PhosphorPaths.CaretRightBold), null, Modifier.size(14.dp), tint = p.tertiary)
        }
        Segmented(HistoryRange.entries.map { it.label }, state.historyRange.ordinal, { model.selectHistoryRange(HistoryRange.entries[it]) })
        val bar = bars.getOrNull(picked)
        val large = largeText()
        val reading: @Composable () -> Unit = {
            val value = bar?.let { "${it.value.roundToInt()}%" } ?: "—"
            if (dragging) Text(value, style = T.title1.copy(fontFeatureSettings = "tnum"), color = p.ink)
            else RollingText(value, T.title1, p.ink)
        }
        val time: @Composable () -> Unit = {
            bar?.let { Text(if (picked == latest && !dragging) "Terakhir ${label(it)}" else label(it), style = T.subhead, color = p.secondary,
                modifier = Modifier.padding(bottom = 4.dp)) }
        }
        if (large) Column(Modifier.padding(top = 14.dp)) { reading(); time() }
        else Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.Bottom) {
            reading()
            Spacer(Modifier.weight(1f))
            time()
        }
        if (latest < 0) Text(chartEmptyText(state, Sensor.Moisture), Modifier.padding(top = 8.dp), style = T.subhead, color = p.secondary)
        else {
            val chart = rememberChartMorph(remember(bars, ref) {
                Array(bars.size + 1) { i ->
                    if (i == bars.size) chartBand(bandOf(Sensor.Moisture, ref))
                    else ChartMark(bars[i]?.value?.toDouble() ?: Double.NaN)
                }
            })
            val active = touching && !week
            val fade = animateFloatAsState(if (active) 1f else 0f,
                tween(if (still) Motion.REDUCED_FADE else if (active) 220 else 150, easing = Motion.Emphasized), label = "Langit")
            val sky = remember(minute) { plotSky(minute) }
            val wash = remember(sky) { Brush.verticalGradient(listOf(sky.top, sky.bottom)) }
            val tint = if (p.dark) .30f else .16f
            val ink = remember(sky, p) {
                // Check both ends of the wash, including the ideal band.
                val backgrounds = listOf(sky.top, sky.bottom).flatMap {
                    val base = it.copy(alpha = tint).compositeOver(p.cell)
                    listOf(base, p.band.compositeOver(base))
                }
                (0..10).firstNotNullOfOrNull { step ->
                    val color = lerp(p.tint, p.ink, step / 10f)
                    color.takeIf { backgrounds.all {
                        val l = color.copy(alpha = .86f).compositeOver(it).luminance() + .05f
                        val b = it.luminance() + .05f
                        maxOf(b, l) >= 3.1f * minOf(b, l)
                    } }
                } ?: p.ink
            }
            val altitude = kotlin.math.abs(kotlin.math.cos(minute * Math.PI / 720)).toFloat()
            val sun = lerp(lowSun, daySun, altitude)
            val edge = with(LocalDensity.current) { remember(density) { androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx()) } }
            val moon = with(LocalDensity.current) {
                remember(density) {
                    val r = 7.dp.toPx()
                    Path.combine(PathOperation.Difference, Path().apply { addOval(Rect(Offset.Zero, r)) },
                        Path().apply { addOval(Rect(Offset(.58f * r, -.32f * r), .88f * r)) })
                }
            }
            Canvas(Modifier.padding(top = 10.dp).fillMaxWidth().height(120.dp)
                .nagiScrub().pointerInput(bars, week) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        touching = true
                        try {
                            pick(down.position.x, size.width.toFloat())
                            val start = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                            if (start != null) {
                                dragging = true
                                pick(start.position.x, size.width.toFloat())
                                horizontalDrag(start.id) { change ->
                                    change.consume()
                                    pick(change.position.x, size.width.toFloat())
                                }
                            }
                        } finally {
                            touching = false
                            dragging = false
                            picked = latest
                        }
                    }
                }
                .semantics {
                    contentDescription = "Telusuri kelembapan"
                    stateDescription = bar?.let { "${it.value.roundToInt()}%, ${label(it)}" + if (week) "" else ", ${it.partOfDay()}" }.orEmpty()
                    progressBarRangeInfo = ProgressBarRangeInfo(picked.toFloat(), 0f..bars.lastIndex.toFloat(), (bars.size - 2).coerceAtLeast(0))
                    setProgress { target ->
                        if (!target.isFinite()) return@setProgress false
                        val next = target.roundToInt().coerceIn(bars.indices)
                        if (next == picked) false else { haptics.tick(); picked = next; true }
                    }
                }) {
                val light = if (week) 0f else fade.value
                if (light > 0f || active && still) {
                    drawRoundRect(wash, cornerRadius = CornerRadius(12.dp.toPx()), alpha = light * tint)
                    val radius = 7.dp.toPx()
                    val center = Offset(finger.coerceIn(radius, size.width - radius), (16f - 8f * altitude).dp.toPx())
                    val opacity = if (still) { if (active) 1f else 0f } else light
                    val day = opacity * sky.daylight
                    val night = opacity * (1f - sky.daylight)
                    if (day > 0f) {
                        drawCircle(sky.top, radius + .75.dp.toPx(), center, alpha = .54f * day)
                        drawCircle(sun, radius, center, alpha = day)
                    }
                    if (night > 0f) translate(center.x, center.y) {
                        drawPath(moon, sky.top, alpha = .54f * night, style = edge)
                        drawPath(moon, nightMoon, alpha = night)
                    }
                }
                val barInk = lerp(p.tint, ink, light)
                fun y(v: Double) = size.height - 96.dp.toPx() * (v / 100.0).toFloat().coerceIn(0f, 1f)
                val t = chart.progress.value
                val n = chart.count
                if (chart.alpha(n, t) > 0f) {
                    val top = y(chart.high(n, t))
                    drawRect(p.band, Offset(0f, top), Size(size.width, y(chart.low(n, t)) - top), alpha = chart.alpha(n, t))
                }
                val slot = size.width / n
                val w = (slot * .5f).coerceIn(2.dp.toPx(), 8.dp.toPx())
                for (i in 0 until n) {
                    val x = i * slot + (slot - w) / 2
                    val alpha = chart.alpha(i, t)
                    if (alpha < 1f) drawCircle(p.separator, 1.5.dp.toPx(), Offset(x + w / 2, size.height - 1.5.dp.toPx()), alpha = 1f - alpha)
                    if (alpha > 0f) {
                        val f = ((grow.value * (n + 6) - i) / 6f).coerceIn(0f, 1f)
                        val h = (size.height - y(chart.mean(i, t))).coerceAtLeast(w) * f
                        drawRoundRect(barInk, Offset(x, size.height - h), Size(w, h), CornerRadius(w / 2),
                            alpha = alpha * if (i == picked) 1f else .42f + .44f * light)
                    }
                }
            }
            val first = bars.firstNotNullOf { it }
            val last = bars.last { it != null }!!
            AxisLabels(listOf(0f to label(first), 1f to if (!state.demo && !week) "Sekarang" else label(last)), Modifier.padding(top = 6.dp))
        }
    }
}
