package id.smartagro.app

import androidx.compose.animation.core.*
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.pulltorefresh.*
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.text.style.TextAlign
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.Image
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

private class PlantCard(val unit: PlantUnit, val species: SpeciesSpec, val day: Int?, val ref: Reference?, val health: Health) {
    val word = moistureWord(health.moisture, ref)
}

/**
 * One pot on Hari ini (a sensor pot, or a garden plant without a device), with the words its focus card and its row share.
 * A garden plant has no readings ([unitId] null), so it never asks for water by itself.
 */
internal class Pot(val id: String, val name: String, val siteId: String?, val care: PotCare,
                  val moisture: Double?, val at: Instant?, val species: Int, val day: Int?, val unitId: String?, val health: Health?, val awaitingReading: Boolean = false,
                  val open: () -> Unit) {
    val attention get() = care.attention
    val wet get() = care.wet
    val words = when {
        unitId == null -> "Tanpa sensor"
        awaitingReading -> "Siram dicatat"
        else -> statusWords(attention, wet, care.check)
    }
}

private fun Pot.sentence(allFine: Boolean) = when {
    unitId == null -> "Catat siraman di jurnal tanaman."
    awaitingReading -> "Tunggu bacaan berikutnya."
    else -> statusSentence(attention, wet, allFine, at?.let { time(it) }, care.check)
}

@Composable private fun toneOf(pot: Pot): Color = palette.let { p ->
    when {
        pot.unitId == null -> p.secondary
        pot.awaitingReading -> p.okInk // "Siram dicatat" is a confirmation, not a dry warning.
        pot.attention == Attention.NeedsWater -> p.dryInk
        pot.attention == Attention.Fine -> if (pot.wet) p.wetInk else p.okInk
        else -> p.secondary
    }
}

internal val DAY = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.forLanguageTag("id-ID"))

internal fun pullDistance(fingerDp: Float) = (fingerDp * .5f).coerceIn(0f, 120f)
internal fun pullProgress(distanceDp: Float) = (distanceDp / 72f).coerceIn(0f, 1f)

// ponytail: use a native 72 dp box threshold once Material adds it. Material 1.4 exposes the threshold on the modifier only. Its box sends the damped fraction
// and calls animateToHidden on every release, including pulls below its own 80 dp threshold.
@OptIn(ExperimentalMaterial3Api::class)
internal class HomePull(val still: Boolean, val tick: () -> Unit, val reload: () -> Unit) : PullToRefreshState {
    private val distance = Animatable(0f)
    private var ticked = false
    var loading by mutableStateOf(false)
    fun refresh() {
        if (loading) return
        loading = true
        reload()
    }
    override val distanceFraction get() = distance.value / PullToRefreshDefaults.PositionalThreshold.value
    override val isAnimating get() = distance.isRunning
    val dp get() = distance.value
    override suspend fun snapTo(targetValue: Float) {
        if (loading) return
        val next = pullDistance(targetValue * PullToRefreshDefaults.PositionalThreshold.value * 2f)
        distance.snapTo(next)
        if (!ticked && pullProgress(next) == 1f) { ticked = true; tick() }
        if (next == 0f) ticked = false
    }
    // The box calls these on every fling too, and suspends the fling until they return: a tween from 0 to 0 still
    // runs its full 300 ms, which froze the list for that long after each swipe. Return at once when already there.
    override suspend fun animateToThreshold() {
        if (distance.value == 72f) return
        distance.animateTo(72f, tween(if (still) Motion.REDUCED_FADE else 220, easing = Motion.EaseOut))
    }
    override suspend fun animateToHidden() {
        if (ticked && pullProgress(dp) == 1f) refresh()
        ticked = false
        if (!loading && distance.value != 0f) distance.animateTo(0f, tween(if (still) Motion.REDUCED_FADE else 300, easing = Motion.EaseOut))
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable private fun BoxScope.PullHat(pull: HomePull) {
    val tint = palette.tint
    val breath = remember { Animatable(1f) }
    LaunchedEffect(pull.loading) {
        if (pull.loading && !pull.still) breath.animateTo(.97f, infiniteRepeatable(tween(1200, easing = FastOutSlowInEasing), RepeatMode.Reverse))
        else breath.animateTo(1f, Motion.fade(Motion.REDUCED_FADE))
    }
    val top = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    Spacer(Modifier.align(Alignment.TopCenter).padding(top = top).size(48.dp, 36.dp)
        .graphicsLayer {
            val progress = pullProgress(pull.dp)
            alpha = if (pull.still) progress else (progress * 4f).coerceAtMost(1f)
            translationY = if (pull.still) 0f else (pull.dp * .5f).dp.toPx()
            scaleX = breath.value
            scaleY = scaleX
        }.drawWithCache {
            val hat = PathParser().parsePathString(MARK_FILL.substringBefore('Z') + "Z").toPath()
            val measure = PathMeasure().apply { setPath(hat, true) }
            val line = Path()
            val stroke = Stroke(8f, cap = StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
            val scale = size.width / (MARK_W + 16f)
            onDrawBehind {
                line.rewind()
                measure.getSegment(0f, measure.length * (if (pull.still) 1f else pullProgress(pull.dp)), line, true)
                withTransform({ scale(scale, scale, Offset.Zero); translate(8f, -6f) }) { drawPath(line, tint, style = stroke) }
            }
        })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun PlantsHome(state: AppState, model: AgroViewModel, streakAnchor: MutableState<LayoutCoordinates?> = remember { mutableStateOf(null) }) {
    val now = rememberNow()
    var plantingSlotId by rememberSaveable { mutableStateOf<String?>(null) }
    var creatingForProduct by remember { mutableStateOf<Product?>(null) }
    var practice by rememberSaveable { mutableStateOf(false) }
    val cycles = state.garden?.plants.orEmpty().filter { it.endedOn == null }
    val sites = state.garden?.sites.orEmpty()
    val healths = state.units.associate { it.id to health(state, it, now) }
    val cards = state.units.map { u ->
        val cycle = cycles.firstOrNull { it.unitId == u.id }
        val species = cycle?.let { SpeciesCatalog.byCode(it.species) } ?: SpeciesCatalog.ofCrop(u.crop)
        val day = cycle?.let { ChronoUnit.DAYS.between(it.plantedOn, LocalDate.now()).toInt().coerceAtLeast(0) } ?: practiceDay(u.id).takeIf { state.demo }
        val carePlant = state.carePlants.firstOrNull { it.unitId == u.id }
        PlantCard(u, species, day, liveReferenceFor(species, carePlant, state.demo), healths.getValue(u.id))
    }
    val pots = cards.map { c ->
        val care = potCare(state, c.unit, c.health, c.ref, now)
        Pot(c.unit.id, c.unit.name, cycles.firstOrNull { it.unitId == c.unit.id }?.siteId, care,
            c.health.moisture, c.health.samples[Sensor.Moisture]?.at,
            c.species.speciesId, c.day, c.unit.id, c.health,
            care.attention == Attention.NeedsWater && waitsForReading(state, c.unit.id, now)) { model.openUnit(c.unit) }
    } + cycles.filter { plant -> state.units.none { it.id == plant.unitId } }.map { plant ->
        Pot("cycle-${plant.id}", plant.name, plant.siteId, PotCare(Attention.Fine, false), null, null, plant.species,
            ChronoUnit.DAYS.between(plant.plantedOn, LocalDate.now()).toInt().coerceAtLeast(0), null, null) { model.openGarden(plant) }
    }
    val peek = rememberSaveable(saver = androidx.compose.runtime.saveable.Saver<PeekState, String>(
        save = { it.source?.id }, restore = { id ->
            PeekState().apply { source = pots.find { it.id == id }; restored = true }
        }
    )) { PeekState() }
    val reaction = gardenReaction(pots, state.cachedAt != null || !state.catalogLoaded && state.messageIsError)
    LocalGardenReaction.current?.let { target -> SideEffect { target.value = reaction } }
    val allFine = pots.all { it.attention == Attention.Fine && !it.wet }
    val focus = pickFocus(pots, { it.care }, state.selectedUnit?.id) { it.id }
    // The focus pot's recent moisture, when its readings are loaded (it is the pot last opened); never a made-up line.
    val trace = focus?.unitId?.takeIf { it == state.selectedUnit?.id }?.let { dayTrace(state.history) }

    val loadingSince = model.overviewLoadingSince
    val local = now.atZone(ZoneId.systemDefault())
    val streak = remember(state.careJournal, state.demo, state.units, local.toLocalDate(), local.zone) {
        careStreak(shownJournal(state, now), local.toLocalDate(), local.zone)
    }
    // Hari ini opens with the day, not a section name; the brand mark is where the launch mark lands, and a toy after.
    // No search and no folders here (spec 2026-12-05): the pots are few enough to read, grouped by where they stand.
    val host = PeekHost(peek, state, model)
    val still = LocalReducedMotion.current
    val haptics = rememberHaptics()
    val context = LocalContext.current
    val pull = remember(still, model) {
        HomePull(still, { haptics.tick(); UiSounds.play(context, UiSounds.Cue.Pull) }) {
            if (model.overviewLoadingSince == null) model.refreshCurrent()
        }
    }
    val refreshing = pull.loading
    LaunchedEffect(refreshing) {
        if (refreshing) {
            delay(300)
            snapshotFlow { model.state.busy || model.overviewLoadingSince != null }.first { !it }
            pull.loading = false
        }
    }
    PullToRefreshBox(refreshing, pull::refresh, Modifier.fillMaxSize(), state = pull, indicator = { PullHat(pull) }) {
        TitledScreen(DAY.format(local),
            listModifier = Modifier.graphicsLayer { if (!still) translationY = pull.dp.dp.toPx() }, scrollingHeaderOnly = true,
            leading = { BrandMark(Modifier.width(34.dp).nagiSeat("brand", aroundMark = true).leafPlay()) },
            // The wallet's quiet door (section 14): the Sinar balance beside the title once the program is on for the account.
            accessory = if (state.demo && streak.current > 0) null else if (state.demo) ({ PracticeCapsule({ practice = true }) })
                else state.rewardBalance?.takeIf { it.active }?.let { b -> { SinarCapsule(b.available, { model.navigate(Screen.Rewards) }) } }, actions = {
            if (loadingSince == null) RefreshAction(state, model)
        }) {
            if (streak.current > 0) item(key = "streak") {
                FlowRow(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    StreakCapsule(streak, streakAnchor)
                    if (state.demo) PracticeCapsule({ practice = true })
                }
            }
            val failed = !state.catalogLoaded && state.messageIsError && pots.isEmpty() && loadingSince == null
            if (!failed && !(state.cachedAt != null && state.message == CONNECTION_ERROR)) notices(state)
            if (failed) item(key = "load-error") {
                EmptyState("Kebun belum dimuat", "Periksa koneksi lalu coba lagi.", "Coba lagi", image = R.drawable.art_galat, onAction = pull::refresh)
            }
            state.cachedAt?.let { at -> item(key = "offline-time") {
                Row(Modifier.padding(horizontal = 16.dp).fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(palette.cell)
                    .padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Image(painterResource(R.drawable.art_luring), null, Modifier.size(28.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Offline · Terakhir diperbarui ${time(at)}", style = T.footnote, color = palette.secondary)
                        PlainButton("Coba lagi", pull::refresh, enabled = !refreshing && !state.busy)
                    }
                }
            } }
            // Loading: what was saved stays on screen with its own "Diukur … lalu"; only an empty screen says it is loading.
            if (state.cachedAt == null && !state.demo && pots.isNotEmpty()) item(key = "overview-loading") {
                val note = if (loadingSince != null) "Memperbarui…" else state.updatedAt?.let { "Diperbarui ${time(it)}" }.orEmpty()
                AnimatedContent(note, transitionSpec = { calm(150).using(null) }, label = "Pembaruan") { Footnote(it) }
            }
            if (focus != null || loadingSince != null) item(key = "focus") {
                LoadingContent(focus == null, "Memuat kondisi kebun…", shapes = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Panel {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                    Placeholder(Modifier.fillMaxWidth(.8f).height(22.dp))
                                    Placeholder(Modifier.fillMaxWidth(.55f).height(14.dp))
                                    Placeholder(Modifier.fillMaxWidth(.85f).height(52.dp))
                                }
                                Placeholder(Modifier.size(132.dp, 156.dp))
                            }
                            Placeholder(Modifier.fillMaxWidth(.9f).height(18.dp))
                            Placeholder(Modifier.padding(top = 16.dp).fillMaxWidth(.55f).height(14.dp))
                        }
                        Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            repeat(2) {
                                Column(Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(palette.cell).padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Placeholder(Modifier.fillMaxWidth().height(118.dp))
                                    Placeholder(Modifier.fillMaxWidth(.85f).height(16.dp))
                                    Placeholder(Modifier.fillMaxWidth(.6f).height(14.dp))
                                }
                            }
                        }
                    }
                }) {
                    if (focus == null) return@LoadingContent
                    val pending = state.pendingCare?.takeIf { it.unitId == focus.unitId && it.kind == "watering" }
                    val measured = when {
                        pending != null || focus.awaitingReading -> "Siram dicatat"
                        focus.unitId == null -> "Belum ada sensor di pot ini"
                        focus.at == null -> "Menunggu kabar pertama"
                        else -> "Diukur " + ago(focus.at, now).replaceFirstChar { it.lowercase() }
                    }
                    val sentence = focus.sentence(allFine)
                    // The floating Nagi talks about this pot while Hari ini is open.
                    LocalMascotSubject.current?.let { subject -> SideEffect { subject.value = focus.unitId } }
                    CompositionLocalProvider(LocalPeek provides host) {
                        FocusCard(focus, sites.find { it.id == focus.siteId }?.name, sentence, measured, trace,
                            watering = pending != null, zoomKey = focus.unitId?.let { "unit-$it" }, onOpen = focus.open) {
                            if (focus.unitId != null && (pending != null ||
                                    focus.attention == Attention.NeedsWater && focus.care.check == null && !focus.awaitingReading)) {
                                WateringButton(focus.unitId, pending, state, model)
                            }
                        }
                    }
                }
            }
            // The other pots, by where they stand; pots without a place are "Pot saya". The focus pot is not repeated, and a
            // place with nothing left to list does not show.
            // Pots that need a look come first; the rest keep their own order, so tiles do not shuffle with every reading.
            val rest = pots.filter { it !== focus }.sortedWith(compareBy(urgency) { if (it.awaitingReading) PotCare(Attention.Fine, false) else it.care })
            val groups = sites.map { site -> "site-${site.id}" to (site.name to rest.filter { it.siteId == site.id }) } +
                ("mine" to ("Pot saya" to rest.filter { pot -> sites.none { it.id == pot.siteId } }))
            groups.filter { (_, group) -> group.second.isNotEmpty() }.forEach { (key, group) ->
                item(key = key) {
                    SectionTitle(group.first)
                    CompositionLocalProvider(LocalPeek provides host) {
                        if (largeText()) Group(inset = 60.dp) { group.second.forEach { pot -> PotRow(pot) } }
                        else PotTiles(group.second)
                    }
                }
            }
            state.garden?.let { garden ->
                val openSlots = garden.slots.filter { slot -> garden.plants.none { it.slotId == slot.id && it.endedOn == null } }
                if (openSlots.isNotEmpty()) item(key = "empty-slots") {
                    SectionTitle("Zona siap ditanami")
                    Group {
                        openSlots.forEach { slot ->
                            val siteName = garden.sites.find { it.id == slot.siteId }?.name.orEmpty()
                            Cell(slot.name, subtitle = "$siteName · Ketuk untuk mulai tanam", glyph = PhosphorPaths.PlusBold, glyphColor = palette.tint,
                                enabled = !state.busy, onClick = { plantingSlotId = slot.id })
                        }
                    }
                } else if (garden.emptySlots > 0) item { Footnote("${garden.emptySlots} zona belum ditanami.") }
            }

            val deviceAlerts = if (state.demo) emptyList() else buildList {
                state.deviceIssues.forEach { issue ->
                    val unit = state.units.find { it.id == issue.unitId } ?: return@forEach
                    val (title, hint) = deviceIssueLabel(issue)
                    add(Triple("${unit.name} · $title", hint, unit))
                }
                state.overviews.forEach { ov ->
                    if ("energy_deficit" in ov.alerts) {
                        val unit = state.units.find { it.id == ov.id } ?: return@forEach
                        add(Triple("${unit.name} · Beban melebihi panen surya", "Cek arah panel surya atau kurangi beban di pot ini.", unit))
                    }
                }
            }
            if (deviceAlerts.isNotEmpty()) item(key = "device-issues") {
                SectionTitle("Perhatian perangkat")
                Group {
                    deviceAlerts.forEach { (title, hint, unit) ->
                        Cell(title, subtitle = hint, glyph = PhosphorPaths.WarningFill, glyphColor = palette.warn,
                            onClick = { model.openUnit(unit) })
                    }
                }
            }
            val bare = state.products.filter { product -> state.units.none { it.productId == product.id } }
            if (bare.isNotEmpty()) item(key = "bare") {
                SectionTitle("Produk tanpa tanaman")
                Group {
                    bare.forEach { product ->
                        Cell(
                            "${product.label} · ${product.serial}",
                            subtitle = if (state.demo) "Belum ada tanaman" else "Belum ada unit sensor · Ketuk untuk membuat",
                            glyph = PhosphorPaths.PlusBold,
                            glyphColor = palette.tint,
                            enabled = !state.busy,
                            onClick = { if (state.demo) model.select(product) else creatingForProduct = product },
                        )
                    }
                }
            }
            if (pots.isEmpty() && state.products.isEmpty() && state.garden?.slots.isNullOrEmpty() && state.catalogLoaded && !state.busy) item(key = "empty") {
                EmptyState("Siapkan pot pertama", "Hubungkan pot Tane, atau catat tanaman di kebun tanpa sensor.",
                    if (state.demo) "Akhiri latihan" else "Hubungkan pot", image = R.drawable.art_kosong_pot) { if (state.demo) model.logout() else model.navigate(Screen.ManageProducts) }
            }
        }
    }

    peek.source?.let { source ->
        val pot = pots.firstOrNull { it.id == source.id } ?: source
        PotPeek(host, pot, pot.sentence(allFine))
    }

    state.garden?.slots?.find { it.id == plantingSlotId }?.let { slot -> PlantSlotSheet(slot, state, model) { plantingSlotId = null } }
    creatingForProduct?.let { prod -> CreateUnitSheet(prod, state, model) { creatingForProduct = null } }
    if (practice) PracticeSheet({ practice = false; model.logout() }) { practice = false }
}

/**
 * The pot that needs a look first, on a small stage: its name, place and moisture on the left; the plant on the right, a
 * render in a soft light that sways in a light breeze and leans when brushed sideways. Under it one plain sentence (which
 * carries the state; no small status label above the name), its temperature and pH, its recent moisture as thin bars when
 * the readings are loaded, and at most one action. A tap on the card opens the pot. Nagi floats over the tab bar instead
 * of standing here (owner, 2026-12-06): on the card nothing told that he could be tapped.
 */
private fun Modifier.plantGlass(p: Palette, shape: RoundedCornerShape): Modifier {
    val surface = if (p.dark) listOf(Color(0xFF46674C), Color(0xFF2B4D38), Color(0xFF142F24))
        else listOf(Color(0xFFE9F2DB), Color(0xFFD2E3C9), Color(0xFFC1D6C2))
    val edge = Brush.linearGradient(listOf(Color.White.copy(alpha = if (p.dark) .42f else .90f),
        Color.Transparent, p.tint.copy(alpha = .28f)))
    return shadow(7.dp, shape, clip = false).clip(shape)
        .background(Brush.linearGradient(surface)).border(1.dp, edge, shape)

}

@Composable private fun FocusCard(pot: Pot, place: String?, sentence: String, measured: String, trace: DayTrace?, zoomKey: String?, watering: Boolean,
                                  onOpen: () -> Unit, action: @Composable RowScope.() -> Unit) {
    val p = palette
    val shape = RoundedCornerShape(28.dp)
    val compact = LocalDensity.current.fontScale > 1.35f || LocalWindowInfo.current.containerSize.width < with(LocalDensity.current) { 380.dp.roundToPx() }
    val render = renderFor(pot.species, pot.day)
    val sway = rememberSway()
    val plantWidth = if (compact) 132.dp else 168.dp
    val glow = p.soft
    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).arrive()
        .then(if (zoomKey == null) Modifier else Modifier.zoom(zoomKey))
        .potHold(pot).plantGlass(p, shape).clickable(role = Role.Button, onClickLabel = "Buka pot", onClick = onOpen)) {
        Box(Modifier.fillMaxWidth().background(Brush.horizontalGradient(listOf(
            p.tint.copy(alpha = .20f), glow, p.tint.copy(alpha = .08f)
        ))).drawBehind {
            val center = Offset(size.width * .5f, size.height * .78f)
            val radius = size.height * .83f
            drawCircle(Brush.radialGradient(listOf(p.tint.copy(alpha = .35f), Color.Transparent), center, radius), radius, center)
            drawOval(p.shadow, Offset(size.width * .27f, size.height - 12.dp.toPx()),
                Size(size.width * .46f, 8.dp.toPx()))
        }) {
            key(pot.id) {
                Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp)
                    .size(plantWidth).moisturePool(pot.moisture, watering).floatingLeaf(pot.moisture, watering))
            }
            val plant = Modifier.align(Alignment.BottomCenter).width(plantWidth).height(plantWidth * 1.18f)
                .nagiInterest("pot-${pot.id}")
            // The same cut-open pot Rincian shows, so the card and the screen it grows into are one object.
            if (render != null && pot.moisture != null) key(pot.id) {
                FocusPot(render, plant.brushes(sway, tap = false), sway, pot.moisture, referenceFor(pot.species)?.low, watering)
            } else if (render != null) PlantStage(render, plant.brushes(sway, tap = false), sway, breeze = true,
                dryness = referenceFor(pot.species)?.let { r -> pot.moisture?.let { m -> ((r.low + 10 - m) / 20).toFloat().coerceIn(0f, 1f) } } ?: 0f)
            else PlantScene(plant, onion = pot.species == 2, speciesId = pot.species, day = pot.day, moisture = pot.moisture, cutaway = true)
        }
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 14.dp)) {
            Text(pot.name, Modifier.semantics { heading() }, style = T.title1, color = p.ink)
            place?.let { Text(it, style = T.subhead, color = p.secondary) }
            if (pot.unitId != null) RollingPercent(pot.moisture)
        }
        Text(sentence, Modifier.padding(horizontal = 20.dp), style = T.body, color = p.ink)
        val h = pot.health
        if (h != null && (h.temperature != null || h.ph != null)) {
            @OptIn(ExperimentalLayoutApi::class)
            FlowRow(Modifier.padding(horizontal = 20.dp).padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)) {
                h.temperature?.let { ReadingChip(PhosphorPaths.Thermometer, valueWithUnit(Sensor.Temperature, it), sensorColor(Sensor.Temperature), "Suhu tanah") }
                h.ph?.let { ReadingChip(PhosphorPaths.Flask, valueWithUnit(Sensor.Ph, it), sensorColor(Sensor.Ph), "Keasaman tanah") }
            }
        }
        trace?.let { DayBars(it, toneOf(pot), Modifier.padding(horizontal = 20.dp).padding(top = 14.dp)) }
        if (largeText()) Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(top = 6.dp, bottom = 16.dp)) {
            Text(measured, style = T.footnote, color = p.secondary)
            Row(Modifier.align(Alignment.End).padding(top = 12.dp), content = action)
        } else Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 20.dp).padding(top = 12.dp, bottom = 16.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Text(measured, Modifier.weight(1f), style = T.footnote, color = p.secondary)
            action()
        }
    }
}

/** The water shown in the soil, 0..1. An [impact] (0..1) displaces it only briefly; it is never a predicted reading. */
internal fun poolLevel(percent: Double?, impact: Float): Float? {
    if (percent == null || !percent.isFinite() || percent !in 0.0..100.0) return null
    val rise = if (impact <= 0f || impact >= 1f) 0f else kotlin.math.sin(Math.PI * impact).toFloat() * .09f
    return (percent.toFloat() / 100f + rise).coerceIn(0f, 1f)
}

/** The focus plant with its soil cut open. A recorded watering moves the surface for a second; the level stays the reading. */
@Composable private fun FocusPot(render: PlantRender, modifier: Modifier, sway: Sway, moisture: Double, low: Double?, watering: Boolean) {
    val still = LocalReducedMotion.current
    val level = remember { Animatable(moisture.toFloat().coerceIn(0f, 100f)) }
    val splash = remember { Animatable(1f) }
    var before by remember { mutableStateOf(watering) }
    LaunchedEffect(moisture, still) {
        val to = moisture.toFloat().coerceIn(0f, 100f)
        if (still) level.snapTo(to) else level.animateTo(to, Motion.screen())
    }
    LaunchedEffect(watering, still) {
        val play = watering && !before && !still
        before = watering
        if (play) { splash.snapTo(0f); splash.animateTo(1f, tween(1160, easing = FastOutSlowInEasing)) } else splash.snapTo(1f)
    }
    OpenPot(render, modifier, sway, breeze = true, light = Color.White,
        wilt = { if (still || low == null) 0f else ((low + 10 - level.value) / 20).toFloat().coerceIn(0f, 1f) * .3f },
        night = { 0f }) { poolLevel(level.value.toDouble().coerceIn(0.0, 100.0), splash.value) ?: 0f }
}

internal const val WATER_BEAT_MS = 380L

@Composable private fun WateringButton(unitId: String, pending: PendingCare?, state: AppState, model: AgroViewModel) {
    val p = palette
    val context = LocalContext.current
    var accepted by remember(unitId) { mutableStateOf<PendingCare?>(null) }
    val success = pending != null && pending == accepted
    LaunchedEffect(success) {
        if (success) delay(WATER_BEAT_MS)
        accepted = null
    }
    val undo = pending != null && !success
    val enabled = if (undo) !state.pendingCareSending else !state.busy && state.pendingCare == null
    val label = when { success -> "Tersiram"; undo -> "Urungkan"; else -> "Sudah disiram" }
    val fill by animateColorAsState(when {
        undo -> p.soft.copy(alpha = 0f)
        success || enabled -> p.tint
        else -> p.fill
    }, Motion.fade(150), label = "Tombol siram")
    Box(Modifier.heightIn(min = 52.dp).clip(CircleShape).background(fill)
        .clickable(interactionSource = null, indication = null, enabled = enabled, role = Role.Button) {
            if (undo) model.undoCare() else {
                model.recordCareWithUndo(unitId, "watering", null)
                accepted = model.state.pendingCare
                if (accepted != null) UiSounds.play(context, UiSounds.Cue.Press)
            }
        }.semantics { liveRegion = LiveRegionMode.Polite },
        contentAlignment = Alignment.Center) {
        AnimatedContent(label, transitionSpec = {
            // The old words leave before the new ones come, so two labels never lie on top of each other.
            (fadeIn(tween(130, 70)) togetherWith fadeOut(tween(60))).using(null)
        }, contentAlignment = Alignment.Center, label = "Catatan siram") { text ->
            Row(Modifier.padding(horizontal = if (text == "Urungkan") 12.dp else 22.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (text == "Tersiram") DrawnCheck(p.onTint)
                Text(text, style = if (text == "Urungkan") T.body else T.headline, textAlign = TextAlign.Center,
                    color = when { !enabled && !success -> p.tertiary; text == "Urungkan" -> p.tint; else -> p.onTint })
            }
        }
    }
}

/** One reading in a capsule: the sensor's glyph in its color, then the rolling value. */
@Composable private fun ReadingChip(glyph: String, text: String, color: Color, label: String) {
    val p = palette
    Row(Modifier.clip(CircleShape).background(p.fill).padding(start = 10.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)
        .clearAndSetSemantics { contentDescription = "$label $text" }, verticalAlignment = Alignment.CenterVertically) {
        Icon(icon(glyph), null, Modifier.size(15.dp), tint = color)
        RollingText(text, T.subhead, p.ink, Modifier.padding(start = 6.dp))
    }
}

/** The pots of one place, two to a row. */
@Composable private fun PotTiles(pots: List<Pot>) {
    Column(Modifier.padding(horizontal = 16.dp).arrive(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        pots.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                pair.forEach { PotTile(it, Modifier.weight(1f)) }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/**
 * A pot as a tile: its photograph (still; only the focus plant moves) in a soft light, its name, and its state in a word
 * and the moisture. A tap opens it.
 */
@Composable private fun PotTile(pot: Pot, modifier: Modifier = Modifier) {
    val p = palette
    val tone = toneOf(pot)
    val render = renderFor(pot.species, pot.day)
    val shape = RoundedCornerShape(18.dp)
    val wall = if (p.dark) Color(0xFF284837) else Color(0xFFE0EADA)
    Column(modifier.nagiInterest("pot-${pot.id}").then(if (pot.unitId == null) Modifier.pressFeedback() else Modifier).potHold(pot)
        // Rincian grows out of the tile it was opened from: without it the screen came in on one frame (Maliq 21 Des).
        .then(pot.unitId?.let { Modifier.zoom("unit-$it") } ?: Modifier).shadow(6.dp, shape).clip(shape).background(wall)
        .clickable(role = Role.Button, onClickLabel = "Buka pot", onClick = pot.open)) {
        Box(Modifier.fillMaxWidth().padding(start = 7.dp, top = 7.dp, end = 7.dp).height(138.dp)
            .clip(RoundedCornerShape(13.dp)).background(if (p.dark) Color(0xFF31513D) else Color(0xFFD1E1C9)).drawBehind {
            val light = Offset(size.width * .90f, size.height * .19f)
            drawRect(Brush.radialGradient(listOf(Color(0xFFE6EFBC).copy(alpha = if (p.dark) .23f else .48f),
                Color.Transparent), light, size.width * .74f))
            val width = size.width * .65f
            val left = (size.width - width) / 2
            val top = size.height - 16.dp.toPx()
            val depth = 6.dp.toPx()
            val corner = CornerRadius(2.dp.toPx())
            drawOval(Color.Black.copy(alpha = .15f), Offset(left - 7.dp.toPx(), top + depth),
                Size(width + 4.dp.toPx(), depth * 1.4f))
            drawRoundRect(if (p.dark) Color(0xFF203C2C) else Color(0xFF758B70),
                Offset(left, top), Size(width, depth * 1.6f), corner)
            drawRoundRect(if (p.dark) Color(0xFF72896A) else Color(0xFFB2C5A4),
                Offset(left, top), Size(width, depth * .75f), corner)
            drawOval(Color.Black.copy(alpha = .35f), Offset(size.width * .35f, top - 2.dp.toPx()),
                Size(size.width * .30f, 4.dp.toPx()))
        }, contentAlignment = Alignment.BottomCenter) {
            if (render != null) PlantStage(render, Modifier.fillMaxSize().padding(top = 6.dp, bottom = 14.dp))
            else PlantScene(Modifier.size(108.dp), onion = pot.species == 2, speciesId = pot.species, day = pot.day, moisture = pot.moisture, cutaway = true)
        }
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 6.dp, bottom = 14.dp)) {
            Text(pot.name, style = T.headline, color = p.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(pot.words, Modifier.weight(1f), style = T.subhead, color = tone, maxLines = 1, overflow = TextOverflow.Ellipsis)
                pot.moisture?.let { Text("${it.roundToInt()}%", style = T.subhead, color = p.secondary) }
            }
        }
    }
}

/**
 * Roll only changed digits. A missing measurement is never shown as zero, even during entry.
 * TalkBack reads one complete measurement.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun RollingPercent(value: Double?, modifier: Modifier = Modifier, roll: Boolean = true) {
    val p = palette
    val spoken = value?.let { "${it.roundToInt()} persen lembap" } ?: "Belum ada bacaan lembap"
    // FlowRow keeps "lembap" intact as one word on narrow focus cards instead of breaking mid-word ("lemb/ap", section 15).
    FlowRow(modifier.clearAndSetSemantics { contentDescription = spoken }, horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(0.dp), itemVerticalAlignment = Alignment.Bottom) {
        val figure = T.figure.copy(fontSize = capped(56), lineHeight = capped(60))
        if (value == null) Text("—", style = figure, color = p.ink)
        else if (roll) RollingText("${value.roundToInt()}%", figure, p.ink)
        else Text("${value.roundToInt()}%", style = figure.copy(fontFeatureSettings = "tnum"), color = p.ink)
        if (value != null) Text("lembap", Modifier.padding(bottom = 9.dp), style = T.callout, color = p.secondary, maxLines = 1, softWrap = false)
    }
}

/** A pot in its place's list: a small moisture ring, the name, and one or two words in the tone of its state. */
@Composable private fun PotRow(pot: Pot) {
    val tone = toneOf(pot)
    // At very large text the words go under the name, so the name keeps the row's width instead of breaking letter by letter.
    val stacked = largeText()
    Cell(pot.name, Modifier.potHold(pot).then(pot.unitId?.let { Modifier.zoom("unit-$it") } ?: Modifier), onClick = pot.open, subtitle = pot.words.takeIf { stacked },
        leading = { MoistureRing(pot.moisture, size = 30.dp, stroke = 4.dp, color = tone) },
        trailing = if (stacked) null else { { Text(pot.words, style = T.subhead, color = tone) } })
}

/**
 * The focus card's recent moisture: thin bars on a shared baseline, the newest in the pot's tone and the rest softer,
 * with "24 jam" (or "Sejak 07.00" when the readings span less) beside them. They grow once from the left on the screen's
 * first show (600 ms), then simply follow the data. An empty slice keeps its place as a dot.
 */
@Composable private fun DayBars(trace: DayTrace, tone: Color, modifier: Modifier = Modifier) {
    val p = palette
    val still = LocalReducedMotion.current
    val grow = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(still) { if (still) grow.snapTo(1f) else grow.animateTo(1f, tween(600, easing = Motion.Emphasized)) }
    val values = trace.values
    val chart = rememberChartMorph(remember(values, tone) {
        Array(values.size + 1) { i -> ChartMark(values.getOrNull(i)?.toDouble() ?: Double.NaN, ink = tone) }
    })
    val known = values.filterNotNull()
    val label = if (trace.fullDay) "24 jam" else "Sejak ${hhmm(trace.from)}"
    val spoken = "Kelembapan ${label.lowercase()}: terendah ${known.min().roundToInt()}%, tertinggi ${known.max().roundToInt()}%"
    Row(modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = spoken }, verticalAlignment = Alignment.Bottom) {
        Canvas(Modifier.weight(1f).height(34.dp)) {
            val t = chart.progress.value
            val n = chart.count
            val gap = minOf(3.dp.toPx(), size.width / (2 * n))
            val bar = ((size.width - gap * (n - 1)) / n).coerceAtMost(9.dp.toPx())
            val step = if (n > 1) (size.width - bar) / (n - 1) else 0f
            for (i in 0 until n) {
                val x = i * step
                // Left to right: each bar starts a little after the one before it and takes a fifth of the time to grow.
                val f = ((grow.value * (n + 4) - i) / 4f).coerceIn(0f, 1f)
                val alpha = chart.alpha(i, t)
                if (alpha < 1f) drawCircle(p.separator, 1.5.dp.toPx(), Offset(x + bar / 2, size.height - 1.5.dp.toPx()), alpha = 1f - alpha)
                if (alpha > 0f) {
                    val h = (chart.mean(i, t) / 100.0).toFloat().coerceIn(.08f, 1f) * size.height * f
                    drawRoundRect(chart.ink(i, t), Offset(x, size.height - h), Size(bar, h),
                        CornerRadius(bar / 2), alpha = alpha * if (i == n - 1) 1f else .38f)
                }
            }
        }
        Text(label, Modifier.padding(start = 12.dp), style = T.footnote, color = p.secondary)
    }
}
