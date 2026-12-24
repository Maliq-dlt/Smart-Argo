package id.smartagro.app

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

internal data class WaterRhythm(val everyDays: Int, val last: LocalDate, val next: LocalDate)

internal fun waterRhythm(waterings: List<Instant>, zone: ZoneId): WaterRhythm? {
    val dates = waterings.map { it.atZone(zone).toLocalDate() }.distinct().sorted().takeLast(9)
    if (dates.size < 3) return null
    val gaps = dates.zipWithNext { a, b -> ChronoUnit.DAYS.between(a, b) }.sorted()
    val median = (gaps[(gaps.size - 1) / 2] + gaps[gaps.size / 2]) / 2.0
    if (gaps.last() > 3 * median) return null
    val every = median.roundToInt()
    return WaterRhythm(every, dates.last(), dates.last().plusDays(every.toLong()))
}

internal fun rhythmSentence(rhythm: WaterRhythm, today: LocalDate): String {
    val late = ChronoUnit.DAYS.between(rhythm.next, today)
    val whenNext = when {
        late > 0 -> "Lewat $late hari."
        late == 0L -> "Hari ini waktunya."
        else -> "Berikutnya ${longDay(rhythm.next)}."
    }
    return "Biasanya tiap ${rhythm.everyDays} hari. $whenNext"
}
