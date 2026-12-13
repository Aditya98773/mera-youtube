package com.aditya.adfreetube.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.unit.dp
import com.aditya.adfreetube.data.HOME_CHIPS
import com.aditya.adfreetube.data.Video
import com.aditya.adfreetube.data.VideoRow
import com.aditya.adfreetube.data.YouTube
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
    data class Failed(val message: String) : Load<Nothing>
}

/** App-wide navigation actions. */
class Nav(
    val play: (video: Video, queue: List<Video>) -> Unit,
    val shorts: (list: List<Video>, index: Int) -> Unit,
    val channel: (url: String) -> Unit,
    val playlist: (url: String) -> Unit,
) {
    /** Opens a video from a list: Shorts open the vertical Shorts player, everything else the normal player. */
    fun open(video: Video, context: List<Video> = emptyList()) {
        if (video.isShort) {
            val list = context.filter { it.isShort }.ifEmpty { listOf(video) }
            shorts(list, list.indexOfFirst { it.url == video.url }.coerceAtLeast(0))
        } else {
            play(video, emptyList())
        }
    }
}

val LocalNav = staticCompositionLocalOf<Nav> { error("Nav not provided") }

/** Survives navigating into the player and back. */
class HomeModel(val scope: CoroutineScope) {
    var chip by mutableStateOf(HOME_CHIPS.first())
    var rows by mutableStateOf<Load<List<VideoRow>>>(Load.Loading)
    val chipContent = mutableStateMapOf<String, Load<PagedList<Video>>>()

    /** Video that should take focus the next time it's shown (one-shot). */
    var pendingFocus by mutableStateOf<String?>(null)
    /** Pre-composes the next shelf and its first cards while idle, so moving down doesn't stutter. */
    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    val list = LazyListState(prefetchStrategy = androidx.compose.foundation.lazy.LazyListPrefetchStrategy(nestedPrefetchItemCount = 5))
    private var job: Job? = null

    fun refresh() {
        rows = Load.Loading
        chipContent.clear()
        job?.cancel()
        job = scope.launch {
            var first = true
            runCatching {
                YouTube.homeRows().collect { list ->
                    rows = Load.Ready(list)
                    if (first && chip == HOME_CHIPS.first()) pendingFocus = list.first().videos.first().url
                    first = false
                }
            }.onFailure { rows = Load.Failed(it.message ?: it.toString()) }
            if (rows is Load.Loading) rows = Load.Failed("No videos could be loaded. Check your internet connection.")
        }
    }

    fun select(name: String) {
        chip = name
        if (name == HOME_CHIPS.first() || chipContent[name] is Load.Ready) return
        chipContent[name] = Load.Loading
        scope.launch {
            chipContent[name] = runCatching { YouTube.chip(name) }
                .fold({ Load.Ready(PagedList(it) { v -> v.url }) }, { Load.Failed(it.message ?: it.toString()) })
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun HomeScreen(model: HomeModel) {
    val nav = LocalNav.current
    val consumed = { model.pendingFocus = null }

    LazyColumn(
        state = model.list,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 20.dp, bottom = 300.dp),
        verticalArrangement = Arrangement.spacedBy(26.dp),
    ) {
        item("chips") {
            HorizontalPivot {
                LazyRow(
                    
                    contentPadding = PaddingValues(start = ContentStart, end = 32.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(HOME_CHIPS) { c -> Pill(c, selected = c == model.chip, onClick = { model.select(c) }) }
                }
            }
        }

        if (model.chip == HOME_CHIPS.first()) {
            when (val r = model.rows) {
                Load.Loading -> item("loading") { LoadingBox() }
                is Load.Failed -> item("failed") { LoadingBox("Couldn't load videos: ${r.message}") }
                is Load.Ready -> {
                    val targetRow = r.value.indexOfFirst { row -> row.videos.any { it.url == model.pendingFocus } }
                    r.value.forEachIndexed { i, row ->
                        item("row:${row.title}") {
                            Shelf(
                                row.title, row.videos,
                                onOpen = { model.pendingFocus = it.url; nav.open(it, row.videos) },
                                shorts = row.shorts,
                                focusUrl = if (i == targetRow) model.pendingFocus else null,
                                onFocusConsumed = consumed,
                            )
                        }
                    }
                }
            }
        } else {
            when (val c = model.chipContent[model.chip] ?: Load.Loading) {
                Load.Loading -> item("loading") { LoadingBox() }
                is Load.Failed -> item("failed") { LoadingBox("Couldn't load: ${c.message}") }
                is Load.Ready -> videoGrid(
                    c.value.items,
                    onOpen = { model.pendingFocus = it.url; nav.open(it, c.value.items) },
                    focusUrl = model.pendingFocus,
                    onFocusConsumed = consumed,
                    onNearEnd = { c.value.loadMore(model.scope) },
                    loadingMore = c.value.loading,
                    keyPrefix = "chip-${model.chip}-",
                )
            }
        }
    }
}
