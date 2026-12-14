package com.aditya.adfreetube.phone.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.aditya.adfreetube.data.Comment
import com.aditya.adfreetube.data.YouTube
import com.aditya.adfreetube.data.formatCount
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentsSheet(videoUrl: String, onDismiss: () -> Unit) {
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<Load<Pair<Int, PagedList<Comment>>>>(Load.Loading) }
    val replies = remember { mutableStateMapOf<Comment, Load<List<Comment>>>() }
    LaunchedEffect(videoUrl) {
        state = runCatching { YouTube.comments(videoUrl) }
            .fold({ (n, p) -> Load.Ready(n to PagedList(p) { c -> c.author + c.text.take(40) }) }, { Load.Failed(it.message ?: it.toString()) })
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        when (val s = state) {
            Load.Loading -> LoadingBox()
            is Load.Failed -> LoadingBox("Couldn't load comments: ${s.message}")
            is Load.Ready -> {
                val (count, list) = s.value
                if (list.items.isEmpty()) {
                    LoadingBox("Comments are turned off or there are none yet.")
                    return@ModalBottomSheet
                }
                LazyColumn(Modifier.fillMaxWidth().fillMaxHeight(0.9f), contentPadding = PaddingValues(bottom = 24.dp)) {
                    item { Text("Comments" + if (count > 0) "  ${formatCount(count.toLong())}" else "", fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(16.dp)) }
                    items(list.items) { c ->
                        CommentRow(c)
                        if (c.replyCount > 0) {
                            when (val r = replies[c]) {
                                null -> Text(
                                    "▾ ${c.replyCount} replies", color = BrandRed, fontSize = 13.sp, fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(start = 60.dp, bottom = 8.dp).clickable {
                                        replies[c] = Load.Loading
                                        scope.launch {
                                            replies[c] = runCatching { YouTube.replies(videoUrl, c) }.fold({ Load.Ready(it) }, { Load.Failed(it.message ?: "") })
                                        }
                                    },
                                )
                                Load.Loading -> Text("Loading replies…", fontSize = 12.sp, modifier = Modifier.padding(start = 60.dp, bottom = 8.dp))
                                is Load.Failed -> Text("Couldn't load replies", fontSize = 12.sp, modifier = Modifier.padding(start = 60.dp, bottom = 8.dp))
                                is Load.Ready -> r.value.forEach { reply -> Column(Modifier.padding(start = 44.dp)) { CommentRow(reply) } }
                            }
                        }
                    }
                    item {
                        LaunchedEffect(list.items.size) { list.loadMore(scope) }
                        if (list.loading) LoadingBox(height = 60.dp)
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentRow(c: Comment) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        AsyncImage(c.avatar, null, contentScale = ContentScale.Crop, modifier = Modifier.size(32.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant))
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                listOfNotNull(c.author, c.time.ifBlank { null }, "📌 Pinned".takeIf { c.pinned }).joinToString(" • "),
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(c.text, fontSize = 14.sp, modifier = Modifier.padding(top = 2.dp))
            Text(
                listOfNotNull("👍 ${c.likes}".takeIf { c.likes.isNotBlank() }, "❤️ by creator".takeIf { c.hearted }).joinToString("   "),
                fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}
