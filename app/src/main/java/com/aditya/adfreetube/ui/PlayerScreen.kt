package com.aditya.adfreetube.ui

import android.content.Context
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.nativeKeyCode
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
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
import androidx.media3.common.C
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.aditya.adfreetube.data.Channel
import com.aditya.adfreetube.data.History
import com.aditya.adfreetube.data.FeedSettings
import com.aditya.adfreetube.data.feedId
import com.aditya.adfreetube.data.SponsorBlock
import com.aditya.adfreetube.data.Video
import com.aditya.adfreetube.data.YouTube
import com.aditya.adfreetube.data.best
import com.aditya.adfreetube.data.formatCount
import com.aditya.adfreetube.data.formatDuration
import com.aditya.adfreetube.data.formatViews
import com.aditya.adfreetube.data.timeAgo
import com.aditya.adfreetube.data.toVideos
import com.aditya.adfreetube.player.StreamPicker
import com.aditya.adfreetube.remote.Lounge
import com.aditya.adfreetube.remote.PhoneServer
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.stream.StreamInfo

/** ExoPlayer tuned to start fast (small initial buffer) and released automatically. */
@OptIn(UnstableApi::class)
@Composable
fun rememberTvPlayer(context: Context): ExoPlayer {
    val player = remember {
        ExoPlayer.Builder(context)
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(15_000, 60_000, 700, 2_000)
                    .build()
            )
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
            .apply { playWhenReady = true }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    return player
}

private enum class Panel { None, Settings, Info, Chapters, More }

/** A chapter of the video, from the creator's timestamps. */
private data class Chapter(val title: String, val startMs: Long, val thumbnail: String?)

@OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalComposeUiApi::class)
@Composable
fun PlayerScreen(video: Video, queue: List<Video>, startMs: Long = 0, onExit: () -> Unit) {
    val url = video.url
    val context = LocalContext.current
    val nav = LocalNav.current
    val scope = rememberCoroutineScope()
    val player = rememberTvPlayer(context)

    var info by remember { mutableStateOf<StreamInfo?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var blocked by remember { mutableStateOf(false) }
    var botCheck by remember(url) { mutableStateOf(YouTube.botCheckActive) }
    var quality by remember { mutableStateOf("") }
    var height by remember { mutableIntStateOf(History.preferredQuality) }
    var speed by remember { mutableFloatStateOf(History.defaultSpeed) }
    val stepMs = History.seekSeconds * 1000L
    var loop by remember { mutableStateOf(false) }
    var autoplay by remember { mutableStateOf(History.autoplay) }
    var audioId by remember { mutableStateOf<String?>(null) }
    var comments by remember { mutableStateOf(false) }
    var queueEditor by remember { mutableStateOf(false) }
    var buffering by remember { mutableStateOf(false) }
    var attempt by remember { mutableIntStateOf(0) }
    val previous = remember(url) { History.watched().firstOrNull { it.url != url && !it.isShort } }
    var hasCaptions by remember { mutableStateOf(false) }
    var captionsOn by remember { mutableStateOf(History.captions) }
    var segments by remember { mutableStateOf<List<SponsorBlock.Segment>>(emptyList()) }
    var audioOnly by remember { mutableStateOf(false) }
    var scrubPos by remember { mutableStateOf<Long?>(null) }
    var savingToPlaylist by remember { mutableStateOf(false) }
    var toast by remember { mutableStateOf<String?>(null) }
    var firstFrame by remember { mutableStateOf(false) }

    var controls by remember { mutableStateOf(true) }
    var lastKey by remember { mutableLongStateOf(0L) }
    var panel by remember { mutableStateOf(Panel.None) }
    var ended by remember { mutableStateOf(false) }
    var autoplayCancelled by remember { mutableStateOf(false) }
    var retries by remember { mutableIntStateOf(0) }

    var position by remember { mutableLongStateOf(0L) }
    var duration by remember { mutableLongStateOf(0L) }
    var buffered by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf(false) }

    val rootFocus = remember { FocusRequester() }
    val seekFocus = remember { FocusRequester() }
    var seeking by remember { mutableStateOf(false) }
    val chapters = remember(info) {
        runCatching { info?.streamSegments.orEmpty() }.getOrDefault(emptyList())
            .map { Chapter(it.title.orEmpty(), it.startTimeSeconds * 1000L, it.previewUrl) }
            .sortedBy { it.startMs }
    }
    val frames = remember(info) { info?.let { previewFrameset(it) } }
    fun chapterAt(ms: Long) = chapters.lastOrNull { it.startMs <= ms }?.title
    val manual = History.queue.items.toList().filterNot { it.url == url }
    val playlistTail = queue.ifEmpty { if (nav.repeatList.lastOrNull()?.url == url) nav.repeatList else emptyList() }
    val fromQueue = manual.isNotEmpty() || playlistTail.isNotEmpty()
    val upNext = remember(info, manual, FeedSettings.revision) {
        val related = info?.relatedItems?.toVideos().orEmpty().filter(FeedSettings::allowed)
        (manual + playlistTail + related).filterNot { it.feedId == video.feedId }.distinctBy { it.feedId }
    }
    val suggestions = remember(url, upNext, FeedSettings.revision) {
        val profile = FeedSettings.snapshot()
        val row = nav.browsingRow
        val index = row.indexOfFirst { it.url == url }
        val nearby = if (index < 0) emptyList() else row.drop(index + 1) + row.take(index)
        (upNext + nearby + History.watchLater.items + History.watched())
            .filter { !it.isShort && it.feedId != video.feedId && profile.allowed(it) }.distinctBy { it.feedId }
    }

    fun playNext(v: Video) {
        nav.play(v, if (manual.any { it.url == v.url }) playlistTail else playlistTail.dropWhile { it.url != v.url }.drop(1))
    }

    fun applyCaptions() {
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !captionsOn)
            .build()
    }

    fun load(si: StreamInfo, startMs: Long) {
        runCatching { (if (audioOnly) StreamPicker.pickAudioOnly(si) else null) ?: StreamPicker.pick(context, si, height,
            audioId = audioId, preferredCodec = History.codec) }
            .onSuccess { choice ->
                quality = choice.label
                hasCaptions = choice.hasCaptions
                applyCaptions()
                player.setMediaSource(choice.source, startMs)
                player.setPlaybackSpeed(speed)
                player.prepare()
                error = null
            }
            .onFailure { error = it.message }
    }

    LaunchedEffect(url, attempt) {
        if (botCheck) return@LaunchedEffect
        error = null
        retries = 0
        runCatching { kotlinx.coroutines.withTimeout(30000) { YouTube.stream(url, forceFresh = attempt > 0) } }
            .onSuccess { si ->
                info = si
                audioId = si.audioStreams.firstOrNull { it.audioLocale?.language == History.audioLanguage }?.audioTrackId
                com.aditya.adfreetube.remote.TvLink.nowPlaying = com.aditya.adfreetube.remote.TvLink.NowPlaying(
                    si.id, si.name, si.uploaderName.orEmpty(), si.thumbnails.best(),
                )
                load(si, if (startMs > 0) startMs else History.resumePosition(url))
                History.addWatched(
                    video.copy(
                        title = si.name, channel = si.uploaderName.orEmpty(), thumbnail = si.thumbnails.best(), durationSec = si.duration,
                        views = si.viewCount, isLive = isLiveStream(si),
                        channelUrl = si.uploaderUrl, avatar = si.uploaderAvatars.best(68),
                    )
                )
                // Warm up the next video
                upNext.firstOrNull()?.let { YouTube.prefetch(it.url) }
                if (History.sponsorBlock) segments = SponsorBlock.segments(si.id)
            }
            .onFailure {
                if (YouTube.isBotCheck(it)) {
                    botCheck = true
                    return@onFailure
                }
                if (isBlockedByYouTube(it) && it.message.orEmpty().contains("kids", ignoreCase = true)) {
                    blocked = true
                    return@onFailure
                }
                error = playbackMessage(it)
            }
    }

    LaunchedEffect(upNext) { upNext.firstOrNull()?.let { YouTube.prefetch(it.url) } }

    // Poll playback state for the custom controls + SponsorBlock + resume position.
    val watchedTicks = remember(url) { longArrayOf(0L) }
    LaunchedEffect(Unit) {
        val skipped = mutableSetOf<SponsorBlock.Segment>()
        var tick = 0
        while (true) {
            position = player.currentPosition
            duration = player.duration.coerceAtLeast(0)
            buffered = player.bufferedPosition
            playing = player.isPlaying
            if (playing) watchedTicks[0]++
            segments.firstOrNull { position in it.startMs until it.endMs - 500 && it !in skipped }?.let {
                skipped += it
                player.seekTo(it.endMs)
                toast = "Skipped ${it.category}"
            }
            if (++tick % 20 == 0 && duration > 0) History.savePosition(url, position, duration)
            delay(250)
        }
    }

    LaunchedEffect(toast) { if (toast != null) { delay(2500); toast = null } }

    // Auto-hide controls after 5s, like YouTube.
    LaunchedEffect(controls, lastKey, playing, panel, ended) {
        if (controls && playing && panel == Panel.None && !ended) {
            delay(5000)
            controls = false
        }
    }

    LaunchedEffect(controls, info, panel) {
        if (panel != Panel.None) return@LaunchedEffect
        runCatching { if (controls && info != null) seekFocus.requestFocus() else rootFocus.requestFocus() }
    }

    // Autoplay the next video.
    var countdown by remember { mutableIntStateOf(0) }
    LaunchedEffect(ended, autoplayCancelled, upNext, autoplay) {
        if (!ended || autoplayCancelled || !(autoplay || fromQueue) || upNext.isEmpty()) {
            countdown = 0
            return@LaunchedEffect
        }
        for (s in (if (fromQueue) 3 else 8) downTo 1) { countdown = s; delay(1000) }
        playNext(upNext.first())
    }

    // Let a phone casting to us control this player and see its progress.
    DisposableEffect(url) {
        val id = PhoneServer.videoId(url).orEmpty()
        val ctrl = object : Lounge.Controller {
            override val videoId = id
            override fun play() = player.play()
            override fun pause() = player.pause()
            override fun seekTo(ms: Long) = player.seekTo(ms)
            override fun stop() = onExit()
            override fun snapshot(): Triple<Int, Long, Long> {
                val st = when {
                    player.playbackState == Player.STATE_BUFFERING || player.playbackState == Player.STATE_IDLE -> 3
                    player.playbackState == Player.STATE_ENDED -> 4
                    player.isPlaying -> 1
                    else -> 2
                }
                return Triple(st, player.currentPosition, player.duration.coerceAtLeast(0))
            }
        }
        Lounge.controller = ctrl
        val l = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) = Lounge.reportState()
            override fun onPlaybackStateChanged(playbackState: Int) = Lounge.reportState()
            override fun onPositionDiscontinuity(o: Player.PositionInfo, n: Player.PositionInfo, reason: Int) = Lounge.reportState()
        }
        player.addListener(l)
        onDispose {
            player.removeListener(l)
            if (Lounge.controller === ctrl) Lounge.controller = null
        }
    }

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(Unit) {
        val listener = object : Player.Listener {
            override fun onRenderedFirstFrame() { firstFrame = true }

            override fun onPlaybackStateChanged(state: Int) {
                buffering = state == Player.STATE_BUFFERING
                ended = state == Player.STATE_ENDED
                if (ended) {
                    controls = true
                    History.savePosition(url, player.duration, player.duration)
                }
            }

            override fun onPlayerError(e: PlaybackException) {
                val pos = player.currentPosition
                // The TV's decoder choked on this resolution: step down one quality level and resume.
                if (e.errorCode in 4001..4005 && retries < 3) {
                    retries++
                    val si = info ?: return
                    val lower = StreamPicker.qualities(si).firstOrNull { it < (if (height == 0) context.resources.displayMetrics.heightPixels else height) }
                    if (lower != null) {
                        height = lower
                        toast = "Switched to ${lower}p"
                        load(si, pos)
                        return
                    }
                }
                // Stream URLs expire after a few hours; refetch once and resume.
                if (retries < 1 && info != null) {
                    retries++
                    scope.launch {
                        runCatching { YouTube.stream(url, forceFresh = true) }
                            .onSuccess { fresh -> info = fresh; load(fresh, pos) }
                            .onFailure { error = "Playback error: ${e.errorCodeName}" }
                    }
                } else {
                    error = "Playback error: ${e.errorCodeName}"
                }
            }
        }
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) player.pause()
        }
        player.addListener(listener)
        lifecycle.addObserver(observer)
        onDispose {
            if (info != null) FeedSettings.viewed(video, watchedTicks[0] / 4, duration / 1000)
            if (player.duration > 0 && !ended) History.savePosition(url, player.currentPosition, player.duration)
            lifecycle.removeObserver(observer)
            player.removeListener(listener)
        }
    }

    BackHandler {
        when {
            panel != Panel.None -> panel = Panel.None
            controls && !ended && info != null && error == null -> controls = false
            else -> onExit()
        }
    }

    fun seekBy(ms: Long) {
        player.seekTo((player.currentPosition + ms).coerceIn(0, player.duration.coerceAtLeast(0)))
        position = player.currentPosition
    }

    fun togglePlay() {
        if (ended) { player.seekTo(0); player.play() } else if (player.isPlaying) player.pause() else player.play()
    }

    if (botCheck) {
        BackHandler(onBack = onExit)
        val resume = remember(url, startMs) { if (startMs > 0) startMs else History.resumePosition(url) }
        val details = remember(video) {
            if (video.title.isNotBlank()) video else History.watched().firstOrNull { it.url == url } ?: video
        }
        EmbeddedPlayer(url, resume,
            video = details, choices = suggestions, onPick = ::playNext, onExit = onExit, queued = fromQueue)
        return
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocus)
            .focusable()
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                lastKey = System.currentTimeMillis()
                if (ended) autoplayCancelled = true
                if (e.key == Key.DirectionDown && (!controls || !seeking) && panel == Panel.None && info != null && suggestions.isNotEmpty()) {
                    controls = true
                    panel = Panel.More
                    return@onPreviewKeyEvent true
                }
                when (e.key) {
                    Key.MediaPlayPause -> { togglePlay(); controls = true; true }
                    Key.MediaPlay -> { player.play(); true }
                    Key.MediaPause -> { player.pause(); controls = true; true }
                    Key.MediaFastForward -> { seekBy(stepMs); controls = true; true }
                    Key.MediaRewind -> { seekBy(-stepMs); controls = true; true }
                    Key.MediaPrevious -> { previous?.let(::playNext) ?: player.seekTo(0); true }
                    Key.MediaNext -> { upNext.firstOrNull()?.let(::playNext); true }
                    else -> if (!controls && info != null && panel == Panel.None) {
                        when (e.key) {
                            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> { controls = true; true }
                            Key.DirectionLeft -> { seekBy(-stepMs); controls = true; true }
                            Key.DirectionRight -> { seekBy(stepMs); controls = true; true }
                            Key.DirectionUp, Key.DirectionDown -> { controls = true; true }
                            else -> false
                        }
                    } else false
                }
            }
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                    this.player = player
                    useController = false
                    isFocusable = false
                    keepScreenOn = true
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    setShowBuffering(PlayerView.SHOW_BUFFERING_WHEN_PLAYING)
                }
            },
            modifier = if (panel == Panel.Settings) Modifier.align(Alignment.CenterStart).fillMaxWidth(.63f)
                .padding(start = 28.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)) else Modifier.fillMaxSize(),
        )

        val si = info

        // Thumbnail + spinner while the video is being fetched — feels instant instead of a black screen.
        AnimatedVisibility(!firstFrame && !audioOnly && error == null && !blocked && !botCheck, enter = fadeIn(), exit = fadeOut(tween(400))) {
            Box(Modifier.fillMaxSize()) {
                AsyncImage(video.thumbnail, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Color(0x99000000)))
                Spinner(Modifier.fillMaxSize())
            }
        }

        // Audio-only: dimmed thumbnail with a headphones badge instead of the video.
        if (audioOnly && si != null && error == null) {
            Box(Modifier.fillMaxSize()) {
                AsyncImage(video.thumbnail ?: si.thumbnails.best(), null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                Box(Modifier.fillMaxSize().background(Color(0xD9101010)))
                Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(YtIcons.Headphones, null, tint = BrandRed, modifier = Modifier.size(64.dp))
                    Spacer(Modifier.height(10.dp))
                    Text("Audio only", color = BrandText, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                    Text("Press the headphones button again to bring the video back", color = SubText, fontSize = 12.sp)
                }
            }
        }

        if (!controls && !playing && si != null && !ended && error == null && (firstFrame || audioOnly)) {
            Icon(YtIcons.Pause, null, tint = Color.White, modifier = Modifier.align(Alignment.Center).size(56.dp))
        }

        if (controls && panel == Panel.None && si != null) {
            Box(Modifier.fillMaxWidth().height(155.dp).background(Brush.verticalGradient(listOf(Color(0xB0000000), Color.Transparent)))) {
                PlaybackTitle(si.name, si.uploaderName.orEmpty(), si.viewCount,
                    runCatching { si.uploadDate?.let { timeAgo(it.instant.toEpochMilli()) } }.getOrNull() ?: video.uploaded)
            }
        }
        if (panel == Panel.More) MoreVideos(suggestions, ::playNext) { panel = Panel.None }
        AnimatedVisibility(
            visible = panel == Panel.None && (controls || !firstFrame) && (si != null || error == null) && !blocked && !botCheck,
            enter = fadeIn(tween(180)) + slideInVertically(tween(220)) { it / 6 },
            exit = fadeOut(tween(220)) + slideOutVertically(tween(220)) { it / 6 },
            modifier = Modifier.align(Alignment.BottomStart),
        ) {
            val channel = Channel(
                si?.uploaderUrl ?: video.channelUrl.orEmpty(),
                si?.uploaderName ?: video.channel,
                si?.uploaderAvatars?.best(68) ?: video.avatar,
            )
            Column(
                Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xCC000000), Color(0xF2000000))))
                    .padding(top = 60.dp, bottom = 6.dp)
            ) {
                if (si != null) {
                    // Seek bar
                    Row(
                        Modifier.padding(start = 40.dp, end = 40.dp, top = 14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        SeekBar(
                            position = position, duration = duration, buffered = buffered, segments = segments,
                            chapterStarts = chapters.map { it.startMs },
                            scrub = scrubPos,
                            onScrub = { scrubPos = it },
                            onSeekTo = { ms -> player.seekTo(ms); position = ms },
                            onCenter = ::togglePlay,
                            preview = { ms -> SeekPreview(frames, ms, chapterAt(ms)) },
                            modifier = Modifier.weight(1f).onFocusChanged { seeking = it.isFocused },
                        )
                        Spacer(Modifier.width(14.dp))
                        val shown = scrubPos ?: position
                        Text(
                            if (duration > 0) "${formatDuration(shown / 1000).ifEmpty { "0:00" }} / ${formatDuration(duration / 1000)}" else "LIVE",
                            fontSize = 13.sp, color = Color.White,
                        )
                    }

                    // Buttons
                    Row(
                        Modifier.padding(start = 34.dp, end = 40.dp, top = 10.dp).focusRestorer(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        if (channel.url.isNotEmpty()) {
                            PillButton(channel.name, onClick = { nav.channel(channel.url) })
                            SubscribeButton(channel)
                        }
                        CtrlButton(Icons.Default.Info, onClick = { panel = Panel.Info })
                        Spacer(Modifier.weight(1f))
                        CtrlButton(YtIcons.FastRewind, onClick = { seekBy(-stepMs) })
                        CtrlButton(if (playing) YtIcons.Pause else Icons.Default.PlayArrow, onClick = ::togglePlay, modifier = Modifier.focusRequester(seekFocus))
                        CtrlButton(YtIcons.FastForward, onClick = { seekBy(stepMs) })
                        if (upNext.isNotEmpty()) CtrlButton(YtIcons.SkipNext, onClick = { playNext(upNext.first()) })
                        Spacer(Modifier.weight(1f))
                        if (hasCaptions) {
                            CtrlButton(YtIcons.ClosedCaption, active = captionsOn, onClick = {
                                captionsOn = !captionsOn
                                History.captions = captionsOn
                                applyCaptions()
                                toast = if (captionsOn) "Captions on" else "Captions off"
                            })
                        }
                        val current = Video(url, si.name, si.uploaderName.orEmpty(), si.thumbnails.best(), si.duration, channelUrl = si.uploaderUrl, avatar = si.uploaderAvatars.best(68))
                        val liked = url in History.liked
                        CtrlButton(
                            Icons.Default.ThumbUp,
                            active = liked,
                            onClick = { FeedSettings.like(current); toast = if (!liked) "Added to Liked videos" else "Removed from Liked videos" },
                        )
                        CtrlButton(YtIcons.ThumbDown, { FeedSettings.dislike(current) }, active = current.feedId in FeedSettings.disliked)
                        val saved = url in History.watchLater
                        CtrlButton(
                            YtIcons.WatchLater, active = saved,
                            onClick = { History.watchLater.toggle(current); toast = if (!saved) "Saved to Watch later" else "Removed from Watch later" },
                        )
                        if (chapters.isNotEmpty()) CtrlButton(YtIcons.Chapters, onClick = { panel = Panel.Chapters })
                        if (!isLiveStream(si)) {
                            CtrlButton(YtIcons.Headphones, active = audioOnly, onClick = {
                                audioOnly = !audioOnly
                                firstFrame = false
                                load(si, player.currentPosition)
                                toast = if (audioOnly) "Audio only" else "Video on"
                            })
                        }
                        CtrlButton(YtIcons.PlaylistAdd, onClick = { savingToPlaylist = true })
                        CtrlButton(YtIcons.Comment, onClick = { comments = true })
                        CtrlButton(Icons.Default.Settings, onClick = { panel = Panel.Settings })
                    }

                    MorePreview(suggestions)
                }
            }
        }

        AnimatedVisibility(
            panel == Panel.Settings && si != null,
            enter = slideInHorizontally { it } + fadeIn(),
            exit = slideOutHorizontally { it } + fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            if (si != null) SettingsPanel(
                qualities = StreamPicker.qualities(si),
                currentHeight = height,
                speed = speed,
                extra = {
                    if (previous != null) MenuItem("Previous video", false, { playNext(previous) })
                    MenuItem("Autoplay", autoplay, { autoplay = !autoplay; History.autoplay = autoplay })
                    if (!isLiveStream(si)) MenuItem("Loop this video", loop, {
                        loop = !loop
                        player.repeatMode = if (loop) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                    })
                    if (manual.isNotEmpty()) MenuItem("Queue (${manual.size})", false, { queueEditor = true })
                    val tracks = si.audioStreams.filter { !it.audioTrackId.isNullOrBlank() && !it.audioTrackName.isNullOrBlank() }.distinctBy { it.audioTrackId }
                    if (tracks.size > 1 && !audioOnly && !isLiveStream(si)) tracks.forEach { track ->
                        MenuItem("Audio: ${track.audioTrackName}", audioId == track.audioTrackId, {
                            audioId = track.audioTrackId; load(si, player.currentPosition); panel = Panel.None
                        })
                    }
                },
                onQuality = { h ->
                    panel = Panel.None
                    if (h != height) { height = h; load(si, player.currentPosition) }
                },
                onSpeed = { s -> speed = s; player.setPlaybackSpeed(s); panel = Panel.None },
            )
        }

        AnimatedVisibility(
            panel == Panel.Info && si != null,
            enter = slideInHorizontally { it } + fadeIn(),
            exit = slideOutHorizontally { it } + fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            if (si != null) InfoPanel(si)
        }

        AnimatedVisibility(
            panel == Panel.Chapters && chapters.isNotEmpty(),
            enter = slideInHorizontally { it } + fadeIn(),
            exit = slideOutHorizontally { it } + fadeOut(),
            modifier = Modifier.align(Alignment.CenterEnd),
        ) {
            ChaptersPanel(chapters, current = chapterAt(position)) { ch ->
                panel = Panel.None
                player.seekTo(ch.startMs)
                position = ch.startMs
            }
        }

        if (savingToPlaylist && si != null) {
            SaveToPlaylistDialog(
                Video(url, si.name, si.uploaderName.orEmpty(), si.thumbnails.best(), si.duration, channelUrl = si.uploaderUrl, avatar = si.uploaderAvatars.best(68)),
                onDismiss = { savingToPlaylist = false },
                onSaved = { name -> toast = "Saved to $name" },
            )
        }

        // Big "Up next" card while the autoplay countdown runs, like YouTube.
        if (countdown > 0) upNext.firstOrNull()?.let { next ->
            Row(
                Modifier.align(Alignment.TopEnd).padding(28.dp).width(380.dp)
                    .background(Color(0xE6181818), RoundedCornerShape(12.dp)).padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                AsyncImage(next.thumbnail, null, contentScale = ContentScale.Crop,
                    modifier = Modifier.width(140.dp).height(79.dp).clip(RoundedCornerShape(8.dp)).background(Chip))
                Spacer(Modifier.width(12.dp))
                Column {
                    Text("Up next in $countdown", color = BrandRed, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                    Text(next.title, color = BrandText, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text("Press any button to cancel", color = SubText, fontSize = 11.sp)
                }
            }
        }

        toast?.let {
            Text(
                it,
                color = Color.White,
                fontSize = 14.sp,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(28.dp)
                    .background(Color(0xCC000000), RoundedCornerShape(8.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp),
            )
        }

        if (firstFrame && buffering && error == null) Spinner(Modifier.fillMaxSize())
        if (comments) Discussion(url) { comments = false }
        if (queueEditor) OrderDialog(null) { queueEditor = false }
        error?.let { message ->
            val retry = remember { FocusRequester() }
            LaunchedEffect(message) { retry.requestFocus() }
            Column(Modifier.fillMaxSize().background(Color.Black), horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center) {
                Text(message, color = Color.White, modifier = Modifier.padding(24.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Pill("Retry", false, { attempt++ }, Modifier.focusRequester(retry))
                    Pill("Open in YouTube", false, { openInYouTubeApp(context, url) })
                    Pill("Back", false, onExit)
                }
            }
        }

        if (blocked) BlockedVideoPanel(url, video.title, video.thumbnail, onBack = onExit)
    }
}

/**
 * YouTube-style seek bar. ←/→ move a preview position (hold to go faster) with a thumbnail of
 * that moment; the jump happens when you stop pressing, so the TV isn't asked to seek on every press.
 */
@Composable
internal fun SeekBar(
    position: Long,
    duration: Long,
    buffered: Long,
    segments: List<SponsorBlock.Segment>,
    chapterStarts: List<Long>,
    scrub: Long?,
    onScrub: (Long?) -> Unit,
    onSeekTo: (Long) -> Unit,
    onCenter: () -> Unit,
    preview: @Composable (Long) -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val barHeight = if (focused) 6.dp else 4.dp
    val knob = if (focused) 16.dp else 10.dp
    LaunchedEffect(scrub) {
        val target = scrub ?: return@LaunchedEffect
        delay(650)
        onSeekTo(target)
        onScrub(null)
    }
    BoxWithConstraints(
        modifier
            .height(20.dp)
            .onFocusChanged {
                focused = it.isFocused
                if (!it.isFocused && scrub != null) { onSeekTo(scrub); onScrub(null) }
            }
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown || duration <= 0) return@onKeyEvent false
                val step = when {
                    e.nativeKeyEvent.repeatCount > 20 -> 60_000L
                    e.nativeKeyEvent.repeatCount > 6 -> 30_000L
                    else -> History.seekSeconds * 1000L
                }
                when (e.key.nativeKeyCode) {
                    android.view.KeyEvent.KEYCODE_DPAD_LEFT -> { onScrub(((scrub ?: position) - step).coerceIn(0, duration)); true }
                    android.view.KeyEvent.KEYCODE_DPAD_RIGHT -> { onScrub(((scrub ?: position) + step).coerceIn(0, duration)); true }
                    android.view.KeyEvent.KEYCODE_DPAD_CENTER, android.view.KeyEvent.KEYCODE_ENTER -> {
                        if (scrub != null) { onSeekTo(scrub); onScrub(null) } else onCenter()
                        true
                    }
                    else -> false
                }
            }
            .focusable(),
        contentAlignment = Alignment.CenterStart,
    ) {
        val w = maxWidth
        val shown = scrub ?: position
        val f = if (duration > 0) (shown.toFloat() / duration).coerceIn(0f, 1f) else 0f
        val b = if (duration > 0) (buffered.toFloat() / duration).coerceIn(0f, 1f) else 0f
        Box(Modifier.fillMaxWidth().height(barHeight).background(Color(0x66FFFFFF))) {
            Box(Modifier.fillMaxHeight().fillMaxWidth(b).background(Color(0x99FFFFFF)))
            if (duration > 0) segments.forEach { s ->
                Box(
                    Modifier
                        .offset(x = w * (s.startMs.toFloat() / duration))
                        .width(w * ((s.endMs - s.startMs).toFloat() / duration))
                        .fillMaxHeight()
                        .background(Color(0xFF00D400))
                )
            }
            Box(Modifier.fillMaxHeight().fillMaxWidth(f).background(YtRed))
            // Chapter gaps
            if (duration > 0) chapterStarts.filter { it > 0 }.forEach { start ->
                Box(Modifier.offset(x = w * (start.toFloat() / duration)).width(3.dp).fillMaxHeight().background(Color.Black))
            }
        }
        if (knob > 0.dp) {
            Box(
                Modifier
                    .offset(x = w * f - knob / 2)
                    .size(knob)
                    .background(Color.White, CircleShape)
            )
        }
        // Preview picture above the knob while skipping
        if (scrub != null && focused) {
            val x = (w * f - PreviewWidth / 2).coerceIn(0.dp, (w - PreviewWidth).coerceAtLeast(0.dp))
            Box(Modifier.offset(x = x, y = -(PreviewHeight + 34.dp))) { preview(scrub) }
        }
    }
}

@Composable
private fun ChaptersPanel(chapters: List<Chapter>, current: String?, onPick: (Chapter) -> Unit) {
    val first = remember { FocusRequester() }
    val currentIndex = chapters.indexOfLast { it.title == current }.coerceAtLeast(0)
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    Column(
        Modifier.fillMaxHeight().width(340.dp).background(Color(0xF2181818))
            .verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text("Chapters", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.padding(8.dp))
        chapters.forEachIndexed { i, ch ->
            Surface(
                onClick = { onPick(ch) },
                modifier = Modifier.fillMaxWidth().then(if (i == currentIndex) Modifier.focusRequester(first) else Modifier),
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = if (i == currentIndex) Color(0x33FFFFFF) else Color.Transparent,
                    contentColor = Color.White, focusedContainerColor = Color.White, focusedContentColor = Color.Black,
                ),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
            ) {
                Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(ch.thumbnail, null, contentScale = ContentScale.Crop,
                        modifier = Modifier.width(96.dp).height(54.dp).clip(RoundedCornerShape(6.dp)).background(Chip))
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(ch.title, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        Text(formatDuration(ch.startMs / 1000).ifEmpty { "0:00" }, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

private fun isLiveStream(si: StreamInfo) =
    si.streamType == org.schabi.newpipe.extractor.stream.StreamType.LIVE_STREAM ||
        si.streamType == org.schabi.newpipe.extractor.stream.StreamType.AUDIO_LIVE_STREAM

@Composable
internal fun CtrlButton(icon: ImageVector, onClick: () -> Unit, label: String? = null, active: Boolean = false, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(24.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (active) Color(0x77FFFFFF) else Color(0x66151515),
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.08f),
    ) {
        Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, modifier = Modifier.size(22.dp))
            if (label != null) {
                Spacer(Modifier.width(6.dp))
                Text(label, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun PillButton(text: String, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(20.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Chip,
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
    ) {
        Text(
            text, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp).widthIn(max = 160.dp),
        )
    }
}

@Composable
internal fun MenuItem(text: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color(0xFF152440),
            contentColor = Color.White,
            focusedContainerColor = Color(0xFFB0DEFF),
            focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
    ) {
        Text((if (selected) "✓  " else "     ") + text, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp))
    }
}

@Composable
private fun SettingsPanel(
    qualities: List<Int>,
    currentHeight: Int,
    speed: Float,
    extra: @Composable () -> Unit,
    onQuality: (Int) -> Unit,
    onSpeed: (Float) -> Unit,
) {
    val first = remember { FocusRequester() }
    val selected = if (currentHeight == 0) 0 else qualities.firstOrNull { it <= currentHeight } ?: qualities.lastOrNull()
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    Column(
        Modifier
            .fillMaxHeight()
            .fillMaxWidth(.36f)
            .background(Color(0xFF091225))
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text("Settings", fontSize = 21.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.padding(8.dp))
        extra()
        Text("Quality", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.padding(8.dp))
        if (qualities.isNotEmpty()) MenuItem("Auto • screen size", selected == 0, { onQuality(0) }, if (selected == 0) Modifier.focusRequester(first) else Modifier)
        qualities.forEach { h ->
            MenuItem(
                "${h}p" + if (h >= 2160) " 4K" else if (h >= 720) " HD" else "",
                h == selected, { onQuality(h) },
                if (h == selected) Modifier.focusRequester(first) else Modifier,
            )
        }
        Text("Playback speed", fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.padding(start = 8.dp, top = 16.dp, bottom = 8.dp))
        listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 1.75f, 2f).forEach { s ->
            MenuItem(if (s == 1f) "Normal" else "${s}x", s == speed, { onSpeed(s) },
                if (qualities.isEmpty() && s == speed) Modifier.focusRequester(first) else Modifier)
        }
    }
}

@Composable
private fun InfoPanel(si: StreamInfo) {
    val scroll = rememberScrollState()
    val focus = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    Column(
        Modifier
            .fillMaxHeight()
            .width(420.dp)
            .background(Color(0xF2181818))
            .focusRequester(focus)
            .onKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onKeyEvent false
                when (e.key) {
                    Key.DirectionDown -> { scope.launch { scroll.animateScrollBy(220f) }; true }
                    Key.DirectionUp -> { scope.launch { scroll.animateScrollBy(-220f) }; true }
                    else -> false
                }
            }
            .focusable()
            .verticalScroll(scroll)
            .padding(24.dp),
    ) {
        Text(si.name, fontSize = 18.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text(si.uploaderName.orEmpty(), fontSize = 14.sp, color = SubText)
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
            Stat(formatCount(si.likeCount).ifEmpty { "—" }, "Likes")
            Stat(formatCount(si.viewCount).ifEmpty { "—" }, "Views")
            Stat(runCatching { si.uploadDate?.instant?.atZone(java.time.ZoneId.systemDefault())?.toLocalDate()?.toString() }.getOrNull() ?: si.textualUploadDate.orEmpty(), "Uploaded")
        }
        Spacer(Modifier.height(16.dp))
        val desc = runCatching { si.description?.content() }.getOrNull().orEmpty()
        Text(
            android.text.Html.fromHtml(desc, android.text.Html.FROM_HTML_MODE_COMPACT).toString().trim().ifEmpty { "No description" },
            fontSize = 13.sp, lineHeight = 19.sp, color = Color(0xFFDDDDDD),
        )
    }
}

@Composable
private fun Stat(value: String, label: String) {
    Column {
        Text(value, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text(label, fontSize = 11.sp, color = SubText)
    }
}

private suspend fun androidx.compose.foundation.ScrollState.animateScrollBy(px: Float) {
    animateScrollTo((value + px).toInt().coerceIn(0, maxValue))
}
