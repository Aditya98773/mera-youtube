package com.aditya.adfreetube.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.aditya.adfreetube.data.Video
import com.aditya.adfreetube.data.YouTube
import com.aditya.adfreetube.data.FeedSettings
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** Shared by the Shorts grid and its player so Back retains the expanded list. */
class ShortsFeed(initial: List<Video> = emptyList()) {
    val items = mutableStateListOf<Video>().apply { addAll(initial) }
    private val pager by lazy { YouTube.shortsPager(items) }
    var loading by mutableStateOf(false)
        private set
    var unavailable by mutableStateOf(false)
        private set

    fun loadMore(scope: CoroutineScope) {
        if (loading) return
        loading = true
        unavailable = false
        scope.launch {
            try {
                val profile = FeedSettings.snapshot()
                val next = profile.rank(pager.next())
                when {
                    next.isNotEmpty() -> items.addAll(next)
                    items.size > 1 -> {
                        // Only replay after all channels run out. Keep recent neighbours apart.
                        val unique = items.distinctBy { it.url }
                        val recent = items.takeLast(minOf(12, unique.size / 2)).map { it.url }.toSet()
                        val batch = unique.filterNot { it.url in recent }.shuffled().take(24)
                        if (batch.isEmpty()) unavailable = true else items.addAll(batch)
                    }
                    else -> unavailable = true
                }
            } finally {
                loading = false
            }
        }
    }
}
