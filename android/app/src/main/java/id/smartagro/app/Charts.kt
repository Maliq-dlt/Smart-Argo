package id.smartagro.app

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.roundToInt

// ------------------------------------------------------------------------------------------------------------------ Data

internal data class ChartMark(val mean: Double = Double.NaN, val low: Double = mean, val high: Double = mean,
                              val ink: Color = Color.Unspecified, val alpha: Float = if (mean.isNaN()) 0f else 1f)

internal fun chartBand(band: ClosedFloatingPointRange<Double>?) =
    if (band == null) ChartMark() else ChartMark(band.start, high = band.endInclusive)

// Missing ends borrow the other end's geometry, never a zero reading.
private fun between(a: Double, b: Double, t: Float) = when {
    a.isNaN() -> b
    b.isNaN() -> a
    else -> a + (b - a) * t
}

private fun inkBetween(a: ChartMark, b: ChartMark, t: Float) = when {
    a.alpha == 0f -> b.ink
    b.alpha == 0f || a.ink == b.ink -> a.ink
    else -> lerp(a.ink, b.ink, t)
}

private fun blend(a: ChartMark, b: ChartMark, t: Float) = if (t == 0f) a else if (t == 1f) b else ChartMark(
    between(a.mean, b.mean, t), between(a.low, b.low, t), between(a.high, b.high, t),
    inkBetween(a, b, t), a.alpha + (b.alpha - a.alpha) * t)

// The last entry is the reference band, outside the resampled domain.
internal class ChartMorph(initial: Array<ChartMark>) {
    val progress = Animatable(1f)
    fun changed(next: Array<ChartMark>) = !to.contentEquals(next)
    private var from = initial
    private var to by mutableStateOf(initial)
    val count get() = to.lastIndex
    fun mean(i: Int, t: Float) = between(from[i].mean, to[i].mean, t)
    fun low(i: Int, t: Float) = between(from[i].low, to[i].low, t)
    fun high(i: Int, t: Float) = between(from[i].high, to[i].high, t)
    fun alpha(i: Int, t: Float) = from[i].alpha + (to[i].alpha - from[i].alpha) * t
    fun ink(i: Int, t: Float) = inkBetween(from[i], to[i], t)

    fun retarget(next: Array<ChartMark>, t: Float) {
        val current = if (t == 1f) to else Array(to.size) { blend(from[it], to[it], t) }
        from = if (next.size == current.size) current else Array(next.size) { i ->
            if (i == next.lastIndex) current.last() else {
                val x = i.toDouble() * (count - 1) / (next.lastIndex - 1).coerceAtLeast(1)
                val left = x.toInt()
                blend(current[left], current[(left + 1).coerceAtMost(count - 1)], (x - left).toFloat())
            }
        }
        to = next
    }
}

@Composable internal fun rememberChartMorph(marks: Array<ChartMark>, fadeOnly: Boolean = false): ChartMorph {
    val still = LocalReducedMotion.current
    val chart = remember { ChartMorph(marks) }
    LaunchedEffect(marks, still) {
        if (chart.changed(marks)) {
            chart.retarget(marks, chart.progress.value)
            chart.progress.snapTo(if (still && !fadeOnly) 1f else 0f)
        }
        when {
            !still -> chart.progress.animateTo(1f, Motion.element())
            fadeOnly -> chart.progress.animateTo(1f, tween(Motion.REDUCED_FADE, easing = Motion.Emphasized))
            else -> chart.progress.snapTo(1f)
        }
    }
    return chart
}

/** Which side of a pot's reference a value sits: -1 below (dry, acid), 0 within, 1 above (wet, hot, alkaline). */
internal fun zoneOf(sensor: Sensor, value: Double, ref: Reference): Int = when (sensor) {
    Sensor.Moisture -> when { value < ref.low -> -1; value >= ref.wet -> 1; else -> 0 }
    Sensor.Temperature -> if (value >= ref.hotC) 1 else 0
    Sensor.Ph -> ref.ph?.let { range -> when { value < range.start -> -1; value > range.endInclusive -> 1; else -> 0 } } ?: 0
}

/** Milliseconds a sensor spent below, within and above its reference. */
internal data class ZoneSplit(val low: Long, val ok: Long, val high: Long) {
    val total get() = low + ok + high
    fun share(part: Long) = if (total == 0L) 0f else part.toFloat() / total
}

/**
 * Time in each zone over [window]. A trusted reading holds until the next one in its stroke; [chartSegments] already
 * breaks strokes at gaps over an hour and at untrusted readings, so a pause in sending counts in no zone.
 */
internal fun zoneSplit(readings: List<Reading>, sensor: Sensor, ref: Reference, window: HistoryWindow): ZoneSplit {
    var low = 0L; var ok = 0L; var high = 0L
    plottedReadings(readings, sensor, window).forEach { segment ->
        segment.zipWithNext { a, b ->
            val ms = Duration.between(a.at, b.at).toMillis()
            when (zoneOf(sensor, requireNotNull(a.value), ref)) { -1 -> low += ms; 1 -> high += ms; else -> ok += ms }
        }
    }
    return ZoneSplit(low, ok, high)
}

/** One day of a sensor in [values].size equal slices: the mean of the trusted readings in each, NaN where none. */
internal class DayRow(val day: LocalDate, val values: DoubleArray)

/** The seven days that end where [window] ends, each split into [bins] slices of the day in [zone]. */
internal fun dayRows(readings: List<Reading>, sensor: Sensor, window: HistoryWindow, bins: Int, zone: ZoneId = ZoneId.systemDefault()): List<DayRow> {
    val last = window.to.minusMillis(1).atZone(zone).toLocalDate()
    val first = last.minusDays(6)
    val sums = Array(7) { DoubleArray(bins) }
    val counts = Array(7) { IntArray(bins) }
    plottedReadings(readings, sensor, window).forEach { segment ->
        segment.forEach { r ->
            val at = r.at.atZone(zone)
            val d = ChronoUnit.DAYS.between(first, at.toLocalDate()).toInt()
            if (d in 0..6) {
                val b = ((at.hour * 60 + at.minute) * bins / 1440).coerceIn(0, bins - 1)
                sums[d][b] += requireNotNull(r.value); counts[d][b]++
            }
        }
    }
    return List(7) { d -> DayRow(first.plusDays(d.toLong()), DoubleArray(bins) { b -> if (counts[d][b] == 0) Double.NaN else sums[d][b] / counts[d][b] }) }
}

internal val ID_LOCALE = Locale.forLanguageTag("id-ID")
internal fun shortDay(day: LocalDate) = day.dayOfWeek.getDisplayName(TextStyle.SHORT, ID_LOCALE).removeSuffix(".")
internal fun longDay(day: LocalDate) = day.dayOfWeek.getDisplayName(TextStyle.FULL, ID_LOCALE)
internal fun unitOf(sensor: Sensor) = when (sensor) { Sensor.Moisture -> "%"; Sensor.Temperature -> " °C"; Sensor.Ph -> "" }
internal fun valueWithUnit(sensor: Sensor, v: Double) = if (sensor == Sensor.Ph) "pH ${formatValue(sensor, v)}" else formatValue(sensor, v) + unitOf(sensor)

/** "45 menit", "5 jam 20 menit", "76 jam". */
internal fun spanText(millis: Long): String {
    val minutes = (millis / 60_000).toInt()
    val h = minutes / 60
    val m = minutes % 60
    return when {
        h == 0 -> "$m menit"
        h >= 48 || m == 0 -> "$h jam"
        else -> "$h jam $m menit"
    }
}

/** The ring color of a sensor: water, sun and leaf, the same three on every chart. */
@Composable internal fun sensorColor(sensor: Sensor): Color = palette.let { p ->
    when (sensor) { Sensor.Moisture -> p.water; Sensor.Temperature -> p.sun; Sensor.Ph -> p.ink }
}

// ----------------------------------------------------------------------------------------------------------- Containers

/** A chart on its own card, the title in Headline and an optional short line under it. */
@Composable internal fun ChartPanel(title: String, modifier: Modifier = Modifier, subtitle: String? = null, trailing: (@Composable () -> Unit)? = null,
                                    content: @Composable ColumnScope.() -> Unit) {
    val p = palette
    Column(modifier.padding(horizontal = 16.dp, vertical = 6.dp).arrive().fillMaxWidth()
        .then(if (p.sheet) Modifier.clip(RoundedCornerShape(24.dp)).background(p.cell).padding(16.dp, 14.dp) else Modifier.padding(4.dp, 14.dp))) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = T.headline, color = p.ink)
                subtitle?.let { Text(it, style = T.subhead, color = p.secondary) }
            }
            if (!largeText()) trailing?.invoke()
        }
        if (largeText() && trailing != null) Box(Modifier.padding(top = 8.dp)) { trailing() }
        content()
    }
}

// --------------------------------------------------------------------------------------------------------------- Donut

internal class Slice(val label: String, val millis: Long, val color: Color)

/**
 * Where the time went: one slice per zone, drawn round once (900 ms). A tap on a slice brings it forward (the others
 * fade back) and the center tells its time; the largest slice is chosen at first.
 */
@Composable internal fun ZoneDonut(slices: List<Slice>, modifier: Modifier = Modifier) {
    val p = palette
    val still = LocalReducedMotion.current
    val haptics = rememberHaptics()
    val total = slices.sumOf { it.millis }.coerceAtLeast(1)
    var picked by remember(slices) { mutableIntStateOf(slices.indices.maxByOrNull { slices[it].millis } ?: 0) }
    val reveal = rememberBuildUp("Cincin", .9f)
    val focus = slices.indices.map { i -> animateFloatAsState(if (i == picked) 1f else 0f, tween(240), label = "Potongan $i") }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Box(Modifier.size(132.dp).clearAndSetSemantics {
            contentDescription = slices.joinToString(", ") { "${it.label} ${spanText(it.millis)}" }
        }, contentAlignment = Alignment.Center) {
            val arc = remember { Paint().apply { style = PaintingStyle.Stroke } }
            Canvas(Modifier.fillMaxSize().pointerInput(slices) {
                detectTapGestures { at ->
                    val c = Offset(size.width / 2f, size.height / 2f)
                    val angle = ((atan2(at.y - c.y, at.x - c.x) * 180 / PI + 90 + 360) % 360).toFloat()
                    var start = 0f
                    slices.forEachIndexed { i, s ->
                        val sweep = 360f * s.millis / total
                        if (angle >= start && angle < start + sweep && i != picked) { haptics.tick(); picked = i }
                        start += sweep
                    }
                }
            }) {
                val r = size.minDimension / 2
                val stroke = r * .24f
                val gap = if (slices.count { it.millis > 0 } > 1) 3f else 0f
                var start = -90f
                slices.forEachIndexed { i, s ->
                    val sweep = 360f * s.millis / total
                    val visible = (reveal.value * 360f - (start + 90f)).coerceIn(0f, sweep)
                    if (s.millis > 0 && visible > gap) {
                        val width = stroke * (1f + .18f * focus[i].value)
                        val radius = r - stroke * .6f
                        arc.strokeWidth = width
                        arc.color = s.color.copy(alpha = .45f + .55f * focus[i].value)
                        drawContext.canvas.drawArc(androidx.compose.ui.geometry.Rect(center, radius), start + gap / 2, visible - gap, false, arc)
                    }
                    start += sweep
                }
            }
            Crossfade(picked, animationSpec = tween(200), label = "Pusat donat") { i ->
                Text("${(100f * (slices.getOrNull(i)?.millis ?: 0) / total).roundToInt()}%", style = T.title3, color = p.ink)
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            slices.forEachIndexed { i, s ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(10.dp).clip(RoundedCornerShape(3.dp)).background(s.color.copy(alpha = .45f + .55f * focus[i].value)))
                    Text(s.label, Modifier.padding(start = 8.dp).weight(1f), style = T.subhead, color = if (i == picked) p.ink else p.secondary)
                    Text(spanText(s.millis), style = T.subhead, color = if (i == picked) p.ink else p.secondary)
                }
            }
        }
    }
}

/** The zones of a sensor as slices, named in plain words, in the measuring colors (ochre dry or hot, earth pas, blue wet or cold). */
@Composable internal fun zoneSlices(sensor: Sensor, split: ZoneSplit): List<Slice> = palette.let { p ->
    when (sensor) {
        Sensor.Moisture -> listOf(Slice("Kering", split.low, p.dryInk), Slice("Pas", split.ok, p.okInk), Slice("Basah", split.high, p.wetInk))
        Sensor.Temperature -> listOf(Slice("Di bawah batas panas", split.ok, p.okInk), Slice("Panas", split.high, p.dryInk))
        Sensor.Ph -> listOf(Slice("Asam", split.low, p.dryInk), Slice("Sesuai", split.ok, p.okInk), Slice("Basa", split.high, p.wetInk))
    }
}

// ------------------------------------------------------------------------------------------------------------- Heatmap

/** A cell's color: inside the reference a soft green that deepens toward its middle, outside the measuring color of that
 *  side, stronger the farther out. Without a reference, one hue from light to deep. */
private fun heatColor(sensor: Sensor, v: Double, ref: Reference?, p: Palette): Color {
    val band = bandOf(sensor, ref) ?: return lerp(p.soft, p.tint, tapeFraction(v, scaleOf(sensor)))
    val (lowInk, highInk) = if (sensor == Sensor.Temperature) p.wetInk to p.dryInk else p.dryInk to p.wetInk
    val scale = scaleOf(sensor)
    val t = tapeFraction(v, scale)
    val lo = tapeFraction(band.start, scale)
    val hi = tapeFraction(band.endInclusive, scale)
    return when (zoneOf(sensor, v, ref!!)) {
        -1 -> lowInk.copy(alpha = .45f + .5f * ((lo - t) / lo.coerceAtLeast(.01f)).coerceIn(0f, 1f))
        1 -> highInk.copy(alpha = .45f + .5f * ((t - hi) / (1f - hi).coerceAtLeast(.01f)).coerceIn(0f, 1f))
        else -> {
            val middle = 1f - abs((t - lo) / (hi - lo).coerceAtLeast(.01f) * 2f - 1f)
            p.tint.copy(alpha = .22f + .4f * middle)
        }
    }
}

/** The line over the heatmap before a cell is touched: when the soil is driest (or warmest), from the mean per hour. */
internal fun rhythmSummary(rows: List<DayRow>, sensor: Sensor): String {
    val bins = rows.firstOrNull()?.values?.size ?: return ""
    val means = (0 until bins).map { h -> rows.map { it.values[h] }.filter { !it.isNaN() }.takeIf { it.isNotEmpty() }?.average() }
    val known = means.withIndex().filter { it.value != null }
    if (known.isEmpty()) return "Belum ada bacaan pada tujuh hari ini."
    return when (sensor) {
        Sensor.Moisture -> known.minBy { it.value!! }.let { "Tanah paling kering sekitar pukul %02d.00".format(it.index * 24 / bins) }
        Sensor.Temperature -> known.maxBy { it.value!! }.let { "Tanah paling hangat sekitar pukul %02d.00".format(it.index * 24 / bins) }
        Sensor.Ph -> "pH rata-rata ${formatValue(sensor, known.map { it.value!! }.average())}"
    }
}
