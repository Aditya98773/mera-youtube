package com.aditya.adfreetube.phone

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.aditya.adfreetube.data.History
import com.aditya.adfreetube.data.SponsorBlock
import com.aditya.adfreetube.data.Video
import com.aditya.adfreetube.data.YouTube
import com.aditya.adfreetube.data.best
import com.aditya.adfreetube.data.toVideos
import com.aditya.adfreetube.player.StreamPicker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.stream.StreamInfo

/**
 * The phone's one player. Lives outside the screens so it keeps playing in the background, in the
 * mini-player and in picture-in-picture, and is shared with the notification (PlaybackService).
 */
@OptIn(UnstableApi::class)
object PlayerHolder {
    lateinit var player: ExoPlayer
        private set
    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var loadJob: Job? = null
    private var tickJob: Job? = null

    var current by mutableStateOf<Video?>(null)
        private set
    var info by mutableStateOf<StreamInfo?>(null)
        private set
    var offline by mutableStateOf<Downloads.Item?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    /** YouTube refuses to serve this video to other apps (Made for Kids). */
    var blocked by mutableStateOf(false)
        private set
    var related by mutableStateOf<List<Video>>(emptyList())
        private set
    var queue by mutableStateOf<List<Video>>(emptyList())
        private set
    var quality by mutableStateOf("")
        private set
    var chosenHeight by mutableIntStateOf(0)
    var audioOnly by mutableStateOf(false)
        private set
    var speed by mutableFloatStateOf(1f)
        private set
    var segments by mutableStateOf<List<SponsorBlock.Segment>>(emptyList())
        private set
    var toast by mutableStateOf<String?>(null)

    /** Full watch page vs mini-player above the tabs. */
    var expanded by mutableStateOf(true)

    // polled playback state for the UI
    var position by mutableLongStateOf(0L)
        private set
    var duration by mutableLongStateOf(0L)
        private set
    var buffered by mutableLongStateOf(0L)
        private set
    var playing by mutableStateOf(false)
        private set
    var ended by mutableStateOf(false)
        private set

    fun init(context: Context) {
        app = context.applicationContext
        player = ExoPlayer.Builder(app)
            .setLoadControl(DefaultLoadControl.Builder().setBufferDurationsMs(15_000, 60_000, 1_000, 2_000).build())
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .setAudioAttributes(
                androidx.media3.common.AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                true,
            )
            .build()
        player.addListener(object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                ended = state == Player.STATE_ENDED
                if (ended) {
                    current?.let { History.savePosition(it.url, player.duration, player.duration) }
                    if (History.autoplay || queue.isNotEmpty()) next()
                }
            }

            override fun onPlayerError(e: PlaybackException) {
                val si = info ?: return
                // Links expire after a few hours: refetch once and continue where we were.
                if (!retried) {
                    retried = true
                    val pos = player.currentPosition
                    scope.launch {
                        runCatching { YouTube.stream(si.url, forceFresh = true) }
                            .onSuccess { fresh -> info = fresh; load(fresh, pos) }
                            .onFailure { error = "Playback error: ${e.errorCodeName}" }
                    }
                } else {
                    error = "Playback error: ${e.errorCodeName}"
                }
            }
        })
    }

    private var retried = false

    /** Highest quality right now: lower on mobile data when Data saver is on. */
    fun maxHeight(): Int {
        if (chosenHeight > 0) return chosenHeight
        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        return if (PhoneSettings.dataSaver && cm.isActiveNetworkMetered) PhoneSettings.mobileQuality else History.preferredQuality
    }

    fun play(video: Video, queue: List<Video> = emptyList(), startMs: Long = 0) {
        // Downloaded already? Play the file.
        Downloads.find(video.url)?.takeIf { it.done }?.let { playOffline(it); return }
        stopTicker()
        saveCurrentPosition()
        loadJob?.cancel()
        current = video
        offline = null
        info = null
        error = null
        blocked = false
        retried = false
        related = emptyList()
        segments = emptyList()
        this.queue = queue
        chosenHeight = 0
        expanded = true
        player.stop()
        player.clearMediaItems()
        startService()
        loadJob = scope.launch {
            runCatching { YouTube.stream(video.url) }
                .onSuccess { si ->
                    info = si
                    current = video.copy(
                        title = si.name,
                        channel = si.uploaderName.orEmpty(),
                        thumbnail = si.thumbnails.best() ?: video.thumbnail,
                        durationSec = si.duration,
                        channelUrl = si.uploaderUrl,
                        avatar = si.uploaderAvatars.best(68),
                        views = si.viewCount,
                    )
                    related = si.relatedItems.toVideos()
                    load(si, if (startMs > 0) startMs else History.resumePosition(video.url))
                    History.addWatched(current!!.copy(views = -1))
                    (queue.firstOrNull() ?: related.firstOrNull())?.let { YouTube.prefetch(it.url) }
                    if (History.sponsorBlock) segments = SponsorBlock.segments(si.id)
                }
                .onFailure {
                    if (YouTube.isBotCheck(it)) error = "YouTube is asking this phone to prove it's not a robot. It usually clears within a few hours; restarting your Wi-Fi often fixes it."
                    else if (it is ContentNotAvailableException && it !is PrivateContentException) blocked = true
                    else error = if (it is ReCaptchaException) "YouTube is temporarily blocking this network. Try again later." else it.message ?: it.toString()
                }
        }
    }

    private fun meta(si: StreamInfo) = MediaMetadata.Builder()
        .setTitle(si.name)
        .setArtist(si.uploaderName)
        .setArtworkUri(si.thumbnails.best(720)?.let(Uri::parse))
        .build()

    private fun load(si: StreamInfo, startMs: Long) {
        runCatching {
            (if (audioOnly) StreamPicker.pickAudioOnly(si, meta(si)) else null) ?: StreamPicker.pick(app, si, maxHeight(), meta(si))
        }.onSuccess { choice ->
            quality = choice.label
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !History.captions).build()
            player.setMediaSource(choice.source, startMs)
            player.setPlaybackSpeed(speed)
            player.prepare()
            player.play()
            startTicker()
        }.onFailure { error = it.message }
    }

    /** Plays a downloaded video from storage (no internet needed). */
    fun playOffline(item: Downloads.Item) {
        stopTicker()
        saveCurrentPosition()
        loadJob?.cancel()
        val video = item.video
        current = video
        offline = item
        info = null
        error = null
        blocked = false
        related = emptyList()
        segments = emptyList()
        queue = emptyList()
        expanded = true
        quality = if (item.audioOnly) "Audio" else "${item.height}p (offline)"
        val factory = ProgressiveMediaSource.Factory(DefaultDataSource.Factory(app))
        val meta = MediaMetadata.Builder().setTitle(video.title).setArtist(video.channel)
            .setArtworkUri(item.thumbFile?.let { Uri.fromFile(it) }).build()
        fun src(f: java.io.File) = factory.createMediaSource(MediaItem.Builder().setUri(Uri.fromFile(f)).setMediaMetadata(meta).build())
        val source = if (item.videoFile != null && !audioOnly) MergingMediaSource(true, src(item.videoFile!!), src(item.audioFile!!)) else src(item.audioFile!!)
        startService()
        player.setMediaSource(source, History.resumePosition(video.url))
        player.setPlaybackSpeed(speed)
        player.prepare()
        player.play()
        History.addWatched(video)
        startTicker()
    }

    fun next() {
        val nextVideo = queue.firstOrNull() ?: related.firstOrNull() ?: return
        play(nextVideo, if (queue.isNotEmpty()) queue.drop(1) else emptyList())
    }

    fun changeAudioOnly(on: Boolean) {
        if (audioOnly == on) return
        audioOnly = on
        val pos = player.currentPosition
        offline?.let { playOffline(it); player.seekTo(pos); return }
        info?.let { load(it, pos) }
        toast = if (on) "Audio only" else "Video on"
    }

    fun setQuality(h: Int) {
        chosenHeight = h
        info?.let { load(it, player.currentPosition) }
    }

    fun changeSpeed(s: Float) {
        speed = s
        player.setPlaybackSpeed(s)
    }

    fun togglePlay() {
        if (ended) { player.seekTo(0); player.play() } else if (player.isPlaying) player.pause() else player.play()
    }

    /** Stops playback and closes the player (mini-player ✕). */
    fun close() {
        saveCurrentPosition()
        stopTicker()
        loadJob?.cancel()
        player.stop()
        player.clearMediaItems()
        current = null
        info = null
        offline = null
        app.stopService(Intent(app, PlaybackService::class.java))
    }

    private fun saveCurrentPosition() {
        val v = current ?: return
        if (player.duration > 0 && !ended) History.savePosition(v.url, player.currentPosition, player.duration)
    }

    private fun startService() {
        runCatching { app.startService(Intent(app, PlaybackService::class.java)) }
    }

    private fun startTicker() {
        tickJob?.cancel()
        tickJob = scope.launch {
            val skipped = mutableSetOf<SponsorBlock.Segment>()
            var tick = 0
            while (isActive) {
                position = player.currentPosition
                duration = player.duration.coerceAtLeast(0)
                buffered = player.bufferedPosition
                playing = player.isPlaying
                segments.firstOrNull { position in it.startMs until it.endMs - 500 && it !in skipped }?.let {
                    skipped += it
                    player.seekTo(it.endMs)
                    toast = "Skipped ${it.category}"
                }
                if (++tick % 20 == 0) saveCurrentPosition()
                delay(250)
            }
        }
    }

    private fun stopTicker() {
        tickJob?.cancel()
        tickJob = null
    }
}
