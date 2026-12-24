package id.smartagro.app

import androidx.compose.animation.core.LinearEasing
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.*
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs
import kotlin.math.roundToInt

internal val CARE_KINDS = listOf(
    "watering" to "Siram",
    "fertilizing" to "Pupuk",
    "inspection" to "Periksa",
    "note" to "Catatan",
)
internal fun careLabel(kind: String) = CARE_KINDS.find { it.first == kind }?.second ?: kind
private val ID = Locale.forLanguageTag("id-ID")
internal val dayMonth = DateTimeFormatter.ofPattern("d MMMM", ID)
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
                    if (sensor == Sensor.Ph) LitmusRow(segments, window, ref, 200.dp, plot, sample.takeIf { dragging }, finger, dragging)
                    else if (sensor == Sensor.Moisture) SoilSlab(segments, window, ref, 200.dp, plot, sample.takeIf { dragging }, finger, dragging)
                    else HeatBeads(segments, window, ref, 200.dp, plot, sample.takeIf { dragging }, finger, dragging)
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
                sensor == Sensor.Moisture -> "Pita terang bertanda pas adalah rentang acuan ${formatValue(sensor, band.start)}–${formatValue(sensor, band.endInclusive)}%. Celah berarti alat tidak mengirim."
                sensor == Sensor.Temperature -> "Makin pendek talinya, makin dekat suhu ke batas panas ${formatValue(sensor, band.endInclusive)} °C. Celah berarti alat tidak mengirim."
                else -> "Bidang bertanda pas adalah rentang acuan ${formatValue(sensor, band.start)}–${formatValue(sensor, band.endInclusive)}. Celah berarti alat tidak mengirim."
            }, style = T.footnote, color = p.secondary, modifier = Modifier.padding(top = 10.dp, start = 4.dp, end = 4.dp))
            if (state.historyHasMore) PlainButton("Muat bacaan lebih lama", model::loadOlderHistory, Modifier.padding(top = 4.dp), enabled = !state.busy)
        }
    }
}

/**
 * Aktivitas, on the same ground as the pots. Notes: what was poured this week and on which pot, then the year.
 * Graphs: the three soil readings of one pot. The pots themselves are the filter in both.
 */
@Composable
internal fun ActivityScreen(state: AppState, model: AgroViewModel) {
    val p = palette
    val context = LocalContext.current
    val now = rememberNow()
    val zone = ZoneId.systemDefault()
    val today = now.atZone(zone).toLocalDate()
    val pots = remember(state, now) { gardenPots(state, model, now) }
    val unit = state.selectedUnit ?: state.units.firstOrNull()
    val about = pots.firstOrNull { it.id == state.activityPot }
    var graphs by rememberSaveable { mutableStateOf(false) }
    var journaling by rememberSaveable { mutableStateOf(false) }
    var chart by rememberSaveable { mutableStateOf<Sensor?>(null) }
    var shown by rememberSaveable(about?.id) { mutableIntStateOf(6) }
    var day by remember(about?.id, today) { mutableStateOf<LocalDate?>(null) }
    var sensor by rememberSaveable { mutableStateOf(Sensor.Moisture) }
    val yearShown = remember { mutableStateOf(false) }
    val saveCsvLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? -> model.finishCsvDocument(uri) }
    LaunchedEffect(unit?.id) { if (state.selectedUnit == null && unit != null) model.selectUnit(unit) }
    LaunchedEffect(unit?.id, state.demo, state.email) {
        if (!state.demo && state.email.isNotBlank() && unit != null && (!state.careLoaded || state.careUnitId != unit.id)) model.loadCareJournal(unit.id)
    }
    // Practice notes are laid out from one fixed hour of the day, so they stay put while the minute changes.
    val all = remember(state.careJournal, state.demo, state.units, today, zone) {
        shownJournal(state, today.atTime(6, 40).atZone(zone).toInstant()).sortedByDescending { it.observedAt }
    }
    val notes = remember(all, about?.id) { if (about == null) all else all.filter { it.unitId == about.id } }
    val weeks = remember(notes, today, zone, state.careNext) { weeksOfWater(notes, today, zone, state.careNext == null) }
    val listed = remember(notes, day, shown, zone) {
        val dated = notes.map { it.observedAt.atZone(zone).toLocalDate() to it }
        (if (day != null) dated.filter { it.first == day } else dated.take(shown)).groupBy({ it.first }, { it.second })
    }
    val recap = remember(all, today, zone) { monthRecap(all, today, zone) }
    val byId = pots.associateBy { it.id }
    val noteUnit = state.units.find { it.id == about?.unitId } ?: unit.takeIf { about == null }
    // The slab pictures are read ahead, so opening Grafik does not wait for them.
    LaunchedEffect(Unit) { withContext(Dispatchers.IO) { soilPictures(context.resources) } }
    val lastWeek = { val to = Instant.now(); HistoryWindow(to.minus(7, ChronoUnit.DAYS), to) }

    val visit = LocalVisit.current
    TitledScreen("Aktivitas", heading = if (unit != null) ({
        GlassTitles(listOf("Catatan", "Grafik"), if (graphs) 1 else 0, { if (graphs != (it == 1)) { visit?.turn(); graphs = it == 1 } }, Modifier.offset(x = (-8).dp))
    }) else null, accessory = if (state.demo) ({ PracticeCapsule(model::logout) }) else null, actions = {
        if (noteUnit != null) BarButton(PhosphorPaths.PlusBold, "Catat perawatan", { journaling = true }, enabled = !state.busy)
        RefreshAction(state, model)
    }) {
        notices(state)
        if (pots.isEmpty()) {
            item { EmptyState("Belum ada pot aktif", "Hubungkan pot untuk melihat catatan dan bacaan.", "Lihat pot") { model.navigate(Screen.Products) } }
            return@TitledScreen
        }
        val shelf = if (graphs) pots.filter { it.unitId != null } else pots
        if (shelf.size > 1) item(key = "pots") {
            PotShelf(shelf, if (graphs) unit?.id else about?.id, { pot -> model.showActivityOf(pot.id.takeIf { graphs || it != about?.id }) }, Modifier.padding(top = 12.dp))
        }

        if (!graphs || unit == null) {
            item(key = "week") {
                WaterWeeks(notes, today, zone, weeks, day, { day = it }, Modifier.padding(top = 8.dp, bottom = 6.dp))
            }
            if (notes.isEmpty()) item(key = "journal-empty") {
                when {
                    state.careLoaded || state.demo || about?.unitId == null && about != null ->
                        EmptyState("Belum ada catatan", "Catat siraman atau perawatan pertama.", if (noteUnit != null) "Buat catatan" else "Buka pot", water = true) {
                            if (noteUnit != null) journaling = true else about?.open?.invoke()
                        }
                    state.busy -> Footnote("Memuat catatan perawatan…")
                    else -> EmptyState("Catatan belum dimuat", "Periksa koneksi lalu coba lagi.", "Coba lagi", image = R.drawable.art_galat) { model.loadCareJournal(unit?.id) }
                }
            }
            listed.forEach { (date, rows) ->
                item(key = "jday-$date") {
                    Column(Modifier.padding(top = 18.dp)) {
                        Text(dayLabel(date), Modifier.padding(start = 20.dp, end = 20.dp, bottom = 4.dp).semantics { heading() }, style = T.title3, color = p.ink)
                        rows.forEachIndexed { i, entry -> key(entry.id) { GardenNote(entry, byId[entry.unitId], i > 0) } }
                    }
                }
            }
            val more = notes.size > shown
            val onServer = about != null && about.unitId == state.careUnitId && state.careNext != null
            if (day == null && (more || onServer)) item(key = "older-care") {
                PlainButton("Catatan sebelumnya", { shown += 12; if (!more) model.loadOlderCareJournal() }, Modifier.padding(start = 8.dp, top = 6.dp), enabled = !state.busy)
            }
            if (recap != null) item(key = "recap") {
                val month = recap.month.month.getDisplayName(java.time.format.TextStyle.FULL, ID)
                Group(Modifier.padding(top = 18.dp)) {
                    Cell("Rekap $month", Modifier.zoom("recap"), subtitle = "${recap.careDays} hari merawat, ${recap.wateringCount} kali menyiram", onClick = {
                        UiSounds.play(context, UiSounds.Cue.Open)
                        model.navigate(Screen.Recap)
                    }, leading = {
                        val badge = streakBadge(recap.longestStreak)
                        Image(painterResource(badgeArt(badge)), null, Modifier.size(48.dp), alpha = if (badge == null) .4f else 1f)
                    })
                }
            }
            // 31g · same year of watering as the web dashboard, flat (the raised view stays a laptop treat).
            item(key = "year") { YearCareCard(notes, null, yearShown) }
            if (state.demo) item(key = "example") { Footnote("Catatan lama di sini contoh untuk latihan. Siraman yang Anda catat ikut masuk.") }
            return@TitledScreen
        }

        val h = health(state, unit, now)
        val ref = referenceOf(state, unit)
        val latest = h.samples[Sensor.Moisture]?.takeIf { h.moisture != null }
        val next = ref?.let { SoilDay(state.history, latest).dryAt(it.low) }?.let { nextWatering(it, now) }
        item(key = "sensors") {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Segmented(listOf("Lembap", "Suhu", "pH"), sensor.ordinal, { sensor = Sensor.entries[it] }, Modifier.weight(1f).padding(end = 14.dp))
                TalkingMascot(model, unit.id, Speaker.Ritsu, { potFacts(state, unit, now) }, Modifier.width(34.dp))
            }
        }
        val window = chartWindow(state)
        if (!state.historyLoaded || window == null) item(key = "loading") {
            if (state.busy) Footnote("Memuat bacaan ${state.historyRange.label}…")
            else EmptyState("Riwayat belum tersedia", "Periksa koneksi alat dan HP.", "Muat riwayat sensor", image = R.drawable.art_galat) { model.loadHistory() }
        } else {
            val seven = state.historyRange == HistoryRange.Week
            item(key = "stage") {
                SoilStage(sensor, state.history, window, h, ref, seven, axisFor(window, state.historyRange, !state.demo), chartEmptyText(state, sensor),
                    { chart = sensor }, Modifier.padding(top = 16.dp))
            }
            item(key = "range") {
                Segmented(HistoryRange.entries.map { it.label }, state.historyRange.ordinal, { model.selectHistoryRange(HistoryRange.entries[it]) },
                    Modifier.padding(start = 20.dp, end = 20.dp, top = 14.dp))
            }
            item(key = "stage-detail") {
                val split = remember(state.history, sensor, window, ref) { ref?.takeIf { bandOf(sensor, it) != null }?.let { zoneSplit(state.history, sensor, it, window) } }
                val fit = split?.takeIf { it.total > 0 }?.let { fitTime(it, seven).let { (ok, whole, name) -> "Pas $ok dari $whole $name" } }
                Column(Modifier.padding(top = 16.dp)) {
                    if (next != null && sensor == Sensor.Moisture) Text(next, Modifier.padding(start = 20.dp, end = 20.dp, bottom = 12.dp), style = T.title3, color = p.ink)
                    Group { Cell("Rincian ${lowerFirst(sensor.label)}", subtitle = fit, onClick = { chart = sensor }) }
                }
            }
        }
        if (!state.demo) item(key = "data") {
            SectionTitle("Data")
            Group {
                Cell("Bandingkan 7 hari", subtitle = "Rata-rata minggu ini terhadap minggu lalu", glyph = PhosphorPaths.ChartLine, enabled = !state.busy,
                    onClick = { val second = lastWeek(); model.compareMeasurements(unit.id, HistoryWindow(second.from.minus(7, ChronoUnit.DAYS), second.from), second) })
                Cell("Unduh data 7 hari", glyph = PhosphorPaths.DownloadSimple, enabled = !state.busy, onClick = {
                    model.exportMeasurementsCsv(unit.id, lastWeek()) { csv -> model.prepareCsvDocument(csv); saveCsvLauncher.launch("smart-agro-${state.plantCode(unit)}.csv") }
                })
                Cell("Bagikan data 7 hari", glyph = PhosphorPaths.ShareNetwork, enabled = !state.busy, onClick = {
                    model.exportMeasurementsCsv(unit.id, lastWeek()) { csv -> shareTextFile(context, "smart-agro-${state.plantCode(unit)}.csv", "text/csv", "Data sensor ${unit.name}", csv.content) }
                })
            }
            state.historyComparison?.takeIf { state.comparisonUnitId == unit.id }?.let { cmp ->
                SectionTitle("Minggu ini dan minggu lalu")
                Group(footer = "Dihitung pada ${time(cmp.snapshot)}") {
                    cmp.sensors.forEach { sc ->
                        Cell(sc.sensor.label, chevron = false,
                            subtitle = "Minggu ini ${sc.second.avg?.let { number(it) } ?: "—"}, lalu ${sc.first.avg?.let { number(it) } ?: "—"}",
                            value = sc.avgDelta?.let { (if (it >= 0) "+" else "") + number(it) + (if (sc.sensor.unit == "%") "%" else " ${sc.sensor.unit}") } ?: "—")
                    }
                }
            }
        }
    }

    if (journaling && noteUnit != null) CareJournalSheet(noteUnit, state, model) { journaling = false }
    chart?.let { s -> ChartSheet(state, model, s, referenceOf(state, unit)) { chart = null } }
}

private fun referenceOf(state: AppState, unit: PlantUnit?): Reference? {
    if (unit == null) return null
    val species = state.garden?.plants?.firstOrNull { it.unitId == unit.id && it.endedOn == null }?.let { SpeciesCatalog.byCode(it.species) } ?: SpeciesCatalog.ofCrop(unit.crop)
    return liveReferenceFor(species, state.carePlants.firstOrNull { it.unitId == unit.id }, state.demo) ?: species?.takeIf { it.curated }?.let { referenceFor(it.speciesId) }
}

private fun dayLabel(day: LocalDate): String = when (day) {
    LocalDate.now() -> "Hari ini"
    LocalDate.now().minusDays(1) -> "Kemarin"
    else -> dayMonth.format(day)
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
        "inspection" -> PhosphorPaths.Leaf to p.ink
        else -> PhosphorPaths.Notebook to p.secondary
    }
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 16.dp, vertical = 11.dp).semantics(mergeDescendants = true) { },
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(icon(path), null, Modifier.size(24.dp), tint = color)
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
    val art = PotArt.of(state.garden?.plants?.find { it.unitId == unit.id && it.endedOn == null }?.species ?: SpeciesCatalog.ofCrop(unit.crop).speciesId)
    val grains = remember { Animatable(0f) }
    LaunchedEffect(sinking) { if (sinking) { grains.snapTo(0f); grains.animateTo(1f, tween(420, easing = LinearEasing)) } }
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
            WaterRuler(lastAmount, color, !state.busy, { exact = true }, art = art) {
                lastAmount = it.toDouble()
                amountRaw = it.toString()
            }
        } else if (kind != "watering") {
            if (keyboard == 0) SheetPot(art, null, Modifier.height(if (largeText()) 150.dp else 236.dp)) { grains.value }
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
