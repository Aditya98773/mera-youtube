package com.aditya.adfreetube.phone.ui

import android.content.Intent
import android.view.ViewGroup
import android.widget.Toast
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material.icons.outlined.WatchLater
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.aditya.adfreetube.data.Channel
import com.aditya.adfreetube.data.History
import com.aditya.adfreetube.data.formatCount
import com.aditya.adfreetube.data.formatViews
import com.aditya.adfreetube.data.timeAgo
import com.aditya.adfreetube.phone.Downloads
import com.aditya.adfreetube.phone.PlayerHolder
import com.aditya.adfreetube.phone.TvConnection
import com.aditya.adfreetube.player.ExternalYouTube
import com.aditya.adfreetube.player.StreamPicker
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** The video surface. Only one is attached to the player at a time (watch page, mini-player or PiP). */
@OptIn(UnstableApi::class)
@Composable
fun PlayerSurface(modifier: Modifier, controls: Boolean, onFullscreen: ((Boolean) -> Unit)? = null, resizeZoom: Boolean = false) {
    val view = remember { mutableStateOf<PlayerView?>(null) }
    DisposableEffect(Unit) {
        onDispose { view.value?.player = null }
    }
    AndroidView(
        factory = { ctx ->
            PlayerView(ctx).apply {
                layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                setBackgroundColor(android.graphics.Color.BLACK)
                setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                setShowNextButton(false)
                setShowPreviousButton(false)
                setShowSubtitleButton(true)
                controllerShowTimeoutMs = 3000
                resizeMode = if (resizeZoom) AspectRatioFrameLayout.RESIZE_MODE_ZOOM else AspectRatioFrameLayout.RESIZE_MODE_FIT
                if (onFullscreen != null) setFullscreenButtonClickListener { onFullscreen(it) }
                view.value = this
            }
        },
        update = { pv ->
            pv.useController = controls
            if (pv.player !== PlayerHolder.player) pv.player = PlayerHolder.player
        },
        modifier = modifier,
    )
}

/** Full watch page. Swipe the video down to shrink it into the mini-player. */
@Composable
fun WatchScreen(fullscreen: Boolean, onFullscreen: (Boolean) -> Unit) {
    val nav = LocalNav.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val v = PlayerHolder.current ?: return
    val si = PlayerHolder.info
    var commentsOpen by remember { mutableStateOf(false) }
    var descOpen by remember { mutableStateOf(false) }

    LaunchedEffect(PlayerHolder.toast) {
        PlayerHolder.toast?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show(); delay(100); PlayerHolder.toast = null }
    }

    if (fullscreen) {
        PlayerSurface(Modifier.fillMaxSize().background(Color.Black), controls = true, onFullscreen = onFullscreen)
        return
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).background(Color.Black)
                .pointerInput(Unit) {
                    var drag = 0f
                    detectVerticalDragGestures(onDragStart = { drag = 0f }, onDragEnd = { if (drag > 120) PlayerHolder.expanded = false }) { _, dy -> drag += dy }
                },
        ) {
            when {
                PlayerHolder.blocked -> BlockedNotice(v.url)
                PlayerHolder.error != null -> Text("⚠ ${PlayerHolder.error}", color = Color.White, modifier = Modifier.align(Alignment.Center).padding(16.dp))
                else -> PlayerSurface(Modifier.fillMaxSize(), controls = true, onFullscreen = onFullscreen)
            }
            if (PlayerHolder.audioOnly) {
                Box(Modifier.fillMaxSize().background(Color(0xCC101010)), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Default.Headphones, null, tint = BrandRed, modifier = Modifier.size(42.dp))
                        Text("Audio only", color = Color.White)
                    }
                }
            }
        }

        val upNext = PlayerHolder.queue.ifEmpty { PlayerHolder.related }
        LazyColumn(Modifier.fillMaxSize().navigationBarsPadding(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item("title") {
                Column(Modifier.clickable { descOpen = !descOpen }.padding(12.dp)) {
                    Text(v.title, fontSize = 18.sp, fontWeight = FontWeight.Bold, maxLines = if (descOpen) 10 else 2, overflow = TextOverflow.Ellipsis)
                    val when_ = si?.let { s -> runCatching { s.uploadDate?.let { timeAgo(it.instant.toEpochMilli()) } }.getOrNull() ?: s.textualUploadDate }
                    Text(
                        listOfNotNull(formatViews(si?.viewCount ?: v.views).ifBlank { null }, when_, PlayerHolder.quality.ifBlank { null }, "...more".takeIf { !descOpen })
                            .joinToString("  "),
                        color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp),
                    )
                    if (descOpen && si != null) {
                        val desc = runCatching { android.text.Html.fromHtml(si.description?.content.orEmpty(), android.text.Html.FROM_HTML_MODE_COMPACT).toString().trim() }.getOrDefault("")
                        Text(desc.ifEmpty { "No description" }, fontSize = 13.sp, modifier = Modifier.padding(top = 10.dp).background(MaterialTheme.colorScheme.surfaceVariant, RoundedCornerShape(10.dp)).padding(10.dp))
                    }
                }
            }
            item("actions") { ActionsRow(v) }
            item("channel") {
                val ch = Channel(si?.uploaderUrl ?: v.channelUrl.orEmpty(), si?.uploaderName ?: v.channel, v.avatar, si?.uploaderSubscriberCount ?: -1)
                Row(Modifier.fillMaxWidth().clickable(enabled = ch.url.isNotEmpty()) { nav.channel(ch.url) }.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(ch.avatar, null, contentScale = ContentScale.Crop, modifier = Modifier.size(40.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(ch.name, fontWeight = FontWeight.Bold, fontSize = 15.sp, maxLines = 1)
                        if (ch.subscribers >= 0) Text("${formatCount(ch.subscribers)} subscribers", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    }
                    if (ch.url.isNotEmpty()) SubscribeButton(ch)
                }
            }
            item("comments") {
                Surface(
                    onClick = { commentsOpen = true },
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Comments", fontWeight = FontWeight.Bold)
                        Text("Tap to read comments", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 12.sp)
                    }
                }
            }
            if (upNext.isNotEmpty()) {
                item("upnext") { SectionHeader(if (PlayerHolder.queue.isNotEmpty()) "Next in queue" else "Up next", Modifier.padding(top = 8.dp)) }
                items(upNext, key = { "n:" + it.url }) { n ->
                    VideoListItem(n, onClick = {
                        if (PlayerHolder.queue.isNotEmpty()) PlayerHolder.play(n, PlayerHolder.queue.dropWhile { it.url != n.url }.drop(1)) else PlayerHolder.play(n)
                    })
                }
            }
        }
    }

    if (commentsOpen) CommentsSheet(v.url, onDismiss = { commentsOpen = false })
}

@Composable
private fun ActionsRow(v: com.aditya.adfreetube.data.Video) {
    val nav = LocalNav.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val si = PlayerHolder.info
    var speedMenu by remember { mutableStateOf(false) }
    var qualityMenu by remember { mutableStateOf(false) }
    var downloadMenu by remember { mutableStateOf(false) }
    Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val liked = v.url in History.liked
        ActionChip(if (liked) Icons.Default.ThumbUp else Icons.Outlined.ThumbUp, si?.likeCount?.takeIf { it >= 0 }?.let { formatCount(it) } ?: "Like") {
            History.liked.toggle(v)
        }
        val later = v.url in History.watchLater
        ActionChip(if (later) Icons.Default.WatchLater else Icons.Outlined.WatchLater, "Later") { History.watchLater.toggle(v) }
        ActionChip(Icons.AutoMirrored.Filled.PlaylistAdd, "Save") { nav.menu(v) }
        val dl = Downloads.find(v.url)
        Box {
            ActionChip(
                if (dl?.done == true) Icons.Default.DownloadDone else Icons.Default.Download,
                when (dl?.state) {
                    Downloads.State.Done -> "Downloaded"
                    Downloads.State.Downloading -> "${(dl.progress * 100).toInt()}%"
                    Downloads.State.Queued -> "Waiting"
                    else -> "Download"
                },
            ) { if (dl == null || dl.state == Downloads.State.Failed) downloadMenu = true }
            DropdownMenu(downloadMenu, onDismissRequest = { downloadMenu = false }) {
                DropdownMenuItem(text = { Text("Video (${com.aditya.adfreetube.phone.PhoneSettings.downloadQuality}p)") }, onClick = { downloadMenu = false; Downloads.add(v, audioOnly = false); Toast.makeText(context, "Downloading…", Toast.LENGTH_SHORT).show() })
                DropdownMenuItem(text = { Text("Audio only") }, onClick = { downloadMenu = false; Downloads.add(v, audioOnly = true); Toast.makeText(context, "Downloading audio…", Toast.LENGTH_SHORT).show() })
            }
        }
        ActionChip(Icons.Default.Cast, "Play on TV") {
            scope.launch {
                val ok = TvConnection.playOnTv(v, PlayerHolder.player.currentPosition)
                if (ok) {
                    PlayerHolder.player.pause()
                    nav.open("remote")
                } else {
                    Toast.makeText(context, "TV not found. Open Mera Youtube on the TV (same Wi-Fi).", Toast.LENGTH_LONG).show()
                }
            }
        }
        ActionChip(Icons.Default.Headphones, if (PlayerHolder.audioOnly) "Video" else "Audio only") { PlayerHolder.changeAudioOnly(!PlayerHolder.audioOnly) }
        Box {
            ActionChip(Icons.Default.Speed, PlayerHolder.quality.ifBlank { "Quality" }) { if (si != null) qualityMenu = true }
            DropdownMenu(qualityMenu, onDismissRequest = { qualityMenu = false }) {
                si?.let { StreamPicker.qualities(it) }.orEmpty().forEach { h ->
                    DropdownMenuItem(text = { Text("${h}p") }, onClick = { qualityMenu = false; PlayerHolder.setQuality(h) })
                }
            }
        }
        Box {
            ActionChip(Icons.Default.Speed, if (PlayerHolder.speed == 1f) "Speed" else "${PlayerHolder.speed}x") { speedMenu = true }
            DropdownMenu(speedMenu, onDismissRequest = { speedMenu = false }) {
                listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).forEach { s ->
                    DropdownMenuItem(text = { Text(if (s == 1f) "Normal" else "${s}x") }, onClick = { speedMenu = false; PlayerHolder.changeSpeed(s) })
                }
            }
        }
        ActionChip(Icons.Default.Share, "Share") {
            context.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, v.url), "Share"))
        }
    }
}

@Composable
fun ActionChip(icon: ImageVector, label: String, onClick: () -> Unit) {
    Surface(onClick = onClick, shape = RoundedCornerShape(18.dp), color = MaterialTheme.colorScheme.surfaceVariant) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
fun SubscribeButton(ch: Channel) {
    val subscribed = History.isSubscribed(ch.url)
    Button(
        onClick = { History.toggleSubscription(ch) },
        colors = ButtonDefaults.buttonColors(
            containerColor = if (subscribed) MaterialTheme.colorScheme.surfaceVariant else MaterialTheme.colorScheme.onBackground,
            contentColor = if (subscribed) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.background,
        ),
        contentPadding = PaddingValues(horizontal = 16.dp),
        modifier = Modifier.height(36.dp),
    ) { Text(if (subscribed) "Subscribed" else "Subscribe", fontWeight = FontWeight.Bold, fontSize = 13.sp) }
}

@Composable
private fun BlockedNotice(url: String) {
    val context = LocalContext.current
    Column(Modifier.fillMaxSize().padding(16.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text("YouTube doesn't let ad-free apps play this video (Made for Kids).", color = Color.White, fontSize = 13.sp)
        Spacer(Modifier.height(10.dp))
        Button(onClick = { if (!ExternalYouTube.open(context, url)) Toast.makeText(context, "YouTube app not installed", Toast.LENGTH_SHORT).show() },
            colors = ButtonDefaults.buttonColors(containerColor = BrandRed)) { Text("Open in YouTube app") }
    }
}

/** Mini-player above the bottom tabs: tap to open, ▶/⏸, ✕ to close. */
@Composable
fun MiniPlayer() {
    val v = PlayerHolder.current ?: return
    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh, modifier = Modifier.fillMaxWidth().clickable { PlayerHolder.expanded = true }) {
        Column {
            Row(Modifier.height(60.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.width(107.dp).fillMaxSize().background(Color.Black)) {
                    if (PlayerHolder.audioOnly || PlayerHolder.blocked) AsyncImage(v.thumbnail, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                    else PlayerSurface(Modifier.fillMaxSize(), controls = false)
                }
                Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                    Text(v.title, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(v.channel, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                }
                IconButton(onClick = { PlayerHolder.togglePlay() }) { Icon(if (PlayerHolder.playing) Icons.Default.Pause else Icons.Default.PlayArrow, "Play/pause") }
                IconButton(onClick = { PlayerHolder.close() }) { Icon(Icons.Default.Close, "Close") }
            }
            val d = PlayerHolder.duration
            Box(Modifier.fillMaxWidth().height(2.dp).background(MaterialTheme.colorScheme.outline)) {
                Box(Modifier.fillMaxWidth(if (d > 0) (PlayerHolder.position.toFloat() / d).coerceIn(0f, 1f) else 0f).height(2.dp).background(BrandRed))
            }
        }
    }
}
