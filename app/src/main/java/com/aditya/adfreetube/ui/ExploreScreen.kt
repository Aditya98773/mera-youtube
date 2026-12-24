package com.aditya.adfreetube.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.aditya.adfreetube.data.EXPLORE_CATEGORIES
import com.aditya.adfreetube.data.Video
import com.aditya.adfreetube.data.YouTube

/** Results are kept while the app runs, so switching categories back and forth is instant. */
private val exploreState = mutableStateMapOf<String, Load<PagedList<Video>>>()
private var lastCategory = EXPLORE_CATEGORIES.first()

/** Explore: trending in India by category (Hindi + English). */
@Composable
fun ExploreScreen(section: String? = null) {
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    var category by rememberSaveable(section) { mutableStateOf(section ?: lastCategory) }
    var focusUrl by remember { mutableStateOf(FocusMemory.take("explore")) }

    LaunchedEffect(category) {
        if (section == null) lastCategory = category
        if (exploreState[category] is Load.Ready) return@LaunchedEffect
        exploreState[category] = Load.Loading
        exploreState[category] = runCatching { YouTube.explore(category) }
            .fold({ Load.Ready(PagedList(it) { v -> v.url }) }, { Load.Failed(it.message ?: it.toString()) })
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 22.dp, bottom = 300.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        item("title") { SectionTitle(section ?: "Explore  •  India") }
        if (section == null) item("chips") {
            HorizontalPivot {
                LazyRow(
                    contentPadding = PaddingValues(start = ContentStart, end = 32.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    items(EXPLORE_CATEGORIES) { c -> Pill(c, selected = c == category, onClick = { category = c }) }
                }
            }
        }
        when (val r = exploreState[category] ?: Load.Loading) {
            Load.Loading -> item("loading") { LoadingBox() }
            is Load.Failed -> item("failed") { LoadingBox("Couldn't load: ${r.message}") }
            is Load.Ready -> videoGrid(
                r.value.items,
                onOpen = { FocusMemory.put("explore", it.url); nav.open(it, r.value.items) },
                focusUrl = focusUrl,
                onFocusConsumed = { focusUrl = null },
                onNearEnd = { r.value.loadMore(scope) },
                loadingMore = r.value.loading,
                keyPrefix = "explore-$category-",
            )
        }
    }
}
