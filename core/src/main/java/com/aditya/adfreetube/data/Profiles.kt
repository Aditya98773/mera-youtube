package com.aditya.adfreetube.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

/**
 * Family profiles, Netflix-style. Each profile's library lives in its own SharedPreferences file.
 * The first profile uses the original "history" file, so data from before profiles existed is kept.
 */
data class Profile(val id: String, val name: String, val color: Long) {
    val prefsName get() = if (id == FIRST_ID) "history" else "history_$id"

    companion object {
        const val FIRST_ID = "main"
    }
}

object Profiles {
    val guest = Profile("guest", "Guest", 0xFF455A64)
    val COLORS = listOf(0xFFFF3030, 0xFF2D9CDB, 0xFF27AE60, 0xFFF2994A, 0xFF9B51E0, 0xFFEB5797, 0xFF00B8A9, 0xFFF2C94C)

    private lateinit var store: SharedPreferences
    val all = mutableStateListOf<Profile>()
    var current by mutableStateOf(Profile(Profile.FIRST_ID, "Aditya", COLORS[0]))
        private set

    fun init(context: Context) {
        context.deleteSharedPreferences(guest.prefsName)
        store = context.getSharedPreferences("profiles", Context.MODE_PRIVATE)
        val arr = JSONArray(store.getString("list", "[]"))
        all.clear()
        all += (0 until arr.length()).map {
            val o = arr.getJSONObject(it)
            Profile(o.getString("id"), o.getString("name"), o.getLong("color"))
        }
        if (all.isEmpty()) {
            all += Profile(Profile.FIRST_ID, "Aditya", COLORS[0])
            save()
        }
        current = all.firstOrNull { it.id == store.getString("current", null) } ?: all.first()
    }

    /** Whether to show "Who's watching?" when the app opens. */
    val askOnStart get() = all.size > 1

    fun select(context: Context, p: Profile) {
        if (current == guest || p == guest) context.deleteSharedPreferences(guest.prefsName)
        current = p
        if (p != guest) store.edit().putString("current", p.id).apply()
        History.switchTo(context, p.prefsName)
    }

    fun add(name: String): Profile {
        val used = all.map { it.color }.toSet()
        val p = Profile(
            System.currentTimeMillis().toString(36),
            name.trim().ifEmpty { "Profile ${all.size + 1}" }.take(20),
            COLORS.firstOrNull { it !in used } ?: COLORS[all.size % COLORS.size],
        )
        all += p
        save()
        return p
    }

    fun rename(id: String, name: String) {
        val i = all.indexOfFirst { it.id == id }
        if (i < 0 || name.isBlank()) return
        all[i] = all[i].copy(name = name.trim().take(20))
        if (current.id == id) current = all[i]
        save()
    }

    /** Deletes a profile and its data. The last remaining profile can't be deleted. */
    fun delete(context: Context, id: String) {
        if (all.size <= 1) return
        val p = all.firstOrNull { it.id == id } ?: return
        all.remove(p)
        save()
        context.getSharedPreferences(p.prefsName, Context.MODE_PRIVATE).edit().clear().apply()
        if (current.id == id) select(context, all.first())
    }

    private fun save() {
        val arr = JSONArray()
        all.forEach { arr.put(JSONObject().put("id", it.id).put("name", it.name).put("color", it.color)) }
        store.edit().putString("list", arr.toString()).apply()
    }
}
