package id.smartagro.app

import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

private val clock = DateTimeFormatter.ofPattern("HH.mm")
internal fun hhmm(at: Instant): String = clock.format(at.atZone(ZoneId.systemDefault()))

/** One tick per day from [from] to [to]: watered, another care note, or nothing recorded. */
internal fun careMarks(entries: List<CareEntry>, from: LocalDate, to: LocalDate, zone: ZoneId = ZoneId.systemDefault()): List<CareMark> {
    if (to.isBefore(from)) return emptyList()
    val byDay = entries.groupBy { it.observedAt.atZone(zone).toLocalDate() }
    return generateSequence(from) { it.plusDays(1) }.takeWhile { !it.isAfter(to) }.map { day ->
        val kinds = byDay[day].orEmpty().map { it.kind }
        when { "watering" in kinds -> CareMark.Water; kinds.isNotEmpty() -> CareMark.Check; else -> CareMark.None }
    }.toList()
}

/** Content that scrolls over the stage sits on the canvas, so the stage shows only above it. */
@Composable private fun Sheet(content: @Composable ColumnScope.() -> Unit) =
    Column(Modifier.fillMaxWidth().background(palette.canvas), content = content)

/**
 * A plant: the pot stage stays in place at the top while the content scrolls over it like a sheet (Apple Weather), so the
 * plant is the header. Under it, as on Hari ini: the moisture as a big number and one sentence, then one action, "Sorotan"
 * (plain sentences read from the data), the moisture chart, the other sensors as a list with values on the right, and the
 * pot's recent journal.
 */
@Composable internal fun PlantDetail(state: AppState, model: AgroViewModel) {
    val p = palette
    val unit = state.selectedUnit
    if (unit == null) {
        TitledScreen("Detail tanaman", back = "Hari ini", onBack = model::back) {
            item {
                EmptyState("Belum ada unit dipilih", "Pilih pot dari Hari ini atau buat unit sensor terlebih dahulu.", "Kembali") { model.back() }
            }
        }
        return
    }
    val now = rememberNow()
    val h = health(state, unit, now)
    val awaitingReading = waitsForReading(state, unit.id, now)
    val product = state.products.find { it.id == unit.productId }
    var renaming by rememberSaveable(unit.id) { mutableStateOf(false) }
    var why by rememberSaveable(unit.id) { mutableStateOf(false) }
    var diagnostics by rememberSaveable(unit.id) { mutableStateOf(false) }
    var inspectingProfile by rememberSaveable(unit.id) { mutableStateOf(false) }
    var practice by rememberSaveable { mutableStateOf(false) }
    var confirmingRise by remember(unit.id) { mutableStateOf<WateringRise?>(null) }
    var watering by rememberSaveable(unit.id) { mutableStateOf(false) }
    var chart by rememberSaveable(unit.id) { mutableStateOf<Sensor?>(null) }
    val uri = rememberSafeUriHandler()
    val scope = rememberCoroutineScope()
    val cycle = state.garden?.plants?.firstOrNull { it.unitId == unit.id && it.endedOn == null }
    val species = remember(cycle?.species, unit.crop) { cycle?.let { SpeciesCatalog.byCode(it.species) } ?: SpeciesCatalog.ofCrop(unit.crop) }
    val carePlant = state.carePlants.firstOrNull { it.unitId == unit.id }
    val ref = liveReferenceFor(species, carePlant, state.demo)
    val today = remember(unit.id, cycle?.plantedOn, state.demo, LocalDate.now()) {
        (cycle?.let { ChronoUnit.DAYS.between(it.plantedOn, LocalDate.now()).toInt().coerceAtLeast(0) } ?: practiceDay(unit.id).takeIf { state.demo })?.coerceAtMost(species.maxDay)
    }
    var shownDay by rememberSaveable(unit.id, today) { mutableIntStateOf(today ?: 0) }
    LaunchedEffect(unit.id, state.demo, state.email) {
        if (!state.demo && state.email.isNotBlank() && (!state.careLoaded || state.careUnitId != unit.id)) model.loadCareJournal(unit.id)
        if (!state.demo && state.email.isNotBlank()) model.loadCareDetails(unit.id)
    }
    // Live: the chart and Sorotan read this pot's readings, loaded once per pot and range (as Aktivitas does on open).
    LaunchedEffect(unit.id, state.historyRange) { if (!state.demo && state.email.isNotBlank() && !state.historyLoaded) model.loadHistory() }
    val weather = state.weather.takeIf { state.weatherSiteId == state.weatherSite?.id }
    // Practice pots have no site: each gets its own sky, so the stage shows what weather does without a real forecast.
    val condition = weather?.condition ?: practiceWeather(unit.id).takeIf { state.demo }
    val outdoor = state.demo || state.weatherSite?.placement?.let { it != "indoor" } == true
    val hour = weather?.at?.substring(11, 13)?.toIntOrNull() ?: java.time.LocalTime.now().hour
    val sky = skyFor(hour, condition, outdoor)
    val moistureAt = h.samples[Sensor.Moisture]?.at
    val word = moistureWord(h.moisture, ref)

    val list = rememberLazyListState()
    val density = LocalDensity.current
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val windowHeight = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height
    val stage = with(density) { (windowHeight.toDp() * .35f).coerceIn(210.dp, 318.dp) }
    val covered by remember(density, top) {
        derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > with(density) { (stage - 26.dp - 52.dp - top).toPx() } }
    }
    val glass by animateFloatAsState(if (covered) 1f else 0f, tween(200), label = "Bar detail")
    val overMedia = LocalStatusOverMedia.current
    SideEffect { overMedia.value = !covered }
    DisposableEffect(Unit) { onDispose { overMedia.value = false } }
    val haze = remember { HazeState() }

    val render = renderFor(species.speciesId, if (today != null) shownDay else null)
    val sway = rememberSway()
    // The floating back and rename buttons are lensed glass over the sky, the plant and the list that slides over them.
    val stageLayer = if (liquidGlassSupported) rememberLayerBackdrop() else null
    val listLayer = if (liquidGlassSupported) rememberLayerBackdrop() else null
    val under = if (stageLayer != null && listLayer != null) rememberCombinedBackdrop(stageLayer, listLayer) else null
    Box(Modifier.fillMaxSize().zoom("unit-${unit.id}").background(p.canvas)) {
        Box(Modifier.fillMaxWidth().height(stage).backdropSource(stageLayer)) {
            // The sky stays in the stage. The weather button scrolls with its touch target above it.
            SkyBackdrop(sky, condition, Modifier.matchParentSize())
            // Cabai and bawang stand as renders (their stage follows the day ruler); other plants keep the drawn scene.
            if (render != null) PlantStage(render, Modifier.fillMaxSize().padding(top = top + 30.dp, bottom = 26.dp), sway,
                dryness = ref?.let { r -> h.moisture?.let { m -> ((r.low + 10 - m) / 20).toFloat().coerceIn(0f, 1f) } } ?: 0f,
                breeze = !covered, light = sky.light)
            else PlantScene(Modifier.fillMaxSize().padding(top = top + 44.dp, bottom = 34.dp), onion = species.speciesId == 2, speciesId = species.speciesId,
                moisture = h.moisture, cutaway = true, day = if (today != null) shownDay else null, arrival = moistureAt)

        }
        LazyColumn(Modifier.fillMaxSize().padding(bottom = LocalReadingInset.current).hazeSource(haze).backdropSource(listLayer),
            state = list, contentPadding = PaddingValues(bottom = LocalBottomClearance.current + 24.dp)) {
            item(key = "stage") {
                // The list lies over the stage, so this gap is where a finger reaches the plant: sideways brushes it.
                Box(Modifier.fillMaxWidth().height(stage - 26.dp)) {
                    Spacer(Modifier.matchParentSize().then(if (render != null) Modifier.brushes(sway) else Modifier)
                        .semantics { contentDescription = (if (render != null) "Gambar ${species.name.lowercase()} tahap ${render.phase}" else "Penampang pot") +
                            " ${unit.name}, ${word?.text ?: h.status}" })
                    if (condition != null && outdoor) {
                        var expanded by remember(unit.id) { mutableStateOf(false) }
                        Box(Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 6.dp)) {
                            TanePopup("Cuaca luar", expanded, { expanded = false }, Opening.Unfold, trigger = {
                                Box(Modifier.heightIn(min = 48.dp).clickable(role = Role.Button, onClickLabel = "Lihat cuaca") {
                                    expanded = true
                                }, contentAlignment = Alignment.Center) {
                                    WeatherPill(condition, weather?.tempC, sky == Sky.Night)
                                }
                            }) { progress ->
                                Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                                    .graphicsLayer { alpha = progress() }.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (weather != null) {
                                        WeatherValues(weather)
                                        Text("Open-Meteo · CC BY 4.0", style = T.footnote, color = p.secondary)
                                    } else {
                                        Text(conditionLabel(condition), style = T.title3, color = p.ink)
                                        Text("Cuaca latihan untuk ${unit.name}.", style = T.body, color = p.secondary)
                                    }
                                    PlainButton("Tutup", { expanded = false }, Modifier.align(Alignment.End))
                                }
                            }
                        }
                    }
                }
            }
            item(key = "title") {
                // The same words as Hari ini's focus card: the number, then one plain sentence that carries the state.
                val care = state.carePlants.firstOrNull { it.unitId == unit.id }?.let { careState(it, now) }
                val attention = attentionOf(care, word, h.sensorStatuses[Sensor.Moisture] == SensorStatus.Ready)
                val sentence = if (attention == Attention.NeedsWater && awaitingReading) "Tunggu bacaan berikutnya."
                    else statusSentence(attention, care == "above" || word?.tone == Tone.Wet, false, moistureAt?.let { time(it) })
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)).background(p.canvas)
                    .padding(start = 20.dp, end = 20.dp, top = 22.dp, bottom = 8.dp)) {
                    // At very large text the name takes the whole width (one size smaller) and the capsule goes under it.
                    if (largeText()) {
                        Text(unit.name, Modifier.semantics { heading() }, style = T.title1, color = p.ink)
                        if (state.demo) Box(Modifier.padding(top = 6.dp)) { PracticeCapsule({ practice = true }) }
                    } else Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(unit.name, Modifier.weight(1f, fill = false).semantics { heading() }, style = T.largeTitle, color = p.ink)
                        if (state.demo) PracticeCapsule({ practice = true })
                    }
                    Text(listOfNotNull(unit.crop, today?.let { "Hari ke-$it" }).joinToString(" · "), Modifier.padding(top = 2.dp),
                        style = T.subhead, color = p.secondary)
                    RollingPercent(h.moisture, Modifier.padding(top = 14.dp))
                    Text(sentence, Modifier.padding(top = 6.dp), style = T.body, color = p.ink)
                    Text(when {
                        state.demo -> "Data latihan"
                        moistureAt != null -> "Diukur " + ago(moistureAt, now).replaceFirstChar { it.lowercase() }
                        else -> "Menunggu bacaan pertama"
                    }, Modifier.padding(top = 4.dp), style = T.footnote, color = p.secondary)
                }
            }
            state.message?.let { message -> item(key = "message") { Sheet { Banner(message, Modifier.padding(horizontal = 16.dp, vertical = 4.dp), state.messageIsError) } } }
            if (!state.demo) item(key = "server-care") {
                Sheet {
                    val plant = state.carePlants.firstOrNull { it.unitId == unit.id }
                    val pending = state.pendingCare?.takeIf { it.unitId == unit.id }
                    Panel {
                        Text(plant?.let { careStateLabel(careState(it, now)) } ?: h.status, style = T.headline, color = p.ink)
                        Text(bandSourceLabel(plant?.bandSource), style = T.subhead, color = p.secondary)
                        if (state.careDetailsUnit == unit.id && !awaitingReading) {
                            val outlook = state.wateringOutlook
                            Text(when(outlook?.state) {
                                "window" -> "Siram sekitar ${hhmm(outlook.from!!)} - ${hhmm(outlook.to!!)}"
                                "below" -> "Tanah sudah mencapai batas siram pot ini."
                                "learning" -> "Catat inspeksi dan siram untuk membentuk pola pot."
                                else -> "Menunggu rangkaian bacaan untuk memperkirakan siram."
                            }, style = T.subhead, color = p.secondary)
                        }
                        @OptIn(ExperimentalLayoutApi::class)
                        FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            when {
                                pending == null && awaitingReading -> Text("Siram dicatat", style = T.subhead, color = p.secondary)
                                pending == null -> TintedButton("Catat siram", { watering = true }, path = PhosphorPaths.Drop,
                                    enabled = !state.busy && state.pendingCare == null)
                                state.pendingCareSending -> TintedButton("Coba simpan lagi", model::retryPendingCare, enabled = !state.busy)
                                else -> PlainButton("Urungkan", model::undoCare)
                            }
                            PlainButton("Minta saran", { why = true }, enabled = !state.busy)
                        }
                    }
                    if (state.careDetailsUnit == unit.id) state.wateringRises.forEach { rise ->
                        Panel {
                            val trace = "Kelembapan naik ${number(rise.delta)}% antara ${time(rise.from)} dan ${time(rise.to)}."
                            Text(trace, style = T.headline, color = p.ink)
                            Text("Anda menyiram sekitar pukul ${hhmm(rise.to)}?", Modifier.padding(top = 2.dp), style = T.subhead, color = p.secondary)
                            val context = androidx.compose.ui.platform.LocalContext.current
                            @OptIn(ExperimentalLayoutApi::class)
                            FlowRow(Modifier.padding(top = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                TintedButton("Catat", { confirmingRise = rise }, enabled = !state.busy && state.pendingCare == null)
                                PlainButton("Bukan", { model.dismissRise(unit.id, rise) }, enabled = !state.busy)
                                PlainButton("Bagikan", {
                                    val share = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain")
                                        .putExtra(android.content.Intent.EXTRA_TEXT, "Jejak air dari ${unit.name}: ${trace.replaceFirstChar { it.lowercase() }}")
                                    context.startActivity(android.content.Intent.createChooser(share, "Bagikan jejak air"))
                                })
                            }
                        }
                    }
                }
            }
            if (species.curated && state.demo) item(key = "action") {
                Sheet {
                    ActionCard(state, unit, word, moistureAt, h.moisture, onWater = { watering = true }, onWhy = { why = true }, onUndo = model::undoCare,
                        onSimulate = { scope.launch { list.animateScrollToItem(0); delay(380); model.simulateDemoReading(unit.id) } })
                }
            } else if (!species.curated) item(key = "learning") {
                Sheet {
                    SectionTitle("Mode belajar")
                    if (!state.demo && (!state.careLoaded || state.careUnitId != unit.id || state.careNext != null)) {
                        Footnote("Muat riwayat perawatan sebelum menghitung pola pot.")
                        PlainButton("Muat riwayat perawatan", { if (state.careNext != null) model.loadOlderCareJournal() else model.loadCareJournal(unit.id) },
                            Modifier.padding(horizontal = 16.dp), enabled = !state.busy)
                    } else {
                        val journal = state.careJournal.filter { it.unitId == unit.id }
                        val (summary, lastCheck) = remember(species.name, state.history, journal) { ObservationEngine.fromHistory(species.name, state.history, journal) }
                        ModeBelajarCard(species.name, summary, lastCheck, state.busy) { picked -> logLearningCheck(model, unit.id, picked) }
                    }
                }
            }
            item(key = "island-pin") {
                Sheet {
                    val pinned = state.islandUnitId == unit.id
                    val other = state.units.firstOrNull { it.id == state.islandUnitId }
                    val ready = state.demo || (state.cachedAt == null && !state.busy)
                    val caption = when {
                        !Appearance.island -> "Kabar di sekitar kamera dimatikan di Akun › Tampilan."
                        !ready -> "Menunggu pembaruan daftar pot."
                        pinned -> "Tampil di sekitar kamera. Matikan untuk mode otomatis."
                        other != null -> "Gantikan ${other.name} di sekitar kamera."
                        else -> "Otomatis memilih pot yang paling perlu perhatian."
                    }
                    Group(Modifier.padding(top = 12.dp)) {
                        ToggleCell("Sematkan pot ini", pinned, { model.setIslandPin(unit.id, it) },
                            Modifier.testTag("pin-pot"), subtitle = caption, enabled = ready && (Appearance.island || pinned))
                    }
                }
            }
            // Sorotan: two or three plain sentences, each read from this pot's readings or journal (none made up).
            // Practice scenarios are snapshots from another day: they are told as of their own last reading.
            val notes = highlights(state.history, state.careJournal.filter { it.unitId == unit.id },
                if (state.demo) state.history.maxOfOrNull { it.at } ?: now else now)
            if (notes.isNotEmpty()) item(key = "highlights") {
                Sheet {
                    SectionTitle("Sorotan")
                    Panel { notes.forEachIndexed { i, line -> Text(line, Modifier.padding(top = if (i == 0) 0.dp else 8.dp), style = T.body, color = p.ink) } }
                }
            }
            item(key = "chart") { Sheet { MoistureCard(state, model, ref, onOpen = { chart = Sensor.Moisture }, Modifier.padding(top = 10.dp)) } }
            item(key = "kondisi") {
                Sheet {
                    SectionTitle("Kondisi")
                    val volts = h.battery?.volts ?: state.unitHealth?.takeIf { state.careDetailsUnit == unit.id }?.volts
                    Group(footer = if (state.demo) "Data latihan" else product?.let { "Bacaan tiap 30 menit" }) {
                        ConditionRow(Sensor.Temperature, h, ref, state.demo) { chart = Sensor.Temperature }
                        ConditionRow(Sensor.Ph, h, ref, state.demo) { chart = Sensor.Ph }
                        volts?.let { Cell("Baterai", subtitle = if (it < 3.4) "Lemah" else "Cukup",
                            value = String.format(java.util.Locale.forLanguageTag("id-ID"), "%.2f V", it), chevron = false) }
                        Cell("Diagnostik sensor", glyph = PhosphorPaths.Info, glyphColor = p.secondary, onClick = { diagnostics = true })
                    }
                }
            }
            val unitIssues = if (state.demo) emptyList() else state.deviceIssues.filter { it.unitId == unit.id }
            val unitOverview = state.overviews.find { it.id == unit.id }
            val energyDeficit = !state.demo && "energy_deficit" in unitOverview?.alerts.orEmpty()
            val showDeviceCard = !state.demo && (state.unitHealth != null && state.careDetailsUnit == unit.id || unitIssues.isNotEmpty() || energyDeficit)
            if (showDeviceCard) {
                val device = state.unitHealth?.takeIf { state.careDetailsUnit == unit.id }
                item(key = "device") {
                    Sheet {
                        SectionTitle("Perangkat")
                        Group {
                            unitIssues.forEach { issue ->
                                val (issueTitle, issueHint) = deviceIssueLabel(issue)
                                Cell(issueTitle, subtitle = issueHint, glyph = PhosphorPaths.WarningFill, glyphColor = p.warn, chevron = false)
                            }
                            if (energyDeficit) {
                                Cell("Beban melebihi panen surya", subtitle = "Panel surya 24 jam terakhir menghasilkan energi lebih kecil dari pemakaian perangkat.",
                                    glyph = PhosphorPaths.WarningFill, glyphColor = p.warn, chevron = false)
                            }
                            device?.let { dev ->
                                Cell("Perkiraan daya", value = dev.daysLeft?.let { "%.1f hari".format(it) } ?: "Belum cukup data", chevron = false)
                                Cell("Jeda kiriman", value = "${dev.gaps} dalam 7 hari", chevron = false)
                                Cell("Kalibrasi kelembapan", value = dev.moistureAt?.let(::time) ?: "Belum dikalibrasi", chevron = false)
                                Cell("Kalibrasi pH", value = dev.phAt?.let(::time) ?: "Belum dikalibrasi", chevron = false)
                            }
                        }
                    }
                }
            }
            // Riwayat: the cycle at a glance, the last three notes, and the whole journal in Aktivitas.
            if (state.demo || (state.careLoaded && state.careUnitId == unit.id)) item(key = "care") {
                Sheet {
                    val to = LocalDate.now()
                    val from = cycle?.plantedOn?.let { maxOf(it, to.minusDays(89)) } ?: to.minusDays(29)
                    val journal = state.careJournal.filter { it.unitId == unit.id }.sortedByDescending { it.observedAt }
                    val marks = remember(journal, from, to) { careMarks(journal, from, to) }
                    val waters = marks.count { it == CareMark.Water }
                    SectionTitle("Riwayat")
                    Panel {
                        Text(if (waters == 0) "Belum ada siraman tercatat dalam ${marks.size} hari" else "Siram tercatat pada $waters dari ${marks.size} hari",
                            style = T.body.copy(fontWeight = FontWeight.Medium), color = p.ink)
                        CareStrip(marks, Modifier.padding(top = 12.dp))
                    }
                    Group(inset = 62.dp, modifier = Modifier.padding(top = 8.dp)) {
                        journal.take(3).forEach { JournalRow(it, withDay = true) }
                        Cell("Lihat semua", onClick = { model.openHistoryFor(unit, Sensor.Moisture) })
                    }
                }
            }
            if (today != null) item(key = "growth") {
                Sheet {
                    SectionTitle("Umur")
                    Panel {
                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(if (shownDay == today) "Hari ke-$shownDay" else "Ilustrasi hari ke-$shownDay", Modifier.weight(1f), style = T.headline, color = p.ink)
                            Text(phaseAt(species.phases, shownDay), style = T.subhead.copy(fontWeight = FontWeight.Medium), color = p.secondary)
                        }
                        DayRuler(shownDay, today, species.maxDay, species.phases, { shownDay = it }, Modifier.padding(top = 12.dp))
                        Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (shownDay == today) "Geser penggaris untuk melihat fase." else "Gambar saja; bacaan tidak berubah.", Modifier.weight(1f),
                                style = T.footnote, color = p.secondary)
                            if (shownDay != today) LinkButton("Hari ini", p.tint) { shownDay = today }
                        }
                    }
                }
            }
            state.weatherSite?.takeIf { !state.demo }?.let { site ->
                item(key = "weather") {
                    Sheet {
                        SectionTitle("Cuaca di ${site.name}")
                        WeatherSection(site, state.weather.takeIf { state.weatherSiteId == site.id }, state.weatherBusy, state.weatherMessage, model::loadWeather)
                    }
                }
            }
            item(key = "more") {
                Sheet {
                    Spacer(Modifier.height(20.dp))
                    Group(inset = 60.dp) {
                        if (cycle != null) {
                            Cell(
                                "Siklus, panen & komunitas",
                                subtitle = "${cycle.tag} · Ganti tanaman, lepas sensor, atau berbagi pola",
                                glyph = PhosphorPaths.ArrowsLeftRight,
                                glyphColor = p.tint,
                                onClick = { model.openGardenFromDetail(cycle) },
                            )
                        }
                        if (!state.demo) {
                            Cell(
                                "Profil agronomi",
                                value = unit.profileVersion?.let { "v$it" },
                                subtitle = "Lihat sumber bukti & ganti versi profil",
                                glyph = PhosphorPaths.Leaf,
                                glyphColor = p.tint,
                                onClick = { inspectingProfile = true },
                            )
                        }
                        Cell("Kelola pot di website", glyph = PhosphorPaths.LinkSimple, glyphColor = p.secondary, onClick = { uri.openUri(WEB + "#simulasi") })
                    }
                }
            }
        }
        CompositionLocalProvider(LocalFloatingBackdrop provides under) {
            NavBar(unit.name, glass, Modifier.align(Alignment.TopCenter), glass, if (state.dashboardFromGarden) "Kebun" else "Hari ini", model::back, haze,
                floating = !covered, actions = { BarButton(PhosphorPaths.PencilSimple, "Ubah nama tanaman", { renaming = true }, enabled = !state.busy, floating = !covered) })
        }
    }
    if (renaming) RenameSheet(unit.name, state.busy, { renaming = false }) { model.renameUnit(it); renaming = false }
    if (why) AgroSheet("Kenapa?", { why = false }) {
        ExplanationSection(state.explanation.takeIf { state.explanationUnitId == unit.id }, state.explanationBusy, state.explanationMessage,
            model::loadExplanation, model::explain, state.explanationUnitId == unit.id && state.explanationDeviceId != null)
    }
    chart?.let { s -> ChartSheet(state, model, s, ref) { chart = null } }
    if (diagnostics) SensorDiagnosticsSheet(unit, h, state.demo, state.demoScenarios[unit.id]) { diagnostics = false }
    if (inspectingProfile) ProfileInspectAssignSheet(unit, state, model) { inspectingProfile = false }
    if (practice) PracticeSheet({ practice = false; model.logout() }) { practice = false }
    confirmingRise?.let { rise ->
        WaterSheet(unit.name, null, { confirmingRise = null }) { amount ->
            confirmingRise = null
            model.recordCareWithUndo(unit.id, "watering", amount, rise.to)
        }
    }
    if (watering) {
        val last = state.careJournal.filter { it.unitId == unit.id && it.kind == "watering" }.maxByOrNull { it.observedAt }?.amountMl
        WaterSheet(unit.name, last, { watering = false }) { amount -> watering = false; model.recordCareWithUndo(unit.id, "watering", amount) }
    }
}

/**
 * The one action card. Its words come from the stored rule result (or the practice scenario); the card is green only when
 * the moisture asks for action. "Catat siram" records with one tap after the amount is picked, then offers Urungkan while
 * the note waits to be sent.
 */
@Composable private fun ActionCard(state: AppState, unit: PlantUnit, word: Word?, readingAt: Instant?, moisture: Double?,
                                   onWater: () -> Unit, onWhy: () -> Unit, onUndo: () -> Unit, onSimulate: () -> Unit) {
    val p = palette
    val stored = state.explanation.takeIf { state.explanationUnitId == unit.id }
    val (action, reason) = stored?.let { it.action to it.reason } ?: state.demoAdvice[unit.id] ?: (null to null)
    val pending = state.pendingCare?.takeIf { it.unitId == unit.id && it.kind == "watering" }
    val recent = state.careJournal.filter { it.unitId == unit.id && it.kind == "watering" }.maxByOrNull { it.observedAt }
        ?.takeIf { Duration.between(it.observedAt, Instant.now()).toHours() < 3 }
    val loggedAt = pending?.at ?: recent?.observedAt
    val act = loggedAt == null && action != null && word?.tone in setOf(Tone.Dry, Tone.Wet)
    val fg = if (act) p.onTint else p.ink
    val fg2 = if (act) p.onTint2 else p.secondary
    // A note just saved swells the card once by 2 % while its ring leaves (Liquid Glass UI's sweep pulse, approved for
    // 29k: the one card that grows past its size); one read back from the journal does not.
    val still = LocalReducedMotion.current
    val swell = remember { Animatable(1f) }
    LaunchedEffect(pending?.at) {
        if (pending != null && !still) {
            swell.animateTo(1.02f, tween(260, easing = Swell))
            swell.animateTo(1f, tween(340, easing = Swell))
        }
    }
    // Green advice turning into the white confirmation fades and settles in height instead of swapping in one frame.
    // The shape and fill sit before the size animation so they follow the settling height (after it, they would jump to
    // the final size and leave a gap under the card).
    val fill by animateColorAsState(if (act) p.tint else p.cell, if (still) snap() else Motion.fade(300), label = "Kartu aksi")
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp).fillMaxWidth().graphicsLayer { scaleX = swell.value; scaleY = swell.value }
        .clip(RoundedCornerShape(22.dp)).background(fill)
        .then(if (still) Modifier else Modifier.animateContentSize(tween(300, easing = Swell)))
        .padding(start = 18.dp, end = 18.dp, top = 18.dp, bottom = 14.dp)) {
        when {
            loggedAt != null -> Unit // The confirmation replaces advice based on the previous reading.
            state.demo && action == null -> Text(word?.text ?: "Menunggu bacaan", style = T.headline, color = fg)
            action != null -> {
                Text(action, style = T.title3, color = fg, modifier = Modifier.semantics { heading() })
                Text(reason.orEmpty(), style = T.subhead, color = fg2, modifier = Modifier.padding(top = 6.dp))
            }
            state.explanationBusy -> Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ActivityIndicator(color = fg2); Text("Memuat saran tersimpan…", style = T.body, color = fg2)
            }
            else -> Text(state.explanationMessage ?: "Belum ada saran tersimpan untuk tanaman ini. Minta saran dari bacaan terbaru.", style = T.body, color = fg2)
        }
        if (loggedAt != null) {
            val after = readingAt?.takeIf { it.isAfter(loggedAt) }
            Row(Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                DrawnCheck(fg)
                Text(lettersIn("Siram dicatat ${hhmm(loggedAt)}", fg, play = pending != null && !still), Modifier.weight(1f), style = T.headline)
            }
            if (after != null && moisture != null) {
                Text("Bacaan ${hhmm(after)} sesudah disiram: ${formatValue(Sensor.Moisture, moisture)}% lembap.",
                    style = T.subhead, color = fg2, modifier = Modifier.padding(top = 4.dp))
            }
            Row(Modifier.padding(top = 4.dp)) {
                if (pending != null) LinkButton("Urungkan", fg, onUndo)
                if (state.demo && pending == null && after == null) LinkButton("Simulasikan bacaan berikutnya", fg, onSimulate)
            }
        } else Row(Modifier.padding(top = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (word?.tone == Tone.Dry) CardButton("Catat siram", PhosphorPaths.Drop, if (act) p.onTint else p.tint, if (act) p.tint else p.onTint, onWater)
            if (!state.demo) LinkButton(if (action == null) "Minta saran" else "Kenapa?", fg, onWhy)
        }
        // Practice is marked once per screen, by the Latihan capsule in the header.
    }
}

private val Swell = CubicBezierEasing(.45f, 0f, .2f, 1f)

/**
 * A label that comes in letter by letter, 250 ms each and 10 ms apart, as Liquid Glass UI's sweep writes "Deployed" (its
 * 10 px blur is left out: no blur on words being read). Whole when [play] is false.
 */
@Composable private fun lettersIn(text: String, color: Color, play: Boolean): AnnotatedString {
    val span = 250f + 10f * text.length
    val shown = remember(text) { Animatable(if (play) 0f else span) }
    LaunchedEffect(text) { if (shown.value < span) shown.animateTo(span, tween(span.toInt(), easing = LinearEasing)) }
    return buildAnnotatedString {
        text.forEachIndexed { i, letter ->
            val a = ((shown.value - 10f * i) / 250f).coerceIn(0f, 1f)
            withStyle(SpanStyle(color = color.copy(alpha = color.alpha * a * a * (3 - 2 * a)))) { append(letter) }
        }
    }
}

/** The check draws itself once (320 ms) to show the note was taken; it does not repeat. */
@Composable private fun DrawnCheck(color: Color) {
    val still = LocalReducedMotion.current
    val draw = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(still) { if (still) draw.snapTo(1f) else draw.animateTo(1f, tween(320, easing = CubicBezierEasing(.2f, .8f, .2f, 1f))) }
    Canvas(Modifier.size(22.dp)) {
        val s = size.width / 24f
        val full = Path().apply { moveTo(5f * s, 12.5f * s); lineTo(9.5f * s, 17f * s); lineTo(19f * s, 7.5f * s) }
        val measure = PathMeasure().apply { setPath(full, false) }
        val part = Path().also { measure.getSegment(0f, measure.length * draw.value, it, true) }
        drawPath(part, color, style = Stroke(2.6f * s, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

@Composable private fun CardButton(text: String, path: String, bg: Color, fg: Color, onClick: () -> Unit) {
    val haptics = rememberHaptics()
    Row(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(50)).background(bg).clickable(role = Role.Button) { haptics.press(); onClick() }
        .padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon(path), null, Modifier.size(18.dp), tint = fg)
        Text(text, style = T.headline, color = fg)
    }
}

@Composable internal fun LinkButton(text: String, color: Color, onClick: () -> Unit) {
    Text(text, Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onClick)
        .padding(horizontal = 12.dp, vertical = 11.dp), style = T.headline, color = color)
}

/** One Kondisi row (Apple Health list): the name and the word for its state, the value on the right. Opens that sensor's chart. */
@Composable private fun ConditionRow(sensor: Sensor, h: Health, ref: Reference?, demo: Boolean, onClick: () -> Unit) {
    val p = palette
    val value = h.value(sensor)
    val word = when (sensor) {
        Sensor.Moisture -> moistureWord(value, ref).takeIf { value != null }
        Sensor.Temperature -> temperatureWord(value, ref)
        Sensor.Ph -> phWord(value, ref)
    }
    val status = h.sensorStatuses.getValue(sensor).takeUnless { demo || it == SensorStatus.Ready }?.label
    val unitText = when (sensor) { Sensor.Moisture -> "%"; Sensor.Temperature -> "°C"; Sensor.Ph -> "" }
    val source = remember { MutableInteractionSource() }
    val pressed by source.collectIsPressedAsState()
    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).background(if (pressed) p.pressed else Color.Transparent)
        .clickable(source, null, role = Role.Button, onClick = onClick).padding(horizontal = 16.dp, vertical = 10.dp)
        .semantics(mergeDescendants = true) { }, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Column(Modifier.weight(1f)) {
            Text(sensor.label, style = T.body, color = p.ink)
            (status ?: word?.text)?.let { Text(it, style = T.subhead, color = if (status != null || word == null) p.secondary else toneColor(word.tone)) }
        }
        RollingText(value?.let { formatValue(sensor, it) } ?: "—", T.title3, p.ink)
        if (value != null && unitText.isNotEmpty()) Text(unitText, style = T.subhead, color = p.secondary)
        Icon(icon(PhosphorPaths.CaretRightBold), null, Modifier.padding(start = 4.dp).size(14.dp), tint = p.tertiary)
    }
}

/** Picking the amount is the one input a watering note needs; the last amount used is chosen already. */
@Composable private fun WaterSheet(unitName: String, last: Double?, onDismiss: () -> Unit, onSave: (Double) -> Unit) {
    val p = palette
    val options = listOf(100.0, 250.0, 500.0, 1000.0)
    var pick by rememberSaveable { mutableIntStateOf(options.indexOf(last).takeIf { it >= 0 } ?: 1) }
    var amount by rememberSaveable { mutableStateOf((last ?: 250.0).toInt().toString()) }
    val actual = amount.replace(',', '.').toDoubleOrNull()?.takeIf { it.isFinite() && it > 0 && it <= 100_000 }
    AgroSheet("Catat siram", onDismiss) {
        Text("Takaran untuk $unitName", Modifier.padding(horizontal = 20.dp), style = T.subhead, color = p.secondary)
        Box(Modifier.padding(16.dp)) { Segmented(options.map { if (it >= 1000) "${(it / 1000).toInt()} L" else "${it.toInt()} mL" }, pick, { pick = it; amount = options[it].toInt().toString() }) }
        Group { FieldRow("Volume (mL)", amount, { amount = it.take(12) }, "250", keyboard = androidx.compose.ui.text.input.KeyboardType.Decimal) }
        Footnote("Catatan dikirim lima detik setelah disimpan. Sebelum itu masih bisa diurungkan.")
        PrimaryButton("Simpan", { actual?.let(onSave) }, Modifier.padding(16.dp).fillMaxWidth(), path = PhosphorPaths.Drop, enabled = actual != null)
    }
}
