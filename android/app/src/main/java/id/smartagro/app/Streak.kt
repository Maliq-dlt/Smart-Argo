package id.smartagro.app

import java.time.LocalDate
import java.time.ZoneId

internal enum class StreakBadge(val days: Int) { Tunas(3), Daun(7), Bunga(30) }

internal data class StreakResult(val current: Int, val record: Int) {
    val badge get() = streakBadge(current)
}

internal fun streakBadge(days: Int) = StreakBadge.entries.lastOrNull { days >= it.days }

internal fun careStreak(entries: List<CareEntry>, today: LocalDate, zone: ZoneId = ZoneId.systemDefault()): StreakResult {
    val days = entries.mapTo(sortedSetOf()) { it.observedAt.atZone(zone).toLocalDate() }
    var last: LocalDate? = null
    var run = 0
    var record = 0
    for (day in days) {
        if (day > today) break
        run = if (last?.plusDays(1) == day) run + 1 else 1
        record = maxOf(record, run)
        last = day
    }
    return StreakResult(if (last == today || last == today.minusDays(1)) run else 0, record)
}
