package com.aditya.adfreetube.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.aditya.adfreetube.BuildConfig
import com.aditya.adfreetube.net.OkHttpDownloader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/**
 * Updates from the app's GitHub project. A GitHub Action builds a new version each week (with the
 * latest YouTube fixes) and attaches `update.json` + `mera-youtube.apk` to the latest release.
 * The app checks once a day and asks before installing.
 */
object Updater {
    data class Release(val versionCode: Int, val versionName: String, val notes: String)

    sealed interface State {
        data object Idle : State
        data object Checking : State
        data object UpToDate : State
        data class Available(val release: Release) : State
        data class Downloading(val percent: Int) : State
        data object Installing : State
        data class Failed(val message: String) : State
    }

    var state by mutableStateOf<State>(State.Idle)
        private set

    private val base get() = "https://github.com/${BuildConfig.UPDATE_REPO}/releases/latest/download"
    private const val DAY = 24 * 60 * 60 * 1000L

    /** Called when the app opens; checks at most once a day. */
    suspend fun dailyCheck(context: Context) {
        val prefs = context.getSharedPreferences("updater", Context.MODE_PRIVATE)
        val last = prefs.getLong("last_check", 0)
        if (System.currentTimeMillis() - last < DAY && state !is State.Available) {
            // Still remember a known update between launches.
            val known = prefs.getInt("known_code", 0)
            if (known > BuildConfig.VERSION_CODE) {
                state = State.Available(Release(known, prefs.getString("known_name", "").orEmpty(), prefs.getString("known_notes", "").orEmpty()))
            }
            return
        }
        check(context, quiet = true)
    }

    suspend fun check(context: Context, quiet: Boolean = false) {
        if (state is State.Downloading || state is State.Installing) return
        if (!quiet) state = State.Checking
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val req = okhttp3.Request.Builder().url("$base/update.json").header("Cache-Control", "no-cache").build()
                OkHttpDownloader.instance.client.newCall(req).execute().use { resp ->
                    if (resp.code == 404) return@runCatching null // no release published yet
                    check(resp.isSuccessful) { "HTTP ${resp.code}" }
                    val o = JSONObject(resp.body!!.string())
                    Release(o.getInt("versionCode"), o.optString("versionName"), o.optString("notes"))
                }
            }
        }
        val prefs = context.getSharedPreferences("updater", Context.MODE_PRIVATE)
        result.onSuccess { r ->
            prefs.edit().putLong("last_check", System.currentTimeMillis()).apply()
            state = if (r != null && r.versionCode > BuildConfig.VERSION_CODE) {
                prefs.edit().putInt("known_code", r.versionCode).putString("known_name", r.versionName).putString("known_notes", r.notes).apply()
                State.Available(r)
            } else {
                State.UpToDate
            }
        }.onFailure {
            state = if (quiet) State.Idle else State.Failed("Couldn't check for updates (${it.message}). Check the internet connection.")
        }
    }

    /** Whether Android lets this app install updates (Settings → Apps → Install unknown apps). */
    fun canInstall(context: Context) =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()

    /** Opens the screen where the user allows Mera Youtube to install updates. */
    fun openInstallPermission(context: Context): Boolean = runCatching {
        context.startActivity(
            Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${context.packageName}"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }.isSuccess

    /** Downloads the new version and hands it to Android, which asks "Do you want to update?". */
    suspend fun downloadAndInstall(context: Context) {
        val release = (state as? State.Available)?.release ?: return
        state = State.Downloading(0)
        val apk = File(context.cacheDir, "update.apk")
        val ok = withContext(Dispatchers.IO) {
            runCatching {
                val req = okhttp3.Request.Builder().url("$base/mera-youtube.apk").build()
                OkHttpDownloader.instance.client.newBuilder().readTimeout(java.time.Duration.ofMinutes(2)).build()
                    .newCall(req).execute().use { resp ->
                        check(resp.isSuccessful) { "HTTP ${resp.code}" }
                        val body = resp.body!!
                        val total = body.contentLength().coerceAtLeast(1)
                        apk.outputStream().use { out ->
                            body.byteStream().use { input ->
                                val buf = ByteArray(64 * 1024)
                                var done = 0L
                                var lastPct = -1
                                while (true) {
                                    val n = input.read(buf)
                                    if (n < 0) break
                                    out.write(buf, 0, n)
                                    done += n
                                    val pct = (done * 100 / total).toInt().coerceIn(0, 100)
                                    if (pct != lastPct) {
                                        lastPct = pct
                                        withContext(Dispatchers.Main) { state = State.Downloading(pct) }
                                    }
                                }
                            }
                        }
                    }
            }
        }
        if (ok.isFailure) {
            state = State.Failed("Download failed (${ok.exceptionOrNull()?.message}). Try again.")
            apk.delete()
            return
        }
        state = State.Installing
        withContext(Dispatchers.IO) {
            runCatching {
                val installer = context.packageManager.packageInstaller
                val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
                    .apply { setAppPackageName(context.packageName) }
                val id = installer.createSession(params)
                installer.openSession(id).use { session ->
                    session.openWrite("mera-youtube.apk", 0, apk.length()).use { out -> apk.inputStream().use { it.copyTo(out) } }
                    val intent = Intent(context, InstallReceiver::class.java)
                    val flags = PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
                    session.commit(PendingIntent.getBroadcast(context, id, intent, flags).intentSender)
                }
            }.onFailure { withContext(Dispatchers.Main) { state = State.Failed("Couldn't start the update (${it.message}).") } }
        }
        // On success Android replaces the app and restarts it; state is reset on next launch.
        release.versionCode
    }

    internal fun installFailed(message: String) {
        state = State.Failed(message)
    }
}

/** Receives the installer's progress: shows Android's confirmation screen, or reports a failure. */
class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS -> {}
            else -> Updater.installFailed(
                "Update wasn't installed: " + (intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "cancelled")
            )
        }
    }
}
