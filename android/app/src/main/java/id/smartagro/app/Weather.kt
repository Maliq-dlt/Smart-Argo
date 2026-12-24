package id.smartagro.app

import org.json.JSONObject
import java.time.LocalDateTime

/** Server forecast uses the location's local time, without an offset; never reinterpret it as UTC. */
data class ForecastHour(val inHours: Int, val condition: String, val rainMm: Double, val tempC: Double)
data class WeatherSnapshot(val at: String, val condition: String, val tempC: Double, val humidity: Double,
    val cloud: Double, val windMs: Double, val rainMm: Double, val forecast: List<ForecastHour>,
    /** Degrees the wind comes from, 0 = north; older answers of the server do not have it. */ val windFrom: Double? = null) {
    val label get() = skyWords(this)
}

internal fun conditionLabel(condition: String) = when(condition) { "cerah" -> "Cerah"; "berawan" -> "Berawan"; "mendung" -> "Mendung"; "hujan" -> "Hujan"; else -> "Badai" }

internal fun parseWeatherSnapshot(json: JSONObject): WeatherSnapshot {
    fun condition(row: JSONObject) = row.text("condition",10).also {
        require(it in listOf("cerah","berawan","mendung","hujan","badai")) { "Kondisi cuaca tidak valid." }
    }
    fun value(row: JSONObject, key: String, range: ClosedFloatingPointRange<Double>) =
        requireNotNull(row.nullableNumber(key)).also { require(it in range) { "Nilai cuaca tidak valid." } }
    val at=json.text("at",32)
    LocalDateTime.parse(at)
    val forecast=json.array("forecast").objects(6).map { row ->
        ForecastHour(row.whole("inHours",1,6).toInt(),condition(row),value(row,"rainMm",0.0..1000.0),value(row,"tempC",-100.0..70.0))
    }
    require(forecast.zipWithNext().all { (a,b) -> a.inHours<b.inHours }) { "Urutan prakiraan tidak valid." }
    return WeatherSnapshot(at,condition(json),value(json,"tempC",-100.0..70.0),value(json,"humidity",0.0..100.0),
        value(json,"cloud",0.0..100.0),value(json,"windMs",0.0..150.0),value(json,"rainMm",0.0..1000.0),forecast, (if (json.has("windFrom")) json.nullableNumber("windFrom") else null)?.takeIf { it in 0.0..360.0 })
}

/** WMO weather code to one of the five conditions, as `src/lib/weather.ts` reads it. */
internal fun conditionFromWmo(code: Int): String = when (code) {
    0, 1 -> "cerah"
    3, 45, 48 -> "mendung"
    in 51..67, in 80..82 -> "hujan"
    in 95..99 -> "badai"
    else -> "berawan"
}

/** An Open-Meteo answer turned into the shape our own server sends, and checked by the same reader. */
internal fun fromOpenMeteo(json: JSONObject): WeatherSnapshot {
    val now = json.getJSONObject("current")
    val at = now.getString("time")
    val hourly = json.getJSONObject("hourly")
    val times = hourly.getJSONArray("time")
    val first = (0 until times.length()).firstOrNull { times.getString(it).take(13) == at.take(13) }
    val ahead = org.json.JSONArray()
    if (first != null) for (h in 1..6) if (first + h < times.length()) ahead.put(JSONObject().put("inHours", h)
        .put("condition", conditionFromWmo(hourly.getJSONArray("weather_code").getInt(first + h)))
        .put("rainMm", hourly.getJSONArray("precipitation").getDouble(first + h)).put("tempC", hourly.getJSONArray("temperature_2m").getDouble(first + h)))
    return parseWeatherSnapshot(JSONObject().put("at", at).put("condition", conditionFromWmo(now.getInt("weather_code"))).put("tempC", now.getDouble("temperature_2m"))
        .put("humidity", now.getDouble("relative_humidity_2m")).put("cloud", now.getDouble("cloud_cover")).put("windMs", now.getDouble("wind_speed_10m"))
        .put("rainMm", now.getDouble("precipitation")).put("windFrom", now.opt("wind_direction_10m") ?: JSONObject.NULL).put("forecast", ahead))
}

/** "dari barat laut": the wind is named after where it comes from. */
internal fun windName(from: Double): String = "dari " + listOf("utara", "timur laut", "timur", "tenggara", "selatan", "barat daya", "barat", "barat laut")[Math.floorMod(Math.round(from / 45).toInt(), 8)]

/** Weather affects inspection and timing outdoors, never sensor readings or a watering amount. */
internal fun weatherNote(weather: WeatherSnapshot, placement: String): String? {
    if (placement=="indoor") return null
    if (weather.condition in listOf("hujan","badai")) return "Sedang hujan: pertimbangkan menunda siram."
    weather.forecast.firstOrNull { it.rainMm>=1.0 }?.let { return "Hujan sekitar ${it.inHours} jam lagi: pertimbangkan menunda siram." }
    return if(weather.tempC>=33.0) "Suhu tinggi: periksa media lebih sering." else null
}

/** Hours until enough rain to water a pot in the open (0 while it rains); null when no such rain is near. */
internal fun rainIn(weather: WeatherSnapshot?, placement: String?): Int? {
    if (weather == null || placement == null || placement == "indoor") return null
    if (weather.condition in listOf("hujan", "badai") && weather.rainMm >= 1.0) return 0
    return weather.forecast.firstOrNull { it.rainMm >= 2.0 }?.inHours
}

/** Too little rain to count on: it is seen on the window, but the soil hardly notices. */
internal fun isDrizzle(weather: WeatherSnapshot?, placement: String?) = weather != null && placement != null && placement != "indoor" && weather.condition == "hujan" && weather.rainMm < 1.0

/**
 * A dry pot in the open with rain on its way may wait for it. Soil far under its limit ([margin], in points) is never asked
 * to wait: under the rain itself it is told why. Neither is a pot whose reading has to be checked first.
 */
internal fun rainAdvice(rain: Int?, care: PotCare, drizzle: Boolean = false): String? = when {
    care.attention != Attention.NeedsWater || care.check != null -> null
    drizzle && (rain == null || care.margin < -8) -> "Gerimis belum cukup membasahi tanah. Siram hari ini."
    care.margin < -8 -> if (rain == 0) "Tanah masih terlalu kering walau hujan. Siram hari ini." else null
    rain == null -> null
    rain == 0 -> "Tanah mulai kering, tetapi sedang hujan. Lihat lagi setelah reda."
    else -> "Tanah mulai kering, tetapi hujan diperkirakan $rain jam lagi. Boleh ditunggu."
}
