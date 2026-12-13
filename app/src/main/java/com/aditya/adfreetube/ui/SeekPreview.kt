package com.aditya.adfreetube.ui

import android.graphics.drawable.BitmapDrawable
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil.imageLoader
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.aditya.adfreetube.data.formatDuration
import org.schabi.newpipe.extractor.stream.Frameset
import org.schabi.newpipe.extractor.stream.StreamInfo

val PreviewWidth: Dp = 176.dp
val PreviewHeight: Dp = 99.dp

/** YouTube's "storyboard": sheets of small frames. Picks a medium-size set for the preview. */
fun previewFrameset(info: StreamInfo): Frameset? =
    runCatching { info.previewFrames }.getOrNull().orEmpty()
        .filter { it.urls.isNotEmpty() && it.frameWidth > 0 }
        .minByOrNull { kotlin.math.abs(it.frameWidth - 160) }

/** The small picture shown above the seek bar while skipping, with the time (and chapter) under it. */
@Composable
fun SeekPreview(frames: Frameset?, positionMs: Long, chapter: String?) {
    val context = LocalContext.current
    // [sheetIndex, left, top, right, bottom] of the frame at this position.
    val bounds = remember(frames, positionMs / 1000) { frames?.let { runCatching { it.getFrameBoundsAt(positionMs) }.getOrNull() } }
    val sheetUrl = bounds?.let { frames?.urls?.getOrNull(it[0]) }
    val sheet by produceState<ImageBitmap?>(null, sheetUrl) {
        value = null
        if (sheetUrl == null) return@produceState
        val result = context.imageLoader.execute(
            ImageRequest.Builder(context).data(sheetUrl).allowHardware(false).build()
        )
        value = ((result as? SuccessResult)?.drawable as? BitmapDrawable)?.bitmap?.asImageBitmap()
    }

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        val img = sheet
        if (img != null && bounds != null) {
            Canvas(
                Modifier.size(PreviewWidth, PreviewHeight)
                    .clip(RoundedCornerShape(6.dp))
                    .border(2.dp, Color.White, RoundedCornerShape(6.dp))
            ) {
                drawImage(
                    img,
                    srcOffset = IntOffset(bounds[1], bounds[2]),
                    srcSize = IntSize((bounds[3] - bounds[1]).coerceAtLeast(1), (bounds[4] - bounds[2]).coerceAtLeast(1)),
                    dstSize = IntSize(size.width.toInt(), size.height.toInt()),
                )
            }
        }
        Text(
            formatDuration(positionMs / 1000).ifEmpty { "0:00" } + (chapter?.let { "  •  $it" } ?: ""),
            color = Color.White, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = 4.dp).background(Color(0xCC000000), RoundedCornerShape(4.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}
