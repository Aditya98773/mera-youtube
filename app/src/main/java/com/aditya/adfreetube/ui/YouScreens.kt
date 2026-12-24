package com.aditya.adfreetube.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.aditya.adfreetube.data.History
import com.aditya.adfreetube.data.Playlist
import com.aditya.adfreetube.data.Video

/** Big page heading ("Library", "History", ...) like YouTube TV. */
@Composable
fun PageTitle(text: String) {
    Text(
        text, color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(start = ContentStart, end = 200.dp),
    )
}

@Composable
fun YouScreen(onOpenTab: (Tab) -> Unit) {
    val nav = LocalNav.current
    var editQueue by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    if (editQueue) OrderDialog(null, onDismiss = { editQueue = false })
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(24.dp)) {
        item { PageTitle("You  •  ${com.aditya.adfreetube.data.Profiles.current.name}") }
        if (History.queue.items.isNotEmpty()) item {
            Row(Modifier.padding(start = ContentStart), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Pill("Play queue (${History.queue.items.size})", false, { History.queue.items.firstOrNull()?.let { nav.play(it, emptyList()) } })
                Pill("Manage queue", false, { editQueue = true })
            }
        }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = ContentStart), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                items(listOf(Tab.Liked, Tab.History, Tab.WatchLater, Tab.Playlists, Tab.Settings)) { tab ->
                    Pill(tab.label, false, { onOpenTab(tab) })
                }
            }
        }
        val unfinished = History.watched().filter { !it.isShort && (History.progress[it.url] ?: 0f) in .01f.. .95f }
        if (unfinished.isNotEmpty()) item { Shelf("Continue watching", unfinished, { nav.open(it, unfinished) }) }
        listOf("Up next" to History.queue, "Liked videos" to History.liked, "Watch later" to History.watchLater, "Recently watched" to History.history).forEach { (title, data) ->
            val videos = data.items.toList()
            if (videos.isNotEmpty()) item(title) { Shelf(title, videos, { nav.open(it, videos) }) }
        }
    }
}

/** Your own playlists and saved YouTube playlists, as cards. */
private fun allPlaylists(): List<Playlist> =
    History.myPlaylists.map { Playlist("my:" + it.id, it.name, "Your playlist", it.videos.firstOrNull()?.thumbnail, it.videos.size.toLong()) } +
        History.savedPlaylists

private fun Nav.openPlaylist(p: Playlist) {
    if (p.url.startsWith("my:")) myPlaylist(p.url.removePrefix("my:")) else playlist(p.url)
}

@Composable
fun LibraryScreen(onOpenTab: (Tab) -> Unit) {
    val nav = LocalNav.current
    val subs = History.subscriptions.toList()
    val history = History.history.items.filterNot { it.isShort }
    val playlists = allPlaylists()
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 24.dp, bottom = 300.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        item("title") { PageTitle("Library") }
        if (subs.isNotEmpty()) item("subs") {
            Column {
                ShelfTitle("Subscriptions")
                HorizontalPivot {
                    LazyRow(
                        contentPadding = PaddingValues(start = ContentStart, end = 32.dp, top = 4.dp, bottom = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        items(subs.take(12), key = { it.url }) { ch -> ChannelBubble(ch, onClick = { nav.channel(ch.url) }) }
                        item("all") { AllBubble { onOpenTab(Tab.Subscriptions) } }
                    }
                }
            }
        }
        item("tiles") {
            Row(Modifier.padding(start = ContentStart, end = 32.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                val w = 164.dp
                LibraryTile(YtIcons.History, "Watch history", "${History.history.items.size} videos", w) { onOpenTab(Tab.History) }
                LibraryTile(YtIcons.PlaylistPlay, "Playlists", "${playlists.size} playlists", w) { onOpenTab(Tab.Playlists) }
                LibraryTile(YtIcons.WatchLater, "Watch later", "${History.watchLater.items.size} videos", w) { onOpenTab(Tab.WatchLater) }
                LibraryTile(YtIcons.ThumbUp, "Liked videos", "${History.liked.items.size} videos", w) { onOpenTab(Tab.Liked) }
            }
        }
        if (playlists.isNotEmpty()) item("playlists") {
            GenericShelf("Playlists", playlists, key = { it.url }) { p -> PlaylistCard(p, onClick = { nav.openPlaylist(p) }, width = GridCard) }
        }
        if (history.isNotEmpty()) item("recent") {
            Shelf("Recently watched", history.take(30), onOpen = { nav.open(it) }, cardWidth = GridCard)
        }
    }
}

@Composable
private fun LibraryTile(icon: ImageVector, title: String, count: String, width: Dp, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = Modifier.width(width).height(96.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color(0xFF1E1E1E), contentColor = Color.White,
            focusedContainerColor = Color.White, focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.05f),
    ) {
        Column(Modifier.padding(14.dp)) {
            Icon(icon, null, modifier = Modifier.size(24.dp))
            Spacer(Modifier.weight(1f))
            Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            Text(count, fontSize = 12.sp, maxLines = 1, color = androidx.tv.material3.LocalContentColor.current.copy(alpha = 0.7f))
        }
    }
}

@Composable
private fun AllBubble(onClick: () -> Unit) {
    Column(Modifier.width(96.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            shape = ClickableSurfaceDefaults.shape(CircleShape),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.1f),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Chip, contentColor = Color.White,
                focusedContainerColor = Color.White, focusedContentColor = Color.Black,
            ),
        ) {
            Icon(YtIcons.MoreHoriz, "All", modifier = Modifier.padding(26.dp).size(24.dp))
        }
        Text("All", fontSize = 12.sp, color = Color.White, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 6.dp))
    }
}

/** A full page of videos: History, Watch later or Liked videos. */
@Composable
private fun VideoListPage(title: String, videos: List<Video>, empty: String, memoryKey: String, playAsQueue: Boolean = false) {
    val nav = LocalNav.current
    val focusUrl = androidx.compose.runtime.remember { FocusMemory.take(memoryKey) }
    var pending by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(focusUrl) }
    if (videos.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(top = 24.dp)) {
            PageTitle(title)
            CenterMessage(empty)
        }
        return
    }
    val long = videos.filterNot { it.isShort }
    val shorts = videos.filter { it.isShort }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 24.dp, bottom = 300.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        item("title") { PageTitle(title) }
        if (shorts.isNotEmpty()) item("shorts") {
            Shelf("Shorts", shorts, onOpen = { FocusMemory.put(memoryKey, it.url); nav.open(it, shorts) }, shorts = true)
        }
        videoGrid(
            long,
            onOpen = { v ->
                FocusMemory.put(memoryKey, v.url)
                if (playAsQueue) nav.play(v, long.dropWhile { it.url != v.url }.drop(1)) else nav.open(v)
            },
            focusUrl = pending, onFocusConsumed = { pending = null },
            keyPrefix = memoryKey,
        )
    }
}

@Composable
fun HistoryScreen() = VideoListPage(
    "History", History.history.items.toList(),
    "Videos you watch will show up here.", "history",
)

@Composable
fun WatchLaterScreen() = VideoListPage(
    "Watch later", History.watchLater.items.toList(),
    "Hold OK on any video and choose Watch later to save it here.", "later", playAsQueue = true,
)

@Composable
fun LikedScreen() = VideoListPage(
    "Liked videos", History.liked.items.toList(),
    "Videos you like will show up here.", "liked", playAsQueue = true,
)

@Composable
fun PlaylistsScreen() {
    val nav = LocalNav.current
    val playlists = allPlaylists()
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 24.dp, bottom = 300.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        item("title") { PageTitle("Playlists") }
        if (playlists.isEmpty()) item("empty") {
            LoadingBox("Hold OK on any video and choose Save to playlist.\nPlaylists you save from YouTube show up here too.")
        }
        playlistGrid(playlists, onOpen = { nav.openPlaylist(it) })
    }
}
