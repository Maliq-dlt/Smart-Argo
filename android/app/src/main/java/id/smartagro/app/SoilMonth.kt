package id.smartagro.app

import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

@ConsistentCopyVisibility
data class SoilMonthState internal constructor(
    val unitId: String,
    val month: YearMonth,
    internal val days: List<SoilDaySummary> = emptyList(),
    val loading: Boolean = false,
    val error: String? = null,
)

internal data class SoilDaySummary(val date: LocalDate, val level: Float?, val low: Float?, val high: Float?, val watered: Boolean)

internal fun soilMonth(
    readings: List<Reading>, waterings: List<Instant>, month: YearMonth, today: LocalDate, zone: ZoneId,
): List<SoilDaySummary> {
    val last = minOf(today, month.atEndOfMonth())
    if (last < month.atDay(1)) return emptyList()
    val watered = waterings.mapTo(mutableSetOf()) { it.atZone(zone).toLocalDate() }
    val daily = chartSegments(readings, Sensor.Moisture).flatten().distinctBy { it.at }
        .groupBy({ it.at.atZone(zone).toLocalDate() }, { it.value!!.toFloat() })
    return List(last.dayOfMonth) { i ->
        val date = month.atDay(i + 1)
        val values = daily[date].orEmpty().sorted()
        val n = values.size
        val level = if (n < 3) null else (values[(n - 1) / 2] + values[n / 2]) / 2f
        SoilDaySummary(date, level, values.firstOrNull(), values.lastOrNull(), date in watered)
    }
}

internal fun monthSentence(days: List<SoilDaySummary>, ref: Reference?): String? {
    if (ref == null) return null
    val levels = days.mapNotNull { it.level }
    if (levels.size < 3) return null
    val enough = levels.count { it.toDouble() in ref.low..ref.wet }
    return "$enough dari ${levels.size} hari cukup air."
}
