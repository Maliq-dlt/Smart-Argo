package id.smartagro.app

import java.time.Duration
import java.time.Instant

/* Hari ini, in words people use: which pot needs a look first, and one or two words for every other pot. */

/** How much a pot needs its owner now, most urgent first: the order of the focus card. */
internal enum class Attention { NeedsWater, Stale, Learning, Fine }

/**
 * The care state from the server wins (it knows the pot's own band); without it, the moisture word decides.
 * [ready] is false when the moisture sensor has no fresh reading.
 */
internal fun attentionOf(care: String?, word: Word?, ready: Boolean): Attention = when {
    care == "below" || care == null && ready && word?.tone == Tone.Dry -> Attention.NeedsWater
    care == "no_reading" || care == "no_device" || !ready -> Attention.Stale
    care == "learning" || word?.tone == Tone.Learn -> Attention.Learning
    else -> Attention.Fine
}

/** A rule result for a pot: what to do, why, and the rule's own code. */
data class Advice(val action: String, val reason: String, val decision: String)

/** Rules that doubt the reading or the flow. While one of them stands, the app never says "siram" in the same breath. */
private val CHECK_FIRST = setOf("PERIKSA_SIRAMAN", "PERIKSA_SENSOR", "PERIKSA_DRAINASE", "PULIHKAN_DATA")

/** The thing to check before watering ("Cek aliran air dulu"), from advice at least as new as the pot's reading. */
internal fun checkFirst(state: AppState, unitId: String): String? {
    val at = state.overviews.find { it.id == unitId }?.at
    val stored = state.explanation?.takeIf { it.unitId == unitId && (at == null || !it.evaluatedAt.isBefore(at)) }
        ?.let { Advice(it.action, it.reason, it.decision) }
    return (stored ?: state.demoAdvice[unitId])?.takeIf { it.decision in CHECK_FIRST }?.action
}

/**
 * What Hari ini and the island both read for a sensor pot: how much it needs its owner, whether it is too wet, what to
 * check before watering ([check], only on a pot that reads dry), and how far it stands above its dry limit ([margin]).
 */
internal data class PotCare(val attention: Attention, val wet: Boolean, val check: String? = null, val margin: Double = 0.0)

internal fun potCare(state: AppState, unit: PlantUnit, health: Health, ref: Reference?, now: Instant): PotCare {
    val word = moistureWord(health.moisture, ref)
    val care = state.carePlants.firstOrNull { it.unitId == unit.id }?.let { careState(it, now) }
    val ready = health.sensorStatuses[Sensor.Moisture] == SensorStatus.Ready
    val attention = attentionOf(care, word, ready)
    return PotCare(attention, care == "above" || word?.tone == Tone.Wet,
        checkFirst(state, unit.id).takeIf { attention == Attention.NeedsWater }, (health.moisture ?: 100.0) - (ref?.low ?: 0.0))
}

/** Which pot comes first: dry, dry but to be checked, too wet, silent, still learning, fine; the driest leads its group. */
internal val urgency: Comparator<PotCare> = compareBy({
    when {
        it.attention == Attention.NeedsWater -> if (it.check == null) 0 else 1
        it.attention == Attention.Fine -> if (it.wet) 2 else 5
        it.attention == Attention.Stale -> 3
        else -> 4
    }
}, { if (it.attention == Attention.NeedsWater) it.margin else 0.0 })

/** The pot for the focus card: the most urgent one; when all are fine, the one last opened (else the first). */
internal fun <T> pickFocus(items: List<T>, care: (T) -> PotCare, lastOpened: String?, id: (T) -> String): T? {
    val first = items.minWithOrNull(compareBy(urgency, care)) ?: return null
    if (care(first).let { it.attention != Attention.Fine || it.wet }) return first
    return items.firstOrNull { id(it) == lastOpened } ?: first
}

internal fun greeting(hour: Int): String = when (hour) {
    in 4..10 -> "Selamat pagi"
    in 11..14 -> "Selamat siang"
    in 15..17 -> "Selamat sore"
    else -> "Selamat malam"
}

/** One or two words for a pot row. */
internal fun statusWords(a: Attention, wet: Boolean = false, check: String? = null): String = when (a) {
    Attention.NeedsWater -> if (check != null) "Perlu dicek" else "Perlu air"
    Attention.Stale -> "Belum ada kabar"
    Attention.Learning -> "Belajar"
    Attention.Fine -> if (wet) "Terlalu basah" else "Cukup lembap"
}

/** One plain sentence for the focus card. */
internal fun statusSentence(a: Attention, wet: Boolean, allFine: Boolean, since: String?, check: String? = null): String = when {
    a == Attention.NeedsWater && check != null -> "Tanah terbaca kering. $check."
    a == Attention.NeedsWater -> "Tanah mulai kering. Siram hari ini."
    a == Attention.Stale -> if (since == null) "Menunggu kabar pertama dari pot." else "Belum ada kabar sejak $since."
    a == Attention.Learning -> "Pot ini masih dikenali. Catat setiap siraman."
    wet -> "Tanah masih basah. Tunda siram dulu."
    allFine -> "Semua aman hari ini."
    else -> "Tanah cukup lembap."
}

/** A pot's recent moisture for the focus card: at most 24 bars, oldest first, from [from]; [fullDay] when they span a day. */
internal class DayTrace(val values: List<Double?>, val from: Instant, val fullDay: Boolean)

/**
 * The trusted moisture readings of the 24 hours up to the newest one, as at most 24 bars ([barsOver]: one per reading, or
 * the mean of each hour when there are more, an hour without a reading left empty). Null under four readings,
 * so the card never draws a line out of a couple of points. Practice data spans a morning, so [DayTrace.fullDay] tells
 * the card whether it may say "24 jam".
 */
internal fun dayTrace(readings: List<Reading>): DayTrace? {
    val trusted = chartSegments(readings, Sensor.Moisture).flatten()
    val to = trusted.lastOrNull()?.at ?: return null
    val window = HistoryWindow(to.minus(Duration.ofHours(24)), to.plusMillis(1))
    val from = trusted.first { !it.at.isBefore(window.from) }.at
    val bars = barsOver(trusted, Sensor.Moisture, window, 24)
    if (bars.size < 4) return null
    return DayTrace(bars.map { it?.value }, from, Duration.between(from, to) >= Duration.ofHours(20))
}

/** "Selamat malam, Maliq": the first name of the account, when there is one. */
internal fun hello(hour: Int, name: String): String =
    name.trim().substringBefore(' ').takeIf { it.isNotEmpty() }?.let { "${greeting(hour)}, $it" } ?: greeting(hour)

internal data class GardenReaction(val face: Face, val line: String)

internal fun gardenReaction(pots: List<Pot>, offline: Boolean): GardenReaction {
    if (offline) return GardenReaction(Face.Surprised, "Aku belum mendapat kabar terbaru.")
    if (pots.isEmpty()) return GardenReaction(Face.Peek, "Yuk, tambah pot pertama!")
    val dry = pots.filter { it.attention == Attention.NeedsWater && !it.awaitingReading }.minWithOrNull(compareBy(urgency) { it.care })
    if (dry != null) return GardenReaction(Face.Worried, if (dry.care.check == null) "${dry.name} perlu disiram." else "${dry.name} perlu dicek dulu.")
    if (pots.any { it.attention == Attention.Stale || it.unitId == null || it.awaitingReading })
        return GardenReaction(Face.Surprised, "Aku masih menunggu kabar dari pot.")
    val wet = pots.firstOrNull { it.wet }
    if (wet != null) return GardenReaction(Face.Worried, "Tanah ${wet.name} masih terlalu basah.")
    if (pots.any { it.attention == Attention.Learning }) return GardenReaction(Face.Focus, "Aku masih mengenali kebun Anda.")
    return GardenReaction(Face.Happy, "Semua pot cukup lembap!")
}
