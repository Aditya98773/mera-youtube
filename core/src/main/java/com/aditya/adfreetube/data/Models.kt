package com.aditya.adfreetube.data

import org.schabi.newpipe.extractor.Image
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.channel.ChannelInfoItem
import org.schabi.newpipe.extractor.playlist.PlaylistInfoItem
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType

data class Video(
    val url: String,
    val title: String,
    val channel: String,
    val thumbnail: String?,
    val durationSec: Long,
    val views: Long = -1,
    val uploaded: String? = null,
    val isLive: Boolean = false,
    val channelUrl: String? = null,
    val avatar: String? = null,
    val uploadedAt: Long? = null,
    val isShort: Boolean = false,
)

data class Playlist(
    val url: String,
    val title: String,
    val channel: String,
    val thumbnail: String?,
    val count: Long,
)

data class Channel(val url: String, val name: String, val avatar: String?, val subscribers: Long = -1)

data class Comment(
    val author: String,
    val avatar: String?,
    val text: String,
    val likes: String,
    val time: String,
    val replyCount: Int,
    val pinned: Boolean,
    val hearted: Boolean,
    val repliesPage: org.schabi.newpipe.extractor.Page?,
)

data class VideoRow(val title: String, val videos: List<Video>, val shorts: Boolean = false)

/** One page of results plus a loader for the next page (null when there are no more). */
class Paged<T>(val items: List<T>, val more: (suspend () -> Paged<T>)?)

fun List<Image>.best(targetHeight: Int = 360): String? =
    minByOrNull { img ->
        if (img.height <= 0) Int.MAX_VALUE / 2 else kotlin.math.abs(img.height - targetHeight)
    }?.url

fun List<InfoItem>.toVideos(fallbackChannel: Channel? = null, keepShorts: Boolean = false): List<Video> =
    filterIsInstance<StreamInfoItem>()
        .filter { keepShorts || !it.isShortFormContent }
        .distinctBy { it.url }
        .map {
            Video(
                url = it.url,
                title = it.name,
                channel = it.uploaderName?.takeIf { n -> n.isNotBlank() } ?: fallbackChannel?.name.orEmpty(),
                thumbnail = it.thumbnails.best(),
                durationSec = it.duration,
                views = it.viewCount,
                uploaded = it.textualUploadDate?.takeUnless { d -> d.contains('T') && d.contains(':') }
                    ?: runCatching { it.uploadDate?.let { d -> timeAgo(d.instant.toEpochMilli()) } }.getOrNull(),
                isLive = it.streamType == StreamType.LIVE_STREAM ||
                    it.streamType == StreamType.AUDIO_LIVE_STREAM,
                channelUrl = it.uploaderUrl ?: fallbackChannel?.url,
                avatar = it.uploaderAvatars.best(68) ?: fallbackChannel?.avatar,
                uploadedAt = runCatching { it.uploadDate?.instant?.toEpochMilli() }.getOrNull(),
                isShort = it.isShortFormContent,
            )
        }

fun List<InfoItem>.toPlaylists(): List<Playlist> =
    filterIsInstance<PlaylistInfoItem>().distinctBy { it.url }.map {
        Playlist(it.url, it.name, it.uploaderName.orEmpty(), it.thumbnails.best(), it.streamCount)
    }

fun List<InfoItem>.toChannels(): List<Channel> =
    filterIsInstance<ChannelInfoItem>().distinctBy { it.url }.map {
        Channel(it.url, it.name, it.thumbnails.best(176), it.subscriberCount)
    }

fun formatDuration(sec: Long): String {
    if (sec <= 0) return ""
    val h = sec / 3600
    val m = (sec % 3600) / 60
    val s = sec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}

fun formatCount(n: Long): String = when {
    n < 0 -> ""
    n >= 1_000_000_000 -> trim("%.1f".format(n / 1e9)) + "B"
    n >= 1_000_000 -> trim("%.1f".format(n / 1e6)) + "M"
    n >= 1_000 -> trim("%.1f".format(n / 1e3)) + "K"
    else -> "$n"
}

private fun trim(s: String) = s.removeSuffix(".0")

fun formatViews(views: Long): String = if (views < 0) "" else "${formatCount(views)} views"

fun timeAgo(epochMs: Long): String {
    val sec = (System.currentTimeMillis() - epochMs) / 1000
    fun plural(n: Long, unit: String) = "$n $unit${if (n == 1L) "" else "s"} ago"
    return when {
        sec < 60 -> "just now"
        sec < 3600 -> plural(sec / 60, "minute")
        sec < 86400 -> plural(sec / 3600, "hour")
        sec < 86400 * 7 -> plural(sec / 86400, "day")
        sec < 86400 * 30 -> plural(sec / (86400 * 7), "week")
        sec < 86400 * 365 -> plural(sec / (86400 * 30), "month")
        else -> plural(sec / (86400 * 365), "year")
    }
}
