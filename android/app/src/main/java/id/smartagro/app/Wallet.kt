package id.smartagro.app

import androidx.compose.animation.core.Animatable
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.TextStyle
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
import kotlin.math.roundToLong

/**
 * The program's unit, named once (section 14): the server still calls it points; people see "Sinar", the light the panel
 * turned into something. A rename is this one line. ERC-20 on Ethereum and a USDT swap are a plan, not live (see
 * [OnChainPlan]); until then a Sinar is only exchanged for rewards in Tane and has no money value.
 */
internal object Sinar { const val NAME = "Sinar"; const val SYMBOL = "SINAR" }

private val ID = Locale.forLanguageTag("id-ID")
private val DATE = DateTimeFormatter.ofPattern("d MMM yyyy", ID)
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
    Row(modifier.heightIn(min = 32.dp).clip(RoundedCornerShape(50)).background(p.soft)
        .clickable(role = Role.Button, onClickLabel = "Buka dompet ${Sinar.NAME}", onClick = onClick)
        .clearAndSetSemantics { contentDescription = "${grouped(available)} ${Sinar.NAME}. Buka dompet" }
        .padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        Icon(icon(PhosphorPaths.Sun), null, Modifier.size(16.dp), tint = p.sun)
        Text(grouped(available), style = T.footnote.copy(fontWeight = FontWeight.SemiBold), color = p.onSoft, maxLines = 1)
    }
}

/** A whole number that counts up to each new value (from zero when it first shows), never past it. */
@Composable private fun RollingCount(value: Long, style: TextStyle, color: Color, modifier: Modifier = Modifier) {
    val still = LocalReducedMotion.current
    val shown = remember { Animatable(if (still) value.toFloat() else 0f) }
    LaunchedEffect(value) { if (still) shown.snapTo(value.toFloat()) else shown.animateTo(value.toFloat(), tween(900, easing = Motion.Emphasized)) }
    Text(grouped(shown.value.roundToLong()), modifier, style = style, color = color, maxLines = 1)
}

/**
 * The top of the wallet: the balance large, what is held for a reservation, then today's panel energy turning into Sinar
 * and how far the carried Wh is toward the next one.
 */
@Composable internal fun WalletHero(balance: RewardBalance?, summary: EnergySummary?, sample: Boolean) {
    val p = palette
    val big = T.largeTitle.copy(fontSize = capped(48), lineHeight = capped(54))
    Panel(Modifier.padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.Bottom) {
            if (balance == null) Text("—", style = big, color = p.ink)
            else RollingCount(balance.available, big, p.ink, Modifier.clearAndSetSemantics {
                contentDescription = "${grouped(balance.available)} ${Sinar.NAME} tersedia${if (sample) ", contoh" else ""}"
            })
            Text(Sinar.NAME, Modifier.padding(start = 8.dp, bottom = 8.dp).weight(1f), style = T.title3, color = p.secondary)
            if (sample) Text("Contoh", Modifier.clip(RoundedCornerShape(50)).background(p.soft).padding(horizontal = 10.dp, vertical = 4.dp),
                style = T.caption, color = p.onSoft)
        }
        when {
            balance == null -> Unit
            !balance.active -> Text("Program belum aktif di akun ini.", style = T.footnote, color = p.secondary)
            balance.reserved > 0 -> Text("${grouped(balance.reserved)} ditahan untuk penukaran", style = T.footnote, color = p.secondary)
        }
        summary?.days?.lastOrNull()?.let { today ->
            Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(icon(PhosphorPaths.Sun), null, Modifier.size(18.dp), tint = p.sun)
                Text(if (today.windows == 0L) "Panel belum terbaca hari ini" else "Panel hari ini ${wh(today.solarWh)} · +${grouped(today.creditedPoints)} ${Sinar.NAME}",
                    Modifier.padding(start = 8.dp), style = T.subhead, color = p.ink)
            }
        }
        summary?.policy?.let { policy ->
            val still = LocalReducedMotion.current
            val share = nextSinarShare(policy)
            val fill = remember { Animatable(if (still) share else 0f) }
            LaunchedEffect(share) { if (still) fill.snapTo(share) else fill.animateTo(share, tween(900, easing = Motion.Emphasized)) }
            Box(Modifier.padding(top = 10.dp).fillMaxWidth().height(8.dp).clip(CircleShape).background(p.fill)) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(fill.value).clip(CircleShape).background(p.sun))
            }
            Text("${wh(policy.effectiveWh - policy.remainderWh)} lagi menuju 1 ${Sinar.NAME} berikutnya",
                Modifier.padding(top = 6.dp), style = T.footnote, color = p.secondary)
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
        fun pick(x: Float, width: Float) { selected = (x / width * days.size).toInt().coerceIn(0, days.lastIndex) }
        Canvas(Modifier.padding(top = 14.dp).fillMaxWidth().height(120.dp).clearAndSetSemantics { contentDescription = spoken }
            .pointerInput(days) { detectTapGestures { pick(it.x, size.width.toFloat()) } }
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
        if (eras.size > 1) {
            val spoken = "Jadwal halving: era ${policy.era + 1} sekarang, 1 ${Sinar.NAME} per ${wh(policy.effectiveWh)}. $nextText"
            fun pick(x: Float, width: Float) { selected = (x / width * eras.size).toInt().coerceIn(0, eras.lastIndex) }
            Canvas(Modifier.padding(top = 14.dp).fillMaxWidth().height(110.dp).clearAndSetSemantics { contentDescription = spoken }
                .pointerInput(eras) { detectTapGestures { pick(it.x, size.width.toFloat()) } }
                .pointerInput(eras) { detectHorizontalDragGestures { change, _ -> pick(change.position.x, size.width.toFloat()) } }) {
                val slot = size.width / eras.size
                val stroke = 3.dp.toPx()
                val pad = stroke
                val usable = size.height - pad * 2
                // Height = Sinar per Wh relative to the first era: 1, 1/2, 1/4 … so each step is half the one before.
                fun y(i: Int) = pad + usable * (1f - (eras[0].whPerSinar / eras[i].whPerSinar).toFloat())
                val shown = draw.value * eras.size
                eras.indices.forEach { i ->
                    val part = (shown - i).coerceIn(0f, 1f)
                    if (part <= 0f) return@forEach
                    val path = Path().apply {
                        moveTo(i * slot, if (i == 0) y(0) else y(i - 1))
                        lineTo(i * slot, y(i))
                        lineTo(i * slot + slot * part, y(i))
                    }
                    val color = when { i == now -> p.sun; i < now -> p.tertiary; else -> p.sun.copy(alpha = .45f) }
                    drawPath(path, color, style = Stroke(stroke, cap = androidx.compose.ui.graphics.StrokeCap.Round,
                        pathEffect = if (i > now) PathEffect.dashPathEffect(floatArrayOf(10f, 8f)) else null))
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
