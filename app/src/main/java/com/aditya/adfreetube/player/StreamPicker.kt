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
    fun qualities(info: StreamInfo): List<Int> =
        info.videoOnlyStreams
            .filter { it.isUsable() && it.quality() > 0 && codecRank(it) >= 0 && !(it.height > it.width && it.height > 1088) }
            .map { it.quality() }
            .distinct()
            .sortedDescending()

    /** Sound only (songs, podcasts): downloads just the audio track, so it's light on data and the TV. */
    fun pickAudioOnly(info: StreamInfo): Choice? {
        val isLive = info.streamType == StreamType.LIVE_STREAM || info.streamType == StreamType.AUDIO_LIVE_STREAM
        if (isLive) return null
        val audio = bestAudio(info.audioStreams) ?: return null
        val source = ProgressiveMediaSource.Factory(YoutubeDataSource.Factory())
            .createMediaSource(MediaItem.fromUri(audio.content))
        return Choice(source, "Audio", 0, false)
    }

    fun pick(context: Context, info: StreamInfo, maxHeight: Int = 1080): Choice {
        val isLive = info.streamType == StreamType.LIVE_STREAM ||
            info.streamType == StreamType.AUDIO_LIVE_STREAM
        if (isLive && !info.hlsUrl.isNullOrEmpty()) return hls(info.hlsUrl)

        val progressive = ProgressiveMediaSource.Factory(YoutubeDataSource.Factory())

        // Many TV decoders (e.g. Realtek) claim support for 1080x1920 portrait video but fail on it,
        // so vertical videos (Shorts) are capped at 1088px tall (480x854).
        val usable = info.videoOnlyStreams.filter {
            it.isUsable() && it.quality() > 0 && codecRank(it) >= 0 && !(it.height > it.width && it.height > 1088)
        }
        val video = usable
            .filter { it.quality() <= maxHeight }
            .ifEmpty { usable.filter { it.quality() == usable.minOf { s -> s.quality() } } }
            .maxWithOrNull(compareBy<VideoStream>({ it.quality() }, { codecRank(it) }, { it.fps }))
        val audio = bestAudio(info.audioStreams)
        val captions = captionTrack(info)

        if (video != null && audio != null) {
            // DefaultMediaSourceFactory side-loads the caption track next to the video.
            val videoItem = MediaItem.Builder()
                .setUri(video.content)
                .setMimeType(MimeTypes.VIDEO_MP4)
                .setSubtitleConfigurations(listOfNotNull(captions))
                .build()
            val merged = MergingMediaSource(
                true,
                DefaultMediaSourceFactory(context)
                    .setDataSourceFactory(YoutubeDataSource.Factory())
                    .createMediaSource(videoItem),
                progressive.createMediaSource(MediaItem.fromUri(audio.content)),
            )
            return Choice(merged, "${video.quality()}p${if (video.fps > 30) video.fps else ""}", video.quality(), captions != null)
        }

        // Fallback: combined audio+video stream (usually 360p)
        info.videoStreams
            .filter { it.isUsable() }
            .maxByOrNull { it.quality() }
            ?.let {
                return Choice(
                    progressive.createMediaSource(MediaItem.fromUri(it.content)),
                    "${it.quality()}p",
                    it.quality(),
                    false,
                )
            }

        if (!info.hlsUrl.isNullOrEmpty()) return hls(info.hlsUrl)
        error("No playable stream found for this video")
    }

    private fun hls(url: String) = Choice(
        HlsMediaSource.Factory(
            DefaultHttpDataSource.Factory().setUserAgent(OkHttpDownloader.USER_AGENT)
        ).createMediaSource(MediaItem.fromUri(url)),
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
