package com.aditya.adfreetube.remote

import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.aditya.adfreetube.AppBus
import com.aditya.adfreetube.data.Video
import com.aditya.adfreetube.net.OkHttpDownloader
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import kotlin.random.Random

/**
 * Cast from the YouTube app on a phone, using YouTube's "Link with TV code" (the "lounge" protocol,
 * the same one YouTube's own TV apps use). After linking once, "Mera Youtube" appears in the phone's
 * Cast list; the phone can then start videos and pause / seek / skip / change volume.
 * Unofficial: YouTube may change it; it works while the app is open.
 */
object Lounge {
    private const val TAG = "Lounge"
    private const val BASE = "https://www.youtube.com/api/lounge"
    private const val APP = "mera-youtube"
    private const val NAME = "Mera Youtube"

    /** What the player screen exposes so the phone can control it. */
    interface Controller {
        fun play()
        fun pause()
        fun seekTo(ms: Long)
        fun stop()
        /** state: 1 playing, 2 paused, 3 loading, 4 stopped; times in ms. */
        fun snapshot(): Triple<Int, Long, Long>
        val videoId: String
    }

    // ---- observable for the UI
    var pairingCode by mutableStateOf<String?>(null)
        private set
    var status by mutableStateOf("Off")
        private set
    var connectedPhone by mutableStateOf<String?>(null)
        private set

    private lateinit var prefs: SharedPreferences
    private lateinit var appContext: Context
    private val main = Handler(Looper.getMainLooper())
    private val io = Executors.newSingleThreadExecutor { Thread(it, "lounge-rpc").apply { isDaemon = true } }
    private val sender = Executors.newSingleThreadExecutor { Thread(it, "lounge-send").apply { isDaemon = true } }
    private val http = OkHttpDownloader.instance.client.newBuilder()
        .readTimeout(0, TimeUnit.MILLISECONDS) // long-poll
        .build()

    @Volatile private var running = false
    @Volatile private var generation = 0

    // ---- session
    private data class Screen(val id: String, val secret: String)
    private lateinit var screen: Screen
    private var deviceId = ""
    private var loungeToken = ""
    private var tokenExpires = 0L
    private var sid: String? = null
    private var gsessionid: String? = null
    private var rid = 0
    private var aid = 3
    private var ofs = 0
    private val cpn = (1..16).map { "abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789-_"[Random.nextInt(64)] }.joinToString("")

    // ---- what the phone asked to play
    private var queueIds: List<String> = emptyList()
    private var queueIndex = 0
    private var listId: String? = null

    var controller: Controller? = null
        set(value) {
            field = value
            if (value != null) reportNowPlaying()
        }

    fun init(context: Context) {
        appContext = context.applicationContext
        prefs = appContext.getSharedPreferences("cast", Context.MODE_PRIVATE)
        deviceId = prefs.getString("device_id", null) ?: UUID.randomUUID().toString().also { prefs.edit().putString("device_id", it).apply() }
    }

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", true)
        set(v) {
            prefs.edit().putBoolean("enabled", v).apply()
            if (v) start() else stop()
        }

    fun start() {
        if (running || !enabled) return
        running = true
        val gen = ++generation
        setStatus("Connecting…")
        io.execute { loop(gen) }
    }

    fun stop() {
        running = false
        generation++
        sid = null
        setStatus("Off")
        main.post { connectedPhone = null }
    }

    /** Fetches a fresh 12-digit "Link with TV code" (valid ~5 minutes). */
    fun refreshPairingCode() {
        pairingCode = null
        val gen = generation
        sender.execute {
            runCatching {
                ensureScreen()
                val body = FormBody.Builder()
                    .add("access_type", "permanent").add("app", APP).add("lounge_token", loungeToken)
                    .add("screen_id", screen.id).add("screen_name", NAME).add("device_id", deviceId)
                    .add("screenId", screen.id).add("screenIdSecret", screen.secret)
                    .add("enforce_screen_id_secret_validation", "true").build()
                val code = http.newCall(Request.Builder().url("$BASE/pairing/get_pairing_code?ctx=pair").post(body).build())
                    .execute().use { check(it.isSuccessful); it.body!!.string().trim() }
                check(code.length == 12 && code.all(Char::isDigit))
                main.post { if (running && gen == generation) pairingCode = code.chunked(3).joinToString(" ") }
            }.onFailure {
                main.post { if (running && gen == generation) pairingCode = "Select New code to retry" }
            }
        }
    }

    // ------------------------------------------------------------------ connection

    private fun loop(gen: Int) {
        var backoff = 2_000L
        while (running && gen == generation) {
            try {
                ensureScreen()
                if (sid == null) bindSession()
                setStatus("Ready")
                backoff = 2_000L
                poll(gen) // returns when the server closes the long-poll; reconnect immediately
            } catch (e: SessionExpired) {
                Log.i(TAG, "session expired, re-binding")
                sid = null
            } catch (e: Exception) {
                Log.w(TAG, "connection problem: ${e.javaClass.simpleName}")
                setStatus("Reconnecting…")
                sid = null
                Thread.sleep(backoff)
                backoff = (backoff * 2).coerceAtMost(60_000L)
            }
        }
    }

    private class SessionExpired : Exception()

    // The old plain screen ID has no matching secret. Register once and keep both
    // values together in private, device-local storage, outside Android backups.
    private fun loadScreen(): Screen {
        val file = android.util.AtomicFile(java.io.File(appContext.noBackupFilesDir, "cast-screen.json"))
        fun decode(json: JSONObject): Screen = Screen(json.getString("screenId"), json.getString("screenIdSecret"))
            .also { require(it.id.isNotBlank() && it.secret.isNotBlank()) }
        runCatching { decode(JSONObject(file.readFully().decodeToString())) }.getOrNull()?.let { return it }
        val request = Request.Builder().url("$BASE/pairing/generate_screen_id?enable_screen_id_secret_generation=true").build()
        val fresh = http.newCall(request).execute().use {
            check(it.isSuccessful)
            decode(JSONObject(it.body!!.string()))
        }
        val out = file.startWrite()
        try {
            out.write(JSONObject().put("screenId", fresh.id).put("screenIdSecret", fresh.secret).toString().toByteArray())
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
        return fresh
    }

    @Synchronized private fun ensureScreen() {
        if (!::screen.isInitialized) screen = loadScreen()
        if (loungeToken.isEmpty() || System.currentTimeMillis() > tokenExpires - 10 * 60_000) {
            val body = FormBody.Builder().add("screen_ids", screen.id).build()
            val json = http.newCall(Request.Builder().url("$BASE/pairing/get_lounge_token_batch").post(body).build())
                .execute().use { JSONObject(it.body!!.string()) }
            val screen = json.getJSONArray("screens").getJSONObject(0)
            loungeToken = screen.getString("loungeToken")
            tokenExpires = screen.optLong("expiration", System.currentTimeMillis() + 3_600_000)
        }
    }

    private fun common(): MutableMap<String, String> = linkedMapOf(
        "screenId" to screen.id, "screenIdSecret" to screen.secret, "enforce_screen_id_secret_validation" to "true",
        "device" to "LOUNGE_SCREEN", "id" to deviceId, "obfuscatedGaiaId" to "", "name" to NAME, "app" to APP,
        "theme" to "cl", "capabilities" to "dsp,mic,dpa,ntb", "cst" to "m", "mdxVersion" to "2",
        "loungeIdToken" to loungeToken, "VER" to "8", "v" to "2",
        "zx" to UUID.randomUUID().toString().replace("-", "").take(12), "t" to "1",
    )

    private val deviceInfo = JSONObject()
        .put("brand", android.os.Build.MANUFACTURER).put("model", android.os.Build.MODEL).put("year", 0)
        .put("os", "Android").put("osVersion", android.os.Build.VERSION.RELEASE).put("chipset", "")
        .put("clientName", "TVHTML5").put("dialAdditionalDataSupportLevel", "unsupported")
        .put("mdxDialServerType", "MDX_DIAL_SERVER_TYPE_UNKNOWN").toString()

    private fun bindUrl(params: Map<String, String>): String {
        val b = "$BASE/bc/bind".toHttpUrl().newBuilder()
        params.forEach { (k, v) -> b.addQueryParameter(k, v) }
        return b.build().toString()
    }

    private fun bindSession() {
        rid = Random.nextInt(41000, 49999)
        aid = 3
        ofs = 0
        val params = common().apply { put("deviceInfo", deviceInfo); put("RID", (rid++).toString()); put("CVER", "1") }
        val text = http.newCall(
            Request.Builder().url(bindUrl(params)).post(FormBody.Builder().add("count", "0").build()).build()
        ).execute().use { resp ->
            if (!resp.isSuccessful) error("bind HTTP ${resp.code}")
            resp.body!!.string()
        }
        handle(parse(text))
        if (sid == null || gsessionid == null) error("bind: no session")
    }

    private fun poll(gen: Int) {
        val params = common().apply {
            put("RID", "rpc"); put("SID", sid!!); put("CI", "0"); put("AID", aid.toString())
            put("gsessionid", gsessionid!!); put("TYPE", "xmlhttp")
        }
        http.newCall(Request.Builder().url(bindUrl(params)).build()).execute().use { resp ->
            if (resp.code == 400 || resp.code == 404 || resp.code == 410) throw SessionExpired()
            if (!resp.isSuccessful) error("rpc HTTP ${resp.code}")
            val source = resp.body!!.source()
            val buf = StringBuilder()
            while (running && gen == generation) {
                val line = source.readUtf8Line() ?: break
                buf.append(line).append('\n')
                // Chunks are "<length>\n<json array>"; parse whenever we have complete messages.
                val msgs = parse(buf.toString())
                if (msgs.isNotEmpty()) {
                    buf.clear()
                    handle(msgs)
                }
            }
        }
    }

    // ------------------------------------------------------------------ messages

    private data class Msg(val aid: Int, val name: String, val payload: Any?)

    private val msgRegex = Regex("""\[(\d+),\["(.+?)"(?:,(.*?))?\]\]""", RegexOption.DOT_MATCHES_ALL)

    private fun parse(text: String): List<Msg> {
        val flat = text.replace("\n", "")
        return msgRegex.findAll(flat).mapNotNull { m ->
            val payload = m.groups[3]?.value?.let { raw ->
                runCatching { JSONArray("[$raw]").let { if (it.length() == 1) it.get(0) else it } }.getOrNull()
            }
            Msg(m.groupValues[1].toInt(), m.groupValues[2], payload)
        }.toList()
    }

    private fun handle(msgs: List<Msg>) {
        for (m in msgs) {
            aid = maxOf(aid, m.aid)
            val p = m.payload as? JSONObject
            when (m.name) {
                "c" -> sid = (m.payload as? JSONArray)?.optString(0) ?: (m.payload as? String)
                "S" -> gsessionid = m.payload as? String ?: (m.payload as? JSONArray)?.optString(0)
                "loungeStatus" -> {
                    val phones = runCatching { JSONArray(p?.optString("devices") ?: "[]") }.getOrDefault(JSONArray())
                    val remote = (0 until phones.length()).map { phones.getJSONObject(it) }.firstOrNull { it.optString("type") == "REMOTE_CONTROL" }
                    main.post { connectedPhone = remote?.optString("name") }
                    send(hasPrevNext(), nowPlaying())
                }
                "remoteConnected" -> {
                    main.post { connectedPhone = p?.optString("name")?.ifEmpty { "Phone" } ?: "Phone" }
                    send(hasPrevNext(), nowPlaying(), stateChange())
                }
                "remoteDisconnected" -> main.post { connectedPhone = null }
                "getNowPlaying" -> send(nowPlaying())
                "setPlaylist" -> p?.let { setPlaylist(it) }
                "updatePlaylist" -> p?.let {
                    queueIds = it.optString("videoIds").split(',').filter(String::isNotBlank)
                    send(hasPrevNext())
                }
                "play" -> onMain { controller?.play() }
                "pause" -> onMain { controller?.pause() }
                "stopVideo" -> onMain { controller?.stop() }
                "seekTo" -> p?.optString("newTime")?.toDoubleOrNull()?.let { t -> onMain { controller?.seekTo((t * 1000).toLong()) } }
                "next" -> playIndex(queueIndex + 1)
                "previous" -> playIndex(queueIndex - 1)
                "getVolume" -> send(volume())
                "setVolume" -> p?.optString("volume")?.toIntOrNull()?.let { setVolume(it) }
                "noop" -> {}
                else -> Log.d(TAG, "not handled: ${m.name}")
            }
        }
    }

    private fun setPlaylist(p: JSONObject) {
        queueIds = p.optString("videoIds").split(',').filter(String::isNotBlank)
        val id = p.optString("videoId").ifEmpty { queueIds.getOrNull(p.optInt("currentIndex", 0)) } ?: return
        queueIndex = queueIds.indexOf(id).coerceAtLeast(0)
        listId = p.optString("listId").ifEmpty { null }
        val startMs = ((p.optString("currentTime").toDoubleOrNull() ?: 0.0) * 1000).toLong()
        main.post {
            AppBus.send(AppBus.Event.Play(Video("https://www.youtube.com/watch?v=$id", "", "", null, -1), startMs = startMs))
        }
        send(hasPrevNext())
    }

    private fun playIndex(i: Int) {
        val id = queueIds.getOrNull(i) ?: return
        queueIndex = i
        main.post { AppBus.send(AppBus.Event.Play(Video("https://www.youtube.com/watch?v=$id", "", "", null, -1))) }
        send(hasPrevNext())
    }

    private fun setVolume(percent: Int) {
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
        val max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC)
        am.setStreamVolume(android.media.AudioManager.STREAM_MUSIC, (percent.coerceIn(0, 100) * max / 100f).toInt(), 0)
        send(volume())
    }

    // ------------------------------------------------------------------ outgoing state

    private fun volume(): Pair<String, Map<String, String>> {
        val am = appContext.getSystemService(Context.AUDIO_SERVICE) as android.media.AudioManager
        val max = am.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        val level = am.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) * 100 / max
        return "onVolumeChanged" to mapOf("volume" to level.toString(), "muted" to "false")
    }

    private fun hasPrevNext() = "onHasPreviousNextChanged" to mapOf(
        "hasPrevious" to (queueIndex > 0).toString(),
        "hasNext" to (queueIndex < queueIds.size - 1).toString(),
    )

    private fun currentState(): Map<String, String> {
        val c = controller
        val (state, pos, dur) = c?.let { onMainResult { it.snapshot() } } ?: Triple(-1, 0L, 0L)
        val sec = { ms: Long -> "%.3f".format(java.util.Locale.US, ms / 1000.0) }
        return mapOf(
            "state" to state.toString(), "currentTime" to sec(pos), "duration" to sec(dur),
            "loadedTime" to sec(if (state in 1..3) dur else 0), "seekableStartTime" to "0", "seekableEndTime" to sec(dur), "cpn" to cpn,
        )
    }

    private fun nowPlaying(): Pair<String, Map<String, String>> {
        val id = controller?.videoId ?: return "nowPlaying" to emptyMap()
        val m = currentState().toMutableMap()
        m["videoId"] = id
        m["currentIndex"] = queueIndex.toString()
        listId?.let { m["listId"] = it }
        return "nowPlaying" to m
    }

    private fun stateChange() = "onStateChange" to currentState()

    /** Called by the player whenever playback changes, so the phone's controls stay in sync. */
    fun reportState() {
        if (connectedPhone != null && sid != null) send(stateChange())
    }

    fun reportNowPlaying() {
        if (connectedPhone != null && sid != null) send(nowPlaying(), stateChange())
    }

    private fun send(vararg messages: Pair<String, Map<String, String>>) {
        sender.execute {
            if (sid == null || gsessionid == null) return@execute
            runCatching {
                val form = FormBody.Builder().add("count", messages.size.toString()).add("ofs", ofs.toString())
                messages.forEachIndexed { i, (name, payload) ->
                    form.add("req${i}__sc", name)
                    payload.forEach { (k, v) -> form.add("req${i}_$k", v) }
                }
                ofs += messages.size
                val params = common().apply {
                    put("deviceInfo", deviceInfo); put("SID", sid!!); put("RID", (rid++).toString())
                    put("AID", aid.toString()); put("gsessionid", gsessionid!!)
                }
                http.newCall(Request.Builder().url(bindUrl(params)).post(form.build()).build()).execute().close()
            }.onFailure { Log.w(TAG, "send failed: ${it.javaClass.simpleName}") }
        }
    }

    // ------------------------------------------------------------------ helpers

    private fun setStatus(s: String) = main.post { status = s }

    private fun onMain(block: () -> Unit) = main.post(block)

    private fun <T> onMainResult(block: () -> T): T? {
        if (Looper.myLooper() == Looper.getMainLooper()) return block()
        var result: T? = null
        val latch = java.util.concurrent.CountDownLatch(1)
        main.post { result = runCatching(block).getOrNull(); latch.countDown() }
        latch.await(2, TimeUnit.SECONDS)
        return result
    }
}
