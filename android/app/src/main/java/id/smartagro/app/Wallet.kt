package id.smartagro.app

import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * The program's unit, named once (section 14): the server still calls it points; people see "Sinar", the light the panel
 * turned into something. A rename is this one line. ERC-20 on Ethereum and a USDT swap are a plan, not live (see
 * [OnChainPlan]); until then a Sinar is only exchanged for rewards in Tane and has no money value.
 */
internal object Sinar { const val NAME = "Sinar"; const val SYMBOL = "SINAR" }

private val ID = Locale.forLanguageTag("id-ID")
private val DATE = DateTimeFormatter.ofPattern("d MMM yyyy", ID)
private val SHORT_DATE = DateTimeFormatter.ofPattern("d MMM", ID)
private val MONTH = DateTimeFormatter.ofPattern("MMMM", ID)
private val HOUR = DateTimeFormatter.ofPattern("HH.mm", ID)
internal fun grouped(value: Long) = String.format(ID, "%,d", value)
internal fun wh(value: Double) = if (value >= 1000) String.format(ID, "%.1f kWh", value / 1000) else "${value.roundToInt()} Wh"

/** One stretch of the emission schedule: how many Wh earn one Sinar in it, and when it starts (null: since the start). */
internal data class Era(val index: Long, val whPerSinar: Double, val startsAt: Instant?)

/**
 * The halving schedule around today's era, from the server's policy: each era needs twice the Wh of the one before for a
 * Sinar, and starts [EnergyPolicy.halvingDays] after it. Without a schedule there is only the current era.
 */
internal fun halvingSchedule(policy: EnergyPolicy, ahead: Int = 3): List<Era> {
    val days = policy.halvingDays
    val next = policy.nextHalvingAt
    val last = if (days == null || next == null) policy.era else policy.era + ahead
    return (0..last).map { k ->
        val start = if (days == null || next == null || k == 0L) null else next.plus(Duration.ofDays((k - policy.era - 1) * days))
        Era(k, policy.effectiveWh * 2.0.pow((k - policy.era).toDouble()), start)
    }
}

/** How far this account's carried Wh is toward its next Sinar, 0..1. */
internal fun nextSinarShare(policy: EnergyPolicy) = (policy.remainderWh / policy.effectiveWh).toFloat().coerceIn(0f, 1f)

/**
 * The practice garden's wallet: an example, marked as one wherever it shows. It earns nothing and is not anyone's balance;
 * its numbers follow the same rules as a real one (credited = whole Sinar from the day's Wh at the era's rate).
 */
internal fun sampleWallet(today: LocalDate): Pair<RewardBalance, EnergySummary> {
    val policy = EnergyPolicy("contoh", 50.0, 1, 100.0, 64.0, 10, 180, today.plusDays(64).atStartOfDay(ZoneOffset.UTC).toInstant())
    val days = listOf(186.0, 242.0, 94.0, 0.0, 268.0, 301.0, 214.0).mapIndexed { i, w ->
        EnergyDay(today.minusDays(6L - i), if (w > 0) 96 else 0, w, w * .4, (w / policy.effectiveWh).toLong())
    }
    return RewardBalance(128, 0, 128, true) to EnergySummary(days, policy)
}

/** Hari ini's quiet way in: the balance in a small capsule beside the title; the tab bar stays as it is. */
@Composable internal fun SinarCapsule(available: Long, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val p = palette
    Row(modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(50)).background(p.soft)
        .clickable(role = Role.Button, onClickLabel = "Buka dompet ${Sinar.NAME}", onClick = onClick)
        .clearAndSetSemantics { contentDescription = "${grouped(available)} ${Sinar.NAME}. Buka dompet" }
        .padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        SinarFace(Modifier.zoom("sinar-coin").size(18.dp))
        RollingText(grouped(available), T.footnote.copy(fontWeight = FontWeight.SemiBold), p.onSoft)
    }
}

/** The wallet's round buttons; each opens one of [RewardsScreen]'s sections, numbered as there. */
internal enum class WalletAction(val label: String, val path: String, val section: Int) {
    Swap("Tukar", PhosphorPaths.ArrowsLeftRight, 0), History("Riwayat", PhosphorPaths.ClockCounterClockwise, 3),
    Energy("Energi", PhosphorPaths.Lightning, 1), Appeal("Banding", PhosphorPaths.ShieldCheck, 2),
}

/**
 * End-of-day available balance for the [days] days up to [today], walked back from [now] through the signed ledger.
 * ponytail: holds for reservations are not in the ledger, so a past day shows what was spendable after today's holds.
 */
internal fun balanceHistory(now: Long, ledger: List<LedgerEntry>, today: LocalDate, days: Int, zone: ZoneId): List<Pair<LocalDate, Long>> {
    val byDay = ledger.groupBy { it.at.atZone(zone).toLocalDate() }.mapValues { (_, e) -> e.sumOf { it.points } }
    var b = now
    return (0 until days).map { k ->
        val d = today.minusDays(k.toLong())
        (d to b.coerceAtLeast(0)).also { b -= byDay[d] ?: 0 }
    }.asReversed()
}

internal fun earnedByDay(ledger: List<LedgerEntry>, days: List<LocalDate>, zone: ZoneId): List<Long> {
    val credits = ledger.filter { it.points > 0 }.groupingBy { it.at.atZone(zone).toLocalDate() }
        .fold(0L) { total, entry -> total + entry.points }
    return days.map { credits[it] ?: 0L }
}

/** The practice wallet's month: the example week's credits, earlier days on a fixed pattern, and one exchange. */
internal fun sampleLedger(today: LocalDate): List<LedgerEntry> {
    val week = sampleWallet(today).second.days.map { it.creditedPoints }
    val credits = listOf<Long>(2, 1, 3, 2, 0, 2, 3, 1, 2, 2, 0, 1, 3, 2, 2, 1, 0, 2, 3, 2, 1, 2, 2) + week
    val earned = credits.mapIndexedNotNull { i, c ->
        if (c == 0L) null
        else LedgerEntry("contoh-$i", c, "Energi panel", today.minusDays(credits.lastIndex - i.toLong()).atTime(12, 0).toInstant(ZoneOffset.UTC))
    }
    return (earned + LedgerEntry("contoh-tukar", -40, "Tukar Bibit cabai", today.minusDays(12).atTime(2, 30).toInstant(ZoneOffset.UTC)))
        .sortedByDescending { it.at }
}

// ponytail: one remembered balance for the process, not per account; after an account switch the light may play once.
private object WalletMemory { var seen: Long? = null }

private const val FLOW_MS = 1100
private const val TRAVEL_MS = 650
private const val STAGGER_MS = 90
private val Travel = CubicBezierEasing(.45f, 0f, .2f, 1f)

// Match ChartPanel's outer inset and inner padding without drawing a card.
private val Palette.walletInset get() = if (sheet) 32.dp else 20.dp

@OptIn(ExperimentalLayoutApi::class)
@Composable internal fun WalletHero(balance: RewardBalance?, summary: EnergySummary?, sample: Boolean,
                                    ledger: List<LedgerEntry> = emptyList(), section: Int? = null, onSection: ((Int) -> Unit)? = null) {
    val p = palette
    val still = LocalReducedMotion.current
    val context = LocalContext.current
    val big = T.figure.copy(fontSize = capped(64), lineHeight = capped(70), fontWeight = FontWeight.SemiBold)
    val footnote = T.footnote.copy(fontFeatureSettings = "tnum")
    val subhead = T.subhead.copy(fontFeatureSettings = "tnum")
    val target = balance?.available
    val today = summary?.days?.lastOrNull()
    // Where the balance starts this visit: practice shows today's credit arriving; an account, what came since last seen.
    val start = remember(target == null) {
        target?.let { if (still) it else if (sample) it - (today?.creditedPoints ?: 0) else WalletMemory.seen ?: it }
    }
    val shown = remember { mutableStateOf<Long?>(null) }
    val flow = remember(still) { Animatable(1f) }
    val wave = remember(still) { Animatable(1f) }
    val scope = rememberCoroutineScope()
    var visible by remember { mutableStateOf(false) }
    val tilt = rememberTilt(visible, rest = -.18f, damped = true)
    val titleWidth = remember { mutableIntStateOf(0) }
    val balanceSize = remember { mutableStateOf(IntSize.Zero) }
    var drops by remember { mutableIntStateOf(0) }
    LaunchedEffect(target, still) {
        if (target == null) return@LaunchedEffect
        val from = shown.value ?: start ?: target
        if (!sample) WalletMemory.seen = target
        if (target <= from || still) { shown.value = target; return@LaunchedEffect }
        drops = (target - from).coerceAtMost(5).toInt()
        delay(350) // the screen arrives first
        flow.snapTo(0f)
        launch {
            delay(TRAVEL_MS.toLong())
            shown.value = target
            UiSounds.play(context, UiSounds.Cue.Shine)
            scope.launch {
                wave.snapTo(0f)
                wave.animateTo(1f, Motion.fade(700))
            }
        }
        flow.animateTo(1f, tween(FLOW_MS, easing = LinearEasing))
    }
    val display = if (still) target else shown.value ?: start
    val anchors = remember { arrayOfNulls<LayoutCoordinates>(3) } // hero, where the light starts, where it lands

    var range by rememberSaveable { mutableIntStateOf(0) }
    val zone = ZoneId.systemDefault()
    val days = if (range == 0) 7 else 30
    val series = remember(target, ledger, days, sample, zone) {
        target?.let { balanceHistory(it, ledger, if (sample) LocalDate.now(ZoneOffset.UTC) else LocalDate.now(zone), days, zone) }
    }

    Box(Modifier.fillMaxWidth().onGloballyPositioned { anchors[0] = it }) {
        Column(Modifier.fillMaxWidth().padding(horizontal = p.walletInset, vertical = 8.dp)) {
            Row(Modifier.fillMaxWidth().clipToBounds().onVisibilityChanged(minFractionVisible = 0f) { visible = it }
                .sinarLight(titleWidth, balanceSize, tilt) { wave.value }, verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 8.dp).wrapContentWidth(Alignment.Start)
                    .onSizeChanged { titleWidth.intValue = it.width }) {
                    if (display == null) Text("—", style = big, color = p.ink)
                    else RollingText(grouped(display), big, p.ink, Modifier.onGloballyPositioned {
                        anchors[2] = it
                        balanceSize.value = it.size
                    }.clearAndSetSemantics {
                        contentDescription = "${grouped(target ?: display)} ${Sinar.NAME} tersedia${if (sample) ", contoh" else ""}"
                    }.layout { measurable, constraints ->
                        // Measure all rolling digits before fitting unusually long balances.
                        val digits = measurable.measure(constraints.copy(maxWidth = Constraints.Infinity))
                        val fit = minOf(1f, constraints.maxWidth.toFloat() / digits.width.coerceAtLeast(1))
                        layout((digits.width * fit).roundToInt(), (digits.height * fit).roundToInt()) {
                            digits.placeWithLayer(0, 0) {
                                transformOrigin = TransformOrigin(0f, 0f)
                                scaleX = fit
                                scaleY = fit
                            }
                        }
                    })
                    Text(Sinar.NAME, style = T.body, color = p.ink)
                    if (sample) Text("Contoh", style = T.caption, color = p.secondary)
                }
                SinarCoin(tilt, Modifier.size(if (largeText()) 80.dp else 104.dp).zoom("sinar-coin")
                    .onGloballyPositioned { if (today == null) anchors[1] = it })
            }
            series?.let { s ->
                val change = s.last().second - s.first().second
                Text(when {
                    change > 0 -> "+${grouped(change)} ${Sinar.NAME} dalam $days hari"
                    change < 0 -> "−${grouped(-change)} ${Sinar.NAME} dalam $days hari"
                    else -> "Tetap dalam $days hari"
                }, Modifier.padding(top = 6.dp), style = subhead, color = p.secondary)
            }
            when {
                balance == null -> Unit
                !balance.active -> Text("Program belum aktif di akun ini.", style = T.footnote, color = p.secondary)
                balance.reserved > 0 -> Text("${grouped(balance.reserved)} ditahan untuk penukaran", style = footnote, color = p.secondary)
            }
            series?.let { s ->
                CoinStacks(s, ledger, zone, summary?.policy)
                val haptics = rememberHaptics()
                val tab = animateFloatAsState(range.toFloat(), if (still) snap() else Motion.element(), label = "Rentang Sinar")
                Row(Modifier.padding(top = 6.dp).fillMaxWidth().selectableGroup().drawBehind {
                    val x = tab.value * size.width / 2
                    drawLine(p.separator, Offset(0f, size.height), Offset(size.width, size.height))
                    drawLine(p.tint, Offset(x, size.height), Offset(x + size.width / 2, size.height), 2.dp.toPx())
                }) {
                    listOf("7 hari", "30 hari").forEachIndexed { i, label ->
                        Box(Modifier.weight(1f).heightIn(min = 48.dp).selectable(range == i, role = Role.RadioButton) {
                            if (range != i) {
                                haptics.tick()
                                UiSounds.play(context, UiSounds.Cue.Press)
                                range = i
                            }
                        }, contentAlignment = Alignment.Center) {
                            Text(label, style = subhead, color = if (range == i) p.ink else p.secondary)
                        }
                    }
                }
            }
            today?.let { d ->
                Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon(PhosphorPaths.Sun), null, Modifier.size(18.dp).onGloballyPositioned { anchors[1] = it }, tint = p.sun)
                    Text(if (d.windows == 0L) "Panel belum terbaca hari ini" else "Panel hari ini ${wh(d.solarWh)} · +${grouped(d.creditedPoints)} ${Sinar.NAME}",
                        Modifier.padding(start = 8.dp), style = subhead, color = p.ink)
                }
            }
            summary?.policy?.let { policy ->
                Text("${wh(policy.effectiveWh - policy.remainderWh)} lagi menuju 1 ${Sinar.NAME} berikutnya",
                    Modifier.padding(top = 6.dp), style = footnote, color = p.secondary)
            }
            if (onSection != null) FlowRow(Modifier.padding(top = 18.dp).fillMaxWidth(),
                maxItemsInEachRow = if (LocalDensity.current.fontScale > 1.25f) 2 else 4) {
                WalletAction.entries.forEach { a ->
                    ActionButton(a, section == a.section, Modifier.weight(1f)) { onSection(a.section) }
                }
            }
        }
        // The light: a few points, one after another, from today's panel along a soft arc into the balance's last digit.
        Canvas(Modifier.matchParentSize()) {
            val t = flow.value
            val root = anchors[0]; val from = anchors[1]; val to = anchors[2]
            if (t >= 1f || drops == 0 || root == null || from == null || to == null || !from.isAttached || !to.isAttached) return@Canvas
            val a = root.localPositionOf(from, Offset(from.size.width / 2f, from.size.height / 2f))
            val b = root.localPositionOf(to, Offset(to.size.width.toFloat() - 10.dp.toPx(), to.size.height * .5f))
            val glow = 9.dp.toPx(); val core = 3.5.dp.toPx()
            for (i in 0 until drops) {
                val local = ((t * FLOW_MS - i * STAGGER_MS) / TRAVEL_MS).coerceIn(0f, 1f)
                if (local <= 0f || local >= 1f) continue
                val u = Travel.transform(local)
                val c = Offset(b.x + 18.dp.toPx() * (i - (drops - 1) / 2f), a.y)
                val pos = a * ((1 - u) * (1 - u)) + c * (2 * u * (1 - u)) + b * (u * u)
                val alpha = minOf(local / .15f, (1 - local) / .2f, 1f)
                drawCircle(p.sun.copy(alpha = .22f * alpha), glow, pos)
                drawCircle(p.sun.copy(alpha = alpha), core, pos)
            }
        }
    }
}

@Composable private fun ActionButton(action: WalletAction, selected: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val p = palette
    val still = LocalReducedMotion.current
    val haptics = rememberHaptics()
    val outline = with(LocalDensity.current) { remember(density) { Stroke(2.dp.toPx()) } }
    val highlight = animateFloatAsState(if (selected) 1f else 0f, if (still) snap() else Motion.element(), label = "Tombol dompet")
    Column(modifier.clip(RoundedCornerShape(16.dp))
        .selectable(selected, role = Role.Tab) { if (!selected) haptics.tick(); onClick() }.padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(48.dp).drawBehind {
            drawCircle(p.fill)
            drawCircle(p.tint, alpha = highlight.value, style = outline)
        }, contentAlignment = Alignment.Center) {
            Icon(icon(action.path), null, Modifier.size(22.dp), tint = p.ink)
        }
        Text(action.label, Modifier.padding(top = 6.dp), style = T.caption, textAlign = TextAlign.Center,
            color = if (selected) p.ink else p.secondary)
    }
}

@OptIn(androidx.compose.animation.ExperimentalAnimationApi::class)
@Composable private fun CoinStacks(series: List<Pair<LocalDate, Long>>, ledger: List<LedgerEntry>, zone: ZoneId, policy: EnergyPolicy?) {
    val p = palette
    val still = LocalReducedMotion.current
    val count = series.size
    val earned = remember(series, ledger, zone) { earnedByDay(ledger, series.map { it.first }, zone) }
    val descriptions = remember(series, ledger, zone) {
        val spent = ledger.filter { it.points < 0 }.groupingBy { it.at.atZone(zone).toLocalDate() }
            .fold(0L) { total, entry -> total - entry.points }
        series.mapIndexed { i, (date, balance) ->
            val activity = spent[date]?.let { "menukar ${grouped(it)}" } ?: "+${grouped(earned[i])}"
            "${DAY.format(date).replaceFirstChar { it.uppercase() }} · $activity ${Sinar.NAME}, saldo ${grouped(balance)}"
        }
    }
    var selected by remember(count) { mutableIntStateOf(count - 1) }
    var pressing by remember(count) { mutableStateOf(false) }
    val caption = T.caption.copy(fontFeatureSettings = "tnum")
    val measurer = rememberTextMeasurer()
    BoxWithConstraints(Modifier.padding(top = 16.dp).fillMaxWidth()) {
        // Reserve the tallest reading when a single line would clip at large font scales.
        val lines = remember(measurer, descriptions, constraints.maxWidth) {
            descriptions.maxOf { measurer.measure(it, caption, constraints = constraints).lineCount }
        }
        Text(descriptions[selected], style = caption, color = p.secondary, minLines = lines)
    }

    val visited = rememberSaveable { mutableStateOf(false) }
    val arrival = remember { Animatable(if (visited.value || still) 1f else 0f) }
    LaunchedEffect(count, still) {
        val enter = !visited.value && !still
        visited.value = true
        if (enter) arrival.animateTo(1f, tween(900, easing = LinearEasing)) else arrival.snapTo(1f)
    }
    val share = animateFloatAsState(policy?.let(::nextSinarShare) ?: 0f, if (still) snap() else Motion.element(), label = "Koin berikutnya")
    val haptics = rememberHaptics()
    val spoken = remember(earned, series) {
        "${Sinar.NAME} masuk $count hari terakhir: ${grouped(earned.sum())}. Saldo sekarang ${grouped(series.last().second)}."
    }
    val plot = Modifier.fillMaxWidth().height(112.dp).clearAndSetSemantics { contentDescription = spoken }
        .nagiScrub().pointerInput(count) {
            fun pick(x: Float) {
                val index = (x / size.width * count).toInt().coerceIn(0, count - 1)
                if (!pressing || index != selected) haptics.tick()
                selected = index
                pressing = true
            }
            awaitEachGesture {
                val down = awaitFirstDown()
                pick(down.position.x)
                try {
                    val drag = awaitHorizontalTouchSlopOrCancellation(down.id) { change, _ -> change.consume() }
                        ?: return@awaitEachGesture
                    pick(drag.position.x)
                    horizontalDrag(drag.id) { change -> pick(change.position.x); change.consume() }
                } finally {
                    pressing = false
                }
            }
        }
    updateTransition(earned, label = "Rentang pemasukan").Crossfade(plot, if (still) snap() else Motion.fade(300),
        contentKey = { it.size }) { shown ->
        val counts = remember(shown, policy != null) {
            shown.mapIndexed { i, n -> n.toFloat() + if (i == shown.lastIndex && policy != null) 1f else 0f }
        }
        val peak = counts.max().coerceAtLeast(1f)
        Row(Modifier.fillMaxSize().drawBehind {
            val floor = size.height - 10.dp.toPx()
            drawLine(p.separator, Offset(0f, floor), Offset(size.width, floor))
        }) {
            counts.forEachIndexed { i, total ->
                val opacity = animateFloatAsState(if (pressing && i != selected) .45f else 1f,
                    if (still) snap() else Motion.element(), label = "Sorot hari")
                val today = i == shown.lastIndex && policy != null
                val small = shown.size == 30
                val delay = .48f * i / shown.lastIndex
                Spacer(Modifier.weight(1f).fillMaxHeight().graphicsLayer { alpha = opacity.value }.drawWithCache {
                    val width = minOf(size.width * .78f, if (small) 14.dp.toPx() else 46.dp.toPx())
                    val radius = width * .16f
                    val floor = size.height - 10.dp.toPx()
                    val room = floor - radius * 2 - 1.dp.toPx()
                    val step = minOf(if (small) 9.dp.toPx() else 15.dp.toPx(), room / peak)
                    // ponytail: merge subpixel layers, keeping the exact height and spoken amount.
                    val layers = minOf(total, room).roundToInt()
                    val spacing = step * total / layers.coerceAtLeast(1)
                    val shade = if (p.dark) p.sun else lerp(p.sun, p.ink, .38f)
                    val pale = lerp(p.sun, Color.White, .58f)
                    val glint = lerp(p.sun, Color.White, .86f)
                    val side = Brush.horizontalGradient(listOf(shade, pale, p.sun, shade), 0f, width)
                    val bevel = Brush.verticalGradient(listOf(shade.copy(alpha = 0f), shade),
                        spacing * .55f, spacing + radius)
                    val top = Brush.linearGradient(listOf(pale, p.sun), Offset(0f, -radius), Offset(width, radius))
                    val shadow = Brush.radialGradient(listOf(p.ink, p.ink.copy(alpha = 0f)), Offset.Zero, width * .64f)
                    val edge = Stroke(.75.dp.toPx())
                    val face = Size(width, radius * 2)
                    val body = Path().apply {
                        arcTo(Rect(0f, -radius, width, radius), 180f, 180f, true)
                        arcTo(Rect(0f, spacing - radius, width, spacing + radius), 0f, 180f, false)
                        close()
                    }
                    fun DrawScope.coin(alpha: Float) {
                        drawPath(body, side, alpha = alpha)
                        drawPath(body, bevel, alpha = alpha * .72f)
                        drawOval(top, Offset(0f, -radius), face, alpha = alpha)
                        if (!small) {
                            drawOval(pale, Offset(0f, -radius), face, alpha = alpha, style = edge)
                            drawOval(glint, Offset(width * .19f, -radius * .6f),
                                Size(width * .22f, radius * .52f), alpha = alpha)
                        }
                    }
                    val fall = 26.dp.toPx()
                    onDrawBehind {
                        translate(center.x, floor) {
                            scale(1f, .23f, Offset.Zero) {
                                drawCircle(shadow, width * .64f, Offset.Zero, alpha = if (layers == 0) .09f else .23f)
                            }
                        }
                        val time = arrival.value
                        for (k in 0 until layers) {
                            val start = delay + .18f * k / (layers - 1).coerceAtLeast(1)
                            val landed = Motion.EaseOut.transform(((time - start) / .34f).coerceIn(0f, 1f))
                            if (landed <= 0f) break
                            val y = floor - radius - (k + 1) * spacing
                            translate(center.x - width / 2, y - (1f - landed) * minOf(fall, y - radius)) {
                                if (today && k == layers - 1) {
                                    clipRect(top = -radius, right = width * share.value) { coin(landed) }
                                    drawPath(body, p.secondary, alpha = landed * .8f, style = edge)
                                    if (!small) drawOval(p.secondary, Offset(0f, -radius), face, alpha = landed * .6f, style = edge)
                                } else coin(landed)
                            }
                        }
                    }
                })
            }
        }
    }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text(SHORT_DATE.format(series.first().first), Modifier.weight(1f), style = caption, color = p.secondary)
        Text(SHORT_DATE.format(series[count / 2].first), Modifier.weight(1f), style = caption, color = p.secondary, textAlign = TextAlign.Center)
        Text("Hari ini", Modifier.weight(1f), style = caption, color = p.secondary, textAlign = TextAlign.End)
    }
}

@Composable private fun WalletSection(title: String, modifier: Modifier, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val p = palette
    Column(modifier.fillMaxWidth().padding(horizontal = p.walletInset, vertical = 12.dp)) {
        Spacer(Modifier.fillMaxWidth().height(1.dp).background(p.separator))
        Text(title, Modifier.padding(top = 16.dp), style = T.headline, color = p.ink)
        if (subtitle != null) Text(subtitle, style = T.subhead.copy(fontFeatureSettings = "tnum"), color = p.secondary)
        content()
    }
}

@Composable internal fun LedgerDays(entries: List<LedgerEntry>, modifier: Modifier = Modifier) {
    val p = palette
    val still = LocalReducedMotion.current
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    var expanded by rememberSaveable { mutableStateOf(false) }
    val sorted = remember(entries) { entries.sortedByDescending { it.at } }
    val months = remember(sorted, expanded, zone) {
        (if (expanded) sorted else sorted.take(6)).groupBy { YearMonth.from(it.at.atZone(zone)) }
    }
    val dateStyle = T.caption.copy(fontFeatureSettings = "tnum")
    val amountStyle = T.headline.copy(fontSize = capped(17, 1.5f), fontFeatureSettings = "tnum")
    val measurer = rememberTextMeasurer()
    val dateWidth = with(LocalDensity.current) { measurer.measure("Kemarin", dateStyle).size.width.toDp() + 12.dp }
    WalletSection("Riwayat ${Sinar.NAME}", modifier.animateContentSize(if (still) snap() else Motion.screen())) {
        if (entries.isEmpty()) Text("Belum ada ${Sinar.NAME} masuk atau keluar.", Modifier.padding(top = 8.dp), style = T.subhead, color = p.secondary)
        months.forEach { (month, list) ->
            val year = if (month.year == today.year) "" else " ${month.year}"
            Text(MONTH.format(month) + year, Modifier.padding(top = 18.dp, bottom = 4.dp),
                style = T.headline.copy(fontFeatureSettings = "tnum"), color = p.ink)
            list.forEachIndexed { i, e ->
                val at = e.at.atZone(zone)
                val date = when (at.toLocalDate()) {
                    today -> "Hari ini"
                    today.minusDays(1) -> "Kemarin"
                    else -> SHORT_DATE.format(at)
                }
                val gain = e.points > 0
                val amount = grouped(kotlin.math.abs(e.points))
                if (i > 0) Spacer(Modifier.padding(start = dateWidth).fillMaxWidth().height(1.dp).background(p.separator))
                Row(Modifier.fillMaxWidth().clearAndSetSemantics {
                    contentDescription = "${if (gain) "Masuk" else "Keluar"} $amount ${Sinar.NAME}, ${e.note}, ${DATE.format(at)}, pukul ${HOUR.format(at)}"
                }.heightIn(min = 48.dp).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(date, Modifier.width(dateWidth), style = dateStyle, color = p.secondary)
                    Text(e.note, Modifier.weight(1f).padding(end = 8.dp), style = T.subhead.copy(fontFeatureSettings = "tnum"), color = p.ink)
                    Text("${if (gain) "+" else "−"}$amount", Modifier.widthIn(max = 96.dp), textAlign = TextAlign.End,
                        style = amountStyle, color = p.ink)
                }
            }
        }
        if (!expanded && entries.size > 6) {
            Box(Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(role = Role.Button) { expanded = true },
                contentAlignment = Alignment.Center) {
                Text("Lihat semua", style = T.body, color = p.ink)
            }
        }
    }
}

/**
 * The last days' panel energy as bars that grow in on arrival. A finger on a bar (tap or slide) shows that day: its Wh
 * and the Sinar credited for it; TalkBack hears the whole week in one sentence.
 */
@Composable internal fun EnergyWeek(summary: EnergySummary, modifier: Modifier = Modifier) {
    val p = palette
    val days = summary.days
    if (days.isEmpty()) return
    val still = LocalReducedMotion.current
    var selected by remember(days) { mutableIntStateOf(days.lastIndex) }
    val grow = remember(days, still) { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(days, still) { if (!still) grow.animateTo(1f, settle(.8f)) }
    val top = days.maxOf { it.solarWh }.coerceAtLeast(1.0)
    val day = days[selected]
    val spoken = "Energi panel ${days.size} hari: ${wh(days.sumOf { it.solarWh })}, ${grouped(days.sumOf { it.creditedPoints })} ${Sinar.NAME}"
    WalletSection("Energi panel", modifier, subtitle = "${longDay(day.day).replaceFirstChar { it.uppercase() }} · " +
        if (day.windows == 0L) "belum ada bacaan" else "${wh(day.solarWh)} · +${grouped(day.creditedPoints)} ${Sinar.NAME}") {
        val bar = p.sun
        val rest = p.sun.copy(alpha = .32f)
        val haptics = rememberHaptics()
        fun pick(x: Float, width: Float) {
            val next = (x / width * days.size).toInt().coerceIn(0, days.lastIndex)
            if (selected != next) { haptics.tick(); selected = next }
        }
        Canvas(Modifier.padding(top = 14.dp).fillMaxWidth().height(120.dp).clearAndSetSemantics { contentDescription = spoken }
            .nagiScrub().pointerInput(days) { detectTapGestures { pick(it.x, size.width.toFloat()) } }
            .pointerInput(days) { detectHorizontalDragGestures { change, _ -> pick(change.position.x, size.width.toFloat()) } }) {
            val slot = size.width / days.size
            val width = slot * .56f
            val corner = CornerRadius(6.dp.toPx())
            days.forEachIndexed { i, d ->
                val h = maxOf((d.solarWh / top).toFloat() * size.height * grow.value, 3.dp.toPx())
                drawRoundRect(if (i == selected) bar else rest, Offset(i * slot + (slot - width) / 2, size.height - h), Size(width, h), corner)
            }
        }
        Row(Modifier.padding(top = 6.dp).fillMaxWidth()) {
            days.forEachIndexed { i, d ->
                Text(shortDay(d.day), Modifier.weight(1f), style = T.caption.copy(fontSize = capped(12, 1.2f)),
                    color = if (i == selected) p.ink else p.secondary, textAlign = TextAlign.Center)
            }
        }
        summary.policy?.let { Text("Paling banyak ${grouped(it.dailyCap)} ${Sinar.NAME} sehari.", Modifier.padding(top = 10.dp), style = T.footnote.copy(fontFeatureSettings = "tnum"), color = p.secondary) }
    }
}

/**
 * The halving schedule as falling steps: Sinar per kWh in each era, halved at each step; the current era bright, the ones
 * ahead dashed. A finger on an era shows its rate and when it starts.
 */
@Composable internal fun HalvingSteps(policy: EnergyPolicy, modifier: Modifier = Modifier) {
    val p = palette
    val eras = remember(policy) { halvingSchedule(policy) }
    val now = eras.indexOfFirst { it.index == policy.era }.coerceAtLeast(0)
    var selected by remember(policy) { mutableIntStateOf(now) }
    val still = LocalReducedMotion.current
    val draw = remember(policy, still) { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(policy, still) { if (!still) draw.animateTo(1f, settle(1f)) }
    val footnote = T.footnote.copy(fontFeatureSettings = "tnum")
    val era = eras[selected]
    val zone = ZoneId.systemDefault()
    val whenText = when {
        selected == now -> "sekarang"
        era.startsAt == null -> "sejak awal"
        else -> "mulai ${DATE.format(era.startsAt.atZone(zone))}"
    }
    val nextText = policy.nextHalvingAt?.let { "Halving berikutnya ${DATE.format(it.atZone(zone))}." } ?: "Belum ada jadwal halving."
    WalletSection("Halving", modifier, subtitle = "Era ${era.index + 1} · 1 ${Sinar.NAME} = ${wh(era.whPerSinar)} · $whenText") {
        // The current era as a track from its start to the next halving, like an epoch bar.
        val span = policy.halvingDays; val next = policy.nextHalvingAt
        if (span != null && next != null && span > 0) {
            val left = Duration.between(Instant.now(), next).toDays().coerceIn(0, span)
            val done = (1f - left.toFloat() / span).coerceIn(0f, 1f)
            val fill = remember(policy, still) { Animatable(if (still) done else 0f) }
            LaunchedEffect(fill, done) { if (still) fill.snapTo(done) else fill.animateTo(done, Motion.screen()) }
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Era ${policy.era + 1}", style = footnote.copy(fontWeight = FontWeight.SemiBold), color = p.ink)
                Spacer(Modifier.padding(horizontal = 10.dp).weight(1f).height(8.dp).clip(CircleShape).background(p.fill)
                    .drawBehind { drawRect(p.sun, size = Size(size.width * fill.value, size.height)) })
                Text("Era ${policy.era + 2}", style = footnote, color = p.secondary)
            }
            Text("$left hari lagi sampai halving", Modifier.padding(top = 4.dp), style = footnote, color = p.secondary)
        }
        if (eras.size > 1) {
            val spoken = "Jadwal halving: era ${policy.era + 1} sekarang, 1 ${Sinar.NAME} per ${wh(policy.effectiveWh)}. $nextText"
            val haptics = rememberHaptics()
            fun pick(x: Float, width: Float) {
                val next = (x / width * eras.size).toInt().coerceIn(0, eras.lastIndex)
                if (selected != next) { haptics.tick(); selected = next }
            }
            val path = remember { Path() }
            val width = with(LocalDensity.current) { 3.dp.toPx() }
            val solid = remember(width) { Stroke(width, cap = StrokeCap.Round) }
            val dashed = remember(width) { Stroke(width, cap = StrokeCap.Round, pathEffect = PathEffect.dashPathEffect(floatArrayOf(10f, 8f))) }
            Canvas(Modifier.padding(top = 14.dp).fillMaxWidth().height(110.dp).clearAndSetSemantics { contentDescription = spoken }
                .nagiScrub().pointerInput(eras) { detectTapGestures { pick(it.x, size.width.toFloat()) } }
                .pointerInput(eras) { detectHorizontalDragGestures { change, _ -> pick(change.position.x, size.width.toFloat()) } }) {
                val slot = size.width / eras.size
                val pad = width
                val usable = size.height - pad * 2
                // Height = Sinar per Wh relative to the first era: 1, 1/2, 1/4 … so each step is half the one before.
                fun y(i: Int) = pad + usable * (1f - (eras[0].whPerSinar / eras[i].whPerSinar).toFloat())
                val shown = draw.value * eras.size
                eras.indices.forEach { i ->
                    val part = (shown - i).coerceIn(0f, 1f)
                    if (part <= 0f) return@forEach
                    path.apply {
                        rewind()
                        moveTo(i * slot, if (i == 0) y(0) else y(i - 1))
                        lineTo(i * slot, y(i))
                        lineTo(i * slot + slot * part, y(i))
                    }
                    val color = when { i == now -> p.sun; i < now -> p.secondary; else -> p.sun.copy(alpha = .45f) }
                    drawPath(path, color, style = if (i > now) dashed else solid)
                }
                drawCircle(if (selected == now) p.sun else p.ink, 6.dp.toPx(), Offset(selected * slot + slot / 2, y(selected)))
            }
        }
        Text(nextText, Modifier.padding(top = 10.dp), style = footnote, color = p.secondary)
    }
}

/**
 * Where Sinar is going, said plainly as a plan: today it is exchanged for rewards in Tane only; an ERC-20 token on
 * Ethereum and a swap to USDT come later and are not live.
 */
@Composable internal fun OnChainPlan(modifier: Modifier = Modifier) {
    val p = palette
    WalletSection("Rencana ${Sinar.NAME}", modifier) {
        listOf(
            Triple("Sekarang", "Tukar ${Sinar.NAME} dengan hadiah di Tane. Belum bernilai uang.", true),
            Triple("Berikutnya", "Simpan ${Sinar.NAME} (${Sinar.SYMBOL}) di dompet Ethereum Anda sendiri.", false),
            Triple("Nanti", "Tukar ${Sinar.NAME} ke USDT dengan harga pasar.", false),
        ).forEach { (label, text, live) ->
            Row(Modifier.padding(top = 12.dp)) {
                Box(Modifier.padding(top = 5.dp).size(10.dp).clip(CircleShape).background(if (live) p.sun else p.fill))
                Column(Modifier.padding(start = 12.dp)) {
                    Text(label, style = T.subhead.copy(fontWeight = FontWeight.SemiBold), color = if (live) p.ink else p.secondary)
                    Text(text, style = T.footnote, color = p.secondary)
                }
            }
        }
    }
}
