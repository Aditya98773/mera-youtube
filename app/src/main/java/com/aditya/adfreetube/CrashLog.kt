package com.aditya.adfreetube

import android.content.Context
import android.os.Build
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter

/**
 * Saves the reason for a crash, so it can be read later (`adb pull
 * /sdcard/Android/data/com.aditya.adfreetube/files/crash.txt`) even after the TV restarts.
 */
object CrashLog {
    fun install(context: Context) {
        val dir = context.getExternalFilesDir(null) ?: context.filesDir
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val sw = StringWriter()
                error.printStackTrace(PrintWriter(sw))
                val text = buildString {
                    appendLine("time=${java.util.Date()} version=${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                    appendLine("device=${Build.MANUFACTURER} ${Build.MODEL} android=${Build.VERSION.RELEASE} thread=${thread.name}")
                    append(sw)
                }
                File(dir, "crash.txt").writeText(text)
                val log = File(dir, "crashes.log")
                if (log.length() > 512_000) log.delete()
                log.appendText(text + "\n\n")
            }
            previous?.uncaughtException(thread, error)
        }
    }
}
