package com.aditya.adfreetube.phone.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aditya.adfreetube.data.CONTINUE_WATCHING
import com.aditya.adfreetube.data.EXPLORE_CATEGORIES
import com.aditya.adfreetube.data.RECOMMENDED
import com.aditya.adfreetube.data.Video
import com.aditya.adfreetube.data.VideoRow
import com.aditya.adfreetube.data.YouTube
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/** Kept while the app runs, so going back to Home is instant. */
class HomeModel(val scope: CoroutineScope) {
    var rows by mutableStateOf<Load<List<VideoRow>>>(Load.Loading)
    var chip by mutableStateOf("All")
    val chipContent = mutableStateMapOf<String, Load<PagedList<Video>>>()
    val list = LazyListState()
    private var job: Job? = null

    fun refresh() {
        rows = Load.Loading
        chipContent.clear()
        job?.cancel()
        job = scope.launch {
            runCatching { YouTube.homeRows().collect { rows = Load.Ready(it) } }
                .onFailure { rows = Load.Failed(it.message ?: it.toString()) }
            if (rows is Load.Loading) rows = Load.Failed("No videos could be loaded. Check your internet connection.")
        }
    }

    fun select(c: String) {
        chip = c
        if (c == "All" || chipContent[c] is Load.Ready) return
        chipContent[c] = Load.Loading
        scope.launch {
            chipContent[c] = runCatching { YouTube.explore(c) }
                .fold({ Load.Ready(PagedList(it) { v -> v.url }) }, { Load.Failed(it.message ?: it.toString()) })
        }
    }
}

@Composable
fun HomeScreen(model: HomeModel, contentPadding: PaddingValues) {
    val nav = LocalNav.current
    LazyColumn(state = model.list, modifier = Modifier.fillMaxSize(), contentPadding = contentPadding) {
        item("chips") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(listOf("All") + EXPLORE_CATEGORIES) { c ->
                    FilterChip(
                        selected = c == model.chip,
                        onClick = { model.select(c) },
                        label = { Text(c) },
                        colors = FilterChipDefaults.filterChipColors(
                            containerColor = MaterialTheme.colorScheme.surfaceVariant,
                            selectedContainerColor = MaterialTheme.colorScheme.onBackground,
                            selectedLabelColor = MaterialTheme.colorScheme.background,
                        ),
                        border = null,
                    )
                }
            }
        }
        if (model.chip == "All") {
            when (val r = model.rows) {
                Load.Loading -> item("loading") { LoadingBox() }
                is Load.Failed -> item("failed") { LoadingBox("Couldn't load videos: ${r.message}") }
                is Load.Ready -> r.value.forEach { row ->
                    when {
                        row.title == CONTINUE_WATCHING -> item("row:" + row.title) { VideoShelf(row.title, row.videos) { nav.openVideo(it) } }
                        row.shorts -> item("row:" + row.title) { ShortsShelf(row.videos) }
                        row.title == RECOMMENDED -> items(row.videos, key = { "rec:" + it.url }) { v -> VideoFeedItem(v) { nav.openVideo(v) } }
                        else -> {
                            item("hdr:" + row.title) { SectionHeader(row.title, Modifier.padding(top = 6.dp)) }
                            items(row.videos.take(4), key = { row.title + it.url }) { v -> VideoFeedItem(v) { nav.openVideo(v, row.videos) } }
                        }
                    }
                }
            }
        } else {
            when (val c = model.chipContent[model.chip] ?: Load.Loading) {
                Load.Loading -> item("loading") { LoadingBox() }
                is Load.Failed -> item("failed") { LoadingBox("Couldn't load: ${c.message}") }
                is Load.Ready -> {
                    items(c.value.items, key = { "c:" + it.url }) { v -> VideoFeedItem(v) { nav.openVideo(v, c.value.items) } }
                    item("more") {
                        LaunchedEffect(c.value.items.size) { c.value.loadMore(model.scope) }
                        if (c.value.loading) LoadingBox(height = 80.dp)
                    }
                }
            }
        }
    }
}
