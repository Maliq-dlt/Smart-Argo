package id.smartagro.app

import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.roundToInt

/* Detail's "Sorotan" and chart bars: read only from the pot's own trusted readings and care journal, never guessed. */

private val ID = Locale.forLanguageTag("id-ID")
private val clock = DateTimeFormatter.ofPattern("HH.mm", ID)
private val dayMonth = DateTimeFormatter.ofPattern("d MMM", ID)

/** One bar of a chart: the mean of its readings and the time of the newest of them. */
internal class Bar(val value: Double, val at: Instant)

/**
 * The trusted readings of [sensor] inside [window] as at most [count] bars, oldest first: one bar per reading when they
 * fit, otherwise the mean of each [count]th of the window (a slice without a reading stays null, so a gap shows as a gap).
 */
internal fun barsOver(readings: List<Reading>, sensor: Sensor, window: HistoryWindow, count: Int): List<Bar?> {
    val trusted = chartSegments(readings.filter { !it.at.isBefore(window.from) && it.at.isBefore(window.to) }, sensor).flatten()
    if (trusted.size <= count) return trusted.map { Bar(it.value!!, it.at) }
    val span = Duration.between(window.from, window.to).toMillis().coerceAtLeast(1)
    val slices = trusted.groupBy { (Duration.between(window.from, it.at).toMillis() * count / span).toInt().coerceIn(0, count - 1) }
    return List(count) { i -> slices[i]?.let { rows -> Bar(rows.mapNotNull { it.value }.average(), rows.last().at) } }
}

/** "pukul 07.00", "kemarin pukul 18.00" or "3 Des pukul 07.00", seen from [now]. */
private fun whenSaid(at: Instant, now: Instant, zone: ZoneId): String {
    val days = ChronoUnit.DAYS.between(at.atZone(zone).toLocalDate(), now.atZone(zone).toLocalDate())
    val hour = "pukul ${clock.format(at.atZone(zone))}"
    return when (days) { 0L -> hour; 1L -> "kemarin $hour"; else -> "${dayMonth.format(at.atZone(zone))} $hour" }
}

private fun dayAgo(at: Instant, now: Instant, zone: ZoneId): String =
    when (val days = ChronoUnit.DAYS.between(at.atZone(zone).toLocalDate(), now.atZone(zone).toLocalDate())) {
        // A note dated after [now] (practice readings are from the scenario's day, notes from today) still reads as today.
        in Long.MIN_VALUE..0L -> "hari ini pukul ${clock.format(at.atZone(zone))}"
        1L -> "kemarin pukul ${clock.format(at.atZone(zone))}"
        else -> "$days hari lalu"
    }

/**
 * Up to three plain sentences about a pot: how its moisture moved over the last day of readings, what the last watering
 * in [journal] did to it, and when the soil was warmest (on a day that varied by 1 °C or more). A sentence whose data is
 * missing is left out, so the list can be
 * empty; a change under 3 points reads as steady, so sensor noise is not news.
 */
internal fun highlights(readings: List<Reading>, journal: List<CareEntry>, now: Instant, zone: ZoneId = ZoneId.systemDefault()): List<String> {
    fun lastDay(sensor: Sensor): List<Reading> {
        val trusted = chartSegments(readings, sensor).flatten()
        val to = trusted.lastOrNull()?.at ?: return emptyList()
        return trusted.filter { Duration.between(it.at, to) <= Duration.ofHours(24) }
    }

    val moisture = lastDay(Sensor.Moisture)
    val movement = moisture.takeIf { it.size >= 4 && Duration.between(it.first().at, it.last().at) >= Duration.ofHours(1) }?.let { day ->
        val change = (day.last().value!! - day.first().value!!).roundToInt()
        val since = if (Duration.between(day.first().at, day.last().at) >= Duration.ofHours(20)) "dalam 24 jam terakhir"
            else "sejak ${whenSaid(day.first().at, now, zone)}"
        when {
            change <= -3 -> "Kelembapan turun ${-change}% $since."
            change >= 3 -> "Kelembapan naik $change% $since."
            else -> "Kelembapan stabil $since."
        }
    }

    val trusted = chartSegments(readings, Sensor.Moisture).flatten()
    val watering = journal.filter { it.kind == "watering" }.maxByOrNull { it.observedAt }?.let { entry ->
        val at = entry.observedAt
        val before = trusted.lastOrNull { !it.at.isAfter(at) && Duration.between(it.at, at) <= Duration.ofHours(3) }?.value
        val after = trusted.filter { it.at.isAfter(at) && Duration.between(at, it.at) <= Duration.ofHours(3) }.mapNotNull { it.value }.maxOrNull()
        val rise = if (before != null && after != null) (after - before).roundToInt() else null
        if (rise != null && rise >= 2) "Siraman ${dayAgo(at, now, zone)} menaikkan kelembapan $rise%."
        else "Terakhir disiram ${dayAgo(at, now, zone)}" + (entry.amountMl?.let { ", ${it.roundToInt()} mL" } ?: "") + "."
    }

    // A flat day (under 1 °C between its coolest and warmest reading) has no warmest hour worth naming.
    val warmth = lastDay(Sensor.Temperature).takeIf { day -> day.size >= 4 && day.maxOf { it.value!! } - day.minOf { it.value!! } >= 1.0 }
        ?.maxByOrNull { it.value!! }?.let { top ->
        "Tanah paling hangat ${String.format(ID, "%.1f", top.value)} °C ${whenSaid(top.at, now, zone)}."
    }

    return listOfNotNull(movement, watering, warmth)
}
