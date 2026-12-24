package id.smartagro.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale

internal const val YEAR_WEEKS = 53

internal class YearOfWatering(val start: LocalDate, val counts: IntArray, val days: Int)

internal fun yearOfWatering(entries: List<CareEntry>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): YearOfWatering {
    val start = today.minusDays((today.dayOfWeek.value - DayOfWeek.MONDAY.value).toLong() + (YEAR_WEEKS - 1) * 7L)
    val counts = IntArray(YEAR_WEEKS * 7)
    for (e in entries) {
        if (e.kind != "watering") continue
        val i = ChronoUnit.DAYS.between(start, e.observedAt.atZone(zone).toLocalDate())
        if (i in counts.indices) counts[i.toInt()]++
    }
    return YearOfWatering(start, counts, ChronoUnit.DAYS.between(start, today).toInt() + 1)
}

/** Same seeded practice year as the web (exampleYear): every 2–4 days, every 1–2 in the dry season (June–October). */
internal fun exampleYear(potId: String, now: Instant, zone: ZoneId = ZoneId.systemDefault()): List<CareEntry> {
    var seed = potId.fold(7L) { h, c -> (h * 31 + c.code) and 0xFFFFFFFFL }
    fun rand(): Double { seed = (seed * 1664525L + 1013904223L) and 0xFFFFFFFFL; return seed / 4294967296.0 }
    val out = mutableListOf<CareEntry>()
    var at = now.minus((YEAR_WEEKS * 7L - 3), ChronoUnit.DAYS)
    while (at < now) {
        val month = at.atZone(zone).monthValue
        val dry = month in 6..10
        out += CareEntry("contoh-${at.toEpochMilli()}", potId, "watering", at, at, 200.0, "")
        if (dry && rand() < 0.3) at.plus(8, ChronoUnit.HOURS).let { out += CareEntry("contoh-${at.toEpochMilli()}-sore", potId, "watering", it, it, 150.0, "") }
        at = at.plus((if (dry) 1 + (rand() * 2).toInt() else 2 + (rand() * 3).toInt()).toLong(), ChronoUnit.DAYS)
    }
    return out
}

/** The journal that streaks and recaps read: practice mode shows the same example history
 *  as "Setahun merawat" (one per practice pot) with today's practice notes on top; a real account always uses its own notes. */
internal fun shownJournal(state: AppState, now: Instant): List<CareEntry> =
    if (state.demo && ZoneId.systemDefault().let { zone -> state.careJournal.all { it.observedAt.atZone(zone).toLocalDate() == now.atZone(zone).toLocalDate() } })
        state.units.flatMap { exampleYear(it.id, now) } + state.careJournal else state.careJournal

private operator fun YearOfWatering.get(date: LocalDate): Int {
    val i = ChronoUnit.DAYS.between(start, date)
    return if (i in 0L until days.toLong()) counts[i.toInt()] else 0
}

internal fun monthTotals(year: YearOfWatering, today: LocalDate): List<Pair<YearMonth, Int>> {
    val current = YearMonth.from(today)
    return List(12) { index ->
        val month = current.minusMonths(11L - index)
        val last = if (month == current) today.dayOfMonth else month.lengthOfMonth()
        month to (1..last).sumOf { year[month.atDay(it)] }
    }
}

private val indonesia = Locale.forLanguageTag("id-ID")
private fun YearMonth.name() = month.getDisplayName(TextStyle.FULL, indonesia)

@Composable internal fun YearCareCard(entries: List<CareEntry>, examplePotId: String?, visited: MutableState<Boolean> = remember { mutableStateOf(false) }) {
    val p = palette
    val still = LocalReducedMotion.current
    val haptics = rememberHaptics()
    val context = LocalContext.current
    val today = LocalDate.now()
    val example = examplePotId != null && entries.none { it.kind == "watering" }
    val year = remember(entries, examplePotId, today) {
        yearOfWatering(if (example) exampleYear(examplePotId!!, Instant.now()) else entries, today)
    }
    val months = remember(year) { monthTotals(year, today) }
    var choice by remember(today, examplePotId) { mutableStateOf<Int?>(null) }
    val (selected, count) = months[choice ?: months.lastIndex]
    val enter = remember { !visited.value }
    // One pour for the whole year: the months fill from the oldest to this one.
    val pour = remember { Animatable(if (enter && !still) 0f else 1f) }
    LaunchedEffect(Unit) {
        visited.value = true
        if (enter && !still) {
            UiSounds.play(context, UiSounds.Cue.Rise)
            pour.animateTo(1f, settle(1.4f))
        }
    }
    val soil = remember { soilPictures(context.resources) }

    ChartPanel("Setahun merawat") {
        Text(if (choice == null) "${grouped(months.sumOf { it.second }.toLong())} kali siram dalam setahun" else "${selected.name()} · $count kali siram",
            style = T.subhead, color = p.secondary)
        val measurer = rememberTextMeasurer()
        val peak = months.maxOf { it.second }.coerceAtLeast(1)
        val density = LocalDensity.current
        BoxWithConstraints(Modifier.padding(top = 12.dp).fillMaxWidth()) {
            val labelWidth = months.maxOf { measurer.measure(it.first.name().take(3), T.caption).size.width }
            val wide = labelWidth + with(density) { 2.dp.roundToPx() } <= constraints.maxWidth / 12
            val width = maxOf(maxWidth, with(density) { (measurer.measure("M", T.caption).size.width.toDp() + 2.dp) * 12 })
            Row(Modifier.horizontalScroll(rememberScrollState(), reverseScrolling = true).width(width).selectableGroup()) {
                months.forEachIndexed { i, (month, n) ->
                    val on = choice == i
                    val name = month.name()
                    val height = animateFloatAsState(n.toFloat() / peak, if (still) snap() else Motion.element(), label = "Air bulan")
                    val light = animateFloatAsState(if (choice == null || on) 1f else .45f,
                        Motion.fade(if (still) Motion.REDUCED_FADE else 220), label = "Bulan pilihan")
                    Column(Modifier.weight(1f).selectable(on, interactionSource = null, indication = null, role = Role.Tab) {
                        haptics.tick(); UiSounds.play(context, UiSounds.Cue.Press); choice = if (on) null else i
                    }.semantics { contentDescription = "$name, $n kali siram" }, horizontalAlignment = Alignment.CenterHorizontally) {
                        // Twelve cuts out of one slab of earth, soaked as high as the month was watered.
                        Spacer(Modifier.padding(horizontal = 2.dp).fillMaxWidth().height(112.dp).graphicsLayer { alpha = light.value }
                            .clip(RoundedCornerShape(8.dp)).drawBehind {
                                val (dry, wet) = soil
                                val w = dry.width / 12
                                val from = IntOffset(w * i, 0)
                                val part = IntSize(w, (w * size.height / size.width).toInt().coerceIn(1, dry.height))
                                val to = IntSize(size.width.toInt() + 1, size.height.toInt() + 1)
                                drawImage(dry, from, part, IntOffset.Zero, to, filterQuality = FilterQuality.Medium)
                                val share = height.value * (pour.value * 1.6f - i * .05f).coerceIn(0f, 1f)
                                if (share > .002f) {
                                    val y = size.height * (1f - share)
                                    clipRect(top = y) { drawImage(wet, from, part, IntOffset.Zero, to, filterQuality = FilterQuality.Medium) }
                                    drawLine(Color(0xFFD9EEF4), Offset(0f, y), Offset(size.width, y), 1.5.dp.toPx(), alpha = .85f)
                                }
                                if (p.dark) drawRect(Color(0xFF0E0906), alpha = .3f)
                            })
                        Text(name.take(if (wide) 3 else 1), Modifier.padding(top = 6.dp).clearAndSetSemantics {},
                            style = T.caption, color = if (on || choice == null && i == months.lastIndex) p.ink else p.secondary)
                    }
                }
            }
        }
        if (example) Text("Contoh setahun latihan. Siram yang Anda catat akan menggantikannya.", style = T.footnote, color = p.secondary,
            modifier = Modifier.padding(top = 8.dp))
    }
}
