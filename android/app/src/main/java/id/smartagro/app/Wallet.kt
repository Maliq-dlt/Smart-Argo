package id.smartagro.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.snap
import androidx.compose.foundation.selection.selectable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.animation.core.tween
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.onVisibilityChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.pow
import kotlin.math.roundToInt

/**
 * The program's unit, named once (section 14): the server still calls it points; people see "Sinar", the light the panel
 * turned into something. A rename is this one line. ERC-20 on Ethereum and a USDT swap are a plan, not live (see
 * [OnChainPlan]); until then a Sinar is only exchanged for rewards in Tane and has no money value.
 */
internal object Sinar { const val NAME = "Sinar"; const val SYMBOL = "SINAR" }

private val ID = Locale.forLanguageTag("id-ID")
private val DATE = DateTimeFormatter.ofPattern("d MMM yyyy", ID)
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

/**
 * The top of the wallet, laid out like a crypto wallet: the token, the balance large with its change over the chosen
 * range, the balance line (7 or 30 days, a finger reads any day), what is held, today's panel and the way to the next
 * Sinar, then the round buttons into the sections. New Sinar arrive as points of light that flow from today's panel into
 * the balance, which rolls up as they land.
 */
@Composable internal fun WalletHero(balance: RewardBalance?, summary: EnergySummary?, sample: Boolean,
                                    ledger: List<LedgerEntry> = emptyList(), section: Int? = null, onSection: ((Int) -> Unit)? = null) {
    val p = palette
    val still = LocalReducedMotion.current
    val context = LocalContext.current
    val big = T.figure.copy(fontSize = capped(48), lineHeight = capped(54), fontWeight = FontWeight.SemiBold)
    val target = balance?.available
    val today = summary?.days?.lastOrNull()
    // Where the balance starts this visit: practice shows today's credit arriving; an account, what came since last seen.
    val start = remember(target == null) {
        target?.let { if (still) it else if (sample) it - (today?.creditedPoints ?: 0) else WalletMemory.seen ?: it }
    }
    val shown = remember { mutableStateOf<Long?>(null) }
    val flow = remember { Animatable(1f) }
    val wave = remember(still) { Animatable(1f) }
    val scope = rememberCoroutineScope()
    var visible by remember { mutableStateOf(false) }
    val tilt = rememberTilt(visible, rest = -.18f)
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
                wave.animateTo(1f, tween(700, easing = Motion.Emphasized))
            }
        }
        flow.animateTo(1f, tween(FLOW_MS, easing = LinearEasing))
    }
    val display = shown.value ?: start
    val anchors = remember { arrayOfNulls<LayoutCoordinates>(3) } // hero, where the light starts, where it lands

    var range by rememberSaveable { mutableIntStateOf(0) }
    val zone = ZoneId.systemDefault()
    val days = if (range == 0) 7 else 30
    val series = remember(target, ledger, days, sample) {
        target?.let { balanceHistory(it, ledger, if (sample) LocalDate.now(ZoneOffset.UTC) else LocalDate.now(zone), days, zone) }
    }

    Box(Modifier.fillMaxWidth().onGloballyPositioned { anchors[0] = it }) {
        Panel(Modifier.padding(vertical = 6.dp)) {
            Row(Modifier.fillMaxWidth().onVisibilityChanged(minFractionVisible = 0f) { visible = it }
                .sinarLight(titleWidth, balanceSize, tilt) { wave.value }, verticalAlignment = Alignment.CenterVertically) {
                SinarCoin(tilt, Modifier.zoom("sinar-coin").onGloballyPositioned { if (today == null) anchors[1] = it })
                Column(Modifier.weight(1f).wrapContentWidth(Alignment.Start).onSizeChanged { titleWidth.intValue = it.width }
                    .padding(start = 10.dp)) {
                    Text(Sinar.NAME, style = T.headline, color = p.ink)
                    Text("${Sinar.SYMBOL} · dari panel surya", style = T.footnote, color = p.secondary)
                }
                if (sample) Text("Contoh", Modifier.clip(RoundedCornerShape(50)).background(p.soft).padding(horizontal = 10.dp, vertical = 4.dp),
                    style = T.caption, color = p.onSoft)
            }
            Row(Modifier.padding(top = 14.dp).onSizeChanged { balanceSize.value = it }, verticalAlignment = Alignment.Bottom) {
                if (display == null) Text("—", style = big, color = p.ink)
                else RollingText(grouped(display), big, p.ink, Modifier.onGloballyPositioned { anchors[2] = it }.clearAndSetSemantics {
                    contentDescription = "${grouped(target ?: display)} ${Sinar.NAME} tersedia${if (sample) ", contoh" else ""}"
                })
                Text(Sinar.NAME, Modifier.padding(start = 8.dp, bottom = 8.dp), style = T.title3, color = p.secondary)
            }
            series?.let { s ->
                val change = s.last().second - s.first().second
                Text(when {
                    change > 0 -> "+${grouped(change)} ${Sinar.NAME} dalam $days hari"
                    change < 0 -> "−${grouped(-change)} ${Sinar.NAME} dalam $days hari"
                    else -> "Tetap dalam $days hari"
                }, style = T.subhead.copy(fontWeight = FontWeight.SemiBold), color = if (change > 0) p.tint else p.secondary)
            }
            when {
                balance == null -> Unit
                !balance.active -> Text("Program belum aktif di akun ini.", style = T.footnote, color = p.secondary)
                balance.reserved > 0 -> Text("${grouped(balance.reserved)} ditahan untuk penukaran", style = T.footnote, color = p.secondary)
            }
            series?.let { s ->
                BalanceChart(s)
                Segmented(listOf("7 hari", "30 hari"), range, { range = it }, Modifier.padding(top = 10.dp))
            }
            today?.let { d ->
                Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(icon(PhosphorPaths.Sun), null, Modifier.size(18.dp).onGloballyPositioned { anchors[1] = it }, tint = p.sun)
                    Text(if (d.windows == 0L) "Panel belum terbaca hari ini" else "Panel hari ini ${wh(d.solarWh)} · +${grouped(d.creditedPoints)} ${Sinar.NAME}",
                        Modifier.padding(start = 8.dp), style = T.subhead, color = p.ink)
                }
            }
            summary?.policy?.let { policy ->
                val share = nextSinarShare(policy)
                val fill = remember { Animatable(if (still) share else 0f) }
                LaunchedEffect(share) { if (still) fill.snapTo(share) else fill.animateTo(share, tween(900, easing = Motion.Emphasized)) }
                Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(8.dp).clip(CircleShape).background(p.fill)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(fill.value).clip(CircleShape).background(p.sun))
                }
                Text("${wh(policy.effectiveWh - policy.remainderWh)} lagi menuju 1 ${Sinar.NAME} berikutnya",
                    Modifier.padding(top = 6.dp), style = T.footnote, color = p.secondary)
            }
            if (onSection != null) Row(Modifier.padding(top = 18.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                WalletAction.entries.forEach { a -> ActionButton(a, section == a.section) { onSection(a.section) } }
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

/** One round wallet button: a filled circle when its section is open. */
@Composable private fun ActionButton(action: WalletAction, selected: Boolean, onClick: () -> Unit) {
    val p = palette
    val still = LocalReducedMotion.current
    val haptics = rememberHaptics()
    val back by animateColorAsState(if (selected) p.tint else p.soft, if (still) snap() else tween(220), label = "Tombol dompet")
    val ink by animateColorAsState(if (selected) p.onTint else p.onSoft, if (still) snap() else tween(220), label = "Ikon dompet")
    Column(Modifier.widthIn(min = 64.dp).clip(RoundedCornerShape(16.dp))
        .selectable(selected, role = Role.Tab) { if (!selected) haptics.tick(); onClick() }.padding(vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(48.dp).clip(CircleShape).background(back), contentAlignment = Alignment.Center) {
            Icon(icon(action.path), null, Modifier.size(22.dp), tint = ink)
        }
        Text(action.label, Modifier.padding(top = 6.dp), style = T.caption, color = if (selected) p.ink else p.secondary, maxLines = 1)
    }
}

private const val SAMPLES = 48

/** A series squeezed into [SAMPLES] points between 0 (its lowest) and 1 (its highest), so two ranges can morph. */
internal fun resample(values: List<Long>): FloatArray {
    val lo = values.min().toFloat(); val hi = values.max().toFloat()
    return FloatArray(SAMPLES) { k ->
        val x = k / (SAMPLES - 1f) * (values.size - 1)
        val i = x.toInt().coerceIn(0, maxOf(0, values.size - 2))
        val v = if (values.size == 1) values[0].toFloat() else values[i] + (values[i + 1] - values[i]) * (x - i)
        if (hi == lo) .5f else (v - lo) / (hi - lo)
    }
}

/**
 * The balance as a line with a soft fill. Changing the range morphs the old line into the new one (ease-in-out, 400 ms,
 * nothing passes its place); a finger on it reads that day.
 */
@Composable private fun BalanceChart(series: List<Pair<LocalDate, Long>>) {
    val p = palette
    val still = LocalReducedMotion.current
    val values = series.map { it.second }
    val target = remember(values) { resample(values) }
    var from by remember { mutableStateOf(target) }
    var to by remember { mutableStateOf(target) }
    val morph = remember { Animatable(1f) }
    LaunchedEffect(target) {
        if (target.contentEquals(to)) return@LaunchedEffect
        val t = morph.value
        val a = from; val b = to
        from = FloatArray(SAMPLES) { a[it] + (b[it] - a[it]) * t }
        to = target
        if (still) morph.snapTo(1f) else { morph.snapTo(0f); morph.animateTo(1f, tween(400, easing = Travel)) }
    }
    var selected by remember(series.size) { mutableIntStateOf(series.lastIndex) }
    val day = series[selected.coerceIn(0, series.lastIndex)]
    Text("${DAY.format(day.first).replaceFirstChar { it.uppercase() }} · ${grouped(day.second)} ${Sinar.NAME}",
        Modifier.padding(top = 14.dp), style = T.footnote, color = p.secondary)
    val haptics = rememberHaptics()
    fun pick(x: Float, width: Float) {
        val next = (x / width * (series.size - 1)).roundToInt().coerceIn(0, series.lastIndex)
        if (selected != next) { haptics.tick(); selected = next }
    }
    val line = p.sun
    val path = remember { Path() }
    val area = remember { Path() }
    val wash = remember(line) { Brush.verticalGradient(listOf(line.copy(alpha = .22f), line.copy(alpha = 0f))) }
    val edge = with(androidx.compose.ui.platform.LocalDensity.current) {
        remember(density) { Stroke(2.5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round) }
    }
    Canvas(Modifier.padding(top = 8.dp).fillMaxWidth().height(110.dp)
        .clearAndSetSemantics { contentDescription = "Saldo ${series.size} hari: dari ${grouped(values.first())} ke ${grouped(values.last())} ${Sinar.NAME}" }
        .nagiScrub().pointerInput(series) { detectTapGestures { pick(it.x, size.width.toFloat()) } }
        .pointerInput(series) { detectHorizontalDragGestures { change, _ -> pick(change.position.x, size.width.toFloat()) } }) {
        val pad = 6.dp.toPx()
        val m = morph.value
        fun y(k: Int) = pad + (1f - (from[k] + (to[k] - from[k]) * m)) * (size.height - pad * 2)
        fun x(k: Int) = pad + k / (SAMPLES - 1f) * (size.width - pad * 2)
        path.apply { rewind(); moveTo(x(0), y(0)); for (k in 1 until SAMPLES) lineTo(x(k), y(k)) }
        area.apply { rewind(); addPath(path); lineTo(x(SAMPLES - 1), size.height); lineTo(x(0), size.height); close() }
        drawPath(area, wash)
        drawPath(path, line, style = edge)
        val share = if (series.size == 1) 1f else selected / (series.size - 1f)
        val sx = pad + share * (size.width - pad * 2)
        val k = (share * (SAMPLES - 1)).roundToInt().coerceIn(0, SAMPLES - 1)
        drawLine(p.separator, Offset(sx, 0f), Offset(sx, size.height), 1.dp.toPx())
        drawCircle(p.cell, 6.dp.toPx(), Offset(sx, y(k)))
        drawCircle(line, 4.dp.toPx(), Offset(sx, y(k)))
    }
}

/** The ledger as a wallet's activity: days newest first, each entry with what it was, its time and its signed amount. */
@Composable internal fun LedgerDays(entries: List<LedgerEntry>, modifier: Modifier = Modifier) {
    val p = palette
    val zone = ZoneId.systemDefault()
    val today = LocalDate.now(zone)
    val days = remember(entries) { entries.sortedByDescending { it.at }.groupBy { it.at.atZone(zone).toLocalDate() } }
    ChartPanel("Riwayat ${Sinar.NAME}", modifier) {
        if (days.isEmpty()) Text("Belum ada ${Sinar.NAME} masuk atau keluar.", Modifier.padding(top = 8.dp), style = T.subhead, color = p.secondary)
        days.forEach { (day, list) ->
            Text(when (day) { today -> "Hari ini"; today.minusDays(1) -> "Kemarin"; else -> DATE.format(day) },
                Modifier.padding(top = 14.dp, bottom = 2.dp), style = T.footnote.copy(fontWeight = FontWeight.SemiBold), color = p.secondary)
            list.forEach { e ->
                val gain = e.points > 0
                val amount = grouped(kotlin.math.abs(e.points))
                Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clearAndSetSemantics {
                    contentDescription = "${if (gain) "Masuk" else "Keluar"} $amount ${Sinar.NAME}, ${e.note}, pukul ${HOUR.format(e.at.atZone(zone))}"
                }, verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(38.dp).clip(CircleShape).background(if (gain) p.sun.copy(alpha = .16f) else p.fill), contentAlignment = Alignment.Center) {
                        Icon(icon(if (gain) PhosphorPaths.Sun else PhosphorPaths.ArrowsLeftRight), null, Modifier.size(18.dp),
                            tint = if (gain) p.sun else p.secondary)
                    }
                    Column(Modifier.weight(1f).padding(start = 12.dp, end = 8.dp)) {
                        Text(e.note, style = T.subhead, color = p.ink, maxLines = 2)
                        Text(HOUR.format(e.at.atZone(zone)), style = T.footnote, color = p.secondary)
                    }
                    Text("${if (gain) "+" else "−"}$amount", style = T.headline.copy(fontFeatureSettings = "tnum"), color = if (gain) p.tint else p.ink)
                }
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
    val grow = remember(days) { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(days) { grow.animateTo(1f, tween(800, easing = Motion.Emphasized)) }
    val top = days.maxOf { it.solarWh }.coerceAtLeast(1.0)
    val day = days[selected]
    val spoken = "Energi panel ${days.size} hari: ${wh(days.sumOf { it.solarWh })}, ${grouped(days.sumOf { it.creditedPoints })} ${Sinar.NAME}"
    ChartPanel("Energi panel", modifier, subtitle = "${longDay(day.day).replaceFirstChar { it.uppercase() }} · " +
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
                Text(shortDay(d.day), Modifier.weight(1f), style = T.caption, color = if (i == selected) p.ink else p.tertiary,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center, maxLines = 1)
            }
        }
        summary.policy?.let { Text("Paling banyak ${grouped(it.dailyCap)} ${Sinar.NAME} sehari.", Modifier.padding(top = 10.dp), style = T.footnote, color = p.secondary) }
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
    val draw = remember(policy) { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(policy) { draw.animateTo(1f, tween(1000, easing = Motion.Emphasized)) }
    val era = eras[selected]
    val zone = ZoneId.systemDefault()
    val whenText = when {
        selected == now -> "sekarang"
        era.startsAt == null -> "sejak awal"
        else -> "mulai ${DATE.format(era.startsAt.atZone(zone))}"
    }
    val nextText = policy.nextHalvingAt?.let { "Halving berikutnya ${DATE.format(it.atZone(zone))}." } ?: "Belum ada jadwal halving."
    ChartPanel("Halving", modifier, subtitle = "Era ${era.index + 1} · 1 ${Sinar.NAME} = ${wh(era.whPerSinar)} · $whenText") {
        // The current era as a track from its start to the next halving, like an epoch bar.
        val span = policy.halvingDays; val next = policy.nextHalvingAt
        if (span != null && next != null && span > 0) {
            val left = Duration.between(Instant.now(), next).toDays().coerceIn(0, span)
            val done = (1f - left.toFloat() / span).coerceIn(0f, 1f)
            val fill = remember(policy) { Animatable(if (still) done else 0f) }
            LaunchedEffect(done) { if (still) fill.snapTo(done) else fill.animateTo(done, tween(900, easing = Motion.Emphasized)) }
            Row(Modifier.padding(top = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Era ${policy.era + 1}", style = T.footnote.copy(fontWeight = FontWeight.SemiBold), color = p.ink)
                Box(Modifier.padding(horizontal = 10.dp).weight(1f).height(8.dp).clip(CircleShape).background(p.fill)) {
                    Box(Modifier.fillMaxHeight().fillMaxWidth(fill.value).clip(CircleShape).background(p.sun))
                }
                Text("Era ${policy.era + 2}", style = T.footnote, color = p.secondary)
            }
            Text("$left hari lagi sampai halving", Modifier.padding(top = 4.dp), style = T.footnote, color = p.secondary)
        }
        if (eras.size > 1) {
            val spoken = "Jadwal halving: era ${policy.era + 1} sekarang, 1 ${Sinar.NAME} per ${wh(policy.effectiveWh)}. $nextText"
            val haptics = rememberHaptics()
            fun pick(x: Float, width: Float) {
                val next = (x / width * eras.size).toInt().coerceIn(0, eras.lastIndex)
                if (selected != next) { haptics.tick(); selected = next }
            }
            val path = remember { Path() }
            val width = with(androidx.compose.ui.platform.LocalDensity.current) { 3.dp.toPx() }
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
                    val color = when { i == now -> p.sun; i < now -> p.tertiary; else -> p.sun.copy(alpha = .45f) }
                    drawPath(path, color, style = if (i > now) dashed else solid)
                }
                drawCircle(if (selected == now) p.sun else p.ink, 6.dp.toPx(), Offset(selected * slot + slot / 2, y(selected)))
            }
        }
        Text(nextText, Modifier.padding(top = 10.dp), style = T.footnote, color = p.secondary)
    }
}

/**
 * Where Sinar is going, said plainly as a plan: today it is exchanged for rewards in Tane only; an ERC-20 token on
 * Ethereum and a swap to USDT come later and are not live.
 */
@Composable internal fun OnChainPlan(modifier: Modifier = Modifier) {
    val p = palette
    ChartPanel("Rencana ${Sinar.NAME}", modifier) {
        listOf(
            Triple("Sekarang", "Tukar ${Sinar.NAME} dengan hadiah di Tane. Belum bernilai uang.", true),
            Triple("Berikutnya", "${Sinar.NAME} menjadi token ERC-20 di Ethereum (${Sinar.SYMBOL}), tersimpan di dompet Anda sendiri.", false),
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
