package com.aditya.adfreetube.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.utf16CodePoint
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.aditya.adfreetube.data.Channel
import com.aditya.adfreetube.data.History
import com.aditya.adfreetube.data.Playlist
import com.aditya.adfreetube.data.Video
import com.aditya.adfreetube.data.YouTube
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class SearchResultsState(val videos: PagedList<Video>, val channels: List<Channel>, val playlists: List<Playlist>)

/** Search state survives opening a video and coming back. */
class SearchState(val scope: CoroutineScope) {
    var query by mutableStateOf("")
    var shown by mutableStateOf("")
    var results by mutableStateOf<Load<SearchResultsState>?>(null)
    var suggestions by mutableStateOf<List<String>>(emptyList())
    var lastOpened by mutableStateOf<String?>(null)
    private var job: Job? = null

    /** Loads results for [q]. [save] = add to recent searches (explicit search, not live typing). */
    fun run(q: String, save: Boolean = true) {
        val query = q.trim()
        if (query.isEmpty()) return
        if (save) History.addSearch(query)
        if (query == shown && results is Load.Ready) return
        shown = query
        results = Load.Loading
        lastOpened = null
        job?.cancel()
        job = scope.launch {
            results = runCatching { YouTube.searchAll(query) }.fold(
                { Load.Ready(SearchResultsState(PagedList(it.videos) { v -> v.url }, it.channels, it.playlists)) },
                { Load.Failed(it.message ?: it.toString()) },
            )
        }
    }
}

private val KEY_ROWS = listOf(
    "abcdefg",
    "hijklmn",
    "opqrstu",
    "vwxyz'-",
    "1234567",
    "890.&?!",
)

/**
 * YouTube TV style search: an on-screen keyboard on the left (no system keyboard covering the screen),
 * suggestions + live results on the right that update as you type.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun SearchScreen(state: SearchState) {
    val nav = LocalNav.current
    val context = LocalContext.current
    val firstKey = remember { FocusRequester() }
    var recent by remember { mutableStateOf(History.recentSearches()) }

    val voice = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.let {
            state.query = it
            state.run(it)
            recent = History.recentSearches()
        }
    }

    fun type(s: String) { state.query = (state.query + s).take(100) }
    fun submit(q: String = state.query) {
        state.query = q
        state.run(q)
        recent = History.recentSearches()
    }

    // Suggestions + live results while typing, like YouTube TV.
    LaunchedEffect(state.query) {
        val q = state.query.trim()
        if (q.isEmpty()) {
            state.suggestions = emptyList()
            return@LaunchedEffect
        }
        delay(250)
        state.suggestions = YouTube.suggestions(q).take(8)
        if (q.length < 2) return@LaunchedEffect
        delay(700)
        state.run(q, save = false)
    }

    LaunchedEffect(Unit) {
        if (state.lastOpened == null) runCatching { firstKey.requestFocus() }
    }

    Row(
        Modifier
            .fillMaxSize()
            .padding(start = ContentStart)
            // Physical/remote keyboards can type directly too.
            .onPreviewKeyEvent { e ->
                if (e.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                val c = e.utf16CodePoint
                when {
                    c in 32..126 && c.toChar().let { it.isLetterOrDigit() || it == ' ' } -> { type(c.toChar().lowercase()); true }
                    e.nativeKeyEvent.keyCode == android.view.KeyEvent.KEYCODE_DEL -> { state.query = state.query.dropLast(1); true }
                    else -> false
                }
            }
    ) {
        // ---------------- Keyboard
        Column(Modifier.width(KEY_W * 7 + 6.dp * 6).padding(top = 22.dp)) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .background(Chip, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Default.Search, null, tint = SubText, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    state.query.ifEmpty { "Search" } + if (state.query.isNotEmpty()) "|" else "",
                    color = if (state.query.isEmpty()) SubText else Color.White,
                    fontSize = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(12.dp))
            Column(Modifier.focusRestorer(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                KEY_ROWS.forEachIndexed { r, row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEachIndexed { i, ch ->
                            Key(
                                ch.toString(),
                                onClick = { type(ch.toString()) },
                                modifier = if (r == 0 && i == 0) Modifier.focusRequester(firstKey) else Modifier,
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Key("Space", width = KEY_W * 3 + 12.dp, onClick = { if (state.query.isNotEmpty() && !state.query.endsWith(" ")) type(" ") })
                    Key("⌫", width = KEY_W * 2 + 6.dp, onClick = { state.query = state.query.dropLast(1) })
                    Key("Clear", width = KEY_W * 2 + 6.dp, onClick = { state.query = "" })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Key(
                        "Voice", icon = YtIcons.Mic, width = KEY_W * 3 + 12.dp,
                        onClick = {
                            try {
                                voice.launch(
                                    Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                                        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                        .putExtra(RecognizerIntent.EXTRA_PROMPT, "Search YouTube")
                                )
                            } catch (_: ActivityNotFoundException) {
                                Toast.makeText(context, "Voice search isn't available on this TV", Toast.LENGTH_SHORT).show()
                            }
                        },
                    )
                    Key("Search", icon = Icons.Default.Search, width = KEY_W * 4 + 18.dp, primary = true, onClick = { submit() })
                }
            }
        }

        Spacer(Modifier.width(24.dp))

        // ---------------- Suggestions + results
        val chips = state.suggestions.ifEmpty { if (state.query.isBlank()) recent else emptyList() }
        val listState = androidx.compose.foundation.lazy.rememberLazyListState()
        // New results start at the top (suggestions visible), unless we're returning from a video.
        LaunchedEffect(state.shown, state.results is Load.Ready) {
            if (state.lastOpened == null) listState.scrollToItem(0)
        }
        LazyColumn(
            Modifier.weight(1f).fillMaxHeight(),
            state = listState,
            contentPadding = PaddingValues(top = 22.dp, bottom = 300.dp),
            verticalArrangement = Arrangement.spacedBy(18.dp),
        ) {
            if (chips.isNotEmpty()) {
                item("chips") {
                    HorizontalPivot(0.dp) {
                        LazyRow(
                            
                            contentPadding = PaddingValues(end = 32.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            items(chips) { q -> Pill(q, selected = q == state.shown, onClick = { submit(q) }) }
                        }
                    }
                }
            }

            when (val r = state.results) {
                null -> item("hint") {
                    Box(Modifier.fillMaxWidth().height(260.dp), contentAlignment = Alignment.Center) {
                        Text("Type with the keyboard on the left.\nResults appear as you type.", color = SubText, fontSize = 15.sp)
                    }
                }
                Load.Loading -> item("loading") { Box(Modifier.fillMaxWidth().height(260.dp)) { Spinner(Modifier.fillMaxSize()) } }
                is Load.Failed -> item("failed") { Text("Search failed: ${r.message}", color = SubText) }
                is Load.Ready -> {
                    val res = r.value
                    val extras = buildMap<Int, @Composable () -> Unit> {
                        if (res.channels.isNotEmpty()) put(0) {
                            ResultShelf("Channels", res.channels, key = { it.url }) { ch ->
                                ChannelBubble(ch, onClick = { nav.channel(ch.url) }, showSubs = true)
                            }
                        }
                        if (res.playlists.isNotEmpty()) put(2) {
                            ResultShelf("Playlists", res.playlists, key = { it.url }) { p ->
                                PlaylistCard(p, onClick = { nav.playlist(p.url) }, width = 170.dp)
                            }
                        }
                    }
                    videoGrid(
                        res.videos.items,
                        onOpen = {
                            History.addSearch(state.shown)
                            state.lastOpened = it.url
                            nav.open(it, res.videos.items)
                        },
                        focusUrl = state.lastOpened,
                        onFocusConsumed = { state.lastOpened = null },
                        onNearEnd = { res.videos.loadMore(state.scope) },
                        loadingMore = res.videos.loading,
                        keyPrefix = "search-${state.shown}-",
                        columns = 3,
                        cardWidth = 160.dp,
                        start = 0.dp,
                        insertAfterRow = extras,
                    )
                }
            }
        }
    }
}

private val KEY_W = 38.dp

@Composable
private fun Key(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    width: Dp = KEY_W,
    icon: ImageVector? = null,
    primary: Boolean = false,
) {
    Surface(
        onClick = onClick,
        modifier = modifier.width(width).height(34.dp),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(6.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (primary) Color(0xFF3A3A3A) else Color(0xFF1F1F1F),
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.1f),
    ) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
            if (icon != null) {
                Icon(icon, null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
            }
            Text(label, fontSize = if (label.length == 1) 16.sp else 12.sp, fontWeight = FontWeight.Medium)
        }
    }
}

@OptIn(ExperimentalComposeUiApi::class)
@Composable
private fun <T> ResultShelf(title: String, items: List<T>, key: (T) -> Any, content: @Composable (T) -> Unit) {
    Column {
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color.White, modifier = Modifier.padding(bottom = 8.dp))
        HorizontalPivot(0.dp) {
            LazyRow(
                
                contentPadding = PaddingValues(end = 300.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                items(items, key = key) { content(it) }
            }
        }
    }
}
