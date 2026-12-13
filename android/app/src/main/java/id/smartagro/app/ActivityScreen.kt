package id.smartagro.app

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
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
    val inks = remember(slots, sensor, ref, p) { Array(count) { i -> slots.mean[i].let { if (it.isNaN()) p.tint else zoneInk(sensor, it, ref, p) } } }
    val columns = remember(inks, p) {
        // Keep the sensor's zone colour legible from top to bottom.
        inks.map { ink -> Brush.verticalGradient(listOf(
            androidx.compose.ui.graphics.lerp(ink, p.water, .16f), ink,
            androidx.compose.ui.graphics.lerp(ink, p.soilDry, .18f))) }
    }
    Canvas(modifier.fillMaxWidth().height(height)) {
        val inset = 5.dp.toPx()
        val pitch = (size.width - 2 * inset) / count
        val w = (pitch * .6f).coerceAtMost(6.dp.toPx())
        fun y(v: Double) = size.height - inset - tapeFraction(v, scaleOf(sensor)) * (size.height - 2 * inset)
        bandOf(sensor, ref)?.let { band ->
            drawRoundRect(p.band, Offset(0f, y(band.endInclusive)), Size(size.width, y(band.start) - y(band.endInclusive)), CornerRadius(4.dp.toPx()))
        }
        val r = reveal()
        for (i in 0 until count) {
            val mean = slots.mean[i]
            if (mean.isNaN()) continue
            val f = ((r * (count + 10f) - i) / 10f).coerceIn(0f, 1f)
            if (f <= 0f) continue
            val ym = y(mean)
            val top = ym + (y(slots.high[i]) - ym) * f
            val bottom = ym + (y(slots.low[i]) - ym) * f
            drawRoundRect(columns[i], Offset(inset + (i + .5f) * pitch - w / 2, top - w / 2), Size(w, bottom - top + w), CornerRadius(w / 2), alpha = f)
        }
        picked?.let { reading ->
            val i = slotIndex(reading.at, window, count)
            val dot = Offset(inset + (i + .5f) * pitch, y(requireNotNull(reading.value)))
            drawLine(p.secondary.copy(alpha = .4f), Offset(dot.x, 0f), Offset(dot.x, size.height))
            drawCircle(p.cell, 4.dp.toPx(), dot)
            drawCircle(zoneInk(sensor, requireNotNull(reading.value), ref, p), 4.dp.toPx(), dot, style = Stroke(2.dp.toPx()))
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
    fun pick(x: Float, width: Float, inset: Float) {
        if (window == null || points.isEmpty()) return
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
                if (window == null || points.isEmpty()) Text(chartEmptyText(state, sensor), style = T.subhead, color = p.secondary)
                else {
                    SensorTrace(segments, window, sensor, ref, 170.dp, Modifier
                        // A press reads at once; when it turns into a horizontal drag the drag takes over, and the dot only
                        // goes back when the finger lifts (or the sheet's scroll takes the gesture).
                        .pointerInput(points, window) {
                            detectTapGestures(onPress = {
                                pick(it.x, size.width.toFloat(), 5.dp.toPx())
                                val released = tryAwaitRelease()
                                if (released || !dragging) rest()
                            })
                        }
                        .pointerInput(points, window) {
                            detectHorizontalDragGestures(
                                onDragStart = { dragging = true; pick(it.x, size.width.toFloat(), 5.dp.toPx()) },
                                onDragEnd = { dragging = false; rest() },
                                onDragCancel = { dragging = false; rest() },
                            ) { c, _ -> c.consume(); pick(c.position.x, size.width.toFloat(), 5.dp.toPx()) }
                        }
                        .semantics {
                            contentDescription = "Telusuri bacaan ${sensor.label}"
                            stateDescription = sample?.value?.let { formatValue(sensor, it) }.orEmpty()
                            progressBarRangeInfo = ProgressBarRangeInfo(picked.toFloat(), 0f..points.lastIndex.toFloat(), (points.size - 2).coerceAtLeast(0))
                            setProgress { target -> picked = target.roundToInt().coerceIn(points.indices); true }
                        }, picked = sample)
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
    var raised by rememberSaveable { mutableStateOf(true) }
    var filterOpen by remember { mutableStateOf(false) }
    val saveCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? -> model.finishCsvDocument(uri) }
    LaunchedEffect(unit?.id) { if (state.selectedUnit == null && unit != null) model.selectUnit(unit) }
    LaunchedEffect(unit?.id, state.demo, state.email) {
        if (!state.demo && state.email.isNotBlank() && unit != null && (!state.careLoaded || state.careUnitId != unit.id)) model.loadCareJournal(unit.id)
    }
    val now = rememberNow()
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
            item { Footnote("Belum ada tanaman dengan perangkat aktif. Tambahkan atau pilih dari tab Tanaman.") }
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
            if (state.busy || state.message == null) Footnote("Memuat bacaan ${state.historyRange.label}…")
            PlainButton("Muat riwayat sensor", model::loadHistory, Modifier.padding(horizontal = 8.dp), enabled = !state.busy)
        } else {
            val week = state.historyRange == HistoryRange.Week
            item(key = "summary") {
                val splits = remember(state.history, window, ref) {
                    Sensor.entries.map { s -> s to ref?.takeIf { bandOf(s, it) != null }?.let { zoneSplit(state.history, s, it, window) } }
                }
                SummaryCard(model, unit.id, splits, focus, { focus = it }, h, week) { potFacts(state, unit, now) }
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
        // 31g · same year of watering as the web dashboard, flat (the raised view stays a laptop treat).
        item(key = "year") {
            val potCare = remember(state.careJournal, unit.id) { state.careJournal.filter { it.unitId == unit.id } }
            YearCareCard(potCare, if (state.demo) unit.id else null)
        }
        if (state.historyLoaded && window != null) Sensor.entries.filter { filter == null || it == filter }.forEach { s ->
            item(key = "chart-${s.key}") {
                val segments = remember(state.history, s, window) { plottedReadings(state.history, s, window) }
                ChartCard(s, segments, window, h, ref, axisFor(window, state.historyRange, !state.demo), chartEmptyText(state, s),
                    state.historyRange == HistoryRange.Week) { chart = s }
            }
        }

        val entries = state.careJournal.filter { it.unitId == unit.id }.sortedByDescending { it.observedAt }
        item(key = "journal-title") { SectionTitle("Jurnal") }
        if (entries.isEmpty()) item(key = "journal-empty") {
            when {
                // Ritsu keeps the data (spec: Aktivitas is Ritsu's home) and waits by the empty journal.
                state.careLoaded || state.demo -> Row(Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    Ritsu(Modifier.width(38.dp), interactive = true)
                    Text("Belum ada catatan perawatan. Ketuk + untuk mencatat siram, pupuk, atau pemeriksaan.", style = T.footnote, color = palette.secondary)
                }
                state.busy -> Footnote("Memuat catatan perawatan…")
                else -> PlainButton("Muat catatan perawatan", { model.loadCareJournal(unit.id) }, Modifier.padding(horizontal = 8.dp))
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

/** The plant this tab shows, as a pull-down button under the title (HIG pull-down: a menu of choices that sets context). */
@Composable private fun PlantPicker(state: AppState, unit: PlantUnit, onPick: (PlantUnit) -> Unit) {
    val p = palette
    var open by remember { mutableStateOf(false) }
    val many = state.units.size > 1
    val still = LocalReducedMotion.current
    val tilt = androidx.compose.animation.core.animateFloatAsState(if (open) -90f else 90f,
        if (still) androidx.compose.animation.core.snap() else Motion.element(), label = "Pemilih pot")
    Box(Modifier.padding(start = 6.dp)) {
        TanePopup("Pilih tanaman", open && many, { open = false }, trigger = {
            Row(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(16.dp))
                .background(if (open) p.soft else Color.Transparent)
                .then(if (many) Modifier.clickable(role = Role.DropdownList, onClickLabel = "Pilih tanaman") { open = true } else Modifier)
                .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(unit.name, Modifier.weight(1f, fill = false), style = T.headline, color = if (many) p.tint else p.ink)
                if (many) Icon(icon(PhosphorPaths.CaretRightBold), null,
                    Modifier.size(14.dp).graphicsLayer { rotationZ = tilt.value }, tint = p.tint)
            }
        }) { progress ->
            TaneChoices(state.units, state.units.indexOfFirst { it.id == unit.id }, { it.name }, { pot ->
                if (open) {
                    open = false
                    if (pot.id != unit.id) onPick(pot)
                }
            }, { pot -> pot.crop.takeUnless { pot.name.startsWith(it, ignoreCase = true) } }, progress)
        }
    }
}

/**
 * One sensor in Aktivitas: its latest value and word, and its range capsules over the range. A tap opens the full chart; sliding a
 * finger along the capsules reads the value at that time in the header (with a light tick per reading) until it lifts.
 */
@Composable private fun ChartCard(sensor: Sensor, segments: List<List<Reading>>, window: HistoryWindow, h: Health, ref: Reference?,
                                  axis: List<Pair<Float, String>>, emptyText: String, week: Boolean, onOpen: () -> Unit) {
    val p = palette
    val haptics = rememberHaptics()
    val still = LocalReducedMotion.current
    val readings = remember(segments) { segments.flatten() }
    var picked by remember(segments) { mutableStateOf<Reading?>(null) }
    val reveal = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(readings.isNotEmpty()) { if (readings.isNotEmpty()) reveal.animateTo(1f, tween(700, easing = Motion.Emphasized)) }
    val span = Duration.between(window.from, window.to).toMillis().coerceAtLeast(1)
    val inset = with(LocalDensity.current) { 5.dp.toPx() }
    fun nearest(x: Float, width: Int): Reading? {
        val at = window.from.plusMillis(((x - inset) / (width - 2 * inset)).coerceIn(0f, 1f).let { (it * span).toLong() })
        return readings.minByOrNull { abs(Duration.between(it.at, at).toMillis()) }
    }
    val value = picked?.value ?: h.value(sensor)
    val word = when (sensor) {
        Sensor.Moisture -> moistureWord(value, ref).takeIf { value != null }
        Sensor.Temperature -> temperatureWord(value, ref)
        Sensor.Ph -> phWord(value, ref)
    }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp).nagiInterest("chart-${sensor.key}").arrive().fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(p.cell)
        .clickable(role = Role.Button, onClickLabel = "Buka grafik", onClick = onOpen).padding(start = 16.dp, end = 16.dp, top = 14.dp, bottom = 12.dp)
        .semantics(mergeDescendants = true) { }) {
        Row(verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(sensor.label, style = T.body.copy(fontWeight = FontWeight.Medium), color = p.ink)
                val at = picked?.at
                if (at != null) Text(if (week) dayTime.format(at.atZone(ZoneId.systemDefault())) else "Pukul ${hhmm(at)}",
                    style = T.subhead.copy(fontWeight = FontWeight.Medium), color = p.secondary)
                else word?.let { Text(it.text, style = T.subhead.copy(fontWeight = FontWeight.Medium), color = toneColor(it.tone)) }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                RollingText(value?.let { formatValue(sensor, it) } ?: "—", T.title3, p.ink)
                Icon(icon(PhosphorPaths.CaretRightBold), null, Modifier.padding(start = 8.dp).size(14.dp), tint = p.tertiary)
            }
        }
        if (segments.isEmpty()) Text(emptyText, style = T.footnote, color = p.secondary, modifier = Modifier.padding(top = 10.dp))
        else {
            SensorTrace(segments, window, sensor, ref, 64.dp, Modifier.padding(top = 12.dp).clearAndSetSemantics { }
                .pointerInput(readings, window) {
                    // Horizontal slides only: a tap still opens the chart and a vertical swipe still scrolls the list.
                    detectHorizontalDragGestures(
                        onDragStart = { picked = nearest(it.x, size.width); haptics.tick() },
                        onDragEnd = { picked = null }, onDragCancel = { picked = null },
                    ) { change, _ ->
                        change.consume()
                        val found = nearest(change.position.x, size.width)
                        if (found != picked) { haptics.tick(); picked = found }
                    }
                }, picked = picked, reveal = { reveal.value })
            AxisLabels(axis)
        }
    }
}

/**
 * The range at a glance: one ring per sensor (the time it spent within its reference), each sensor's share and latest
 * value beside it. A tap on a ring or a row chooses the sensor the charts below show. Ritsu, who keeps the data, sits in
 * the corner: a tap and he says what the numbers mean, two taps and he answers questions.
 */
@Composable private fun SummaryCard(model: AgroViewModel, unitId: String, splits: List<Pair<Sensor, ZoneSplit?>>, focus: Sensor, onFocus: (Sensor) -> Unit, h: Health, week: Boolean,
                                    facts: () -> PotFacts?) {
    val p = palette
    val rings = splits.map { (s, split) -> RingData(s, split?.takeIf { it.total > 0 }?.let { it.share(it.ok) }) }
    val chosen = splits.indexOfFirst { it.first == focus }.coerceAtLeast(0)
    ChartPanel(if (week) "Kondisi 7 hari" else "Kondisi 24 jam", Modifier.nagiInterest("chart-summary"), trailing = {
        TalkingMascot(model, unitId, Speaker.Ritsu, facts, Modifier.width(34.dp))
    }) {
        val legend: @Composable () -> Unit = {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                splits.forEach { (s, split) ->
                    val on = s == focus
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(if (on) p.fill else Color.Transparent)
                        .clickable(role = Role.Tab, onClickLabel = "Pilih ${s.label}") { onFocus(s) }.padding(horizontal = 10.dp, vertical = 7.dp)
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
            if (largeText() || maxWidth < 352.dp * LocalDensity.current.fontScale) {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    ZoneRings(rings, chosen, { onFocus(splits[it].first) }, Modifier.size(148.dp))
                    Spacer(Modifier.height(12.dp))
                    legend()
                }
            } else Row(verticalAlignment = Alignment.CenterVertically) {
                ZoneRings(rings, chosen, { onFocus(splits[it].first) }, Modifier.size(136.dp))
                Spacer(Modifier.width(12.dp))
                Box(Modifier.weight(1f)) { legend() }
            }
        }
    }
}

/** A journal note; [withDay] adds the day ("Kemarin, 18.00") where rows from several days share one list. */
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
            if (entry.notes.isNotBlank()) Text(entry.notes, style = T.subhead, color = p.secondary, modifier = Modifier.padding(top = 2.dp))
        }
        Text(if (withDay) "${dayLabel(entry.observedAt.atZone(ZoneId.systemDefault()).toLocalDate())}, ${hhmm(entry.observedAt)}" else hhmm(entry.observedAt),
            style = T.subhead, color = p.secondary)
    }
}

@Composable
private fun CareJournalSheet(unit: PlantUnit, state: AppState, model: AgroViewModel, dismiss: () -> Unit) {
    var kindIdx by rememberSaveable { mutableIntStateOf(0) }
    var amountRaw by rememberSaveable { mutableStateOf("150") }
    var notes by rememberSaveable { mutableStateOf("") }
    val kind = CARE_KINDS[kindIdx].first
    val amount = if (kind == "watering") amountRaw.replace(',', '.').toDoubleOrNull() else null
    val valid = !state.busy && when (kind) {
        "watering" -> amount != null && amount > 0.0 && amount <= 100000.0
        "note" -> notes.trim().isNotEmpty()
        else -> true
    }
    AgroSheet("Catat untuk ${unit.name}", dismiss) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            Segmented(CARE_KINDS.map { it.second }, kindIdx, { kindIdx = it })
        }
        Spacer(Modifier.height(12.dp))
        Group {
            if (kind == "watering") {
                FieldRow("Takaran (mL)", amountRaw, { amountRaw = it.take(10) }, "150", keyboard = KeyboardType.Decimal, enabled = !state.busy)
            }
            FieldRow(
                if (kind == "note") "Catatan" else "Catatan opsional",
                notes,
                { notes = it.take(500) },
                if (kind == "inspection") "Misal [sehat] daun segar" else "Keterangan singkat",
                ime = ImeAction.Done,
                singleLine = false,
                enabled = !state.busy,
            )
        }
        PrimaryButton(
            if (state.busy) "Menyimpan…" else "Simpan catatan",
            { model.recordCare(unit.id, kind, Instant.now(), amount, notes, dismiss) },
            Modifier.padding(16.dp).fillMaxWidth(),
            enabled = valid,
            busy = state.busy,
        )
    }
}
