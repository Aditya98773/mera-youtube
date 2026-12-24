package com.aditya.adfreetube.data

import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Local cache of metadata only. No media URLs, session data or search terms. */
class FeedDisk(root: File, profile: String, options: FeedOptions, resetAt: Long) {
    private val guest = profile == Profiles.guest.prefsName
    private val folder = File(root, "feeds/${profile.filter { it.isLetterOrDigit() || it == '_' }}/${options.region}-${options.language}-$resetAt")
    private fun file(name: String) = File(folder, "${name.filter(Char::isLetter)}.json")
    suspend fun read(name: String) = withContext(Dispatchers.IO) {
        if (guest) return@withContext emptyList<VideoRow>()
        runCatching {
            val arr = JSONArray(file(name).readText())
            List(arr.length()) { i -> arr.getJSONObject(i).let {
                VideoRow(it.getString("name"), videosFromJson(it.getJSONArray("videos")), it.optBoolean("shorts"))
            } }
        }.getOrDefault(emptyList())
    }
    suspend fun write(name: String, rows: List<VideoRow>) = withContext(Dispatchers.IO) {
        if (rows.isEmpty() || guest) return@withContext
        runCatching {
            val arr = JSONArray()
            rows.take(20).forEach { r -> arr.put(JSONObject().put("name", r.title).put("shorts", r.shorts)
                .put("videos", videosToJson(r.videos.take(if (name == "Home") 16 else 80)))) }
            folder.mkdirs()
            val target = file(name)
            val tmp = File.createTempFile("feed", ".tmp", folder)
            try {
                tmp.writeText(arr.toString())
                Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            } finally { tmp.delete() }
        }
        Unit
    }
}

internal class RequestWindow {
    private var start = 0L
    private var count = 0
    private var blockedUntil = 0L
    @Synchronized fun reserve(now: Long): Boolean {
        if (now < blockedUntil) return false
        if (now - start >= 60_000) { start = now; count = 0 }
        return ++count <= 36
    }
    @Synchronized fun rateLimited(now: Long) { blockedUntil = now + 5 * 60_000 }
}

/** A TV profile's shared Home, Explore and subscription requests. */
class TvFeed(root: File, private val options: FeedOptions) {
    val disk = FeedDisk(root, History.currentPrefs, options, FeedSettings.resetAt)
    private class Slot {
        val mutex = Mutex()
        var at = 0L
        var page: Paged<Video>? = null
        var failures = 0
        var retryAt = 0L
    }
    private val slots = ConcurrentHashMap<String, Slot>()
    private val gate = Semaphore(3)
    companion object { private val budget = RequestWindow() }
    private val popular get() = "Popular in ${options.country}"
    private val querySuffix get() = listOf(options.country, options.language.takeUnless { it == "Auto" }).filterNotNull().joinToString(" ")
    private suspend fun request(key: String, minutes: Int, force: Boolean, fetch: suspend () -> Paged<Video>): Paged<Video>? {
        if (slots.size > 40) slots.keys.firstOrNull { it.startsWith("q:") && slots[it]?.mutex?.isLocked == false }?.let { slots.remove(it) }
        val slot = slots.computeIfAbsent(key) { Slot() }
        val started = System.currentTimeMillis()
        return slot.mutex.withLock {
            val now = System.currentTimeMillis()
            if (slot.at >= started || now - slot.at < (if (force) 5_000L else minutes * 60_000L)) return@withLock slot.page
            if (now < slot.retryAt) return@withLock null
            gate.withPermit {
                if (!budget.reserve(System.currentTimeMillis())) return@withPermit null
                try {
                    val page = fetch()
                    currentCoroutineContext().ensureActive()
                    check(page.items.isNotEmpty())
                    slot.page = page
                    slot.at = System.currentTimeMillis()
                    slot.failures = 0
                    page
                } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    if (e is org.schabi.newpipe.extractor.exceptions.ReCaptchaException) budget.rateLimited(now)
                    slot.retryAt = System.currentTimeMillis() + (5000L shl slot.failures.coerceAtMost(6))
                    slot.failures++
                    null
                }
            }
        }
    }

    private suspend fun source(category: String, force: Boolean): Paged<Video>? {
        val subs = category == "Subscriptions"
        val key = if (subs) "subs:${History.subscriptions.map { it.url }.hashCode()}" else category
        return request(key, if (subs) options.subscriptions else options.explore, force) {
            when (category) {
                "Subscriptions" -> subscriptionPage(History.subscriptions.toList())
                "Shorts" -> Paged(YouTube.shortsFeed(refresh = true), null)
                else -> {
                    val topic = when (category) {
                        "Popular" -> "popular videos this week"
                        "Live" -> "live now"
                        "Music" -> "new music songs"
                        else -> category
                    }
                    YouTube.search("$topic $querySuffix")
                }
            }
        }
    }

    // Large subscription imports must not turn one Home refresh into hundreds of RSS fetches.
    private suspend fun subscriptionPage(channels: List<Channel>): Paged<Video> {
        val batch = channels.take(25)
        val videos = YouTube.uploads(batch)
        return Paged(videos, if (channels.size > batch.size) ({ subscriptionPage(channels.drop(batch.size)) }) else null)
    }

    private fun rankedPage(category: String, page: Paged<Video>, profile: FeedProfile): Paged<Video> {
        val items = when (category) {
            "Subscriptions" -> page.items.distinctBy { it.feedId }
            "Live" -> profile.rank(page.items.filter { it.isLive }, false)
            else -> profile.rank(page.items, false)
        }
        return Paged(items, page.more?.let { more -> suspend {
            check(budget.reserve(System.currentTimeMillis()))
            rankedPage(category, gate.withPermit { more() }, profile)
        } })
    }

    suspend fun section(category: String, force: Boolean): Paged<Video>? = withContext(Work) {
        val page = source(category, force) ?: return@withContext null
        val result = rankedPage(category, page, FeedSettings.snapshot())
        if (result.items.isNotEmpty()) disk.write(category, listOf(VideoRow(category, result.items)))
        result
    }

    data class Home(val rows: List<VideoRow>, val pages: Map<String, Paged<Video>>)

    suspend fun home(force: Boolean): Home? = withContext(Work) {
        val profile = FeedSettings.snapshot()
        val history = History.watched().filterNot { it.isShort }
        val topics = (options.topics + listOf("Popular", "Technology", "Music", "Gaming", "News", "Entertainment", "Live", "Shorts"))
            .sortedByDescending { profile.affinity(it) }
        val jobs = topics.associateWith { topic -> async { source(topic, force) } }
        val uploads = async { if (profile.subscriptions.isEmpty()) null else source("Subscriptions", force) }
        val interests = (profile.searches.take(2) + profile.history.filter { profile.allowed(it) }.map { it.channel }.distinct().take(2))
            .filter { it.isNotBlank() }.distinct().map { q -> async {
                request("q:$q", options.home, force) { YouTube.search(q) }?.items.orEmpty()
            } }
        val pages = jobs.mapNotNull { (topic, result) -> result.await()?.let { topic to rankedPage(topic, it, profile) } }.toMap()
        val subscribed = uploads.await()?.items.orEmpty().filter(profile::allowed)
        val extras = interests.awaitAll().flatten()
        if (pages.values.all { it.items.isEmpty() } && subscribed.isEmpty() && extras.isEmpty()) return@withContext null
        val candidates = (extras + subscribed.take(50) + pages.filterKeys { it != "Shorts" }.values.flatMap { it.items })
            .filterNot { it.isShort }.distinctBy { it.feedId }
        val ranked = profile.rank(candidates.filter(profile::unseen))
        val rows = mutableListOf<VideoRow>()
        val used = history.mapTo(hashSetOf()) { it.feedId }
        fun add(title: String, videos: List<Video>, count: Int = 12, shorts: Boolean = false) {
            val fresh = videos.asSequence().filter { profile.allowed(it) && used.add(it.feedId) }.take(count).toList()
            if (fresh.isNotEmpty()) rows += VideoRow(title, fresh, shorts)
        }
        add(RECOMMENDED, ranked.filterNot { it.isLive }, 14)
        val unfinished = history.filter { (profile.progress[it.url] ?: 0f) in .01f..0.95f }
        if (unfinished.isNotEmpty()) rows += VideoRow(CONTINUE_WATCHING, unfinished.take(30))
        add("From your subscriptions", subscribed, 20)
        add("Recently uploaded", ranked.filter(profile::recent).sortedByDescending { it.uploadedAt }, 8)
        add("New to you", ranked.filter(profile::newCreator), 8)
        val next = linkedMapOf<String, Paged<Video>>()
        for ((topic, page) in pages) {
            val title = when (topic) { "Popular" -> popular; "Live" -> "Live now"; else -> topic }
            add(title, page.items, 16, topic == "Shorts")
            if (page.more != null) next[title] = page
        }
        if (history.isNotEmpty()) rows += VideoRow("Recently watched", history.filterNot { it in unfinished }.take(30))
        if (History.watchLater.items.isNotEmpty()) rows += VideoRow("Watch later", History.watchLater.items.toList())
        val result = distinctRows(rows)
        if (result.isEmpty()) return@withContext null
        Home(result, next)
    }
}
