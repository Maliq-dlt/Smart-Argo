package id.smartagro.app

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

// ------------------------------------------------------------------------------------------------------------------ Data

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

private val ID_LOCALE = Locale.forLanguageTag("id-ID")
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
    when (sensor) { Sensor.Moisture -> p.water; Sensor.Temperature -> p.sun; Sensor.Ph -> p.leaf }
}

// ----------------------------------------------------------------------------------------------------------- Containers

/** A chart on its own card, the title in Headline and an optional short line under it. */
@Composable internal fun ChartPanel(title: String, modifier: Modifier = Modifier, subtitle: String? = null, trailing: (@Composable () -> Unit)? = null,
                                    content: @Composable ColumnScope.() -> Unit) {
    val p = palette
    Column(modifier.padding(horizontal = 16.dp, vertical = 6.dp).arrive().fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(p.cell)
        .padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = T.headline, color = p.ink)
                subtitle?.let { Text(it, style = T.subhead, color = p.secondary) }
            }
            trailing?.invoke()
        }
        content()
    }
}

// --------------------------------------------------------------------------------------------------------------- Rings

internal class RingData(val sensor: Sensor, val share: Float?)

/**
 * Activity-style rings, outside in: how much of the range each sensor spent within its reference. They sweep in one after
 * another on every visit (1.1 s, decelerating, never past their value). A tap on a ring chooses its sensor; the chosen
 * ring stays bright and the center shows its share.
 */
@Composable internal fun ZoneRings(rings: List<RingData>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val p = palette
    val still = LocalReducedMotion.current
    val haptics = rememberHaptics()
    val colors = rings.map { sensorColor(it.sensor) }
    val sweeps = remember(rings.size) { List(rings.size) { Animatable(0f) } }
    LaunchedEffect(rings.map { it.share }) {
        sweeps.forEachIndexed { i, a ->
            launch {
                val to = rings[i].share ?: 0f
                if (still) a.snapTo(to) else { delay(160L + i * 120L); a.animateTo(to, tween(1100, easing = Motion.Emphasized)) }
            }
        }
    }
    val emphasis = rings.indices.map { i -> animateFloatAsState(if (i == selected) 1f else .4f, tween(260), label = "Cincin $i") }
    Box(modifier.aspectRatio(1f).clearAndSetSemantics {
        contentDescription = rings.joinToString(". ") { r -> "${r.sensor.label} ${r.share?.let { "${(it * 100).roundToInt()} persen waktu pas" } ?: "belum ada acuan"}" }
    }, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().pointerInput(rings.size) {
            detectTapGestures { at ->
                val r = size.width / 2f
                val stroke = r * .15f
                val i = ((r - (at - Offset(r, r)).getDistance()) / (stroke * 1.24f)).toInt()
                if (i in rings.indices) { haptics.tick(); onSelect(i) }
            }
        }) {
            val r = size.minDimension / 2
            val stroke = r * .15f
            rings.forEachIndexed { i, ring ->
                val radius = r - stroke / 2 - i * stroke * 1.24f
                drawCircle(colors[i].copy(alpha = .15f), radius, style = Stroke(stroke))
                if (ring.share != null) drawArc(colors[i].copy(alpha = emphasis[i].value), -90f, sweeps[i].value * 360f, false,
                    Offset(center.x - radius, center.y - radius), Size(radius * 2, radius * 2), style = Stroke(stroke, cap = StrokeCap.Round))
            }
        }
        Crossfade(selected, animationSpec = tween(220), label = "Pusat cincin") { i ->
            val ring = rings.getOrNull(i)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(ring?.share?.let { "${(it * 100).roundToInt()}%" } ?: "—", style = T.title3, color = p.ink)
                Text("pas", style = T.caption, color = p.secondary)
            }
        }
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
    val reveal = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) { reveal.animateTo(1f, tween(900, easing = Motion.Emphasized)) }
    val focus = slices.indices.map { i -> animateFloatAsState(if (i == picked) 1f else 0f, tween(240), label = "Potongan $i") }
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
        Box(Modifier.size(132.dp).clearAndSetSemantics {
            contentDescription = slices.joinToString(", ") { "${it.label} ${spanText(it.millis)}" }
        }, contentAlignment = Alignment.Center) {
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
                        drawArc(s.color.copy(alpha = .45f + .55f * focus[i].value), start + gap / 2, visible - gap, false,
                            Offset(center.x - radius, center.y - radius), Size(radius * 2, radius * 2), style = Stroke(width))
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

/**
 * Seven days by 24 hours. The cells come in as a diagonal wave (1 s). A finger on a cell (tap or slide) reads its day,
 * hour and mean in the line above, with a light tick per cell. The reading lets go by itself 3 s after the finger lifts,
 * or at once on a second tap on the same cell or a tap beside the grid; the other cells brighten back (owner, 2026-12-06:
 * a picked cell used to stay picked).
 */
@Composable internal fun RhythmHeatmap(rows: List<DayRow>, sensor: Sensor, ref: Reference?, modifier: Modifier = Modifier) {
    val p = palette
    val still = LocalReducedMotion.current
    val haptics = rememberHaptics()
    val density = LocalDensity.current
    val bins = rows.firstOrNull()?.values?.size ?: 24
    var picked by remember(rows) { mutableStateOf<Pair<Int, Int>?>(null) }
    var touching by remember { mutableStateOf(false) }
    LaunchedEffect(picked, touching) { if (picked != null && !touching) { delay(3000); picked = null } }
    val reveal = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(rows) { reveal.animateTo(1f, tween(1000, easing = Motion.Emphasized)) }
    val dim by animateFloatAsState(if (picked != null) .5f else 1f, tween(320, easing = Motion.Emphasized), label = "Redup heatmap")
    val measurer = rememberTextMeasurer()
    val label = T.caption.copy(color = p.secondary)
    val days = remember(rows, label) { rows.map { measurer.measure(shortDay(it.day), label) } }
    val hours = remember(label) { listOf(0, 6, 12, 18).map { measurer.measure("%02d".format(it), label) } }
    // The column of day names takes the widest name; the cells share the rest.
    val gutter = (days.maxOfOrNull { it.size.width } ?: 0) + with(density) { 8.dp.toPx() }
    val summary = remember(rows) { rhythmSummary(rows, sensor) }
    val readout = picked?.let { (d, h) ->
        val v = rows[d].values[h]
        "${longDay(rows[d].day)}, %02d.00 · ".format(h) + if (v.isNaN()) "tidak ada bacaan" else valueWithUnit(sensor, v)
    } ?: summary
    Column(modifier) {
        Text(readout, Modifier.padding(top = 4.dp, bottom = 10.dp), style = T.subhead, color = if (picked != null) p.ink else p.secondary)
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val pitch = (constraints.maxWidth - gutter) / bins
            val hourRow = hours.first().size.height + with(density) { 6.dp.toPx() }
            val height = with(density) { (pitch * rows.size + hourRow).toDp() }
            fun cellAt(o: Offset): Pair<Int, Int>? {
                val c = ((o.x - gutter) / pitch).toInt()
                val r = (o.y / pitch).toInt()
                return if (o.x >= gutter && c in 0 until bins && r in rows.indices) r to c else null
            }
            fun pick(o: Offset) { cellAt(o)?.let { if (it != picked) { haptics.tick(); picked = it } } }
            Canvas(Modifier.fillMaxWidth().height(height)
                .pointerInput(rows) {
                    detectTapGestures(onPress = { at ->
                        val before = picked
                        touching = true
                        pick(at)
                        val tapped = tryAwaitRelease()
                        touching = false
                        val cell = cellAt(at)
                        if (tapped && (cell == null || cell == before)) picked = null
                    })
                }
                .pointerInput(rows) {
                    detectHorizontalDragGestures(onDragStart = { touching = true }, onDragEnd = { touching = false },
                        onDragCancel = { touching = false }) { change, _ -> change.consume(); pick(change.position) }
                }
                .clearAndSetSemantics { contentDescription = "Ritme harian ${sensor.label.lowercase()}. $summary" }) {
                val gap = pitch * .14f
                val cell = pitch - gap
                val radius = CornerRadius(cell * .3f)
                val wave = (rows.size + bins).toFloat()
                rows.forEachIndexed { d, row ->
                    drawText(days[d], topLeft = Offset(0f, d * pitch + (cell - days[d].size.height) / 2))
                    for (h in 0 until bins) {
                        val f = ((reveal.value * (wave + 8f) - (d + h)) / 8f).coerceIn(0f, 1f)
                        if (f <= 0f) continue
                        val v = row.values[h]
                        val chosen = picked?.let { it.first == d && it.second == h } == true
                        val s = cell * (.5f + .5f * f)
                        val topLeft = Offset(gutter + h * pitch + (cell - s) / 2, d * pitch + (cell - s) / 2)
                        val color = if (v.isNaN()) p.fill else heatColor(sensor, v, ref, p)
                        drawRoundRect(color, topLeft, Size(s, s), radius, alpha = f * (if (chosen) 1f else dim))
                        if (chosen) drawRoundRect(p.ink, topLeft - Offset(gap / 2, gap / 2), Size(s + gap, s + gap), CornerRadius(cell * .36f),
                            style = Stroke(gap * .9f))
                    }
                }
                hours.forEachIndexed { i, text ->
                    drawText(text, topLeft = Offset(gutter + i * 6 * pitch, rows.size * pitch + with(density) { 4.dp.toPx() }))
                }
            }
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

// ----------------------------------------------------------------------------------------------------------- Landscape

/** The day's line on the sensor's own scale (0 to 1), missing slices drawn straight across from their neighbours. */
private fun filled(row: DayRow, sensor: Sensor): FloatArray {
    val scale = scaleOf(sensor)
    val v = row.values
    val known = v.indices.filter { !v[it].isNaN() }
    if (known.isEmpty()) return FloatArray(v.size)
    return FloatArray(v.size) { i ->
        val before = known.lastOrNull { it <= i }
        val after = known.firstOrNull { it >= i }
        val value = when {
            before == null -> v[after!!]
            after == null || after == before -> v[before]
            else -> v[before] + (v[after] - v[before]) * (i - before) / (after - before)
        }
        tapeFraction(value, scale)
    }
}

/**
 * Seven days as a landscape: one ridge per day, the oldest at the back, in perspective. The ridges rise one after another
 * as the view drifts into place (1.3 s); a sideways drag turns the landscape (it glides to a stop, never past its ends); a
 * tap on a ridge reads that day and hour. Every frame only moves numbers: the paths and strokes are made once.
 */
@Composable internal fun Landscape3D(rows: List<DayRow>, sensor: Sensor, modifier: Modifier = Modifier, height: Dp = 232.dp) {
    val p = palette
    val color = sensorColor(sensor)
    val still = LocalReducedMotion.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val bins = rows.firstOrNull()?.values?.size ?: 0
    val lines = remember(rows, sensor) { rows.map { filled(it, sensor) } }
    val yaw = remember { Animatable(-.36f).apply { updateBounds(-.8f, .3f) } }
    val reveal = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(rows) { reveal.animateTo(1f, tween(1300, easing = Motion.Emphasized)) }
    var picked by remember(rows) { mutableStateOf<Pair<Int, Int>?>(null) }
    LaunchedEffect(picked) { if (picked != null) { delay(4000); picked = null } }
    val top = remember(rows) { FloatArray(rows.size * bins * 2) }
    val base = remember(rows) { FloatArray(rows.size * bins * 2) }
    val ridges = remember(rows.size) { List(rows.size) { Path() } }
    val areas = remember(rows.size) { List(rows.size) { Path() } }
    val floor = remember { Path() }
    val strokes = remember(density) { with(density) { Stroke(1.5.dp.toPx(), join = StrokeJoin.Round) to Stroke(2.6.dp.toPx(), join = StrokeJoin.Round, cap = StrokeCap.Round) } }
    val measurer = rememberTextMeasurer()
    val label = T.caption.copy(color = p.secondary)
    val names = remember(rows, label) { rows.map { measurer.measure(shortDay(it.day), label) } }

    /** The front-most ridge under the finger, and the slice nearest to it, from the last frame's projection. */
    fun hit(at: Offset): Pair<Int, Int>? {
        val slop = with(density) { 14.dp.toPx() }
        for (d in rows.indices.reversed()) {
            var best = -1; var distance = Float.MAX_VALUE
            for (k in 0 until bins) {
                val dx = abs(top[(d * bins + k) * 2] - at.x)
                if (dx < distance) { distance = dx; best = k }
            }
            val i = (d * bins + best) * 2
            if (best >= 0 && at.y >= top[i + 1] - slop && at.y <= base[i + 1]) return d to best
        }
        return null
    }
    val readout = picked?.let { (d, k) ->
        val v = rows[d].values[k]
        "${longDay(rows[d].day)}, %02d.%02d · ".format(k * 24 / bins, (k * 1440 / bins) % 60) + if (v.isNaN()) "tidak ada bacaan" else valueWithUnit(sensor, v)
    } ?: "Geser untuk memutar, ketuk satu hari"
    Column(modifier) {
        Text(readout, Modifier.padding(top = 4.dp), style = T.subhead, color = if (picked != null) p.ink else p.secondary)
        Canvas(Modifier.fillMaxWidth().height(height)
            .pointerInput(rows) {
                val tracker = VelocityTracker()
                val turn = 2.2f / size.width
                detectHorizontalDragGestures(
                    onDragStart = { tracker.resetTracking() },
                    onDragEnd = { val v = tracker.calculateVelocity().x * turn; scope.launch { yaw.animateDecay(v, exponentialDecay(frictionMultiplier = 2.2f)) } },
                ) { change, dx ->
                    change.consume()
                    tracker.addPosition(change.uptimeMillis, change.position)
                    scope.launch { yaw.snapTo(yaw.value + dx * turn) }
                }
            }
            .pointerInput(rows) {
                detectTapGestures { at ->
                    val it = hit(at)
                    val again = it != null && picked?.let { was -> was.first == it.first && abs(was.second - it.second) <= 2 } == true
                    if (it != null && !again) haptics.tick()
                    picked = if (again) null else it
                }
            }
            .clearAndSetSemantics { contentDescription = "Lanskap tujuh hari ${sensor.label.lowercase()}. ${rhythmSummary(rows, sensor)}" }) {
            if (bins < 2) return@Canvas
            val rv = reveal.value
            val a = yaw.value - (1f - rv) * .45f
            val pitch = .5f
            val cy = cos(a); val sy = sin(a); val cp = cos(pitch); val sp = sin(pitch)
            val depth = .95f
            val camera = 3.4f
            val scale = size.width * .37f
            val ox = size.width * .55f
            val oy = size.height * .6f
            fun project(x: Float, y: Float, z: Float, out: FloatArray, i: Int) {
                val x1 = x * cy + z * sy
                val z1 = -x * sy + z * cy
                val y2 = y * cp + z1 * sp
                val z2 = -y * sp + z1 * cp
                val s = camera / (camera + z2)
                out[i] = ox + x1 * s * scale
                out[i + 1] = oy - y2 * s * scale
            }
            // The floor under the week.
            val corner = FloatArray(2)
            floor.rewind()
            listOf(-1f to depth, 1f to depth, 1f to -depth, -1f to -depth).forEachIndexed { i, (x, z) ->
                project(x, 0f, z, corner, 0)
                if (i == 0) floor.moveTo(corner[0], corner[1]) else floor.lineTo(corner[0], corner[1])
            }
            floor.close()
            drawPath(floor, p.fill)
            val n = rows.size
            for (d in 0 until n) {
                val z = depth * (1f - 2f * d / (n - 1).coerceAtLeast(1))
                val rise = ((rv * 1.35f - d * .05f) / (1.35f - .3f)).coerceIn(0f, 1f)
                val ridge = ridges[d]; val area = areas[d]
                ridge.rewind(); area.rewind()
                for (k in 0 until bins) {
                    val x = -1f + 2f * k / (bins - 1)
                    val i = (d * bins + k) * 2
                    project(x, lines[d][k] * .82f * rise, z, top, i)
                    project(x, 0f, z, base, i)
                    if (k == 0) { ridge.moveTo(top[i], top[i + 1]); area.moveTo(base[i], base[i + 1]); area.lineTo(top[i], top[i + 1]) }
                    else { ridge.lineTo(top[i], top[i + 1]); area.lineTo(top[i], top[i + 1]) }
                }
                val last = (d * bins + bins - 1) * 2
                area.lineTo(base[last], base[last + 1]); area.close()
                val chosen = picked?.first == d
                val near = .45f + .55f * d / (n - 1).coerceAtLeast(1)
                drawPath(area, p.cell)
                drawPath(area, color.copy(alpha = if (chosen) .32f else .1f + .1f * near))
                drawPath(ridge, color.copy(alpha = if (chosen) 1f else .3f + .5f * near), style = if (chosen) strokes.second else strokes.first)
                val first = d * bins * 2
                // Kept on the canvas: turned toward the viewer, the front ridge's name used to fall off the left edge.
                drawText(names[d], topLeft = Offset((base[first] - names[d].size.width - 8.dp.toPx()).coerceAtLeast(0f), base[first + 1] - names[d].size.height / 2f),
                    alpha = rise)
            }
            picked?.let { (d, k) ->
                val i = (d * bins + k) * 2
                drawLine(color.copy(alpha = .5f), Offset(top[i], top[i + 1]), Offset(base[i], base[i + 1]), 1.dp.toPx())
                drawCircle(p.cell, 5.dp.toPx(), Offset(top[i], top[i + 1]))
                drawCircle(color, 5.dp.toPx(), Offset(top[i], top[i + 1]), style = Stroke(2.2.dp.toPx()))
            }
        }
    }
}
