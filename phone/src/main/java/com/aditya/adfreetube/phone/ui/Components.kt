package com.aditya.adfreetube.phone.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.aditya.adfreetube.data.Channel
import com.aditya.adfreetube.data.History
import com.aditya.adfreetube.data.Paged
import com.aditya.adfreetube.data.Playlist
import com.aditya.adfreetube.data.Video
import com.aditya.adfreetube.data.formatCount
import com.aditya.adfreetube.data.formatDuration
import com.aditya.adfreetube.data.formatViews
import com.aditya.adfreetube.phone.Downloads
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

sealed interface Load<out T> {
    data object Loading : Load<Nothing>
    data class Ready<T>(val value: T) : Load<T>
    data class Failed(val message: String) : Load<Nothing>
}

/** A growing list that fetches the next page when you scroll near the end. */
class PagedList<T>(first: Paged<T>, private val keyOf: (T) -> Any) {
    val items = mutableStateListOf<T>().apply { addAll(first.items) }
    private var more = first.more
    var loading by mutableStateOf(false)
        private set
    val hasMore get() = more != null

    fun loadMore(scope: CoroutineScope) {
        val next = more ?: return
        if (loading) return
        loading = true
        scope.launch {
            runCatching { next() }.onSuccess { page ->
                val seen = items.map(keyOf).toHashSet()
                items.addAll(page.items.filter { keyOf(it) !in seen })
                more = page.more
            }.onFailure { more = null }
            loading = false
        }
    }
}

/** App-wide navigation + actions. */
class Nav(
    val play: (Video, List<Video>) -> Unit,
    val shorts: (List<Video>, Int) -> Unit,
    val channel: (String) -> Unit,
    val playlist: (String) -> Unit,
    val myPlaylist: (String) -> Unit,
    val menu: (Video) -> Unit,
    val open: (String) -> Unit,
) {
    fun openVideo(v: Video, context: List<Video> = emptyList()) {
        if (v.isShort) {
            val list = context.filter { it.isShort }.ifEmpty { listOf(v) }
            shorts(list, list.indexOfFirst { it.url == v.url }.coerceAtLeast(0))
        } else play(v, emptyList())
    }
}

val LocalNav = staticCompositionLocalOf<Nav> { error("no nav") }

@Composable
fun Thumb(video: Video, modifier: Modifier = Modifier, corner: Dp = 12.dp) {
    Box(modifier.aspectRatio(16f / 9f).clip(RoundedCornerShape(corner)).background(MaterialTheme.colorScheme.surfaceVariant)) {
        val dl = Downloads.find(video.url)?.takeIf { it.done }
        AsyncImage(dl?.thumbFile ?: video.thumbnail, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        val badge = if (video.isLive) "LIVE" else formatDuration(video.durationSec)
        if (badge.isNotEmpty()) {
            Text(
                badge, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp)
                    .background(if (video.isLive) BrandRed else Color(0xCC000000), RoundedCornerShape(4.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
        if (dl != null) {
            Text(
                "⬇ Offline", color = Color.White, fontSize = 11.sp,
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp).background(Color(0xCC000000), RoundedCornerShape(4.dp))
                    .padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
        val progress = History.progress[video.url] ?: 0f
        if (progress > 0.01f) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x99777777))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(BrandRed))
            }
        }
    }
}

/** Full-width feed item, like the YouTube app. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoFeedItem(video: Video, onClick: () -> Unit) {
    val nav = LocalNav.current
    Column(Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = { nav.menu(video) }).padding(bottom = 14.dp)) {
        Thumb(video, Modifier.fillMaxWidth().padding(horizontal = 12.dp))
        Row(Modifier.padding(start = 12.dp, top = 10.dp)) {
            AsyncImage(
                video.avatar, null, contentScale = ContentScale.Crop,
                modifier = Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(video.title, style = MaterialTheme.typography.titleSmall, fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(meta(video, withChannel = true), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = { nav.menu(video) }) { Icon(Icons.Default.MoreVert, "More", tint = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
    }
}

/** Compact item: small thumbnail on the left (Up next, history, search). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoListItem(video: Video, onClick: () -> Unit, trailing: (@Composable () -> Unit)? = null) {
    val nav = LocalNav.current
    Row(
        Modifier.fillMaxWidth().combinedClickable(onClick = onClick, onLongClick = { nav.menu(video) }).padding(horizontal = 12.dp, vertical = 6.dp),
    ) {
        Thumb(video, Modifier.width(168.dp), corner = 8.dp)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(video.title, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(video.channel, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val m = meta(video, withChannel = false)
            if (m.isNotEmpty()) Text(m, color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, maxLines = 1)
        }
        if (trailing != null) trailing() else {
            IconButton(onClick = { nav.menu(video) }, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.MoreVert, "More", tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
            }
        }
    }
}

/** Card for horizontal shelves (Continue watching, Library rows). */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun VideoShelfCard(video: Video, onClick: () -> Unit, width: Dp = 200.dp) {
    val nav = LocalNav.current
    Column(Modifier.width(width).combinedClickable(onClick = onClick, onLongClick = { nav.menu(video) })) {
        Thumb(video, Modifier.fillMaxWidth(), corner = 10.dp)
        Text(video.title, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(top = 6.dp))
        Text(video.channel, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
    }
}

@Composable
fun ShortTile(video: Video, onClick: () -> Unit, width: Dp = 140.dp) {
    Box(
        Modifier.width(width).aspectRatio(9f / 16f).clip(RoundedCornerShape(12.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
            .combinedClickableCompat(onClick),
    ) {
        AsyncImage(video.thumbnail, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Column(Modifier.align(Alignment.BottomStart).fillMaxWidth().background(androidx.compose.ui.graphics.Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000)))).padding(8.dp)) {
            Text(video.title, color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (video.views >= 0) Text(formatViews(video.views), color = Color(0xDDFFFFFF), fontSize = 11.sp)
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
private fun Modifier.combinedClickableCompat(onClick: () -> Unit) = this.then(Modifier.combinedClickable(onClick = onClick))

@Composable
fun ShortsShelf(videos: List<Video>) {
    val nav = LocalNav.current
    Column(Modifier.padding(bottom = 16.dp)) {
        SectionHeader("Shorts")
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(videos, key = { it.url }) { v -> ShortTile(v, onClick = { nav.shorts(videos, videos.indexOf(v)) }) }
        }
    }
}

@Composable
fun VideoShelf(title: String, videos: List<Video>, onOpen: (Video) -> Unit) {
    Column(Modifier.padding(bottom = 16.dp)) {
        SectionHeader(title)
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            items(videos, key = { it.url }) { v -> VideoShelfCard(v, onClick = { onOpen(v) }) }
        }
    }
}

@Composable
fun SectionHeader(text: String, modifier: Modifier = Modifier) {
    Text(text, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = modifier.padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 10.dp))
}

@Composable
fun ChannelAvatar(c: Channel, onClick: () -> Unit, size: Dp = 60.dp) {
    Column(Modifier.width(size + 16.dp).combinedClickableCompat(onClick), horizontalAlignment = Alignment.CenterHorizontally) {
        AsyncImage(c.avatar, null, contentScale = ContentScale.Crop, modifier = Modifier.size(size).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant))
        Text(c.name, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center, modifier = Modifier.padding(top = 4.dp))
    }
}

@Composable
fun PlaylistListItem(p: Playlist, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().combinedClickableCompat(onClick).padding(horizontal = 12.dp, vertical = 6.dp)) {
        Box(Modifier.width(168.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
            AsyncImage(p.thumbnail, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            Text(
                if (p.count >= 0) "${formatCount(p.count)} videos" else "Playlist", color = Color.White, fontSize = 11.sp,
                modifier = Modifier.align(Alignment.BottomEnd).padding(6.dp).background(Color(0xCC000000), RoundedCornerShape(4.dp)).padding(horizontal = 5.dp, vertical = 1.dp),
            )
        }
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(p.title, fontSize = 14.sp, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOf(p.channel, "Playlist").filter { it.isNotBlank() }.joinToString(" • "), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, maxLines = 1)
        }
    }
}

fun meta(v: Video, withChannel: Boolean) = listOfNotNull(
    v.channel.takeIf { withChannel && it.isNotBlank() },
    formatViews(v.views).takeIf { it.isNotBlank() },
    v.uploaded?.takeIf { it.isNotBlank() },
).joinToString(" • ")

@Composable
fun LoadingBox(text: String? = null, height: Dp = 260.dp) {
    Box(Modifier.fillMaxWidth().height(height), contentAlignment = Alignment.Center) {
        if (text == null) CircularProgressIndicator(color = BrandRed, strokeWidth = 3.dp, modifier = Modifier.size(34.dp))
        else Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center, modifier = Modifier.padding(24.dp))
    }
}

@Composable
fun CenterMessage(text: String) {
    Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Text(text, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
    }
}
