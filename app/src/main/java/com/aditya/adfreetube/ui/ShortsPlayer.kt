package com.aditya.adfreetube.ui

import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.aditya.adfreetube.data.Channel
import com.aditya.adfreetube.data.History
import com.aditya.adfreetube.data.Video
import com.aditya.adfreetube.data.feedId
import com.aditya.adfreetube.data.FeedSettings
import com.aditya.adfreetube.data.YouTube
import com.aditya.adfreetube.data.best
import com.aditya.adfreetube.data.formatCount
import com.aditya.adfreetube.data.formatViews
import com.aditya.adfreetube.player.StreamPicker
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.stream.StreamInfo

/** Vertical Shorts player: ↑/↓ = previous/next, OK = pause, → = like/subscribe buttons. */
@OptIn(UnstableApi::class)
@Composable
fun ShortsPlayer(feed: ShortsFeed, startIndex: Int, onExit: () -> Unit) {
    val list = feed.items
    val context = LocalContext.current
    val nav = LocalNav.current
    val player = rememberTvPlayer(context)
    var index by remember { mutableIntStateOf(startIndex.coerceIn(0, (list.size - 1).coerceAtLeast(0))) }
    var direction by remember { mutableIntStateOf(1) }
    var info by remember { mutableStateOf<StreamInfo?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var blocked by remember { mutableStateOf(false) }
    var embedded by remember(index) { mutableStateOf(YouTube.botCheckActive) }
    var firstFrame by remember { mutableStateOf(false) }
    var playing by remember { mutableStateOf(true) }
    var progress by remember { mutableFloatStateOf(0f) }
    val videoFocus = remember { FocusRequester() }
    var videoFocused by remember { mutableStateOf(true) }
    var retriedFor by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()
    val current = list.getOrNull(index)
    var discussion by remember(index) { mutableStateOf(false) }
    if (current != null && discussion) Discussion(current.url) { discussion = false }
    var pendingDown by remember { mutableStateOf(false) }

    // Load a batch before the last few Shorts. A Down press at the edge is honoured
    // once the new items arrive, even when the embedded player owns the remote.
    LaunchedEffect(index, list.size) {
        if (pendingDown && index + 1 < list.size) {
            pendingDown = false
            direction = 1
            index++
        } else if (list.size - index <= 6) feed.loadMore(scope)
    }
    LaunchedEffect(feed.unavailable) {
        if (feed.unavailable) {
            pendingDown = false
            android.widget.Toast.makeText(context, "No more Shorts available. Press Down to retry.", android.widget.Toast.LENGTH_SHORT).show()
        }
    }

    LaunchedEffect(index) {
        val v = current ?: return@LaunchedEffect
        info = null
        error = null
        blocked = false
        firstFrame = false
        player.stop()
        if (embedded) return@LaunchedEffect
        // Warm up the next ones so swiping feels instant.
        list.getOrNull(index + 1)?.let { YouTube.prefetch(it.url) }
        list.getOrNull(index + 2)?.let { YouTube.prefetch(it.url) }
        runCatching { YouTube.stream(v.url) }
            .onSuccess { si ->
                info = si
                runCatching { StreamPicker.pick(context, si, History.preferredQuality) }
                    .onSuccess { player.setMediaSource(it.source); player.prepare(); player.play() }
                    .onFailure { error = it.message }
                History.addWatched(
                    v.copy(
                        channel = si.uploaderName.orEmpty().ifEmpty { v.channel },
                        channelUrl = si.uploaderUrl ?: v.channelUrl,
                        avatar = si.uploaderAvatars.best(68) ?: v.avatar,
                        durationSec = si.duration,
                        isShort = true,
                    )
                )
            }
            .onFailure {
                if (YouTube.isBotCheck(it)) {
                    embedded = true
                } else if (isBlockedByYouTube(it)) {
                    blocked = true
                    error = "YouTube doesn't let ad-free apps play this Short (Made for Kids). Press → then \"Open in YouTube app\"."
                } else {
                    error = it.message ?: it.toString()
                }
            }
    }

    LaunchedEffect(Unit) {
        runCatching { videoFocus.requestFocus() }
        while (true) {
            val d = player.duration
            progress = if (d > 0) (player.currentPosition.toFloat() / d).coerceIn(0f, 1f) else 0f
            playing = player.isPlaying || player.playWhenReady
            delay(100)
        }
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(Unit) {
        player.repeatMode = Player.REPEAT_MODE_ONE
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() { firstFrame = true }

            override fun onVideoSizeChanged(size: androidx.media3.common.VideoSize) {
                android.util.Log.i("ShortsPlayer", "video size ${size.width}x${size.height}")
            }

            override fun onPlayerError(e: androidx.media3.common.PlaybackException) {
                android.util.Log.w("ShortsPlayer", "error on ${list.getOrNull(index)?.url}", e)
                // Refetch a fresh stream link once, then give up with a message.
                val v = list.getOrNull(index) ?: return
                if (retriedFor == v.url) { error = "Couldn't play this Short (${e.errorCodeName})"; return }
                retriedFor = v.url
                val pos = player.currentPosition
                // Decoder trouble -> drop to 480p; network trouble -> refetch a fresh link.
                val decoder = e.errorCode in 4001..4005
                scope.launch {
                    runCatching { YouTube.stream(v.url, forceFresh = !decoder) }
                        .onSuccess { si ->
                            if (list.getOrNull(index)?.url != v.url) return@launch
                            runCatching { StreamPicker.pick(context, si, if (decoder) 480 else History.preferredQuality) }
                                .onSuccess { player.setMediaSource(it.source, pos); player.prepare(); player.play() }
                        }
                        .onFailure { if (list.getOrNull(index)?.url == v.url) error = it.message }
                }
            }
        }
        val observer = LifecycleEventObserver { _, e -> if (e == Lifecycle.Event.ON_STOP) player.pause() }
        player.addListener(listener)
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            player.removeListener(listener)
        }
    }

    BackHandler {
        if (!videoFocused) runCatching { videoFocus.requestFocus() } else onExit()
    }

    fun go(delta: Int) {
        pendingDown = false
        val next = index + delta
        if (next in list.indices) {
            direction = delta
            index = next
        } else if (delta > 0) {
            pendingDown = true
            feed.loadMore(scope)
        }
    }

    if (embedded && current != null) {
        BackHandler(onBack = onExit)
        EmbeddedPlayer(current.url, onStep = ::go, video = current, onExit = onExit)
        return
    }

    Row(
        Modifier.fillMaxSize().background(Color.Black),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Spacer(Modifier.weight(1f))
        // Up / down hints
        Column(
            Modifier.padding(end = 18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(Icons.Default.KeyboardArrowUp, null, tint = if (index > 0) Color.White else Color(0x33FFFFFF), modifier = Modifier.size(32.dp))
            Text(if (pendingDown) "Loading…" else "${index + 1}", color = SubText, fontSize = 11.sp)
            Icon(Icons.Default.KeyboardArrowDown, null, tint = Color.White, modifier = Modifier.size(32.dp))
        }

        // The vertical video
        Box(
            Modifier
                .fillMaxHeight()
                .padding(vertical = 14.dp)
                .aspectRatio(9f / 16f)
                .clip(RoundedCornerShape(14.dp))
                .background(Color(0xFF111111))
                .border(2.dp, if (videoFocused) Color(0x33FFFFFF) else Color.Transparent, RoundedCornerShape(14.dp))
                .focusRequester(videoFocus)
                .onFocusChanged { videoFocused = it.isFocused }
                .onKeyEvent { e ->
                    if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                    when (e.key) {
                        Key.DirectionUp -> { go(-1); true }
                        Key.DirectionDown -> { go(1); true }
                        Key.DirectionCenter, Key.Enter, Key.NumPadEnter, Key.MediaPlayPause -> {
                            if (player.isPlaying) player.pause() else player.play(); true
                        }
                        else -> false
                    }
                }
                .focusable(),
        ) {
            AndroidView(
                factory = { ctx ->
                    // A separate hardware Surface can disappear behind the clipped Compose card.
                    (android.view.LayoutInflater.from(ctx).inflate(com.aditya.adfreetube.R.layout.short_video, null) as PlayerView).apply {
                        layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                        this.player = player
                        useController = false
                        isFocusable = false
                        keepScreenOn = true
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                    }
                },
                modifier = Modifier.fillMaxSize(),
            )
            // Slide the thumbnail in like a swipe, until the first video frame is ready.
            AnimatedContent(
                targetState = current,
                transitionSpec = {
                    (slideInVertically(tween(260)) { h -> h * direction } + fadeIn(tween(200))) togetherWith
                        (slideOutVertically(tween(260)) { h -> -h * direction } + fadeOut(tween(200)))
                },
                label = "short",
                modifier = Modifier.fillMaxSize(),
            ) { v ->
                if (!firstFrame && v != null) {
                    Box(Modifier.fillMaxSize()) {
                        AsyncImage(v.thumbnail, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                        if (error == null) Spinner(Modifier.fillMaxSize())
                    }
                }
            }
            if (!playing && firstFrame) {
                Icon(YtIcons.Pause, null, tint = Color.White, modifier = Modifier.align(Alignment.Center).size(56.dp))
            }
            error?.let {
                Text("⚠ $it", color = Color.White, fontSize = 13.sp, modifier = Modifier.align(Alignment.Center).padding(16.dp))
            }
            // Thin progress line, like YouTube Shorts
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().height(3.dp).background(Color(0x55FFFFFF))) {
                Box(Modifier.fillMaxHeight().fillMaxWidth(progress).background(YtRed))
            }
        }

        // Info + actions
        val si = info
        val v = current
        Column(
            Modifier.weight(1.6f).padding(start = 24.dp, end = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (v != null) {
                val channel = Channel(
                    si?.uploaderUrl ?: v.channelUrl.orEmpty(),
                    si?.uploaderName ?: v.channel,
                    si?.uploaderAvatars?.best(68) ?: v.avatar,
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(channel.avatar, null, contentScale = ContentScale.Crop, modifier = Modifier.size(36.dp).clip(CircleShape).background(Chip))
                    Spacer(Modifier.width(10.dp))
                    Text(channel.name, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(si?.name ?: v.title, color = Color.White, fontSize = 16.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                val views = formatViews(si?.viewCount ?: v.views)
                if (views.isNotEmpty()) Text(views, color = SubText, fontSize = 12.sp)
                if (blocked) {
                    ShortAction(Icons.Default.PlayArrow, "Open in YouTube app", active = true) { openInYouTubeApp(context, v.url) }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    val liked = v.url in History.liked
                    ShortAction(Icons.Default.ThumbUp, si?.likeCount?.takeIf { it >= 0 }?.let { formatCount(it) } ?: "Like", active = liked) {
                        com.aditya.adfreetube.data.FeedSettings.like(v.copy(isShort = true))
                    }
                    if (channel.url.isNotEmpty()) {
                        SubscribeButton(channel)
                        ShortAction(null, "Channel") { nav.channel(channel.url) }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ShortAction(YtIcons.ThumbDown, "Dislike", v.feedId in FeedSettings.disliked) { FeedSettings.dislike(v) }
                    ShortAction(YtIcons.Comment, "Comments") { discussion = true }
                }
                Text("↑ ↓ to swipe   •   OK to pause   •   → for buttons", color = Color(0x88FFFFFF), fontSize = 11.sp, modifier = Modifier.padding(top = 12.dp))
            }
        }
    }
}

@Composable
private fun ShortAction(icon: ImageVector?, label: String, active: Boolean = false, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(20.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (active) Color.White else Chip,
            contentColor = if (active) Color.Black else Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
            }
            Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        }
    }
}
