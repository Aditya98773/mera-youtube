package com.aditya.adfreetube.remote

import android.os.Handler
import android.os.Looper
import com.aditya.adfreetube.AppBus
import com.aditya.adfreetube.data.Channel
import com.aditya.adfreetube.data.History
import com.aditya.adfreetube.data.Profiles
import com.aditya.adfreetube.data.Video
import fi.iki.elonen.NanoHTTPD
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * Small web page the TV serves on your Wi-Fi (http://<tv-ip>:8765). Open it on a phone or computer to:
 *  - send a YouTube link to play on the TV,
 *  - import your subscriptions from Google Takeout (subscriptions.csv) into the current profile.
 * Only reachable from your home network.
 */
class PhoneServer private constructor(private val context: android.content.Context) : NanoHTTPD(PORT) {

    override fun serve(session: IHTTPSession): Response = try {
        when {
            session.uri.startsWith("/api/") -> api(session)
            session.method == Method.GET && session.uri == "/" -> html(page())
            session.method == Method.POST && session.uri == "/play" -> {
                val form = form(session)
                val id = videoId(form["url"].orEmpty())
                if (id == null) {
                    html(page("That doesn't look like a YouTube link. Copy the link from the YouTube app's Share button."))
                } else {
                    onMain { AppBus.send(AppBus.Event.Play(Video("https://www.youtube.com/watch?v=$id", "", "", null, -1))) }
                    html(page("Playing on the TV ✓"))
                }
            }
            session.method == Method.POST && session.uri == "/search" -> {
                val q = form(session)["q"].orEmpty().trim().take(120)
                if (q.isEmpty()) {
                    html(page())
                } else {
                    onMain { AppBus.send(AppBus.Event.Search(q)) }
                    html(page("Showing results for \"$q\" on the TV ✓"))
                }
            }
            session.method == Method.POST && session.uri == "/import" -> {
                val files = HashMap<String, String>()
                session.parseBody(files)
                val text = buildString {
                    files["file"]?.let { path -> append(File(path).readText()) }
                    append('\n')
                    append(session.parms["text"].orEmpty())
                }
                val channels = parseTakeout(text)
                if (channels.isEmpty()) {
                    html(page("No channels found. Upload the file called subscriptions.csv from your Google Takeout download."))
                } else {
                    val added = onMain { History.importSubscriptions(channels) } ?: 0
                    html(page("Imported ${channels.size} channels into ${Profiles.current.name}'s profile ($added new) ✓"))
                }
            }
            else -> newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found")
        }
    } catch (e: Exception) {
        html(page("Something went wrong: ${e.message}"))
    }

    // ------------------------------------------------------------------ JSON API for the phone app

    private fun json(o: Any) = newFixedLengthResponse(Response.Status.OK, "application/json; charset=utf-8", o.toString())

    private fun body(session: IHTTPSession): String {
        val files = HashMap<String, String>()
        session.parseBody(files)
        return files["postData"].orEmpty()
    }

    private fun profileFor(session: IHTTPSession) =
        Profiles.all.firstOrNull { it.id == session.parms["profile"] } ?: Profiles.current

    private fun api(session: IHTTPSession): Response = when (session.uri) {
        "/api/info" -> json(
            org.json.JSONObject()
                .put("name", "Mera Youtube on " + android.os.Build.MODEL)
                .put("version", com.aditya.adfreetube.AppInfo.versionName)
                .put("current", Profiles.current.id)
                .put("profiles", org.json.JSONArray().apply {
                    Profiles.all.forEach { put(org.json.JSONObject().put("id", it.id).put("name", it.name).put("color", it.color)) }
                })
        )
        "/api/sync" -> {
            val p = profileFor(session)
            val prefs = History.prefsFor(context, p.prefsName)
            if (session.method == Method.POST) {
                val incoming = org.json.JSONObject(body(session))
                val changed = com.aditya.adfreetube.data.Sync.merge(prefs, incoming)
                if (changed && p.prefsName == History.currentPrefs) onMain { History.reload(context) }
            }
            json(com.aditya.adfreetube.data.Sync.export(prefs))
        }
        "/api/play" -> {
            val o = org.json.JSONObject(body(session))
            val id = videoId(o.optString("videoId"))
            if (id != null) onMain {
                AppBus.send(AppBus.Event.Play(Video("https://www.youtube.com/watch?v=$id", o.optString("title"), o.optString("channel"), o.optString("thumbnail").ifEmpty { null }, -1), startMs = o.optLong("startMs")))
            }
            json(org.json.JSONObject().put("ok", id != null))
        }
        "/api/control" -> {
            val o = org.json.JSONObject(body(session))
            onMain { control(o.optString("action"), o.optLong("ms")) }
            json(status())
        }
        "/api/status" -> json(status())
        else -> newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found")
    }

    private fun control(action: String, ms: Long) {
        val c = Lounge.controller
        val audio = context.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager
        when (action) {
            "play" -> c?.play()
            "pause" -> c?.pause()
            "toggle" -> c?.let { if (it.snapshot().first == 1) it.pause() else it.play() }
            "seek" -> c?.seekTo(ms)
            "forward" -> c?.let { it.seekTo(it.snapshot().second + 10_000) }
            "back" -> c?.let { it.seekTo((it.snapshot().second - 10_000).coerceAtLeast(0)) }
            "stop" -> c?.stop()
            "volumeUp" -> audio.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.ADJUST_RAISE, android.media.AudioManager.FLAG_SHOW_UI)
            "volumeDown" -> audio.adjustStreamVolume(android.media.AudioManager.STREAM_MUSIC, android.media.AudioManager.ADJUST_LOWER, android.media.AudioManager.FLAG_SHOW_UI)
        }
    }

    private fun status(): org.json.JSONObject {
        val o = org.json.JSONObject()
        val c = Lounge.controller
        val np = TvLink.nowPlaying
        if (c != null) {
            val snap = onMain { c.snapshot() }
            if (snap != null) o.put("state", snap.first).put("position", snap.second).put("duration", snap.third)
            o.put("videoId", c.videoId)
        } else {
            o.put("state", -1)
        }
        if (np != null && c != null && np.videoId == c.videoId) o.put("title", np.title).put("channel", np.channel).put("thumbnail", np.thumbnail ?: "")
        val audio = context.getSystemService(android.content.Context.AUDIO_SERVICE) as android.media.AudioManager
        val max = audio.getStreamMaxVolume(android.media.AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        o.put("volume", audio.getStreamVolume(android.media.AudioManager.STREAM_MUSIC) * 100 / max)
        return o
    }

    private fun form(session: IHTTPSession): Map<String, String> {
        session.parseBody(HashMap())
        return session.parms
    }

    private fun html(body: String) = newFixedLengthResponse(Response.Status.OK, "text/html; charset=utf-8", body)

    private fun page(message: String? = null): String {
        val profile = Profiles.current.name.escape()
        val note = message?.let { "<div class=note>${it.escape()}</div>" }.orEmpty()
        return """<!doctype html><html><head><meta charset=utf-8>
<meta name=viewport content="width=device-width,initial-scale=1">
<title>Mera Youtube</title>
<style>
body{margin:0;background:#101010;color:#fff;font-family:-apple-system,Roboto,Arial,sans-serif}
main{max-width:520px;margin:auto;padding:24px}
h1{font-size:24px;margin:8px 0 4px}h1 span{color:#FF3030}
.tag{color:#aaa;letter-spacing:2px;font-size:11px;margin-bottom:22px}
.card{background:#1c1c1c;border-radius:14px;padding:18px;margin:16px 0}
h2{font-size:17px;margin:0 0 6px}p{color:#bbb;font-size:14px;line-height:1.45;margin:6px 0 12px}
input,textarea{box-sizing:border-box;width:100%;padding:12px;border-radius:10px;border:1px solid #333;background:#0b0b0b;color:#fff;font-size:15px}
button{margin-top:10px;width:100%;padding:13px;border:0;border-radius:24px;background:#FF3030;color:#fff;font-size:16px;font-weight:bold}
.note{background:#26361f;border-radius:10px;padding:12px;margin:12px 0;font-size:14px}
ol{color:#bbb;font-size:14px;padding-left:20px;line-height:1.6}
</style></head><body><main>
<h1>Mera <span>Youtube</span></h1><div class=tag>JUST WATCH. NO ADS.</div>
$note
<div class=card><h2>🔍 Search on TV</h2>
<p>Type, or tap the 🎤 on your phone's keyboard and speak.</p>
<form method=post action=/search><input name=q placeholder="e.g. oggy and the cockroaches" autocomplete=off required autofocus>
<button>Search on TV</button></form></div>
<div class=card><h2>▶ Play on TV</h2>
<p>Paste a YouTube link (YouTube app → Share → Copy link).</p>
<form method=post action=/play><input name=url placeholder="https://youtu.be/..." autocomplete=off required>
<button>Play on TV</button></form></div>
<div class=card><h2>⬇ Import your subscriptions</h2>
<p>Goes into the profile that's open on the TV now: <b>$profile</b>.</p>
<ol><li>Open <b>takeout.google.com</b> and sign in.</li>
<li>Press <b>Deselect all</b>, then tick only <b>YouTube and YouTube Music</b>.</li>
<li>Press <b>All YouTube data included</b> → keep only <b>subscriptions</b>.</li>
<li>Create the export, download the zip, and open it.</li>
<li>Upload the file <b>subscriptions.csv</b> here.</li></ol>
<form method=post action=/import enctype=multipart/form-data>
<input type=file name=file accept=".csv,text/csv,text/plain"><button>Import</button></form></div>
</main></body></html>"""
    }

    companion object {
        const val PORT = TvLink.PORT
        private var instance: PhoneServer? = null
        private var nsd: android.net.nsd.NsdManager? = null
        private var nsdListener: android.net.nsd.NsdManager.RegistrationListener? = null

        fun start(context: android.content.Context) {
            if (instance != null) return
            instance = runCatching { PhoneServer(context.applicationContext).also { it.start(SOCKET_READ_TIMEOUT, true) } }.getOrNull()
            // Announce the TV on the Wi-Fi so the phone app finds it without any code.
            runCatching {
                val info = android.net.nsd.NsdServiceInfo().apply {
                    serviceName = "Mera Youtube " + android.os.Build.MODEL
                    serviceType = TvLink.SERVICE_TYPE
                    port = PORT
                }
                val listener = object : android.net.nsd.NsdManager.RegistrationListener {
                    override fun onServiceRegistered(i: android.net.nsd.NsdServiceInfo) {}
                    override fun onRegistrationFailed(i: android.net.nsd.NsdServiceInfo, code: Int) {}
                    override fun onServiceUnregistered(i: android.net.nsd.NsdServiceInfo) {}
                    override fun onUnregistrationFailed(i: android.net.nsd.NsdServiceInfo, code: Int) {}
                }
                nsd = context.getSystemService(android.content.Context.NSD_SERVICE) as android.net.nsd.NsdManager
                nsd?.registerService(info, android.net.nsd.NsdManager.PROTOCOL_DNS_SD, listener)
                nsdListener = listener
            }
        }

        fun stop() {
            instance?.stop()
            instance = null
            runCatching { nsdListener?.let { nsd?.unregisterService(it) } }
            nsdListener = null
        }

        /** e.g. http://192.168.1.36:8765, or null when the TV isn't on a network. */
        fun address(): String? {
            val ip = runCatching {
                NetworkInterface.getNetworkInterfaces().toList()
                    .filter { it.isUp && !it.isLoopback }
                    .flatMap { it.inetAddresses.toList() }
                    .filterIsInstance<Inet4Address>()
                    .firstOrNull { it.isSiteLocalAddress }?.hostAddress
            }.getOrNull() ?: return null
            return "http://$ip:$PORT"
        }

        /** Video id from any YouTube link (watch, youtu.be, shorts, live, embed) or a bare id. */
        fun videoId(text: String): String? {
            val t = text.trim()
            Regex("(?:v=|youtu\\.be/|/shorts/|/live/|/embed/)([A-Za-z0-9_-]{11})").find(t)?.let { return it.groupValues[1] }
            return t.takeIf { Regex("[A-Za-z0-9_-]{11}").matches(it) }
        }

        /**
         * Google Takeout's subscriptions.csv: "Channel Id,Channel Url,Channel Title" (headers may be
         * translated). Any line with a UC… channel id counts; the title is the last column.
         */
        fun parseTakeout(text: String): List<Channel> =
            text.lineSequence().mapNotNull { line ->
                val id = Regex("\\b(UC[A-Za-z0-9_-]{22})\\b").find(line)?.groupValues?.get(1) ?: return@mapNotNull null
                val title = line.substringAfterLast(',').trim().trim('"').ifEmpty { id }
                Channel("https://www.youtube.com/channel/$id", title, null)
            }.distinctBy { it.url }.toList()

        private fun <T> onMain(block: () -> T): T? {
            var result: T? = null
            val done = CountDownLatch(1)
            Handler(Looper.getMainLooper()).post {
                result = runCatching(block).getOrNull()
                done.countDown()
            }
            done.await(5, TimeUnit.SECONDS)
            return result
        }

        private fun String.escape() = replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
    }
}
