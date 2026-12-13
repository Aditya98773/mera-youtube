package com.aditya.adfreetube.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.aditya.adfreetube.data.ChannelPage
import com.aditya.adfreetube.data.ChannelTab
import com.aditya.adfreetube.data.History
import com.aditya.adfreetube.data.Playlist
import com.aditya.adfreetube.data.PlaylistPage
import com.aditya.adfreetube.data.Video
import com.aditya.adfreetube.data.YouTube
import com.aditya.adfreetube.data.formatCount

// ------------------------------------------------------------------ Shorts tab

@Composable
fun ShortsTab() {
    val nav = LocalNav.current
    var feed by remember { mutableStateOf<Load<List<Video>>>(Load.Loading) }
    var focusUrl by remember { mutableStateOf(FocusMemory.take("shorts")) }
    LaunchedEffect(Unit) {
        feed = runCatching { YouTube.shortsFeed() }.fold({ Load.Ready(it) }, { Load.Failed(it.message ?: it.toString()) })
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 24.dp, bottom = 300.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        item("title") { SectionTitle("Shorts") }
        when (val f = feed) {
            Load.Loading -> item { LoadingBox() }
            is Load.Failed -> item { LoadingBox("Couldn't load Shorts: ${f.message}") }
            is Load.Ready -> videoGrid(
                f.value,
                onOpen = { v ->
                    FocusMemory.put("shorts", v.url)
                    nav.shorts(f.value, f.value.indexOf(v))
                },
                focusUrl = focusUrl ?: f.value.firstOrNull()?.url,
                onFocusConsumed = { focusUrl = "" },
                shorts = true,
            )
        }
    }
}

// ------------------------------------------------------------------ Subscriptions

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SubscriptionsScreen() {
    val nav = LocalNav.current
    var feed by remember { mutableStateOf<Load<List<Video>>>(Load.Loading) }
    var focusUrl by remember { mutableStateOf(FocusMemory.take("subs")) }
    val subs = History.subscriptions.toList()
    LaunchedEffect(subs.size) {
        feed = runCatching { YouTube.subscriptionFeed() }
            .fold({ Load.Ready(it) }, { Load.Failed(it.message ?: it.toString()) })
    }
    if (subs.isEmpty()) {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
            Text(
                "No subscriptions yet",
                color = BrandText, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = ContentStart, bottom = 6.dp),
            )
            Text(
                "Press Subscribe on any video or channel, or bring in all your YouTube subscriptions at once:",
                color = SubText, fontSize = 13.sp, modifier = Modifier.padding(start = ContentStart, bottom = 14.dp),
            )
            PhonePageCard("Import your YouTube subscriptions")
        }
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 24.dp, bottom = 300.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        item("channels") {
            HorizontalPivot {
                LazyRow(
                    
                    contentPadding = PaddingValues(start = ContentStart, end = 32.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(subs, key = { it.url }) { ch -> ChannelBubble(ch, onClick = { nav.channel(ch.url) }) }
                }
            }
        }
        item("latest") { SectionTitle("Latest") }
        when (val f = feed) {
            Load.Loading -> item { LoadingBox() }
            is Load.Failed -> item { LoadingBox("Couldn't load feed: ${f.message}") }
            is Load.Ready -> videoGrid(
                f.value.take(120),
                { FocusMemory.put("subs", it.url); nav.open(it) },
                focusUrl, { focusUrl = null },
            )
        }
    }
}

// ------------------------------------------------------------------ Library

@Composable
fun LibraryScreen() {
    val nav = LocalNav.current
    val history = History.history.items.toList()
    val later = History.watchLater.items.toList()
    val liked = History.liked.items.toList()
    val playlists = History.savedPlaylists.toList()
    val mine = History.myPlaylists.toList()

    if (history.isEmpty() && later.isEmpty() && liked.isEmpty() && playlists.isEmpty() && mine.isEmpty()) {
        CenterMessage("Your history, Watch later, liked videos and playlists will show up here.\nHold OK on any video to save it to a playlist.")
        return
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 24.dp, bottom = 300.dp),
        verticalArrangement = Arrangement.spacedBy(26.dp),
    ) {
        if (history.isNotEmpty()) item("history") {
            Shelf("History", history.filterNot { it.isShort }, onOpen = { nav.open(it) })
        }
        if (mine.isNotEmpty()) item("mine") {
            GenericShelf("Your playlists", mine, key = { it.id }) { p ->
                PlaylistCard(
                    com.aditya.adfreetube.data.Playlist("my:" + p.id, p.name, "Your playlist", p.videos.firstOrNull()?.thumbnail, p.videos.size.toLong()),
                    onClick = { nav.myPlaylist(p.id) },
                )
            }
        }
        if (later.isNotEmpty()) item("later") {
            Shelf("Watch later", later, onOpen = { v -> nav.play(v, later.dropWhile { it.url != v.url }.drop(1)) })
        }
        if (liked.isNotEmpty()) item("liked") {
            Shelf("Liked videos", liked, onOpen = { v -> nav.open(v, liked) })
        }
        if (playlists.isNotEmpty()) item("playlists") {
            GenericShelf("Saved playlists", playlists, key = { it.url }) { p -> PlaylistCard(p, onClick = { nav.playlist(p.url) }) }
        }
        val shorts = history.filter { it.isShort }
        if (shorts.isNotEmpty()) item("shorts") {
            Shelf("Shorts you watched", shorts, onOpen = { nav.open(it, shorts) }, shorts = true)
        }
    }
}

// ------------------------------------------------------------------ Settings

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SettingsScreen() {
    var quality by remember { mutableStateOf(History.preferredQuality) }
    var sponsor by remember { mutableStateOf(History.sponsorBlock) }
    var autoplay by remember { mutableStateOf(History.autoplay) }
    var captions by remember { mutableStateOf(History.captions) }
    var cleared by remember { mutableStateOf(false) }

    @Composable
    fun Setting(title: String, subtitle: String, content: @Composable () -> Unit) {
        Column(Modifier.padding(start = ContentStart, end = 32.dp)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
            Text(subtitle, fontSize = 12.sp, color = SubText, modifier = Modifier.padding(bottom = 10.dp))
            Row(Modifier.focusRestorer(), horizontalArrangement = Arrangement.spacedBy(10.dp)) { content() }
        }
    }

    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 28.dp, bottom = 300.dp),
        verticalArrangement = Arrangement.spacedBy(28.dp),
    ) {
        item { SectionTitle("Settings") }
        item {
            Column(Modifier.padding(start = ContentStart, end = 32.dp)) {
                Text("Profiles", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
                Text("Each person gets their own Home, history, subscriptions and playlists", fontSize = 12.sp, color = SubText, modifier = Modifier.padding(bottom = 10.dp))
                ProfilesSettings()
            }
        }
        item { PhonePageCard("Phone: send videos & import subscriptions", qrSize = 120.dp) }
        item { CastSettings() }
        item { UpdateSettings() }
        item {
            Setting("Video quality", "Highest quality to play by default") {
                listOf(2160, 1440, 1080, 720, 480, 360).forEach { q ->
                    Pill("${q}p", selected = q == quality, onClick = { quality = q; History.preferredQuality = q })
                }
            }
        }
        item {
            Setting("SponsorBlock", "Automatically skip sponsors, self-promotion, intros and outros") {
                Pill("On", sponsor, { sponsor = true; History.sponsorBlock = true })
                Pill("Off", !sponsor, { sponsor = false; History.sponsorBlock = false })
            }
        }
        item {
            Setting("Autoplay", "Play the next video automatically when one ends") {
                Pill("On", autoplay, { autoplay = true; History.autoplay = true })
                Pill("Off", !autoplay, { autoplay = false; History.autoplay = false })
            }
        }
        item {
            Setting("Captions", "Show captions by default when available") {
                Pill("On", captions, { captions = true; History.captions = true })
                Pill("Off", !captions, { captions = false; History.captions = false })
            }
        }
        item {
            Setting("Privacy", "Watch history and searches are stored only on this TV") {
                Pill(if (cleared) "History cleared" else "Clear watch & search history", false, {
                    History.clearHistory(); cleared = true
                })
            }
        }
    }
}

// ------------------------------------------------------------------ Channel page

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ChannelScreen(url: String) {
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf<Load<ChannelPage>>(Load.Loading) }
    var tab by remember { mutableStateOf<ChannelTab?>(null) }
    val tabContent = remember { mutableStateOf<Load<PagedList<Any>>>(Load.Loading) }
    var focusUrl by remember { mutableStateOf(FocusMemory.take("channel:$url")) }
    val firstTab = remember { FocusRequester() }

    LaunchedEffect(url) {
        page = runCatching { YouTube.channel(url) }
            .fold({ Load.Ready(it) }, { Load.Failed(it.message ?: it.toString()) })
        (page as? Load.Ready)?.value?.let { p ->
            tab = p.tabs.firstOrNull { it.name == FocusMemory.take("channel-tab:$url") } ?: p.tabs.firstOrNull()
        }
    }
    LaunchedEffect(tab) {
        val p = (page as? Load.Ready)?.value ?: return@LaunchedEffect
        val t = tab ?: return@LaunchedEffect
        tabContent.value = Load.Loading
        tabContent.value = runCatching { YouTube.channelTab(p, t) }.fold(
            { Load.Ready(PagedList(it) { x -> (x as? Video)?.url ?: (x as Playlist).url }) },
            { Load.Failed(it.message ?: it.toString()) },
        )
    }

    when (val p = page) {
        Load.Loading -> Spinner(Modifier.fillMaxSize())
        is Load.Failed -> CenterMessage("Couldn't load channel: ${p.message}")
        is Load.Ready -> {
            val c = p.value
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 300.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                item("banner") {
                    Box(Modifier.fillMaxWidth().height(120.dp).background(Chip)) {
                        AsyncImage(c.banner, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    }
                }
                item("header") {
                    Row(Modifier.padding(start = ContentStart, end = 32.dp), verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(
                            c.channel.avatar, null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.size(80.dp).clip(CircleShape).background(Chip),
                        )
                        Spacer(Modifier.width(18.dp))
                        Column(Modifier.weight(1f)) {
                            Text(c.channel.name, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            if (c.channel.subscribers >= 0) {
                                Text("${formatCount(c.channel.subscribers)} subscribers", fontSize = 13.sp, color = SubText)
                            }
                            c.description?.takeIf { it.isNotBlank() }?.let {
                                Text(it, fontSize = 12.sp, color = SubText, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 4.dp))
                            }
                        }
                        Spacer(Modifier.width(16.dp))
                        SubscribeButton(c.channel)
                    }
                }
                item("tabs") {
                    Row(
                        Modifier.padding(start = ContentStart).focusRestorer(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        c.tabs.forEachIndexed { i, t ->
                            Pill(
                                t.name, selected = t == tab, onClick = { tab = t; focusUrl = null },
                                modifier = if (i == 0) Modifier.focusRequester(firstTab) else Modifier,
                            )
                        }
                    }
                }
                when (val tc = tabContent.value) {
                    Load.Loading -> item("loading") { LoadingBox() }
                    is Load.Failed -> item("failed") { LoadingBox("Couldn't load: ${tc.message}") }
                    is Load.Ready -> {
                        val list = tc.value
                        val videos = list.items.filterIsInstance<Video>()
                        val playlists = list.items.filterIsInstance<Playlist>()
                        val t = tab
                        if (playlists.isNotEmpty()) {
                            playlistGrid(playlists, { nav.playlist(it.url) }, keyPrefix = "cpl-${t?.name}-")
                        } else {
                            videoGrid(
                                videos,
                                onOpen = { v ->
                                    FocusMemory.put("channel:$url", v.url)
                                    t?.let { FocusMemory.put("channel-tab:$url", it.name) }
                                    if (v.isShort) nav.open(v, videos) else nav.play(v, videos.dropWhile { it.url != v.url }.drop(1))
                                },
                                focusUrl = focusUrl ?: videos.firstOrNull()?.url,
                                onFocusConsumed = { focusUrl = "" },
                                shorts = t?.name == "Shorts",
                                onNearEnd = { list.loadMore(scope) },
                                loadingMore = list.loading,
                                keyPrefix = "ctab-${t?.name}-",
                            )
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Playlist page

@Composable
fun PlaylistScreen(url: String) {
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf<Load<Pair<PlaylistPage, PagedList<Video>>>>(Load.Loading) }
    var focusUrl by remember { mutableStateOf(FocusMemory.take("playlist:$url")) }
    val playAll = remember { FocusRequester() }

    LaunchedEffect(url) {
        page = runCatching { YouTube.playlist(url) }
            .fold({ Load.Ready(it to PagedList(it.videos) { v -> v.url }) }, { Load.Failed(it.message ?: it.toString()) })
        if (focusUrl == null) runCatching { playAll.requestFocus() }
    }

    when (val p = page) {
        Load.Loading -> Spinner(Modifier.fillMaxSize())
        is Load.Failed -> CenterMessage("Couldn't load playlist: ${p.message}")
        is Load.Ready -> {
            val (info, list) = p.value
            val pl = info.playlist
            val videos = list.items
            LazyColumn(
                Modifier.fillMaxSize(),
                contentPadding = PaddingValues(top = 28.dp, bottom = 300.dp),
                verticalArrangement = Arrangement.spacedBy(22.dp),
            ) {
                item("header") {
                    Row(Modifier.padding(start = ContentStart, end = 32.dp), verticalAlignment = Alignment.CenterVertically) {
                        AsyncImage(
                            pl.thumbnail, null, contentScale = ContentScale.Crop,
                            modifier = Modifier.width(240.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)).background(Chip),
                        )
                        Spacer(Modifier.width(22.dp))
                        Column(Modifier.weight(1f)) {
                            Text(pl.title, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOf(pl.channel, if (pl.count >= 0) "${pl.count} videos" else "").filter { it.isNotBlank() }.joinToString(" • "),
                                fontSize = 13.sp, color = SubText, modifier = Modifier.padding(top = 4.dp, bottom = 14.dp),
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                Surface(
                                    onClick = { videos.firstOrNull()?.let { nav.play(it, videos.drop(1)) } },
                                    modifier = Modifier.focusRequester(playAll),
                                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(20.dp)),
                                    colors = ClickableSurfaceDefaults.colors(
                                        containerColor = Color.White, contentColor = Color.Black,
                                        focusedContainerColor = YtRed, focusedContentColor = Color.White,
                                    ),
                                ) {
                                    Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(20.dp))
                                        Spacer(Modifier.width(6.dp))
                                        Text("Play all", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                                Pill(if (History.isSaved(pl)) "Saved ✓" else "Save playlist", false, { History.togglePlaylist(pl) })
                            }
                        }
                    }
                }
                videoGrid(
                    videos,
                    onOpen = { v ->
                        FocusMemory.put("playlist:$url", v.url)
                        nav.play(v, videos.dropWhile { it.url != v.url }.drop(1))
                    },
                    focusUrl = focusUrl,
                    onFocusConsumed = { focusUrl = null },
                    onNearEnd = { list.loadMore(scope) },
                    loadingMore = list.loading,
                    keyPrefix = "pl-",
                )
            }
        }
    }
}
