package com.aditya.adfreetube.ui

import android.view.Gravity
import android.webkit.WebView
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.aditya.adfreetube.data.Channel
import com.aditya.adfreetube.data.History
import com.aditya.adfreetube.data.FeedSettings
import com.aditya.adfreetube.data.feedId
import com.aditya.adfreetube.data.Video
import com.aditya.adfreetube.data.formatDuration
import kotlinx.coroutines.delay
import org.json.JSONArray

/** Keep the WebView attached to its hardware window while the remote changes panels. */
internal class EmbeddedControls(
    private val web: WebView,
    private val video: Video?,
    private val choices: List<Video>,
    private val pick: (Video) -> Unit,
) : FrameLayout(web.context) {
    private enum class Page { Hidden, Playback, Videos, Settings, Speed }
    private var page by mutableStateOf(Page.Hidden)
    private var seeking = false
    private val hide = Runnable { if (page == Page.Playback) open(Page.Hidden) }
    private val overlay = ComposeView(context)

    init {
        visibility = GONE
        addView(overlay, LayoutParams(-1, -1))
        overlay.setContent {
            MaterialTheme(colorScheme = TvColors) {
                when (page) {
                    Page.Hidden -> Unit
                    Page.Videos -> MoreVideos(choices, pick) { showMenu() }
                    Page.Playback -> Playback()
                    Page.Settings, Page.Speed -> Settings()
                }
            }
        }
    }

    private fun open(next: Page) {
        page = next
        seeking = false
        val side = next == Page.Settings || next == Page.Speed
        val parentWidth = (web.parent as FrameLayout).width
        web.layoutParams = if (side) LayoutParams((parentWidth * .60f).toInt(),
            (parentWidth * .60f * 9 / 16).toInt(), Gravity.CENTER_VERTICAL or Gravity.START).apply {
            marginStart = (parentWidth * .02f).toInt()
        } else LayoutParams(-1, -1)
        visibility = if (next == Page.Hidden) GONE else VISIBLE
        web.isFocusable = next == Page.Hidden
        if (next == Page.Hidden) web.requestFocus() else overlay.requestFocus()
        onRemoteInput()
    }

    fun showMenu(browse: Boolean = false) = open(if (browse && choices.isNotEmpty()) Page.Videos else Page.Playback)
    fun back() = open(when (page) {
        Page.Speed -> Page.Settings
        Page.Settings, Page.Videos -> Page.Playback
        else -> Page.Hidden
    })

    fun browseDown(): Boolean {
        if (page != Page.Playback || seeking || choices.isEmpty()) return false
        showMenu(true)
        return true
    }

    fun onRemoteInput() {
        removeCallbacks(hide)
        if (page == Page.Playback) postDelayed(hide, 8000)
    }

    override fun onDetachedFromWindow() {
        removeCallbacks(hide)
        super.onDetachedFromWindow()
    }

    private fun command(js: String) {
        web.evaluateJavascript("{const p=window.player;if(p?.playVideo){$js;}}", null)
    }

    @Composable
    private fun Playback() {
        val seek = History.seekSeconds
        var discussion by remember { mutableStateOf(false) }
        var save by remember { mutableStateOf(false) }
        if (video != null && discussion) Discussion(video.url) { discussion = false }
        if (video != null && save) SaveToPlaylistDialog(video, onDismiss = { save = false })
        val play = remember { FocusRequester() }
        var playing by remember { mutableStateOf(true) }
        var position by remember { mutableLongStateOf(0) }
        var duration by remember { mutableLongStateOf(0) }
        var scrub by remember { mutableStateOf<Long?>(null) }
        val toggle = { command("p.getPlayerState()===1?p.pauseVideo():p.playVideo()") }
        LaunchedEffect(Unit) {
            play.requestFocus()
            while (true) {
                web.evaluateJavascript("(function(){const p=window.player;return p?.getDuration?[p.getCurrentTime(),p.getDuration(),p.getPlayerState()]:[]})()") { json ->
                    val values = runCatching { JSONArray(json) }.getOrNull() ?: return@evaluateJavascript
                    if (values.length() == 3) {
                        position = values.optLong(0, 0) * 1000
                        duration = values.optLong(1, 0) * 1000
                        playing = values.optInt(2) == 1
                    }
                }
                delay(750)
            }
        }
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
            0f to Color(0xB0000000), .3f to Color.Transparent, .48f to Color.Transparent, 1f to Color(0xEC000000)))) {
            if (video != null) PlaybackTitle(video.title, video.channel, video.views, video.uploaded)
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 44.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatDuration((scrub ?: position) / 1000).ifBlank { "0:00" }, color = Color.White, fontSize = 12.sp)
                    Text(if (video?.isLive == true) "LIVE" else formatDuration(duration / 1000), color = Color.White, fontSize = 12.sp)
                }
                SeekBar(position, duration, 0, emptyList(), emptyList(), scrub, { scrub = it },
                    { command("p.seekTo(${it / 1000},true)") }, toggle, {},
                    Modifier.fillMaxWidth().padding(horizontal = 44.dp).onFocusChanged { seeking = it.isFocused })
                Box(Modifier.fillMaxWidth().padding(horizontal = 44.dp, vertical = 6.dp)) {
                    Row(Modifier.align(Alignment.CenterStart), horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        if (video?.avatar != null) AsyncImage(video.avatar, video.channel, modifier = Modifier.size(34.dp).clip(CircleShape))
                        video?.channelUrl?.takeIf { it.isNotBlank() }?.let { SubscribeButton(Channel(it, video.channel, video.avatar)) }
                    }
                    Row(Modifier.align(Alignment.Center), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        CtrlButton(YtIcons.FastRewind, { command("p.seekTo(Math.max(0,p.getCurrentTime()-$seek),true)") })
                        CtrlButton(if (playing) YtIcons.Pause else Icons.Default.PlayArrow, toggle, modifier = Modifier.focusRequester(play))
                        CtrlButton(YtIcons.FastForward, { command("p.seekTo(p.getCurrentTime()+$seek,true)") })
                    }
                    Row(Modifier.align(Alignment.CenterEnd), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (choices.isNotEmpty()) CtrlButton(YtIcons.SkipNext, { pick(choices.first()) })
                        if (video != null && video.title.isNotBlank()) {
                            CtrlButton(YtIcons.ThumbUp, { FeedSettings.like(video) }, active = video.url in History.liked)
                            CtrlButton(YtIcons.ThumbDown, { FeedSettings.dislike(video) }, active = video.feedId in FeedSettings.disliked)
                            CtrlButton(YtIcons.WatchLater, { History.watchLater.toggle(video) }, active = video.url in History.watchLater)
                            CtrlButton(YtIcons.Comment, { removeCallbacks(hide); discussion = true })
                            CtrlButton(YtIcons.PlaylistAdd, { removeCallbacks(hide); save = true })
                        }
                        CtrlButton(Icons.Default.Settings, { open(Page.Settings) })
                    }
                }
                MorePreview(choices)
            }
        }
    }

    @Composable
    private fun Settings() {
        var autoplay by remember { mutableStateOf(History.autoplay) }
        val first = remember { FocusRequester() }
        var speeds by remember { mutableStateOf(listOf<Double>()) }
        var rate by remember { mutableStateOf(1.0) }
        var muted by remember { mutableStateOf(false) }
        LaunchedEffect(page) {
            first.requestFocus()
            web.evaluateJavascript("(function(){const p=window.player;return p?.getPlaybackRate?[p.getPlaybackRate(),p.isMuted(),p.getAvailablePlaybackRates()]:[]})()") { raw ->
                val data = runCatching { JSONArray(raw) }.getOrNull() ?: return@evaluateJavascript
                rate = data.optDouble(0, 1.0)
                muted = data.optBoolean(1)
                val rates = data.optJSONArray(2) ?: return@evaluateJavascript
                speeds = List(rates.length()) { rates.optDouble(it) }.filter { it in .25..4.0 }
            }
        }
        Box(Modifier.fillMaxSize()) {
            Column(Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(.36f).background(Color(0xFF091225))
                .verticalScroll(rememberScrollState()).padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(if (page == Page.Speed) "Playback speed" else "Settings", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 21.sp)
                if (page == Page.Speed) {
                    MenuItem("Back to settings", false, ::back, Modifier.focusRequester(first))
                    speeds.forEach { s -> MenuItem(if (s == 1.0) "Normal" else "$s×", s == rate, {
                        command("p.setPlaybackRate($s)"); back()
                    }) }
                } else {
                    Text("Quality  •  Auto (YouTube)", color = SubText, fontSize = 14.sp)
                    MenuItem("Speed  •  ${if (rate == 1.0) "Normal" else "$rate×"}   ›", false,
                        { if (speeds.isNotEmpty()) open(Page.Speed) }, Modifier.focusRequester(first))
                    MenuItem(if (muted) "Unmute" else "Mute", muted, {
                        command(if (muted) "p.unMute()" else "p.mute()"); muted = !muted
                    })
                    MenuItem("Autoplay", autoplay, { autoplay = !autoplay; History.autoplay = autoplay })
                    MenuItem("Restart video", false, { command("p.seekTo(0,true);p.playVideo()"); open(Page.Hidden) })
                    MenuItem("Close", false, { open(Page.Hidden) })
                }
            }
        }
    }
}
