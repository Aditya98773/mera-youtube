package com.aditya.adfreetube.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Surface
import androidx.tv.material3.Icon
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.aditya.adfreetube.data.formatDuration
import com.aditya.adfreetube.data.formatViews
import kotlinx.coroutines.delay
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
import androidx.compose.ui.input.key.*
import androidx.compose.ui.unit.dp
import com.aditya.adfreetube.data.Video
import com.aditya.adfreetube.data.VideoRow
import com.aditya.adfreetube.data.YouTube
import com.aditya.adfreetube.data.*
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ensureActive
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
    val myPlaylist: (id: String) -> Unit = {},
) {
    // Browsing neighbours are suggestions, not an autoplay queue.
    var browsingRow: List<Video> = emptyList()
        private set
    var repeatList: List<Video> = emptyList()

    /** Opens a video from a list: Shorts open the vertical Shorts player, everything else the normal player. */
    fun open(video: Video, context: List<Video> = emptyList()) {
        repeatList = emptyList()
        if (video.isShort) {
            val list = context.filter { it.isShort }.ifEmpty { listOf(video) }
            shorts(list, list.indexOfFirst { it.url == video.url }.coerceAtLeast(0))
        } else {
            browsingRow = context.filterNot { it.isShort }
            play(video, emptyList())
        }
    }
}

val LocalNav = staticCompositionLocalOf<Nav> { error("Nav not provided") }

/** Survives navigating into the player and back. */
class HomeModel(val scope: CoroutineScope, val feed: TvFeed) {
    var rows by mutableStateOf<Load<List<VideoRow>>>(Load.Loading)

    /** Video shown in the big featured banner (the highlighted card). */
    var featured by mutableStateOf<Video?>(null)

    /** Video that should take focus the next time it's shown (one-shot). */
    var pendingFocus by mutableStateOf<String?>(null)
    /** Pre-composes the next shelf and its first cards while idle, so moving down doesn't stutter. */
    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    val list = LazyListState(prefetchStrategy = androidx.compose.foundation.lazy.LazyListPrefetchStrategy(nestedPrefetchItemCount = 4))
    private var job: Job? = null
    private var paging: Job? = null
    private val pages = ArrayDeque<Pair<String, Paged<Video>>>()
    private var updated = 0L
    private var activity = -1
    private var feedback = -1
    private var waiting: TvFeed.Home? = null
    var message by mutableStateOf("")
    var busy by mutableStateOf(false)
    var more by mutableStateOf(false)
    var pagingFailed by mutableStateOf(false)
    var filter by mutableStateOf("All")
        private set
    fun filterBy(title: String) {
        filter = title
        list.requestScrollToItem(0)
        featured = (rows as? Load.Ready)?.value?.firstOrNull { title == "All" || it.title == title }?.videos?.firstOrNull()
    }
    var userMoved = false
    private var part = 0
    private var lastAttempt = 0L

    fun dispose() { job?.cancel(); paging?.cancel() }

    private fun applyHome(result: TvFeed.Home, reset: Boolean) {
        paging?.cancel()
        pages.clear()
        result.pages.forEach { (name, page) -> pages.addLast(name to page) }
        part = 0
        pagingFailed = false
        more = pages.isNotEmpty()
        val first = result.rows.first().videos.first()
        if (reset || rows !is Load.Ready) {
            filter = "All"
            list.requestScrollToItem(0)
            pendingFocus = first.url
            featured = first
        }
        rows = Load.Ready(result.rows)
        waiting = null
        message = ""
    }

    fun refresh(manual: Boolean = true, launch: Boolean = false) {
        val now = System.currentTimeMillis()
        val changed = feedback != FeedSettings.revision || activity != FeedSettings.activity
        if (!manual && !launch && !changed && now - updated < FeedSettings.options.home * 60_000L) return
        if (manual) {
            userMoved = false
            waiting?.takeIf { !changed }?.let { applyHome(it, true); return }
        }
        if (job?.isActive == true || (!manual && now - lastAttempt < 15000 && !changed)) return
        lastAttempt = now
        busy = true
        val version = FeedSettings.revision
        val watched = FeedSettings.activity
        job = scope.launch {
            try {
                if (rows !is Load.Ready) {
                    rows = Load.Loading
                    val profile = FeedSettings.snapshot()
                    val cached = feed.disk.read("Home").map { it.copy(videos = it.videos.filter(profile::allowed)) }
                        .filter { it.videos.isNotEmpty() }
                    if (cached.isNotEmpty()) applyHome(TvFeed.Home(cached, emptyMap()), true)
                }
                val fresh = feed.home(manual || launch || now - updated >= FeedSettings.options.home * 60_000L)
                    ?: error("No fresh results")
                ensureActive()
                val old = (rows as? Load.Ready)?.value.orEmpty()
                val retained = old.filter { oldRow -> fresh.rows.none { it.title == oldRow.title } &&
                    oldRow.title in feedCategories + listOf("Live now", "From your subscriptions", "Popular in ${FeedSettings.options.country}") }
                val result = if (retained.isEmpty()) fresh else {
                    val profile = FeedSettings.snapshot()
                    fresh.copy(rows = distinctRows(fresh.rows + retained.map { it.copy(videos = it.videos.filter(profile::allowed)) }))
                }
                updated = System.currentTimeMillis()
                feedback = version
                activity = watched
                if (userMoved && rows is Load.Ready) {
                    waiting = result
                    message = "New videos ready"
                } else applyHome(result, true)
                feed.disk.write("Home", result.rows)
            } catch (e: CancellationException) { throw e }
            catch (e: Exception) {
                if (rows is Load.Ready) message = "Saved feed • Retry"
                else rows = Load.Failed("Unable to refresh. Check your connection and try again.")
            } finally {
                busy = false
            }
        }
    }

    fun loadMore() {
        if (paging?.isActive == true || pages.isEmpty()) return
        pagingFailed = false
        paging = scope.launch {
            val current = (rows as? Load.Ready)?.value ?: return@launch
            val ids = current.flatMap { it.videos }.mapTo(hashSetOf()) { it.feedId }
            repeat(pages.size) {
                val (title, page) = pages.removeFirst()
                val next = try { page.more?.invoke() } catch (e: CancellationException) { throw e }
                catch (e: Exception) {
                    pages.addLast(title to page)
                    pagingFailed = true
                    return@launch
                }
                ensureActive()
                if (next?.more != null) pages.addLast(title to next)
                more = pages.isNotEmpty()
                val fresh = next?.items.orEmpty().filter { ids.add(it.feedId) }
                if (fresh.isNotEmpty()) {
                    rows = Load.Ready(current + VideoRow("More $title • ${++part}", fresh))
                    return@launch
                }
            }
            pagingFailed = more
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun HomeScreen(model: HomeModel, onSearch: () -> Unit, onVoice: () -> Unit) {
    val nav = LocalNav.current
    val consumed = { model.pendingFocus = null }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val source = (model.rows as? Load.Ready)?.value.orEmpty()
    val visibleRows = remember(source, FeedSettings.revision) {
        source.mapNotNull { row ->
            val personal = row.title in listOf(CONTINUE_WATCHING, "Recently watched", "Watch later")
            val items = if (personal) row.videos else row.videos.filter(FeedSettings::allowed)
            if (items.isEmpty()) null else row.copy(videos = items)
        }
    }
    val titles = remember(visibleRows) { listOf("All") + visibleRows.map { it.title }.filterNot { it.startsWith("More ") } }
    val shown = if (model.filter == "All") visibleRows else visibleRows.filter { it.title == model.filter || it.title.startsWith("More ${model.filter} •") }
    LaunchedEffect(FeedSettings.revision) {
        if (model.rows is Load.Ready) {
            if (model.filter !in titles) model.filterBy("All")
            model.refresh(manual = false)
        }
    }
    LaunchedEffect(model, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) { model.refresh(manual = false); delay(60_000) }
        }
    }

    // The banner follows the highlighted card, after a short pause so fast scrolling stays smooth.
    var focused by remember { mutableStateOf<Video?>(null) }
    LaunchedEffect(focused) {
        val v = focused ?: return@LaunchedEffect
        delay(220)
        model.featured = v
    }

    Column(Modifier.fillMaxSize().onPreviewKeyEvent { event ->
        // Focus can also change when an earlier shelf finishes loading. Only remote input
        // should stop us from bringing the newest top shelf into view.
        if (event.type == KeyEventType.KeyDown) model.userMoved = true
        false
    }) {
        Row(Modifier.padding(start = ContentStart, top = 18.dp, bottom = 10.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            val colors = ClickableSurfaceDefaults.colors(containerColor = Chip, contentColor = Color.White,
                focusedContainerColor = Color.White, focusedContentColor = Color.Black)
            Surface(onClick = onVoice, colors = colors, shape = ClickableSurfaceDefaults.shape(CircleShape)) {
                Icon(YtIcons.Mic, "Voice search", modifier = Modifier.padding(8.dp).size(20.dp))
            }
            Surface(onClick = onSearch, colors = colors, shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(22.dp)),
                modifier = Modifier.fillMaxWidth(.34f).height(36.dp)) {
                Row(Modifier.fillMaxHeight().padding(horizontal = 15.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Tab.Search.icon, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Search", fontSize = 15.sp)
                }
            }
            Pill(if (model.busy) "Refreshing…" else model.message.ifBlank { "Refresh" }, false, { model.refresh() })
        }
        UpdateStrip()
        if (titles.size > 1) LazyRow(contentPadding = PaddingValues(horizontal = ContentStart, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            items(titles, key = { it }) { title -> Pill(title, title == model.filter, { model.filterBy(title) }) }
        }
        CompositionLocalProvider(LocalFocusedVideo provides { v: Video -> focused = v }) {
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            // Follow the animated rail width, including intermediate frames during expansion.
            val available = (maxWidth - ContentStart) * (LocalAppearance.current.thumbnail / 100f)
            LazyColumn(
                state = model.list,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 6.dp, bottom = 300.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                when (val r = model.rows) {
                    Load.Loading -> item("loading") { FeedSkeleton() }
                    is Load.Failed -> item("failed") { FeedRetry(r.message) { model.refresh() } }
                    is Load.Ready -> {
                        val targetRow = shown.indexOfFirst { row -> row.videos.any { it.url == model.pendingFocus } }
                        shown.forEachIndexed { i, row ->
                            item("row:${row.title}") {
                                // The first row is bigger, like "Recommended for you" in YouTube TV.
                                Shelf(
                                    row.title, row.videos,
                                    cardWidth = available * (if (i == 0) .39f else .36f),
                                    shortWidth = available * .20f,
                                    onOpen = { model.pendingFocus = it.url; nav.open(it, row.videos) },
                                    shorts = row.shorts,
                                    focusUrl = if (i == targetRow) model.pendingFocus else null,
                                    onFocusConsumed = consumed,
                                )
                            }
                        }
                        if (model.more && model.filter == "All") item("next") {
                            if (model.pagingFailed) FeedRetry("Couldn't load more videos") { model.loadMore() }
                            else {
                                LaunchedEffect(r.value.size) { model.loadMore() }
                                Spinner(Modifier.fillMaxWidth().height(58.dp))
                            }
                        }
                    }
                }
            }
            }
        }
    }
}

/** Larger thumbnail for the banner (YouTube's 1280x720 "hq720"), falling back to the card thumbnail. */
fun bigThumbnail(v: Video): String? =
    Regex("[?&]v=([\\w-]{11})|/shorts/([\\w-]{11})").find(v.url)?.let { m ->
        "https://i.ytimg.com/vi/${m.groupValues[1].ifEmpty { m.groupValues[2] }}/hq720.jpg"
    } ?: v.thumbnail

/** YouTube TV style featured area: big picture of the highlighted video with its details. */
@Composable
fun FeaturedBanner(v: Video?) {
    Box(Modifier.fillMaxWidth().height(250.dp)) {
        if (v == null) return@Box
        // Picture on the right, fading into the background on the left and bottom.
        Box(Modifier.align(Alignment.TopEnd).fillMaxHeight().aspectRatio(16f / 9f)) {
            AsyncImage(
                model = bigThumbnail(v),
                contentDescription = null,
                error = coil.compose.rememberAsyncImagePainter(v.thumbnail),
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(Modifier.fillMaxSize().background(Brush.horizontalGradient(0f to Bg, 0.45f to Color(0x99101010), 1f to Color.Transparent)))
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0.6f to Color.Transparent, 1f to Bg)))
        }
        Column(
            Modifier.align(Alignment.CenterStart).padding(start = ContentStart, end = 32.dp).fillMaxWidth(0.5f),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                v.title, color = BrandText, fontSize = 24.sp, lineHeight = 29.sp, fontWeight = FontWeight.Bold,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (v.avatar != null) {
                    AsyncImage(v.avatar, null, modifier = Modifier.size(24.dp).clip(CircleShape).background(Chip))
                    Spacer(Modifier.width(8.dp))
                }
                Text(v.channel, color = BrandText, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            val meta = listOf(
                formatViews(v.views), v.uploaded.orEmpty(),
                if (v.isLive) "LIVE" else formatDuration(v.durationSec),
            ).filter { it.isNotBlank() }.joinToString(" • ")
            if (meta.isNotEmpty()) Text(meta, color = SubText, fontSize = 13.sp)
            Text("OK to play  •  Hold OK for more options", color = Color(0x88FFFFFF), fontSize = 11.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}
