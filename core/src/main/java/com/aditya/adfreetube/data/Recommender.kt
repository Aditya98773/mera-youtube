package com.aditya.adfreetube.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext

/**
 * "Recommended for you" without a Google account, built from the current profile only:
 *  - videos related to what you watched and liked recently (videos related to several of them rank higher),
 *  - new uploads from your subscriptions,
 *  - a boost for channels you watch a lot or subscribe to,
 *  - nothing you've already watched, and at most two in a row from the same channel.
 * Falls back to trending in India for a brand-new profile.
 */
object Recommender {
    private var cache: Triple<Int, Long, List<Video>>? = null

    suspend fun recommended(): List<Video> = withContext(Work) {
        val gen = History.generation
        // Kept for 3 hours: fewer requests means YouTube is less likely to show its bot check.
        cache?.let { (g, at, list) -> if (g == gen && System.currentTimeMillis() - at < 3 * 60 * 60_000) return@withContext list }

        val history = History.watched().filterNot { it.isShort }
        val watchedUrls = History.watched().map { it.url }.toHashSet()
        // While YouTube's bot check is up, video pages fail, so skip them and rely on subscriptions and searches.
        val seeds = if (YouTube.botCheckActive) emptyList() else (history.distinctBy { it.channel }.take(3) + History.liked.items.filterNot { it.isShort }.take(1))
            .distinctBy { it.url }

        val subscribed = History.subscriptions.map { it.url }.toHashSet()
        val channelWatches = history.groupingBy { it.channelUrl ?: it.channel }.eachCount()

        val scores = HashMap<String, Double>()
        val byUrl = HashMap<String, Video>()
        fun add(v: Video, points: Double) {
            if (v.url in watchedUrls || v.isShort || v.isLive && points < 2) return
            byUrl.putIfAbsent(v.url, v)
            scores[v.url] = (scores[v.url] ?: 0.0) + points
        }

        coroutineScope {
            val related = seeds.mapIndexed { i, seed ->
                async {
                    // More recent seeds count a little more.
                    val weight = 3.0 - i * 0.3
                    runCatching { YouTube.stream(seed.url).relatedItems.toVideos() }.getOrDefault(emptyList())
                        .take(20).forEachIndexed { rank, v -> synchronized(scores) { add(v, weight - rank * 0.08) } }
                }
            }
            val subs = if (subscribed.isNotEmpty()) async {
                runCatching { YouTube.subscriptionFeed(limitChannels = 25) }.getOrDefault(emptyList())
                    .take(30).forEach { v ->
                        val ageDays = v.uploadedAt?.let { (System.currentTimeMillis() - it) / 86_400_000.0 } ?: 14.0
                        synchronized(scores) { add(v, (2.5 - ageDays * 0.15).coerceAtLeast(0.3)) }
                    }
            } else null
            related.awaitAll()
            subs?.await()
        }

        // Channel affinity
        for ((url, v) in byUrl) {
            val key = v.channelUrl ?: v.channel
            val watches = (channelWatches[key] ?: 0).coerceAtMost(3)
            var bonus = watches * 0.6
            if (v.channelUrl != null && v.channelUrl in subscribed) bonus += 1.5
            scores[url] = (scores[url] ?: 0.0) + bonus + Math.random() * 0.4
        }

        var ranked = byUrl.values.sortedByDescending { scores[it.url] ?: 0.0 }
        if (ranked.size < 12) {
            // Searches for the channels you watch most, then trending.
            val topChannels = channelWatches.entries.sortedByDescending { it.value }.take(2).mapNotNull { e -> history.firstOrNull { (it.channelUrl ?: it.channel) == e.key }?.channel }
            val extra = (topChannels.map { q -> runCatching { YouTube.search(q).items }.getOrDefault(emptyList()) } +
                listOf(runCatching { YouTube.explore("Trending").items }.getOrDefault(emptyList()))).flatten()
            ranked = ranked + extra.filter { it.url !in watchedUrls && it.url !in byUrl && !it.isShort }.distinctBy { it.url }
        }
        val result = spreadChannels(ranked)
        // Only keep good results for long; a thin list (e.g. during a YouTube block) is retried after 10 minutes.
        if (result.size >= 12) cache = Triple(gen, System.currentTimeMillis(), result)
        else if (result.isNotEmpty()) cache = Triple(gen, System.currentTimeMillis() - 3 * 60 * 60_000 + 10 * 60_000, result)
        result
    }

    /** Avoids more than two videos in a row from the same channel. */
    private fun spreadChannels(list: List<Video>): List<Video> {
        val pending = list.toMutableList()
        val out = ArrayList<Video>(list.size)
        while (pending.isNotEmpty()) {
            val lastTwo = out.takeLast(2).map { it.channel }
            val i = pending.indexOfFirst { !(lastTwo.size == 2 && lastTwo.all { c -> c == it.channel }) }.coerceAtLeast(0)
            out += pending.removeAt(i)
        }
        return out
    }

    fun invalidate() {
        cache = null
    }
}
