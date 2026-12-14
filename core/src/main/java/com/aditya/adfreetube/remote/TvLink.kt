package com.aditya.adfreetube.remote

/**
 * Shared constants + types for the phone ⇄ TV link over Wi-Fi.
 * The TV app advertises itself on the network (mDNS/NSD) and serves a small JSON API on [PORT].
 */
object TvLink {
    const val PORT = 8765
    const val SERVICE_TYPE = "_merayoutube._tcp."

    /** What the TV is playing, for the phone's remote screen. Set by the TV's player. */
    @Volatile var nowPlaying: NowPlaying? = null

    data class NowPlaying(val videoId: String, val title: String, val channel: String, val thumbnail: String?)
}
