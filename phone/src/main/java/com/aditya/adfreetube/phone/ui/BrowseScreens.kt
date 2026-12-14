package com.aditya.adfreetube.phone.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.NorthWest
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.aditya.adfreetube.data.Channel
import com.aditya.adfreetube.data.ChannelPage
import com.aditya.adfreetube.data.ChannelTab
import com.aditya.adfreetube.data.History
import com.aditya.adfreetube.data.Playlist
import com.aditya.adfreetube.data.PlaylistPage
import com.aditya.adfreetube.data.Video
import com.aditya.adfreetube.data.YouTube
import com.aditya.adfreetube.data.formatCount
import com.aditya.adfreetube.phone.Downloads
import com.aditya.adfreetube.phone.PlayerHolder
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ------------------------------------------------------------------ Search

class SearchModel {
    var query by mutableStateOf("")
    var shown by mutableStateOf("")
    var results by mutableStateOf<Load<Triple<PagedList<Video>, List<Channel>, List<Playlist>>>?>(null)
    var suggestions by mutableStateOf<List<String>>(emptyList())
}

@Composable
fun SearchScreen(model: SearchModel, onBack: () -> Unit) {
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    fun run(q: String) {
        val query = q.trim().ifEmpty { return }
        model.query = query
        model.shown = query
        model.suggestions = emptyList()
        keyboard?.hide()
        History.addSearch(query)
        model.results = Load.Loading
        scope.launch {
            model.results = runCatching { YouTube.searchAll(query) }
                .fold({ Load.Ready(Triple(PagedList(it.videos) { v -> v.url }, it.channels, it.playlists)) }, { Load.Failed(it.message ?: it.toString()) })
        }
    }
    LaunchedEffect(model.query) {
        if (model.query.isBlank() || model.query == model.shown) { model.suggestions = emptyList(); return@LaunchedEffect }
        delay(200)
        model.suggestions = YouTube.suggestions(model.query).take(10)
    }
    LaunchedEffect(Unit) { if (model.results == null) runCatching { focus.requestFocus() } }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
            TextField(
                value = model.query, onValueChange = { model.query = it },
                placeholder = { Text("Search Mera Youtube") }, singleLine = true,
                shape = RoundedCornerShape(24.dp),
                colors = TextFieldDefaults.colors(
                    focusedIndicatorColor = Color.Transparent, unfocusedIndicatorColor = Color.Transparent,
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant, unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                ),
                trailingIcon = { if (model.query.isNotEmpty()) IconButton(onClick = { model.query = "" }) { Icon(Icons.Default.Close, "Clear") } },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = { run(model.query) }),
                modifier = Modifier.weight(1f).height(52.dp).focusRequester(focus),
            )
            IconButton(onClick = { run(model.query) }) { Icon(Icons.Default.Search, "Search") }
        }
        val showSuggestions = model.suggestions.isNotEmpty() || (model.query.isBlank() && model.results == null)
        if (showSuggestions) {
            val list = model.suggestions.ifEmpty { History.recentSearches() }
            LazyColumn {
                items(list) { s ->
                    Row(Modifier.fillMaxWidth().clickable { run(s) }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (model.suggestions.isEmpty()) Icons.Default.History else Icons.Default.Search, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(Modifier.width(16.dp))
                        Text(s, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Icon(Icons.Default.NorthWest, "Use", tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.clickable { model.query = "$s " })
                    }
                }
            }
            return@Column
        }
        when (val r = model.results) {
            null -> {}
            Load.Loading -> LoadingBox()
            is Load.Failed -> LoadingBox("Search failed: ${r.message}")
            is Load.Ready -> {
                val (videos, channels, playlists) = r.value
                LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                    if (channels.isNotEmpty()) item("ch") {
                        LazyRow(contentPadding = PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(channels, key = { it.url }) { c -> ChannelAvatar(c, onClick = { nav.channel(c.url) }) }
                        }
                    }
                    items(videos.items.take(3), key = { "v0" + it.url }) { v -> VideoFeedItem(v) { nav.openVideo(v, videos.items) } }
                    if (playlists.isNotEmpty()) {
                        item("plh") { SectionHeader("Playlists") }
                        items(playlists.take(3), key = { it.url }) { p -> PlaylistListItem(p) { nav.playlist(p.url) } }
                    }
                    items(videos.items.drop(3), key = { "v1" + it.url }) { v -> VideoFeedItem(v) { nav.openVideo(v, videos.items) } }
                    item("more") {
                        LaunchedEffect(videos.items.size) { videos.loadMore(scope) }
                        if (videos.loading) LoadingBox(height = 80.dp)
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Subscriptions

@Composable
fun SubscriptionsScreen(contentPadding: PaddingValues, onImport: () -> Unit) {
    val nav = LocalNav.current
    var feed by remember { mutableStateOf<Load<List<Video>>>(Load.Loading) }
    val subs = History.subscriptions.toList()
    LaunchedEffect(subs.size, History.generation) {
        feed = runCatching { YouTube.subscriptionFeed() }.fold({ Load.Ready(it) }, { Load.Failed(it.message ?: it.toString()) })
    }
    if (subs.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text("No subscriptions yet", fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("Subscribe to channels, sync with your TV, or import all your YouTube subscriptions from Google Takeout.", color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 10.dp))
            Button(onClick = onImport, colors = ButtonDefaults.buttonColors(containerColor = BrandRed)) { Text("Import subscriptions") }
        }
        return
    }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        item("channels") {
            LazyRow(contentPadding = PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                items(subs, key = { it.url }) { c -> ChannelAvatar(c, onClick = { nav.channel(c.url) }, size = 56.dp) }
            }
        }
        when (val f = feed) {
            Load.Loading -> item { LoadingBox() }
            is Load.Failed -> item { LoadingBox("Couldn't load feed: ${f.message}") }
            is Load.Ready -> items(f.value.take(150), key = { it.url }) { v -> VideoFeedItem(v) { nav.openVideo(v) } }
        }
    }
}

// ------------------------------------------------------------------ Library ("You")

@Composable
fun LibraryScreen(contentPadding: PaddingValues) {
    val nav = LocalNav.current
    val history = History.history.items.filterNot { it.isShort }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
        if (history.isNotEmpty()) item("history") {
            VideoShelf("History", history.take(30)) { nav.openVideo(it) }
        }
        item("links") {
            Column {
                LibraryLink(Icons.Default.Download, "Downloads", "${Downloads.items.count { it.done }} videos") { nav.open("downloads") }
                LibraryLink(Icons.Default.WatchLater, "Watch later", "${History.watchLater.items.size} videos") { nav.open("list:watch_later") }
                LibraryLink(Icons.Default.ThumbUp, "Liked videos", "${History.liked.items.size} videos") { nav.open("list:liked") }
                LibraryLink(Icons.Default.History, "Full history", "${History.history.items.size} videos") { nav.open("list:history") }
            }
        }
        if (History.myPlaylists.isNotEmpty()) {
            item("myh") { SectionHeader("Your playlists", Modifier.padding(top = 12.dp)) }
            items(History.myPlaylists.toList(), key = { "my" + it.id }) { p ->
                PlaylistListItem(Playlist("my:" + p.id, p.name, "Your playlist", p.videos.firstOrNull()?.thumbnail, p.videos.size.toLong())) { nav.myPlaylist(p.id) }
            }
        }
        if (History.savedPlaylists.isNotEmpty()) {
            item("svh") { SectionHeader("Saved playlists", Modifier.padding(top = 12.dp)) }
            items(History.savedPlaylists.toList(), key = { "sv" + it.url }) { p -> PlaylistListItem(p) { nav.playlist(p.url) } }
        }
    }
}

@Composable
private fun LibraryLink(icon: ImageVector, title: String, sub: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null)
        Spacer(Modifier.width(20.dp))
        Column {
            Text(title, fontSize = 15.sp)
            Text(sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Watch later / Liked / History as a list. */
@Composable
fun VideoListScreen(key: String, onBack: () -> Unit) {
    val nav = LocalNav.current
    val (title, list) = when (key) {
        "watch_later" -> "Watch later" to History.watchLater
        "liked" -> "Liked videos" to History.liked
        else -> "History" to History.history
    }
    val videos = list.items.toList()
    Column(Modifier.fillMaxSize()) {
        TopBar(title, onBack) {
            if (videos.isNotEmpty()) IconButton(onClick = { nav.play(videos.first(), videos.drop(1)) }) { Icon(Icons.Default.PlayArrow, "Play all") }
        }
        if (videos.isEmpty()) { CenterMessage("Nothing here yet"); return@Column }
        LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
            items(videos, key = { it.url }) { v ->
                VideoListItem(v, onClick = { if (key == "history") nav.openVideo(v) else nav.play(v, videos.dropWhile { it.url != v.url }.drop(1)) }) {
                    IconButton(onClick = { list.remove(v.url) }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Default.Close, "Remove", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun DownloadsScreen(onBack: () -> Unit) {
    Column(Modifier.fillMaxSize()) {
        TopBar("Downloads", onBack)
        val items = Downloads.items.toList()
        if (items.isEmpty()) {
            CenterMessage("Downloaded videos show up here.\nTap Download under any video to save it for offline viewing.")
            return@Column
        }
        Text(
            "Used: " + Downloads.formatSize(items.sumOf { it.doneBytes }), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        )
        LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
            items(items, key = { it.id }) { d ->
                Column {
                    VideoListItem(d.video.copy(channel = d.video.channel + if (d.audioOnly) "  •  Audio" else "  •  ${d.height}p"), onClick = {
                        if (d.done) PlayerHolder.playOffline(d)
                    }) {
                        Row {
                            if (d.state == Downloads.State.Failed) IconButton(onClick = { Downloads.retry(d) }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Default.Refresh, "Retry", modifier = Modifier.size(18.dp))
                            }
                            IconButton(onClick = { Downloads.remove(d) }, modifier = Modifier.size(36.dp)) {
                                Icon(Icons.Default.Delete, "Delete", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                    when (d.state) {
                        Downloads.State.Downloading -> LinearProgressIndicator(progress = { d.progress }, color = BrandRed,
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp))
                        Downloads.State.Queued -> Text("Waiting…", fontSize = 12.sp, modifier = Modifier.padding(start = 190.dp))
                        Downloads.State.Failed -> Text("Failed: ${d.error}", fontSize = 12.sp, color = BrandRed, modifier = Modifier.padding(start = 190.dp, end = 12.dp))
                        Downloads.State.Done -> Text(Downloads.formatSize(d.totalBytes), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(start = 190.dp))
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Channel

@Composable
fun ChannelScreen(url: String, onBack: () -> Unit) {
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf<Load<ChannelPage>>(Load.Loading) }
    var tab by remember { mutableStateOf<ChannelTab?>(null) }
    var content by remember { mutableStateOf<Load<PagedList<Any>>>(Load.Loading) }
    LaunchedEffect(url) {
        page = runCatching { YouTube.channel(url) }.fold({ Load.Ready(it) }, { Load.Failed(it.message ?: it.toString()) })
        tab = (page as? Load.Ready)?.value?.tabs?.firstOrNull()
    }
    LaunchedEffect(tab) {
        val p = (page as? Load.Ready)?.value ?: return@LaunchedEffect
        val t = tab ?: return@LaunchedEffect
        content = Load.Loading
        content = runCatching { YouTube.channelTab(p, t) }.fold({ Load.Ready(PagedList(it) { x -> (x as? Video)?.url ?: (x as Playlist).url }) }, { Load.Failed(it.message ?: it.toString()) })
    }
    Column(Modifier.fillMaxSize()) {
        TopBar((page as? Load.Ready)?.value?.channel?.name ?: "", onBack)
        when (val p = page) {
            Load.Loading -> LoadingBox()
            is Load.Failed -> LoadingBox("Couldn't load channel: ${p.message}")
            is Load.Ready -> {
                val c = p.value
                LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
                    item("banner") {
                        if (c.banner != null) AsyncImage(c.banner, null, contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxWidth().aspectRatio(5f).padding(horizontal = 12.dp).clip(RoundedCornerShape(12.dp)))
                    }
                    item("head") {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            AsyncImage(c.channel.avatar, null, contentScale = ContentScale.Crop, modifier = Modifier.size(72.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant))
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) {
                                Text(c.channel.name, fontSize = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2)
                                if (c.channel.subscribers >= 0) Text("${formatCount(c.channel.subscribers)} subscribers", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Box(Modifier.padding(horizontal = 12.dp)) { SubscribeButton(c.channel) }
                    }
                    item("tabs") {
                        LazyRow(contentPadding = PaddingValues(12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(c.tabs) { t ->
                                FilterChip(selected = t == tab, onClick = { tab = t }, label = { Text(t.name) }, border = null,
                                    colors = FilterChipDefaults.filterChipColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                                        selectedContainerColor = MaterialTheme.colorScheme.onBackground, selectedLabelColor = MaterialTheme.colorScheme.background,
                                    ))
                            }
                        }
                    }
                    when (val tc = content) {
                        Load.Loading -> item { LoadingBox() }
                        is Load.Failed -> item { LoadingBox("Couldn't load: ${tc.message}") }
                        is Load.Ready -> {
                            val list = tc.value
                            val videos = list.items.filterIsInstance<Video>()
                            val pls = list.items.filterIsInstance<Playlist>()
                            if (tab?.name == "Shorts") {
                                items(videos.chunked(3), key = { "s" + it.first().url }) { row ->
                                    Row(Modifier.padding(horizontal = 12.dp, vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        row.forEach { v -> Box(Modifier.weight(1f)) { ShortTile(v, onClick = { nav.shorts(videos, videos.indexOf(v)) }, width = 200.dp) } }
                                        repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                                    }
                                }
                            } else {
                                items(pls, key = { it.url }) { pl -> PlaylistListItem(pl) { nav.playlist(pl.url) } }
                                items(videos, key = { it.url }) { v -> VideoFeedItem(v) { nav.play(v, videos.dropWhile { it.url != v.url }.drop(1)) } }
                            }
                            item("more") {
                                LaunchedEffect(list.items.size) { list.loadMore(scope) }
                                if (list.loading) LoadingBox(height = 80.dp)
                            }
                        }
                    }
                }
            }
        }
    }
}

// ------------------------------------------------------------------ Playlists

@Composable
fun PlaylistScreen(url: String, onBack: () -> Unit) {
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    var page by remember { mutableStateOf<Load<Pair<PlaylistPage, PagedList<Video>>>>(Load.Loading) }
    LaunchedEffect(url) {
        page = runCatching { YouTube.playlist(url) }.fold({ Load.Ready(it to PagedList(it.videos) { v -> v.url }) }, { Load.Failed(it.message ?: it.toString()) })
    }
    Column(Modifier.fillMaxSize()) {
        TopBar("Playlist", onBack)
        when (val p = page) {
            Load.Loading -> LoadingBox()
            is Load.Failed -> LoadingBox("Couldn't load playlist: ${p.message}")
            is Load.Ready -> {
                val (info, list) = p.value
                PlaylistBody(info.playlist.title, "${info.playlist.channel} • ${list.items.size}+ videos", list.items,
                    saved = History.isSaved(info.playlist), onSave = { History.togglePlaylist(info.playlist) },
                    onNearEnd = { list.loadMore(scope) }, loading = list.loading, nav = nav)
            }
        }
    }
}

@Composable
fun MyPlaylistScreen(id: String, onBack: () -> Unit) {
    val nav = LocalNav.current
    val p = History.myPlaylists.firstOrNull { it.id == id }
    var confirm by remember { mutableStateOf(false) }
    Column(Modifier.fillMaxSize()) {
        TopBar(p?.name ?: "Playlist", onBack) {
            if (p != null) IconButton(onClick = { if (confirm) { History.deletePlaylist(id); onBack() } else confirm = true }) {
                Icon(Icons.Default.Delete, "Delete", tint = if (confirm) BrandRed else MaterialTheme.colorScheme.onBackground)
            }
        }
        if (confirm) Text("Tap 🗑 again to delete this playlist", color = BrandRed, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 16.dp))
        if (p == null) { CenterMessage("This playlist was deleted."); return@Column }
        if (p.videos.isEmpty()) { CenterMessage("Empty. Use Save on any video to add it here."); return@Column }
        PlaylistBody(p.name, "Your playlist • ${p.videos.size} videos", p.videos, saved = null, onSave = {}, onNearEnd = {}, loading = false, nav = nav,
            onRemove = { History.removeFromPlaylist(id, it.url) })
    }
}

@Composable
private fun PlaylistBody(
    title: String, sub: String, videos: List<Video>, saved: Boolean?, onSave: () -> Unit,
    onNearEnd: () -> Unit, loading: Boolean, nav: Nav, onRemove: ((Video) -> Unit)? = null,
) {
    LazyColumn(contentPadding = PaddingValues(bottom = 96.dp)) {
        item("head") {
            Column(Modifier.padding(16.dp)) {
                Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Text(sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(vertical = 6.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Button(onClick = { videos.firstOrNull()?.let { nav.play(it, videos.drop(1)) } }, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.onBackground, contentColor = MaterialTheme.colorScheme.background)) {
                        Icon(Icons.Default.PlayArrow, null); Text("Play all")
                    }
                    if (saved != null) Button(onClick = onSave, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant, contentColor = MaterialTheme.colorScheme.onBackground)) {
                        Text(if (saved) "Saved ✓" else "Save")
                    }
                }
            }
        }
        items(videos, key = { it.url }) { v ->
            VideoListItem(v, onClick = { nav.play(v, videos.dropWhile { it.url != v.url }.drop(1)) },
                trailing = onRemove?.let { rm -> { IconButton(onClick = { rm(v) }, modifier = Modifier.size(36.dp)) { Icon(Icons.Default.Close, "Remove", modifier = Modifier.size(18.dp)) } } })
        }
        item("more") {
            LaunchedEffect(videos.size) { onNearEnd() }
            if (loading) LoadingBox(height = 80.dp)
        }
    }
}

@Composable
fun TopBar(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") }
        Text(title, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        actions()
    }
}
