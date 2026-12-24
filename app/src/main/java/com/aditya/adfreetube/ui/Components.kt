package com.aditya.adfreetube.ui

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Border
import androidx.tv.material3.Card
import androidx.tv.material3.CardDefaults
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.ColorScheme
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import androidx.tv.material3.darkColorScheme
import coil.compose.AsyncImage
import com.aditya.adfreetube.data.Channel
import com.aditya.adfreetube.data.History
import com.aditya.adfreetube.data.Paged
import com.aditya.adfreetube.data.Playlist
import com.aditya.adfreetube.data.Video
import com.aditya.adfreetube.data.YouTube
import com.aditya.adfreetube.data.formatCount
import com.aditya.adfreetube.data.formatDuration
import com.aditya.adfreetube.data.formatViews
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// Mera Youtube brand palette
val BrandRed = Color(0xFFFF3030)
val BrandBackground = Color.Black
val BrandText = Color(0xFFFFFFFF)

val YtRed = BrandRed
val Bg = BrandBackground
val SubText = Color(0xFFAAAAAA)
val Chip = Color(0xFF272727)

/** Expanded width of the navigation menu. */
val RailWidth = 196.dp
val ContentStart = 24.dp

val TvColors: ColorScheme = darkColorScheme(
    primary = Color.White,
    onPrimary = Color.Black,
    background = Bg,
    surface = Chip,
    onSurface = Color.White,
    onBackground = Color.White,
)

/** Long-press (hold OK) on any video opens the context menu provided by the app root. */
val LocalVideoMenu = staticCompositionLocalOf<(Video) -> Unit> { {} }

/** Remembers which item was opened from a screen, so focus returns to it after the player closes. */
object FocusMemory {
    private val last = mutableMapOf<String, String>()
    fun put(screen: String, url: String) { last[screen] = url }
    fun take(screen: String): String? = last.remove(screen)
}

// ------------------------------------------------------------------ YouTube TV style "pivot" scrolling

/**
 * Keeps the focused item at a fixed position (like YouTube TV) and glides there with a smooth
 * ease-out instead of jumping only when an item would go off-screen.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun rememberPivotSpec(pivot: Dp): BringIntoViewSpec {
    val px = with(LocalDensity.current) { pivot.toPx() }
    return remember(px) {
        object : BringIntoViewSpec {
            override val scrollAnimationSpec: AnimationSpec<Float> =
                tween(durationMillis = 220, easing = CubicBezierEasing(0.2f, 0f, 0f, 1f))

            override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
                offset - px
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HorizontalPivot(start: Dp = ContentStart, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBringIntoViewSpec provides rememberPivotSpec(start), content = content)
}

// ------------------------------------------------------------------ Paging

/** A growing list that fetches the next page when the user scrolls near the end. */
class PagedList<T>(first: Paged<T>, private val keyOf: (T) -> Any) {
    val items = mutableStateListOf<T>().apply { addAll(first.items) }
    private var more = first.more
    var loading by mutableStateOf(false)
        private set
    val hasMore get() = more != null
    var failed by mutableStateOf(false)
        private set

    fun loadMore(scope: CoroutineScope) {
        val next = more ?: return
        if (loading) return
        loading = true
        failed = false
        scope.launch {
            runCatching { next() }
                .onSuccess { page ->
                    val seen = items.map(keyOf).toHashSet()
                    val fresh = page.items.filter { seen.add(keyOf(it)) }
                    items.addAll(fresh)
                    failed = fresh.isEmpty() && page.more != null
                    more = page.more
                }
                .onFailure { failed = it !is kotlinx.coroutines.CancellationException }
            loading = false
        }
    }
}

// ------------------------------------------------------------------ Cards

/**
 * Resting on a video for a moment starts loading it in the background so it plays almost instantly.
 * Driven from the focus callback (not Compose state) so focusing a card never triggers recomposition.
 */
@Composable
private fun rememberPrefetcher(video: Video): (Boolean) -> Unit {
    val scope = rememberCoroutineScope()
    val job = remember { arrayOfNulls<kotlinx.coroutines.Job>(1) }
    val onFocusVideo = LocalFocusedVideo.current
    return remember(video.url, onFocusVideo) {
        { focused ->
            job[0]?.cancel()
            if (focused) onFocusVideo(video)
            if (focused && !video.isLive) job[0] = scope.launch { delay(2500); YouTube.prefetch(video.url) }
        }
    }
}

/** Screens with a featured banner (Home) listen here for the highlighted video. */
val LocalFocusedVideo = androidx.compose.runtime.staticCompositionLocalOf<(Video) -> Unit> { {} }

/** YouTube TV size cards: about 3.5 per row on Home. */
val CardWidth = 232.dp

/** Card size for 3-across grids next to the open side menu. */
val GridCard = 222.dp

@Composable
fun VideoCard(
    video: Video,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = CardWidth,
    requestFocus: Boolean = false,
    onFocusConsumed: () -> Unit = {},
) {
    val focus = remember { FocusRequester() }
    val menu = LocalVideoMenu.current
    val prefetch = rememberPrefetcher(video)
    // One-shot: grab focus once (e.g. when returning from the player), then hand control back.
    LaunchedEffect(requestFocus) {
        if (requestFocus) {
            runCatching { focus.requestFocus() }
            onFocusConsumed()
        }
    }

    Column(modifier.width(width)) {
        Card(
            onClick = onClick,
            onLongClick = { menu(video) },
            modifier = Modifier
                .aspectRatio(16f / 9f)
                .focusRequester(focus)
                .onFocusChanged { prefetch(it.isFocused) },
            shape = CardDefaults.shape(RoundedCornerShape(8.dp)),
            scale = CardDefaults.scale(focusedScale = 1.06f),
            border = CardDefaults.border(
                focusedBorder = Border(BorderStroke(3.dp, Color.White), shape = RoundedCornerShape(8.dp))
            ),
            colors = CardDefaults.colors(containerColor = Chip),
        ) {
            Box(Modifier.fillMaxSize()) {
                AsyncImage(
                    model = video.thumbnail,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                val badge = if (video.isLive) "LIVE" else formatDuration(video.durationSec)
                if (badge.isNotEmpty()) {
                    Text(
                        badge,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        color = Color.White,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(5.dp)
                            .background(if (video.isLive) YtRed else Color(0xCC000000), RoundedCornerShape(4.dp))
                            .padding(horizontal = 4.dp, vertical = 1.dp),
                    )
                }
                ProgressStrip(video.url, Modifier.align(Alignment.BottomStart))
            }
        }
        Row(Modifier.padding(top = 8.dp)) {
            if (video.avatar != null) {
                AsyncImage(
                    model = video.avatar,
                    contentDescription = null,
                    modifier = Modifier.size(28.dp).clip(CircleShape).background(Chip),
                )
                Spacer(Modifier.width(8.dp))
            }
            Column {
                Text(
                    video.title,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 14.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.Medium,
                    color = Color.White,
                )
                Text(
                    video.channel,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 12.sp,
                    color = SubText,
                    modifier = Modifier.padding(top = 2.dp),
                )
                val meta = listOf(formatViews(video.views), video.uploaded.orEmpty())
                    .filter { it.isNotBlank() }
                    .joinToString(" • ")
                if (meta.isNotEmpty()) {
                    Text(meta, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, color = SubText)
                }
            }
        }
    }
}

@Composable
private fun ProgressStrip(url: String, modifier: Modifier) {
    val progress = History.progress[url] ?: 0f
    if (progress > 0.01f) {
        Box(modifier.fillMaxWidth().height(3.dp).background(Color(0x99777777))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(YtRed))
        }
    }
}

/** Vertical 9:16 card used for Shorts. */
@Composable
fun ShortCard(
    video: Video,
    onClick: () -> Unit,
    width: Dp = 150.dp,
    requestFocus: Boolean = false,
    onFocusConsumed: () -> Unit = {},
) {
    val focus = remember { FocusRequester() }
    val menu = LocalVideoMenu.current
    val prefetch = rememberPrefetcher(video)
    LaunchedEffect(requestFocus) {
        if (requestFocus) {
            runCatching { focus.requestFocus() }
            onFocusConsumed()
        }
    }
    Column(Modifier.width(width)) {
        Card(
            onClick = onClick,
            onLongClick = { menu(video) },
            modifier = Modifier
                .aspectRatio(9f / 16f)
                .focusRequester(focus)
                .onFocusChanged { prefetch(it.isFocused) },
            shape = CardDefaults.shape(RoundedCornerShape(10.dp)),
            scale = CardDefaults.scale(focusedScale = 1.06f),
            border = CardDefaults.border(
                focusedBorder = Border(BorderStroke(3.dp, Color.White), shape = RoundedCornerShape(10.dp))
            ),
            colors = CardDefaults.colors(containerColor = Chip),
        ) {
            Box(Modifier.fillMaxSize()) {
                AsyncImage(video.thumbnail, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Text(
                    video.title,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    fontSize = 12.sp,
                    lineHeight = 15.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000))))
                        .padding(8.dp),
                )
            }
        }
        if (video.views >= 0) {
            Text(formatViews(video.views), fontSize = 11.sp, color = SubText, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
fun PlaylistCard(playlist: Playlist, onClick: () -> Unit, width: Dp = CardWidth) {
    var focused by remember { mutableStateOf(false) }
    Column(Modifier.width(width)) {
        Card(
            onClick = onClick,
            modifier = Modifier.aspectRatio(16f / 9f).onFocusChanged { focused = it.isFocused },
            shape = CardDefaults.shape(RoundedCornerShape(8.dp)),
            scale = CardDefaults.scale(focusedScale = 1.06f),
            border = CardDefaults.border(
                focusedBorder = Border(BorderStroke(3.dp, Color.White), shape = RoundedCornerShape(8.dp))
            ),
            colors = CardDefaults.colors(containerColor = Chip),
        ) {
            Box(Modifier.fillMaxSize()) {
                AsyncImage(playlist.thumbnail, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Column(
                    Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .width(width * 0.38f)
                        .background(Color(0xCC000000)),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(if (playlist.count >= 0) formatCount(playlist.count) else "", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    Text("▶≡", fontSize = 14.sp, color = Color.White)
                }
            }
        }
        Text(
            playlist.title,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            fontSize = 13.sp,
            lineHeight = 17.sp,
            fontWeight = FontWeight.Medium,
            color = Color.White,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            listOf(playlist.channel, "Playlist").filter { it.isNotBlank() }.joinToString(" • "),
            fontSize = 11.sp, color = SubText, maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun ChannelBubble(channel: Channel, onClick: () -> Unit, showSubs: Boolean = false) {
    Column(Modifier.width(96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            shape = ClickableSurfaceDefaults.shape(CircleShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.1f),
            colors = ClickableSurfaceDefaults.colors(containerColor = Chip, focusedContainerColor = Color.White),
        ) {
            AsyncImage(
                channel.avatar, null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.padding(3.dp).size(70.dp).clip(CircleShape),
            )
        }
        Text(
            channel.name,
            fontSize = 12.sp,
            color = Color.White,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp),
        )
        if (showSubs && channel.subscribers >= 0) {
            Text("${formatCount(channel.subscribers)} subscribers", fontSize = 10.sp, color = SubText, maxLines = 1)
        }
    }
}

// ------------------------------------------------------------------ Shelves & grids

@Composable
fun ShelfTitle(title: String) {
    Text(
        title,
        fontSize = 17.sp,
        fontWeight = FontWeight.Bold,
        color = Color.White,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = Modifier.padding(start = ContentStart, end = 32.dp, bottom = 10.dp),
    )
}

/** A titled, horizontally scrolling shelf — the main building block of YouTube TV. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun Shelf(
    title: String,
    videos: List<Video>,
    onOpen: (Video) -> Unit,
    shorts: Boolean = false,
    focusUrl: String? = null,
    onFocusConsumed: () -> Unit = {},
    cardWidth: Dp = CardWidth,
    shortWidth: Dp = 150.dp,
) {
    Column {
        if (shorts) {
            Row(Modifier.padding(start = ContentStart, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                androidx.tv.material3.Icon(YtIcons.Shorts, null, tint = BrandRed, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1)
            }
        } else ShelfTitle(title)
        val scroll = androidx.compose.foundation.lazy.rememberLazyListState(
            initialFirstVisibleItemIndex = videos.indexOfFirst { it.url == focusUrl }.coerceAtLeast(0))
        LaunchedEffect(focusUrl) {
            val index = videos.indexOfFirst { it.url == focusUrl }
            if (index >= 0 && scroll.layoutInfo.visibleItemsInfo.none { it.index == index }) scroll.scrollToItem(index)
        }
        HorizontalPivot {
            LazyRow(
                state = scroll,
                contentPadding = PaddingValues(start = ContentStart, end = 400.dp, top = 4.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(if (shorts) 14.dp else 16.dp),
            ) {
                items(videos, key = { it.url }) { v ->
                    if (shorts) {
                        ShortCard(v, onClick = { onOpen(v) }, width = shortWidth, requestFocus = v.url == focusUrl, onFocusConsumed = onFocusConsumed)
                    } else {
                        VideoCard(v, onClick = { onOpen(v) }, width = cardWidth, requestFocus = v.url == focusUrl, onFocusConsumed = onFocusConsumed)
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun <T> GenericShelf(title: String, items: List<T>, key: (T) -> Any, content: @Composable (T) -> Unit) {
    Column {
        ShelfTitle(title)
        HorizontalPivot {
            LazyRow(
                
                contentPadding = PaddingValues(start = ContentStart, end = 400.dp, top = 4.dp, bottom = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                items(items, key = key) { content(it) }
            }
        }
    }
}

/**
 * Grid inside a LazyColumn. Calls [onNearEnd] as the last rows come into view (infinite scroll).
 * Share the available width equally, including empty slots in the last row.
 */
fun LazyListScope.videoGrid(
    videos: List<Video>,
    onOpen: (Video) -> Unit,
    focusUrl: String? = null,
    onFocusConsumed: () -> Unit = {},
    shorts: Boolean = false,
    onNearEnd: (() -> Unit)? = null,
    loadingMore: Boolean = false,
    keyPrefix: String = "grid",
    columns: Int = if (shorts) 5 else 3,
    cardWidth: Dp? = null,
    start: Dp = ContentStart,
    insertAfterRow: Map<Int, @Composable () -> Unit> = emptyMap(),
) {
    if (videos.isEmpty()) {
        item("$keyPrefix-empty") { LoadingBox("Nothing here") }
        return
    }
    val rows = videos.chunked(columns)
    rows.forEachIndexed { i, chunk ->
        item("$keyPrefix$i") {
            if (onNearEnd != null && i >= rows.size - 2) LaunchedEffect(videos.size) { onNearEnd() }
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().padding(start = start, end = 32.dp)) {
                val spacing = if (shorts) 14.dp else 16.dp
                val fitted = (maxWidth - spacing * (columns - 1)) / columns
                val width = cardWidth?.coerceAtMost(fitted) ?: fitted
                Row(horizontalArrangement = Arrangement.spacedBy(spacing)) {
                    chunk.forEach { v ->
                        if (shorts) {
                            ShortCard(v, onClick = { onOpen(v) }, width = width, requestFocus = v.url == focusUrl, onFocusConsumed = onFocusConsumed)
                        } else {
                            VideoCard(v, onClick = { onOpen(v) }, width = width, requestFocus = v.url == focusUrl, onFocusConsumed = onFocusConsumed)
                        }
                    }
                }
            }
        }
        insertAfterRow[i]?.let { extra -> item("$keyPrefix-extra$i") { extra() } }
    }
    if (loadingMore) item("$keyPrefix-more") { Spinner(Modifier.fillMaxWidth().height(60.dp)) }
}

fun LazyListScope.playlistGrid(playlists: List<Playlist>, onOpen: (Playlist) -> Unit, keyPrefix: String = "pl") {
    playlists.chunked(3).forEachIndexed { i, chunk ->
        item("$keyPrefix$i") {
            Row(Modifier.padding(start = ContentStart, end = 32.dp), horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                chunk.forEach { p -> PlaylistCard(p, onClick = { onOpen(p) }, width = GridCard) }
            }
        }
    }
}

// ------------------------------------------------------------------ Small bits

/** Pill button used for topic chips and small actions. */
@Composable
fun Pill(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (selected) Color(0xFF643035) else Chip,
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
    ) {
        Text(
            text,
            fontSize = 13.sp,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp),
        )
    }
}

@Composable
fun Spinner(modifier: Modifier = Modifier) {
    Box(modifier, contentAlignment = Alignment.Center) {
        androidx.compose.material3.CircularProgressIndicator(
            color = YtRed,
            trackColor = Color(0x33FFFFFF),
            strokeWidth = 3.dp,
            modifier = Modifier.size(36.dp),
        )
    }
}

@Composable
fun CenterMessage(text: String, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Text(text, color = SubText, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
}

@Composable
fun LoadingBox(text: String? = null) {
    Box(Modifier.fillMaxWidth().height(300.dp), contentAlignment = Alignment.Center) {
        if (text == null) Spinner() else Text(text, color = SubText, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text,
        fontSize = 17.sp,
        fontWeight = FontWeight.Bold,
        color = Color.White,
        modifier = Modifier.padding(start = ContentStart, end = 32.dp),
    )
}

@Composable
fun SubscribeButton(channel: Channel) {
    val subscribed = History.isSubscribed(channel.url)
    Surface(
        onClick = { History.toggleSubscription(channel) },
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(20.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (subscribed) Chip else Color.White,
            contentColor = if (subscribed) Color.White else Color.Black,
            focusedContainerColor = if (subscribed) Color(0xFFDDDDDD) else YtRed,
            focusedContentColor = if (subscribed) Color.Black else Color.White,
        ),
    ) {
        Text(
            if (subscribed) "Subscribed" else "Subscribe",
            fontSize = 13.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp),
        )
    }
}
