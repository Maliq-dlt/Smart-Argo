package id.smartagro.app

import java.time.Duration
import java.time.Instant

/* Chart bars: read only from the pot's own trusted readings, never guessed. */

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
