package id.smartagro.app

import org.json.JSONObject
import java.time.Instant

data class CarePlant(
    val slotId: String,
    val unitId: String?,
    val name: String,
    val state: String,
    val bandSource: String?,
    val moisture: Double?,
    val measuredAt: Instant? = null,
    val bandLow: Double? = null,
    val bandHigh: Double? = null,
)
data class DeviceIssue(
    val unitId: String,
    val deviceId: String,
    val kind: String,
    val since: Instant?,
    val volts: Double? = null,
    val gapCount: Long? = null,
)
data class WateringOutlook(val state: String, val from: Instant?, val to: Instant?, val bandSource: String?)
data class WateringRise(val from: Instant, val to: Instant, val delta: Double)
data class UnitHealth(val deviceId: String?, val volts: Double?, val daysLeft: Double?, val gaps: Int, val moistureAt: Instant?, val phAt: Instant?)
data class AlertPreferences(val emailEnabled: Boolean, val kinds: Set<String>)
internal val careKinds = linkedMapOf("soil_dry" to "Tanah kering", "battery_low" to "Baterai lemah", "device_silent" to "Perangkat tidak mengirim", "soil_hot" to "Tanah terlalu panas")
internal fun careOk(json: JSONObject): JSONObject = json.also { require(it.optBoolean("ok")) { "Data perawatan belum tersedia. Coba lagi." } }
/** The app can be newer than the server it talks to (cloud before a release): PostgREST answers 404 for a function
 *  it does not have yet, which means "not here", not "broken". Every other failure still reaches the caller. */
internal suspend fun <T> missingRpcAsNull(fetch: suspend () -> T): T? = try { fetch() }
    catch (error: ApiFailure) { if (error.status == 404 && !error.expired) null else throw error }
/** The server accepts IANA names only (pg_timezone_names); a phone set to a bare offset ("GMT+07:00") sends WIB. */
internal fun careZone(id: String = java.time.ZoneId.systemDefault().id) = if ('/' in id) id else "Asia/Jakarta"
private fun JSONObject.optionalTime(key: String) = if (isNull(key)) null else instant(key)
private fun JSONObject.optionalText(key: String) = if (isNull(key)) null else text(key)
fun parseCarePlants(json: JSONObject): List<CarePlant> = careOk(json).array("plants").objects().map {
    val state = it.text("state")
    require(state in setOf("below", "ok", "above", "learning", "no_device", "no_reading"))
    val source = it.optionalText("band_source")
    require(source == null || source in setOf("own_pattern", "profile"))
    val band = it.optJSONArray("band")?.takeIf { arr -> arr.length() == 2 }?.let { arr ->
        val lo = (arr.opt(0) as? Number)?.toDouble()?.takeIf { n -> n.isFinite() && n in 0.0..100.0 }
        val hi = (arr.opt(1) as? Number)?.toDouble()?.takeIf { n -> n.isFinite() && n in 0.0..100.0 }
        if (lo != null && hi != null && lo < hi) lo to hi else null
    }
    CarePlant(
        it.id("slot_id"),
        if (it.isNull("unit_id")) null else it.id("unit_id"),
        it.text("name"),
        state,
        source,
        it.nullableNumber("moisture"),
        it.optionalTime("measured_at"),
        bandLow = band?.first,
        bandHigh = band?.second,
    )
}
fun parseDeviceIssues(json: JSONObject): List<DeviceIssue> {
    careOk(json)
    val issues = json.optJSONObject("devices")?.optJSONArray("issues") ?: return emptyList()
    return issues.objects(200).mapNotNull { row ->
        val kind = row.optString("kind").takeIf { it.isNotBlank() && it.length <= 40 } ?: return@mapNotNull null
        val unitId = if (row.has("unit_id") && !row.isNull("unit_id")) runCatching { row.id("unit_id") }.getOrNull() else null
        val deviceId = if (row.has("device_id") && !row.isNull("device_id")) runCatching { row.id("device_id") }.getOrNull() else null
        if (unitId == null || deviceId == null) return@mapNotNull null
        val detail = row.optJSONObject("detail")
        DeviceIssue(
            unitId = unitId,
            deviceId = deviceId,
            kind = kind,
            since = if (row.has("since") && !row.isNull("since")) runCatching { row.instant("since") }.getOrNull() else null,
            volts = detail?.takeIf { it.has("volts") && !it.isNull("volts") }?.optDouble("volts")?.takeIf(Double::isFinite),
            gapCount = detail?.takeIf { it.has("count") && !it.isNull("count") }?.optLong("count", -1L)?.takeIf { it >= 0L },
        )
    }
}
internal fun liveReferenceFor(species: SpeciesSpec?, plant: CarePlant?, demo: Boolean): Reference? {
    val curated = species?.takeIf { it.curated }?.let { referenceFor(it.speciesId) }
    if (demo) return species?.let { practiceReferenceFor(it.speciesId) }
    val lo = plant?.bandLow
    val hi = plant?.bandHigh
    if (lo != null && hi != null && lo < hi) {
        return Reference(
            low = lo,
            wet = hi,
            hotC = curated?.hotC ?: 35.0,
            ph = if (plant.bandSource == "profile" && curated != null) curated.ph else null,
        )
    }
    return null
}
internal fun deviceIssueLabel(issue: DeviceIssue): Pair<String, String> = when (issue.kind) {
    "battery_low" -> "Baterai perangkat lemah" to (issue.volts?.let { "Tegangan ${String.format(java.util.Locale.forLanguageTag("id-ID"), "%.2f", it)} V (< 3,4 V). Pastikan panel surya terkena matahari." }
        ?: "Tegangan di bawah 3,4 V. Pastikan panel surya terkena matahari.")
    "silent" -> "Perangkat tidak mengirim data" to "Belum ada kiriman lebih dari 90 menit. Periksa daya atau Wi-Fi pot ini."
    "gap" -> "Koneksi Wi-Fi sering putus" to "${issue.gapCount ?: 3} jeda kiriman dalam 7 hari terakhir. Dekatkan pot ke router atau periksa sinyal Wi-Fi."
    "soil_hot" -> "Tanah terlalu panas" to "Suhu tanah mencapai 35 °C atau lebih. Pindahkan pot ke tempat lebih teduh."
    else -> "Perlu pemeriksaan perangkat" to "Buka diagnostik sensor untuk melihat rincian."
}
fun parseOutlook(json: JSONObject): WateringOutlook = careOk(json).getJSONObject("outlook").let {
    val state = it.text("state"); require(state in setOf("below", "window", "waiting", "learning", "no_reading"))
    val from = it.optionalTime("from"); val to = it.optionalTime("to")
    require(state != "window" || from != null && to != null && !to.isBefore(from))
    WateringOutlook(state, from, to, it.optionalText("band_source"))
}
fun parseRises(json: JSONObject): List<WateringRise> = careOk(json).array("rises").objects().map {
    val from=it.instant("from");val to=it.instant("to");val delta=it.nullableNumber("delta")
    require(!to.isBefore(from) && delta != null && delta >= 5)
    WateringRise(from,to,delta)
}
fun parseUnitHealth(json: JSONObject): UnitHealth = careOk(json).let {
    val battery=it.array("battery").objects().maxByOrNull { row -> row.instant("at") }
    val calibration=it.optJSONObject("calibration")
    UnitHealth(if(it.isNull("device_id")) null else it.id("device_id"),battery?.nullableNumber("volts"),it.nullableNumber("battery_days_left"),it.array("upload_gaps").length(),calibration?.optionalTime("moisture_at"),calibration?.optionalTime("ph_at"))
}
fun parseAlertPreferences(json: JSONObject): AlertPreferences = careOk(json).let {
    require(it.opt("email_enabled") is Boolean)
    val kinds=it.array("kinds");val values=(0 until kinds.length()).map { i -> kinds.getString(i) }.toSet()
    require(values.all { kind -> kind in careKinds })
    AlertPreferences(it.getBoolean("email_enabled"),values)
}
internal fun bandSourceLabel(source: String?) = when(source) { "own_pattern" -> "Berdasarkan pola pot Anda"; "profile" -> "Acuan dari Tane untuk tanaman ini"; else -> "Pita perawatan belum tersedia" }
internal fun careStateLabel(state: String) = when(state) { "below" -> "Perlu disiram"; "ok" -> "Dalam pita pot"; "above" -> "Di atas pita pot"; "learning" -> "Sedang mempelajari pola pot"; "no_device" -> "Belum terhubung ke perangkat"; else -> "Menunggu bacaan sensor" }

internal fun careState(plant: CarePlant, now: Instant): String = if (plant.state in setOf("below", "ok", "above") && (plant.measuredAt == null || !fresh(plant.measuredAt, now))) "no_reading" else plant.state
