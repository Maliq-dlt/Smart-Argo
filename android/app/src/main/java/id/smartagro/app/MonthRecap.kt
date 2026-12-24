package id.smartagro.app

import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

internal data class MonthRecap(
    val month: YearMonth, val careDays: Int, val wateringCount: Int, val topPotId: String, val longestStreak: Int,
    /** Water poured in the month, from the notes that say how much. */
    val waterMl: Double = 0.0,
)

internal fun monthRecap(entries: List<CareEntry>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): MonthRecap? {
    val current = YearMonth.from(today)
    val months = entries.filter { it.observedAt.atZone(zone).toLocalDate() <= today }
        .groupBy { YearMonth.from(it.observedAt.atZone(zone)) }
    val last = current.minusMonths(1)
    val month = if (today.dayOfMonth <= 7 && last in months) last else current
    val notes = months[month] ?: return null
    val days = notes.map { it.observedAt.atZone(zone).toLocalDate() }.distinct()
    // A tie goes to the same pot even if journal pages arrive in a different order.
    val top = notes.groupingBy { it.unitId }.eachCount().entries
        .minWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
    return MonthRecap(month, days.size, notes.count { it.kind == "watering" }, top.key,
        careStreak(notes, month.atEndOfMonth(), zone).record,
        notes.filter { it.kind == "watering" }.sumOf { it.amountMl ?: 0.0 })
}
