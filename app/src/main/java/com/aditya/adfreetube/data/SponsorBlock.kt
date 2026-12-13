package com.aditya.adfreetube.data

import com.aditya.adfreetube.net.OkHttpDownloader
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONArray

/**
 * Skips in-video sponsor reads, self-promo and "like & subscribe" segments
 * using the community SponsorBlock database (https://sponsor.ajay.app).
 */
object SponsorBlock {
    data class Segment(val startMs: Long, val endMs: Long, val category: String)

    private val CATEGORIES = listOf("sponsor", "selfpromo", "interaction", "intro", "outro")

    suspend fun segments(videoId: String): List<Segment> = withContext(Work) {
        runCatching {
            val url = "https://sponsor.ajay.app/api/skipSegments".toHttpUrl().newBuilder()
                .addQueryParameter("videoID", videoId)
                .addQueryParameter("categories", JSONArray(CATEGORIES).toString())
                .build()
            val req = okhttp3.Request.Builder().url(url).build()
            OkHttpDownloader.instance.client.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching emptyList()
                val arr = JSONArray(resp.body!!.string())
                (0 until arr.length()).map { i ->
                    val o = arr.getJSONObject(i)
                    val seg = o.getJSONArray("segment")
                    Segment(
                        (seg.getDouble(0) * 1000).toLong(),
                        (seg.getDouble(1) * 1000).toLong(),
                        o.getString("category"),
                    )
                }.sortedBy { it.startMs }
            }
        }.getOrDefault(emptyList())
    }
}
