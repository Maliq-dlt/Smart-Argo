package id.smartagro.app

import android.content.SharedPreferences
import org.json.JSONObject
import java.util.UUID

/** One pending journal action per backend and account. Its UUID survives a lost response and process death. */
internal data class CareDraft(val care: PendingCare, val requestId: String, val sendAfter: Long, val sending: Boolean = false)

internal class CareDraftStore(private val prefs: SharedPreferences, endpoint: String, accountId: String) {
    private val key = payloadHash(endpoint, accountId)

    private fun decode(encoded: String): CareDraft {
        val json = JSONObject(encoded)
        val care = PendingCare(json.text("unit"),json.text("kind"),json.instant("at"),json.nullableNumber("ml"))
        val id = json.id("request")
        careJournalBody(care.unitId,id,care.kind,care.at,care.amountMl,"")
        val after = json.getLong("send_after")
        require(after >= 0)
        return CareDraft(care,id,after,json.getBoolean("sending"))
    }

    fun read(): CareDraft? = prefs.getString(key,null)?.let(::decode)

    fun restore(onDamaged: () -> Unit): CareDraft? = synchronized(SessionStore.lock) {
        val raw = prefs.all[key] ?: return null
        if (raw is String) {
            try {
                return decode(raw)
            } catch (_: Exception) {
                // Keep the original if its JSON or care fields cannot be decoded.
            }
        }
        val archive = "$key.damaged.${UUID.randomUUID()}"
        val edit = prefs.edit()
        when (raw) {
            is String -> edit.putString(archive,raw)
            is Int -> edit.putInt(archive,raw)
            is Long -> edit.putLong(archive,raw)
            is Float -> edit.putFloat(archive,raw)
            is Boolean -> edit.putBoolean(archive,raw)
            is Set<*> -> edit.putStringSet(archive,raw.map { it as String }.toSet())
            else -> error("Format penyimpanan draf tidak dikenal.")
        }
        check(edit.remove(key).commit()) { "Draf rusak belum dapat dipindahkan." }
        onDamaged()
        null
    }

    fun enqueue(care: PendingCare, now: Long): CareDraft = synchronized(SessionStore.lock) {
        check(read() == null) { "Masih ada catatan perawatan yang menunggu dikirim." }
        CareDraft(care,UUID.randomUUID().toString(),now+5000).also { save(it) }
    }

    fun begin(id: String): Boolean = synchronized(SessionStore.lock) {
        val current = read() ?: return false
        if (current.requestId != id) return false
        if (!current.sending) save(current.copy(sending = true))
        true
    }

    fun remove(id: String, undo: Boolean = false): Boolean = synchronized(SessionStore.lock) {
        val current = read() ?: return true
        if (current.requestId != id || (undo && current.sending)) return false
        check(prefs.edit().remove(key).commit()) { "Catatan lokal belum dapat dihapus." }
        true
    }

    fun clearForAccountDeletion() = synchronized(SessionStore.lock) {
        val edit = prefs.edit().remove(key)
        prefs.all.keys.filter { it.startsWith("$key.damaged.") }.forEach { edit.remove(it) }
        check(edit.commit()) { "Catatan lokal belum dapat dihapus." }
    }

    private fun save(draft: CareDraft) {
        val c = draft.care
        val value = JSONObject().put("unit",c.unitId).put("kind",c.kind).put("at",c.at.toString())
            .put("ml",c.amountMl ?: JSONObject.NULL).put("request",draft.requestId)
            .put("send_after",draft.sendAfter).put("sending",draft.sending)
        check(prefs.edit().putString(key,value.toString()).commit()) { "Catatan belum tersimpan di HP." }
    }
}
