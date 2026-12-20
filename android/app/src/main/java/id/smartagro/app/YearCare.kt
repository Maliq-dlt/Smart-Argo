package id.smartagro.app

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import kotlinx.coroutines.delay
import kotlin.math.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** 31g · the web's year of watering (src/lib/yearCare.ts) on Android, flat only: 53 weeks by weekday, Monday first. */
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

private val dayFormat = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.forLanguageTag("id"))

private val falloff = FloatArray(5) { ((1 + cos(PI * it / 5)) / 2).toFloat() }

// Solve for the compressed pitch after reserving the focus and its shoulders.
internal fun fanEdges(edges: FloatArray, width: Float, focus: Int, peak: Float, open: Float) {
    val normal = width / YEAR_WEEKS
    val middle = normal + (minOf(peak, width * .16f) - normal) * open
    val after = YEAR_WEEKS - focus - 1
    // Keep the focused week over the original touch, even at the two ends.
    val left = ((focus + .5f) * normal - middle / 2).coerceIn(focus * normal * .2f, width - middle - after * normal * .2f)
    val beforeSpace = when { focus == 0 -> 0f; after == 0 -> width - middle; else -> left }
    fun side(start: Int, n: Int, space: Float) {
        if (n == 0) return
        var weight = 0f
        for (d in 1..minOf(n, 4)) weight += falloff[d]
        val high = minOf(middle, space * .95f / weight)
        val pitch = (space - high * weight) / (n - weight)
        for (i in start until start + n) {
            val d = abs(i - focus)
            edges[i + 1] = edges[i] + pitch + (if (d < 5) falloff[d] * (high - pitch) else 0f)
        }
    }
    side(0, focus, beforeSpace)
    edges[focus + 1] = beforeSpace + middle
    side(focus + 1, after, width - middle - beforeSpace)
    edges[YEAR_WEEKS] = width
}

internal fun fanWeek(edges: FloatArray, x: Float): Int {
    val i = edges.binarySearch(x)
    return (if (i >= 0) i else -i - 2).coerceIn(0, YEAR_WEEKS - 1)
}

private val monthDay = DateTimeFormatter.ofPattern("d MMMM", Locale.forLanguageTag("id"))
internal fun weekSummary(year: YearOfWatering, week: Int): String {
    val first = week * 7
    var count = 0
    for (i in first until minOf(first + 7, year.days)) count += year.counts[i]
    return "Minggu ${year.start.plusDays(first.toLong()).format(monthDay)}, disiram $count kali"
}

@Composable internal fun YearCareCard(entries: List<CareEntry>, examplePotId: String?, visited: MutableState<Boolean> = remember { mutableStateOf(false) }) {
    val p = palette
    val still = LocalReducedMotion.current
    val haptics = rememberHaptics()
    val today = LocalDate.now()
    val example = examplePotId != null && entries.none { it.kind == "watering" }
    val year = remember(entries, examplePotId, today) {
        yearOfWatering(if (example) exampleYear(examplePotId!!, Instant.now()) else entries, today)
    }
    val total = year.counts.sum()
    val edges = remember { FloatArray(YEAR_WEEKS + 1) }
    var picked by remember { mutableIntStateOf(-1) }
    var focus by remember { mutableIntStateOf(YEAR_WEEKS - 1) }
    var pinned by remember { mutableStateOf(false) }
    val spread = remember { Animatable(0f) }
    val sweep = remember { Animatable(if (still || visited.value) 1f else 0f) }
    val growth = remember { Animatable(1f) }
    val count = year.counts[year.days - 1]
    var previous by remember(today, examplePotId) { mutableIntStateOf(count) }
    LaunchedEffect(count, still) {
        if (!still && count > previous) growth.snapTo(0f)
        previous = count
        if (still) growth.snapTo(1f) else growth.animateTo(1f, Motion.element())
    }
    LaunchedEffect(still) {
        visited.value = true
        if (still) sweep.snapTo(1f) else sweep.animateTo(1f, Motion.fade(600))
    }
    LaunchedEffect(picked >= 0, still) {
        if (still) spread.snapTo(0f)
        else if (picked >= 0) spread.animateTo(1f, Motion.fade(120))
        else spread.animateTo(0f, Motion.element())
    }
    LaunchedEffect(pinned, picked) {
        if (pinned) { delay(4000); pinned = false; picked = -1 }
    }
    fun select(week: Int, day: Int) {
        if (picked < 0 || week != focus) haptics.tick()
        focus = week
        picked = minOf(week * 7 + day, year.days - 1)
    }
    val subtitle = if (picked < 0) "$total kali siram" else {
        val n = year.counts[picked]
        "${year.start.plusDays(picked.toLong()).format(dayFormat)} · " + if (n == 0) "tidak disiram" else "disiram $n kali"
    }
    val measurer = rememberTextMeasurer()
    val caption = T.caption.copy(color = p.secondary)
    val months = remember(year.start, year.days, caption, measurer) {
        val first = year.start.withDayOfMonth(1)
        (0L..12L).mapNotNull { i ->
            val day = first.plusMonths(i)
            val delta = ChronoUnit.DAYS.between(year.start, day).toInt()
            if (delta !in 0 until year.days) null else delta / 7 to measurer.measure(day.month.getDisplayName(
                java.time.format.TextStyle.NARROW, Locale.forLanguageTag("id")), caption)
        }
    }
    ChartPanel("Setahun merawat") {
        val style = T.subhead
        BoxWithConstraints(Modifier.fillMaxWidth()) {
            val width = constraints.maxWidth
            val lines = remember(width, measurer, style) {
                measurer.measure("Minggu, 28 September · disiram 99 kali", style, constraints = Constraints(maxWidth = width)).lineCount
            }
            Text(subtitle, style = style, color = p.secondary, minLines = lines)
        }
        val ring = with(LocalDensity.current) { remember(density) { Stroke(1.dp.toPx()) } }
        val leaf = remember { Path() }
        Canvas(Modifier.padding(top = 10.dp).fillMaxWidth().height(124.dp + with(LocalDensity.current) { if (caption.lineHeight == androidx.compose.ui.unit.TextUnit.Unspecified) 32.dp else caption.lineHeight.toDp() })
            .semantics {
                contentDescription = "Kalender siram setahun: $total kali menyiram"
                stateDescription = weekSummary(year, focus)
                progressBarRangeInfo = ProgressBarRangeInfo(focus.toFloat(), 0f..52f, 51)
                setProgress { target ->
                    if (!target.isFinite()) return@setProgress false
                    val next = target.roundToInt().coerceIn(0, YEAR_WEEKS - 1)
                    if (next == focus) false else { select(next, 0); pinned = true; true }
                }
            }.pointerInput(year) {
                fun read(at: Offset, tap: Boolean) {
                    val week = if (tap) fanWeek(edges, at.x) else (at.x * YEAR_WEEKS / size.width).toInt().coerceIn(0, YEAR_WEEKS - 1)
                    select(week, (at.y * 7 / 124.dp.toPx()).toInt().coerceIn(0, 6))
                }
                horizontalTouch(start = { pinned = false }, tap = {
                    if (pinned) { picked = -1; pinned = false }
                    else { read(it, true); pinned = true }
                }, end = { picked = -1 }) { at, _ -> read(at, false) }
            }) {
            val h = 124.dp.toPx()
            val row = h / 7
            fanEdges(edges, size.width, focus, 26.dp.toPx(), spread.value)
            val progress = sweep.value * (YEAR_WEEKS + 3)
            for (col in 0 until YEAR_WEEKS) {
                val width = edges[col + 1] - edges[col]
                val x = edges[col] + width / 2
                val show = ((progress - col) / 4).coerceIn(0f, 1f)
                val extent = minOf(width * .44f, row * .39f)
                for (day in 0..6) {
                    val i = col * 7 + day
                    if (i >= year.days) break
                    val y = row * (day + .5f)
                    val n = year.counts[i]
                    if (n == 0) drawCircle(p.separator, minOf(1.dp.toPx(), width * .35f), Offset(x, y))
                    else {
                        val growthNow = if (i == year.days - 1) growth.value else 1f
                        // Narrow weeks still show an upright shoot: its height comes from the row, only its spread from the week.
                        val s = show * if (n == 1) growthNow else 1f
                        val rx = minOf(width * .5f, row * .4f) * s
                        val ry = row * .36f * s
                        if (s > 0f) {
                            val foot = y + ry
                            val fork = y + ry * .25f
                            drawLine(p.leaf, Offset(x, foot), Offset(x, fork), 1.dp.toPx())
                            for (j in 0 until if (n > 1) 3 else 2) {
                                val dx = when (j) { 0 -> -rx; 1 -> rx; else -> rx * .12f }
                                val dy = (if (j == 2) ry * 1.35f * growthNow else ry * .95f)
                                val belly = if (j == 2) rx * .55f else 0f
                                leaf.rewind()
                                leaf.moveTo(x, fork)
                                leaf.quadraticTo(x + dx * 1.1f + belly, fork - dy * .05f, x + dx, fork - dy)
                                leaf.quadraticTo(x + dx * .05f - belly, fork - dy * .85f, x, fork)
                                drawPath(leaf, if (j == 2) p.leaf2 else p.leaf)
                            }
                        }
                    }
                    if (i == year.days - 1 || picked == i) drawCircle(p.tint, minOf(extent + 1.dp.toPx(), row * .47f),
                        Offset(x, y), style = ring)
                }
            }
            var right = 0f
            for (i in months.indices) {
                val (col, label) = months[i]
                val x = edges[col]
                if (x >= right && x + label.size.width <= size.width) {
                    drawText(label, topLeft = Offset(x, h))
                    right = x + label.size.width + 3.dp.toPx()
                }
            }
        }
        if (example) Text("Contoh setahun latihan. Siram yang Anda catat akan menggantikannya.", style = T.footnote, color = p.secondary,
            modifier = Modifier.padding(top = 8.dp))
    }
}
