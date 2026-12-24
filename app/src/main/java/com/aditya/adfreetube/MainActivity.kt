package com.aditya.adfreetube

import android.app.SearchManager
import android.content.Intent
import android.speech.RecognizerIntent
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.runtime.DisposableEffect
import com.aditya.adfreetube.data.FeedSettings
import com.aditya.adfreetube.data.TvFeed
import com.aditya.adfreetube.data.feedId
import com.aditya.adfreetube.data.creator
import com.aditya.adfreetube.ui.LocalFeed
import com.aditya.adfreetube.ui.YouScreen
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.MaterialTheme
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.aditya.adfreetube.data.History
import com.aditya.adfreetube.data.Video
import com.aditya.adfreetube.ui.Bg
import com.aditya.adfreetube.ui.ChannelScreen
import com.aditya.adfreetube.ui.Chip
import com.aditya.adfreetube.ui.HomeModel
import com.aditya.adfreetube.ui.HomeScreen
import com.aditya.adfreetube.ui.ExploreScreen
import com.aditya.adfreetube.ui.MyPlaylistScreen
import com.aditya.adfreetube.ui.ProfilePicker
import com.aditya.adfreetube.ui.SaveToPlaylistDialog
import com.aditya.adfreetube.ui.LibraryScreen
import com.aditya.adfreetube.ui.LocalNav
import com.aditya.adfreetube.ui.LocalVideoMenu
import com.aditya.adfreetube.ui.Nav
import com.aditya.adfreetube.ui.NavRail
import com.aditya.adfreetube.ui.PlayerScreen
import com.aditya.adfreetube.ui.PlaylistScreen
import com.aditya.adfreetube.ui.SearchScreen
import com.aditya.adfreetube.ui.SearchState
import com.aditya.adfreetube.ui.SettingsScreen
import com.aditya.adfreetube.ui.ShortsPlayer
import com.aditya.adfreetube.ui.ShortsFeed
import com.aditya.adfreetube.ui.ShortsTab
import com.aditya.adfreetube.ui.SubText
import com.aditya.adfreetube.ui.SubscriptionsScreen
import com.aditya.adfreetube.ui.Tab
import com.aditya.adfreetube.ui.TvColors
import com.aditya.adfreetube.ui.rememberPivotSpec

sealed interface Screen {
    data object Main : Screen
    data class Channel(val url: String) : Screen
    data class Playlist(val url: String) : Screen
    data class Player(val video: Video, val queue: List<Video> = emptyList(), val startMs: Long = 0) : Screen
    data class Shorts(val list: List<Video>, val index: Int) : Screen
    data object Profiles : Screen
    data class MyPlaylist(val id: String) : Screen
}

class MainActivity : ComponentActivity() {
    private var opening by mutableStateOf(0)
    private val stack = mutableStateListOf<Screen>(Screen.Main).apply {
        // "Who's watching?" first when there's more than one profile.
        if (com.aditya.adfreetube.data.Profiles.askOnStart) add(Screen.Profiles)
    }

    /** Set from Compose: whether anything is focused, and how to recover if not. */
    var anythingFocused = true
    var recoverFocus: () -> Unit = {}

    /**
     * Voice search is registered here, on the Activity, rather than inside a screen. The recognizer
     * runs as another app, and on low-memory TVs Android may recreate (or even restart) this app
     * meanwhile; an Activity-level launcher still receives the result afterwards.
     */
    private val voicePrefs by lazy { getSharedPreferences("voice", MODE_PRIVATE) }

    private val voiceLauncher = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        voicePrefs.edit().putBoolean("pending", false).apply()
        val text = runCatching {
            res.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        }.getOrNull()?.trim()
        if (!text.isNullOrEmpty()) AppBus.send(AppBus.Event.Search(text))
    }

    /**
     * Google's on-device speech model ("com.google.android.tts") crashes with an illegal-instruction
     * error on 32-bit-only TV chips (seen on a Realtek RTD2841A Acer Google TV).
     */
    private fun speechEngineKnownBroken(): Boolean {
        val only32bit = android.os.Build.SUPPORTED_64_BIT_ABIS.isEmpty()
        val engine = android.provider.Settings.Secure.getString(contentResolver, "voice_recognition_service").orEmpty()
        return only32bit && engine.startsWith("com.google.android.tts/")
    }

    fun startVoiceSearch() {
        // On some TVs Google's speech engine itself crashes (and takes this app down with it). If the
        // last voice search never came back, use the phone instead of opening it again.
        if (voicePrefs.getBoolean("broken", false) || speechEngineKnownBroken()) {
            AppBus.send(AppBus.Event.Voice)
            return
        }
        voicePrefs.edit().putBoolean("pending", true).commit()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
            .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            .putExtra(RecognizerIntent.EXTRA_PROMPT, "Search Mera Youtube")
            .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
        try {
            voiceLauncher.launch(intent)
        } catch (e: Exception) {
            // No recognizer, or the TV refused to start it: fall back to the on-screen keyboard.
            voicePrefs.edit().putBoolean("pending", false).putBoolean("broken", true).apply()
            AppBus.send(AppBus.Event.Voice)
        }
    }

    /** The remote's search/mic button, when the TV passes it to the app. */
    override fun onSearchRequested(): Boolean {
        startVoiceSearch()
        return true
    }

    override fun onKeyDown(keyCode: Int, event: android.view.KeyEvent): Boolean {
        if (keyCode == android.view.KeyEvent.KEYCODE_SEARCH || keyCode == android.view.KeyEvent.KEYCODE_VOICE_ASSIST) return true
        val dpad = keyCode in android.view.KeyEvent.KEYCODE_DPAD_UP..android.view.KeyEvent.KEYCODE_DPAD_CENTER ||
            keyCode == android.view.KeyEvent.KEYCODE_ENTER
        if (dpad && !anythingFocused) { recoverFocus(); return true }
        return super.onKeyDown(keyCode, event)
    }

    override fun onKeyUp(keyCode: Int, event: android.view.KeyEvent): Boolean {
        if (keyCode == android.view.KeyEvent.KEYCODE_SEARCH || keyCode == android.view.KeyEvent.KEYCODE_VOICE_ASSIST) {
            if (!event.isCanceled) startVoiceSearch()
            return true
        }
        return super.onKeyUp(keyCode, event)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Mera Youtube splash (brand mark + wordmark on #101010) until the first frame is ready.
        installSplashScreen()
        super.onCreate(savedInstanceState)
        if (voicePrefs.getBoolean("pending", false)) {
            voicePrefs.edit().putBoolean("pending", false).putBoolean("broken", true).apply()
        }
        handleIntent(intent)
        setContent {
            MaterialTheme(colorScheme = TvColors) {
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(Bg)
                        .onFocusChanged { anythingFocused = it.hasFocus }
                        .focusGroup()
                ) {
                    com.aditya.adfreetube.ui.DisplayHost { App(stack, opening, onRecover = { recoverFocus = it }) }
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        opening++
        com.aditya.adfreetube.remote.PhoneServer.start(this)
        com.aditya.adfreetube.remote.Lounge.start()
        com.aditya.adfreetube.data.YouTube.fillMissingAvatars()
    }

    override fun onStop() {
        super.onStop()
        com.aditya.adfreetube.remote.PhoneServer.stop()
        com.aditya.adfreetube.remote.Lounge.stop()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        // A launcher click can reuse the existing singleTask activity without a new onStart.
        if (intent.action == Intent.ACTION_MAIN && lifecycle.currentState.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)) opening++
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        if (intent.action == Intent.ACTION_SEARCH) {
            intent.getStringExtra(SearchManager.QUERY)?.let { AppBus.send(AppBus.Event.Search(it)) }
            return
        }
        val url = intent.dataString ?: return
        if (intent.action == Intent.ACTION_VIEW) AppBus.send(AppBus.Event.Play(Video(url, "", "", null, -1)))
    }
}

@OptIn(ExperimentalFoundationApi::class, androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun App(stack: MutableList<Screen>, opening: Int, onRecover: (() -> Unit) -> Unit) {
    val scope = rememberCoroutineScope()
    val appearance = com.aditya.adfreetube.ui.LocalAppearance.current
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val host = androidx.compose.ui.platform.LocalContext.current as? MainActivity
    val options = FeedSettings.options
    val feed = remember(History.generation, options, FeedSettings.resetAt) { TvFeed(appContext.cacheDir, options) }
    val home = remember(feed) { HomeModel(scope, feed) }
    DisposableEffect(home) { onDispose { home.dispose() } }
    val shorts = remember(History.generation) { ShortsFeed() }
    val search = remember(History.generation) { SearchState(scope) }
    var tab by remember { mutableStateOf(Tab.Home) }
    var railFocused by remember { mutableStateOf(false) }
    val railRequester = remember { FocusRequester() }
    val contentRequester = remember { FocusRequester() }
    var menuFor by remember { mutableStateOf<Video?>(null) }
    var playlistFor by remember { mutableStateOf<Video?>(null) }
    var shareFor by remember { mutableStateOf<Video?>(null) }
    var voiceHelp by remember { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current

    LaunchedEffect(Unit) { com.aditya.adfreetube.update.Updater.dailyCheck(appContext) }

    // Navigation back from a player stays in this activity and preserves the browsing position.
    LaunchedEffect(opening, home) {
        if (opening > 0 && stack.last() == Screen.Main && tab == Tab.Home)
            home.refresh(manual = false, launch = opening == 1)
    }
    onRecover {
        if (stack.last() == Screen.Main) runCatching { railRequester.requestFocus() }
        else focusManager.moveFocus(FocusDirection.Enter).let { if (!it) focusManager.moveFocus(FocusDirection.Next) }
    }

    fun push(s: Screen) {
        // Opening a video from inside a player replaces it instead of stacking players
        if (stack.lastOrNull() is Screen.Player && (s is Screen.Player || s is Screen.Channel)) stack.removeAt(stack.lastIndex)
        stack.add(s)
    }

    val nav = remember(History.generation) {
        Nav(
            play = { v, queue ->
                if (v.url in History.queue) History.setQueue(History.queue.items.filterNot { it.url == v.url })
                push(Screen.Player(v, queue))
            },
            shorts = { list, i -> push(Screen.Shorts(list, i)) },
            channel = { push(Screen.Channel(it)) },
            playlist = { push(Screen.Playlist(it)) },
            myPlaylist = { push(Screen.MyPlaylist(it)) },
        )
    }

    // Requests from outside the UI: voice results, Assistant, the phone page, casting, links.
    LaunchedEffect(search) {
        AppBus.events.collect { e ->
            when (e) {
                is AppBus.Event.Search -> {
                    while (stack.size > 1) stack.removeAt(stack.lastIndex)
                    tab = Tab.Search
                    search.query = e.query
                    if (e.query.isNotBlank()) search.run(e.query)
                }
                is AppBus.Event.Play -> push(Screen.Player(e.video, e.queue, e.startMs))
                AppBus.Event.Voice -> voiceHelp = true
            }
        }
    }

    if (stack.size > 1) BackHandler { stack.removeAt(stack.lastIndex) }

    CompositionLocalProvider(
        LocalFeed provides feed,
        com.aditya.adfreetube.ui.LocalSections provides remember(feed) { com.aditya.adfreetube.ui.Sections() },
        LocalNav provides nav,
        LocalVideoMenu provides { v -> menuFor = v },
        // YouTube-style vertical scrolling: the focused row glides to a fixed spot near the top.
        LocalBringIntoViewSpec provides rememberPivotSpec(64.dp),
    ) {
        AnimatedContent(
            targetState = stack.last(),
            transitionSpec = {
                fadeIn(tween(if (appearance.animate) 160 else 0)) togetherWith fadeOut(tween(if (appearance.animate) 90 else 0))
            },
            contentKey = { s ->
                when (s) {
                    Screen.Main -> "main"
                    is Screen.Channel -> "c:" + s.url
                    is Screen.Playlist -> "p:" + s.url
                    is Screen.Player -> "v:" + s.video.url
                    is Screen.Shorts -> "s"
                    Screen.Profiles -> "profiles"
                    is Screen.MyPlaylist -> "mp:" + s.id
                }
            },
            label = "screens",
        ) { screen ->
            when (screen) {
                Screen.Main -> {
                    // Back from content goes to the side menu; Back from the menu returns Home, then exits.
                    BackHandler(enabled = stack.size == 1 && (!railFocused || tab != Tab.Home)) {
                        if (!railFocused) runCatching { railRequester.requestFocus() } else tab = Tab.Home
                    }
                    Row(Modifier.fillMaxSize().background(com.aditya.adfreetube.ui.LocalTvBackground.current)) {
                        NavRail(
                            selected = if (tab == Tab.Liked) Tab.You else tab,
                            expanded = railFocused,
                            onSelect = {
                                if (it == Tab.Home) home.refresh()
                                tab = it
                            },
                            selectedRequester = railRequester,
                            onRailFocus = { railFocused = it },
                            onProfile = { push(Screen.Profiles) },
                            onRight = {
                                // Back into the content, onto the item that was focused before opening the menu.
                                val target = home.featured?.url
                                if (tab == Tab.Home && target != null) home.pendingFocus = target
                                else {
                                    runCatching { contentRequester.requestFocus() }
                                    if (railFocused) focusManager.moveFocus(FocusDirection.Right)
                                }
                            },
                        )
                    Box(Modifier.weight(1f).fillMaxHeight()) {
                        AnimatedContent(
                            modifier = Modifier.fillMaxSize().focusRequester(contentRequester).focusRestorer().focusGroup(),
                            targetState = tab,
                            transitionSpec = { fadeIn(tween(if (appearance.animate) 140 else 0)) togetherWith fadeOut(tween(if (appearance.animate) 80 else 0)) },
                            label = "tabs",
                        ) { t ->
                            when (t) {
                                Tab.Home -> HomeScreen(home, onSearch = { tab = Tab.Search }, onVoice = { host?.startVoiceSearch() ?: run { voiceHelp = true } })
                                Tab.Explore -> ExploreScreen()
                                Tab.Music, Tab.Live, Tab.Movies, Tab.Gaming, Tab.Podcasts, Tab.News, Tab.Sports -> ExploreScreen(t.name)
                                Tab.Shorts -> ShortsTab(shorts, scope)
                                Tab.Search -> SearchScreen(search)
                                Tab.Subscriptions -> SubscriptionsScreen()
                                Tab.Library -> LibraryScreen(onOpenTab = { tab = it })
                                Tab.You -> YouScreen { tab = it }
                                Tab.History -> com.aditya.adfreetube.ui.HistoryScreen()
                                Tab.WatchLater -> com.aditya.adfreetube.ui.WatchLaterScreen()
                                Tab.Playlists -> com.aditya.adfreetube.ui.PlaylistsScreen()
                                Tab.Liked -> com.aditya.adfreetube.ui.LikedScreen()
                                Tab.Settings -> SettingsScreen()
                            }
                        }
                        // Logo in the top-right corner, like YouTube TV.
                        if (tab != Tab.Search) com.aditya.adfreetube.ui.BrandLogo(
                            Modifier.align(Alignment.TopEnd).padding(top = 22.dp, end = 28.dp),
                            label = if (tab == Tab.Shorts) "Shorts" else null,
                        )
                    }
                    }
                }
                is Screen.Channel -> key(screen.url) { ChannelScreen(screen.url) }
                is Screen.Playlist -> key(screen.url) { PlaylistScreen(screen.url) }
                is Screen.Player -> key(screen.video.url) {
                    PlayerScreen(screen.video, screen.queue, startMs = screen.startMs, onExit = { nav.repeatList = emptyList(); if (stack.size > 1) stack.removeAt(stack.lastIndex) })
                }
                is Screen.Shorts -> {
                    val feed = remember(screen) { if (screen.list === shorts.items) shorts else ShortsFeed(screen.list) }
                    ShortsPlayer(feed, screen.index, onExit = { if (stack.size > 1) stack.removeAt(stack.lastIndex) })
                }
                Screen.Profiles -> ProfilePicker(onPicked = {
                    stack.removeAll { it == Screen.Profiles }
                    tab = Tab.Home
                })
                is Screen.MyPlaylist -> key(screen.id) { MyPlaylistScreen(screen.id) }
            }
        }

        menuFor?.let { v -> VideoMenu(v, onDismiss = { menuFor = null }, nav = nav, onSaveToPlaylist = { menuFor = null; playlistFor = it }, onShare = { menuFor = null; shareFor = v }) }
        shareFor?.let { video -> com.aditya.adfreetube.ui.ShareVideo(video) { shareFor = null } }
        playlistFor?.let { v -> SaveToPlaylistDialog(v, onDismiss = { playlistFor = null }) }
        if (voiceHelp) {
            Dialog(onDismissRequest = { voiceHelp = false }, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
                val ok = remember { FocusRequester() }
                LaunchedEffect(Unit) { runCatching { ok.requestFocus() } }
                Column(Modifier.background(Color(0xFF1C1C1C), RoundedCornerShape(16.dp)).padding(vertical = 20.dp)) {
                    Text(
                        "This TV's speech engine doesn't work with apps, so use your phone's voice instead:",
                        color = Color.White, fontSize = 15.sp, modifier = Modifier.padding(start = 88.dp, end = 32.dp, bottom = 12.dp),
                    )
                    com.aditya.adfreetube.ui.PhonePageCard("Search by voice from your phone")
                    Text(
                        "On the page, tap 🎤 on your phone's keyboard, speak, and press Search on TV.",
                        color = com.aditya.adfreetube.ui.SubText, fontSize = 12.sp, modifier = Modifier.padding(start = 88.dp, top = 10.dp),
                    )
                    Row(Modifier.padding(start = 88.dp, top = 12.dp)) {
                        com.aditya.adfreetube.ui.Pill("OK", true, { voiceHelp = false }, Modifier.focusRequester(ok))
                    }
                }
            }
        }
    }
}

/** Hold OK on a video: Play, Watch later, Go to channel, Remove from history — like YouTube's "⋮" menu. */
@Composable
private fun VideoMenu(v: Video, onDismiss: () -> Unit, nav: Nav, onSaveToPlaylist: (Video) -> Unit, onShare: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .width(380.dp)
                .background(Color(0xFF212121), RoundedCornerShape(14.dp))
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 10.dp)) {
                AsyncImage(
                    v.thumbnail, null, contentScale = ContentScale.Crop,
                    modifier = Modifier.width(120.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)).background(Chip),
                )
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(v.title, color = Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(v.channel, color = SubText, fontSize = 12.sp, maxLines = 1)
                }
            }
            MenuRow("Play", Modifier.focusRequester(first)) { onDismiss(); nav.open(v) }
            if (!v.isShort) {
                MenuRow("Play next") { History.enqueue(v, true); onDismiss() }
                if (v.url in History.queue) MenuRow("Remove from queue") { History.setQueue(History.queue.items.filterNot { it.url == v.url }); onDismiss() }
                else MenuRow("Add to queue") { History.enqueue(v); onDismiss() }
            }
            MenuRow("Share • QR code", onClick = onShare)
            val later = v.url in History.watchLater
            MenuRow(if (later) "Remove from Watch later" else "Save to Watch later") { History.watchLater.toggle(v); onDismiss() }
            val liked = v.url in History.liked
            MenuRow(if (liked) "Remove from Liked videos" else "Like") { FeedSettings.like(v); onDismiss() }
            MenuRow(if (v.feedId in FeedSettings.disliked) "Undo dislike" else "Dislike") { FeedSettings.dislike(v); onDismiss() }
            MenuRow(if (v.feedId in FeedSettings.hidden) "Show in recommendations" else "Not interested") { FeedSettings.hide(v); onDismiss() }
            if (v.creator.isNotBlank()) MenuRow(if (v.creator in FeedSettings.blocked) "Recommend this channel again" else "Don't recommend this channel") {
                FeedSettings.block(v); onDismiss()
            }
            MenuRow("Save to playlist") { onSaveToPlaylist(v) }
            v.channelUrl?.takeIf { it.isNotBlank() }?.let { url ->
                MenuRow("Go to channel") { onDismiss(); nav.channel(url) }
            }
            if (v.url in History.history) {
                MenuRow("Remove from watch history") { History.removeWatched(v.url); onDismiss() }
            }
        }
    }
}

@Composable
private fun MenuRow(text: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        modifier = modifier.fillMaxWidth(),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(8.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = Color.Transparent,
            contentColor = Color.White,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
    ) {
        Text(text, fontSize = 14.sp, modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp))
    }
}
