package id.smartagro.app

import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.snap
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
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.layout.layout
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
import kotlin.math.sqrt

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
            if (!largeText()) trailing?.invoke()
        }
        if (largeText() && trailing != null) Box(Modifier.padding(top = 8.dp)) { trailing() }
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
    LaunchedEffect(rings.map { it.share }, still) {
        sweeps.forEachIndexed { i, a ->
            launch {
                val to = rings[i].share ?: 0f
                if (still) a.snapTo(to) else { delay(160L + i * 120L); a.animateTo(to, tween(1100, easing = Motion.Emphasized)) }
            }
        }
    }
    val emphasis = rings.indices.map { i -> animateFloatAsState(if (i == selected) 1f else .4f, if (still) snap() else tween(260), label = "Cincin $i") }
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
        Crossfade(selected, animationSpec = if (still) snap() else tween(220), label = "Pusat cincin") { i ->
            val ring = rings.getOrNull(i)
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                // The full, uncapped values also appear in the sensor legend below.
                Text(ring?.share?.let { "${(it * 100).roundToInt()}%" } ?: "—",
                    style = T.title3.copy(fontSize = capped(20, 1.1f), lineHeight = capped(25, 1.1f)), color = p.ink)
                Text("pas", style = T.caption.copy(fontSize = capped(12, 1.2f), lineHeight = capped(16, 1.2f)), color = p.secondary)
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

/** A value's solid color on a chart: green inside the reference, the measuring color of its side outside it. */
internal fun zoneInk(sensor: Sensor, v: Double, ref: Reference?, p: Palette): Color = if (ref == null) p.tint else when (zoneOf(sensor, v, ref)) {
    -1 -> if (sensor == Sensor.Temperature) p.wetInk else p.dryInk
    1 -> if (sensor == Sensor.Temperature) p.dryInk else p.wetInk
    else -> p.tint
}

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

// ---------------------------------------------------------------------------------------------------------- Rhythm city

/**
 * Seven days by 24 hours, flat or raised (Maliq 2026-12-12: the ridge landscape felt thin; the most bookmarked chart on
 * 21st.dev, Contribution Skyline, lifts a grid into a city). Flat is the heatmap: day rows, hour columns, a diagonal wave
 * in (1 s). Raised lifts the same cells into blocks as tall as the hour's mean, the oldest day at the back, in one 700 ms
 * glide while the blocks rise in a wave, with a soft rising cue (falling when it settles). Raised, a sideways drag turns
 * the city and glides to a stop; in both, a finger reads a day and hour in the line above (a tick per cell), and the
 * reading lets go 3 s after the finger lifts or on a second tap. Each frame only moves numbers: colors are worked out once
 * per data and one Path is reused.
 */
@Composable internal fun RhythmCity(rows: List<DayRow>, sensor: Sensor, ref: Reference?, raised: Boolean, modifier: Modifier = Modifier) {
    val p = palette
    val context = LocalContext.current
    val still = LocalReducedMotion.current
    val haptics = rememberHaptics()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val n = rows.size
    val bins = rows.firstOrNull()?.values?.size ?: 24
    var picked by remember(rows) { mutableStateOf<Pair<Int, Int>?>(null) }
    var touching by remember { mutableStateOf(false) }
    LaunchedEffect(picked, touching) { if (picked != null && !touching) { delay(3000); picked = null } }
    val reveal = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(rows, still) {
        // Each diagonal starts 32 ms after its neighbour. Do not replay on refresh.
        if (still) reveal.snapTo(1f) else reveal.animateTo(1f,
            tween((n + bins + 8) * 32, easing = androidx.compose.animation.core.LinearEasing))
    }
    val lift = remember { Animatable(if (raised) 1f else 0f) }
    LaunchedEffect(raised, still) {
        val target = if (raised) 1f else 0f
        if (lift.value == target) return@LaunchedEffect
        UiSounds.play(context, if (raised) UiSounds.Cue.Rise else UiSounds.Cue.Settle)
        if (still) lift.snapTo(target) else lift.animateTo(target, tween(700, easing = Motion.Emphasized))
    }
    val yaw = remember { Animatable(-.42f).apply { updateBounds(-.9f, .5f) } }
    val dim by animateFloatAsState(if (picked != null) .45f else 1f, if (still) snap() else tween(320, easing = Motion.Emphasized), label = "Redup kota")
    // Opaque colors (the heatmap's soft tints laid on the card), so a block in front hides the one behind it.
    val tops = remember(rows, sensor, ref, p) {
        Array(n) { d -> Array(bins) { h -> rows[d].values[h].let { v -> (if (v.isNaN()) p.fill else heatColor(sensor, v, ref, p)).compositeOver(p.cell) } } }
    }
    val tall = remember(rows, sensor) {
        Array(n) { d -> FloatArray(bins) { h -> rows[d].values[h].let { if (it.isNaN()) 0f else tapeFraction(it, scaleOf(sensor)).coerceIn(.06f, 1f) } } }
    }
    val measurer = rememberTextMeasurer()
    val label = T.caption.copy(color = p.secondary, fontSize = capped(12, 1.15f), lineHeight = capped(14, 1.15f))
    val days = remember(rows, label, measurer) { rows.map { measurer.measure(shortDay(it.day), label) } }
    val hours = remember(label, measurer) { listOf(0, 6, 12, 18).map { measurer.measure("%02d".format(it), label) } }
    val gutter = (days.maxOfOrNull { it.size.width } ?: 0) + with(density) { 8.dp.toPx() }
    val summary = remember(rows, sensor) { rhythmSummary(rows, sensor) }
    val centers = remember(n, bins) { FloatArray(n * bins * 2) }
    val corners = remember { FloatArray(16) }
    val flat = remember { FloatArray(8) }
    val face = remember { Path() }
    val outline = remember(density) { Stroke(with(density) { 1.6.dp.toPx() }, join = StrokeJoin.Round) }
    val readout = picked?.let { (d, h) ->
        val v = if (h < 0) rows[d].values.filterNot { it.isNaN() }.average() else rows[d].values[h]
        if (h < 0) "${longDay(rows[d].day)} · rata-rata ${valueWithUnit(sensor, v)}"
        else "${longDay(rows[d].day)}, %02d.00 · ".format(h) + if (v.isNaN()) "tidak ada bacaan" else valueWithUnit(sensor, v)
    } ?: summary
    Column(modifier) {
        // Reserve the summary's height so selecting a shorter hour cannot move the grid under the finger.
        Box(Modifier.padding(top = 4.dp, bottom = 10.dp)) {
            if (picked != null) Text(summary, Modifier.clearAndSetSemantics { }, style = T.subhead, color = Color.Transparent)
            Text(readout, style = T.subhead, minLines = if (largeText()) 2 else 1, color = if (picked != null) p.ink else p.secondary)
        }
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val pitch = (constraints.maxWidth - gutter) / bins
            val hourRow = hours.first().size.height + with(density) { 6.dp.toPx() }
            val rowPitch = maxOf(pitch, days.first().size.height + with(density) { 2.dp.toPx() })
            val flatHeight = rowPitch * n + hourRow
            val cityHeight = with(density) { (constraints.maxWidth * .72f).coerceIn(216.dp.toPx(), 280.dp.toPx()) }
            fun flatCell(o: Offset): Pair<Int, Int>? {
                val c = ((o.x - gutter) / pitch).toInt()
                val r = (o.y / rowPitch).toInt()
                return if (o.x >= gutter && o.y >= 0f && c in 0 until bins && r in 0 until n) r to c else null
            }
            /** The block whose roof is nearest the finger, from the last frame's projection. */
            fun cityCell(o: Offset): Pair<Int, Int>? {
                val slop = with(density) { 20.dp.toPx() }
                var best: Pair<Int, Int>? = null; var distance = slop * slop
                for (d in 0 until n) for (h in 0 until bins) {
                    val i = (d * bins + h) * 2
                    val dx = centers[i] - o.x; val dy = centers[i + 1] - o.y
                    if (dx * dx + dy * dy < distance) { distance = dx * dx + dy * dy; best = d to h }
                }
                return best
            }
            fun cellAt(o: Offset) = if (lift.value < .5f) flatCell(o) else cityCell(o)
            fun pick(o: Offset) { cellAt(o)?.let { if (it != picked) { haptics.tick(); picked = it } } }
            // Read the animated height during layout. The rest of the card stays composed during the lift.
            Canvas(Modifier.fillMaxWidth().layout { measurable, bounds ->
                val height = (flatHeight + (cityHeight - flatHeight) * lift.value).roundToInt().coerceIn(bounds.minHeight, bounds.maxHeight)
                val child = measurable.measure(bounds.copy(minHeight = height, maxHeight = height))
                layout(child.width, height) { child.placeRelative(0, 0) }
            }
                .pointerInput(rows, pitch, rowPitch) {
                    detectTapGestures(onPress = { at ->
                        val before = picked
                        touching = true
                        try {
                            if (lift.value < .5f) {
                                pick(at)
                            }
                            if (tryAwaitRelease()) {
                                val cell = cellAt(at)
                                if (cell == null || cell == before) picked = null else pick(at)
                            }
                        } finally {
                            touching = false
                        }
                    })
                }
                .pointerInput(rows, still, pitch, rowPitch) {
                    val tracker = VelocityTracker()
                    val turn = 2.2f / size.width
                    detectHorizontalDragGestures(
                        onDragStart = { touching = true; tracker.resetTracking() },
                        onDragEnd = {
                            touching = false
                            val v = tracker.calculateVelocity().x * turn
                            if (lift.value >= .5f && !still) scope.launch { yaw.animateDecay(v, exponentialDecay(frictionMultiplier = 2.2f)) }
                        },
                        onDragCancel = { touching = false },
                    ) { change, dx ->
                        change.consume()
                        if (lift.value < .5f) pick(change.position)
                        else { tracker.addPosition(change.uptimeMillis, change.position); scope.launch { yaw.snapTo(yaw.value + dx * turn) } }
                    }
                }
                .clearAndSetSemantics {
                    contentDescription = "Ritme tujuh hari ${sensor.label.lowercase()}. $readout"
                    customActions = rows.mapIndexedNotNull { index, row ->
                        val mean = row.values.filterNot { it.isNaN() }.average()
                        if (mean.isNaN()) null else CustomAccessibilityAction(
                            "${longDay(row.day)}, rata-rata ${valueWithUnit(sensor, mean)}"
                        ) {
                            picked = index to -1
                            true
                        }
                    }
                }) {
                val l = lift.value
                val gap = pitch * .14f
                val cell = pitch - gap
                val radius = CornerRadius(cell * .3f)
                val wave = (n + bins).toFloat()
                // The city: x across the day (2 wide), z across the week (oldest at the back), y up to half a unit.
                val a = yaw.value
                val cy = cos(a); val sy = sin(a)
                val tilt = .5f
                val cp = cos(tilt); val sp = sin(tilt)
                val camera = 3.6f
                val step = 2f / bins
                val zStep = .18f
                val depth = zStep * n / 2f
                val inset = step * .08f
                // Bound the highest roof and the nearest hour label over the full turn, including wide screens.
                val reach = sqrt(1f + depth * depth)
                val labelReach = sqrt(1f + (depth + .1f) * (depth + .1f))
                val above = (.5f * cp + reach * sp) * camera / (camera - .5f * sp + reach * cp)
                val below = labelReach * sp * camera / (camera - labelReach * cp)
                val scale = minOf(size.width * .46f / reach, (cityHeight - hourRow) / (above + below))
                val ox = size.width * .5f
                val oy = (cityHeight - hourRow + (above - below) * scale) / 2
                fun project(x: Float, y: Float, z: Float, i: Int) {
                    val x1 = x * cy + z * sy
                    val z1 = -x * sy + z * cy
                    val y2 = y * cp + z1 * sp
                    val z2 = -y * sp + z1 * cp
                    val s = camera / (camera + z2)
                    corners[i] = ox + x1 * s * scale
                    corners[i + 1] = oy - y2 * s * scale
                }
                fun quad(i0: Int, i1: Int, i2: Int, i3: Int) {
                    face.rewind()
                    face.moveTo(corners[i0], corners[i0 + 1]); face.lineTo(corners[i1], corners[i1 + 1])
                    face.lineTo(corners[i2], corners[i2 + 1]); face.lineTo(corners[i3], corners[i3 + 1]); face.close()
                }
                val solid = (l / .3f).coerceIn(0f, 1f)
                val ascending = sy > 0f
                for (d in 0 until n) {
                    val zc = depth * (1f - 2f * (d + .5f) / n)
                    val z0 = zc - zStep / 2 + zStep * .12f
                    val z1 = zc + zStep / 2 - zStep * .12f
                    for (k in 0 until bins) {
                        val h = if (ascending) k else bins - 1 - k
                        val f = ((reveal.value * (wave + 8f) - (d + h)) / 8f).coerceIn(0f, 1f)
                        if (f <= 0f) continue
                        val chosen = picked?.let { it.first == d && (it.second == h || it.second < 0) } == true
                        val alpha = f * (if (chosen) 1f else dim)
                        // Raised, the others fade toward the card instead of turning see-through, so the city stays solid.
                        val fade = if (chosen) 0f else 1f - dim
                        val top = tops[d][h]
                        val roof = lerp(top, p.cell, fade)
                        // Flat cell, grown by the entry wave.
                        val s = cell * (.5f + .5f * f)
                        val fx0 = gutter + h * pitch + (cell - s) / 2
                        val fy0 = d * rowPitch + (rowPitch - s) / 2
                        // The block rises behind the glide, front-left first.
                        val w = (h + 3f * (n - 1 - d)) / (bins + 3f * n)
                        val rise = (l * 1.5f - .5f * w).coerceIn(0f, 1f)
                        val y = tall[d][h] * .5f * rise
                        val x0 = -1f + h * step + inset
                        val x1 = x0 + step - 2 * inset
                        // Corners 0-3 the roof (far-left, far-right, near-right, near-left), 4-7 the same at the ground.
                        project(x0, y, z1, 0); project(x1, y, z1, 2); project(x1, y, z0, 4); project(x0, y, z0, 6)
                        project(x0, 0f, z1, 8); project(x1, 0f, z1, 10); project(x1, 0f, z0, 12); project(x0, 0f, z0, 14)
                        flat[0] = fx0; flat[1] = fy0; flat[2] = fx0 + s; flat[3] = fy0; flat[4] = fx0 + s; flat[5] = fy0 + s; flat[6] = fx0; flat[7] = fy0 + s
                        for (c in 0 until 8) {
                            val j = (c % 4) * 2
                            corners[c * 2] = flat[j] + (corners[c * 2] - flat[j]) * l
                            corners[c * 2 + 1] = flat[j + 1] + (corners[c * 2 + 1] - flat[j + 1]) * l
                        }
                        val ci = (d * bins + h) * 2
                        centers[ci] = (corners[0] + corners[4]) / 2; centers[ci + 1] = (corners[1] + corners[5]) / 2
                        if (solid > 0f) {
                            if (y > 0f) {
                                quad(6, 4, 12, 14); drawPath(face, lerp(roof, Color.Black, .14f), alpha = f * solid)
                                if (ascending) quad(4, 2, 10, 12) else quad(6, 0, 8, 14)
                                drawPath(face, lerp(roof, Color.Black, .26f), alpha = f * solid)
                            }
                            quad(0, 2, 4, 6); drawPath(face, roof, alpha = f * solid)
                            if (chosen) drawPath(face, p.ink, alpha = solid, style = outline)
                        }
                        if (solid < 1f) {
                            drawRoundRect(top, Offset(fx0, fy0), Size(s, s), radius, alpha = alpha * (1f - solid))
                            if (chosen) drawRoundRect(p.ink, Offset(fx0 - gap / 2, fy0 - gap / 2), Size(s + gap, s + gap), CornerRadius(cell * .36f),
                                style = Stroke(gap * .9f), alpha = 1f - solid)
                        }
                    }
                }
                // Projected street labels collide at oblique angles. Keep the date order in a fixed legend.
                val labelAlpha = (1f - l * 3f).coerceAtLeast(0f)
                if (labelAlpha > 0f) for (d in 0 until n) {
                    val y = d * rowPitch + (rowPitch - days[d].size.height) / 2
                    drawText(days[d], topLeft = Offset(0f, y), alpha = reveal.value * labelAlpha)
                }
                hours.forEachIndexed { i, text ->
                    project(-1f + i * 6 * step, 0f, -depth - .1f, 0)
                    val fx = gutter + i * 6 * pitch; val fy = n * rowPitch + 4.dp.toPx()
                    drawText(text, topLeft = Offset(fx + (corners[0] - fx) * l, fy + (corners[1] + 2.dp.toPx() - fy) * l), alpha = reveal.value)
                }
            }
        }
        Text(if (raised) "Hari terbaru di depan · Geser untuk memutar" else "Geser untuk membaca rata-rata tiap jam",
            style = T.caption, color = p.secondary)
    }
}
