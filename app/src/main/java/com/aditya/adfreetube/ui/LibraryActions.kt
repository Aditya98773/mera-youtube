package com.aditya.adfreetube.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import com.aditya.adfreetube.data.History
import com.aditya.adfreetube.data.Video

@Composable
fun ShareVideo(video: Video, onDismiss: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        val close = remember { FocusRequester() }
        LaunchedEffect(Unit) { close.requestFocus() }
        Column(Modifier.background(Chip, RoundedCornerShape(16.dp)).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Scan to share", color = Color.White, fontSize = 18.sp)
            Image(remember(video.url) { qrBitmap(video.url) }, "Video link", Modifier.size(200.dp))
            Text(video.title, color = Color.White, maxLines = 2, fontSize = 14.sp)
            Pill("Close", false, onDismiss, Modifier.focusRequester(close))
        }
    }
}

@Composable
fun OrderDialog(playlistId: String?, onDismiss: () -> Unit) {
    val videos = if (playlistId == null) History.queue.items.toList() else History.myPlaylists.firstOrNull { it.id == playlistId }?.videos.orEmpty()
    fun move(from: Int, to: Int) {
        if (playlistId != null) History.moveVideo(playlistId, from, to)
        else History.setQueue(videos.toMutableList().apply { add(to, removeAt(from)) })
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val close = remember { FocusRequester() }
        LaunchedEffect(videos.size) { close.requestFocus() }
        Column(Modifier.width(720.dp).fillMaxHeight(.86f).background(Color(0xFF161616), RoundedCornerShape(14.dp)).padding(20.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (playlistId == null) "Playback queue" else "Edit playlist", color = Color.White, fontSize = 20.sp)
                Pill("Done", false, onDismiss, Modifier.focusRequester(close))
                if (playlistId == null && videos.isNotEmpty()) Pill("Clear queue", false, { History.setQueue(emptyList()); onDismiss() })
            }
            LazyColumn(contentPadding = PaddingValues(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                itemsIndexed(videos, key = { _, v -> v.url }) { index, v ->
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${index + 1}. ${v.title}", Modifier.weight(1f), color = Color.White, fontSize = 14.sp, maxLines = 2)
                        if (index > 0) Pill("Up", false, { move(index, index - 1) })
                        if (index < videos.lastIndex) Pill("Down", false, { move(index, index + 1) })
                        Pill("Remove", false, {
                            if (playlistId == null) History.setQueue(videos - v) else History.removeFromPlaylist(playlistId, v.url)
                            if (videos.size == 1) onDismiss()
                        })
                    }
                }
            }
        }
    }
}
