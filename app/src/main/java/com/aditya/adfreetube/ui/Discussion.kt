package com.aditya.adfreetube.ui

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.Text
import com.aditya.adfreetube.data.Comment
import com.aditya.adfreetube.data.YouTube
import kotlinx.coroutines.withTimeout

/** Read-only public discussion. Sorting is local to comments already loaded. */
@Composable
fun Discussion(url: String, close: () -> Unit) {
    val scope = rememberCoroutineScope()
    var retry by remember { mutableIntStateOf(0) }
    var comments by remember(url) { mutableStateOf<Load<PagedList<Comment>>>(Load.Loading) }
    var sort by remember { mutableStateOf(false) }
    LaunchedEffect(url, retry) {
        comments = Load.Loading
        comments = runCatching { withTimeout(20000) { YouTube.comments(url).second } }
            .fold({ Load.Ready(PagedList(it) { c -> c.author to c.text }) }, { Load.Failed("Comments unavailable") })
    }
    Dialog(onDismissRequest = close, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        val first = remember { FocusRequester() }
        LaunchedEffect(Unit) { first.requestFocus() }
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.CenterEnd) {
            Column(Modifier.fillMaxHeight().width(390.dp).background(Color(0xFF101624)).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    Pill("Close", false, close, Modifier.focusRequester(first))
                    Pill(if (sort) "Channel order" else "Sort by author", false, { sort = !sort })
                }
                Text("Comments", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                when (val state = comments) {
                    Load.Loading -> Spinner(Modifier.fillMaxWidth().height(80.dp))
                    is Load.Failed -> FeedRetry(state.message) { retry++ }
                    is Load.Ready -> {
                        val page = state.value
                        val list = if (sort) page.items.sortedWith(compareByDescending<Comment> { it.pinned }.thenBy { it.author.lowercase() }) else page.items
                        if (list.isEmpty()) Text("No public comments available.", color = SubText)
                        LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            itemsIndexed(list) { _, c -> key(c.author, c.text) { CommentCard(url, c) } }
                            if (page.hasMore) item { Pill(if (page.loading) "Loading…" else "More comments", false, { page.loadMore(scope) }) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CommentCard(url: String, comment: Comment) {
    var open by remember { mutableStateOf(false) }
    var replies by remember { mutableStateOf<List<Comment>?>(null) }
    var failed by remember { mutableStateOf(false) }
    LaunchedEffect(open) {
        if (open && replies == null && comment.repliesPage != null) {
            failed = false
            replies = runCatching { withTimeout(15000) { YouTube.replies(url, comment) } }.onFailure { failed = true }.getOrNull()
        }
    }
    Column(Modifier.fillMaxWidth().background(Chip, RoundedCornerShape(10.dp)).padding(8.dp)) {
        MenuItem(listOf(if (comment.pinned) "Pinned" else "", comment.author, comment.time, comment.likes.takeIf { it.isNotBlank() }?.let { "♥ $it" }.orEmpty(),
            if (comment.repliesPage != null) "${comment.replyCount} replies" else "").filter { it.isNotBlank() }.joinToString(" • "), open, { open = !open })
        Text(comment.text, color = Color.White, fontSize = 13.sp, maxLines = if (open) Int.MAX_VALUE else 4, modifier = Modifier.padding(8.dp))
        if (open && comment.repliesPage != null) {
            if (replies == null) Text(if (failed) "Replies unavailable. Reopen to retry." else "Loading replies…", color = SubText)
            replies?.forEach { reply -> MenuItem("${reply.author}: ${reply.text}", false, { open = false }) }
        }
    }
}
