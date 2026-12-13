package com.aditya.adfreetube.player

import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.TransferListener
import com.aditya.adfreetube.net.OkHttpDownloader
import org.schabi.newpipe.extractor.services.youtube.YoutubeParsingHelper

/**
 * Fetches googlevideo.com "videoplayback" URLs the way YouTube's own clients do:
 * POST requests with `range` and `rn` query parameters, in fixed-size chunks.
 * Plain open-ended GETs get throttled or rejected with HTTP 403.
 */
@OptIn(UnstableApi::class)
class YoutubeDataSource(private val upstream: DataSource) : DataSource {

    private var baseUri: Uri? = null
    private var position = 0L
    private var end = C.LENGTH_UNSET.toLong()
    private var chunkRemaining = 0L
    private var requestNumber = 0
    private var passthrough = false

    override fun addTransferListener(transferListener: TransferListener) =
        upstream.addTransferListener(transferListener)

    override fun open(dataSpec: DataSpec): Long {
        val uri = dataSpec.uri
        if (uri.path?.startsWith("/videoplayback") != true) {
            passthrough = true
            return upstream.open(dataSpec)
        }
        passthrough = false
        baseUri = uri
        position = dataSpec.position
        val clen = uri.getQueryParameter("clen")?.toLongOrNull()
        end = when {
            dataSpec.length != C.LENGTH_UNSET.toLong() -> dataSpec.position + dataSpec.length
            clen != null -> clen
            else -> C.LENGTH_UNSET.toLong()
        }
        openChunk()
        return if (end == C.LENGTH_UNSET.toLong()) C.LENGTH_UNSET.toLong() else end - position
    }

    private fun openChunk() {
        val chunkEnd = if (end == C.LENGTH_UNSET.toLong()) position + CHUNK
        else minOf(position + CHUNK, end)
        val url = baseUri.toString() +
            "&rn=${requestNumber++}&range=$position-${chunkEnd - 1}"

        val headers = buildMap {
            if (YoutubeParsingHelper.isVisionOsStreamingUrl(url)) {
                put("User-Agent", YoutubeParsingHelper.getVisionOsUserAgent(null))
            } else {
                put("User-Agent", OkHttpDownloader.USER_AGENT)
            }
            if (YoutubeParsingHelper.isWebStreamingUrl(url)) {
                put("Origin", "https://www.youtube.com")
                put("Referer", "https://www.youtube.com/")
                put("Sec-Fetch-Dest", "empty")
                put("Sec-Fetch-Mode", "cors")
                put("Sec-Fetch-Site", "cross-site")
            }
        }
        val spec = DataSpec.Builder()
            .setUri(url)
            .setHttpMethod(DataSpec.HTTP_METHOD_POST)
            .setHttpBody(POST_BODY)
            .setHttpRequestHeaders(headers)
            .build()
        try {
            upstream.open(spec)
        } catch (e: Exception) {
            val q = baseUri
            android.util.Log.w(
                "YoutubeDataSource",
                "open failed itag=${q?.getQueryParameter("itag")} c=${q?.getQueryParameter("c")} range=$position-${chunkEnd - 1} rn=${requestNumber - 1}: $e",
            )
            throw e
        }
        chunkRemaining = chunkEnd - position
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (passthrough) return upstream.read(buffer, offset, length)
        while (true) {
            val read = upstream.read(buffer, offset, length)
            if (read != C.RESULT_END_OF_INPUT) {
                position += read
                chunkRemaining -= read
                return read
            }
            upstream.close()
            val finished = if (end == C.LENGTH_UNSET.toLong()) chunkRemaining > 0 else position >= end
            if (finished) return C.RESULT_END_OF_INPUT
            openChunk()
        }
    }

    override fun getUri(): Uri? = if (passthrough) upstream.uri else baseUri

    override fun getResponseHeaders(): Map<String, List<String>> = upstream.responseHeaders

    override fun close() {
        upstream.close()
    }

    class Factory : DataSource.Factory {
        private val http = DefaultHttpDataSource.Factory()
            .setConnectTimeoutMs(15_000)
            .setReadTimeoutMs(30_000)
            .setAllowCrossProtocolRedirects(true)

        override fun createDataSource(): DataSource = YoutubeDataSource(http.createDataSource())
    }

    private companion object {
        const val CHUNK = 2L * 1024 * 1024
        val POST_BODY = byteArrayOf(0x78, 0)
    }
}
