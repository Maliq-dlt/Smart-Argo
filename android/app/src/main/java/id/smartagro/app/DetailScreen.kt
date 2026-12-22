package id.smartagro.app

import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlin.math.abs
import kotlin.math.roundToInt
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
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.onSizeChanged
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

internal fun detailPullResistance(distance: Float): Float {
    val d = distance.coerceAtLeast(0f)
    return 220f * (d / (220f + d))
}

internal fun detailRelease(distance: Float, velocity: Float) = distance >= 96f || velocity > 900f

// The pull lives inside shared bounds. Their overlay inherits the exact layer the finger released.
@Composable private fun detailPull(list: LazyListState, enabled: Boolean, home: Boolean, back: () -> Unit): Modifier {
    if (LocalReducedMotion.current) return Modifier
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    val spring = remember { Animatable(0f) }
    var direct by remember { mutableFloatStateOf(Float.NaN) }
    var pivot by remember { mutableStateOf(TransformOrigin.Center) }
    var returning by remember { mutableStateOf<Job?>(null) }
    var width by remember { mutableIntStateOf(1) }
    var height by remember { mutableIntStateOf(1) }
    fun position() = if (direct.isNaN()) spring.value else direct
    fun catchPage(at: Offset) {
        returning?.cancel()
        direct = position()
        if (direct == 0f) pivot = TransformOrigin((at.x / width).coerceIn(0f, 1f), (at.y / height).coerceIn(0f, 1f))
    }
    fun finish(commit: Boolean, velocity: Float = 0f) {
        val start = position()
        if (commit) back()
        if (start == 0f || commit && !home) return
        returning = scope.launch {
            spring.snapTo(start)
            direct = Float.NaN
            spring.animateTo(0f, Motion.screen(), initialVelocity = velocity.coerceIn(-start * 16f, 1400f))
        }
    }
    return Modifier.onSizeChanged { width = it.width; height = it.height }
        .pointerInput(enabled, home, density, list) {
            if (!enabled) return@pointerInput
            val tracker = VelocityTracker()
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                if (list.canScrollBackward || list.isScrollInProgress) return@awaitEachGesture
                tracker.resetTracking()
                tracker.addPosition(down.uptimeMillis, down.position)
                var captured = position() > 0f
                if (captured) catchPage(down.position)
                val start = position()
                var released = false
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.singleOrNull() ?: break
                        if (change.isConsumed) break
                        val delta = change.position - down.position
                        tracker.addPosition(change.uptimeMillis, change.position)
                        if (!captured) {
                            if (!change.pressed || list.canScrollBackward) break
                            if (delta.getDistance() <= viewConfiguration.touchSlop) {
                                if (awaitPointerEvent(PointerEventPass.Final).changes.any { it.isConsumed }) break
                                continue
                            }
                            if (delta.y <= abs(delta.x)) break
                            catchPage(down.position)
                            captured = true
                        }
                        change.consume()
                        direct = (start + delta.y / density).coerceAtLeast(0f)
                        if (!change.pressed) {
                            val v = tracker.calculateVelocity().y / density
                            released = true
                            finish(detailRelease(direct, v), v)
                            break
                        }
                    }
                } finally {
                    if (captured && !released) finish(false)
                }
            }
        }
        .graphicsLayer {
            val distance = position()
            val t = (distance / 220f).coerceIn(0f, 1f)
            translationY = detailPullResistance(distance) * density
            transformOrigin = pivot
            scaleX = 1f - .12f * t
            scaleY = scaleX
            clip = t > 0f
            shape = RoundedCornerShape((28f * t).dp)
            shadowElevation = 24f * t * density
        }
}

/**
 * A plant: the pot stage stays in place at the top while the content scrolls over it like a sheet (Apple Weather), so the
 * plant is the header. Under it, as on Hari ini: the moisture as a big number and one sentence, then one action, "Sorotan"
 * (plain sentences read from the data), the moisture chart, the other sensors as a list with values on the right, and the
 * pot's recent journal.
 */
@Composable internal fun PlantDetail(state: AppState, model: AgroViewModel, fromHome: Boolean, onFadeBack: () -> Unit) {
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
    val view = PotView(state, unit)
    val cycle = view.cycle
    val species = view.species
    val ref = view.ref
    val today = view.today
    var shownDay by rememberSaveable(unit.id, today) { mutableIntStateOf(today ?: 0) }
    LaunchedEffect(unit.id, state.demo, state.email, state.screen) {
        if (state.screen != Screen.Dashboard) return@LaunchedEffect
        if (!state.demo && state.email.isNotBlank() && (!state.careLoaded || state.careUnitId != unit.id)) model.loadCareJournal(unit.id)
        if (!state.demo && state.email.isNotBlank()) model.loadCareDetails(unit.id)
    }
    // Live: the chart and Sorotan read this pot's readings, loaded once per pot and range (as Aktivitas does on open).
    LaunchedEffect(unit.id, state.historyRange, state.screen) { if (state.screen == Screen.Dashboard && !state.demo && state.email.isNotBlank() && !state.historyLoaded) model.loadHistory() }
    val weather = view.weather
    val condition = view.condition
    val outdoor = view.outdoor
    val sky = view.sky
    val moistureAt = h.samples[Sensor.Moisture]?.at
    val word = moistureWord(h.moisture, ref)
    val latest = h.samples[Sensor.Moisture]?.takeIf { h.moisture != null }
    val day = remember(unit.id, state.history, latest) { SoilDay(state.history, latest) }
    val moment = rememberSoilTime(unit.id, day, h.moisture)
    val endMinute = remember(day) { (day.end ?: now).atZone(ZoneId.systemDefault()).toLocalTime().toSecondOfDay() / 60 }
    val dayMinute = { Math.floorMod(endMinute - moment.back.toInt(), 1440) }
    // The first hour back turns the present weather into the sky of that hour; the light on the plant changes by its phase.
    val away = { (moment.back / 60f).coerceIn(0f, 1f) }
    val pastHour by remember(moment, endMinute) { derivedStateOf { if (moment.back < 30f) null else Math.floorMod(endMinute - moment.back.toInt(), 1440) / 60 } }

    val list = key(unit.id) { rememberLazyListState() }
    val density = LocalDensity.current
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val large = largeText()
    val windowHeight = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height
    // Three navigation buttons take more room than the gesture bar; the stage gives it back, so the main button stays clear.
    val navExtra = (WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() - 24.dp).coerceAtLeast(0.dp)
    val stage = with(density) { (windowHeight.toDp() * (if (large) .35f else .40f) - navExtra).coerceIn(210.dp, 400.dp) }
    val covered by remember(density, top, stage, list) {
        derivedStateOf { list.firstVisibleItemIndex > 0 || list.firstVisibleItemScrollOffset > with(density) { (stage - 26.dp - 52.dp - top).toPx() } }
    }
    val glass by animateFloatAsState(if (covered) 1f else 0f, tween(200), label = "Bar detail")
    val overMedia = LocalStatusOverMedia.current
    SideEffect { overMedia.value = !covered }
    DisposableEffect(Unit) { onDispose { overMedia.value = false } }
    val haze = remember { HazeState() }

    val render = view.render(shownDay)
    val sway = rememberSway()
    val index = state.units.indexOfFirst { it.id == unit.id }
    val many = index >= 0 && state.units.size > 1
    val still = LocalReducedMotion.current
    val haptics = rememberHaptics()
    val page = rememberGraphicsLayer()
    var previous by remember { mutableStateOf<ImageBitmap?>(null) }
    val fade = remember { Animatable(0f) }
    val order = state.units.map { it.id }
    val units by rememberUpdatedState(state.units)
    val pager = remember(order, index, still) {
        PotPager(index, order.size, still, scope, haptics::tick) { target ->
            val image = try { page.toImageBitmap() } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: IllegalStateException) { null }
            fade.snapTo(1f)
            previous = image
            units.firstOrNull { it.id == order[target] }?.let(model::selectUnit)
        }
    }
    DisposableEffect(pager) { onDispose { pager.cancel() } }
    LaunchedEffect(unit.id) {
        if (previous != null) {
            fade.animateTo(0f, Motion.fade(if (still) Motion.REDUCED_FADE else 220))
            previous = null
        }
    }
    // The floating back and rename buttons are lensed glass over the sky, the plant and the list that slides over them.
    val stageLayer = if (liquidGlassSupported) rememberLayerBackdrop() else null
    val listLayer = if (liquidGlassSupported) rememberLayerBackdrop() else null
    val under = if (stageLayer != null && listLayer != null) rememberCombinedBackdrop(stageLayer, listLayer) else null
    val sheetOpen = renaming || why || diagnostics || inspectingProfile || practice || confirmingRise != null || watering || chart != null
    val pull = detailPull(list, state.screen == Screen.Dashboard && !sheetOpen, fromHome, if (fromHome) model::back else onFadeBack)
    Box(Modifier.fillMaxSize().then(if (fromHome) Modifier.zoom("unit-${unit.id}") else Modifier)
        .then(pull).background(p.canvas)) {
        Box(Modifier.fillMaxWidth().height(stage).backdropSource(stageLayer)) {
            val pots = if (many) listOfNotNull(unit, state.units.getOrNull(index - 1), state.units.getOrNull(index + 1)) else listOf(unit)
            val views = pots.map { if (it == unit) view else PotView(state, it) }
            for (i in pots.indices) key("sky", pots[i].id) {
                val other = pots[i] == state.units.getOrNull(index + 1)
                SkyBackdrop(views[i].sky, views[i].condition, Modifier.matchParentSize().graphicsLayer {
                    alpha = if (i == 0) 1f else (if (other) -pager.f else pager.f).coerceIn(0f, 1f)
                })
            }
            val travelling by remember(moment) { derivedStateOf { moment.back > 0f } }
            if (travelling) {
                if (outdoor) HourSky(dayMinute, Modifier.matchParentSize().graphicsLayer { alpha = away() * (1f - abs(pager.f)) })
                // Indoors there is no sky to show, only the dark coming in.
                else Box(Modifier.matchParentSize().graphicsLayer { alpha = away() * .5f * (1f - plotSky(dayMinute()).daylight) }.background(Sky.Night.top))
            }
            for (i in pots.indices) key("plant", pots[i].id) {
                val pot = pots[i]
                val scene = views[i]
                val data = if (i == 0) h else health(state, pot, now)
                val day = if (i == 0 && today != null) shownDay else scene.today
                val plant = scene.render(day)
                val offset = when {
                    i == 0 -> 0
                    pot == state.units.getOrNull(index + 1) -> 1
                    else -> -1
                }
                val layer = Modifier.fillMaxSize().graphicsLayer {
                    val edge = index == 0 && pager.f > 0 || index == order.lastIndex && pager.f < 0
                    val distance = abs(offset + if (edge) 0f else pager.f)
                    if (still) {
                        translationX = 0f
                        scaleX = 1f
                        scaleY = 1f
                        alpha = (1f - distance).coerceIn(0f, 1f)
                    }
                    else {
                        translationX = (offset + pager.f) * size.width
                        transformOrigin = TransformOrigin(.5f, 1f - 26.dp.toPx() / size.height)
                        scaleX = 1f - .14f * distance
                        scaleY = scaleX
                        alpha = ((1f - distance) / .3f).coerceIn(0f, 1f)
                    }
                }
                val fraction = if (i == 0) ({ moment.level.value }) else ({ ((data.moisture ?: 0.0) / 100).toFloat().coerceIn(0f, 1f) })
                val low = scene.ref?.low
                if (plant != null) OpenPot(plant, layer.padding(top = top, bottom = 26.dp), sway, breeze = !covered,
                    light = if (i != 0) scene.sky.light else pastHour?.let { skyFor(if (it == 19) 20 else it, "cerah", outdoor).light } ?: scene.sky.light,
                    // Thirsty leaves hang a little, and lift again at the hours the soil was wet.
                    wilt = { if (still || low == null || data.moisture == null) 0f else ((low + 10 - fraction() * 100) / 20).toFloat().coerceIn(0f, 1f) * .3f },
                    night = { if (i != 0) (if (scene.sky == Sky.Night) 1f else 0f)
                        else away().let { a -> (if (scene.sky == Sky.Night) 1f - a else 0f) + a * (1f - plotSky(dayMinute()).daylight) } }, fraction = fraction)
                else PlantScene(layer.padding(top = top + 44.dp, bottom = 34.dp), onion = scene.species.speciesId == 2,
                    speciesId = scene.species.speciesId, moisture = data.moisture, cutaway = true, day = day, arrival = data.samples[Sensor.Moisture]?.at)
            }
        }
        LazyColumn(Modifier.fillMaxSize().padding(bottom = LocalReadingInset.current).hazeSource(haze).backdropSource(listLayer)
            .then(if (!many) Modifier else Modifier.drawWithContent {
                page.record { this@drawWithContent.drawContent() }
                drawLayer(page)
                previous?.let { drawImage(it, alpha = fade.value) }
            }),
            state = list, contentPadding = PaddingValues(bottom = LocalBottomClearance.current + 24.dp)) {
            item(key = "stage") {
                Box(Modifier.fillMaxWidth().height(stage - 26.dp)) {
                    Spacer(Modifier.matchParentSize().then(if (many) pager.input(sway) else if (render != null) Modifier.brushes(sway) else Modifier)
                        .semantics { contentDescription = (if (render != null) "Gambar ${species.name.lowercase()} tahap ${render.phase}" else "Penampang pot") +
                            " ${unit.name}, ${word?.text ?: h.status}" })
                    if (many) Box(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 6.dp).heightIn(min = 48.dp).clearAndSetSemantics { },
                        contentAlignment = Alignment.Center) { PotPosition(pager) }
                    if (condition != null && outdoor) {
                        var expanded by remember(unit.id) { mutableStateOf(false) }
                        // The weather is known for now only, so its capsule leaves as the hour moves back.
                        Box(Modifier.align(Alignment.BottomStart).padding(start = 16.dp, bottom = 6.dp).graphicsLayer { alpha = 1f - away() }) {
                            TanePopup("Cuaca luar", expanded, { expanded = false }, Opening.Unfold, trigger = {
                                Box(Modifier.heightIn(min = 48.dp).clickable(!moment.past, role = Role.Button, onClickLabel = "Lihat cuaca") {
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
                    else statusSentence(attention, care == "above" || word?.tone == Tone.Wet, false, moistureAt?.let { time(it) }, checkFirst(state, unit.id))
                val then = if (moment.past) day.at(moment.minutes.toFloat()) else h.moisture?.toFloat()
                val words = if (moment.past) pastSentence(then, ref, day.watered(moment.minutes.toFloat())) else sentence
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
                    val hour = day.end?.takeIf { moment.past }?.let { hourLabel(it.minusSeconds(moment.minutes * 60L), it) }
                    if (large) {
                        RollingPercent(then?.toDouble(), Modifier.padding(top = 14.dp), roll = !moment.moving)
                        Text(hour ?: "Sekarang", style = T.title3, color = p.secondary)
                    } else Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.Bottom) {
                        RollingPercent(then?.toDouble(), Modifier.weight(1f), roll = !moment.moving)
                        if (hour != null) Text(hour, Modifier.padding(bottom = 9.dp), style = T.title3.copy(fontFeatureSettings = "tnum"), color = p.ink)
                    }
                    Text(words, Modifier.padding(top = 6.dp), style = T.body, color = p.ink)
                    Text(when {
                        moment.past -> sinceThen(then, h.moisture?.toFloat() ?: day.at(0f))
                        moistureAt != null -> "Diukur " + ago(moistureAt, now).replaceFirstChar { it.lowercase() }
                        else -> "Menunggu bacaan pertama"
                    }, Modifier.padding(top = 4.dp), style = T.footnote, color = p.secondary)
                    if (day.ready) SoilTrack(day, moment, ref, then?.let { "${it.roundToInt()} persen. $words" } ?: words, Modifier.padding(top = 10.dp))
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
                        !Appearance.island -> "Kabar aktif di bilah atas dimatikan di Akun › Tampilan."
                        !ready -> "Menunggu pembaruan daftar pot."
                        pinned -> "Tampil di bilah atas. Matikan untuk mode otomatis."
                        other != null -> "Gantikan ${other.name} di bilah atas."
                        else -> "Otomatis memilih pot yang paling perlu perhatian."
                    }
                    Group(Modifier.padding(top = 12.dp)) {
                        ToggleCell("Sematkan pot ini", pinned, { model.setIslandPin(unit.id, it) },
                            Modifier.testTag("pin-pot"), subtitle = caption, enabled = ready && (Appearance.island || pinned))
                    }
                }
            }
            item(key = "kondisi") {
                Sheet {
                    SectionTitle("Kondisi")
                    val volts = h.battery?.volts ?: state.unitHealth?.takeIf { state.careDetailsUnit == unit.id }?.volts
                    Group(footer = if (state.demo) null else product?.let { "Bacaan tiap 30 menit" }) {
                        ConditionRow(Sensor.Moisture, h, ref, state.demo) { chart = Sensor.Moisture }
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
                                BatteryEstimate(dev.daysLeft, h.battery?.volts ?: dev.volts)
                                Cell("Jeda kiriman", value = "${dev.gaps} dalam 7 hari", chevron = false)
                                Cell("Kalibrasi kelembapan", value = dev.moistureAt?.let(::time) ?: "Belum dikalibrasi", chevron = false)
                                Cell("Kalibrasi pH", value = dev.phAt?.let(::time) ?: "Belum dikalibrasi", chevron = false)
                            }
                        }
                    }
                }
            }
            // Riwayat: the cycle at a glance, the last three notes, and the whole journal in Aktivitas.
            if (!state.demo && !state.careLoaded && !state.busy && state.messageIsError) item(key = "care-error") {
                EmptyState("Jurnal belum dimuat", "Periksa koneksi lalu coba lagi.", "Coba lagi", image = R.drawable.art_galat) { model.loadCareJournal(unit.id) }
            } else if (state.demo || (state.careLoaded && state.careUnitId == unit.id)) item(key = "care") {
                Sheet {
                    val to = LocalDate.now()
                    val from = cycle?.plantedOn?.let { maxOf(it, to.minusDays(89)) } ?: to.minusDays(29)
                    val journal = state.careJournal.filter { it.unitId == unit.id }.sortedByDescending { it.observedAt }
                    val marks = remember(journal, from, to) { careMarks(journal, from, to) }
                    val waters = marks.count { it == CareMark.Water }
                    SectionTitle("Riwayat")
                    if (journal.isEmpty()) EmptyState("Jurnal masih kosong", "Catatan perawatan pot ini akan muncul di sini.", "Buka Aktivitas", water = true) {
                        model.openHistoryFor(unit, Sensor.Moisture)
                    } else {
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
        val same = state.explanationUnitId == unit.id
        val result = state.explanation.takeIf { same }
        AdviceProgress(state.explanationBusy && same, state.askingAdvice, h.samples.values.any { it.value != null },
            state.weather != null && state.weatherSiteId != null && state.weatherSiteId == cycle?.siteId,
            state.explanationMessage ?: result?.let { "${it.action}. ${it.reason}" }) {
            ExplanationSection(result, state.explanationBusy, state.explanationMessage,
                model::loadExplanation, model::explain, same && state.explanationDeviceId != null)
        }
    }
    chart?.let { s -> ChartSheet(state, model, s, ref) { chart = null } }
    if (diagnostics) SensorDiagnosticsSheet(unit, h, state.demo, state.demoScenarios[unit.id]) { diagnostics = false }
    if (inspectingProfile) ProfileInspectAssignSheet(unit, state, model) { inspectingProfile = false }
    if (practice) PracticeSheet({ practice = false; model.logout() }) { practice = false }
    confirmingRise?.let { rise ->
        WaterSheet(unit.name, renderFor(species.speciesId, today), null, { confirmingRise = null }) { amount ->
            model.recordCareWithUndo(unit.id, "watering", amount, rise.to)
        }
    }
    if (watering) {
        val last = state.careJournal.filter { it.unitId == unit.id && it.kind == "watering" }.maxByOrNull { it.observedAt }?.amountMl
        WaterSheet(unit.name, renderFor(species.speciesId, today), last, { watering = false }) { amount -> model.recordCareWithUndo(unit.id, "watering", amount) }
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
    val (action, reason) = stored?.let { it.action to it.reason } ?: state.demoAdvice[unit.id]?.let { it.action to it.reason } ?: (null to null)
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
            state.explanationBusy -> Text("Memuat saran tersimpan…", style = T.body, color = fg2)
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
            if (word?.tone == Tone.Dry && checkFirst(state, unit.id) == null) CardButton("Catat siram", PhosphorPaths.Drop, if (act) p.onTint else p.tint, if (act) p.tint else p.onTint, onWater)
            if (!state.demo) LinkButton(if (action == null) "Minta saran" else "Kenapa?", fg, onWhy)
        }
        // Practice is marked once per screen, by the Latihan capsule in the header.
    }
}

@Composable private fun CardButton(text: String, path: String, bg: Color, fg: Color, onClick: () -> Unit) {
    Row(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(50)).background(bg).clickable(role = Role.Button) { onClick() }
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
@Composable private fun WaterSheet(unitName: String, render: PlantRender?, last: Double?, onDismiss: () -> Unit, onSave: (Double) -> Unit) {
    val p = palette
    val haptics = rememberHaptics()
    var amount by rememberSaveable { mutableStateOf((last ?: 250.0).toInt().toString()) }
    val actual = waterAmount(amount)
    var valid by rememberSaveable { mutableDoubleStateOf(actual ?: 250.0) }
    var exact by rememberSaveable { mutableStateOf(false) }
    fun edit(text: String) {
        amount = text.take(12)
        waterAmount(amount)?.let { valid = it }
    }
    var saving by remember { mutableStateOf(false) }
    val still = LocalReducedMotion.current
    val color = androidx.compose.animation.animateColorAsState(waterColor(valid, p), Motion.fade(150), label = "Warna air")
    val wash = animateFloatAsState(waterFraction(valid), if (still) snap() else Motion.screen(), label = "Air")
    AgroSheet("Catat siram", onDismiss, expanded = true, closeRequested = saving, surface = Modifier.drawBehind {
        drawRect(p.water, alpha = ((wash.value - .05f) / .95f) * if (p.dark) .20f else .14f)
    }) {
        Text("Takaran untuk $unitName", Modifier.padding(horizontal = 20.dp), style = T.subhead, color = p.secondary)
        PourPot(render, valid, saving) { edit(it.toInt().toString()) }
        if (exact) {
            Group {
                FieldRow("Takaran (mL)", amount, ::edit, "250", keyboard = androidx.compose.ui.text.input.KeyboardType.Decimal,
                    enabled = !saving, error = if (actual == null) "Isi lebih dari 0 hingga 100.000 mL." else null,
                    onIme = { if (actual == null) haptics.reject() else exact = false })
                PlainButton("Gunakan penggaris", { if (actual == null) haptics.reject() else exact = false })
            }
        } else {
            WaterRuler(valid, color, !saving, { exact = true }, header = false) { edit(it.toString()) }
            PlainButton("Ketik takaran", { exact = true }, Modifier.align(Alignment.CenterHorizontally))
        }
        Footnote("Catatan dikirim lima detik setelah disimpan. Sebelum itu masih bisa diurungkan.")
        PrimaryButton("Simpan", { if (!saving && actual != null) { saving = true; onSave(actual) } }, Modifier.padding(horizontal = 16.dp, vertical = 6.dp).fillMaxWidth(), path = PhosphorPaths.Drop, enabled = actual != null && !saving)
    }
}
