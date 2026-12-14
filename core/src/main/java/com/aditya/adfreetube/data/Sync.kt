package com.aditya.adfreetube.data

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

/**
 * Wi-Fi sync between the phone and TV apps. Works directly on a profile's stored data, so the TV
 * can sync any of its profiles, not just the one on screen.
 *
 * Rules: an item is identified by its url (or playlist id) and carries the time it was added ("at");
 * removals are remembered as tombstones. Merging keeps the newest version of each item and drops
 * items removed after they were added. Resume positions keep the most recently watched.
 */
object Sync {
    /** Stored list -> (id field, max items) */
    private val LISTS = linkedMapOf(
        "watched" to ("url" to 300),
        "watch_later" to ("url" to 500),
        "liked" to ("url" to 500),
        "subs" to ("url" to 2000),
        "playlists" to ("url" to 500),
        "my_playlists" to ("id" to 200),
    )

    fun export(prefs: SharedPreferences): JSONObject {
        val lists = JSONObject()
        LISTS.keys.forEach { k -> lists.put(k, JSONArray(prefs.getString(k, "[]"))) }
        return JSONObject()
            .put("v", 1)
            .put("lists", lists)
            .put("positions", JSONObject(prefs.getString("positions", "{}")!!))
            .put("tombstones", Tombstones.all(prefs))
    }

    /** Merges [remote] into the profile stored in [prefs]. Returns true if anything changed. */
    fun merge(prefs: SharedPreferences, remote: JSONObject): Boolean {
        val local = export(prefs)
        val tomb = mergeTombstones(local.getJSONObject("tombstones"), remote.optJSONObject("tombstones") ?: JSONObject())
        val edit = prefs.edit()
        var changed = false

        for ((key, spec) in LISTS) {
            val (idField, max) = spec
            val mine = local.getJSONObject("lists").getJSONArray(key)
            val theirs = remote.optJSONObject("lists")?.optJSONArray(key) ?: JSONArray()
            val merged = mergeList(mine, theirs, idField, tomb.optJSONObject(key) ?: JSONObject(), max)
            if (merged.toString() != mine.toString()) {
                edit.putString(key, merged.toString())
                changed = true
            }
        }

        val pos = local.getJSONObject("positions")
        val theirPos = remote.optJSONObject("positions") ?: JSONObject()
        var posChanged = false
        theirPos.keys().forEach { url ->
            val t = theirPos.optJSONObject(url) ?: return@forEach
            val m = pos.optJSONObject(url)
            if (m == null || t.optLong("u") > m.optLong("u")) {
                pos.put(url, t)
                posChanged = true
            }
        }
        if (posChanged) {
            while (pos.length() > 300) {
                // drop the oldest
                val oldest = pos.keys().asSequence().minByOrNull { pos.optJSONObject(it)?.optLong("u") ?: 0 } ?: break
                pos.remove(oldest)
            }
            edit.putString("positions", pos.toString())
            changed = true
        }

        if (tomb.toString() != local.getJSONObject("tombstones").toString()) {
            edit.putString("tombstones", tomb.toString())
            changed = true
        }
        edit.commit()
        return changed
    }

    private fun mergeTombstones(a: JSONObject, b: JSONObject): JSONObject {
        val out = JSONObject(a.toString())
        b.keys().forEach { list ->
            val src = b.optJSONObject(list) ?: return@forEach
            val dst = out.optJSONObject(list) ?: JSONObject().also { out.put(list, it) }
            src.keys().forEach { id -> if (src.optLong(id) > dst.optLong(id)) dst.put(id, src.optLong(id)) }
        }
        return out
    }

    private fun mergeList(mine: JSONArray, theirs: JSONArray, idField: String, tomb: JSONObject, max: Int): JSONArray {
        val byId = LinkedHashMap<String, JSONObject>()
        fun offer(o: JSONObject) {
            val id = o.optString(idField).ifEmpty { return }
            val cur = byId[id]
            if (cur == null || o.optLong("at") > cur.optLong("at")) byId[id] = o
        }
        for (i in 0 until mine.length()) offer(mine.getJSONObject(i))
        for (i in 0 until theirs.length()) offer(theirs.getJSONObject(i))
        val kept = byId.values.filter { o ->
            val removedAt = tomb.optLong(o.optString(idField), 0)
            removedAt == 0L || o.optLong("at") > removedAt
        }
        val ordered = kept.withIndex().sortedWith(compareByDescending<IndexedValue<JSONObject>> { it.value.optLong("at") }.thenBy { it.index })
        val out = JSONArray()
        ordered.take(max).forEach { out.put(it.value) }
        return out
    }
}
