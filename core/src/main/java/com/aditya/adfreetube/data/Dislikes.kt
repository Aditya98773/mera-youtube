package com.aditya.adfreetube.data

import com.aditya.adfreetube.net.OkHttpDownloader
import kotlinx.coroutines.withContext
import org.json.JSONObject

/** Like/dislike counts from the community "Return YouTube Dislike" project (YouTube hides dislikes). */
object Dislikes {
    private val cache = HashMap<String, Long>()

    suspend fun of(videoId: String): Long? = cache[videoId] ?: withContext(Work) {
        runCatching {
            val req = okhttp3.Request.Builder().url("https://returnyoutubedislikeapi.com/votes?videoId=$videoId").build()
            OkHttpDownloader.instance.client.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return@use null
                JSONObject(r.body!!.string()).optLong("dislikes", -1).takeIf { it >= 0 }
            }
        }.getOrNull()?.also { synchronized(cache) { cache[videoId] = it } }
    }
}
