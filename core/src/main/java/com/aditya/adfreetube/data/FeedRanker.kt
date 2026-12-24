package com.aditya.adfreetube.data

import kotlin.math.ln

private val videoId = Regex("(?:v=|youtu\\.be/|/shorts/|/live/|/embed/)([A-Za-z0-9_-]{11})")
val Video.feedId get() = videoId.find(url)?.groupValues?.get(1) ?: url
val Video.creator get() = channelUrl?.takeIf(String::isNotBlank) ?: channel.lowercase().trim()
val feedCategories = listOf("Popular", "Technology", "Music", "Gaming", "News", "Entertainment", "Live",
    "Sports", "Movies", "Education", "Science", "Shorts", "Podcasts", "Comedy")
private val punctuation = Regex("[^\\p{L}\\p{N}\\p{M}]+")
private val common = setOf("the", "and", "with", "for", "from", "this", "that", "video", "official", "youtube", "how", "new")
private fun words(text: String) = text.lowercase().split(punctuation).filter { it.length >= 3 && it !in common }.distinct().take(16)

/** Independent local scoring over public results. Missing metadata contributes no points. */
class FeedProfile(
    val options: FeedOptions, val history: List<Video>, liked: List<Video>, val subscriptions: Set<String>,
    val searches: List<String>, val progress: Map<String, Float>, private val hidden: Set<String>,
    private val blocked: Set<String>, private val disliked: Set<String>, private val skips: Map<String, Int>,
    private val now: Long = System.currentTimeMillis(),
) {
    private val seen = history.mapTo(hashSetOf()) { it.feedId }
    private val creators = mutableMapOf<String, Double>()
    private val interests = mutableMapOf<String, Double>()
    private fun learn(text: String, weight: Double) {
        words(text).forEach { interests[it] = (interests[it] ?: 0.0) + weight }
    }
    init {
        history.take(100).forEachIndexed { i, v ->
            val fraction = (progress[v.url] ?: 0f).toDouble()
            val minutes = (v.durationSec.coerceAtLeast(0) * fraction / 60).coerceAtMost(10.0)
            val signal = when {
                !allowed(v) -> -2.0
                (skips[v.feedId] ?: 0) >= 2 -> -1.5
                else -> (.15 + fraction * 1.5 + minutes * .08) / (1 + i * .06)
            }
            creators[v.creator] = (creators[v.creator] ?: 0.0) + signal
            learn(v.title, signal)
        }
        liked.filter(::allowed).take(60).forEach {
            creators[it.creator] = (creators[it.creator] ?: 0.0) + 2
            learn(it.title, 2.0)
        }
        searches.forEachIndexed { i, q -> learn(q, 2.0 / (1 + i)) }
        options.topics.forEach { learn(it, 4.0) }
    }
    fun allowed(v: Video) = v.feedId !in hidden && v.feedId !in disliked && v.creator !in blocked
    fun unseen(v: Video) = v.feedId !in seen
    fun newCreator(v: Video) = v.creator !in creators && v.creator !in subscriptions
    fun affinity(category: String) = (if (category in options.topics) 10.0 else 0.0) +
        (interests[category.lowercase()] ?: 0.0)
    fun recent(v: Video) = v.uploadedAt?.let { now - it in 0..7 * 86_400_000L } == true
    fun score(v: Video, personal: Boolean = true): Double {
        val days = v.uploadedAt?.let { (now - it).coerceAtLeast(0) / 86_400_000.0 }
        val freshness = if (days != null) 4.0 / (1 + days / 7) else 0.0
        val title = v.title.lowercase()
        var points = freshness + ln(1.0 + v.views.coerceAtLeast(0)) * .16
        if (title.contains(options.country.lowercase())) points += .8
        if (options.language != "Auto" && (title.contains(options.language.lowercase()) ||
                options.language == "Hindi" && title.any { it in '\u0900'..'\u097F' })) points += 2
        if (personal) {
            if (v.creator in subscriptions) points += 2
            points += (creators[v.creator] ?: 0.0).coerceIn(-5.0, 4.0)
            points += words(title).sumOf { interests[it] ?: 0.0 }.coerceIn(-6.0, 12.0) * .55
            points -= (skips[v.feedId] ?: 0).coerceAtMost(3) * 2
        }
        return points
    }
    fun rank(input: List<Video>, personal: Boolean = true): List<Video> {
        val ranked = input.filter(::allowed).distinctBy { it.feedId }.mapIndexed { i, v ->
            v to (score(v, personal) + 1.0 / (1 + i * .2))
        }.sortedByDescending { it.second }.map { it.first }
        val counts = mutableMapOf<String, Int>()
        val (mix, rest) = ranked.partition { v ->
            val count = counts.getOrDefault(v.creator, 0) + 1
            counts[v.creator] = count
            count <= 2
        }
        return mix + rest
    }
}

/** Dedupe by video ID even across watch, share and Shorts URL forms. */
fun distinctRows(rows: List<VideoRow>): List<VideoRow> {
    val ids = hashSetOf<String>()
    return rows.mapNotNull { row ->
        val fresh = row.videos.filter { ids.add(it.feedId) }
        if (fresh.isEmpty()) null else row.copy(videos = fresh)
    }
}
