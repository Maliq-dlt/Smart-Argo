package id.smartagro.app

import androidx.compose.animation.core.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.*
import kotlin.math.*

internal fun flowerAngle(i: Int, count: Int) = 90f + 360f * i / count
internal fun flowerIndex(angle: Float, count: Int) = Math.floorMod(((angle - 90f) * count / 360f).roundToInt(), count)
internal fun flowerGroup(hour: Int) = (hour * 7f / 24).roundToInt()

internal fun flowerHours(samples: List<Pair<Int, Double>>): DoubleArray {
    val sums = DoubleArray(24)
    val counts = IntArray(24)
    for ((hour, value) in samples) {
        sums[hour] += value
        counts[hour]++
    }
    return DoubleArray(24) { if (counts[it] == 0) Double.NaN else sums[it] / counts[it] }
}

/** How long a sensor stayed in its range: "6", 24, "jam". Under one it says "<1", so a short good spell is not a zero. */
internal fun fitTime(split: ZoneSplit, week: Boolean): Triple<String, Int, String> {
    val unit = if (week) 86_400_000.0 else 3_600_000.0
    val all = (split.total / unit).roundToInt().coerceAtLeast(1)
    val ok = (split.ok / unit).roundToInt()
    return Triple(if (ok == 0 && split.ok > 0) "<1" else ok.coerceAtMost(all).toString(), all, if (week) "hari" else "jam")
}

/** The flower in one plain sentence. */
internal fun fitSentence(sensor: Sensor, split: ZoneSplit, week: Boolean): String {
    val (ok, all, unit) = fitTime(split, week)
    val subject = when (sensor) { Sensor.Moisture -> "Tanah"; Sensor.Temperature -> "Suhu"; Sensor.Ph -> "pH" }
    return when {
        split.ok == split.total -> "$subject selalu pas."
        split.ok == 0L -> "$subject belum pas."
        ok == "<1" -> "$subject pas kurang dari 1 $unit."
        ok == all.toString() -> "$subject hampir selalu pas."
        else -> "$subject pas sekitar $ok dari $all $unit."
    }
}

private fun zoneName(sensor: Sensor, zone: Int) = when {
    zone == 0 -> "pas"
    sensor == Sensor.Moisture -> if (zone < 0) "kering" else "basah"
    sensor == Sensor.Temperature -> if (zone < 0) "dingin" else "panas"
    else -> if (zone < 0) "asam" else "basa"
}
