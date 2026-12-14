package com.aditya.adfreetube

import android.content.SharedPreferences
import com.aditya.adfreetube.data.Sync
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

/** In-memory SharedPreferences for tests. */
class MemPrefs : SharedPreferences {
    val map = HashMap<String, Any?>()
    override fun getAll() = map
    override fun getString(k: String, d: String?) = map[k] as String? ?: d
    override fun getStringSet(k: String, d: MutableSet<String>?) = d
    override fun getInt(k: String, d: Int) = map[k] as Int? ?: d
    override fun getLong(k: String, d: Long) = map[k] as Long? ?: d
    override fun getFloat(k: String, d: Float) = map[k] as Float? ?: d
    override fun getBoolean(k: String, d: Boolean) = map[k] as Boolean? ?: d
    override fun contains(k: String) = k in map
    override fun registerOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    override fun unregisterOnSharedPreferenceChangeListener(l: SharedPreferences.OnSharedPreferenceChangeListener?) {}
    override fun edit(): SharedPreferences.Editor = object : SharedPreferences.Editor {
        val pending = HashMap<String, Any?>()
        override fun putString(k: String, v: String?) = apply { pending[k] = v }
        override fun putStringSet(k: String, v: MutableSet<String>?) = this
        override fun putInt(k: String, v: Int) = apply { pending[k] = v }
        override fun putLong(k: String, v: Long) = apply { pending[k] = v }
        override fun putFloat(k: String, v: Float) = apply { pending[k] = v }
        override fun putBoolean(k: String, v: Boolean) = apply { pending[k] = v }
        override fun remove(k: String) = apply { pending[k] = null }
        override fun clear() = apply { map.clear() }
        override fun commit(): Boolean { apply(); return true }
        override fun apply() { pending.forEach { (k, v) -> if (v == null) map.remove(k) else map[k] = v } }
    }
}

class SyncTest {
    private fun item(url: String, at: Long) = JSONObject().put("url", url).put("title", url).put("at", at)

    private fun later(vararg items: JSONObject) = JSONArray().apply { items.forEach { put(it) } }.toString()

    private fun urls(p: SharedPreferences, key: String): List<String> {
        val a = JSONArray(p.getString(key, "[]"))
        return (0 until a.length()).map { a.getJSONObject(it).getString("url") }
    }

    @Test
    fun mergesBothWaysAndRespectsRemovals() {
        val tv = MemPrefs()
        val phone = MemPrefs()
        tv.edit().putString("watch_later", later(item("a", 100), item("b", 90))).commit()
        phone.edit().putString("watch_later", later(item("c", 120))).commit()
        // Phone removed "b" after the TV added it
        phone.edit().putString("tombstones", JSONObject().put("watch_later", JSONObject().put("b", 95)).toString()).commit()
        // Phone watched "a" further, more recently
        tv.edit().putString("positions", JSONObject().put("a", JSONObject().put("p", 10).put("d", 100).put("u", 1)).toString()).commit()
        phone.edit().putString("positions", JSONObject().put("a", JSONObject().put("p", 50).put("d", 100).put("u", 2)).toString()).commit()

        // Sync = each side merges the other's export
        val tvData = Sync.export(tv)
        val phoneData = Sync.export(phone)
        Sync.merge(tv, phoneData)
        Sync.merge(phone, tvData)

        assertEquals(listOf("c", "a"), urls(tv, "watch_later"))
        assertEquals(listOf("c", "a"), urls(phone, "watch_later"))
        assertEquals(50, JSONObject(tv.getString("positions", "{}")!!).getJSONObject("a").getInt("p"))

        // Re-adding after a removal wins
        tv.edit().putString("watch_later", later(item("b", 200), item("c", 120), item("a", 100))).commit()
        Sync.merge(phone, Sync.export(tv))
        assertEquals(listOf("b", "c", "a"), urls(phone, "watch_later"))
    }
}
