package com.aditya.adfreetube.data

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.setValue
import org.json.JSONArray
import org.json.JSONObject

/** A persisted, Compose-observable list of videos (history, watch later, liked). */
class VideoList(val key: String, private val max: Int = 500) {
    val items = mutableStateListOf<Video>()

    /** When each item was added (for syncing between phone and TV). */
    private val addedAt = HashMap<String, Long>()

    fun load(prefs: SharedPreferences) {
        items.clear()
        addedAt.clear()
        val arr = JSONArray(prefs.getString(key, "[]"))
        items += videosFromJson(arr)
        items.forEachIndexed { i, v -> addedAt[v.url] = arr.getJSONObject(i).optLong("at", 1_000_000L - i) }
    }

    operator fun contains(url: String) = items.any { it.url == url }

    fun since(time: Long) = items.filter { (addedAt[it.url] ?: 0L) >= time }

    fun addFirst(v: Video) {
        items.removeAll { it.url == v.url }
        items.add(0, v)
        addedAt[v.url] = System.currentTimeMillis()
        while (items.size > max) addedAt.remove(items.removeAt(items.lastIndex).url)
        Tombstones.clear(History.prefs, key, v.url)
        save()
    }

    fun remove(url: String) {
        items.removeAll { it.url == url }
        addedAt.remove(url)
        Tombstones.add(History.prefs, key, url)
        save()
    }

    fun toggle(v: Video) = if (v.url in this) remove(v.url) else addFirst(v)

    fun clear() {
        items.forEach { Tombstones.add(History.prefs, key, it.url) }
        items.clear()
        addedAt.clear()
        save()
    }

    private fun save() {
        History.prefs.edit().putString(key, videosToJson(items) { addedAt[it.url] ?: 0L }.toString()).apply()
    }
}

/** Remembers what was removed (key -> url -> time), so a sync doesn't bring deleted things back. */
internal object Tombstones {
    private const val PREF = "tombstones"

    fun all(prefs: SharedPreferences): JSONObject = JSONObject(prefs.getString(PREF, "{}")!!)

    fun add(prefs: SharedPreferences, key: String, id: String) = edit(prefs) { o ->
        (o.optJSONObject(key) ?: JSONObject().also { o.put(key, it) }).put(id, System.currentTimeMillis())
    }

    fun clear(prefs: SharedPreferences, key: String, id: String) = edit(prefs) { o -> o.optJSONObject(key)?.remove(id) }

    fun edit(prefs: SharedPreferences, change: (JSONObject) -> Unit) {
        val o = all(prefs)
        change(o)
        // Keep only the last 90 days of removals
        val cutoff = System.currentTimeMillis() - 90L * 86_400_000
        o.keys().forEach { k -> o.optJSONObject(k)?.let { m -> m.keys().asSequence().toList().forEach { if (m.optLong(it) < cutoff) m.remove(it) } } }
        prefs.edit().putString(PREF, o.toString()).apply()
    }
}

internal fun videosFromJson(arr: JSONArray): List<Video> = (0 until arr.length()).map { i ->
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
        views = o.optLong("views", -1),
        uploadedAt = o.optLong("uploadedAt", 0).takeIf { it > 0 },
        uploaded = o.optLong("uploadedAt", 0).takeIf { it > 0 }?.let(::timeAgo)
            ?: o.optString("uploaded").ifBlank { null },
        isLive = o.optBoolean("live"),
    )
}

internal fun videosToJson(list: List<Video>, at: (Video) -> Long = { 0L }): JSONArray {
    val arr = JSONArray()
    list.forEach {
        arr.put(
            JSONObject()
                .put("at", at(it))
                .put("url", it.url)
                .put("title", it.title)
                .put("channel", it.channel)
                .put("thumb", it.thumbnail ?: "")
                .put("dur", it.durationSec)
                .put("channelUrl", it.channelUrl ?: "")
                .put("avatar", it.avatar ?: "")
                .put("short", it.isShort)
                .put("views", it.views).put("uploadedAt", it.uploadedAt ?: 0)
                .put("uploaded", it.uploaded.orEmpty()).put("live", it.isLive)
        )
    }
    return arr
}

/** A playlist the user made on the TV. */
data class MyPlaylist(val id: String, val name: String, val videos: List<Video>, val modifiedAt: Long = System.currentTimeMillis())

/**
 * Local-only library of the *current profile*: history, resume positions, watch later, likes,
 * subscriptions, playlists, settings. Each profile has its own SharedPreferences file;
 * [switchTo] reloads everything for another profile.
 */
object History {
    internal lateinit var prefs: SharedPreferences

    val history = VideoList("watched", 300)
    val watchLater = VideoList("watch_later")
    val liked = VideoList("liked")
    val queue = VideoList("play_queue", 200)
    val guest get() = currentPrefsName == Profiles.guest.prefsName
    var pauseWatch: Boolean
        get() = guest || prefs.getBoolean("pause_watch", false)
        set(value) = prefs.edit().putBoolean("pause_watch", value).apply()
    var pauseSearch: Boolean
        get() = guest || prefs.getBoolean("pause_search", false)
        set(value) = prefs.edit().putBoolean("pause_search", value).apply()
    var resume: Boolean
        get() = prefs.getBoolean("resume", true)
        set(value) = prefs.edit().putBoolean("resume", value).apply()
    var seekSeconds: Int
        get() = prefs.getInt("seek_seconds", 10)
        set(value) = prefs.edit().putInt("seek_seconds", value).apply()
    var defaultSpeed: Float
        get() = prefs.getFloat("speed", 1f)
        set(value) = prefs.edit().putFloat("speed", value).apply()
    var audioLanguage: String
        get() = prefs.getString("audio_language", "Original")!!
        set(value) = prefs.edit().putString("audio_language", value).apply()
    var codec: String
        get() = prefs.getString("codec", "Auto")!!
        set(value) = prefs.edit().putString("codec", value).apply()

    fun enqueue(v: Video, next: Boolean = false) {
        val remaining = queue.items.filterNot { it.feedId == v.feedId }
        setQueue(if (next) listOf(v) + remaining else remaining + v)
    }

    fun setQueue(videos: List<Video>) {
        val snapshot = videos.distinctBy { it.feedId }.take(200)
        queue.items.clear()
        queue.items.addAll(snapshot)
        prefs.edit().putString("play_queue", videosToJson(snapshot).toString()).apply()
    }

    /** url -> watched fraction 0..1, observable by Compose for the red progress bars. */
    val progress = mutableStateMapOf<String, Float>()
    val subscriptions = mutableStateListOf<Channel>()
    val savedPlaylists = mutableStateListOf<Playlist>()
    val myPlaylists = mutableStateListOf<MyPlaylist>()

    /** Bumped on every profile switch so screens can reload. */
    var generation by androidx.compose.runtime.mutableIntStateOf(0)
        private set

    fun init(context: Context) = switchTo(context, Profiles.current.prefsName)

    private var currentPrefsName = "history"

    /** Re-reads the current profile (after a sync changed its stored data). */
    fun reload(context: Context) = switchTo(context, currentPrefsName)

    fun prefsFor(context: Context, prefsName: String): SharedPreferences =
        context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    val currentPrefs get() = currentPrefsName

    fun switchTo(context: Context, prefsName: String) {
        currentPrefsName = prefsName
        prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)
        progress.clear()
        subscriptions.clear()
        savedPlaylists.clear()
        myPlaylists.clear()
        history.load(prefs)
        watchLater.load(prefs)
        liked.load(prefs)
        queue.load(prefs)
        val pos = JSONObject(prefs.getString("positions", "{}")!!)
        pos.keys().forEach { k ->
            val o = pos.getJSONObject(k)
            val dur = o.optLong("d")
            if (dur > 0) progress[k] = (o.optLong("p").toFloat() / dur).coerceIn(0f, 1f)
        }
        subAddedAt.clear()
        val subs = JSONArray(prefs.getString("subs", "[]"))
        subscriptions += (0 until subs.length()).map {
            val o = subs.getJSONObject(it)
            subAddedAt[o.getString("url")] = o.optLong("at", 1_000_000L - it)
            Channel(o.getString("url"), o.getString("name"), o.optString("avatar").ifEmpty { null })
        }
        val pls = JSONArray(prefs.getString("playlists", "[]"))
        savedAt.clear()
        savedPlaylists += (0 until pls.length()).map {
            val o = pls.getJSONObject(it)
            savedAt[o.getString("url")] = o.optLong("at", 1_000_000L - it)
            Playlist(o.getString("url"), o.getString("title"), o.optString("channel"), o.optString("thumb").ifEmpty { null }, o.optLong("count", -1))
        }
        val mine = JSONArray(prefs.getString("my_playlists", "[]"))
        myPlaylists += (0 until mine.length()).map {
            val o = mine.getJSONObject(it)
            MyPlaylist(o.getString("id"), o.getString("name"), videosFromJson(o.optJSONArray("videos") ?: JSONArray()), o.optLong("at", 0))
        }
        generation++
        if (com.aditya.adfreetube.AppInfo.isTv) FeedSettings.load(prefs)
    }

    // ---- Watch history ----

    fun watched(): List<Video> = history.items.toList()

    fun addWatched(v: Video) { if (!pauseWatch) history.addFirst(v) }

    fun clearHistory() {
        history.clear()
        prefs.edit().remove("positions").apply()
        progress.clear()
        if (com.aditya.adfreetube.AppInfo.isTv) FeedSettings.reset()
        else prefs.edit().remove("searches").apply()
    }

    fun removeWatched(url: String) {
        history.remove(url)
        progress.remove(url)
        val positions = JSONObject(prefs.getString("positions", "{}")!!)
        positions.remove(url)
        prefs.edit().putString("positions", positions.toString()).apply()
    }

    // ---- Resume positions ----

    fun savePosition(url: String, posMs: Long, durMs: Long) {
        if (durMs <= 0 || pauseWatch) return
        val all = JSONObject(prefs.getString("positions", "{}")!!)
        all.put(url, JSONObject().put("p", posMs).put("d", durMs).put("u", System.currentTimeMillis()))
        while (all.length() > 300) all.remove(all.keys().next())
        prefs.edit().putString("positions", all.toString()).apply()
        progress[url] = (posMs.toFloat() / durMs).coerceIn(0f, 1f)
    }

    fun resumePosition(url: String): Long {
        if (!resume || pauseWatch) return 0
        val o = JSONObject(prefs.getString("positions", "{}")!!).optJSONObject(url) ?: return 0
        val p = o.optLong("p")
        val d = o.optLong("d")
        return if (p > 10_000 && p < d - 30_000) p else 0
    }

    // ---- Subscriptions ----

    fun isSubscribed(url: String?) = url != null && subscriptions.any { it.url == url }

    fun toggleSubscription(c: Channel) {
        if (isSubscribed(c.url)) {
            subscriptions.removeAll { it.url == c.url }
            Tombstones.add(prefs, "subs", c.url)
        } else {
            subscriptions.add(0, c.copy(subscribers = -1))
            subAddedAt[c.url] = System.currentTimeMillis()
            Tombstones.clear(prefs, "subs", c.url)
        }
        saveSubscriptions()
    }

    /** Adds channels (e.g. from a Google Takeout export). Returns how many were new. */
    fun importSubscriptions(channels: List<Channel>): Int {
        val known = subscriptions.map { it.url }.toHashSet()
        val fresh = channels.distinctBy { it.url }.filter { it.url !in known }
        subscriptions.addAll(fresh)
        val now = System.currentTimeMillis()
        fresh.forEach { subAddedAt[it.url] = now; Tombstones.clear(prefs, "subs", it.url) }
        saveSubscriptions()
        Recommender.invalidate()
        YouTube.fillMissingAvatars()
        return fresh.size
    }

    /** Fills in an avatar we learned later (imported channels arrive without one). */
    fun updateChannelAvatar(url: String, avatar: String) {
        val i = subscriptions.indexOfFirst { it.url == url }
        if (i >= 0 && subscriptions[i].avatar == null) {
            subscriptions[i] = subscriptions[i].copy(avatar = avatar)
            saveSubscriptions()
        }
    }

    private val subAddedAt = HashMap<String, Long>()

    private fun saveSubscriptions() {
        val arr = JSONArray()
        subscriptions.forEach {
            arr.put(JSONObject().put("url", it.url).put("name", it.name).put("avatar", it.avatar ?: "").put("at", subAddedAt[it.url] ?: 0L))
        }
        prefs.edit().putString("subs", arr.toString()).apply()
    }

    // ---- Saved playlists ----

    fun isSaved(p: Playlist) = savedPlaylists.any { it.url == p.url }

    private val savedAt = HashMap<String, Long>()

    fun togglePlaylist(p: Playlist) {
        if (isSaved(p)) {
            savedPlaylists.removeAll { it.url == p.url }
            Tombstones.add(prefs, "playlists", p.url)
        } else {
            savedPlaylists.add(0, p)
            savedAt[p.url] = System.currentTimeMillis()
            Tombstones.clear(prefs, "playlists", p.url)
        }
        val arr = JSONArray()
        savedPlaylists.forEach {
            arr.put(JSONObject().put("url", it.url).put("title", it.title).put("channel", it.channel).put("thumb", it.thumbnail ?: "").put("count", it.count).put("at", savedAt[it.url] ?: 0L))
        }
        prefs.edit().putString("playlists", arr.toString()).apply()
    }

    // ---- My playlists ----

    fun createPlaylist(name: String, first: Video? = null): MyPlaylist {
        val p = MyPlaylist(System.currentTimeMillis().toString(36), name.trim().ifEmpty { "My playlist" }, listOfNotNull(first))
        myPlaylists.add(0, p)
        saveMyPlaylists()
        return p
    }

    fun addToPlaylist(id: String, v: Video) = updatePlaylist(id) { list -> listOf(v) + list.filterNot { it.url == v.url } }

    fun removeFromPlaylist(id: String, url: String) = updatePlaylist(id) { list -> list.filterNot { it.url == url } }

    fun deletePlaylist(id: String) {
        prefs.edit().remove("description_$id").apply()
        myPlaylists.removeAll { it.id == id }
        Tombstones.add(prefs, "my_playlists", id)
        saveMyPlaylists()
    }

    private fun updatePlaylist(id: String, change: (List<Video>) -> List<Video>) {
        val i = myPlaylists.indexOfFirst { it.id == id }
        if (i < 0) return
        myPlaylists[i] = myPlaylists[i].copy(videos = change(myPlaylists[i].videos), modifiedAt = System.currentTimeMillis())
        saveMyPlaylists()
    }

    fun renamePlaylist(id: String, name: String) {
        val index = myPlaylists.indexOfFirst { it.id == id }
        if (index < 0 || name.isBlank()) return
        myPlaylists[index] = myPlaylists[index].copy(name = name.trim().take(80), modifiedAt = System.currentTimeMillis())
        saveMyPlaylists()
    }

    fun playlistDescription(id: String) = prefs.getString("description_$id", "").orEmpty()
    fun describePlaylist(id: String, text: String) = prefs.edit().putString("description_$id", text).apply()
    fun moveVideo(id: String, from: Int, to: Int) = updatePlaylist(id) { list ->
        list.toMutableList().apply { if (from in indices && to in indices) add(to, removeAt(from)) }
    }

    private fun saveMyPlaylists() {
        val arr = JSONArray()
        myPlaylists.forEach { arr.put(JSONObject().put("id", it.id).put("name", it.name).put("at", it.modifiedAt).put("videos", videosToJson(it.videos))) }
        prefs.edit().putString("my_playlists", arr.toString()).apply()
    }

    // ---- Searches ----

    fun recentSearches(): List<String> =
        prefs.getString("searches", "")!!.split('\n').filter { it.isNotBlank() }

    fun addSearch(q: String) {
        if (pauseSearch) return
        if (com.aditya.adfreetube.AppInfo.isTv) FeedSettings.search(q)
        val list = (listOf(q) + recentSearches().filterNot { it.equals(q, true) }).take(10)
        prefs.edit().putString("searches", list.joinToString("\n")).apply()
    }

    fun clearSearch(q: String? = null) {
        prefs.edit().putString("searches", recentSearches().filter { q != null && it != q }.joinToString("\n")).apply()
        if (com.aditya.adfreetube.AppInfo.isTv) FeedSettings.forgetSearch(q)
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
