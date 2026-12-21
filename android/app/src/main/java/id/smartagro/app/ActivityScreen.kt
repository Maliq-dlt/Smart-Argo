package id.smartagro.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val CARE_KINDS = listOf(
    "watering" to "Siram",
    "fertilizing" to "Pupuk",
    "inspection" to "Periksa",
    "note" to "Catatan",
)
private val ID = Locale.forLanguageTag("id-ID")
private val dayMonth = DateTimeFormatter.ofPattern("d MMMM", ID)
private val dayTime = DateTimeFormatter.ofPattern("d MMM, HH.mm", ID)

internal fun plottedReadings(readings: List<Reading>, sensor: Sensor, window: HistoryWindow?) =
    if (window == null) emptyList() else chartSegments(readings.filter { !it.at.isBefore(window.from) && it.at.isBefore(window.to) }, sensor)

/** The loaded window; practice data ends at its last sample, so its range counts back from there instead of from now. */
internal fun chartWindow(state: AppState): HistoryWindow? = state.historyChartWindow ?: if (state.demo) {
    state.history.maxOfOrNull { it.at }?.let { last -> state.historyRange.window(last.plusSeconds(1)) }
} else null

private fun axisFor(window: HistoryWindow, range: HistoryRange, live: Boolean): List<Pair<Float, String>> = when {
    range == HistoryRange.Week -> listOf(0f to "7 hari lalu", 3f / 7 to "4 hari lalu", 1f to "Hari ini")
    else -> listOf(0f, 1f / 3, 2f / 3, 1f).map { f ->
        val at = window.from.plusMillis((Duration.between(window.from, window.to).toMillis() * f).toLong())
        f to if (f == 1f && live) "Sekarang" else hhmm(at)
    }
}

/**
 * Range capsules (Maliq 2026-12-12: the line was too default; Apple Health draws a range per slot). The window is cut
 * into equal slots, each a capsule from its lowest to its highest trusted reading, green inside the reference and in
 * the dry or wet ink outside it. A slot without readings stays empty, so a pause in sending shows as a gap. On arrival
 * the capsules open from their mean outward in a wave from the left (reveal 0 to 1). The picked reading sits on its
 * slot's capsule with a guide line.
 */
@Composable private fun SensorTrace(segments: List<List<Reading>>, window: HistoryWindow, sensor: Sensor, ref: Reference?,
                                    height: Dp, modifier: Modifier = Modifier, picked: Reading? = null, reveal: () -> Float = { 1f }) {
    val p = palette
    val span = Duration.between(window.from, window.to).toMillis().coerceAtLeast(1)
    // Half-hour slots over a day, four-hour slots over a week.
    val count = if (span > Duration.ofHours(36).toMillis()) 42 else 48
    val slots = remember(segments, window, count) { slotsOf(segments, window, count) }
    val scale = scaleOf(sensor)
    val chart = rememberChartMorph(remember(slots, sensor, ref, p) {
        Array(count + 1) { i ->
            if (i == count) chartBand(bandOf(sensor, ref))
            else if (slots.mean[i].isNaN()) ChartMark()
            else ChartMark(slots.mean[i], slots.low[i], slots.high[i], zoneInk(sensor, slots.mean[i], ref, p))
        }
    })
    val sheen = remember(p) { Brush.verticalGradient(listOf(p.water.copy(alpha = .16f), p.water.copy(alpha = 0f),
        p.soilDry.copy(alpha = .18f))) }
    val dotStroke = with(LocalDensity.current) { remember(density) { Stroke(2.dp.toPx()) } }
    val pickedSlot = picked?.let { slotIndex(it.at, window, count) }
    val pickedInk = picked?.value?.let { zoneInk(sensor, it, ref, p) }
    Canvas(modifier.fillMaxWidth().height(height)) {
        val inset = 5.dp.toPx()
        val t = chart.progress.value
        val n = chart.count
        val pitch = (size.width - 2 * inset) / n
        val w = (pitch * .6f).coerceAtMost(6.dp.toPx())
        fun y(v: Double) = size.height - inset - tapeFraction(v, scale) * (size.height - 2 * inset)
        if (chart.alpha(n, t) > 0f) {
            val top = y(chart.high(n, t))
            drawRoundRect(p.band, Offset(0f, top), Size(size.width, y(chart.low(n, t)) - top), CornerRadius(4.dp.toPx()), alpha = chart.alpha(n, t))
        }
        val r = reveal()
        for (i in 0 until n) {
            val f = ((r * (n + 10f) - i) / 10f).coerceIn(0f, 1f)
            val alpha = f * chart.alpha(i, t)
            if (alpha <= 0f) continue
            val ym = y(chart.mean(i, t))
            val top = ym + (y(chart.high(i, t)) - ym) * f
            val bottom = ym + (y(chart.low(i, t)) - ym) * f
            val origin = Offset(inset + (i + .5f) * pitch - w / 2, top - w / 2)
            val bounds = Size(w, bottom - top + w)
            drawRoundRect(chart.ink(i, t), origin, bounds, CornerRadius(w / 2), alpha = alpha)
            drawRoundRect(sheen, origin, bounds, CornerRadius(w / 2), alpha = alpha)
        }
        picked?.let { reading ->
            val dot = Offset(inset + (requireNotNull(pickedSlot) + .5f) * pitch, y(requireNotNull(reading.value)))
            drawLine(p.secondary.copy(alpha = .4f), Offset(dot.x, 0f), Offset(dot.x, size.height))
            drawCircle(p.cell, 4.dp.toPx(), dot)
            drawCircle(requireNotNull(pickedInk), 4.dp.toPx(), dot, style = dotStroke)
        }
    }
}

/** The lowest, highest and mean trusted reading of each equal slot of a window; NaN where none arrived. */
internal class Slots(val low: DoubleArray, val high: DoubleArray, val mean: DoubleArray)

internal fun slotIndex(at: java.time.Instant, window: HistoryWindow, count: Int): Int {
    val span = Duration.between(window.from, window.to).toMillis().coerceAtLeast(1)
    return (Duration.between(window.from, at).toMillis() * count / span).toInt().coerceIn(0, count - 1)
}

internal fun slotsOf(segments: List<List<Reading>>, window: HistoryWindow, count: Int): Slots {
    val low = DoubleArray(count) { Double.NaN }
    val high = DoubleArray(count) { Double.NaN }
    val sum = DoubleArray(count)
    val n = IntArray(count)
    segments.forEach { segment -> segment.forEach { r ->
        val v = requireNotNull(r.value)
        val i = slotIndex(r.at, window, count)
        if (n[i] == 0 || v < low[i]) low[i] = v
        if (n[i] == 0 || v > high[i]) high[i] = v
        sum[i] += v; n[i]++
    } }
    return Slots(low, high, DoubleArray(count) { if (n[it] == 0) Double.NaN else sum[it] / n[it] })
}

internal fun chartEmptyText(state: AppState, sensor: Sensor) = when {
    !state.historyLoaded && state.busy -> "Memuat riwayat sensor…"
    !state.historyLoaded -> "Riwayat sensor belum tersedia. Muat ulang dari Aktivitas."
    !state.demo && state.overviews.find { it.id == state.selectedUnit?.id }?.at == null ->
        "Menunggu bacaan pertama dari alat. Periksa daya dan Wi-Fi alat."
    else -> "Belum ada bacaan ${sensor.label.lowercase()} yang valid pada periode ini."
}

@Composable internal fun ChartSheet(state: AppState, model: AgroViewModel, sensor: Sensor, ref: Reference?, onDismiss: () -> Unit) {
    val p = palette
    val haptics = rememberHaptics()
    val window = chartWindow(state)
    val segments = remember(state.history, sensor, window) { plottedReadings(state.history, sensor, window) }
    val points = remember(segments) { segments.flatten() }
    var picked by remember(points) { mutableIntStateOf(points.lastIndex) }
    var dragging by remember(points) { mutableStateOf(false) }
    val finger = remember { mutableFloatStateOf(0f) }
    fun pick(x: Float, width: Float, inset: Float) {
        if (window == null || points.isEmpty()) return
        finger.floatValue = x
        val fraction = ((x - inset) / (width - 2 * inset).coerceAtLeast(1f)).coerceIn(0f, 1f)
        val target = window.from.toEpochMilli() + (Duration.between(window.from, window.to).toMillis() * fraction.toDouble()).toLong()
        val found = points.binarySearchBy(target) { it.at.toEpochMilli() }
        val right = if (found >= 0) found else (-found - 1).coerceAtMost(points.lastIndex)
        val left = (right - 1).coerceAtLeast(0)
        val index = if (abs(points[left].at.toEpochMilli() - target) < abs(points[right].at.toEpochMilli() - target)) left else right
        if (index != picked) { haptics.tick(); picked = index }
    }
    val rest = { picked = points.lastIndex }
    AgroSheet(sensor.label, onDismiss) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Segmented(HistoryRange.entries.map { it.label }, state.historyRange.ordinal, { model.selectHistoryRange(HistoryRange.entries[it]) })
            val sample = points.getOrNull(picked)
            val at = sample?.at
            Row(Modifier.padding(top = 18.dp, start = 4.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(sample?.value?.let { formatValue(sensor, it) } ?: "—", style = T.figure, color = p.ink)
                Text(when (sensor) { Sensor.Moisture -> "%"; Sensor.Temperature -> "°C"; Sensor.Ph -> "pH" }, style = T.headline, color = p.secondary,
                    modifier = Modifier.padding(bottom = 8.dp))
                Spacer(Modifier.weight(1f))
                at?.let { Text(if (state.historyRange == HistoryRange.Day) hhmm(it) else dayTime.format(it.atZone(ZoneId.systemDefault())),
                    style = T.subhead, color = p.secondary, modifier = Modifier.padding(bottom = 8.dp)) }
            }
            Column(Modifier.padding(top = 8.dp).clip(RoundedCornerShape(20.dp)).background(p.cell).padding(14.dp)) {
                if (window == null || points.isEmpty()) {
                    if (state.busy) Footnote("Memuat bacaan…")
                    else EmptyState("Belum ada grafik", chartEmptyText(state, sensor), if (state.demo) "Tutup" else "Coba lagi", water = true) {
                        if (state.demo) onDismiss() else model.loadHistory()
                    }
                }
                else {
                    val plot = Modifier
                        // A press reads at once; when it turns into a horizontal drag the drag takes over, and the dot only
                        // goes back when the finger lifts (or the sheet's scroll takes the gesture).
                        .nagiScrub().pointerInput(points, window) {
                            awaitEachGesture {
                                val down = awaitFirstDown(false)
                                dragging = true
                                pick(down.position.x, size.width.toFloat(), 5.dp.toPx())
                                try {
                                    var claimed = false
                                    while (true) {
                                        val c = awaitPointerEvent().changes.singleOrNull() ?: break
                                        if (c.isConsumed || !c.pressed) break
                                        val d = c.position - down.position
                                        if (!claimed && d.getDistance() <= viewConfiguration.touchSlop) continue
                                        if (!claimed && abs(d.y) >= abs(d.x)) break
                                        claimed = true
                                        c.consume()
                                        pick(c.position.x, size.width.toFloat(), 5.dp.toPx())
                                    }
                                } finally {
                                    dragging = false
                                    rest()
                                }
                            }
                        }
                        .semantics {
                            contentDescription = "Telusuri bacaan ${sensor.label}"
                            stateDescription = sample?.value?.let { formatValue(sensor, it) }.orEmpty()
                            progressBarRangeInfo = ProgressBarRangeInfo(picked.toFloat(), 0f..points.lastIndex.toFloat(), (points.size - 2).coerceAtLeast(0))
                            setProgress { target ->
                                if (!target.isFinite()) return@setProgress false
                                val next = target.roundToInt().coerceIn(points.indices)
                                if (next == picked) false else { haptics.tick(); picked = next; true }
                            }
                        }
                    if (sensor == Sensor.Ph) SensorTrace(segments, window, sensor, ref, 170.dp, plot, picked = sample)
                    else SensorFormPlot(sensor, segments, window, ref, 170.dp, plot, state.selectedUnit?.id.orEmpty(),
                        sample, finger, dragging)
                    AxisLabels(axisFor(window, state.historyRange, !state.demo))
                }
            }
            if (ref != null && window != null && points.isNotEmpty()) {
                val split = remember(state.history, sensor, window) { zoneSplit(state.history, sensor, ref, window) }
                if (split.total > 0) Column(Modifier.padding(top = 10.dp).clip(RoundedCornerShape(20.dp)).background(p.cell).padding(16.dp)) {
                    Text("Waktu ${state.historyRange.label}", style = T.headline, color = p.ink, modifier = Modifier.padding(bottom = 12.dp))
                    ZoneDonut(zoneSlices(sensor, split))
                }
            }
            val band = bandOf(sensor, ref)
            if (points.isNotEmpty()) Text(when {
                band == null -> "Spesies ini belum punya rentang acuan. Geser grafik untuk membaca waktu dan nilai sensor."
                sensor == Sensor.Moisture -> "Garis putus-putus menandai rentang acuan ${formatValue(sensor, band.start)}–${formatValue(sensor, band.endInclusive)}%. Celah berarti alat tidak mengirim."
                sensor == Sensor.Temperature -> "Area hijau muda berada di bawah batas panas ${formatValue(sensor, band.endInclusive)} °C. Celah berarti alat tidak mengirim."
                else -> "Area hijau muda adalah rentang acuan ${formatValue(sensor, band.start)}–${formatValue(sensor, band.endInclusive)}. Celah berarti alat tidak mengirim."
            }, style = T.footnote, color = p.secondary, modifier = Modifier.padding(top = 10.dp, start = 4.dp, end = 4.dp))
            if (state.historyHasMore) PlainButton("Muat bacaan lebih lama", model::loadOlderHistory, Modifier.padding(top = 4.dp), enabled = !state.busy)
        }
    }
}

/**
 * Aktivitas: which plant, one range control, three small charts and the journal by day. Exports and the week-to-week
 * comparison stay as rows at the end.
 */
@Composable
internal fun ActivityScreen(state: AppState, model: AgroViewModel) {
    val p = palette
    val context = LocalContext.current
    val unit = state.selectedUnit ?: state.units.firstOrNull()
    var journaling by rememberSaveable { mutableStateOf(false) }
    var practice by rememberSaveable { mutableStateOf(false) }
    var chart by rememberSaveable { mutableStateOf<Sensor?>(null) }
    var filter by rememberSaveable { mutableStateOf<Sensor?>(null) }
    var focus by rememberSaveable { mutableStateOf(Sensor.Moisture) }
    var sharedMoment by remember(unit?.id, state.historyRange, state.history, filter) { mutableStateOf<Instant?>(null) }
    val appeared = remember { mutableSetOf<Sensor>() }
    val yearShown = remember { mutableStateOf(false) }
    val flowerShown = remember { mutableStateOf(false) }
    var raised by rememberSaveable { mutableStateOf(true) }
    var filterOpen by remember { mutableStateOf(false) }
    val saveCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? -> model.finishCsvDocument(uri) }
    LaunchedEffect(unit?.id) { if (state.selectedUnit == null && unit != null) model.selectUnit(unit) }
    LaunchedEffect(unit?.id, state.demo, state.email) {
        if (!state.demo && state.email.isNotBlank() && unit != null && (!state.careLoaded || state.careUnitId != unit.id)) model.loadCareJournal(unit.id)
    }
    val now = rememberNow()
    val local = now.atZone(ZoneId.systemDefault())
    val recap = remember(state.careJournal, state.demo, state.units, local.toLocalDate(), local.zone) {
        monthRecap(shownJournal(state, now), local.toLocalDate(), local.zone)
    }
    val h = unit?.let { health(state, it, now) }
    val species = unit?.let { u -> state.garden?.plants?.firstOrNull { it.unitId == u.id && it.endedOn == null }?.let { SpeciesCatalog.byCode(it.species) } ?: SpeciesCatalog.ofCrop(u.crop) }
    val carePlant = unit?.let { u -> state.carePlants.firstOrNull { it.unitId == u.id } }
    val ref = liveReferenceFor(species, carePlant, state.demo) ?: species?.takeIf { it.curated }?.let { referenceFor(it.speciesId) }
    val week = { val to = Instant.now(); HistoryWindow(to.minus(7, ChronoUnit.DAYS), to) }

    TitledScreen("Aktivitas", accessory = if (state.demo) ({ PracticeCapsule({ practice = true }) }) else null, actions = {
        if (unit != null) BarButton(PhosphorPaths.PlusBold, "Catat perawatan", { journaling = true }, enabled = !state.busy)
        RefreshAction(state, model)
    }) {
        notices(state)
        if (unit == null || h == null) {
            item { EmptyState("Belum ada pot aktif", "Hubungkan pot untuk melihat catatan dan bacaan.", "Lihat pot") { model.navigate(Screen.Products) } }
            return@TitledScreen
        }
        item(key = "filters") {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).clip(RoundedCornerShape(18.dp)).background(p.cell).padding(6.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f)) { PlantPicker(state, unit) { model.selectUnit(it) } }
                    TanePopup("Filter sensor", filterOpen, { filterOpen = false }, end = true, trigger = {
                        Box(Modifier.semantics { stateDescription = filter?.label ?: "Semua sensor" }) {
                            BarButton(PhosphorPaths.SlidersHorizontal, "Filter sensor", { filterOpen = true })
                            if (filter != null) Box(Modifier.align(Alignment.TopEnd).padding(6.dp).size(8.dp).background(p.tint, CircleShape))
                        }
                    }) { progress ->
                        val options = listOf(null) + Sensor.entries
                        TaneChoices(options, options.indexOf(filter), { it?.label ?: "Semua sensor" }, { option ->
                            if (filterOpen) {
                                filter = option
                                if (option != null) focus = option
                                filterOpen = false
                            }
                        }, progress = progress)
                    }
                }
                Segmented(HistoryRange.entries.map { it.label }, state.historyRange.ordinal, { model.selectHistoryRange(HistoryRange.entries[it]) })
            }
        }
        val window = chartWindow(state)
        if (!state.historyLoaded || window == null) item(key = "loading") {
            if (state.busy) Footnote("Memuat bacaan ${state.historyRange.label}…")
            else EmptyState("Riwayat belum tersedia", "Periksa koneksi alat dan HP.", "Muat riwayat sensor", image = R.drawable.art_galat) { model.loadHistory() }
        } else {
            val week = state.historyRange == HistoryRange.Week
            item(key = "summary") {
                val splits = remember(state.history, window, ref) {
                    Sensor.entries.map { s -> s to ref?.takeIf { bandOf(s, it) != null }?.let { zoneSplit(state.history, s, it, window) } }
                }
                SummaryCard(model, unit.id, splits, focus, { focus = it }, h, week, state.history, window, ref, flowerShown) { potFacts(state, unit, now) }
            }
            // A week has a rhythm: hours by days, flat to read or raised into a city, for the sensor chosen above.
            if (week) item(key = "rhythm-${focus.key}") {
                val rows = remember(state.history, focus, window) { dayRows(state.history, focus, window, 24) }
                ChartPanel("Ritme tujuh hari", Modifier.nagiInterest("chart-rhythm-${focus.key}"), subtitle = focus.label,
                    trailing = { Segmented(listOf("Datar", "Timbul"), if (raised) 1 else 0, { raised = it == 1 }, if (largeText()) Modifier.fillMaxWidth() else Modifier.width(148.dp)) }) {
                    RhythmCity(rows, focus, ref, raised, Modifier.padding(top = 6.dp))
                }
            }
        }
        if (recap != null) item(key = "recap") {
            val month = recap.month.month.getDisplayName(java.time.format.TextStyle.FULL, ID)
            Cell("Rekap $month", Modifier.padding(horizontal = 16.dp, vertical = 8.dp).zoom("recap")
                .clip(RoundedCornerShape(24.dp)).background(p.soft), onClick = {
                    UiSounds.play(context, UiSounds.Cue.Open)
                    model.navigate(Screen.Recap)
                }, leading = {
                    val badge = streakBadge(recap.longestStreak)
                    Image(painterResource(badgeArt(badge)), null, Modifier.size(48.dp), alpha = if (badge == null) .4f else 1f)
                })
        }
        // 31g · same year of watering as the web dashboard, flat (the raised view stays a laptop treat).
        item(key = "year") {
            val potCare = remember(state.careJournal, unit.id) { state.careJournal.filter { it.unitId == unit.id } }
            YearCareCard(potCare, if (state.demo) unit.id else null, yearShown)
        }
        if (state.historyLoaded && window != null) Sensor.entries.filter { filter == null || it == filter }.forEach { s ->
            item(key = "chart-${s.key}") {
                val segments = remember(state.history, s, window) { plottedReadings(state.history, s, window) }
                ChartCard(unit.id, appeared, s, segments, window, h, ref, axisFor(window, state.historyRange, !state.demo), chartEmptyText(state, s),
                    state.historyRange == HistoryRange.Week, sharedMoment, { if (s != Sensor.Ph) sharedMoment = it }) { chart = s }
            }
        }

        val entries = state.careJournal.filter { it.unitId == unit.id }.sortedByDescending { it.observedAt }
        item(key = "journal-title") { SectionTitle("Jurnal") }
        if (entries.isEmpty()) item(key = "journal-empty") {
            when {
                state.careLoaded || state.demo -> EmptyState("Jurnal masih kosong", "Catat siraman atau perawatan pertama.", "Buat catatan", water = true) { journaling = true }
                state.busy -> Footnote("Memuat catatan perawatan…")
                else -> EmptyState("Jurnal belum dimuat", "Periksa koneksi lalu coba lagi.", "Coba lagi", image = R.drawable.art_galat) { model.loadCareJournal(unit.id) }
            }
        } else entries.groupBy { it.observedAt.atZone(ZoneId.systemDefault()).toLocalDate() }.forEach { (day, rows) ->
            item(key = "jday-$day") {
                Text(dayLabel(day), Modifier.padding(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 6.dp), style = T.subhead.copy(fontWeight = FontWeight.SemiBold), color = p.secondary)
                Group(inset = 62.dp, modifier = Modifier.padding(bottom = 10.dp)) { rows.forEach { JournalRow(it) } }
            }
        }
        if (state.careNext != null) item(key = "older-care") { PlainButton("Muat catatan lebih lama", model::loadOlderCareJournal, Modifier.padding(horizontal = 8.dp), enabled = !state.busy) }

        if (!state.demo) item(key = "data") {
            SectionTitle("Data")
            Group(inset = 60.dp) {
                Cell("Bandingkan 7 hari", subtitle = "Rata-rata minggu ini terhadap minggu lalu", glyph = PhosphorPaths.ChartLine, glyphColor = p.secondary, enabled = !state.busy,
                    onClick = { val second = week(); model.compareMeasurements(unit.id, HistoryWindow(second.from.minus(7, ChronoUnit.DAYS), second.from), second) })
                Cell("Simpan CSV 7 hari", glyph = PhosphorPaths.DownloadSimple, glyphColor = p.secondary, enabled = !state.busy, onClick = {
                    model.exportMeasurementsCsv(unit.id, week()) { csv -> model.prepareCsvDocument(csv); saveCsvLauncher.launch("smart-agro-${state.plantCode(unit)}.csv") }
                })
                Cell("Bagikan CSV 7 hari", glyph = PhosphorPaths.ShareNetwork, glyphColor = p.secondary, enabled = !state.busy, onClick = {
                    model.exportMeasurementsCsv(unit.id, week()) { csv -> shareTextFile(context, "smart-agro-${state.plantCode(unit)}.csv", "text/csv", "Data sensor ${unit.name}", csv.content) }
                })
            }
            state.historyComparison?.takeIf { state.comparisonUnitId == unit.id }?.let { cmp ->
                SectionTitle("Minggu ini dan minggu lalu")
                Group(footer = "Dihitung pada ${time(cmp.snapshot)}") {
                    cmp.sensors.forEach { sc ->
                        Cell(sc.sensor.label, chevron = false,
                            subtitle = "Minggu ini ${sc.second.avg?.let { number(it) } ?: "—"} · lalu ${sc.first.avg?.let { number(it) } ?: "—"} (${sc.second.eligible}/${sc.second.total} sah)",
                            value = sc.avgDelta?.let { (if (it >= 0) "+" else "") + number(it) + (if (sc.sensor.unit == "%") "%" else " ${sc.sensor.unit}") } ?: "—")
                    }
                }
            }
        }
    }

    if (journaling && unit != null) CareJournalSheet(unit, state, model) { journaling = false }
    chart?.let { s -> ChartSheet(state, model, s, ref) { chart = null } }
    if (practice) PracticeSheet({ practice = false; model.logout() }) { practice = false }
}

private fun dayLabel(day: LocalDate): String = when (day) {
    LocalDate.now() -> "Hari ini"
    LocalDate.now().minusDays(1) -> "Kemarin"
    else -> dayMonth.format(day)
}

@Composable private fun PlantPicker(state: AppState, unit: PlantUnit, onPick: (PlantUnit) -> Unit) {
    // Large text gets a wider seat, so a name reads on two lines instead of ending in dots.
    val large = largeText()
    val seat = if (large) 124.dp else 80.dp
    val p = palette
    if (state.units.size == 1) {
        Box(Modifier.heightIn(min = 48.dp).padding(start = 18.dp), contentAlignment = Alignment.CenterStart) {
            Text(unit.name, style = T.headline, color = p.ink)
        }
        return
    }
    val still = LocalReducedMotion.current
    val haptics = rememberHaptics()
    val index = state.units.indexOfFirst { it.id == unit.id }.coerceAtLeast(0)
    val list = rememberLazyListState(index)
    val ring = androidx.compose.animation.core.animateFloatAsState(index.toFloat(),
        if (still) androidx.compose.animation.core.snap() else Motion.element(), label = "Pot aktif")
    val stepPx = with(LocalDensity.current) { seat.toPx() }
    LaunchedEffect(index, still) {
        val info = list.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.index == index }
        if (item == null || item.offset < 0 || item.offset + item.size > info.viewportEndOffset) {
            if (still) list.scrollToItem(index) else list.animateScrollBy((index - list.firstVisibleItemIndex) * stepPx - list.firstVisibleItemScrollOffset, Motion.element())
        }
    }
    // The ring is drawn over the row, so it must stay inside it: past the edge it showed through the filter button.
    LazyRow(Modifier.fillMaxWidth().clipToBounds().drawWithCache {
        val stroke = Stroke(2.dp.toPx())
        val step = seat.toPx()
        onDrawWithContent {
            drawContent()
            val x = (ring.value - list.firstVisibleItemIndex + .5f) * step - list.firstVisibleItemScrollOffset
            drawCircle(p.tint, 30.dp.toPx(), Offset(x, 32.dp.toPx()), style = stroke)
        }
    }, state = list) {
        items(state.units, key = { it.id }) { pot ->
            val active = pot.id == unit.id
            val view = PotView(state, pot)
            val render = view.render()
            Column(Modifier.width(seat).clip(RoundedCornerShape(16.dp))
                .clickable(role = Role.Tab) { if (!active) { haptics.tick(); onPick(pot) } }
                .semantics(mergeDescendants = true) { selected = active }
                .graphicsLayer { alpha = if (active) 1f else .6f }.padding(4.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.size(56.dp).clip(CircleShape).background(p.soft).clearAndSetSemantics { }) {
                    if (render != null) PlantStage(render, Modifier.fillMaxSize(), breeze = false)
                    else PlantScene(Modifier.fillMaxSize(), onion = view.species.speciesId == 2, speciesId = view.species.speciesId,
                        moisture = null, cutaway = true, day = view.today, arrival = null)
                }
                Text(pot.name, Modifier.padding(top = 6.dp), style = T.caption, color = p.ink,
                    textAlign = TextAlign.Center, maxLines = if (large) 2 else 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
        }
    }
}

internal fun splitMeasurement(text: String): Pair<String, String> {
    val start = text.indexOfFirst { it.isDigit() || it == '-' || it == '−' }
    if (start < 0) return text to ""
    val end = text.indexOfLast { it.isDigit() } + 1
    if (end <= start) return text to ""
    return text.substring(start, end) to (text.take(start) + text.drop(end)).trim()
}

internal fun <R> nearestReading(readings: List<R>, moment: Instant, window: HistoryWindow, at: (R) -> Instant): R? {
    val limit = Duration.between(window.from, window.to).dividedBy(plotSlots(window).toLong())
    return readings.minByOrNull { Duration.between(at(it), moment).abs() }
        ?.takeIf { Duration.between(at(it), moment).abs() <= limit }
}

internal fun chartTime(at: Instant?, week: Boolean) = when {
    at == null -> "—"
    week -> dayTime.format(at.atZone(ZoneId.systemDefault()))
    else -> "Pukul ${hhmm(at)}"
}

internal fun chartHeader(label: String, at: Instant?, week: Boolean) = "$label · ${chartTime(at, week)}"

@Composable private fun ChartCard(pot: String, appeared: MutableSet<Sensor>, sensor: Sensor, segments: List<List<Reading>>, window: HistoryWindow, h: Health, ref: Reference?,
                                  axis: List<Pair<Float, String>>, emptyText: String, week: Boolean, sharedMoment: Instant?, onShared: (Instant?) -> Unit, onOpen: () -> Unit) {
    val p = palette
    val haptics = rememberHaptics()
    val still = LocalReducedMotion.current
    val readings = remember(segments) { segments.flatten() }
    var picked by remember(segments) { mutableStateOf<Reading?>(null) }
    val finger = remember { mutableFloatStateOf(0f) }
    val shares = remember(segments, sensor) { if (sensor == Sensor.Ph) phShares(segments) else null }
    var step by remember(segments) { mutableStateOf<Int?>(null) }
    val reveal = remember { Animatable(if (still || sensor in appeared) 1f else 0f) }
    LaunchedEffect(readings.isNotEmpty(), still) {
        if (readings.isNotEmpty()) appeared.add(sensor)
        if (still) reveal.snapTo(1f) else if (readings.isNotEmpty()) reveal.animateTo(1f, tween(700, easing = Motion.Emphasized))
    }
    val span = Duration.between(window.from, window.to).toMillis().coerceAtLeast(1)
    val inset = with(LocalDensity.current) { 5.dp.toPx() }
    fun nearest(x: Float, width: Int): Reading? {
        val at = window.from.plusMillis(((x - inset) / (width - 2 * inset)).coerceIn(0f, 1f).let { (it * span).toLong() })
        return readings.minByOrNull { abs(Duration.between(it.at, at).toMillis()) }
    }
    val share by rememberUpdatedState(onShared)
    DisposableEffect(readings, window) {
        onDispose { if (picked != null) share(null) }
    }
    val selected = picked ?: sharedMoment?.let { nearestReading(readings, it, window) { r -> r.at } }
    val value = step?.let { 4.0 + it / 5.0 } ?: if (sharedMoment != null) selected?.value else h.value(sensor)
    val label = value?.let { valueWithUnit(sensor, it) } ?: "—"
    val word = when (sensor) {
        Sensor.Moisture -> moistureWord(value, ref).takeIf { value != null }
        Sensor.Temperature -> temperatureWord(value, ref)
        Sensor.Ph -> phWord(value, ref)
    }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).nagiInterest("chart-${sensor.key}").arrive().fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(p.cell)
        .clickable(role = Role.Button, onClickLabel = "Buka grafik", onClick = onOpen).padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 12.dp)
        .semantics(mergeDescendants = true) { }) {
        val stack = largeText()
        val timed = sharedMoment != null && step == null
        val at = selected?.at
        val bin = step
        @OptIn(ExperimentalLayoutApi::class)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Column(if (stack) Modifier.fillMaxWidth() else Modifier.weight(1f)) {
                Text(sensor.label, style = T.body.copy(fontWeight = FontWeight.Medium), color = p.ink)
                if (bin != null && shares != null) Text("${(shares[bin] * 100).roundToInt()}% waktu", style = T.subhead, color = p.secondary)
                else if (timed) RollingText(chartTime(at, week), T.subhead.copy(fontWeight = FontWeight.Medium),
                    p.secondary, Modifier.clearAndSetSemantics { })
                else word?.let { Text(it.text, style = T.subhead.copy(fontWeight = FontWeight.Medium), color = toneColor(it.tone)) }
            }
            Row(Modifier.clearAndSetSemantics {
                contentDescription = if (timed) chartHeader(label, at, week) else label
            }, verticalAlignment = Alignment.CenterVertically) {
                val (number, unit) = splitMeasurement(label)
                Row {
                    if (sensor == Sensor.Ph && unit.isNotEmpty()) Text("$unit ", Modifier.alignByBaseline(), style = T.subhead, color = p.secondary)
                    RollingText(number, T.title3, p.ink, Modifier.alignByBaseline())
                    if (sensor != Sensor.Ph && unit.isNotEmpty()) Text(if (unit == "%") unit else " $unit",
                        Modifier.alignByBaseline(), style = T.subhead, color = p.secondary)
                }
                Icon(icon(PhosphorPaths.CaretRightBold), null, Modifier.padding(start = 8.dp).size(14.dp), tint = p.tertiary)
            }
        }
        if (segments.isEmpty()) EmptyState("Belum ada grafik", emptyText, "Lihat rincian", water = true, onAction = onOpen)
        else {
            val plot = Modifier.padding(top = 12.dp).clearAndSetSemantics { }.nagiScrub().pointerInput(readings, window, sensor) {
                horizontalTouch(end = { picked = null; step = null; share(null) }) { at, _ ->
                    finger.floatValue = at.x
                    if (sensor == Sensor.Ph) {
                        val edge = 12.dp.toPx()
                        val next = ((at.x - edge) * 25 / (size.width - edge * 2)).roundToInt().coerceIn(0, 25)
                        if (next != step) { haptics.tick(); step = next }
                    } else {
                        val found = nearest(at.x, size.width)
                        if (found != picked) { haptics.tick(); picked = found; share(found?.at) }
                    }
                }
            }
            if (shares != null) PhRule(shares, requireNotNull(readings.last().value), ref, step, plot, sharedMoment != null, selected?.value) { reveal.value }
            else {
                SensorFormPlot(sensor, segments, window, ref, 72.dp, plot, pot, selected, finger, picked != null, gap = sharedMoment != null && selected == null) { reveal.value }
                AxisLabels(axis)
            }
        }
    }
}

@Composable private fun SummaryCard(model: AgroViewModel, unitId: String, splits: List<Pair<Sensor, ZoneSplit?>>, focus: Sensor, onFocus: (Sensor) -> Unit, h: Health, week: Boolean,
                                    readings: List<Reading>, window: HistoryWindow, ref: Reference?, flowerShown: MutableState<Boolean>, facts: () -> PotFacts?) {
    val p = palette
    val haptics = rememberHaptics()
    val split = splits.first { it.first == focus }.second
    val flower: @Composable () -> Unit = {
        DayFlower(readings, window, focus, ref, week, flowerShown, split?.takeIf { it.total > 0 }?.let { it.share(it.ok) })
    }
    ChartPanel(if (week) "Kondisi 7 hari" else "Kondisi 24 jam", Modifier.nagiInterest("chart-summary"), trailing = {
        TalkingMascot(model, unitId, Speaker.Ritsu, facts, Modifier.width(34.dp))
    }) {
        val legend: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                splits.forEach { (s, split) ->
                    val on = s == focus
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (on) p.fill else Color.Transparent)
                        .clickable(role = Role.Tab, onClickLabel = "Pilih ${s.label}") { if (!on) { haptics.tick(); onFocus(s) } }.padding(horizontal = 10.dp, vertical = 7.dp)
                        .semantics(mergeDescendants = true) { selected = on },
                        verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(9.dp).clip(CircleShape).background(sensorColor(s)))
                        Column(Modifier.weight(1f).padding(start = 10.dp)) {
                            Text(s.label, style = T.subhead.copy(fontWeight = FontWeight.Medium), color = p.ink)
                            Text(when {
                                split == null -> "Belum ada acuan"
                                split.total == 0L -> "Belum ada bacaan"
                                else -> "${(split.share(split.ok) * 100).roundToInt()}% waktu pas"
                            }, style = T.footnote, color = p.secondary)
                        }
                        Text(h.value(s)?.let { valueWithUnit(s, it) } ?: "—", style = T.subhead.copy(fontWeight = FontWeight.SemiBold), color = p.ink)
                    }
                }
            }
        }
        BoxWithConstraints(Modifier.fillMaxWidth().padding(top = 12.dp)) {
            // Keep sensor names, percentages and the value together on compact phones.
            if (largeText() || maxWidth < 436.dp * LocalDensity.current.fontScale) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    flower()
                    Spacer(Modifier.height(12.dp))
                    legend()
                }
            } else Row(verticalAlignment = Alignment.CenterVertically) {
                flower()
                Spacer(Modifier.width(12.dp))
                Box(Modifier.weight(1f)) { legend() }
            }
        }
    }
}

/** A journal note; [withDay] adds the day ("Kemarin, 18.00") where rows from several days share one list. */
/** A check is stored with its state as a key ("[sehat] daun segar"); the owner reads "Sehat · daun segar". */
internal fun inspectionText(notes: String): String {
    val state = InspectionState.fromJournalNotes(notes) ?: return notes
    val rest = notes.trim().removePrefix("[").drop(state.key.length).removePrefix("]").removePrefix(":").trim()
    return if (rest.isEmpty()) state.label else "${state.label} · $rest"
}

@Composable internal fun JournalRow(entry: CareEntry, withDay: Boolean = false) {
    val p = palette
    val label = CARE_KINDS.find { it.first == entry.kind }?.second ?: entry.kind
    val (path, color) = when (entry.kind) {
        "watering" -> PhosphorPaths.Drop to p.water
        "fertilizing" -> PhosphorPaths.Flask to p.secondary
        "inspection" -> PhosphorPaths.Leaf to p.leaf
        else -> PhosphorPaths.Notebook to p.secondary
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 11.dp).semantics(mergeDescendants = true) { },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(color.copy(alpha = .14f)), contentAlignment = Alignment.Center) {
            Icon(icon(path), null, Modifier.size(17.dp), tint = color)
        }
        Column(Modifier.weight(1f)) {
            Text(label + (entry.amountMl?.let { " ${it.toInt()} mL" } ?: ""), style = T.body, color = p.ink)
            if (entry.notes.isNotBlank()) Text(if (entry.kind == "inspection") inspectionText(entry.notes) else entry.notes, style = T.subhead, color = p.secondary, modifier = Modifier.padding(top = 2.dp))
        }
        Text(if (withDay) "${dayLabel(entry.observedAt.atZone(ZoneId.systemDefault()).toLocalDate())}, ${hhmm(entry.observedAt)}" else hhmm(entry.observedAt),
            style = T.subhead, color = p.secondary)
    }
}

private val fertilizers = listOf("Kompos", "NPK", "Pupuk cair")
private val inspectionLabels = listOf("Sehat", "Biasa", "Bermasalah")

internal fun fertilizerNote(note: String, inserted: String?, next: String): String {
    val body = if (inserted == null) note else note.removePrefix("$inserted ")
    return if (inserted == next) body else "$next $body"
}

internal fun inspectionNote(note: String, picked: InspectionState?): String {
    if (picked == null || InspectionState.entries.any { note.trimStart().startsWith("[${it.key}]", ignoreCase = true) }) return note
    return "[${picked.key}] $note"
}

@Composable
private fun CareJournalSheet(unit: PlantUnit, state: AppState, model: AgroViewModel, dismiss: () -> Unit) {
    val p = palette
    val still = LocalReducedMotion.current
    val haptics = rememberHaptics()
    var kindIdx by rememberSaveable { mutableIntStateOf(0) }
    var amountRaw by rememberSaveable { mutableStateOf("150") }
    var lastAmount by rememberSaveable { mutableDoubleStateOf(150.0) }
    var exact by rememberSaveable { mutableStateOf(false) }
    var notes by rememberSaveable { mutableStateOf("") }
    var chip by rememberSaveable { mutableStateOf<String?>(null) }
    var inspection by rememberSaveable { mutableStateOf<InspectionState?>(null) }
    var sinking by remember { mutableStateOf(false) }
    val kind = CARE_KINDS[kindIdx].first
    val amount = if (kind == "watering") waterAmount(amountRaw) else null
    val saved = if (kind == "inspection") inspectionNote(notes, inspection) else notes
    val valid = !state.busy && !sinking && saved.length <= 500 && when (kind) {
        "watering" -> amount != null
        "note" -> notes.trim().isNotEmpty()
        else -> true
    }
    val scope = rememberCoroutineScope()
    val keyboard = WindowInsets.ime.getBottom(LocalDensity.current)
    val fields = remember { BringIntoViewRequester() }
    var editing by remember { mutableStateOf(false) }
    LaunchedEffect(keyboard, editing) {
        if (editing && keyboard > 0) {
            withFrameNanos { }
            fields.bringIntoView()
        }
    }
    AgroSheet("Catat untuk ${unit.name}", dismiss, expanded = true) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Segmented(CARE_KINDS.map { it.second }, kindIdx, {
                if (!sinking) {
                    // The fertiliser's name belongs to that kind only; what the owner typed stays.
                    chip?.let { name -> if (CARE_KINDS[it].first != "fertilizing") { notes = notes.removePrefix("$name "); chip = null } }
                    kindIdx = it
                }
            })
        }
        Spacer(Modifier.height(12.dp))
        val color = androidx.compose.animation.animateColorAsState(
            if (kind == "watering") waterColor(lastAmount, p) else p.tint, Motion.fade(150), label = "Warna air")
        if (kind == "watering" && !exact) {
            WaterRuler(lastAmount, color, !state.busy, { exact = true }) {
                lastAmount = it.toDouble()
                amountRaw = it.toString()
            }
        } else if (kind != "watering") {
            PourPot(PotView(state, unit).render(), lastAmount, sinking, kind,
                largeText() || keyboard > 0, inspection, { inspection = it }) {}
        }
        if (kind == "fertilizing" || kind == "inspection") {
            val feeding = kind == "fertilizing"
            val labels = if (feeding) fertilizers else inspectionLabels
            val active = if (feeding) fertilizers.indexOf(chip) else inspection?.ordinal ?: -1
            if (!feeding) Text(labels.getOrNull(active) ?: "Bagaimana tanamannya?", Modifier.fillMaxWidth(), style = T.title3,
                textAlign = TextAlign.Center, color = p.ink)
            FlowRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(4.dp)) {
                labels.forEachIndexed { i, label ->
                    val next = if (feeding) fertilizerNote(notes, chip, label) else inspectionNote(notes, InspectionState.entries[i])
                    val on = active == i
                    Text(label, Modifier.clip(RoundedCornerShape(16.dp)).background(if (on) p.tint else p.cell)
                        .clickable(enabled = !state.busy && !sinking && (!feeding || next.length <= 500), role = if (feeding) Role.Checkbox else Role.RadioButton) {
                            if (feeding) {
                                haptics.tick()
                                notes = next
                                chip = if (on) null else label
                            } else if (!on) {
                                haptics.tick()
                                inspection = InspectionState.entries[i]
                            }
                        }.semantics { selected = on }.heightIn(min = 48.dp).wrapContentHeight().padding(horizontal = 10.dp),
                        style = T.subhead, color = if (on) p.onTint else p.ink)
                }
            }
        }
        Column(Modifier.fillMaxWidth().imePadding().bringIntoViewRequester(fields).onFocusChanged { editing = it.hasFocus }.focusGroup()) {
            Group {
                if (kind == "watering" && exact) {
                    FieldRow("Takaran (mL)", amountRaw, {
                        amountRaw = it.take(10)
                        waterAmount(amountRaw)?.let { v -> lastAmount = v }
                    }, "150", keyboard = KeyboardType.Decimal, enabled = !state.busy,
                        error = if (amount == null) "Isi lebih dari 0 hingga 100.000 mL." else null,
                        onIme = { if (amount == null) haptics.reject() else exact = false })
                    PlainButton("Gunakan penggaris", { if (amount == null) haptics.reject() else exact = false })
                }
                FieldRow(
                    if (kind == "note") "Catatan" else "Catatan opsional",
                    notes,
                    {
                        val proposed = it.take(500)
                        val withKey = if (kind == "inspection") inspectionNote(proposed, inspection) else proposed
                        if (withKey.length <= 500 || proposed.length < notes.length) notes = proposed
                        if (chip != null && !notes.startsWith("$chip ")) chip = null
                    },
                    if (kind == "inspection") "Misal daun segar" else "Keterangan singkat",
                    ime = ImeAction.Done, singleLine = false, enabled = !state.busy && !sinking,
                )
            }
            if (saved.length > 500) Footnote("Persingkat catatan hingga 500 karakter termasuk kondisi tanaman.")
            PrimaryButton(
                if (state.busy) "Menyimpan…" else "Simpan catatan",
                {
                    val sink = kind == "fertilizing" && !still
                    val finish = if (sink) scope.launch { sinking = true; delay(420) } else null
                    model.recordCare(unit.id, kind, Instant.now(), amount, saved) {
                        if (finish == null) dismiss() else scope.launch { finish.join(); dismiss() }
                    }
                    if (finish != null) scope.launch { finish.join(); sinking = false }
                },
                Modifier.padding(16.dp).fillMaxWidth(),
                enabled = valid,
                busy = state.busy,
                accent = color,
            )
        }
    }
}
