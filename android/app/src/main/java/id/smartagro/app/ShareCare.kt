package id.smartagro.app

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import org.json.JSONObject

/** One way of caring that this account sent in, and what the reviewer answered. */
data class CareShare(val id: String, val species: String, val scope: String, val status: String, val revision: Int,
                              val note: String?, val method: String, val evidence: String, val numbers: JSONObject) {
    val words get() = when (status) {
        "pending_review" -> "Sedang diperiksa"
        "needs_revision" -> "Perlu diperbaiki"
        "approved" -> "Sudah terbit"
        "rejected" -> "Belum diterima"
        else -> "Sedang diproses"
    }
}

data class CareShares(val mayShare: Boolean, val profiles: Map<String, String>, val mine: List<CareShare>)

/** `knowledge_workspace`, kept to what this account wrote itself: reviewing other people's stays on the web. */
internal fun parseCareShares(json: JSONObject, accountId: String): CareShares {
    careOk(json)
    val roles = json.array("roles").let { list -> (0 until list.length()).map { list.getString(it) } }
    val profiles = json.array("profiles").objects().associate { it.getString("id") to (it.getString("species_variety") to it.getString("context_scope")) }
    return CareShares("contributor" in roles, profiles.mapValues { it.value.first },
        json.array("contributions").objects().filter { it.getString("author_account_id") == accountId }.map {
            val about = profiles[it.getString("profile_id")]
            CareShare(it.getString("id"), about?.first ?: "Tanaman", about?.second.orEmpty(), it.getString("status"), it.getInt("revision_count"),
                it.optJSONObject("latest_review")?.optString("decision_reason")?.takeIf(String::isNotBlank),
                it.getString("source_method_license"), it.getString("evidence_ref"), it.getJSONObject("proposed_parameters"))
        })
}

/** "28, 30 31" as three readings; a decimal is written with a point here because the comma separates. Null when a part is no percentage. */
internal fun percentages(text: String): List<Double>? = text.split(',', ';', ' ', '\n').filter(String::isNotBlank)
    .map { it.trim().removeSuffix("%").toDoubleOrNull()?.takeIf { n -> n in 0.0..100.0 } ?: return null }

private fun number(text: String) = text.trim().replace(',', '.').toDoubleOrNull()
private fun middle(list: List<Double>) = list.sorted().let { if (it.size % 2 == 1) it[it.size / 2] else (it[it.size / 2 - 1] + it[it.size / 2]) / 2 }

internal data class ShareDraft(val species: String = "", val scope: String = "", val media: String = "", val phase: String = "",
                               val dry: String = "", val wet: String = "", val phLow: String = "", val phHigh: String = "",
                               val hot: String = "34", val hours: String = "12", val method: String = "", val evidence: String = "") {
    /** The first thing still missing, in the order of the form; the limits are those of `profile_parameters_valid`. */
    fun missing(): String? {
        val dryList = percentages(dry); val wetList = percentages(wet)
        val low = number(phLow); val high = number(phHigh)
        return when {
            species.isBlank() || species.trim().length > 120 -> "Isi nama tanamannya."
            scope.isBlank() || scope.trim().length > 1000 -> "Ceritakan di mana tanaman ini dirawat."
            media.isBlank() || media.trim().length > 120 -> "Isi media tanamnya."
            phase.isBlank() || phase.trim().length > 120 -> "Isi umur atau fase tanamannya."
            dryList == null || dryList.size !in 3..100 -> "Isi sedikitnya tiga angka saat tanah perlu disiram, dari 0 sampai 100."
            wetList == null || wetList.size !in 3..100 -> "Isi sedikitnya tiga angka sesudah disiram, dari 0 sampai 100."
            middle(wetList) - middle(dryList) < 10 -> "Angka sesudah disiram perlu lebih tinggi sedikitnya 10 dari angka saat kering."
            low == null || high == null || low !in 0.0..14.0 || high !in 0.0..14.0 || low >= high -> "Isi pH terendah dan tertinggi, dari 0 sampai 14."
            number(hot)?.let { it in 20.0..60.0 } != true -> "Batas panas diisi antara 20 dan 60 °C."
            number(hours)?.let { it in .1..24.0 } != true -> "Jarak memeriksa diisi antara 0,1 dan 24 jam."
            method.isBlank() || method.trim().length > 1000 -> "Ceritakan cara Anda mengukurnya."
            evidence.isBlank() || evidence.trim().length > 1000 -> "Sebutkan catatan yang mendukungnya."
            else -> null
        }
    }

    /** Exactly the eleven fields the server checks. Nothing here claims to be calibrated. */
    fun numbers(): JSONObject = JSONObject().put("pot_id", "profil-komunitas").put("crop", species.trim()).put("media", media.trim()).put("phase", phase.trim())
        .put("validated", false).put("ph_validated", false)
        .put("needs_water", JSONArray(percentages(dry)!!)).put("drained", JSONArray(percentages(wet)!!))
        .put("next_visit_h", number(hours)!!).put("hot_c", number(hot)!!)
        .put("ph_range", JSONArray(listOf(number(phLow)!!, number(phHigh)!!)))

    companion object {
        fun of(share: CareShare): ShareDraft {
            fun list(key: String) = share.numbers.optJSONArray(key)?.let { a -> (0 until a.length()).map { plain(a.getDouble(it)) } }.orEmpty()
            val ph = list("ph_range")
            return ShareDraft(share.species, share.scope, share.numbers.optString("media"), share.numbers.optString("phase"),
                list("needs_water").joinToString(", "), list("drained").joinToString(", "), ph.getOrElse(0) { "" }.replace('.', ','), ph.getOrElse(1) { "" }.replace('.', ','),
                plain(share.numbers.optDouble("hot_c", 34.0)).replace('.', ','), plain(share.numbers.optDouble("next_visit_h", 12.0)).replace('.', ','), share.method, share.evidence)
        }
        private fun plain(value: Double) = if (value % 1.0 == 0.0) value.toInt().toString() else value.toString()
    }
}

/** What this account shared about caring for a plant, and the form that sends or repairs one. */
@Composable internal fun ShareCareSheet(state: AppState, model: AgroViewModel, onDismiss: () -> Unit) {
    val mine = state.careShares?.mine.orEmpty()
    var writing by rememberSaveable { mutableStateOf(mine.isEmpty()) }
    var fixing by remember { mutableStateOf<CareShare?>(null) }
    val count = mine.size to mine.sumOf { it.revision }
    val before = remember { mutableStateOf(count) }
    LaunchedEffect(count) { if (count != before.value) { before.value = count; writing = false; fixing = null } }
    AgroSheet("Bagikan cara merawat", onDismiss, expanded = true) {
        if (state.messageIsError) state.message?.let { Banner(it, Modifier.padding(bottom = 12.dp), true) }
        if (writing || fixing != null) key(fixing?.id) { ShareForm(state, model, fixing) }
        else {
            Group {
                mine.forEach { share ->
                    Cell(share.species, subtitle = share.note?.let { "Catatan pemeriksa: $it" }, value = share.words, chevron = share.status == "needs_revision",
                        onClick = if (share.status == "needs_revision") ({ fixing = share }) else null)
                }
            }
            Spacer(Modifier.height(20.dp))
            PrimaryButton("Bagikan tanaman lain", { writing = true }, Modifier.fillMaxWidth(), enabled = !state.busy)
        }
        Spacer(Modifier.height(20.dp))
    }
}

@Composable private fun ShareForm(state: AppState, model: AgroViewModel, fixing: CareShare?) {
    val start = remember { fixing?.let(ShareDraft::of) ?: ShareDraft() }
    var draft by remember { mutableStateOf(start) }
    var allowed by remember { mutableStateOf(false) }
    var tried by remember { mutableStateOf(false) }
    val missing = draft.missing() ?: if (allowed) null else "Nyalakan izin berbagi di bawah."
    fixing?.note?.let { Banner(it, Modifier.padding(bottom = 12.dp)) }
    Footnote("Catatan Anda diperiksa dulu sebelum terbit. Jangan sertakan alamat atau data pribadi.")
    Group {
        FieldRow("Tanaman", draft.species, { draft = draft.copy(species = it) }, "Cabai rawit", enabled = fixing == null)
        FieldRow("Tempat", draft.scope, { draft = draft.copy(scope = it) }, "Teras, kena matahari pagi", enabled = fixing == null)
        FieldRow("Media tanam", draft.media, { draft = draft.copy(media = it) }, "Tanah dan sekam")
        FieldRow("Umur atau fase", draft.phase, { draft = draft.copy(phase = it) }, "Mulai berbunga")
    }
    SectionTitle("Kelembapan tanah")
    Group(footer = listOfNotNull(read("Saat perlu disiram", draft.dry), read("Sesudah disiram", draft.wet)).joinToString("\n")
        .ifEmpty { "Tulis sedikitnya tiga angka dari sensor, dipisah koma." }) {
        FieldRow("Perlu disiram", draft.dry, { draft = draft.copy(dry = it) }, "28, 30, 31")
        FieldRow("Sesudah disiram", draft.wet, { draft = draft.copy(wet = it) }, "58, 60, 62")
    }
    SectionTitle("Batas lain")
    Group {
        FieldRow("pH terendah", draft.phLow, { draft = draft.copy(phLow = it) }, "5,5", keyboard = KeyboardType.Decimal)
        FieldRow("pH tertinggi", draft.phHigh, { draft = draft.copy(phHigh = it) }, "7", keyboard = KeyboardType.Decimal)
        FieldRow("Terlalu panas (°C)", draft.hot, { draft = draft.copy(hot = it) }, "34", keyboard = KeyboardType.Decimal)
        FieldRow("Periksa lagi (jam)", draft.hours, { draft = draft.copy(hours = it) }, "12", keyboard = KeyboardType.Decimal)
    }
    SectionTitle("Dari mana angkanya")
    Group {
        FieldRow("Cara mengukur", draft.method, { draft = draft.copy(method = it) }, "Sensor Tane, dua minggu", singleLine = false)
        FieldRow("Catatan pendukung", draft.evidence, { draft = draft.copy(evidence = it) }, "Catatan siram bulan ini", singleLine = false)
        ToggleCell("Saya boleh membagikan ini", allowed, { allowed = it }, subtitle = "Data dan sumbernya milik saya atau boleh dibagikan")
    }
    if (tried && missing != null) Text(missing, Modifier.padding(horizontal = 4.dp, vertical = 12.dp), style = T.subhead, color = palette.warn)
    else Spacer(Modifier.height(20.dp))
    PrimaryButton(if (fixing == null) "Kirim untuk diperiksa" else "Kirim perbaikan", {
        tried = true
        if (missing == null) model.shareCare(draft, fixing)
    }, Modifier.fillMaxWidth(), enabled = !state.busy, busy = state.busy)
}

/** Says back which numbers were understood, so a decimal comma never slips in as two readings. */
private fun read(label: String, text: String): String? = percentages(text)?.takeIf { it.isNotEmpty() }
    ?.let { "$label terbaca ${it.size} angka: ${it.joinToString(" · ") { n -> if (n % 1.0 == 0.0) "${n.toInt()} %" else "${n.toString().replace('.', ',')} %" }}" }
