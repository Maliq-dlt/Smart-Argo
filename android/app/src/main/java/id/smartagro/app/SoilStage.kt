package id.smartagro.app

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.math.*

/*
 * Grafik is one block of real earth. Its water, its warmth and its acidity take turns inside the same block, over one ruler
 * of hours; the conclusion stands above it in words, and words, number and picture all follow the finger.
 */

/** Space between the edge of the block and its first hour, the same for the three readings and for the ruler. */
private val INSET = 12.dp
private val HEIGHT = 236.dp

/** What the whole period comes down to, in one sentence. */
internal fun periodHeadline(sensor: Sensor, readings: List<Reading>, now: Double?, ref: Reference?, week: Boolean, zone: ZoneId = ZoneId.systemDefault()): String {
    val values = readings.mapNotNull { it.value }
    if (values.isEmpty()) return "Belum ada bacaan."
    val value = now ?: values.last()
    return when (sensor) {
        Sensor.Moisture -> when {
            ref == null -> "Tanah ini masih dikenali."
            value < ref.low -> "Tanah sudah kering."
            value < ref.low + 10 -> "Tanah mulai kering."
            value >= ref.wet -> "Tanah masih basah."
            else -> "Tanah cukup lembap."
        }
        Sensor.Temperature -> {
            val top = readings.maxBy { it.value ?: Double.NEGATIVE_INFINITY }
            val at = top.at.atZone(zone)
            val hot = ref != null && values.max() >= ref.hotC
            if (!hot && values.max() - values.min() < 1.5) "Suhu tanah stabil."
            else (if (hot) "Terlalu panas " else "Paling hangat ") +
                if (week) "hari ${longDay(at.toLocalDate())}." else "pukul ${"%02d".format(at.plusMinutes(30).hour)}.00."
        }
        Sensor.Ph -> {
            val shift = values.last() - values.first()
            val range = ref?.ph
            when {
                range != null && value < range.start -> "Tanah terlalu asam."
                range != null && value > range.endInclusive -> "Tanah terlalu basa."
                abs(shift) >= .5 -> "pH ${if (shift < 0) "turun" else "naik"} ${formatValue(sensor, abs(shift))} dalam ${if (week) "7 hari" else "24 jam"}."
                range != null -> "pH tanah cocok."
                else -> "pH tanah stabil."
            }
        }
    }
}

/**
 * The history with the newest reading at its end, so the line ends at the number above it. A reading that came in just
 * after the window was taken stands on its last moment; a much later one waits until the history is loaded again.
 */
internal fun withLatest(history: List<Reading>, latest: Reading?, window: HistoryWindow): List<Reading> {
    if (latest?.value == null || latest.at.isBefore(window.from) || latest.at.isAfter(window.to.plusSeconds(600))) return history
    if (history.any { it.sensor == latest.sensor && !it.at.isBefore(latest.at) }) return history
    return history + (if (latest.at.isAfter(window.to)) latest.copy(at = window.to) else latest)
}

/** The same, for the one moment under the finger. */
internal fun momentHeadline(sensor: Sensor, value: Double?, readings: List<Reading>, ref: Reference?, watered: Boolean): String {
    if (value == null) return "Tidak ada bacaan saat itu."
    return when (sensor) {
        Sensor.Moisture -> pastSentence(value.toFloat(), ref, watered)
        Sensor.Temperature -> {
            val values = readings.mapNotNull { it.value }
            when {
                ref != null && value >= ref.hotC -> "Terlalu panas saat itu."
                values.max() - values.min() < 1.5 -> "Suhunya hampir sama saat itu."
                value >= values.max() - .3 -> "Saat paling hangat."
                value <= values.min() + .3 -> "Saat paling sejuk."
                ref != null -> "Suhu masih aman saat itu."
                else -> "Suhu tanah saat itu."
            }
        }
        Sensor.Ph -> when (phWord(value, ref)?.text) {
            "Asam" -> "Terlalu asam saat itu."
            "Basa" -> "Terlalu basa saat itu."
            "Sesuai" -> "pH cocok saat itu."
            else -> "pH tanah saat itu."
        }
    }
}

@Composable internal fun SoilStage(sensor: Sensor, history: List<Reading>, window: HistoryWindow, health: Health, ref: Reference?, week: Boolean,
    axis: List<Pair<Float, String>>, emptyText: String, onOpen: () -> Unit, modifier: Modifier = Modifier) {
    val p = palette
    val haptics = rememberHaptics()
    val series = remember(history, health.samples, window) { health.samples.values.fold(history) { all, latest -> withLatest(all, latest, window) } }
    val still = LocalReducedMotion.current
    val scope = rememberCoroutineScope()
    val segments = remember(series, sensor, window) { plottedReadings(series, sensor, window) }
    val readings = remember(segments) { segments.flatten() }
    if (readings.isEmpty()) {
        EmptyState("Belum ada grafik", emptyText, "Lihat rincian", water = true, onAction = onOpen)
        return
    }
    val poured = remember(segments, sensor) { if (sensor == Sensor.Moisture) segments.flatMap(::wateringMoments) else emptyList() }
    var moment by remember(window) { mutableStateOf<Instant?>(null) }
    var touching by remember { mutableStateOf(false) }
    val finger = remember { mutableFloatStateOf(0f) }
    // The needle of the ruler, 0 to 1. It rests on the last hour.
    val needle = remember { Animatable(1f) }
    val picked = moment?.let { nearestReading(readings, it, window) { r -> r.at } }
    val inset = with(LocalDensity.current) { INSET.toPx() }
    val span = Duration.between(window.from, window.to).toMillis().coerceAtLeast(1)
    val shown by rememberUpdatedState(picked)
    val known by rememberUpdatedState(readings)
    fun go(fraction: Float) {
        val at = window.from.plusMillis((fraction.toDouble() * span).toLong())
        if (nearestReading(known, at, window) { it.at } != shown) haptics.tick()
        moment = at
        scope.launch { needle.snapTo(fraction) }
    }
    fun rest() {
        touching = false; moment = null
        scope.launch { if (still) needle.snapTo(1f) else needle.animateTo(1f, Motion.screen()) }
    }

    val now = health.value(sensor)
    val value = if (moment != null) picked?.value else now ?: readings.last().value
    val at = if (moment != null) picked?.at ?: moment else health.samples[sensor]?.at?.takeIf { now != null } ?: readings.last().at
    val words = if (moment == null) periodHeadline(sensor, readings, value, ref, week)
        else momentHeadline(sensor, value, readings, ref, picked != null && poured.any { !picked.at.isBefore(it) && Duration.between(it, picked.at).toMinutes() <= 60 })
    val number = value?.let { formatValue(sensor, it) } ?: "—"
    val unit = when (sensor) { Sensor.Moisture -> "%"; Sensor.Temperature -> "°C"; Sensor.Ph -> "pH" }

    Column(modifier.nagiInterest("chart-${sensor.key}").arrive().fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 20.dp)) {
            AnimatedContent(words, Modifier.fillMaxWidth(), label = "Kesimpulan", transitionSpec = {
                fadeIn(tween(if (still) 0 else 180, if (still) 0 else 70)) togetherWith fadeOut(tween(if (still) 0 else 70))
            }) { Text(it, style = T.title1.copy(fontSize = capped(24, 1.4f), lineHeight = capped(30, 1.4f)), color = p.ink) }
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(Modifier.fillMaxWidth().padding(top = 4.dp).clearAndSetSemantics { contentDescription = "$number $unit, ${chartTime(at, week)}" },
                horizontalArrangement = Arrangement.SpaceBetween, itemVerticalAlignment = androidx.compose.ui.Alignment.Bottom) {
                Row {
                    val built by rememberBuildUp("Angka grafik", 1.1f)
                    val style = T.figure.copy(fontSize = capped(64, 1.2f), lineHeight = capped(68, 1.2f))
                    // Counted in the form the number is written in, so 6,2 passes through 3,1 and 37 through 18.
                    val goal = number.replace(',', '.').toDoubleOrNull()
                    if (built >= 1f || goal == null) RollingText(number, style, p.ink, Modifier.alignByBaseline())
                    else Text(if (',' in number) String.format(ID_LOCALE, "%.1f", goal * built) else (goal * built).roundToInt().toString(), Modifier.alignByBaseline(), style = style.copy(fontFeatureSettings = "tnum"), color = p.ink, maxLines = 1, softWrap = false)
                    Text(unit, Modifier.alignByBaseline().padding(start = 6.dp), style = T.title2, color = p.secondary)
                }
                RollingText(chartTime(at, week), T.body.copy(fontWeight = FontWeight.Medium), p.secondary, Modifier.padding(bottom = 13.dp))
            }
        }
        val scrub = Modifier.nagiScrub().pointerInput(window) {
            horizontalTouch(start = { touching = true }, end = { rest() }) { to, _ ->
                finger.floatValue = to.x
                go(((to.x - inset) / (size.width - inset * 2)).coerceIn(0f, 1f))
            }
        }.semantics {
            contentDescription = "Geser jam ${lowerFirst(sensor.label)}"
            stateDescription = "$number $unit, ${chartTime(at, week)}"
            val index = picked?.let(readings::indexOf) ?: readings.lastIndex
            progressBarRangeInfo = ProgressBarRangeInfo(index.toFloat(), 0f..readings.lastIndex.toFloat().coerceAtLeast(1f), (readings.size - 2).coerceAtLeast(0))
            setProgress { target ->
                val next = readings.getOrNull(target.takeIf { it.isFinite() }?.roundToInt() ?: -1) ?: return@setProgress false
                go((Duration.between(window.from, next.at).toMillis().toFloat() / span).coerceIn(0f, 1f)); true
            }
        }
        Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp).then(scrub)) {
            AnimatedContent(sensor, Modifier.fillMaxWidth().height(HEIGHT).clip(RoundedCornerShape(26.dp)).wetEarth(p.dark), label = "Isi tanah", transitionSpec = {
                val ms = if (still) Motion.REDUCED_FADE else 380
                fadeIn(Motion.fade(ms)) togetherWith fadeOut(Motion.fade(ms))
            }) { one ->
                // What is drawn on the dark earth uses the light ink in both appearances.
                CompositionLocalProvider(LocalPalette provides if (one == Sensor.Moisture) p else DarkPalette) {
                    Layer(one, series, window, ref, week, moment, touching, finger, inset)
                }
            }
            HourRuler(week, { needle.value }, touching)
            AxisLabels(axis, Modifier.padding(horizontal = 4.dp))
        }
    }
}

/** "Kelembapan" to "kelembapan"; "pH tanah" stays as it is. */
internal fun lowerFirst(text: String) = text.replaceFirstChar { it.lowercase() }

/** One reading inside the block. It reads its own history, so the one that leaves does not change while it fades. */
@Composable private fun Layer(sensor: Sensor, history: List<Reading>, window: HistoryWindow, ref: Reference?, week: Boolean, moment: Instant?,
    touching: Boolean, finger: State<Float>, inset: Float) {
    val still = LocalReducedMotion.current
    val segments = remember(history, sensor, window) { plottedReadings(history, sensor, window) }
    val picked = remember(segments, moment) { moment?.let { nearestReading(segments.flatten(), it, window) { r -> r.at } } }
    val gap = moment != null && picked == null
    val reveal = rememberBuildUp("Grafik", 1.1f, sensor)
    if (segments.isEmpty()) return
    val inner = remember(finger, inset) { derivedStateOf { finger.value - inset } }
    val pad = Modifier.padding(horizontal = INSET, vertical = 14.dp)
    when (sensor) {
        Sensor.Moisture -> SoilSlab(segments, window, ref, HEIGHT, Modifier, picked, finger, touching, gap, hours = !week, inset = INSET) { reveal.value }
        Sensor.Temperature -> HeatBeads(segments, window, ref, HEIGHT - 28.dp, pad, picked, inner, touching, gap) { reveal.value }
        Sensor.Ph -> LitmusRow(segments, window, ref, HEIGHT - 28.dp, pad, picked, inner, touching, gap) { reveal.value }
    }
}

/** The dark, damp side of the same slab: the ground the other two readings are set in. */
@Composable private fun Modifier.wetEarth(dark: Boolean): Modifier {
    val context = LocalContext.current
    val image = remember { soilPictures(context.resources).second }
    return drawBehind {
        val cut = IntSize(min(image.width.toFloat(), image.height * size.width / size.height).roundToInt(), image.height)
        drawImage(image, IntOffset(image.width - cut.width, 0), cut, IntOffset.Zero, IntSize(ceil(size.width).toInt(), ceil(size.height).toInt()),
            filterQuality = FilterQuality.Medium)
        drawRect(Color.Black, alpha = if (dark) .3f else .16f)
    }
}

/**
 * Acidity as strips of litmus paper pushed into the soil, one for every hour or day: the top of the paper is the reading,
 * its colour is what the paper turned to. The pale pane is where the plant is at home.
 */
@Composable internal fun LitmusRow(segments: List<List<Reading>>, window: HistoryWindow, ref: Reference?, height: Dp, modifier: Modifier,
    picked: Reading?, finger: State<Float>, touching: Boolean, gap: Boolean = false, reveal: () -> Float = { 1f }) {
    val p = palette
    val still = LocalReducedMotion.current
    val count = plotSlots(window, Sensor.Temperature)
    val chart = rememberChartMorph(remember(segments, window, ref, count) {
        val slots = slotsOf(segments, window, count)
        Array(count + 1) { i -> if (i == count) chartBand(bandOf(Sensor.Ph, ref)) else ChartMark(slots.mean[i]) }
    })
    val marker = picked?.let { slotIndex(it.at, window, count) }
    var last by remember(count) { mutableStateOf<Int?>(null) }
    if (marker != null) SideEffect { last = marker }
    val focus = animateFloatAsState(if (picked == null) 0f else 1f, if (still || gap) snap() else Motion.element(), label = "Sorot pH")
    val texts = rememberTextMeasurer()
    val caption = T.caption
    val fits = remember(caption) { texts.measure("pas", caption) }
    val sour = remember(caption) { texts.measure("asam", caption) }
    val alkaline = remember(caption) { texts.measure("basa", caption) }
    val paper = Color(0xFFF6EBDA)
    Canvas(modifier.fillMaxWidth().height(height)) {
        val t = chart.progress.value
        val n = chart.count
        val pitch = size.width / n
        val wide = min(pitch * .62f, 18.dp.toPx())
        fun y(v: Double) = size.height * (1f - .92f * tapeFraction(v, PhScale))
        val band = chart.alpha(n, t)
        if (band > 0f) {
            val top = y(chart.high(n, t))
            drawRoundRect(p.ink, Offset(0f, top), Size(size.width, y(chart.low(n, t)) - top), CornerRadius(6.dp.toPx()), alpha = .14f * band)
            drawText(fits, p.ink, Offset(8.dp.toPx(), top - fits.size.height - 2.dp.toPx()), alpha = band)
        }
        drawText(alkaline, p.secondary, Offset(size.width - alkaline.size.width, 0f))
        val lit = focus.value
        val spot = if (touching) finger.value else ((marker ?: last ?: 0) + .5f) * pitch
        val open = reveal()
        for (i in 0 until n) {
            val f = ((open * (n + 8f) - i) / 8f).coerceIn(0f, 1f).let { it * it * (3 - 2 * it) }
            val alpha = chart.alpha(i, t) * f
            if (alpha <= 0f) continue
            val v = chart.mean(i, t)
            val x = (i + .5f) * pitch
            val near = lit * exp(-((x - spot) / (min(pitch, 30.dp.toPx()) * 1.1f)).pow(2))
            val w = wide * (1f + .3f * near)
            val hue = if (v < 6.5) lerp(p.warn, p.soilDry, ((v - 4) / 2.5).toFloat().coerceIn(0f, 1f))
                else lerp(p.soilDry, p.water, ((v - 6.5) / 2.5).toFloat().coerceIn(0f, 1f))
            val top = size.height - (size.height - y(v)) * f
            // Dry paper at the top, the colour it turned to below, and the foot sinking into the dark.
            drawRoundRect(Brush.verticalGradient(0f to paper, .1f to paper, .24f to hue, .7f to hue, 1f to hue.copy(alpha = 0f), startY = top, endY = size.height),
                Offset(x - w / 2, top), Size(w, size.height - top), CornerRadius(3.dp.toPx()), alpha = alpha * (1f - lit * .5f * (1f - near)))
        }
        drawText(sour, p.secondary, Offset(size.width - sour.size.width, size.height - sour.size.height))
    }
}

/** The hours as a ruler: the marks near the needle stand up, and the needle glides back to now when it is let go. */
@Composable private fun HourRuler(week: Boolean, at: () -> Float, held: Boolean) {
    val p = palette
    val lift = animateFloatAsState(if (held) 1f else 0f, if (LocalReducedMotion.current) snap() else Motion.element(), label = "Penggaris jam")
    val marks = if (week) 28 else 48
    val major = if (week) 4 else 16
    Canvas(Modifier.fillMaxWidth().padding(top = 8.dp).height(34.dp)) {
        val inset = INSET.toPx()
        val pitch = (size.width - inset * 2) / marks
        val x = inset + at() * (size.width - inset * 2)
        for (i in 0..marks) {
            val tx = inset + i * pitch
            val near = exp(-((tx - x) / 26.dp.toPx()).pow(2))
            val tall = (if (i % major == 0) 15.dp else 8.dp).toPx() + near * (5 + 7 * lift.value).dp.toPx()
            drawLine(lerp(p.tertiary, p.ink, near), Offset(tx, 0f), Offset(tx, tall), 1.5.dp.toPx(), StrokeCap.Round)
        }
        drawLine(p.ink, Offset(x, 0f), Offset(x, 30.dp.toPx()), 3.dp.toPx(), StrokeCap.Round)
    }
}
