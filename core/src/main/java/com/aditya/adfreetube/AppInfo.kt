package com.aditya.adfreetube

/** Set by each app (TV / phone) at startup, so shared code knows who it is running in. */
object AppInfo {
    var versionCode: Int = 0
    var versionName: String = ""
    /** GitHub "owner/repo" the updater downloads from. */
    var updateRepo: String = ""
    /** Release asset names for this app, e.g. "mera-youtube.apk" + "update.json". */
    var apkAsset: String = "mera-youtube.apk"
    var updateJson: String = "update.json"
    var isTv: Boolean = true
}
