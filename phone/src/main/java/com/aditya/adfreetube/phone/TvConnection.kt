package com.aditya.adfreetube.phone

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.aditya.adfreetube.data.History
import com.aditya.adfreetube.data.Sync
import com.aditya.adfreetube.data.Video
import com.aditya.adfreetube.net.OkHttpDownloader
import com.aditya.adfreetube.remote.TvLink
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Finds Mera Youtube on the TV over Wi-Fi (no codes), keeps the chosen TV profile in sync, and lets
 * the phone send videos to the TV and control it. Everything stays on the home network.
 */
object TvConnection {
    data class TvProfile(val id: String, val name: String, val color: Long)

    var tvName by mutableStateOf<String?>(null)
        private set
    var profiles by mutableStateOf<List<TvProfile>>(emptyList())
        private set
    var lastSync by mutableLongStateOf(0L)
        private set
    var syncMessage by mutableStateOf("")
        private set

    private lateinit var app: Context
    private lateinit var prefs: android.content.SharedPreferences
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val http = OkHttpDownloader.instance.client.newBuilder()
        .connectTimeout(3, TimeUnit.SECONDS).readTimeout(15, TimeUnit.SECONDS).build()
    private val JSON = "application/json; charset=utf-8".toMediaType()

    @Volatile private var host: String? = null
    private var nsd: NsdManager? = null
    private var discovering = false
    private var multicast: WifiManager.MulticastLock? = null

    val connected get() = tvName != null

    /** TV profile this phone syncs with (chosen in Settings). */
    var syncProfile: String?
        get() = prefs.getString("tv_profile", null)
        set(v) {
            prefs.edit().putString("tv_profile", v).apply()
            scope.launch { syncNow() }
        }

    fun init(context: Context) {
        app = context.applicationContext
        prefs = app.getSharedPreferences("tv_link", Context.MODE_PRIVATE)
        host = prefs.getString("host", null)
        lastSync = prefs.getLong("last_sync", 0)
    }

    /** Called when the app comes to the front: find the TV and sync. */
    fun onForeground() {
        scope.launch {
            if (host != null && fetchInfo()) syncNow() else discover()
        }
    }

    fun onBackground() {
        stopDiscovery()
        scope.launch { if (connected) syncNow() }
    }

    // ------------------------------------------------------------------ discovery

    private fun discover() {
        if (discovering) return
        val m = app.getSystemService(Context.NSD_SERVICE) as NsdManager
        nsd = m
        runCatching {
            multicast = (app.getSystemService(Context.WIFI_SERVICE) as WifiManager).createMulticastLock("mera").apply { acquire() }
        }
        discovering = true
        m.discoverServices(TvLink.SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, discoveryListener)
        // Give up after a while; we try again next time the app opens.
        scope.launch { delay(30_000); stopDiscovery() }
    }

    private fun stopDiscovery() {
        if (!discovering) return
        discovering = false
        runCatching { nsd?.stopServiceDiscovery(discoveryListener) }
        runCatching { multicast?.release() }
    }

    private val discoveryListener = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(serviceType: String) {}
        override fun onDiscoveryStopped(serviceType: String) {}
        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { discovering = false }
        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
        override fun onServiceLost(info: NsdServiceInfo) {}
        override fun onServiceFound(info: NsdServiceInfo) {
            @Suppress("DEPRECATION")
            nsd?.resolveService(info, object : NsdManager.ResolveListener {
                override fun onResolveFailed(i: NsdServiceInfo, errorCode: Int) {}
                override fun onServiceResolved(i: NsdServiceInfo) {
                    val h = i.host?.hostAddress ?: return
                    host = "$h:${i.port}"
                    prefs.edit().putString("host", host).apply()
                    scope.launch { if (fetchInfo()) syncNow() }
                }
            })
        }
    }

    /** Manual fallback: the address shown on the TV (Settings → phone page). */
    fun connectManually(address: String) {
        val a = address.trim().removePrefix("http://").removeSuffix("/")
        host = if (a.contains(':')) a else "$a:${TvLink.PORT}"
        prefs.edit().putString("host", host).apply()
        scope.launch { if (fetchInfo()) syncNow() else syncMessage = "Couldn't reach the TV at $a. Is Mera Youtube open on it?" }
    }

    // ------------------------------------------------------------------ API

    private suspend fun get(path: String): JSONObject? = withContext(Dispatchers.IO) {
        val h = host ?: return@withContext null
        runCatching {
            http.newCall(Request.Builder().url("http://$h$path").build()).execute().use { r ->
                if (r.isSuccessful) JSONObject(r.body!!.string()) else null
            }
        }.getOrNull()
    }

    private suspend fun post(path: String, body: JSONObject): JSONObject? = withContext(Dispatchers.IO) {
        val h = host ?: return@withContext null
        runCatching {
            http.newCall(Request.Builder().url("http://$h$path").post(body.toString().toRequestBody(JSON)).build()).execute().use { r ->
                if (r.isSuccessful) JSONObject(r.body!!.string()) else null
            }
        }.getOrNull()
    }

    private suspend fun fetchInfo(): Boolean {
        val o = get("/api/info")
        if (o == null) {
            tvName = null
            return false
        }
        tvName = o.optString("name", "TV")
        val arr = o.optJSONArray("profiles")
        profiles = (0 until (arr?.length() ?: 0)).map {
            val p = arr!!.getJSONObject(it)
            TvProfile(p.getString("id"), p.getString("name"), p.optLong("color"))
        }
        if (syncProfile == null && profiles.size == 1) prefs.edit().putString("tv_profile", profiles.first().id).apply()
        return true
    }

    /** Two-way sync of the chosen TV profile with this phone. */
    suspend fun syncNow(): Boolean {
        val profile = syncProfile ?: run {
            if (profiles.isNotEmpty()) syncMessage = "Choose which TV profile to sync with in Settings."
            return false
        }
        val q = "/api/sync?profile=" + java.net.URLEncoder.encode(profile, "UTF-8")
        val remote = get(q) ?: run {
            tvName = null
            syncMessage = "TV not found. Open Mera Youtube on the TV (same Wi-Fi)."
            return false
        }
        val prefs = History.prefsFor(app, History.currentPrefs)
        val changed = withContext(Dispatchers.IO) { Sync.merge(prefs, remote) }
        post(q, Sync.export(prefs))
        if (changed) {
            History.reload(app)
            com.aditya.adfreetube.data.Recommender.invalidate()
        }
        lastSync = System.currentTimeMillis()
        this.prefs.edit().putLong("last_sync", lastSync).apply()
        syncMessage = "Synced with ${profiles.firstOrNull { it.id == profile }?.name ?: "TV"} ✓"
        return true
    }

    /** Plays [video] on the TV from [startMs]. */
    suspend fun playOnTv(video: Video, startMs: Long): Boolean {
        if (!connected && !fetchInfo()) return false
        return post(
            "/api/play",
            JSONObject().put("videoId", video.url).put("title", video.title).put("channel", video.channel)
                .put("thumbnail", video.thumbnail ?: "").put("startMs", startMs),
        )?.optBoolean("ok") == true
    }

    suspend fun control(action: String, ms: Long = 0): JSONObject? = post("/api/control", JSONObject().put("action", action).put("ms", ms))

    suspend fun status(): JSONObject? = get("/api/status")
}
