package id.smartagro.app

import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.floor
import kotlin.math.roundToInt

// Preserve Hari ini's watering priority across pots. On the same pot, show heat before water.
// Saved: a watering note waits for the next reading, so the island confirms it instead of asking for water again.
internal enum class IslandKind { Water, Hot, Power, Stale, Wet, Saved, Status }

internal data class IslandNews(
    val unit: PlantUnit, val care: PotCare, val kind: IslandKind,
    val words: String, val value: String, val spoken: String,
    val speciesId: Int = 1, val day: Int = 45, val moisture: Double? = null,
) {
    val attention get() = care.attention
    val key get() = unit.id to kind
    val announce get() = kind != IslandKind.Status && kind != IslandKind.Saved
    /** Nagi reminds (water, power, a note taken); Ritsu reads data (heat, wet, delay), as in the motion study. */
    val nagi get() = kind == IslandKind.Water || kind == IslandKind.Power || kind == IslandKind.Saved
    /** The open card speaks to the gardener; the folded list keeps the shorter state. */
    val headline get() = if (kind == IslandKind.Water) "Waktunya siram" else words
}

private fun islandItem(state: AppState, unit: PlantUnit, cycle: GardenPlant?, now: Instant): IslandNews {
    val h = health(state, unit, now)
    val species = cycle?.let { SpeciesCatalog.byCode(it.species) } ?: SpeciesCatalog.ofCrop(unit.crop)
    val today = now.atZone(ZoneId.systemDefault()).toLocalDate()
    val day = cycle?.let { ChronoUnit.DAYS.between(it.plantedOn, today).toInt().coerceAtLeast(0) }
        ?: (if (state.demo) practiceDay(unit.id) else 30)
    val moisture = h.moisture?.takeIf { it in 0.0..100.0 }
    val care = potCare(state, unit, h, if (state.demo) practiceReferenceFor(species.speciesId) else null, now)
    fun item(kind: IslandKind, words: String, value: String = "–", reading: String = "") =
        IslandNews(unit, care, kind, words, value, listOf(unit.name, words, reading).filter { it.isNotBlank() }.joinToString(", "),
            speciesId = species.speciesId, day = day, moisture = moisture)

    val ov = state.overviews.find { it.id == unit.id }
    if (ov == null || "device_revoked" in ov.alerts)
        return item(IslandKind.Status, if (ov == null) "Belum ada kabar" else "Perangkat dicabut")

    if (!state.demo && ov.stale(now)) {
        val last = ov.at ?: return item(IslandKind.Status, "Belum ada kabar")
        val minutes = Duration.between(last, now).toMinutes()
        if (minutes < 0) return item(IslandKind.Status, "Periksa waktu")
        val (short, long) = when {
            minutes >= 1440 -> "${minutes / 1440} hari" to "${minutes / 1440} hari"
            minutes >= 60 -> "${minutes / 60} jam" to "${minutes / 60} jam"
            else -> "$minutes mnt" to "$minutes menit"
        }
        return item(IslandKind.Stale, "Data tertunda", short, "Terakhir $long lalu")
    }
    // Same threshold as CareRules.soilHotThresholdC on iOS. Never use the weather forecast here.
    val temp = h.temperature?.takeIf { it.isFinite() }
    if (temp != null && temp.isHotSoil()) {
        val degrees = temp.roundToInt()
        return item(IslandKind.Hot, "Tanah panas", "$degrees°", "$degrees derajat Celsius")
    }
    val percent = moisture?.roundToInt()
    if (waitsForReading(state, unit.id, now))
        return item(IslandKind.Saved, "Siram dicatat", "✓", "Menunggu bacaan berikutnya")
    if (percent != null && care.attention == Attention.NeedsWater && care.check == null)
        return item(IslandKind.Water, "Perlu air", "$percent%", "Kelembapan $percent persen")
    val cell = h.battery?.takeIf { it.volts.isFinite() && it.volts > 0 && fresh(it.at, now) }
    if (cell != null && cell.volts < 3.4) {
        // One decimal, rounded down, so a cell under the 3,4 V limit never reads "3,4 V".
        val volts = String.format(Locale.ROOT, "%.1f", floor(cell.volts * 10) / 10).replace('.', ',')
        return item(IslandKind.Power, "Baterai lemah", "$volts V", "$volts volt")
    }
    if (percent == null) return item(IslandKind.Status,
        h.sensorStatuses[Sensor.Moisture]?.takeUnless { it == SensorStatus.Ready }?.label ?: "Belum ada kabar")
    val wet = care.wet && care.attention == Attention.Fine
    return item(if (wet) IslandKind.Wet else IslandKind.Status, if (wet) "Tanah basah" else statusWords(care.attention, check = care.check),
        "$percent%", "Kelembapan $percent persen")
}

/** How long water takes to reach the probe. A dry reading sooner than this after a watering says nothing yet. */
private val SOAK_TIME = Duration.ofMinutes(30)

/** A watering note (still undoable, or saved in the last three hours) that no reading has answered yet. */
internal fun waitsForReading(state: AppState, unitId: String, now: Instant): Boolean {
    val noted = state.pendingCare?.takeIf { it.unitId == unitId && it.kind == "watering" }?.at
        ?: state.careJournal.filter { it.unitId == unitId && it.kind == "watering" }.maxOfOrNull { it.observedAt }
            ?.takeIf { Duration.between(it, now).toHours() < 3 }
        ?: return false
    val read = state.overviews.find { it.id == unitId }?.at ?: return true
    if (!read.isAfter(noted)) return true
    if (!read.isBefore(noted.plus(SOAK_TIME))) return false
    val unit = state.units.find { it.id == unitId } ?: return false
    val species = state.garden?.plants?.firstOrNull { it.unitId == unitId && it.endedOn == null }?.let { SpeciesCatalog.byCode(it.species) } ?: SpeciesCatalog.ofCrop(unit.crop)
    return potCare(state, unit, health(state, unit, now), if (state.demo) practiceReferenceFor(species.speciesId) else null, now).attention == Attention.NeedsWater
}

/** Pots that already asked for water and were answered with a note: their water is not news again when the note is
 *  undone. Read from every pot, because the island's own list carries only the front pot and the alerts. */
internal fun wateringHeld(state: AppState, now: Instant): Set<Pair<String, IslandKind>> =
    state.units.filter { waitsForReading(state, it.id, now) }.mapTo(HashSet()) { it.id to IslandKind.Water }

internal fun islandItems(state: AppState, now: Instant): List<IslandNews> {
    val cycles = state.garden?.plants.orEmpty().filter { it.endedOn == null }
    val items = state.units.map { unit ->
        islandItem(state, unit, cycles.firstOrNull { it.unitId == unit.id }, now)
    }
    val alerts = items.filter { it.announce }.sortedWith(compareBy<IslandNews> { it.kind.ordinal }.thenBy(urgency) { it.care })
    val first = items.firstOrNull { it.unit.id == state.islandUnitId } ?: alerts.firstOrNull()
        ?: pickFocus(items, { it.care }, state.selectedUnit?.id) { it.unit.id } ?: return emptyList()
    return listOf(first) + alerts.filterNot { it.unit.id == first.unit.id }
}

internal fun islandNews(state: AppState, now: Instant) = islandItems(state, now).firstOrNull()
