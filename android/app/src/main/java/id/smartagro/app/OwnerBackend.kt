package id.smartagro.app

import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate

data class EnergyDay(val day: LocalDate, val windows: Long, val solarWh: Double, val loadWh: Double, val creditedPoints: Long)
data class EnergyPolicy(val version: String, val baseWh: Double, val era: Long, val effectiveWh: Double, val remainderWh: Double,
                        val dailyCap: Long, val halvingDays: Long?, val nextHalvingAt: Instant?)
data class EnergySummary(val days: List<EnergyDay>, val policy: EnergyPolicy?)
data class PublishedUnitProfile(val id: String, val species: String, val version: Long, val evidence: String)
data class MascotReply(val unitId: String, val text: String, val source: String)

internal fun parseEnergySummary(json: JSONObject, count: Int): EnergySummary {
    careOk(json)
    fun JSONObject.wh(key: String) = requireNotNull(nullableNumber(key)).also { require(it >= 0) }
    val days = json.array("days").objects(31).map { row ->
        EnergyDay(LocalDate.parse(row.text("day")), row.whole("windows"), row.wh("solar_wh"), row.wh("load_wh"), row.whole("credited_points"))
    }
    require(count in 1..31 && days.size == count && days.zipWithNext().all { (a,b) -> b.day == a.day.plusDays(1) })
    require(json.has("policy"))
    val policy = if (json.isNull("policy")) null else json.getJSONObject("policy").let { p ->
        val rate = p.wh("effective_wh_per_point")
        val carry = p.wh("remainder_wh")
        require(rate > 0 && carry < rate && p.has("halving_days") && p.has("next_halving_at"))
        val interval = if (p.isNull("halving_days")) null else p.whole("halving_days", 30, 3650)
        require((interval == null) == p.isNull("next_halving_at"))
        EnergyPolicy(p.text("version"), p.wh("wh_per_point").also { require(it > 0) }, p.whole("era"), rate, carry,
            p.whole("daily_cap", 1), interval, interval?.let { p.instant("next_halving_at") })
    }
    return EnergySummary(days, policy)
}

suspend fun AgroApi.energySummary(days: Int = 7): EnergySummary {
    require(days in 1..31)
    return parseEnergySummary(rpc("my_energy_summary", JSONObject().put("p_days", days)), days)
}

suspend fun AgroApi.publishedUnitProfiles(): List<PublishedUnitProfile> =
    careOk(rpc("published_profile_versions")).array("profiles").objects().map {
        PublishedUnitProfile(it.id("id"), it.text("species_variety"), it.whole("version", 1), it.text("evidence_level"))
    }

suspend fun AgroApi.createSensorUnit(productId: String, profileId: String, label: String): String {
    val name = label.trim()
    require(name.isNotEmpty() && name.codePointCount(0,name.length) <= 120 && name.none(Char::isISOControl))
    val body = JSONObject().put("p_product_id",productId).put("p_profile_version_id",profileId).put("p_label",name)
    body.id("p_product_id"); body.id("p_profile_version_id")
    return withIdempotentRequest("create-unit",productId,payloadHash(profileId,name)) { request ->
        careOk(rpc("create_my_unit_once",body.put("p_request_id",request))).id("unit_id")
    }
}

suspend fun AgroApi.askMascot(unitId: String, question: String): MascotReply {
    JSONObject().put("id",unitId).id("id")
    val text = question.trim()
    require(text.length in 1..500 && text.none { it.isISOControl() && it != '\n' })
    if (Regex("pupuk|pemupukan|fertili",RegexOption.IGNORE_CASE).containsMatchIn(text)) {
        // The journal RPC defaults to the last 31 days and pins subsequent pages to the first snapshot.
        var snapshot: Instant? = null
        var cursor: HistoryCursor? = null
        do {
            val page = readCareJournal(unitId, snapshot = snapshot, cursor = cursor, limit = 100)
            page.entries.firstOrNull { it.kind == "fertilizing" }?.let {
                return MascotReply(unitId, "Pemupukan terakhir dalam jurnal tercatat pada ${time(it.observedAt)}.", "journal")
            }
            snapshot = page.snapshot
            cursor = page.next
        } while (cursor != null)
        return MascotReply(unitId, "Belum ada catatan pemupukan dalam 31 hari terakhir.", "journal")
    }
    val candidates = rpc("my_device_units").array("units").objects(300).filter {
        it.id("unit_id") == unitId && it.optString("device_status") == "active"
    }
    val device = candidates.filter { it.optBoolean("placed") }.ifEmpty { candidates }.singleOrNull()
        ?: throw ApiFailure("Pilih pot dengan satu perangkat aktif untuk meminta penjelasan.")
    val result = explain(unitId,device.id("device_id"),text)
    return MascotReply(unitId,result.ai?.answer ?: result.ai?.explanation ?: result.explanation,result.sourceMode)
}
