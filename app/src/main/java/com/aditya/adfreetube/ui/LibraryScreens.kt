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
import com.aditya.adfreetube.data.FeedSettings
import com.aditya.adfreetube.data.FeedOptions
import com.aditya.adfreetube.data.feedCategories
import com.aditya.adfreetube.data.Playlist
import com.aditya.adfreetube.data.PlaylistPage
import com.aditya.adfreetube.data.Video
import com.aditya.adfreetube.data.YouTube
import com.aditya.adfreetube.data.formatCount

// ------------------------------------------------------------------ Shorts tab

@Composable
fun ShortsTab(feed: ShortsFeed, scope: kotlinx.coroutines.CoroutineScope) {
    val nav = LocalNav.current
    var focusUrl by remember(feed) { mutableStateOf(FocusMemory.take("shorts")) }
    val focusIndex = remember(feed) { feed.items.indexOfFirst { it.url == focusUrl } }
    val state = androidx.compose.foundation.lazy.rememberLazyListState(if (focusIndex >= 5) 1 + focusIndex / 5 else 0)
    LaunchedEffect(feed) {
        if (feed.items.isEmpty()) feed.loadMore(scope)
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        state = state,
        contentPadding = PaddingValues(top = 24.dp, bottom = 300.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        item("title") { SectionTitle("Shorts") }
        if (feed.items.isEmpty()) {
            item { LoadingBox(if (feed.unavailable) "Couldn't load Shorts. Reopen Shorts to retry." else null) }
        } else {
            videoGrid(
                feed.items,
                onOpen = { v ->
                    FocusMemory.put("shorts", v.url)
                    nav.shorts(feed.items, feed.items.indexOf(v))
                },
                focusUrl = focusUrl ?: feed.items.firstOrNull()?.url,
                onFocusConsumed = { focusUrl = "" },
                shorts = true,
                onNearEnd = { feed.loadMore(scope) },
                loadingMore = feed.loading,
            )
        }
    }
}

// ------------------------------------------------------------------ Subscriptions

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SubscriptionsScreen() {
    val subs = History.subscriptions.toList()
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
    ExploreScreen("Subscriptions")
}

// ------------------------------------------------------------------ Settings

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SettingsScreen() {
    val options = FeedSettings.options
    var reset by remember { mutableStateOf(false) }
    var quality by remember { mutableStateOf(History.preferredQuality) }
    var sponsor by remember { mutableStateOf(History.sponsorBlock) }
    var autoplay by remember { mutableStateOf(History.autoplay) }
    var captions by remember { mutableStateOf(History.captions) }
    var cleared by remember { mutableStateOf(false) }
    var speed by remember { mutableStateOf(History.defaultSpeed) }
    var seek by remember { mutableStateOf(History.seekSeconds) }
    var resume by remember { mutableStateOf(History.resume) }
    var audio by remember { mutableStateOf(History.audioLanguage) }
    var codec by remember { mutableStateOf(History.codec) }
    var pauseWatch by remember { mutableStateOf(History.pauseWatch) }
    var pauseSearch by remember { mutableStateOf(History.pauseSearch) }
    var confirm by remember { mutableStateOf("") }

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
        item { DisplaySettings() }
        item { SectionTitle("Content") }
        item {
            Setting("Content region", "Explore and Home use ${options.country} for regional results.") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(FeedOptions.regions.keys.toList()) { code ->
                        Pill(FeedOptions.regions.getValue(code), code == options.region, { FeedSettings.update(options.copy(region = code)) })
                    }
                }
            }
        }
        item {
            Setting("Preferred language", "Boost results in this language when available.") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf("Auto", "Hindi", "English", "Tamil", "Telugu", "Bengali", "Marathi", "Punjabi", "Malayalam", "Kannada")) { lang ->
                        Pill(lang, lang == options.language, { FeedSettings.update(options.copy(language = lang)) })
                    }
                }
            }
        }
        item {
            Setting("Preferred topics", "Choose topics to move them higher on Home.") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(feedCategories) { topic ->
                        val selected = topic in options.topics
                        Pill(if (selected) "✓ $topic" else topic, selected, {
                            FeedSettings.update(options.copy(topics = if (selected) options.topics - topic else options.topics + topic))
                        })
                    }
                }
            }
        }
        listOf("Home" to options.home, "Explore" to options.explore, "Subscriptions" to options.subscriptions).forEach { (name, value) ->
            item("refresh-$name") {
                Setting("$name refresh", "Check every $value minutes. Refresh manually anytime.") {
                    listOf(5, 10, 15, 30, 60).forEach { n ->
                        Pill("$n min", value == n, { FeedSettings.update(when (name) {
                            "Home" -> options.copy(home = n)
                            "Explore" -> options.copy(explore = n)
                            else -> options.copy(subscriptions = n)
                        }) })
                    }
                }
            }
        }
        item {
            Setting("Recommendations", "Forget past signals, dislikes and hidden channels. Keep your library and subscriptions.") {
                Pill(if (reset) "Recommendation history cleared" else "Clear recommendation history", false,
                    { FeedSettings.reset(); reset = true })
            }
        }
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
        item { SectionTitle("Playback") }
        item {
            Setting("Video quality", "Auto uses screen size. Available formats depend on the video and player.") {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(listOf(0, 2160, 1440, 1080, 720, 480, 360, 240, 144)) { q ->
                        Pill(if (q == 0) "Auto" else "${q}p", selected = q == quality, onClick = { quality = q; History.preferredQuality = q })
                    }
                }
            }
        }
        item { Setting("Playback speed", "Default for new videos") {
            listOf(.5f, .75f, 1f, 1.25f, 1.5f, 1.75f, 2f).forEach { s -> Pill("$s×", speed == s, { speed = s; History.defaultSpeed = s }) }
        } }
        item { Setting("Seek interval", "Skip forward or backward") {
            listOf(5, 10, 15, 30).forEach { n -> Pill("${n}s", seek == n, { seek = n; History.seekSeconds = n }) }
        } }
        item { Setting("Resume playback", "Continue from saved positions") {
            Pill("On", resume, { resume = true; History.resume = true })
            Pill("Off", !resume, { resume = false; History.resume = false })
        } }
        item { Setting("Audio language", "Use the original if the selected language is unavailable") {
            mapOf("Original" to "Original", "hi" to "Hindi", "en" to "English", "ta" to "Tamil", "te" to "Telugu").forEach { (code, label) ->
                Pill(label, audio == code, { audio = code; History.audioLanguage = code })
            }
        } }
        item { Setting("Video codec", "Preferred format at the selected resolution, when supported") {
            listOf("Auto", "H.264", "VP9").forEach { name -> Pill(name, codec == name, { codec = name; History.codec = name }) }
        } }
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
            Setting("Privacy", if (History.guest) "Guest: watch and search history paused" else "Control local history for this profile") {
                if (!History.guest) {
                    Pill(if (pauseWatch) "Resume watch history" else "Pause watch history", pauseWatch, { pauseWatch = !pauseWatch; History.pauseWatch = pauseWatch })
                    Pill(if (pauseSearch) "Resume search history" else "Pause search history", pauseSearch, { pauseSearch = !pauseSearch; History.pauseSearch = pauseSearch })
                }
            }
        }
        item { Setting("Clear activity", "Clearing watch history also clears resume positions and resets recommendations.") {
            Pill(if (confirm == "watch") "Confirm deletion" else if (cleared) "History cleared" else "Clear watch history", false, {
                if (confirm == "watch") { History.clearHistory(); cleared = true; confirm = "" } else confirm = "watch"
            })
            Pill(if (confirm == "search") "Confirm deletion" else "Clear search history", false, {
                if (confirm == "search") { History.clearSearch(); confirm = "" } else confirm = "search"
            })
        } }
        if (FeedSettings.blocked.isNotEmpty()) item { Setting("Hidden channels", "Select a channel to include it again") {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(FeedSettings.blocked.toList()) { key -> Pill(History.watched().firstOrNull { it.channelUrl == key }?.channel ?: key.substringAfterLast('/'), false, { FeedSettings.unblock(key) }) }
            }
        } }
        item { Diagnostics() }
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
    var channelHome by remember { mutableStateOf(focusUrl == null) }
    val firstTab = remember { FocusRequester() }

    LaunchedEffect(url) {
        page = runCatching { YouTube.channel(url) }
            .fold({ Load.Ready(it) }, { Load.Failed(it.message ?: it.toString()) })
        (page as? Load.Ready)?.value?.let { p ->
            val previous = FocusMemory.take("channel-tab:$url")
            tab = p.tabs.firstOrNull { it.name == previous } ?: p.tabs.firstOrNull { it.name == "Videos" } ?: p.tabs.firstOrNull()
            if (tab?.name != "Videos") channelHome = false
            if (tab == null) tabContent.value = Load.Failed("No public videos or playlists")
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
    LaunchedEffect(tabContent.value, channelHome) {
        if (tabContent.value is Load.Ready && channelHome) runCatching { firstTab.requestFocus() }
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
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(c.channel.name, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, false))
                                if (c.verified) Icon(YtIcons.Verified, "Verified", tint = SubText, modifier = Modifier.padding(start = 8.dp).size(18.dp))
                            }
                            url.substringAfter("/@", "").substringBefore('/').substringBefore('?').takeIf { it.isNotBlank() }?.let {
                                Text("@$it", color = SubText, fontSize = 13.sp)
                            }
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
                        if (c.tabs.any { it.name == "Videos" }) Pill("Home", channelHome, {
                            channelHome = true; tab = c.tabs.first { it.name == "Videos" }; focusUrl = null
                        }, Modifier.focusRequester(firstTab))
                        c.tabs.forEachIndexed { i, t ->
                            Pill(
                                t.name, selected = !channelHome && t == tab, onClick = { channelHome = false; tab = t; focusUrl = null },
                                modifier = if (i == 0 && c.tabs.none { it.name == "Videos" }) Modifier.focusRequester(firstTab) else Modifier,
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
                        if (channelHome && t?.name == "Videos" && videos.isNotEmpty()) {
                            item("latest") { Shelf("Latest uploads", videos, { nav.open(it, videos) }) }
                            val popular = videos.filter { it.views >= 0 }.sortedByDescending { it.views }
                            if (popular.isNotEmpty()) item("popular") { Shelf("Popular among recent uploads", popular, { nav.open(it, popular) }) }
                        } else if (playlists.isNotEmpty()) {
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
