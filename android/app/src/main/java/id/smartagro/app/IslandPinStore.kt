package id.smartagro.app

import android.content.SharedPreferences
import androidx.core.content.edit
import java.security.MessageDigest

/** Device-local preference. Null owner is reserved for practice, never an unsigned-in live session. */
internal class IslandPinStore(private val prefs: SharedPreferences, endpoint: String, owner: String?) {
    private val key = if (owner == null) "island.practice" else {
        val scope = endpoint.trimEnd('/') + "|" + owner
        "island." + MessageDigest.getInstance("SHA-256").digest(scope.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    fun set(id: String?) = prefs.edit { if (id == null) remove(key) else putString(key, id) }

    /** Call only with a complete, successfully loaded inventory, never an empty loading or error state. */
    fun read(active: List<PlantUnit>): String? {
        val id = prefs.getString(key, null) ?: return null
        if (active.any { it.id == id }) return id
        set(null)
        return null
    }
}
