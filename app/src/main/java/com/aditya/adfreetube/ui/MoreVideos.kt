package com.aditya.adfreetube.ui

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.aditya.adfreetube.data.Video
import com.aditya.adfreetube.data.formatViews

@Composable
internal fun PlaybackTitle(title: String, channel: String, views: Long, uploaded: String?) {
    Column(Modifier.fillMaxWidth(.68f).padding(start = 44.dp, top = 32.dp)) {
        Text(title, fontWeight = FontWeight.Bold, fontSize = 21.sp, lineHeight = 25.sp,
            maxLines = 2, overflow = TextOverflow.Ellipsis, color = Color.White)
        Text(listOf(channel, formatViews(views), uploaded.orEmpty()).filter { it.isNotBlank() }.joinToString(" • "),
            color = Color(0xFFE5E5E5), fontSize = 13.sp, maxLines = 1, modifier = Modifier.padding(top = 6.dp))
    }
}

/** A non-focusable peek at the same three columns that Down expands. */
@Composable
internal fun MorePreview(videos: List<Video>) {
    if (videos.isEmpty()) return
    Row(Modifier.fillMaxWidth().padding(horizontal = 44.dp, vertical = 10.dp).height(86.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        repeat(3) { index ->
            val video = videos.getOrNull(index)
            if (video == null) Spacer(Modifier.weight(1f))
            else AsyncImage(video.thumbnail, video.title, contentScale = ContentScale.Crop,
                modifier = Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(10.dp)).background(Chip))
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun MoreVideos(videos: List<Video>, onPick: (Video) -> Unit, onUp: () -> Unit) {
    var initial by remember { mutableStateOf(true) }
    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(
        0f to Color.Transparent, .32f to Color.Transparent, .62f to Color(0xB8000000), 1f to Color(0xF8000000)))) {
        CompositionLocalProvider(LocalBringIntoViewSpec provides rememberPivotSpec(10.dp)) {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().fillMaxHeight(.57f),
                contentPadding = PaddingValues(start = 44.dp, end = 44.dp, top = 10.dp, bottom = 30.dp),
                horizontalArrangement = Arrangement.spacedBy(18.dp),
                verticalArrangement = Arrangement.spacedBy(18.dp),
            ) {
                itemsIndexed(videos, key = { _, v -> v.url }) { i, v ->
                    VideoCard(v, onClick = { onPick(v) }, requestFocus = initial && i == 0,
                        onFocusConsumed = { initial = false }, modifier = Modifier.fillMaxWidth().onPreviewKeyEvent { e ->
                            if (i < 3 && e.type == KeyEventType.KeyDown && e.key == Key.DirectionUp) {
                                onUp(); true
                            } else false
                        })
                }
            }
        }
    }
}
