package com.aditya.adfreetube.phone

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import androidx.compose.runtime.mutableStateListOf
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.aditya.adfreetube.data.Video
import com.aditya.adfreetube.data.YouTube
import com.aditya.adfreetube.net.OkHttpDownloader
import com.aditya.adfreetube.player.StreamDownload
import com.aditya.adfreetube.player.StreamPicker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Offline videos/audio, saved in the app's own storage (removed if the app is uninstalled). */
object Downloads {
    enum class State { Queued, Downloading, Done, Failed }

    data class Item(
        val video: Video,
        val audioOnly: Boolean,
        val height: Int,
        val state: State,
        val doneBytes: Long = 0,
        val totalBytes: Long = 0,
        val error: String? = null,
        val dir: File,
    ) {
        val id get() = dir.name
        val done get() = state == State.Done
        val videoFile get() = File(dir, "video.mp4").takeIf { !audioOnly }
        val audioFile get() = File(dir, "audio.m4a")
        val thumbFile get() = File(dir, "thumb.jpg").takeIf { it.exists() }
        val progress get() = if (totalBytes > 0) (doneBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
    }

    val items = mutableStateListOf<Item>()
    private lateinit var root: File
    private lateinit var app: Context

    fun init(context: Context) {
        app = context.applicationContext
        root = File(context.getExternalFilesDir(null) ?: context.filesDir, "downloads").apply { mkdirs() }
        items.clear()
        root.listFiles()?.filter { File(it, "info.json").exists() }?.sortedByDescending { it.lastModified() }?.forEach { dir ->
            runCatching {
                val o = JSONObject(File(dir, "info.json").readText())
                val state = runCatching { State.valueOf(o.getString("state")) }.getOrDefault(State.Failed)
                items += Item(
                    video = Video(o.getString("url"), o.getString("title"), o.optString("channel"), o.optString("thumb").ifEmpty { null }, o.optLong("dur", -1),
                        channelUrl = o.optString("channelUrl").ifEmpty { null }),
                    audioOnly = o.optBoolean("audioOnly"),
                    height = o.optInt("height"),
                    // Unfinished downloads resume when the app starts the service again.
                    state = if (state == State.Downloading) State.Queued else state,
                    totalBytes = o.optLong("total"),
                    doneBytes = o.optLong("done"),
                    dir = dir,
                )
            }
        }
        if (items.any { it.state == State.Queued }) startService()
    }

    fun find(url: String) = items.firstOrNull { it.video.url == url }

    fun add(video: Video, audioOnly: Boolean) {
        if (find(video.url)?.state.let { it == State.Done || it == State.Downloading || it == State.Queued }) return
        find(video.url)?.let { remove(it) }
        val id = com.aditya.adfreetube.data.Takeout.videoId(video.url) ?: video.url.hashCode().toString()
        val dir = File(root, id).apply { mkdirs() }
        val item = Item(video, audioOnly, if (audioOnly) 0 else PhoneSettings.downloadQuality, State.Queued, dir = dir)
        items.add(0, item)
        save(item)
        startService()
    }

    fun remove(item: Item) {
        items.removeAll { it.id == item.id }
        item.dir.deleteRecursively()
    }

    fun retry(item: Item) {
        update(item.copy(state = State.Queued, error = null))
        startService()
    }

    internal fun update(item: Item) {
        val i = items.indexOfFirst { it.id == item.id }
        if (i >= 0) items[i] = item
        save(item)
    }

    private fun save(item: Item) {
        val v = item.video
        File(item.dir, "info.json").writeText(
            JSONObject().put("url", v.url).put("title", v.title).put("channel", v.channel).put("thumb", v.thumbnail ?: "")
                .put("dur", v.durationSec).put("channelUrl", v.channelUrl ?: "").put("audioOnly", item.audioOnly)
                .put("height", item.height).put("state", item.state.name).put("total", item.totalBytes).put("done", item.doneBytes).toString()
        )
    }

    private fun startService() {
        val i = Intent(app, DownloadService::class.java)
        runCatching { if (Build.VERSION.SDK_INT >= 26) app.startForegroundService(i) else app.startService(i) }
    }

    /** Downloads one item; called by the service. */
    internal suspend fun run(item: Item, onProgress: (Item) -> Unit) = withContext(Dispatchers.IO) {
        var cur = item.copy(state = State.Downloading, error = null)
        withContext(Dispatchers.Main) { update(cur) }
        try {
            val si = YouTube.stream(item.video.url, forceFresh = true)
            // Video picture for the offline list / notification
            runCatching {
                val thumb = File(item.dir, "thumb.jpg")
                if (!thumb.exists()) si.thumbnails.maxByOrNull { it.height }?.url?.let { url ->
                    OkHttpDownloader.instance.client.newCall(okhttp3.Request.Builder().url(url).build()).execute().use { r ->
                        r.body?.bytes()?.let { thumb.writeBytes(it) }
                    }
                }
            }
            val (video, audio) = StreamPicker.downloadStreams(si, item.height.coerceAtLeast(144))
            requireNotNull(audio) { "No downloadable audio" }
            if (!item.audioOnly) requireNotNull(video) { "No downloadable video" }
            val vSize = if (item.audioOnly) 0 else StreamDownload.size(video!!.content).coerceAtLeast(0)
            val aSize = StreamDownload.size(audio.content).coerceAtLeast(0)
            cur = cur.copy(totalBytes = vSize + aSize, height = video?.height?.let { minOf(it, video.width) } ?: 0)
            var last = 0L
            fun report(done: Long) {
                if (done - last < 512 * 1024 && done < cur.totalBytes) return
                last = done
                cur = cur.copy(doneBytes = done)
                onProgress(cur)
            }
            if (!item.audioOnly) StreamDownload.download(video!!.content, File(item.dir, "video.mp4"), { report(it) }, { true })
            val vDone = if (item.audioOnly) 0 else File(item.dir, "video.mp4").length()
            StreamDownload.download(audio.content, File(item.dir, "audio.m4a"), { report(vDone + it) }, { true })
            cur = cur.copy(state = State.Done, doneBytes = cur.totalBytes)
        } catch (e: Exception) {
            cur = cur.copy(state = State.Failed, error = e.message ?: e.toString())
        }
        withContext(Dispatchers.Main) { update(cur) }
        cur
    }

    fun formatSize(bytes: Long): String = when {
        bytes >= 1L shl 30 -> "%.1f GB".format(bytes / (1L shl 30).toDouble())
        bytes >= 1L shl 20 -> "%.0f MB".format(bytes / (1L shl 20).toDouble())
        else -> "${bytes / 1024} KB"
    }
}

/** Runs downloads one at a time with a progress notification, even when the app is closed. */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var running = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, notification("Preparing download…", 0f, true),
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0,
        )
        if (!running) {
            running = true
            scope.launch {
                while (true) {
                    val next = Downloads.items.lastOrNull { it.state == Downloads.State.Queued } ?: break
                    val nm = getSystemService(NOTIFICATION_SERVICE) as android.app.NotificationManager
                    Downloads.run(next) { p ->
                        scope.launch {
                            Downloads.update(p)
                            nm.notify(NOTIFICATION_ID, notification(p.video.title, p.progress, false))
                        }
                    }
                }
                running = false
                ServiceCompat.stopForeground(this@DownloadService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun notification(title: String, progress: Float, indeterminate: Boolean): Notification {
        val open = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java).putExtra("open", "downloads"),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return NotificationCompat.Builder(this, PhoneApp.DOWNLOADS_CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle("Downloading")
            .setContentText(title)
            .setProgress(100, (progress * 100).toInt(), indeterminate)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(open)
            .build()
    }

    override fun onDestroy() {
        scope.coroutineContext[kotlinx.coroutines.Job]?.cancel()
        super.onDestroy()
    }

    companion object {
        const val NOTIFICATION_ID = 42
    }
}
