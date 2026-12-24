package id.smartagro.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.waitForUpOrCancellation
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.ZoneId
import kotlin.math.abs
import kotlin.math.roundToInt

/** How far a system back gesture has come while Rincian is open; the shell writes it, the glass follows. */
internal val LocalLensBack = staticCompositionLocalOf<MutableFloatState> { mutableFloatStateOf(0f) }

/** Tells the shell which pot's colour the other tabs should sit on. */
internal val LocalPageHolder = staticCompositionLocalOf<(Ground) -> Unit> { {} }

/** Fully there when the pot stands in the middle, gone halfway to the next: two pots' words never lie on each other. */
private fun LensStage.words() = (1f - abs(page.value - page.value.roundToInt()) * 2.6f).coerceIn(0f, 1f)

/**
 * Hari ini and Rincian are one place. On Hari ini the glass is small and shows how wet the soil is now; opened, the same
 * glass widens and the hours of the last day run under the finger. Only [open] differs, so nothing is torn down on the way.
 */
@Composable internal fun PotScreen(state: AppState, model: AgroViewModel, open: Boolean) {
    val now = rememberNow()
    val pots = gardenPots(state, model, now)
    if (pots.isEmpty()) return
    val base = palette
    val still = LocalReducedMotion.current
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val context = LocalContext.current
    val density = LocalDensity.current
    val large = largeText()

    // The pot last looked at; the first time, the one that needs a look most.
    var potId by rememberSaveable { mutableStateOf(state.selectedUnit?.id?.takeIf { open } ?: pickFocus(pots, { it.care }, state.selectedUnit?.id) { it.id }?.id) }
    val index = pots.indexOfFirst { it.id == potId }.coerceAtLeast(0)
    val pot = pots[index]
    val stage = remember { LensStage(index, open) }
    val count by rememberUpdatedState(pots.size)
    val current by rememberUpdatedState(pots)
    LaunchedEffect(index) { if (stage.page.targetValue.roundToInt() != index) stage.toPage(index, still) }

    val unit = state.units.find { it.id == pot.unitId }
    // Live readings arrive for the opened pot only; the shell loads them once the screen says Dashboard.
    LaunchedEffect(open, state.selectedUnit?.id) {
        val opened = state.selectedUnit?.id
        if (open && opened != null && opened != potId && current.any { it.id == opened }) potId = opened
    }
    val back = LocalLensBack.current
    LaunchedEffect(open, still) { back.floatValue = 0f; stage.setOpen(open, still) }
    LaunchedEffect(stage) { snapshotFlow { back.floatValue }.collect { if (it > 0f) stage.closing = it } }
    LaunchedEffect(open, back.floatValue == 0f) { if (open && back.floatValue == 0f && stage.closing > 0f) animate(stage.closing, 0f, animationSpec = Motion.element()) { v, _ -> stage.closing = v } }

    LocalMascotSubject.current?.let { subject -> SideEffect { subject.value = pot.unitId } }
    val reaction = gardenReaction(pots, state.cachedAt != null || !state.catalogLoaded && state.messageIsError)
    LocalGardenReaction.current?.let { target -> SideEffect { target.value = reaction } }

    // The last day of the opened pot, and the hour under the finger.
    val h = pot.health
    val latest = h?.samples?.get(Sensor.Moisture)?.takeIf { h.moisture != null }
    val mine = open && state.selectedUnit?.id == pot.unitId
    val day = remember(pot.id, state.history, latest, mine) { SoilDay(if (mine) state.history else emptyList(), latest) }
    val moment = rememberSoilTime(pot.unitId ?: pot.id, day, pot.moisture)
    LaunchedEffect(open) { if (!open && moment.past) moment.glide(scope, 0f, still) }
    val endMinute = remember(day, now) { (day.end ?: now).atZone(ZoneId.systemDefault()).toLocalTime().toSecondOfDay() / 60 }
    val species = SpeciesCatalog.byCode(pot.species)
    val ref = unit?.let { PotView(state, it).ref } ?: referenceFor(pot.species)
    val again = remember(day, ref, now) { ref?.let { day.dryAt(it.low) }?.let { nextWatering(it, now) } }
    LaunchedEffect(pot.siteId, state.garden) { model.loadSky(pot.siteId) }
    val rain = if (state.demo) practiceRain(pot.name) else rainIn(state.skies[pot.siteId], state.garden?.sites?.find { it.id == pot.siteId }?.placement)
    val wait = rainAdvice(rain, pot.care).takeIf { !pot.awaitingReading }
    fun said(sentence: String) = if (wait != null) wait else if (again == null || pot.awaitingReading || pot.attention != Attention.Fine) sentence else "$sentence $again"

    val levels = pots.map { p ->
        val target = p.moisture?.let { (it / 100).toFloat().coerceIn(0f, 1f) }
        key(p.id) { rememberUpdatedState(target).let { t -> t to animateFloatAsState(target ?: 0f, if (still) snap() else settle(.9f), label = "Air tanah") } }
    }
    // Water stands up from the bottom of the pot each time Hari ini is opened.
    val rising = rememberBuildUp("Air tanah", 1.15f)
    val lens = remember(pots.map { it.id to it.species }, levels.size) {
        pots.mapIndexed { i, p -> LensPot(p.id, PotArt.of(p.species)) {
            val (known, level) = levels[i]
            if (known.value == null) null else if (p.id == potId && (moment.back > 0f || moment.moving)) moment.level.value else level.value * rising.value
        } }
    }

    // Water on its way: the drop, then the wet front, which stays until the sensor tells how much arrived.
    val pending = state.pendingCare?.takeIf { it.unitId == pot.id && it.kind == "watering" }
    val care = remember(state.careJournal, pot.id, now) { if (pot.unitId == null) byHand(state.careJournal, pot, now) else null }
    val waiting = pending != null || pot.awaitingReading
    LaunchedEffect(waiting, pot.id) { if (!waiting && stage.soaking == pot.id && stage.soak.value > 0f && !stage.soak.isRunning) stage.soak.animateTo(0f, if (still) snap() else settle(.9f)) }

    val darkness = animateFloatAsState(if (base.dark) 1f else 0f, if (still) snap() else settle(.5f), label = "Gelap")
    val night = { 1f - plotSky(Math.floorMod(endMinute - moment.back.toInt(), 1440)).daylight }
    val p = remember(base.dark, pot.species) { base.on(PotArt.of(pot.species).ground) }
    val keepPage = LocalPageHolder.current
    SideEffect { keepPage(p.page) }
    val scroll = rememberScrollState()
    LaunchedEffect(open) { if (!open) scroll.animateScrollTo(0, if (still) snap() else Motion.screen()) }
    stage.scroll = { scroll.value }

    var listing by rememberSaveable { mutableStateOf(false) }
    var tools by rememberSaveable { mutableStateOf(false) }
    var chart by rememberSaveable { mutableStateOf<Sensor?>(null) }

    val layerA = if (liquidGlassSupported) rememberLayerBackdrop() else null
    val layerB = if (liquidGlassSupported) rememberLayerBackdrop() else null
    val under = if (layerA != null && layerB != null) rememberCombinedBackdrop(layerA, layerB) else null

    fun turnTo(target: Int, velocity: Float = 0f) {
        val to = target.coerceIn(0, count - 1)
        scope.launch { stage.toPage(to, still, velocity) }
        if (current[to].id == potId) return
        haptics.tick()
        potId = current[to].id
        if (open) state.units.find { it.id == current[to].unitId }?.let(model::selectUnit) ?: model.back()
    }

    CompositionLocalProvider(LocalPalette provides p) {
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val height = constraints.maxHeight.toFloat()
            val width = constraints.maxWidth.toFloat()
            val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val dock = with(density) { (LocalBottomClearance.current.coerceAtLeast(bottom + 84.dp) + 26.dp).toPx() }
            val peek = 60.dp + bottom
            stage.homeRow = height - dock
            val opened by remember(stage) { derivedStateOf { stage.open.value > .02f } }

            fun frame() = with(density) { stage.frame(androidx.compose.ui.geometry.Size(width, height), this.density, lens.map { it.art }) }
            // Pulling the opened page down past its top closes the glass again, under the finger.
            val pull = remember(stage) { object : NestedScrollConnection {
                var settling: Job? = null
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    if (stage.closing <= 0f || available.y >= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
                    val before = stage.closing
                    stage.closing = (before + available.y / (height * .5f)).coerceAtLeast(0f)
                    return Offset(0f, (stage.closing - before) * height * .5f)
                }
                override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                    if (available.y <= 0f || source != NestedScrollSource.UserInput) return Offset.Zero
                    settling?.cancel()
                    stage.closing = (stage.closing + available.y / (height * .5f)).coerceAtMost(1f)
                    return available
                }
                override suspend fun onPreFling(available: Velocity): Velocity {
                    if (stage.closing <= 0f) return Velocity.Zero
                    if (stage.closing > .22f || available.y > 900f * density.density) model.back()
                    else settling = scope.launch { animate(stage.closing, 0f, animationSpec = Motion.element()) { v, _ -> stage.closing = v } }
                    return available
                }
            } }

            Box(Modifier.fillMaxSize().semantics {
                customActions = buildList {
                    if (index < pots.lastIndex) add(CustomAccessibilityAction("Pot berikutnya") { turnTo(index + 1); true })
                    if (index > 0) add(CustomAccessibilityAction("Pot sebelumnya") { turnTo(index - 1); true })
                }
            }.pointerInput(stage, open) {
                var origin = 0f
                horizontalTouch(start = { origin = stage.page.value }, tap = { at ->
                    if (!open) {
                        val f = frame()
                        val box = Rect(f.centre.x - f.half.width, f.centre.y - f.half.height, f.centre.x + f.half.width, f.centre.y + f.half.height)
                        when {
                            box.inflate(10f * density.density).contains(at) || abs(at.x - width / 2) < f.unit && at.y in stage.titleBottom..f.centre.y + f.half.height * 2 -> current[stage.page.value.roundToInt().coerceIn(0, count - 1)].open()
                            at.y in stage.titleBottom..stage.homeRow - stage.rowHeight && at.x < width * .2f -> turnTo(stage.page.value.roundToInt() - 1)
                            at.y in stage.titleBottom..stage.homeRow - stage.rowHeight && at.x > width * .8f -> turnTo(stage.page.value.roundToInt() + 1)
                        }
                    }
                }, end = { speed ->
                    val pages = -speed / frame().apart
                    val from = origin.roundToInt()
                    val target = if (abs(speed) > 500f * density.density) from + (if (speed < 0) 1 else -1) else stage.page.value.roundToInt()
                    turnTo(target.coerceIn(from - 1, from + 1), pages)
                }) { _, delta ->
                    val raw = origin - delta.x / frame().apart
                    val last = count - 1f
                    val eased = if (raw < 0f) raw * .3f else if (raw > last) last + (raw - last) * .3f else raw
                    scope.launch { stage.page.snapTo(eased) }
                }
            }.pointerInput(stage, open) {
                // The glass gives a little under the finger; watched only, so the tap and the swipe above still get it.
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val f = frame()
                    if (open || abs(down.position.x - f.centre.x) > f.half.width || abs(down.position.y - f.centre.y) > f.half.height) return@awaitEachGesture
                    scope.launch { stage.press.animateTo(1f, if (still) snap() else settle(.3f)) }
                    waitForUpOrCancellation()
                    scope.launch { stage.press.animateTo(0f, if (still) snap() else settle(.3f)) }
                }
            }) {
                LensCanvas(lens, stage, { darkness.value }, night, Modifier.fillMaxSize().backdropSource(layerA))

                // Rincian: one screen of glass and hours, then everything else on paper.
                if (opened || open) Column(Modifier.fillMaxSize().backdropSource(layerB).underStatusBar(top).nestedScroll(pull).verticalScroll(scroll, enabled = open)
                    .graphicsLayer { alpha = ((stage.opened - .45f) / .5f).coerceIn(0f, 1f) }) {
                    Box(Modifier.fillMaxWidth().height(with(density) { height.toDp() } - peek), contentAlignment = Alignment.BottomCenter) {
                        Column(Modifier.fillMaxWidth().onPlaced { stage.detailRow = it.positionInParent().y - with(density) { 10.dp.toPx() } }
                            .padding(horizontal = 20.dp).padding(bottom = 14.dp)) {
                            val then = if (moment.past) day.at(moment.minutes.toFloat()) else pot.moisture?.toFloat()
                            val hour = day.end?.takeIf { moment.past }?.let { hourLabel(it.minusSeconds(moment.minutes * 60L), it) } ?: "Sekarang"
                            val sentence = if (moment.past) pastSentence(then, ref, day.watered(moment.minutes.toFloat())) else said(pot.sentence(false))
                            Text(androidx.compose.ui.text.buildAnnotatedString {
                                pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.SemiBold)); append("$hour. "); pop(); append(sentence)
                            }, Modifier.heightIn(min = 46.dp), style = T.body, color = p.ink)
                            if (day.ready) SoilTrack(day, moment, ref, then?.let { "${it.roundToInt()} persen. $sentence" } ?: sentence, Modifier.padding(top = 6.dp))
                            h?.let { Values(it, state.unitHealth?.takeIf { state.careDetailsUnit == pot.unitId }?.volts) { s -> chart = s } }
                        }
                    }
                    if (unit != null) PotPaper(state, model, pot, unit, species, day.ready, ref) { tools = true }
                }

                // The number and the one button travel between their two places.
                Row(Modifier.fillMaxWidth().onSizeChanged { stage.rowHeight = it.height.toFloat() }.graphicsLayer {
                    translationY = lerp(stage.homeRow, stage.detailRow, stage.opened) - size.height - scroll.value
                    alpha = ((translationY - top.toPx() * .5f) / 40.dp.toPx()).coerceIn(0f, 1f)
                }.padding(horizontal = 20.dp), verticalAlignment = Alignment.Bottom) {
                    val shown = if (open && moment.past) day.at(moment.minutes.toFloat())?.toDouble() else pot.moisture
                    BigMoisture(shown, pot, care, large, !moment.moving, Modifier.weight(1f).graphicsLayer { alpha = stage.words() })
                    if (pot.unitId != null || state.cycleCareReady) CompositionLocalProvider(LocalFloatingBackdrop provides if (open) under else layerA) {
                        PourButton(pot, pending, state, model, stage, still, care?.due == true) {
                            if (open && moment.past) moment.glide(scope, 0f, still)
                        }
                    }
                }

                // Hari ini's words.
                Row(Modifier.fillMaxWidth().padding(top = top + 18.dp, start = 20.dp, end = 12.dp).onPlaced { stage.titleBottom = it.positionInParent().y + it.size.height }
                    .graphicsLayer { alpha = (1f - stage.opened * 3f).coerceIn(0f, 1f) }) {
                    Column(Modifier.weight(1f).graphicsLayer { alpha = stage.words() }.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite }) {
                        Text(pot.name, Modifier.semantics { heading() }, style = T.largeTitle.copy(fontSize = capped(34, 1.6f), lineHeight = capped(38, 1.6f)), color = p.ink,
                            maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(if (state.cachedAt != null) "Sedang offline. Bacaan terakhir ${time(state.cachedAt)}." else care?.sentence ?: said(pot.sentence(pots.all { it.attention == Attention.Fine && !it.wet })),
                            Modifier.padding(top = 6.dp, end = 12.dp), style = T.body, color = p.ink)
                        if (state.demo) PracticeCapsule(model::logout, Modifier.padding(top = 10.dp))
                    }
                    if (!open) CompositionLocalProvider(LocalFloatingBackdrop provides layerA) {
                        BarButton(PhosphorPaths.SquaresFour, "Semua pot", { listing = true }, floating = true)
                    }
                }

                // Rincian's way back, in glass over whatever scrolls beneath it.
                if (open) CompositionLocalProvider(LocalFloatingBackdrop provides under) {
                    Box(Modifier.padding(top = top + 6.dp, start = 8.dp).onPlaced { stage.backBottom = it.positionInParent().y + it.size.height }
                        .graphicsLayer { alpha = ((stage.opened - .3f) / .5f).coerceIn(0f, 1f) }) { BackButton(pot.name, model::back, floating = true, spoken = "Hari ini") }
                } else SideEffect { if (stage.backBottom == 0f) stage.backBottom = with(density) { (top + 54.dp).toPx() } }
                if (stage.detailRow == 0f) SideEffect { stage.detailRow = height * .66f }
            }
        }
    }

    CompositionLocalProvider(LocalPalette provides p) {
        if (listing) PotList(state, model, pots, pot.id, { listing = false }) { id -> turnTo(pots.indexOfFirst { it.id == id }) }
        if (tools && unit != null && h != null) ToolSheet(state, model, unit, h) { tools = false }
        chart?.let { s -> ChartSheet(state, model, s, ref) { chart = null } }
    }
}

/** Scrolled content fades out before it reaches the way back, the clock and the signal icons, so no heading sits half hidden. */
private fun Modifier.underStatusBar(top: androidx.compose.ui.unit.Dp) = graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
    .drawWithContent {
        drawContent()
        drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(0f to Color.Transparent, 1f to Color.Black, startY = top.toPx() + 14.dp.toPx(), endY = top.toPx() + 66.dp.toPx()),
            blendMode = androidx.compose.ui.graphics.BlendMode.DstIn)
    }

/** A pot nobody measures: what the person's own notes say about it. */
internal class ByHand(val days: Int?, val due: Boolean, val sentence: String)

internal fun byHand(journal: List<CareEntry>, pot: Pot, now: java.time.Instant, zone: ZoneId = ZoneId.systemDefault()): ByHand {
    val waterings = journal.filter { it.unitId == pot.id && it.kind == "watering" }.map { it.observedAt }
    val today = now.atZone(zone).toLocalDate()
    val last = waterings.maxOrNull()?.atZone(zone)?.toLocalDate()
    val rhythm = waterRhythm(waterings, zone)
    val days = last?.let { java.time.temporal.ChronoUnit.DAYS.between(it, today).toInt().coerceAtLeast(0) }
    return ByHand(days, rhythm != null && !rhythm.next.isAfter(today), when {
        rhythm != null -> rhythmSentence(rhythm, today)
        last == null -> "Belum ada sensor. Catat siraman, lalu Tane mengenali iramanya."
        else -> "Catat terus siramannya, sebentar lagi iramanya terlihat."
    })
}

/** The measured moisture as the loudest thing on the page; a pot without a sensor says how old it is instead. */
@Composable private fun BigMoisture(value: Double?, pot: Pot, care: ByHand?, large: Boolean, roll: Boolean, modifier: Modifier) {
    val p = palette
    val figure = T.figure.copy(fontSize = capped(if (large) 60 else 84, 1.2f), lineHeight = capped(if (large) 52 else 70, 1.2f), fontWeight = FontWeight.SemiBold,
        letterSpacing = androidx.compose.ui.unit.TextUnit(-.06f, androidx.compose.ui.unit.TextUnitType.Em))
    if (pot.unitId == null) Column(modifier.semantics(mergeDescendants = true) { }) {
        Text("${care?.days ?: pot.day ?: 0}", style = figure, color = p.ink)
        Text(if (care?.days != null) "hari sejak disiram" else "hari sejak ditanam", style = T.body, color = p.ink)
    } else Column(modifier.clearAndSetSemantics { contentDescription = value?.let { "${it.roundToInt()} persen lembap" } ?: "Belum ada bacaan lembap" }) {
        if (value == null) Text("–", style = figure, color = p.ink)
        else if (roll) CountingText("Lembap", value, figure, p.ink) { "${it.roundToInt()}%" }
        else Text("${value.roundToInt()}%", style = figure, color = p.ink)
        Text(if (value == null) "belum ada bacaan" else "lembap", style = T.body, color = p.ink)
    }
}

/** Temperature, acidity and battery as plain numbers; a tap on the first two opens their day. */
@OptIn(ExperimentalLayoutApi::class)
@Composable private fun Values(h: Health, deviceVolts: Double?, onOpen: (Sensor) -> Unit) {
    val p = palette
    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        @Composable fun one(label: String, value: String, onClick: (() -> Unit)?) = Row(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp))
            .then(if (onClick == null) Modifier else Modifier.clickable(role = Role.Button, onClickLabel = "Buka grafik $label", onClick = onClick))
            .semantics(mergeDescendants = true) { }, horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, style = T.body, color = p.secondary)
            Text(value, style = T.headline.copy(fontFeatureSettings = "tnum"), color = p.ink)
        }
        h.temperature?.let { one("Suhu", valueWithUnit(Sensor.Temperature, it)) { onOpen(Sensor.Temperature) } }
        h.ph?.let { one("pH", formatValue(Sensor.Ph, it)) { onOpen(Sensor.Ph) } }
        (h.battery?.volts ?: deviceVolts)?.let { one("Baterai", if (it < 3.4) "lemah" else "cukup", null) }
    }
}

/**
 * After a watering the button splits: a solid dot with a check stays (it is done), and what is left of the button turns
 * to glass and offers Urungkan. [show] is off where the big number needs the room.
 */
@Composable private fun DoneDot(done: Boolean, show: Boolean, still: Boolean) {
    val p = palette
    val out by animateFloatAsState(if (done && show) 1f else 0f, if (still) snap() else settle(.55f), label = "Tombol membelah")
    if (out < .01f) return
    Box(Modifier.layout { m, c ->
        val side = 50.dp.roundToPx()
        val placed = m.measure(androidx.compose.ui.unit.Constraints.fixed(side, side))
        val width = ((side + 8.dp.roundToPx()) * out).roundToInt()
        layout(width, side) { placed.place(width - side, 0) } // it comes out from under the button's right end
    }.graphicsLayer { alpha = (out * 1.6f).coerceAtMost(1f); scaleX = .6f + .4f * out; scaleY = scaleX }.background(p.tint, CircleShape).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
        Icon(icon(PhosphorPaths.CheckBold), null, Modifier.size(20.dp), tint = p.onTint)
    }
}

/** What one hold of the button has poured, in mL: a tap is 250, longer is more, never above half a litre. */
internal fun pouredMl(heldMs: Long): Int = if (heldMs < 420) 250 else ((60 + (heldMs - 300) / 1000f * 160).coerceAtMost(500f) / 10).roundToInt() * 10

/**
 * The page's one solid button. A tap records 250 mL; held, it pours for as long as the finger stays and says how much. The
 * drop leaves from here. For five seconds afterwards the same place offers Urungkan.
 */
@Composable private fun PourButton(pot: Pot, pending: PendingCare?, state: AppState, model: AgroViewModel, stage: LensStage, still: Boolean, due: Boolean, before: () -> Unit) {
    val p = palette
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val context = LocalContext.current
    var pouring by remember(pot.id) { mutableIntStateOf(0) }
    // The press lights the button from its middle; held, the light grows with the water, and it lets go once the note is saved.
    val lit = remember(pot.id) { Animatable(0f) }
    fun light(to: Float, ms: Int) { scope.launch { lit.animateTo(to, tween(ms, easing = LinearOutSlowInEasing)) } }
    val undo = pending != null
    val enabled = if (undo) !state.pendingCareSending else !state.busy && state.pendingCare == null
    val thirsty = if (pot.unitId == null) due else pot.attention == Attention.NeedsWater && !pot.awaitingReading
    // Dark and solid only while the pot asks for water: on a good day the button steps back.
    val solid by animateFloatAsState(if (!undo && (thirsty || pouring > 0)) 1f else 0f, if (still) snap() else Motion.element(), label = "Tombol siram")
    val pressed by animateFloatAsState(if (pouring > 0) .965f else 1f, if (still) snap() else Motion.element(), label = "Tekan siram")
    val ink by animateColorAsState(if (solid > .5f) p.onTint else p.ink, Motion.fade(150), label = "Tulisan siram")

    fun save(ml: Int) {
        model.recordCareWithUndo(pot.id, "watering", ml.toDouble())
        scope.launch { lit.animateTo(1f, tween(260, easing = LinearOutSlowInEasing)); delay(420); lit.animateTo(0f, tween(1100, easing = FastOutSlowInEasing)) }
        haptics.success()
    }
    fun drop() {
        before()
        stage.soaking = pot.id
        UiSounds.play(context, UiSounds.Cue.Press)
        if (still) return
        scope.launch { stage.soak.snapTo(0f); stage.drop.snapTo(0f); stage.drop.animateTo(1f, settle(1.05f)); stage.drop.snapTo(0f) }
    }
    fun sink(ml: Int) { scope.launch { if (!still) delay(420); if (stage.soaking == pot.id) stage.soak.animateTo((ml / 520f).coerceIn(.12f, .9f), if (still) snap() else settle(.9f)) } }

    val backdrop = LocalFloatingBackdrop.current
    Row(Modifier.padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
    Box(Modifier.onPlaced { stage.button = Offset(it.positionInParent().x + it.size.width / 2f, stage.rowHeight - it.positionInParent().y - it.size.height / 2f) + (it.parentLayoutCoordinates?.positionInParent()?.let { at -> Offset(at.x, -at.y) } ?: Offset.Zero) }
        .graphicsLayer { val s = pressed * (1f + if (still) 0f else .07f * lit.value); scaleX = s; scaleY = s }
        .drawBehind {
            // What it throws on the scene around it.
            if (lit.value > 0f) scale(1f, size.height * 1.7f / size.width) {
                drawCircle(Brush.radialGradient(0f to WaterLight.copy(alpha = .75f * lit.value), .55f to WaterLight.copy(alpha = .3f * lit.value), 1f to WaterLight.copy(alpha = 0f), center = center, radius = size.width * .82f), size.width * .82f)
            }
        }
        .heightIn(min = 58.dp).widthIn(min = 124.dp)
        // Solid while the pot asks; otherwise clear glass over the scene.
        .then(if (backdrop != null && solid < 1f) Modifier.liquidCapsule(backdrop, p, shadow = 10.dp) else Modifier).clip(CircleShape)
        .drawBehind { drawRect(if (backdrop != null) p.tint.copy(alpha = solid) else lerp(p.cell.copy(alpha = .62f), p.tint, solid)) }
        .drawBehind {
            val k = lit.value
            if (k > 0f) {
                // It opens from the middle: full light there at once, reaching the rim a moment later.
                val core = (k * 2.6f).coerceAtMost(1f)
                val rim = ((k - .3f) / .7f).coerceIn(0f, 1f)
                drawRect(Brush.radialGradient(0f to lerp(WaterLight, Color.White, .6f).copy(alpha = core), .55f to WaterLight.copy(alpha = core), 1f to WaterLight.copy(alpha = rim), center = center, radius = size.width * (.3f + .5f * k)))
            }
        }
        .semantics(mergeDescendants = true) {
            role = Role.Button
            if (!enabled) disabled()
            liveRegion = LiveRegionMode.Polite
            onClick(if (undo) "Urungkan catatan siram" else "Catat 250 mililiter") {
                if (!enabled) return@onClick false
                if (undo) { model.undoCare(); scope.launch { stage.soak.animateTo(0f, if (still) snap() else settle(.6f)) } } else { drop(); save(250); sink(250) }
                true
            }
        }.pointerInput(pot.id, undo, enabled) {
            if (!enabled) return@pointerInput
            awaitEachGesture {
                awaitFirstDown().consume()
                if (undo) {
                    if (waitForUpOrCancellation() != null) { model.undoCare(); scope.launch { stage.soak.animateTo(0f, settle(.6f)) } }
                    return@awaitEachGesture
                }
                val start = System.currentTimeMillis()
                pouring = 60
                drop()
                scope.launch { lit.animateTo(.5f, tween(200, easing = LinearOutSlowInEasing)); lit.animateTo(.92f, tween(2600, easing = LinearEasing)) }
                val counting = scope.launch {
                    var notch = 0
                    while (true) {
                        delay(50)
                        val held = System.currentTimeMillis() - start
                        if (held < 420) continue
                        pouring = pouredMl(held)
                        if (stage.drop.value > .7f || held > 900) stage.soak.snapTo(lerp(stage.soak.value, (pouring / 520f).coerceIn(.12f, .9f), .18f))
                        if (pouring / 100 != notch) { notch = pouring / 100; haptics.tick() }
                    }
                }
                val up = waitForUpOrCancellation()
                counting.cancel()
                val ml = pouredMl(System.currentTimeMillis() - start)
                pouring = 0
                if (up != null) { save(ml); sink(ml) } else { light(0f, 400); scope.launch { stage.soak.animateTo(0f, settle(.6f)) } }
            }
        }, contentAlignment = Alignment.Center) {
        val label = when {
            pouring > 60 -> "$pouring mL"
            state.pendingCareSending && undo -> "Menyimpan"
            undo -> "Urungkan"
            pot.awaitingReading -> "Siram lagi"
            else -> "Siram"
        }
        Row(Modifier.padding(horizontal = 22.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            if (label == "Siram") Icon(icon(PhosphorPaths.DropFill), null, Modifier.size(20.dp), tint = lerp(ink, WaterDeep, (lit.value * 2.6f).coerceAtMost(1f)))
            Text(label, style = T.headline.copy(fontSize = capped(18), fontFeatureSettings = "tnum"), color = lerp(if (enabled || pouring > 0) ink else p.tertiary, WaterDeep, (lit.value * 2.6f).coerceAtMost(1f)), maxLines = 1)
        }
    }
    DoneDot(undo, !largeText(), still)
    }
}

/** Everything about the opened pot that is not the soil right now, on one sheet of paper under the glass. */
@Composable private fun PotPaper(state: AppState, model: AgroViewModel, pot: Pot, unit: PlantUnit, species: SpeciesSpec?, ready: Boolean, ref: Reference?, onTools: () -> Unit) {
    val p = palette
    LaunchedEffect(unit.id, state.demo, state.email) {
        if (!state.demo && state.email.isNotBlank()) {
            if (!state.careLoaded || state.careUnitId != unit.id) model.loadCareJournal(unit.id)
            model.loadCareDetails(unit.id)
        }
    }
    val cycle = state.garden?.plants?.firstOrNull { it.unitId == unit.id && it.endedOn == null }
    val now = rememberNow()
    val journal = remember(state.careJournal, state.demo, unit.id, now) { shownJournal(state, now).filter { it.unitId == unit.id }.sortedByDescending { it.observedAt } }
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp)).background(p.cell).padding(top = 20.dp)
        .padding(bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 28.dp)) {
        Text(listOfNotNull(pot.day?.let { "Hari ke-$it" }, species?.let { s -> pot.day?.let { phaseAt(s.phases, it) } }).joinToString(", ").ifEmpty { "Perawatan" },
            Modifier.padding(horizontal = 20.dp).semantics { heading() }, style = T.title3, color = p.ink)
        if (!ready) Text(if (state.demo || state.historyLoaded) "Belum cukup bacaan untuk melihat jam sebelumnya." else "Memuat 24 jam terakhir…",
            Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = T.subhead, color = p.secondary)
        if (species?.curated == false) {
            val (summary, last) = remember(species.name, state.history, journal) { ObservationEngine.fromHistory(species.name, state.history, journal) }
            ModeBelajarCard(species.name, summary, last, state.busy) { picked -> logLearningCheck(model, unit.id, picked) }
        }
        LaunchedEffect(unit.id) { if (state.soilMonth?.unitId != unit.id) model.loadSoilMonth(unit.id, java.time.YearMonth.now()) }
        Spacer(Modifier.height(18.dp))
        SoilCalendar(state.soilMonth?.takeIf { it.unitId == unit.id }, PotArt.of(pot.species), ref, cycle?.plantedOn) { model.loadSoilMonth(unit.id, it) }
        Spacer(Modifier.height(14.dp))
        if (journal.isEmpty()) Text("Belum ada catatan. Tekan Siram saat Anda menyiram.", Modifier.padding(horizontal = 20.dp, vertical = 6.dp), style = T.body, color = p.secondary)
        journal.take(3).forEach { JournalRow(it, withDay = true) }
        if (journal.size > 3) Cell("Lihat semua catatan", onClick = { model.openHistoryFor(unit, Sensor.Moisture) })
        Spacer(Modifier.height(14.dp))
        if (cycle != null) Cell("Tanaman ini", subtitle = "Panduan fase, ganti, atau selesaikan", glyph = PhosphorPaths.Leaf, onClick = { model.openGardenFromDetail(cycle) })
        Cell("Alat", subtitle = "Baterai, sensor, dan nama pot", glyph = PhosphorPaths.SlidersHorizontal, onClick = onTools)
    }
}

/** Every pot by where it stands, and the places that are still empty. */
@Composable private fun PotList(state: AppState, model: AgroViewModel, pots: List<Pot>, shown: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val p = palette
    var leaving by remember { mutableStateOf(false) }
    var planting by rememberSaveable { mutableStateOf<String?>(null) }
    var creating by remember { mutableStateOf<Product?>(null) }
    AgroSheet("Semua pot", onDismiss, closeRequested = leaving) {
        val sites = state.garden?.sites.orEmpty()
        val groups = sites.map { it.name to pots.filter { pot -> pot.siteId == it.id } } + ("Pot lainnya" to pots.filter { pot -> sites.none { it.id == pot.siteId } })
        val filled = groups.filter { it.second.isNotEmpty() }
        filled.forEach { (name, group) ->
            if (filled.size > 1) SectionTitle(name)
            group.forEach { pot ->
                Row(Modifier.fillMaxWidth().heightIn(min = 76.dp).clickable(role = Role.Button) { onPick(pot.id); leaving = true }
                    .semantics(mergeDescendants = true) { selected = pot.id == shown }.padding(horizontal = 20.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    SmallPot(pot.species, Modifier.size(54.dp, 64.dp))
                    Column(Modifier.weight(1f)) {
                        Text(pot.name, style = T.headline, color = p.ink)
                        Text(pot.words, style = T.subhead, color = toneOf(pot))
                    }
                    pot.moisture?.let { Text("${it.roundToInt()}%", style = T.title2.copy(fontFeatureSettings = "tnum"), color = p.ink) }
                }
            }
        }
        val garden = state.garden
        val empty = garden?.slots.orEmpty().filter { slot -> garden?.plants.orEmpty().none { it.slotId == slot.id && it.endedOn == null } }
        empty.forEach { slot ->
            Cell(slot.name, subtitle = "Masih kosong. Ketuk untuk menanam", glyph = PhosphorPaths.PlusBold, enabled = !state.busy, onClick = { planting = slot.id })
        }
        state.products.filter { product -> state.units.none { it.productId == product.id } }.forEach { product ->
            Cell(product.label, subtitle = "Alat ini belum dipasang di pot", glyph = PhosphorPaths.PlusBold, enabled = !state.busy,
                onClick = { if (state.demo) model.select(product) else creating = product })
        }
        if (!state.demo) Cell(if (state.busy) "Memperbarui…" else "Perbarui sekarang", subtitle = state.updatedAt?.let { "Terakhir ${time(it)}" }, glyph = PhosphorPaths.ArrowsClockwise, enabled = !state.busy, chevron = false, onClick = model::refreshCurrent)
        Spacer(Modifier.height(12.dp))
    }
    state.garden?.slots?.find { it.id == planting }?.let { slot -> PlantSlotSheet(slot, state, model) { planting = null } }
    creating?.let { product -> CreateUnitSheet(product, state, model) { creating = null } }
}

/** Battery, sensors, calibration, name and pinning: one place instead of five sections. */
@Composable private fun ToolSheet(state: AppState, model: AgroViewModel, unit: PlantUnit, h: Health, onDismiss: () -> Unit) {
    val p = palette
    var renaming by rememberSaveable { mutableStateOf(false) }
    var diagnostics by rememberSaveable { mutableStateOf(false) }
    var profile by rememberSaveable { mutableStateOf(false) }
    val device = state.unitHealth?.takeIf { state.careDetailsUnit == unit.id }
    AgroSheet("Alat", onDismiss) {
        state.deviceIssues.filter { it.unitId == unit.id && !state.demo }.forEach { issue ->
            val (title, hint) = deviceIssueLabel(issue)
            Cell(title, subtitle = hint, glyph = PhosphorPaths.WarningFill, glyphColor = p.warn, chevron = false)
        }
        if (!state.demo && "energy_deficit" in state.overviews.find { it.id == unit.id }?.alerts.orEmpty())
            Cell("Panel surya kurang cahaya", subtitle = "Pemakaian sehari terakhir lebih besar dari hasil panel. Arahkan panel ke matahari.", glyph = PhosphorPaths.WarningFill, glyphColor = p.warn, chevron = false)
        if (device != null) BatteryEstimate(device.daysLeft, h.battery?.volts ?: device.volts)
        else h.battery?.volts?.let { Cell("Baterai", value = if (it < 3.4) "Lemah" else "Cukup", chevron = false) }
        device?.let {
            Cell("Kiriman terlambat", value = "${it.gaps} kali minggu ini", chevron = false)
            Cell("Kalibrasi kelembapan", value = it.moistureAt?.let(::time) ?: "Belum", chevron = false)
            Cell("Kalibrasi pH", value = it.phAt?.let(::time) ?: "Belum", chevron = false)
        }
        Cell("Periksa sensor", onClick = { diagnostics = true })
        if (!state.demo) Cell("Acuan perawatan", value = unit.profileVersion?.let { "versi $it" }, onClick = { profile = true })
        Cell("Ubah nama pot", onClick = { renaming = true })
        ToggleCell("Tampil di bilah atas HP", state.islandUnitId == unit.id, { model.setIslandPin(unit.id, it) }, subtitle = "Matikan agar Tane memilih pot yang paling haus.",
            enabled = Appearance.island && (state.demo || state.cachedAt == null && !state.busy))
        Spacer(Modifier.height(12.dp))
    }
    if (renaming) RenameSheet(unit.name, state.busy, { renaming = false }) { model.renameUnit(it); renaming = false }
    if (diagnostics) SensorDiagnosticsSheet(unit, h, state.demo, state.demoScenarios[unit.id]) { diagnostics = false }
    if (profile) ProfileInspectAssignSheet(unit, state, model) { profile = false }
}
