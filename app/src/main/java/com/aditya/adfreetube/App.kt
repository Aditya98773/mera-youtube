package com.aditya.adfreetube

import android.app.Application
import coil.ImageLoader
import coil.ImageLoaderFactory
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.aditya.adfreetube.data.History
import com.aditya.adfreetube.data.Profiles
import com.aditya.adfreetube.net.OkHttpDownloader
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization

class App : Application(), ImageLoaderFactory {
    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= android.content.ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            com.aditya.adfreetube.data.YouTube.trimCaches()
        }
    }

    override fun onCreate() {
        super.onCreate()
        AppInfo.versionCode = BuildConfig.VERSION_CODE
        AppInfo.versionName = BuildConfig.VERSION_NAME
        AppInfo.updateRepo = BuildConfig.UPDATE_REPO
        AppInfo.apkAsset = "mera-youtube.apk"
        AppInfo.updateJson = "update.json"
        AppInfo.isTv = true
        com.aditya.adfreetube.player.StreamPicker.portraitCap = true
        CrashLog.install(this)
        // Recommendations, trending and search tuned for India (Hindi + English content).
        NewPipe.init(OkHttpDownloader.instance, Localization("en", "IN"), ContentCountry("IN"))
        Profiles.init(this)
        History.init(this)
        com.aditya.adfreetube.remote.Lounge.init(this)
    }

    /** Thumbnails: big memory + disk cache, quick crossfade, RGB565 to halve decode memory on TVs. */
    override fun newImageLoader(): ImageLoader =
        ImageLoader.Builder(this)
            .okHttpClient(OkHttpDownloader.instance.client)
            .crossfade(180)
            .allowRgb565(true)
            .respectCacheHeaders(false)
            .memoryCache { MemoryCache.Builder(this).maxSizePercent(0.3).build() }
            .diskCache { DiskCache.Builder().directory(cacheDir.resolve("thumbs")).maxSizeBytes(250L * 1024 * 1024).build() }
            .build()
}
