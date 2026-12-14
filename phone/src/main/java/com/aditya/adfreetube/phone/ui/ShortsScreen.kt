package com.aditya.adfreetube.phone.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ThumbUp
import androidx.compose.material.icons.outlined.ThumbUp
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import coil.compose.AsyncImage
import com.aditya.adfreetube.data.Channel
import com.aditya.adfreetube.data.History
import com.aditya.adfreetube.data.Video
import com.aditya.adfreetube.data.YouTube
import com.aditya.adfreetube.data.formatCount
import com.aditya.adfreetube.phone.PlayerHolder

/** The Shorts tab: loads the feed, then shows the swiping player. */
@Composable
fun ShortsTab() {
    var feed by remember { mutableStateOf<Load<List<Video>>>(Load.Loading) }
    LaunchedEffect(Unit) {
        feed = runCatching { YouTube.shortsFeed() }.fold({ Load.Ready(it) }, { Load.Failed(it.message ?: it.toString()) })
    }
    when (val f = feed) {
        Load.Loading -> Box(Modifier.fillMaxSize().background(Color.Black)) { LoadingBox() }
        is Load.Failed -> CenterMessage("Couldn't load Shorts: ${f.message}")
        is Load.Ready -> if (f.value.isEmpty()) CenterMessage("No Shorts right now") else ShortsPager(f.value, 0)
    }
}

/** Full-screen vertical Shorts. Swipe up for the next one, tap to pause. */
@Composable
fun ShortsPager(list: List<Video>, start: Int) {
    val pager = rememberPagerState(initialPage = start.coerceIn(0, list.lastIndex)) { list.size }
    // The main player plays the Short on screen, on repeat.
    LaunchedEffect(pager.currentPage) {
        val v = list[pager.currentPage]
        PlayerHolder.play(v.copy(isShort = true))
        PlayerHolder.player.repeatMode = Player.REPEAT_MODE_ONE
        list.getOrNull(pager.currentPage + 1)?.let { YouTube.prefetch(it.url) }
    }
    DisposableEffect(Unit) {
        onDispose {
            PlayerHolder.player.repeatMode = Player.REPEAT_MODE_OFF
            PlayerHolder.close()
        }
    }
    VerticalPager(state = pager, modifier = Modifier.fillMaxSize().background(Color.Black), beyondViewportPageCount = 1) { page ->
        val v = list[page]
        Box(Modifier.fillMaxSize().clickable { PlayerHolder.togglePlay() }) {
            if (page == pager.currentPage && PlayerHolder.current?.url == v.url && !PlayerHolder.blocked) {
                PlayerSurface(Modifier.fillMaxSize(), controls = false, resizeZoom = true)
            } else {
                AsyncImage(v.thumbnail, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            }
            if (page == pager.currentPage && PlayerHolder.blocked) {
                Text("YouTube doesn't let ad-free apps play this Short (Made for Kids). Swipe for the next one.", color = Color.White,
                    modifier = Modifier.align(Alignment.Center).padding(24.dp))
            }
            ShortOverlay(v, Modifier.align(Alignment.BottomStart))
        }
    }
}

@Composable
private fun ShortOverlay(v: Video, modifier: Modifier) {
    val si = PlayerHolder.info?.takeIf { PlayerHolder.current?.url == v.url }
    val ch = Channel(si?.uploaderUrl ?: v.channelUrl.orEmpty(), si?.uploaderName ?: v.channel, v.avatar)
    Row(
        modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Color.Transparent, Color(0xAA000000)))).navigationBarsPadding().padding(16.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(ch.avatar, null, contentScale = ContentScale.Crop, modifier = Modifier.size(32.dp).clip(CircleShape).background(Color.DarkGray))
                Spacer(Modifier.width(8.dp))
                Text("@" + ch.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1)
                Spacer(Modifier.width(10.dp))
                if (ch.url.isNotEmpty()) SubscribeButton(ch)
            }
            Text(si?.name ?: v.title, color = Color.White, fontSize = 14.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        }
        val liked = v.url in History.liked
        Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable { History.liked.toggle(v) }.padding(start = 12.dp)) {
            Icon(if (liked) Icons.Filled.ThumbUp else Icons.Outlined.ThumbUp, "Like", tint = Color.White, modifier = Modifier.size(30.dp))
            Text(si?.likeCount?.takeIf { it >= 0 }?.let { formatCount(it) } ?: "Like", color = Color.White, fontSize = 12.sp)
        }
    }
}
