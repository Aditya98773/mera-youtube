package com.aditya.adfreetube.phone

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.aditya.adfreetube.AppInfo
import com.aditya.adfreetube.CrashLog
import com.aditya.adfreetube.data.History
import com.aditya.adfreetube.data.Profiles
import com.aditya.adfreetube.net.OkHttpDownloader
import com.aditya.adfreetube.player.StreamPicker
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization

class PhoneApp : Application(), ImageLoaderFactory {
    override fun onCreate() {
        super.onCreate()
        AppInfo.versionCode = BuildConfig.VERSION_CODE
        AppInfo.versionName = BuildConfig.VERSION_NAME
        AppInfo.updateRepo = BuildConfig.UPDATE_REPO
        AppInfo.apkAsset = "mera-youtube-phone.apk"
        AppInfo.updateJson = "phone-update.json"
        AppInfo.isTv = false
        StreamPicker.portraitCap = false // phones decode vertical 1080p Shorts fine
        CrashLog.install(this)
        NewPipe.init(OkHttpDownloader.instance, Localization("en", "IN"), ContentCountry("IN"))
        Profiles.init(this)
        History.init(this)
        PhoneSettings.init(this)
        Downloads.init(this)
        PlayerHolder.init(this)
        TvConnection.init(this)
        createChannels()
    }

    private fun createChannels() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(NotificationChannel(DOWNLOADS_CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW))
    }

    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .okHttpClient(OkHttpDownloader.instance.client)
            .crossfade(150)
            .respectCacheHeaders(false)
            .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.25).build() }
            .diskCache { DiskCache.Builder().directory(cacheDir.resolve("thumbs")).maxSizeBytes(300L * 1024 * 1024).build() }
            .build()

    companion object {
        const val DOWNLOADS_CHANNEL = "downloads"
    }
}

/** Phone-only settings (theme, data saver, TV link). Per-profile settings live in History. */
object PhoneSettings {
    private lateinit var prefs: android.content.SharedPreferences
    var theme by androidx.compose.runtime.mutableStateOf("dark")
        private set

    fun init(context: Context) {
        prefs = context.getSharedPreferences("phone", Context.MODE_PRIVATE)
        theme = prefs.getString("theme", "dark")!!
    }

    fun changeTheme(t: String) {
        theme = t
        prefs.edit().putString("theme", t).apply()
    }

    /** Lower quality on mobile data. */
    var dataSaver: Boolean
        get() = prefs.getBoolean("data_saver", true)
        set(v) = prefs.edit().putBoolean("data_saver", v).apply()

    var mobileQuality: Int
        get() = prefs.getInt("mobile_quality", 480)
        set(v) = prefs.edit().putInt("mobile_quality", v).apply()

    var downloadQuality: Int
        get() = prefs.getInt("download_quality", 720)
        set(v) = prefs.edit().putInt("download_quality", v).apply()

    var pipEnabled: Boolean
        get() = prefs.getBoolean("pip", true)
        set(v) = prefs.edit().putBoolean("pip", v).apply()

    var backgroundPlay: Boolean
        get() = prefs.getBoolean("background", true)
        set(v) = prefs.edit().putBoolean("background", v).apply()

    internal val raw get() = prefs
}
