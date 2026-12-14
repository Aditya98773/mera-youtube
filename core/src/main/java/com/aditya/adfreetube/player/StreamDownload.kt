package com.aditya.adfreetube.player

import com.aditya.adfreetube.net.OkHttpDownloader
import okhttp3.RequestBody.Companion.toRequestBody
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper
import java.io.File
import java.io.RandomAccessFile

/**
 * Saves a YouTube stream to a file the way YouTube's own player fetches it (POST range requests in
 * 2 MB pieces), which avoids throttling. Resumes a partly downloaded file.
 */
object StreamDownload {
    private const val CHUNK = 2L * 1024 * 1024
    private val POST_BODY = byteArrayOf(0x78, 0)

    /** Total size from the stream URL (YouTube puts it in "clen"), or -1. */
    fun size(url: String): Long = Regex("[?&]clen=(\\d+)").find(url)?.groupValues?.get(1)?.toLongOrNull() ?: -1

    /**
     * Downloads [url] into [file]. [progress] gets bytes done; return false from [keepGoing] to cancel.
     * Throws on failure (e.g. an expired link: fetch fresh stream info and call again to resume).
     */
    fun download(url: String, file: File, progress: (Long) -> Unit, keepGoing: () -> Boolean) {
        val total = size(url)
        var pos = if (file.exists()) file.length() else 0L
        var rn = 0
        RandomAccessFile(file, "rw").use { out ->
            out.seek(pos)
            while (keepGoing() && (total < 0 || pos < total)) {
                val end = if (total > 0) minOf(pos + CHUNK, total) - 1 else pos + CHUNK - 1
                val u = "$url&rn=${rn++}&range=$pos-$end"
                val req = okhttp3.Request.Builder().url(u)
                    .post(POST_BODY.toRequestBody())
                    .header(
                        "User-Agent",
                        if (YoutubeParsingHelper.isVisionOsStreamingUrl(u)) YoutubeParsingHelper.getVisionOsUserAgent(null) else OkHttpDownloader.USER_AGENT,
                    )
                    .apply {
                        if (YoutubeParsingHelper.isWebStreamingUrl(u)) {
                            header("Origin", "https://www.youtube.com")
                            header("Referer", "https://www.youtube.com/")
                        }
                    }.build()
                val got = OkHttpDownloader.instance.client.newCall(req).execute().use { resp ->
                    check(resp.isSuccessful) { "HTTP ${resp.code}" }
                    val bytes = resp.body!!.bytes()
                    out.write(bytes)
                    bytes.size
                }
                if (got == 0) break
                pos += got
                progress(pos)
                if (total < 0 && got < CHUNK) break
            }
        }
    }
}
