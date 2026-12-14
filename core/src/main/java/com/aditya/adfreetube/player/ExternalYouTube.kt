package com.aditya.adfreetube.player

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * Hands a video over to the official YouTube app. Used for videos YouTube refuses to serve to
 * third-party apps (currently everything marked "Made for Kids").
 */
object ExternalYouTube {
    private val PACKAGES = listOf(
        "com.google.android.youtube.tv", // YouTube for Android TV
        "com.google.android.youtube",    // phone/tablet YouTube, on boxes that have it
    )

    /** Returns false if no YouTube app is installed. */
    fun open(context: Context, url: String): Boolean {
        for (pkg in PACKAGES) {
            try {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse(url))
                        .setPackage(pkg)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                return true
            } catch (_: ActivityNotFoundException) {
                // try the next one
            }
        }
        return false
    }
}
