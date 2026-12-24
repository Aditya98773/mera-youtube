package com.aditya.adfreetube.data

import android.content.SharedPreferences
import androidx.compose.runtime.*
import org.json.JSONObject
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization

data class FeedOptions(
    val region: String = "IN", val language: String = "Auto", val topics: Set<String> = emptySet(),
    val home: Int = 15, val explore: Int = 30, val subscriptions: Int = 10,
) {
    val country get() = regions.getValue(region)
    companion object {
        val regions = linkedMapOf("IN" to "India", "US" to "United States", "GB" to "United Kingdom",
            "CA" to "Canada", "AU" to "Australia", "NP" to "Nepal", "AE" to "UAE", "SG" to "Singapore")
    }
}

/** TV-only, per-profile signals. No account, analytics, or sync of recommendation feedback. */
object FeedSettings {
    var options by mutableStateOf(FeedOptions())
        private set
    var revision by mutableIntStateOf(0)
        private set
    var activity by mutableIntStateOf(0)
        private set
    private val prefs get() = History.prefs
    private fun strings(name: String) = prefs.getStringSet(name, emptySet()).orEmpty().toSet()
    private var searches = emptyList<String>()
    private var skips = emptyMap<String, Int>()
    private var meaningful = emptySet<String>()
    var resetAt by mutableLongStateOf(0L)
        private set
    var hidden by mutableStateOf(emptySet<String>())
        private set
    var disliked by mutableStateOf(emptySet<String>())
        private set
    var blocked by mutableStateOf(emptySet<String>())
        private set

    fun load(p: SharedPreferences) {
        resetAt = p.getLong("feedReset", 0)
        searches = p.getString("feedQueries", null)?.lines()?.filter(String::isNotBlank)
            ?: if (resetAt == 0L) History.recentSearches() else emptyList()
        hidden = strings("feedHidden")
        disliked = strings("feedDisliked")
        blocked = strings("feedBlocked")
        val obj = runCatching { JSONObject(p.getString("feedSkips", "{}")!!) }.getOrElse { JSONObject() }
        skips = obj.keys().asSequence().associateWith { obj.optInt(it) }
        meaningful = emptySet()
        options = FeedOptions(p.getString("feedRegion", "IN")?.takeIf { it in FeedOptions.regions } ?: "IN",
            p.getString("feedLanguage", "Auto")!!, strings("feedTopics"), p.getInt("feedHome", 15),
            p.getInt("feedExplore", 30), p.getInt("feedSubs", 10))
        localize()
        revision++
    }

    private fun localize() {
        NewPipe.setPreferredLocalization(Localization("en", options.region))
        NewPipe.setPreferredContentCountry(ContentCountry(options.region))
    }

    fun update(next: FeedOptions) {
        if (next == options) return
        prefs.edit().putString("feedRegion", next.region).putString("feedLanguage", next.language)
            .putStringSet("feedTopics", next.topics).putInt("feedHome", next.home)
            .putInt("feedExplore", next.explore).putInt("feedSubs", next.subscriptions).apply()
        options = next
        localize()
        revision++
    }

    private fun toggle(name: String, old: Set<String>, value: String): Set<String> {
        val next = if (value in old) old - value else old + value
        prefs.edit().putStringSet(name, next).apply()
        revision++
        return next
    }
    fun hide(v: Video) { hidden = toggle("feedHidden", hidden, v.feedId) }
    fun block(v: Video) { blocked = toggle("feedBlocked", blocked, v.creator) }
    fun dislike(v: Video) {
        disliked = toggle("feedDisliked", disliked, v.feedId)
        if (v.feedId in disliked && v.url in History.liked) History.liked.remove(v.url)
    }
    fun like(v: Video) {
        if (v.feedId in disliked) dislike(v)
        History.liked.toggle(v)
        activity++
    }
    fun search(q: String) {
        if (q.isBlank() || q.contains("://")) return
        searches = (listOf(q) + searches).distinct().take(10)
        prefs.edit().putString("feedQueries", searches.joinToString("\n")).apply()
        activity++
    }
    fun viewed(v: Video, seconds: Long, duration: Long) {
        if (History.pauseWatch) return
        if (seconds <= 0 || duration <= 0 || v.isLive) return
        val id = v.feedId
        if (seconds >= 60 || seconds >= duration * .3) {
            if (id !in meaningful) { meaningful = meaningful + id; activity++ }
            if (id !in skips) return
            skips = skips - id
        } else if (seconds < 12 && duration >= 60) {
            skips = (skips + (id to ((skips[id] ?: 0) + 1))).entries.toList().takeLast(300).associate { it.toPair() }
            activity++
        } else return
        prefs.edit().putString("feedSkips", JSONObject(skips).toString()).apply()
    }
    fun forgetSearch(q: String?) {
        searches = searches.filter { q != null && it != q }
        prefs.edit().putString("feedQueries", searches.joinToString("\n")).apply()
        revision++
    }
    fun unblock(key: String) { if (key in blocked) blocked = toggle("feedBlocked", blocked, key) }
    fun reset() {
        prefs.edit().putLong("feedReset", System.currentTimeMillis()).remove("feedQueries").remove("feedHidden")
            .remove("feedBlocked").remove("feedDisliked").remove("feedSkips").apply()
        load(prefs)
        Recommender.invalidate()
    }
    fun snapshot() = FeedProfile(options, History.history.since(resetAt), History.liked.since(resetAt),
        History.subscriptions.map { it.url }.toSet(), searches.filterNot { it.contains("://") },
        History.progress.toMap(), hidden, blocked, disliked, skips)

    fun allowed(v: Video) = v.feedId !in hidden && v.feedId !in disliked && v.creator !in blocked
}
