package com.aditya.adfreetube.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.tv.material3.Text
import com.aditya.adfreetube.data.*
import kotlinx.coroutines.*

internal val LocalFeed = staticCompositionLocalOf<TvFeed> { error("Missing feed") }
internal val LocalSections = staticCompositionLocalOf<Sections> { error("Missing sections") }

@Composable
fun FeedSkeleton() {
    val animation = rememberInfiniteTransition(label = "Loading feed")
    val alpha by animation.animateFloat(.08f, .19f, infiniteRepeatable(tween(850), RepeatMode.Reverse), label = "Pulse")
    Column(Modifier.fillMaxWidth().padding(horizontal = ContentStart), verticalArrangement = Arrangement.spacedBy(22.dp)) {
        repeat(2) {
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                repeat(3) {
                    Column(Modifier.weight(1f)) {
                        Box(Modifier.fillMaxWidth().aspectRatio(16f/9f).background(Color.White.copy(alpha), RoundedCornerShape(10.dp)))
                        Box(Modifier.padding(top = 8.dp).fillMaxWidth(.8f).height(14.dp).background(Color.White.copy(alpha), RoundedCornerShape(6.dp)))
                    }
                }
            }
        }
    }
}

@Composable
fun FeedRetry(message: String, retry: () -> Unit) {
    Row(Modifier.padding(start = ContentStart, top = 12.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Text(message, color = SubText, fontSize = 14.sp)
        Pill("Retry", false, retry)
    }
}

internal class Sections {
    var category by mutableStateOf("Popular")
    var channel by mutableStateOf<Channel?>(null)
    val pages = mutableMapOf<String, Section>()
}

internal class Section {
    val list = LazyListState()
    var page by mutableStateOf<PagedList<Video>?>(null)
    var busy by mutableStateOf(false)
    var failed by mutableStateOf(false)
    var pending: Paged<Video>? by mutableStateOf(null)
    var focus: String? = null
    var navigating = false
    var updated = 0L

    private fun apply(result: Paged<Video>) {
        page = PagedList(result) { it.feedId }
        pending = null
        failed = false
        list.requestScrollToItem(0)
    }

    suspend fun refresh(feed: TvFeed, name: String, minutes: Int, force: Boolean) {
        if (busy) return
        if (force) {
            navigating = false
            pending?.let { apply(it); return }
        }
        if (!force && System.currentTimeMillis() - updated < minutes * 60000L) return
        busy = true
        try {
            if (page == null) feed.disk.read(name).firstOrNull()?.let { cached ->
                val profile = FeedSettings.snapshot()
                val videos = if (name == "Subscriptions") cached.videos.filter { it.creator in profile.subscriptions }
                    else cached.videos.filter(profile::allowed)
                if (videos.isNotEmpty()) apply(Paged(videos, null))
            }
            val result = feed.section(name, force)
            if (result == null || result.items.isEmpty()) { failed = true; return }
            updated = System.currentTimeMillis()
            failed = false
            if (navigating && page != null) pending = result else apply(result)
        } catch (e: CancellationException) { throw e }
        catch (e: Exception) { failed = true }
        finally { busy = false }
    }
}

@Composable
fun ExploreScreen(section: String? = null) {
    val sections = LocalSections.current
    val category = section ?: sections.category
    val subscriptions = category == "Subscriptions"
    val feed = LocalFeed.current
    val opts = FeedSettings.options
    val subs = History.subscriptions.toList()
    val selected = sections.channel?.takeIf { subscriptions && it in subs }
    val key = if (subscriptions) "subs:${subs.map { it.url }.hashCode()}" else category
    val model = sections.pages.getOrPut(key) { Section() }
    val scope = rememberCoroutineScope()
    val nav = LocalNav.current
    val owner = LocalLifecycleOwner.current
    val minutes = if (subscriptions) opts.subscriptions else opts.explore
    val retry = { scope.launch { model.refresh(feed, category, minutes, true) }; Unit }
    LaunchedEffect(owner, model, FeedSettings.revision) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) { model.refresh(feed, category, minutes, false); delay(60_000) }
        }
    }
    Column(Modifier.fillMaxSize().padding(top = 20.dp).onPreviewKeyEvent {
            if (it.type == KeyEventType.KeyDown) model.navigating = true
            false
        }, verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionTitle(section ?: "Explore  •  ${opts.country}")
                    Pill(when {
                        model.busy -> "Refreshing…"
                        model.failed -> "Retry"
                        model.pending != null -> "New videos ready"
                        else -> "Refresh"
                    }, false, retry)
                }
            if (subscriptions) {
                val activity = model.page?.items.orEmpty().groupBy { it.channelUrl }.mapValues { (_, videos) -> videos.maxOf { it.uploadedAt ?: 0L } }
                val channels = remember(model.page, subs) { subs.sortedByDescending { activity[it.url] ?: 0L } }
                LazyRow(contentPadding = PaddingValues(horizontal = ContentStart), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(channels, key = { it.url }) { c -> ChannelBubble(c, { sections.channel = c; model.list.requestScrollToItem(0) }) }
                }
                Row(Modifier.padding(start = ContentStart), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Pill("All uploads", selected == null, { sections.channel = null; model.list.requestScrollToItem(0) })
                    if (selected != null) {
                        Pill("Open ${selected.name.take(24)}", false, { nav.channel(selected.url) })
                        SubscribeButton(selected)
                    }
                }
            }
            if (section == null) {
                val chips = rememberLazyListState(feedCategories.indexOf(category).coerceAtLeast(0))
                LazyRow(state = chips, contentPadding = PaddingValues(horizontal = ContentStart, vertical = 3.dp), horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    items(feedCategories, key = { it }) { topic -> Pill(topic, topic == category, { sections.category = topic }) }
                }
            }
            if (category == "Popular") {
                Text("Popular in ${opts.country}  •  Ranked locally by views and recency, not an official chart",
                    fontSize = 12.sp, color = SubText, modifier = Modifier.padding(start = ContentStart))
            }
        var focus by remember(model) { mutableStateOf(model.focus) }
        LazyColumn(state = model.list, modifier = Modifier.fillMaxWidth().weight(1f),
            contentPadding = PaddingValues(top = 10.dp, bottom = 270.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            val page = model.page
            if (model.failed) item("error") { FeedRetry(if (page == null) "No results available" else "Showing saved videos", retry) }
            if (page == null && !model.failed) item("loading") { FeedSkeleton() }
            if (page != null) {
                val shown = if (selected == null) page.items else page.items.filter { it.channelUrl == selected.url || it.channel == selected.name }
                videoGrid(shown, onOpen = { v -> model.focus = v.url; nav.open(v, shown) },
                    focusUrl = focus, onFocusConsumed = { focus = null; model.focus = null },
                    keyPrefix = category, shorts = category == "Shorts", onNearEnd = { page.loadMore(scope) }, loadingMore = page.loading)
                if (selected != null && page.hasMore && shown.isEmpty()) item { Pill("Load older uploads", false, { page.loadMore(scope) }) }
                if (page.failed) item("moreRetry") { FeedRetry("Unable to load more") { page.loadMore(scope) } }
            }
        }
    }
}
