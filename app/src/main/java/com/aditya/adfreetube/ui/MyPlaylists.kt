package com.aditya.adfreetube.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.aditya.adfreetube.data.History
import com.aditya.adfreetube.data.MyPlaylist
import com.aditya.adfreetube.data.Video

/** "Save to playlist" chooser: your playlists, plus New playlist. */
@Composable
fun SaveToPlaylistDialog(video: Video, onDismiss: () -> Unit, onSaved: (String) -> Unit = {}) {
    var naming by remember { mutableStateOf(false) }
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }

    if (naming) {
        TextEntryDialog(
            "New playlist name",
            onDone = { name ->
                val p = History.createPlaylist(name, video)
                onSaved(p.name)
                onDismiss()
            },
            onCancel = { naming = false },
        )
        return
    }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.width(360.dp).background(Color(0xFF212121), RoundedCornerShape(14.dp)).padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text("Save to playlist", color = BrandText, fontSize = 16.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(8.dp))
            DialogRow("New playlist", Icons.Default.Add, Modifier.focusRequester(first)) { naming = true }
            History.myPlaylists.forEach { p ->
                val inIt = p.videos.any { it.url == video.url }
                DialogRow((if (inIt) "✓  " else "") + "${p.name}  (${p.videos.size})", null) {
                    if (inIt) History.removeFromPlaylist(p.id, video.url) else History.addToPlaylist(p.id, video)
                    onSaved(p.name)
                    onDismiss()
                }
            }
        }
    }
}

@Composable
internal fun DialogRow(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector?, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent, contentColor = Color.White,
            focusedContainerColor = Color.White, focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
            }
            Text(text, fontSize = 14.sp)
        }
    }
}

/** One of your own playlists: Play all, delete, and its videos. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun MyPlaylistScreen(id: String) {
    val nav = LocalNav.current
    val playlist: MyPlaylist? = History.myPlaylists.firstOrNull { it.id == id }
    var confirmDelete by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf("") }
    var description by remember(id) { mutableStateOf(History.playlistDescription(id)) }
    var focusUrl by remember { mutableStateOf(FocusMemory.take("my:$id")) }
    val playAll = remember { FocusRequester() }
    LaunchedEffect(Unit) { if (focusUrl == null) runCatching { playAll.requestFocus() } }

    if (playlist == null) {
        CenterMessage("This playlist was deleted.")
        return
    }
    val videos = playlist.videos
    when (editing) {
        "order" -> OrderDialog(id) { editing = "" }
        "name" -> TextEntryDialog("Rename playlist", playlist.name, { History.renamePlaylist(id, it); editing = "" }, { editing = "" })
        "description" -> TextEntryDialog("Description", description, { History.describePlaylist(id, it); description = it; editing = "" }, { editing = "" })
    }
    LazyColumn(
        Modifier.fillMaxSize(),
        contentPadding = PaddingValues(top = 28.dp, bottom = 300.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
    ) {
        item("header") {
            Column(Modifier.padding(start = ContentStart, end = 32.dp)) {
                Text(playlist.name, fontSize = 26.sp, fontWeight = FontWeight.Bold, color = BrandText)
                if (description.isNotBlank()) Text(description, color = SubText, fontSize = 14.sp)
                Text("${videos.size} videos  •  Your playlist", fontSize = 13.sp, color = SubText, modifier = Modifier.padding(top = 4.dp, bottom = 14.dp))
                Row(Modifier.focusRestorer(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Surface(
                        onClick = { videos.firstOrNull()?.let { nav.play(it, videos.drop(1)) } },
                        modifier = Modifier.focusRequester(playAll),
                        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(20.dp)),
                        colors = ClickableSurfaceDefaults.colors(
                            containerColor = Color.White, contentColor = Color.Black,
                            focusedContainerColor = BrandRed, focusedContentColor = Color.White,
                        ),
                    ) {
                        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Play all", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    if (videos.size > 1) Pill("Shuffle", false, { val mix = videos.shuffled(); nav.play(mix.first(), mix.drop(1)) })
                    if (videos.size > 1) Pill("Repeat all", false, { nav.repeatList = videos; nav.play(videos.first(), videos.drop(1)) })
                    if (videos.isNotEmpty()) Pill("Edit videos", false, { editing = "order" })
                    Pill("Rename", false, { editing = "name" })
                    Pill("Description", false, { editing = "description" })
                    Pill(if (confirmDelete) "Press again to delete" else "Delete playlist", confirmDelete, {
                        if (confirmDelete) History.deletePlaylist(id) else confirmDelete = true
                    })
                }
            }
        }
        if (videos.isEmpty()) {
            item("empty") { LoadingBox("Empty. Use \"Save to playlist\" on any video to add it here.") }
        } else {
            videoGrid(
                videos,
                onOpen = { v ->
                    FocusMemory.put("my:$id", v.url)
                    nav.play(v, videos.dropWhile { it.url != v.url }.drop(1))
                },
                focusUrl = focusUrl,
                onFocusConsumed = { focusUrl = null },
                keyPrefix = "my-$id-",
            )
        }
    }
}
