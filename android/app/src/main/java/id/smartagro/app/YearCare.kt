package id.smartagro.app

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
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

@Composable internal fun YearCareCard(entries: List<CareEntry>, examplePotId: String?) {
    val p = palette
    val still = LocalReducedMotion.current
    val today = LocalDate.now()
    val example = examplePotId != null && entries.none { it.kind == "watering" }
    val year = remember(entries, examplePotId, today) {
        yearOfWatering(if (example) exampleYear(examplePotId!!, Instant.now()) else entries, today)
    }
    val total = year.counts.sum()
    var picked by remember { mutableStateOf<Int?>(null) }
    // Columns arrive left to right in 600 ms, the way the web calendar draws in; reduced motion shows it at once.
    val sweep = remember { Animatable(if (still) 1f else 0f) }
    LaunchedEffect(Unit) { if (!still) sweep.animateTo(1f, tween(600, easing = Motion.Emphasized)) }

    ChartPanel("Setahun merawat", subtitle = "$total kali siram") {
        Canvas(Modifier.padding(top = 10.dp).fillMaxWidth().height(96.dp)
            .semantics { contentDescription = "Kalender siram setahun: $total kali menyiram" }
            .pointerInput(year) {
                detectTapGestures { o ->
                    val cell = size.width / YEAR_WEEKS.toFloat()
                    val col = (o.x / cell).toInt(); val row = (o.y / (size.height / 7f)).toInt()
                    val i = col * 7 + row
                    picked = if (col in 0 until YEAR_WEEKS && row in 0..6 && i < year.days) i else null
                }
            }) {
            val cell = size.width / YEAR_WEEKS
            val rowH = size.height / 7f
            val side = minOf(cell, rowH) * 0.78f
            for (i in 0 until year.days) {
                val col = i / 7; val row = i % 7
                val shown = ((sweep.value * YEAR_WEEKS) - col).coerceIn(0f, 1f)
                if (shown <= 0f) continue
                val n = year.counts[i]
                val color = if (n == 0) p.fill else lerp(p.fill, p.water, (0.45f + 0.3f * n).coerceAtMost(1f))
                drawRoundRect(color.copy(alpha = color.alpha * shown),
                    Offset(col * cell + (cell - side) / 2, row * rowH + (rowH - side) / 2), Size(side, side), CornerRadius(side * 0.3f))
                if (i == picked) drawRoundRect(p.ink, Offset(col * cell + (cell - side) / 2, row * rowH + (rowH - side) / 2), Size(side, side),
                    CornerRadius(side * 0.3f), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5f))
            }
        }
        Row(Modifier.padding(top = 8.dp)) {
            val text = picked?.let { i ->
                val n = year.counts[i]
                "${year.start.plusDays(i.toLong()).format(dayFormat)} · " + if (n == 0) "tidak disiram" else "$n kali siram"
            } ?: if (example) "Contoh setahun latihan. Siram yang Anda catat akan menggantikannya." else "Ketuk satu kotak untuk melihat harinya."
            Text(text, style = T.footnote, color = p.secondary)
        }
    }
}
