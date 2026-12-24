package com.aditya.adfreetube.data

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

/** One scrolling session. Keep only a continuation per channel, not all its previous pages. */
class ShortsPager(
    initial: List<Video>, channels: List<String>, first: suspend (String) -> Paged<Any>?,
) {
    private fun key(v: Video) = Takeout.videoId(v.url) ?: v.url
    private val seen = initial.mapTo(hashSetOf(), ::key)
    private val sources = ArrayDeque<suspend () -> Paged<Any>?>().apply {
        channels.distinct().forEach { url -> addLast { first(url) } }
    }

    /** Called serially. Skip empty or duplicate pages rather than presenting a false end. */
    suspend fun next(): List<Video> {
        val deferredRetries = mutableListOf<suspend () -> Paged<Any>?>()
        try {
            while (sources.isNotEmpty()) {
                val batch = List(minOf(3, sources.size)) { sources.removeFirst() }
                val pages = try {
                    coroutineScope {
                        batch.map { load -> async {
                            try { Result.success(load()) }
                            catch (e: CancellationException) { throw e }
                            catch (e: Exception) { Result.failure(e) }
                        } }.awaitAll()
                    }
                } catch (e: CancellationException) {
                    batch.asReversed().forEach { sources.addFirst(it) }
                    throw e
                }
                val rows = pages.mapIndexedNotNull { i, result ->
                    if (result.isFailure) deferredRetries += batch[i]
                    val page = result.getOrNull() ?: return@mapIndexedNotNull null
                    page.more?.let { sources.addLast(it) }
                    page.items.filterIsInstance<Video>().filter { seen.add(key(it)) }
                }
                // Don't walk a large subscription list if the TV has lost its connection.
                if (pages.all { it.isFailure }) return emptyList()
                val mixed = buildList {
                    for (i in 0 until (rows.maxOfOrNull { it.size } ?: 0)) {
                        rows.forEach { row -> row.getOrNull(i)?.let { add(it.copy(isShort = true)) } }
                    }
                }
                if (mixed.isNotEmpty()) return mixed
            }
            return emptyList()
        } finally {
            sources.addAll(deferredRetries)
        }
    }
}
