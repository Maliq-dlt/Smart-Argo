package id.smartagro.app

import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import kotlin.math.sin
import kotlin.math.PI
import androidx.compose.foundation.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import java.time.temporal.ChronoUnit
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** One day of watering: how often, and how much where the amount was noted. */
internal class DayWater(val day: LocalDate, val times: Int, val ml: Double)

internal fun mondayOf(day: LocalDate): LocalDate = day.minusDays(day.dayOfWeek.value - 1L)

/** A calendar week, Monday to Sunday; [back] weeks before the one [today] is in. */
internal fun weekOfWater(notes: List<CareEntry>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault(), back: Int = 0): List<DayWater> {
    val monday = mondayOf(today).minusWeeks(back.toLong())
    val byDay = notes.filter { it.kind == "watering" }.groupBy { it.observedAt.atZone(zone).toLocalDate() }
    return List(7) { i ->
        val day = monday.plusDays(i.toLong())
        val poured = byDay[day].orEmpty()
        DayWater(day, poured.size, poured.sumOf { it.amountMl ?: 0.0 })
    }
}

internal fun litres(ml: Double): String = if (ml < 999.5) "${ml.roundToInt()} mL"
    else String.format(ID_LOCALE, "%.2f", ml / 1000).trimEnd('0').trimEnd(',') + " liter"

/** How many weeks can be looked back on. The oldest one is left out while the server still has notes from it. */
internal fun weeksOfWater(notes: List<CareEntry>, today: LocalDate, zone: ZoneId, complete: Boolean): Int {
    val oldest = notes.filter { it.kind == "watering" }.minOfOrNull { it.observedAt }?.atZone(zone)?.toLocalDate() ?: return 1
    return (ChronoUnit.WEEKS.between(mondayOf(oldest), mondayOf(today)).toInt() + if (complete) 1 else 0).coerceIn(1, 53)
}

/** "21 sampai 27 Desember", or both months when the week crosses one. */
internal fun weekSpan(from: LocalDate, to: LocalDate): String =
    "${if (from.month == to.month) from.dayOfMonth.toString() else dayMonth.format(from)} sampai ${dayMonth.format(to)}"

internal fun waterSentence(week: List<DayWater>, today: LocalDate, picked: LocalDate? = null): String {
    val days = if (picked == null) week else week.filter { it.day == picked }
    val times = days.sumOf { it.times }
    val much = days.sumOf { it.ml }.takeIf { it > 0 }?.let { ", ${litres(it)}" }.orEmpty()
    val name = picked?.dayOfWeek?.getDisplayName(TextStyle.FULL, ID_LOCALE)
    val span = when (ChronoUnit.WEEKS.between(week.first().day, mondayOf(today))) {
        0L -> "Minggu ini"
        1L -> "Minggu lalu"
        else -> "${dayMonth.format(week.first().day)} sampai ${dayMonth.format(week.last().day)}"
    }
    return when {
        name != null && times == 0 -> "$name tidak disiram."
        name != null -> "$name disiram $times kali$much."
        times == 0 && week.last().day >= today -> "Minggu ini belum ada siraman."
        times == 0 -> "$span tidak ada siraman."
        else -> "$span $times kali menyiram$much."
    }
}

internal fun Path.drop(x: Float, bottom: Float, r: Float) {
    val y = bottom - r
    reset()
    moveTo(x, y - 1.75f * r)
    cubicTo(x + .42f * r, y - 1.02f * r, x + r, y - .55f * r, x + r, y)
    cubicTo(x + r, y + .552f * r, x + .552f * r, y + r, x, y + r)
    cubicTo(x - .552f * r, y + r, x - r, y + .552f * r, x - r, y)
    cubicTo(x - r, y - .55f * r, x - .42f * r, y - 1.02f * r, x, y - 1.75f * r)
    close()
}

/** The same sentence without the amount, which stands beside the jug as a number. */
internal fun wateringWords(week: List<DayWater>, today: LocalDate, picked: LocalDate? = null): String =
    waterSentence(week.map { DayWater(it.day, it.times, 0.0) }, today, picked)

/**
 * The water of a week in a glass jug, with the days under it: picking a day leaves only that day's water in the jug. A
 * swipe over the days to the right, or the arrow, goes a week back.
 */
@Composable internal fun WaterWeeks(notes: List<CareEntry>, today: LocalDate, zone: ZoneId, weeks: Int, picked: LocalDate?, onPick: (LocalDate?) -> Unit, modifier: Modifier = Modifier) {
    val pager = rememberPagerState { weeks }
    val scope = rememberCoroutineScope()
    val still = LocalReducedMotion.current
    val pick by rememberUpdatedState(onPick)
    val context = androidx.compose.ui.platform.LocalContext.current
    // The jug keeps one size for every week, so more water always stands higher.
    val recent = remember(notes, zone, today) { val from = mondayOf(today).minusWeeks(3); notes.filter { it.kind == "watering" && !it.observedAt.atZone(zone).toLocalDate().isBefore(from) }.groupBy { mondayOf(it.observedAt.atZone(zone).toLocalDate()) }.values.maxOfOrNull { d -> d.sumOf { it.amountMl ?: 0.0 } } ?: 0.0 }
    // The drops keep one scale, so a bigger drop means more water in any week.
    val most = remember(notes, zone) { notes.filter { it.kind == "watering" }.groupBy { it.observedAt.atZone(zone).toLocalDate() }.values.maxOfOrNull { d -> d.sumOf { it.amountMl ?: 0.0 } } ?: 0.0 }
    LaunchedEffect(pager) { snapshotFlow { pager.currentPage }.drop(1).collect { pick(null) } }
    fun turn(by: Int) { scope.launch { (pager.currentPage + by).coerceIn(0, weeks - 1).let { if (still) pager.scrollToPage(it) else pager.animateScrollToPage(it, animationSpec = Motion.screen()) } } }
    // A day under the jug fills at the moment its drop lands in it.
    val pours = rememberFirst("Tetes")
    // The number rises with the water that is in the jug, never back down.
    val poured = remember { mutableFloatStateOf(if (pours) 0f else 1f) }
    val fallen = remember { mutableStateListOf(*Array(7) { !pours }) }
    Column(modifier) {
        val shown = remember(notes, today, zone, pager.currentPage) { weekOfWater(notes, today, zone, pager.currentPage) }
        val one = picked?.takeIf { d -> shown.any { it.day == d } }
        val ml = shown.filter { one == null || it.day == one }.sumOf { it.ml }
        val (number, unit) = litres(ml).split(" ").let { it[0] to it[1] }
        Box(Modifier.fillMaxWidth().padding(top = 4.dp)) {
            Column(Modifier.padding(start = 20.dp, top = 18.dp).semantics(mergeDescendants = true) { contentDescription = waterSentence(shown, today, one); liveRegion = LiveRegionMode.Polite }) {
                // The number grows with the water: it counts up once, then rolls from week to week.
                CountingText("Liter", ml, T.figure.copy(fontSize = capped(60, 1.1f), lineHeight = capped(64, 1.1f)), palette.ink, Modifier.clearAndSetSemantics { }, along = poured) { v -> if (v == ml) number else if (unit == "mL") v.roundToInt().toString() else String.format(ID_LOCALE, "%.1f", v / 1000) }
                Text(unit, Modifier.clearAndSetSemantics { }, style = T.title2, color = palette.ink)
                Text(wateringWords(shown, today, one), Modifier.padding(top = 10.dp).widthIn(max = 124.dp).clearAndSetSemantics { }, style = T.subhead.copy(fontSize = capped(15, 1.8f), lineHeight = capped(20, 1.8f)), color = palette.secondary)
            }
            WaterJug(onPour = { if (it > poured.floatValue) poured.floatValue = it }, days = remember(shown, one) { shown.map { if (one == null || it.day == one) it.ml else 0.0 } }, mostMl = maxOf(recent, shown.sumOf { it.ml }), modifier = Modifier.align(Alignment.TopEnd).padding(end = 6.dp).height(256.dp).aspectRatio(JUG_RATIO)) { fallen[it] = true }
        }
        Row(Modifier.fillMaxWidth().heightIn(min = 10.dp).padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(weekSpan(shown.first().day, shown.last().day), Modifier.weight(1f), style = T.subhead, color = palette.secondary)
            if (weeks > 1) {
                WeekArrow(PhosphorPaths.CaretLeftBold, "Minggu sebelumnya", pager.currentPage < weeks - 1) { turn(1) }
                WeekArrow(PhosphorPaths.CaretRightBold, "Minggu berikutnya", pager.currentPage > 0) { turn(-1) }
            }
        }
        HorizontalPager(pager, Modifier.fillMaxWidth().padding(top = 6.dp), reverseLayout = true, key = { it }) { back ->
            WeekDrops(remember(notes, today, zone, back) { weekOfWater(notes, today, zone, back) }, today, most, picked, fallen, { UiSounds.play(context, UiSounds.Cue.Watered); onPick(it) }, Modifier.padding(horizontal = 10.dp))
        }
    }
}

@Composable private fun WeekArrow(path: String, label: String, enabled: Boolean, onClick: () -> Unit) {
    val strength = animateFloatAsState(if (enabled) 1f else .3f, Motion.fade(), label = "Panah minggu")
    Box(Modifier.size(44.dp).clip(CircleShape).clickable(enabled = enabled, role = Role.Button, onClick = onClick).semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
        Icon(icon(path), null, Modifier.size(16.dp).graphicsLayer { alpha = strength.value }, tint = palette.ink)
    }
}

/**
 * Monday to Sunday as drops. The drop's area is the water poured, an empty outline is a day without, and a dot is a day still
 * to come. Tapping one asks about that day.
 */
@Composable private fun WeekDrops(week: List<DayWater>, today: LocalDate, most: Double, picked: LocalDate?, fallen: List<Boolean>, onPick: (LocalDate?) -> Unit, modifier: Modifier = Modifier) {
    val p = palette
    val still = LocalReducedMotion.current
    val haptics = rememberHaptics()
    Row(modifier.fillMaxWidth().selectableGroup()) {
        week.forEachIndexed { i, d ->
            val on = d.day == picked
            val filled = animateFloatAsState(if (fallen[i]) 1f else 0f, if (still) snap() else settle(.7f), label = "Tetes terisi")
            val ahead = d.day > today
            val size = animateFloatAsState(if (d.times == 0) .34f else .5f + .5f * sqrt(d.ml / most.coerceAtLeast(1.0)).toFloat().coerceAtMost(1f), if (still) snap() else Motion.element(), label = "Tetes")
            val strength = animateFloatAsState(if (picked == null || on) 1f else .4f, Motion.fade(), label = "Hari pilihan")
            val path = remember { Path() }
            val wave = remember { Path() }
            Column(Modifier.weight(1f).clip(RoundedCornerShape(16.dp)).selectable(on, enabled = !ahead, interactionSource = null, indication = null, role = Role.Tab) {
                haptics.tick(); onPick(if (on) null else d.day)
            }.semantics(mergeDescendants = true) { contentDescription = if (ahead) "${d.day.dayOfWeek.getDisplayName(TextStyle.FULL, ID_LOCALE)} belum tiba." else (if (d.day == today) "Hari ini. " else "") + waterSentence(week, today, d.day) }.padding(vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally) {
                Canvas(Modifier.size(36.dp, 44.dp).graphicsLayer { alpha = strength.value }) {
                    if (ahead) { drawCircle(p.tertiary, 2.dp.toPx(), Offset(this.size.width / 2, this.size.height - 8.dp.toPx())); return@Canvas }
                    path.drop(this.size.width / 2, this.size.height - 3.dp.toPx(), 14.dp.toPx() * size.value)
                    if (d.times == 0 || filled.value < 1f) drawPath(path, if (d.times == 0) p.secondary else p.water, style = Stroke(1.25.dp.toPx()))
                    if (d.times > 0) clipPath(path) {
                        // The water rises in the drop with a small swell that flattens as it fills.
                        val f = filled.value
                        val top = this.size.height - 3.dp.toPx() - 14.dp.toPx() * size.value * 2.8f * f
                        val swell = 2.5.dp.toPx() * sin(f * PI.toFloat())
                        wave.rewind(); wave.moveTo(0f, top)
                        for (n in 0..12) wave.lineTo(this.size.width * n / 12, top + swell * sin(n * .7f + f * 9f))
                        wave.lineTo(this.size.width, this.size.height); wave.lineTo(0f, this.size.height); wave.close()
                        drawPath(wave, Brush.verticalGradient(listOf(lerp(p.water, Color.White, .28f), p.water)))
                        drawCircle(Color.White, 2.2.dp.toPx() * size.value, Offset(this.size.width / 2 - 5.dp.toPx() * size.value, this.size.height - 3.dp.toPx() - 17.dp.toPx() * size.value), alpha = .55f * f)
                    }
                }
                // The day by name and date; today is the filled one, a picked day has a ring.
                val now = d.day == today
                Text(d.day.dayOfWeek.getDisplayName(TextStyle.SHORT, ID_LOCALE), Modifier.padding(top = 6.dp).clearAndSetSemantics { }, maxLines = 1, softWrap = false,
                    style = T.footnote.copy(fontSize = capped(13, 1.15f), lineHeight = capped(17, 1.15f), fontWeight = if (on || now) FontWeight.SemiBold else FontWeight.Normal), color = if (ahead) p.secondary else p.ink)
                Box(Modifier.padding(top = 4.dp).size(32.dp).background(if (now) p.ink else Color.Transparent, CircleShape)
                    .border(1.5.dp, if (on && !now) p.ink else Color.Transparent, CircleShape).clearAndSetSemantics { }, contentAlignment = Alignment.Center) {
                    Text(d.day.dayOfMonth.toString(), style = T.subhead.copy(fontSize = capped(15, 1.15f), lineHeight = capped(18, 1.15f), fontWeight = if (on || now) FontWeight.SemiBold else FontWeight.Normal),
                        color = if (now) p.canvas else if (ahead) p.secondary else p.ink, maxLines = 1, softWrap = false)
                }
            }
        }
    }
}

/** The pots themselves as the choice: they stand on the page, and the one asked about keeps its full colour. */
@Composable internal fun PotShelf(pots: List<Pot>, picked: String?, onPick: (Pot) -> Unit, modifier: Modifier = Modifier) {
    val p = palette
    val haptics = rememberHaptics()
    val seat = if (largeText()) 124.dp else 88.dp
    Row(modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp).selectableGroup()) {
        pots.forEach { pot ->
            key(pot.id) {
                val on = pot.id == picked
                val strength = animateFloatAsState(if (picked == null || on) 1f else .45f, Motion.fade(), label = "Pot pilihan")
                val line = animateFloatAsState(if (on) 1f else 0f, Motion.fade(), label = "Garis pot")
                Column(Modifier.width(seat).selectable(on, interactionSource = null, indication = null, role = Role.Tab) { haptics.tick(); onPick(pot) }
                    .graphicsLayer { alpha = strength.value }.padding(4.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    SmallPot(pot.species, Modifier.size(60.dp, 68.dp))
                    Text(pot.name, Modifier.padding(top = 4.dp), style = T.footnote, color = p.ink, textAlign = TextAlign.Center,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Spacer(Modifier.padding(top = 6.dp).size(22.dp, 3.dp).drawBehind {
                        val w = size.width * line.value
                        drawRoundRect(p.ink, Offset((size.width - w) / 2, 0f), Size(w, size.height), CornerRadius(size.height / 2), alpha = line.value)
                    })
                }
            }
        }
    }
}

/** A note next to the picture of the pot it was about. */
@Composable internal fun GardenNote(entry: CareEntry, pot: Pot?, line: Boolean) {
    val p = palette
    val stack = largeText()
    val water = entry.kind == "watering"
    val note = if (entry.kind == "inspection") inspectionText(entry.notes) else entry.notes
    val detail = listOf(hhmm(entry.observedAt), if (water) "" else careLabel(entry.kind), note).filter(String::isNotBlank).joinToString(", ")
    val amount = entry.amountMl?.let(::litres)
    Row(Modifier.fillMaxWidth().then(if (pot != null) Modifier.clickable(role = Role.Button, onClickLabel = "Buka pot") { pot.open() } else Modifier)
        .drawBehind { if (line) drawLine(p.separator, Offset(88.dp.toPx(), 0f), Offset(size.width - 20.dp.toPx(), 0f), 1f) }
        .semantics(mergeDescendants = true) { }.padding(horizontal = 20.dp, vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        if (pot != null) SmallPot(pot.species, Modifier.size(52.dp, 58.dp)) else Spacer(Modifier.size(52.dp, 58.dp))
        Column(Modifier.weight(1f)) {
            Text(pot?.name ?: "Pot yang sudah dilepas", style = T.body.copy(fontWeight = FontWeight.Medium), color = p.ink)
            Text(detail, Modifier.padding(top = 2.dp), style = T.subhead, color = p.secondary)
            if (stack && amount != null) Text(amount, Modifier.padding(top = 2.dp), style = T.body.copy(fontWeight = FontWeight.Medium), color = p.ink)
        }
        if (!stack && amount != null) Text(amount, style = T.body.copy(fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum"), color = p.ink)
    }
}
