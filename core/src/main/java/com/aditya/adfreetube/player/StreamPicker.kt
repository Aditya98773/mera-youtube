package com.aditya.adfreetube.player

import android.content.Context
import android.media.MediaCodecList
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import com.aditya.adfreetube.net.OkHttpDownloader
import org.schabi.newpipe.extractor.MediaFormat
import org.schabi.newpipe.extractor.stream.AudioStream
import org.schabi.newpipe.extractor.stream.AudioTrackType
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamType
import org.schabi.newpipe.extractor.stream.SubtitlesStream
import org.schabi.newpipe.extractor.stream.VideoStream
import java.util.Locale

@OptIn(UnstableApi::class)
object StreamPicker {

    class Choice(val source: MediaSource, val label: String, val height: Int, val hasCaptions: Boolean)

    /** Heights the user can pick in the quality menu. */
    /**
     * Many TV decoders (e.g. Realtek) claim support for 1080x1920 portrait video but fail on it, so on
     * TVs vertical videos (Shorts) are capped at 1088px tall. Phones play them in full quality.
     */
    var portraitCap = true

    /** Title/channel/artwork shown on the phone's notification and lock screen. */
    private fun item(uri: String, meta: androidx.media3.common.MediaMetadata?, mime: String? = null, subs: List<MediaItem.SubtitleConfiguration> = emptyList()) =
        MediaItem.Builder().setUri(uri).apply {
            if (mime != null) setMimeType(mime)
            if (meta != null) setMediaMetadata(meta)
            if (subs.isNotEmpty()) setSubtitleConfigurations(subs)
        }.build()

    /** Quality menu entries: height + best frame rate at that height (e.g. 1080 to 60 = "1080p60"). */
    fun qualityOptions(info: StreamInfo): List<Pair<Int, Int>> =
        info.videoOnlyStreams
            .filter { it.isUsable() && it.quality() > 0 && codecRank(it) >= 0 && !(portraitCap && it.height > it.width && it.height > 1088) }
            .groupBy { it.quality() }
            .map { (h, list) -> h to (list.maxOfOrNull { it.fps } ?: 30) }
            .sortedByDescending { it.first }

    fun qualities(info: StreamInfo): List<Int> =
        info.videoOnlyStreams
            .filter { it.isUsable() && it.quality() > 0 && codecRank(it) >= 0 && !(portraitCap && it.height > it.width && it.height > 1088) }
            .map { it.quality() }
            .distinct()
            .sortedDescending()

    /** Sound only (songs, podcasts): downloads just the audio track, so it's light on data and the TV. */
    fun pickAudioOnly(info: StreamInfo, meta: androidx.media3.common.MediaMetadata? = null): Choice? {
        val isLive = info.streamType == StreamType.LIVE_STREAM || info.streamType == StreamType.AUDIO_LIVE_STREAM
        if (isLive) return null
        val audio = bestAudio(info.audioStreams) ?: return null
        val source = ProgressiveMediaSource.Factory(YoutubeDataSource.Factory())
            .createMediaSource(item(audio.content, meta))
        return Choice(source, "Audio", 0, false)
    }

    fun pick(context: Context, info: StreamInfo, maxHeight: Int = 1080, meta: androidx.media3.common.MediaMetadata? = null,
        audioId: String? = null, preferredCodec: String = "Auto"): Choice {
        val isLive = info.streamType == StreamType.LIVE_STREAM ||
            info.streamType == StreamType.AUDIO_LIVE_STREAM
        if (isLive && !info.hlsUrl.isNullOrEmpty()) return hls(info.hlsUrl, meta)

        val progressive = ProgressiveMediaSource.Factory(YoutubeDataSource.Factory())

        // Many TV decoders (e.g. Realtek) claim support for 1080x1920 portrait video but fail on it,
        // so vertical videos (Shorts) are capped at 1088px tall (480x854).
        val usable = info.videoOnlyStreams.filter {
            it.isUsable() && it.quality() > 0 && codecRank(it) >= 0 && !(portraitCap && it.height > it.width && it.height > 1088)
        }
        val ceiling = if (maxHeight > 0) maxHeight else context.resources.displayMetrics.heightPixels.coerceAtLeast(720)
        val video = usable
            .filter { it.quality() <= ceiling }
            .ifEmpty { usable.filter { it.quality() == usable.minOf { s -> s.quality() } } }
            .maxWithOrNull(compareBy<VideoStream>({ it.quality() }, {
                val codec = it.codec.orEmpty().lowercase()
                (preferredCodec == "H.264" && codec.startsWith("avc")) || (preferredCodec == "VP9" && codec.startsWith("vp"))
            }, { codecRank(it) }, { it.fps }))
        val audio = audioId?.let { id -> bestAudio(info.audioStreams.filter { it.audioTrackId == id }) } ?: bestAudio(info.audioStreams)
        val captions = captionTrack(info)

        if (video != null && audio != null) {
            // DefaultMediaSourceFactory side-loads the caption track next to the video.
            val videoItem = item(video.content, meta, MimeTypes.VIDEO_MP4, listOfNotNull(captions))
            val merged = MergingMediaSource(
                true,
                DefaultMediaSourceFactory(context)
                    .setDataSourceFactory(YoutubeDataSource.Factory())
                    .createMediaSource(videoItem),
                progressive.createMediaSource(item(audio.content, meta)),
            )
            return Choice(merged, "${video.quality()}p${if (video.fps > 30) video.fps else ""}", video.quality(), captions != null)
        }

        // Fallback: combined audio+video stream (usually 360p)
        info.videoStreams
            .filter { it.isUsable() }
            .maxByOrNull { it.quality() }
            ?.let {
                return Choice(
                    progressive.createMediaSource(item(it.content, meta)),
                    "${it.quality()}p",
                    it.quality(),
                    false,
                )
            }

        if (!info.hlsUrl.isNullOrEmpty()) return hls(info.hlsUrl, meta)
        error("No playable stream found for this video")
    }

    private fun hls(url: String, meta: androidx.media3.common.MediaMetadata? = null) = Choice(
        HlsMediaSource.Factory(
            DefaultHttpDataSource.Factory().setUserAgent(OkHttpDownloader.USER_AGENT)
        ).createMediaSource(item(url, meta)),
        "Live",
        0,
        false,
    )

    /** One caption track: the TV's language, else English; human-made captions before auto-generated. */
    private fun captionTrack(info: StreamInfo): MediaItem.SubtitleConfiguration? {
        val vtt = info.subtitles.filter { it.format == MediaFormat.VTT && it.isUrl }
        val lang = Locale.getDefault().language
        val best = vtt.sortedWith(
            compareByDescending<SubtitlesStream> { it.languageTag.startsWith(lang) }
                .thenByDescending { it.languageTag.startsWith("en") }
                .thenBy { it.isAutoGenerated }
        ).firstOrNull() ?: return null
        return MediaItem.SubtitleConfiguration.Builder(Uri.parse(best.content))
            .setMimeType(MimeTypes.TEXT_VTT)
            .setLanguage(best.languageTag)
            .setLabel(best.displayLanguageName)
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            .build()
    }

    /** "1080p" quality = the short side, so vertical Shorts (1080x1920) count as 1080p. */
    private fun VideoStream.quality(): Int =
        Regex("^(\\d+)p").find(resolution.orEmpty())?.groupValues?.get(1)?.toIntOrNull()
            ?: listOf(width, height).filter { it > 0 }.minOrNull() ?: 0

    private fun org.schabi.newpipe.extractor.stream.Stream.isUsable() =
        isUrl && deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP

    /** Streams to save for offline viewing: best H.264 video up to [maxHeight] + best M4A audio. */
    fun downloadStreams(info: StreamInfo, maxHeight: Int): Pair<VideoStream?, AudioStream?> {
        val usable = info.videoOnlyStreams.filter {
            it.isUsable() && it.quality() > 0 && it.codec.orEmpty().startsWith("avc")
        }
        val video = usable.filter { it.quality() <= maxHeight }.maxByOrNull { it.quality() }
            ?: usable.minByOrNull { it.quality() }
        val audio = info.audioStreams.filter { it.isUsable() && it.format == MediaFormat.M4A }.maxByOrNull { it.averageBitrate }
            ?: bestAudio(info.audioStreams)
        return video to audio
    }

    private fun bestAudio(streams: List<AudioStream>): AudioStream? {
        val usable = streams.filter { it.isUsable() }
        val original = usable.filter {
            it.audioTrackType == null || it.audioTrackType == AudioTrackType.ORIGINAL
        }.ifEmpty { usable }
        return original.maxWithOrNull(
            compareBy<AudioStream>({ if (it.format == MediaFormat.M4A) 1 else 0 }, { it.averageBitrate })
        )
    }

    /** Higher is better; -1 means the TV can't decode it. */
    private fun codecRank(v: VideoStream): Int {
        val codec = v.codec.orEmpty().lowercase()
        return when {
            codec.startsWith("avc") -> 2
            codec.startsWith("vp9") || codec.startsWith("vp09") -> if (hasDecoder("video/x-vnd.on2.vp9")) 1 else -1
            codec.startsWith("av01") -> -1
            codec.isEmpty() -> if (v.format == MediaFormat.MPEG_4) 2 else 0
            else -> 0
        }
    }

    private val decoders by lazy {
        MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos
            .filterNot { it.isEncoder }
            .flatMap { it.supportedTypes.toList() }
            .map { it.lowercase() }
            .toSet()
    }

    private fun hasDecoder(mime: String) = mime in decoders
}
