package com.aditya.adfreetube.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import org.json.JSONArray
import org.json.JSONObject

/** A persisted, Compose-observable list of videos (history, watch later, liked). */
class VideoList(private val key: String, private val max: Int = 500) {
    val items = mutableStateListOf<Video>()

    fun load(prefs: SharedPreferences) {
        val arr = JSONArray(prefs.getString(key, "[]"))
        items.clear()
        items += (0 until arr.length()).map { i ->
            val o = arr.getJSONObject(i)
            Video(
                url = o.getString("url"),
                title = o.getString("title"),
                channel = o.optString("channel"),
                thumbnail = o.optString("thumb").ifEmpty { null },
                durationSec = o.optLong("dur", -1),
                channelUrl = o.optString("channelUrl").ifEmpty { null },
                avatar = o.optString("avatar").ifEmpty { null },
                isShort = o.optBoolean("short"),
            )
        }
    }

    operator fun contains(url: String) = items.any { it.url == url }

    fun addFirst(v: Video) {
        items.removeAll { it.url == v.url }
        items.add(0, v)
        while (items.size > max) items.removeAt(items.lastIndex)
        save()
    }

    fun remove(url: String) {
        items.removeAll { it.url == url }
        save()
    }

    fun toggle(v: Video) = if (v.url in this) remove(v.url) else addFirst(v)

    fun clear() {
        items.clear()
        save()
    }

    private fun save() {
        val arr = JSONArray()
        items.forEach {
            arr.put(
                JSONObject()
                    .put("url", it.url)
                    .put("title", it.title)
                    .put("channel", it.channel)
                    .put("thumb", it.thumbnail ?: "")
                    .put("dur", it.durationSec)
                    .put("channelUrl", it.channelUrl ?: "")
                    .put("avatar", it.avatar ?: "")
                    .put("short", it.isShort)
            )
        }
        History.prefs.edit().putString(key, arr.toString()).apply()
    }
}

/** Local-only library: history, resume positions, watch later, likes, subscriptions, playlists, settings. */
object History {
    internal lateinit var prefs: SharedPreferences

    val history = VideoList("watched", 300)
    val watchLater = VideoList("watch_later")
    val liked = VideoList("liked")

    /** url -> watched fraction 0..1, observable by Compose for the red progress bars. */
    val progress = mutableStateMapOf<String, Float>()
    val subscriptions = mutableStateListOf<Channel>()
    val savedPlaylists = mutableStateListOf<Playlist>()

    fun init(context: Context) {
        prefs = context.getSharedPreferences("history", Context.MODE_PRIVATE)
        history.load(prefs)
        watchLater.load(prefs)
        liked.load(prefs)
        val pos = JSONObject(prefs.getString("positions", "{}")!!)
        pos.keys().forEach { k ->
            val o = pos.getJSONObject(k)
            val dur = o.optLong("d")
            if (dur > 0) progress[k] = (o.optLong("p").toFloat() / dur).coerceIn(0f, 1f)
        }
        val subs = JSONArray(prefs.getString("subs", "[]"))
        subscriptions += (0 until subs.length()).map {
            val o = subs.getJSONObject(it)
            Channel(o.getString("url"), o.getString("name"), o.optString("avatar").ifEmpty { null })
        }
        val pls = JSONArray(prefs.getString("playlists", "[]"))
        savedPlaylists += (0 until pls.length()).map {
            val o = pls.getJSONObject(it)
            Playlist(o.getString("url"), o.getString("title"), o.optString("channel"), o.optString("thumb").ifEmpty { null }, o.optLong("count", -1))
        }
    }

    // ---- Watch history ----

    fun watched(): List<Video> = history.items.toList()

    fun addWatched(v: Video) = history.addFirst(v)

    fun clearHistory() {
        history.clear()
        prefs.edit().remove("positions").remove("searches").apply()
        progress.clear()
    }

    // ---- Resume positions ----

    fun savePosition(url: String, posMs: Long, durMs: Long) {
        if (durMs <= 0) return
        val all = JSONObject(prefs.getString("positions", "{}")!!)
        all.put(url, JSONObject().put("p", posMs).put("d", durMs))
        while (all.length() > 300) all.remove(all.keys().next())
        prefs.edit().putString("positions", all.toString()).apply()
        progress[url] = (posMs.toFloat() / durMs).coerceIn(0f, 1f)
    }

    fun resumePosition(url: String): Long {
        val o = JSONObject(prefs.getString("positions", "{}")!!).optJSONObject(url) ?: return 0
        val p = o.optLong("p")
        val d = o.optLong("d")
        return if (p > 10_000 && p < d - 30_000) p else 0
    }

    // ---- Subscriptions ----

    fun isSubscribed(url: String?) = url != null && subscriptions.any { it.url == url }

    fun toggleSubscription(c: Channel) {
        if (isSubscribed(c.url)) subscriptions.removeAll { it.url == c.url } else subscriptions.add(0, c.copy(subscribers = -1))
        val arr = JSONArray()
        subscriptions.forEach {
            arr.put(JSONObject().put("url", it.url).put("name", it.name).put("avatar", it.avatar ?: ""))
        }
        prefs.edit().putString("subs", arr.toString()).apply()
    }

    // ---- Saved playlists ----

    fun isSaved(p: Playlist) = savedPlaylists.any { it.url == p.url }

    fun togglePlaylist(p: Playlist) {
        if (isSaved(p)) savedPlaylists.removeAll { it.url == p.url } else savedPlaylists.add(0, p)
        val arr = JSONArray()
        savedPlaylists.forEach {
            arr.put(JSONObject().put("url", it.url).put("title", it.title).put("channel", it.channel).put("thumb", it.thumbnail ?: "").put("count", it.count))
        }
        prefs.edit().putString("playlists", arr.toString()).apply()
    }

    // ---- Searches ----

    fun recentSearches(): List<String> =
        prefs.getString("searches", "")!!.split('\n').filter { it.isNotBlank() }

    fun addSearch(q: String) {
        val list = (listOf(q) + recentSearches().filterNot { it.equals(q, true) }).take(10)
        prefs.edit().putString("searches", list.joinToString("\n")).apply()
    }

    // ---- Settings ----

    var preferredQuality: Int
        get() = prefs.getInt("quality", 1080)
        set(v) = prefs.edit().putInt("quality", v).apply()

    var sponsorBlock: Boolean
        get() = prefs.getBoolean("sponsorblock", true)
        set(v) = prefs.edit().putBoolean("sponsorblock", v).apply()

    var autoplay: Boolean
        get() = prefs.getBoolean("autoplay", true)
        set(v) = prefs.edit().putBoolean("autoplay", v).apply()

    var captions: Boolean
        get() = prefs.getBoolean("captions", false)
        set(v) = prefs.edit().putBoolean("captions", v).apply()
}
