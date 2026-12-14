package com.aditya.adfreetube.data

/** Reads YouTube subscriptions from a Google Takeout export. */
object Takeout {
    /**
     * Google Takeout's subscriptions.csv: "Channel Id,Channel Url,Channel Title" (headers may be
     * translated). Any line with a UC… channel id counts; the title is the last column.
     */
    fun parseSubscriptions(text: String): List<Channel> =
        text.lineSequence().mapNotNull { line ->
            val id = Regex("\\b(UC[A-Za-z0-9_-]{22})\\b").find(line)?.groupValues?.get(1) ?: return@mapNotNull null
            val title = line.substringAfterLast(',').trim().trim('"').ifEmpty { id }
            Channel("https://www.youtube.com/channel/$id", title, null)
        }.distinctBy { it.url }.toList()

    /** Video id from any YouTube link (watch, youtu.be, shorts, live, embed) or a bare id. */
    fun videoId(text: String): String? {
        val t = text.trim()
        Regex("(?:v=|youtu\\.be/|/shorts/|/live/|/embed/)([A-Za-z0-9_-]{11})").find(t)?.let { return it.groupValues[1] }
        return t.takeIf { Regex("[A-Za-z0-9_-]{11}").matches(it) }
    }
}
