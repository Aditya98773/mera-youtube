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

    /** Opens a video from a list: Shorts open the vertical Shorts player, everything else the normal player. */
    fun open(video: Video, context: List<Video> = emptyList()) {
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
class HomeModel(val scope: CoroutineScope) {
    var rows by mutableStateOf<Load<List<VideoRow>>>(Load.Loading)

    /** Video shown in the big featured banner (the highlighted card). */
    var featured by mutableStateOf<Video?>(null)

    /** Video that should take focus the next time it's shown (one-shot). */
    var pendingFocus by mutableStateOf<String?>(null)
    /** Pre-composes the next shelf and its first cards while idle, so moving down doesn't stutter. */
    @OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
    val list = LazyListState(prefetchStrategy = androidx.compose.foundation.lazy.LazyListPrefetchStrategy(nestedPrefetchItemCount = 4))
    private var job: Job? = null

    /** Set once the viewer moves away from the first video, so late-arriving rows don't move focus. */
    var userMoved = false
    var firstUrl: String? = null

    fun refresh() {
        job?.cancel()
        pendingFocus = null
        list.requestScrollToItem(0)
        rows = Load.Loading
        featured = null
        userMoved = false
        firstUrl = null
        job = scope.launch {
            var first = true
            runCatching {
                YouTube.homeRows(refresh = true).collect { list ->
                    rows = Load.Ready(list)
                    val v = list.first().videos.first()
                    // A row that belongs higher up (e.g. Recommended) arrived later: show it and focus its first video.
                    if (first || (!userMoved && v.url != firstUrl)) {
                        firstUrl = v.url
                        pendingFocus = v.url
                        featured = v
                        this@HomeModel.list.requestScrollToItem(0)
                    }
                    first = false
                }
            }.onFailure {
                if (it is kotlinx.coroutines.CancellationException) throw it
                rows = Load.Failed(it.message ?: it.toString())
            }
            if (rows is Load.Loading) rows = Load.Failed("No videos could be loaded. Check your internet connection.")
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun HomeScreen(model: HomeModel, onSearch: () -> Unit, onVoice: () -> Unit) {
    val nav = LocalNav.current
    val consumed = { model.pendingFocus = null }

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
                modifier = Modifier.fillMaxWidth(.43f).height(36.dp)) {
                Row(Modifier.fillMaxHeight().padding(horizontal = 15.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Tab.Search.icon, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(10.dp))
                    Text("Search", fontSize = 15.sp)
                }
            }
        }
        UpdateStrip()
        CompositionLocalProvider(LocalFocusedVideo provides { v: Video -> focused = v }) {
            BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
            // Follow the animated rail width, including intermediate frames during expansion.
            val available = maxWidth - ContentStart
            LazyColumn(
                state = model.list,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 6.dp, bottom = 300.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                when (val r = model.rows) {
                    Load.Loading -> item("loading") { LoadingBox() }
                    is Load.Failed -> item("failed") { LoadingBox("Couldn't load videos: ${r.message}") }
                    is Load.Ready -> {
                        val targetRow = r.value.indexOfFirst { row -> row.videos.any { it.url == model.pendingFocus } }
                        r.value.forEachIndexed { i, row ->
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
