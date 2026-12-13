package com.aditya.adfreetube

import com.aditya.adfreetube.net.OkHttpDownloader
import okhttp3.RequestBody.Companion.toRequestBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.BeforeClass
import org.junit.Test
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem

/** Hits the real YouTube. Run with: ./gradlew :app:testDebugUnitTest */
class LiveYouTubeTest {
    companion object {
        @BeforeClass @JvmStatic
        fun init() = NewPipe.init(OkHttpDownloader.instance)
    }

    @Test
    fun searchExtractAndDownload() {
        val yt = ServiceList.YouTube
        val results = SearchInfo.getInfo(yt, yt.searchQHFactory.fromQuery("big buck bunny", listOf("videos"), ""))
            .relatedItems.filterIsInstance<StreamInfoItem>()
        assertTrue("search returned nothing", results.isNotEmpty())

        val info = StreamInfo.getInfo(yt, results.first().url)
        val video = info.videoOnlyStreams
            .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.codec.orEmpty().startsWith("avc") }
            .maxBy { it.height }
        val audio = info.audioStreams.first { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP }
        println("Video: ${info.name} -> ${video.height}p ${video.codec}, audio ${audio.averageBitrate}kbps")

        for (url in listOf(video.content, audio.content)) {
            val req = okhttp3.Request.Builder()
                .url("$url&rn=0&range=0-65535")
                .post(byteArrayOf(0x78, 0).toRequestBody())
                .header("User-Agent", OkHttpDownloader.USER_AGENT)
                .header("Origin", "https://www.youtube.com")
                .header("Referer", "https://www.youtube.com/")
                .build()
            OkHttpDownloader.instance.client.newCall(req).execute().use {
                assertEquals("download failed for $url", 200, it.code)
                assertEquals(65536, it.body!!.bytes().size)
            }
        }
    }

    @Test
    fun homeKiosks() {
        val kl = ServiceList.YouTube.kioskList
        val counts = kl.availableKiosks.associateWith { id ->
            runCatching {
                kl.getExtractorById(id, null).run { fetchPage(); initialPage.items.size }
            }.getOrElse { -1 }
        }
        println("Kiosks: $counts")
        assertTrue(counts.values.any { it > 0 })
    }
}
