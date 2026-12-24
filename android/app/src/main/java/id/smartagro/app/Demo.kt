package id.smartagro.app

import android.content.Context
import org.json.JSONArray
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.round
import kotlin.math.sin

/** When this practice garden was opened: every scenario's own "now" lands here, so its hours match the phone's clock. */
@Volatile private var opened: Instant = Instant.now()
private fun scenarios(context: Context) = context.assets.open("demo-scenarios.json").bufferedReader().use { JSONArray(it.readText()).objects(30) }
private fun samples(json: org.json.JSONObject): List<Reading> = json.array("samples").objects(200).flatMap { sample ->
    val valid = sample.getBoolean("valid")
    val at = opened.minusSeconds(((json.getDouble("now_h") - sample.getDouble("t_h")) * 3600).toLong())
    listOf(Sensor.Moisture to "moisture", Sensor.Temperature to "temp_c", Sensor.Ph to "ph").map { (sensor, key) ->
        val value = sample.nullableNumber(key)
        Reading(sensor, if (!valid) "error" else if (value == null) "not_measured" else "ok", if (valid) value else null, at)
    }
}
/**
 * How old each practice pot is, so the pots show different stages instead of ten copies of one plant. Fixed per pot:
 * the same pot is the same age on every screen.
 */
internal fun practiceDay(unitId: String): Int {
    val days = intArrayOf(38, 62, 20, 47, 9, 66, 30, 41, 52, 14)
    return days[(unitId.substringAfter("case-").toIntOrNull() ?: 0).mod(days.size)]
}

/** A sky for each practice pot, so the pot's stage shows what weather does to it without a real site. */
internal fun practiceWeather(unitId: String): String {
    val skies = listOf("berawan", "cerah", "hujan", "cerah", "mendung", "berawan", "cerah", "hujan", "berawan", "cerah")
    return skies[(unitId.substringAfter("case-").toIntOrNull() ?: 0).mod(skies.size)]
}

/** The one practice pot under a real sky (Maliq 2026-12-24): Bandung, straight from Open-Meteo, since practice has no account. */
internal const val REAL_SKY_POT = "Cabai halaman"
internal const val REAL_SKY_PLACE = "Bandung"
internal suspend fun fetchPracticeSky(): WeatherSnapshot = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
    // The city's centre, fixed: nothing about the phone or the person goes out.
    val url = java.net.URL("https://api.open-meteo.com/v1/forecast?latitude=-6.9&longitude=107.6" +
        "&current=temperature_2m,relative_humidity_2m,precipitation,weather_code,cloud_cover,wind_speed_10m,wind_direction_10m" +
        "&hourly=temperature_2m,precipitation,weather_code&forecast_days=2&timezone=auto&wind_speed_unit=ms")
    val connection = url.openConnection() as java.net.HttpURLConnection
    try {
        connection.connectTimeout = 8000
        connection.readTimeout = 8000
        connection.instanceFollowRedirects = false
        check(connection.responseCode == 200) { "Cuaca belum tersedia." }
        fromOpenMeteo(org.json.JSONObject(connection.inputStream.bufferedReader().use { it.readText() }))
    } finally { connection.disconnect() }
}

/** The hour a practice pot stands in; null follows the phone. */
internal fun practiceMinute(name: String): Int? = when (name) {
    "Cabai teras" -> 415
    "Cabai pagar" -> 780
    "Sirih balkon" -> 1040
    "Melati genteng" -> 1175
    "Anggrek beranda" -> 1290
    else -> null
}

/** The other practice pots each show one kind of sky, so swiping passes through all of them; null for the pots kept indoors. */
internal fun practiceSky(name: String): WeatherSnapshot? {
    fun sky(condition: String, temp: Double, wind: Double, rain: Double = 0.0, humidity: Double = 78.0, from: Double, ahead: List<Pair<String, Double>>) = WeatherSnapshot(
        (practiceMinute(name)?.let { java.time.LocalDate.now().atTime(it / 60, it % 60) } ?: java.time.LocalDateTime.now().withSecond(0).withNano(0)).toString(), condition, temp, humidity, if (condition == "cerah") 10.0 else 85.0, wind, rain,
        ahead.mapIndexed { i, (kind, mm) -> ForecastHour(i + 1, kind, mm, temp - i * .5) }, from)
    val dry = List(4) { "cerah" to 0.0 }
    return when (name) {
        // This one stands in the open and dries while one watches: it may wait for the rain.
        "Cabai teras" -> sky("mendung", 26.0, 3.0, from = 300.0, ahead = listOf("mendung" to 0.0, "mendung" to 0.1, "hujan" to 2.6, "hujan" to 3.1))
        "Sirih balkon" -> sky("hujan", 24.0, 1.8, .5, 90.0, 190.0, listOf("hujan" to .4, "berawan" to 0.0, "berawan" to 0.0, "cerah" to 0.0))
        "Cabai pagar" -> sky("cerah", 29.0, 9.0, humidity = 60.0, from = 95.0, ahead = dry)
        "Anggrek beranda" -> sky("hujan", 23.0, 3.2, 5.0, 94.0, 60.0, listOf("hujan" to 4.0, "hujan" to 2.0, "mendung" to 0.0, "berawan" to 0.0))
        // Until the real sky answers, or without a connection.
        REAL_SKY_POT -> sky("cerah", 28.0, 1.5, humidity = 62.0, from = 150.0, ahead = dry)
        "Melati genteng" -> sky("badai", 22.0, 8.5, 9.0, 96.0, 270.0, listOf("badai" to 8.0, "hujan" to 4.0, "hujan" to 1.0, "mendung" to 0.0))
        else -> null
    }
}

/**
 * Natural pot names for the synthetic practice scenarios (section 15), keeping each scenario's diagnostic title separate
 * so Nagi says "Cabai teras aman." instead of "Cabai 55 cepat mengering aman."
 */
private val PRACTICE_NAMES = listOf(
    "Cabai teras", "Hortensia jendela", "Monstera sudut", "Sirih balkon", "Sukulen rak",
    "Cabai pagar", "Anggrek beranda", "Bawang dapur", "Cabai halaman", "Melati genteng",
)
/** Practice shows a mixed garden. The scenario about sour soil stays chilli, because only a curated plant has pH limits. */
private fun practiceCrop(index: Int, crop: String) = when (index) {
    1 -> "Hortensia"; 2 -> "Monstera"; 3 -> "Sirih"; 4 -> "Sukulen"; 6 -> "Anggrek"; 9 -> "Melati"; else -> crop
}
/** The limits of a practice pot: Tane's own for curated plants, and for the plant forms the ones their owner would have set. */
internal fun practiceReferenceFor(speciesId: Int): Reference? = referenceFor(speciesId) ?: when (speciesId) {
    105 -> Reference(15.0, 60.0, ph = null)
    in 101..104 -> Reference(39.0, 88.0, ph = null)
    else -> null
}
internal fun practicePotName(index: Int, crop: String): String = PRACTICE_NAMES.getOrElse(index) { "$crop ${index + 1}" }

fun readDemo(context: Context): AppState {
    opened = Instant.now().truncatedTo(java.time.temporal.ChronoUnit.SECONDS)
    val json = scenarios(context)
    val crops = json.mapIndexed { i, item -> practiceCrop(i, item.getJSONObject("profile").text("crop")) }.distinct()
    val products = crops.mapIndexed { i, _ -> Product("demo-$i", "LATIHAN-${i+1}", "single_pot") }
    val units = json.mapIndexed { i, item ->
        val crop = practiceCrop(i, item.getJSONObject("profile").text("crop"))
        PlantUnit("case-$i", products[crops.indexOf(crop)].id, practicePotName(i, crop), crop)
    }
    val overviews = json.mapIndexed { i, item ->
        val latest = samples(item).takeLast(3)
        Overview("case-$i", latest.first().at, emptyList(), latest, null)
    }
    val advice = json.mapIndexed { i, item -> val result = item.getJSONObject("result"); "case-$i" to Advice(result.text("action"), result.text("reason", 2000), result.text("decision")) }.toMap()
    val titles = json.mapIndexed { i, item -> "case-$i" to item.text("name") }.toMap()
    return AppState(screen = Screen.Products, products = products, units = units, overviews = overviews,
        catalogLoaded = true, demo = true, demoAdvice = advice, demoScenarios = titles, email = "Mode latihan tanpa akun")
}
/**
 * Practice: how much each drying pot's soil loses per practice reading (half an hour of garden time), from the median of
 * its scenario's last steps. Only pots clearly drying (12 %/h or faster in the scenario, halved per half hour, at most 6
 * points) move; flat, wet and one-off jumps (the median ignores a single spike) stay as their scenario shows them.
 */
internal fun practiceDrying(scenarios: List<org.json.JSONObject>): Map<String, Double> = scenarios.mapIndexedNotNull { i, item ->
    val all = item.array("samples").objects(200).filter { it.has("moisture") && !it.isNull("moisture") }
    val perHour = all.takeLast(4).zipWithNext { a, b ->
        (b.getDouble("moisture") - a.getDouble("moisture")) / (b.getDouble("t_h") - a.getDouble("t_h"))
    }.sorted()
    val median = perHour.getOrNull(perHour.size / 2) ?: return@mapIndexedNotNull null
    if (median <= -4.0) "case-$i" to maxOf(-6.0, median * .5) else null
}.toMap()
internal fun practiceDrying(context: Context) = practiceDrying(scenarios(context))

fun demoHistory(context: Context, unitId: String): List<Reading> {
    val index = unitId.removePrefix("case-").toInt()
    val case = samples(scenarios(context)[index])
    return (practiceWeek(case, index) + case).sortedByDescending { it.at }
}

/**
 * Seven practice days before a scenario's first sample, so the week charts have a week to show. Built backwards from that
 * sample, so the line runs into the scenario without a step: going back in time the soil gets wetter (it dried since), and
 * past a just-watered level it drops to the dry level it was watered from. Drying follows daylight (fast at 13.00, slow at
 * night); temperature swings with the day; pH holds near the scenario's. Seeded, so a case always shows the same week.
 * ponytail: a shape for practice charts, not a soil model; it is labelled practice data wherever it shows.
 */
internal fun practiceWeek(case: List<Reading>, seed: Int, zone: ZoneId = ZoneId.of("Asia/Jakarta")): List<Reading> {
    val first = case.minOfOrNull { it.at } ?: return emptyList()
    fun startOf(sensor: Sensor, fallback: Double) = case.filter { it.sensor == sensor && it.at == first }.firstNotNullOfOrNull { it.value } ?: fallback
    val random = java.util.Random(seed * 7919L + 17)
    var moisture = startOf(Sensor.Moisture, 55.0)
    val temperature = startOf(Sensor.Temperature, 27.0)
    val ph = startOf(Sensor.Ph, 6.4)
    val step = Duration.ofMinutes(30)
    val out = ArrayList<Reading>(3 * 7 * 48)
    var at = first.minus(step)
    while (!at.isBefore(first.minus(Duration.ofDays(7)))) {
        val hour = at.atZone(zone).let { it.hour + it.minute / 60.0 }
        val sun = max(0.0, sin((hour - 6.0) / 12.0 * PI))
        moisture += (0.12 + 0.95 * sun) * (0.85 + 0.3 * random.nextDouble())
        if (moisture > 86.0) moisture = 34.0 + 8.0 * random.nextDouble()
        // The day's swing settles into the scenario's own temperature over its last two hours.
        val hoursBefore = Duration.between(at, first).toMinutes() / 60.0
        val daily = 26.0 + 4.5 * sin((hour - 8.0) / 24.0 * 2 * PI) + random.nextGaussian() * .3
        val t = if (hoursBefore < 2) temperature + (daily - temperature) * hoursBefore / 2 else daily
        out += Reading(Sensor.Moisture, "ok", round(moisture * 10) / 10, at)
        out += Reading(Sensor.Temperature, "ok", round(t * 10) / 10, at)
        out += Reading(Sensor.Ph, "ok", round((ph + random.nextGaussian() * .04) * 100) / 100, at)
        at = at.minus(step)
    }
    return out
}
