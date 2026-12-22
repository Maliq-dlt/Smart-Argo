package id.smartagro.app

import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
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
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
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
import kotlinx.coroutines.delay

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

internal fun monthGrid(month: YearMonth) = (month.atDay(1).dayOfWeek.value - 1) to month.lengthOfMonth()

private val indonesia = Locale.forLanguageTag("id-ID")
private fun YearMonth.name() = month.getDisplayName(TextStyle.FULL, indonesia)
private fun YearOfWatering.summary(date: LocalDate) =
    "${DAY.format(date)} · " + when (val n = this[date]) {
        0 -> "tidak disiram"
        else -> "disiram $n kali"
    }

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
    var picked by remember(today, examplePotId) { mutableStateOf<LocalDate?>(null) }
    val (selected, count) = months[choice ?: months.lastIndex]
    val subtitle = picked?.let { year.summary(it) } ?: if (choice == null)
        "${months.sumOf { it.second }} kali siram dalam setahun" else "${selected.name()} · $count kali siram"
    LaunchedEffect(picked) {
        if (picked != null) { delay(4000); picked = null }
    }
    val enter = remember { !visited.value }
    LaunchedEffect(Unit) {
        visited.value = true
        if (enter && !still) UiSounds.play(context, UiSounds.Cue.Rise)
    }
    fun tick() { haptics.tick(); UiSounds.play(context, UiSounds.Cue.Press) }

    ChartPanel("Setahun merawat") {
        val measurer = rememberTextMeasurer()
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val lines = measurer.measure("Minggu, 28 September · disiram 99 kali", T.subhead, constraints = constraints).lineCount
            Text(subtitle, style = T.subhead, color = p.secondary, minLines = lines)
        }
        val peak = months.maxOf { it.second }.coerceAtLeast(1)
        val density = LocalDensity.current
        BoxWithConstraints(Modifier.padding(vertical = 12.dp).fillMaxWidth()) {
            val labelWidth = months.maxOf { measurer.measure(it.first.name().take(3), T.caption).size.width }
            val wide = labelWidth + with(density) { 2.dp.roundToPx() } <= constraints.maxWidth / 12
            val width = maxOf(maxWidth, with(density) { (measurer.measure("M", T.caption).size.width.toDp() + 2.dp) * 12 })
            Row(Modifier.horizontalScroll(rememberScrollState(), reverseScrolling = true).width(width).selectableGroup()) {
                months.forEachIndexed { i, (month, n) ->
                    val on = month == selected
                    val name = month.name()
                    val color = animateColorAsState(if (on) p.tint else p.leaf.copy(alpha = .55f),
                        Motion.fade(if (still) Motion.REDUCED_FADE else 220), label = "Bulan pilihan")
                    val show = remember { Animatable(if (enter) 0f else 1f) }
                    LaunchedEffect(still) {
                        if (show.value == 1f) return@LaunchedEffect
                        if (still) show.animateTo(1f, Motion.fade(Motion.REDUCED_FADE))
                        else show.animateTo(1f, tween(500, i * 25, Motion.EaseOut))
                    }
                    val fraction = n.toFloat() / peak
                    val height = remember(month) { Animatable(fraction) }
                    var previous by remember(month) { mutableIntStateOf(n) }
                    LaunchedEffect(n, peak, still) {
                        // A new record would otherwise leave the tallest bar fixed at 100%.
                        if (!still && n > previous && n == peak) height.snapTo(previous.toFloat() / peak)
                        previous = n
                        if (still) height.snapTo(fraction) else height.animateTo(fraction, Motion.element())
                    }
                    Column(Modifier.weight(1f).selectable(on, interactionSource = null, indication = null, role = Role.Tab) {
                        if (!on || picked != null) { tick(); choice = i; picked = null }
                    }.semantics { contentDescription = "$name, $n kali siram" }, horizontalAlignment = Alignment.CenterHorizontally) {
                        Spacer(Modifier.fillMaxWidth(.72f).height(72.dp).background(p.fill, RoundedCornerShape(6.dp))
                            .drawBehind {
                                val h = size.height * if (still) fraction else height.value * show.value
                                drawRoundRect(color.value, Offset(0f, size.height - h), Size(size.width, h),
                                    CornerRadius(6.dp.toPx()), alpha = if (still) show.value else 1f)
                            })
                        Text(name.take(if (wide) 3 else 1), Modifier.padding(top = 4.dp).clearAndSetSemantics {},
                            style = T.caption, color = if (on) p.tint else p.secondary)
                    }
                }
            }
        }
        val shift = with(LocalDensity.current) { 8.dp.roundToPx() }
        AnimatedContent(selected, modifier = if (still) Modifier else Modifier.animateContentSize(Motion.element()),
            transitionSpec = {
                val dx = if (targetState > initialState) shift else -shift
                val change = if (still) fadeIn(Motion.fade(Motion.REDUCED_FADE)) togetherWith fadeOut(Motion.fade(Motion.REDUCED_FADE))
                    else (fadeIn(Motion.fade()) + slideInHorizontally(tween(220, easing = Motion.EaseOut)) { dx }) togetherWith
                        (fadeOut(Motion.fade()) + slideOutHorizontally(tween(220, easing = Motion.EaseOut)) { -dx })
                change.using(null)
            }, label = "Kalender siram") { month ->
            MonthCalendar(month, year, today, picked) { date ->
                tick(); picked = if (picked == date) null else date
            }
        }
        if (example) Text("Contoh setahun latihan. Siram yang Anda catat akan menggantikannya.", style = T.footnote, color = p.secondary,
            modifier = Modifier.padding(top = 8.dp))
    }
}

@Composable private fun MonthCalendar(month: YearMonth, year: YearOfWatering, today: LocalDate, picked: LocalDate?, select: (LocalDate) -> Unit) {
    val p = palette
    val (offset, days) = monthGrid(month)
    Column(Modifier.fillMaxWidth()) {
        Row {
            for (letter in "SSRKJSM") Box(Modifier.weight(1f).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
                Text(letter.toString(), style = T.caption, color = p.secondary)
            }
        }
        for (week in 0 until offset + days step 7) Row {
            repeat(7) { column ->
                val day = week + column - offset + 1
                if (day !in 1..days) Spacer(Modifier.weight(1f)) else {
                    val date = month.atDay(day)
                    val n = year[date]
                    val future = date > today
                    Box(Modifier.weight(1f).heightIn(min = 48.dp)
                        .selectable(date == picked, interactionSource = null, indication = null, enabled = !future, role = Role.Button) { select(date) }
                        .semantics {
                            contentDescription = if (future) DAY.format(date) else year.summary(date)
                            if (date == today) stateDescription = "Hari ini"
                        }.drawBehind {
                            val r = minOf(20.dp.toPx(), size.width / 2)
                            if (n > 0) drawCircle(p.soft, r)
                            if (date == today) drawCircle(p.tint, r - .75.dp.toPx(), style = Stroke(1.5.dp.toPx()))
                            if (n > 1) drawCircle(p.tint, 1.5.dp.toPx(), center + Offset(0f, r - 4.dp.toPx()))
                        }, contentAlignment = Alignment.Center) {
                        Text(day.toString(), Modifier.clearAndSetSemantics {}, style = T.caption,
                            color = when { future -> p.tertiary; n > 0 -> p.onSoft; else -> p.ink })
                    }
                }
            }
        }
    }
}
