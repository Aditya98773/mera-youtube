package com.aditya.adfreetube.phone

import android.Manifest
import android.app.PictureInPictureParams
import android.content.ComponentName
import android.content.Intent
import android.content.pm.ActivityInfo
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Subscriptions
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Subscriptions
import androidx.compose.material.icons.outlined.VideoLibrary
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.aditya.adfreetube.data.History
import com.aditya.adfreetube.data.Takeout
import com.aditya.adfreetube.data.Video
import com.aditya.adfreetube.phone.ui.BrandRed
import com.aditya.adfreetube.phone.ui.ChannelScreen
import com.aditya.adfreetube.phone.ui.DownloadsScreen
import com.aditya.adfreetube.phone.ui.HomeModel
import com.aditya.adfreetube.phone.ui.HomeScreen
import com.aditya.adfreetube.phone.ui.LibraryScreen
import com.aditya.adfreetube.phone.ui.LocalNav
import com.aditya.adfreetube.phone.ui.MeraTheme
import com.aditya.adfreetube.phone.ui.MiniPlayer
import com.aditya.adfreetube.phone.ui.MyPlaylistScreen
import com.aditya.adfreetube.phone.ui.Nav
import com.aditya.adfreetube.phone.ui.PlayerSurface
import com.aditya.adfreetube.phone.ui.PlaylistScreen
import com.aditya.adfreetube.phone.ui.RemoteScreen
import com.aditya.adfreetube.phone.ui.SearchModel
import com.aditya.adfreetube.phone.ui.SearchScreen
import com.aditya.adfreetube.phone.ui.SettingsScreen
import com.aditya.adfreetube.phone.ui.ShortsPager
import com.aditya.adfreetube.phone.ui.ShortsTab
import com.aditya.adfreetube.phone.ui.SubscriptionsScreen
import com.aditya.adfreetube.phone.ui.VideoListScreen
import com.aditya.adfreetube.phone.ui.VideoMenuSheet
import com.aditya.adfreetube.phone.ui.WatchScreen
import com.aditya.adfreetube.phone.ui.importTakeout
import com.aditya.adfreetube.phone.ui.isDarkTheme
import com.aditya.adfreetube.phone.ui.startUpdate
import com.aditya.adfreetube.update.Updater
import com.google.common.util.concurrent.ListenableFuture

enum class Tab(val label: String, val icon: ImageVector, val selectedIcon: ImageVector) {
    Home("Home", Icons.Outlined.Home, Icons.Filled.Home),
    Shorts("Shorts", Icons.Outlined.Bolt, Icons.Filled.Bolt),
    Subscriptions("Subscriptions", Icons.Outlined.Subscriptions, Icons.Filled.Subscriptions),
    Library("You", Icons.Outlined.VideoLibrary, Icons.Filled.VideoLibrary),
}

sealed interface Screen {
    data object Search : Screen
    data object Settings : Screen
    data object Remote : Screen
    data object Downloads : Screen
    data class List(val key: String) : Screen
    data class Channel(val url: String) : Screen
    data class Playlist(val url: String) : Screen
    data class MyPlaylist(val id: String) : Screen
    data class Shorts(val list: kotlin.collections.List<Video>, val index: Int) : Screen
}

class MainActivity : ComponentActivity() {
    private val stack = mutableStateListOf<Screen>()
    private var controller: ListenableFuture<MediaController>? = null
    var inPip by mutableStateOf(false)
        private set
    var fullscreen by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        if (Build.VERSION.SDK_INT >= 33) {
            registerForActivityResult(ActivityResultContracts.RequestPermission()) {}.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
        setContent { MeraTheme { Root() } }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    override fun onStart() {
        super.onStart()
        // Keeps the background-play service bound while the app is open.
        controller = MediaController.Builder(this, SessionToken(this, ComponentName(this, PlaybackService::class.java))).buildAsync()
        TvConnection.onForeground()
    }

    override fun onStop() {
        super.onStop()
        TvConnection.onBackground()
        // Without background play, leaving the app pauses (unless we're in picture-in-picture).
        if (!PhoneSettings.backgroundPlay && !inPip) PlayerHolder.player.pause()
    }

    override fun onDestroy() {
        controller?.let { MediaController.releaseFuture(it) }
        super.onDestroy()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        intent ?: return
        val text = when (intent.action) {
            Intent.ACTION_VIEW -> intent.dataString
            Intent.ACTION_SEND -> intent.getStringExtra(Intent.EXTRA_TEXT)
            else -> null
        }
        if (intent.getStringExtra("open") == "downloads") stack.add(Screen.Downloads)
        val id = text?.let { Takeout.videoId(it) } ?: return
        PlayerHolder.play(Video("https://www.youtube.com/watch?v=$id", "", "", null, -1))
    }

    /** Leaving the app while a video plays → floating picture-in-picture window. */
    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (PhoneSettings.pipEnabled && PlayerHolder.current != null && PlayerHolder.player.isPlaying && !PlayerHolder.audioOnly && stack.none { it is Screen.Shorts }) {
            runCatching { enterPictureInPictureMode(PictureInPictureParams.Builder().setAspectRatio(Rational(16, 9)).build()) }
        }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        inPip = isInPictureInPictureMode
    }

    fun changeFullscreen(on: Boolean) {
        fullscreen = on
        requestedOrientation = if (on) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        val c = WindowCompat.getInsetsController(window, window.decorView)
        if (on) {
            c.hide(WindowInsetsCompat.Type.systemBars())
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            c.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    @Composable
    private fun Root() {
        val scope = rememberCoroutineScope()
        val context = LocalContext.current
        val home = remember { HomeModel(scope) }
        val search = remember { SearchModel() }
        var tab by remember { mutableStateOf(Tab.Home) }
        var menuFor by remember { mutableStateOf<Video?>(null) }
        val importer = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri -> uri?.let { importTakeout(context, it) } }
        val dark = isDarkTheme()

        LaunchedEffect(dark) {
            WindowCompat.getInsetsController(window, window.decorView).apply {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
        LaunchedEffect(History.generation) { home.refresh() }
        LaunchedEffect(Unit) { Updater.dailyCheck(applicationContext) }

        val nav = remember {
            Nav(
                play = { v, q -> PlayerHolder.play(v, q) },
                shorts = { list, i -> stack.add(Screen.Shorts(list, i)) },
                channel = { PlayerHolder.expanded = false; stack.add(Screen.Channel(it)) },
                playlist = { stack.add(Screen.Playlist(it)) },
                myPlaylist = { stack.add(Screen.MyPlaylist(it)) },
                menu = { menuFor = it },
                open = { key ->
                    when {
                        key == "remote" -> { PlayerHolder.expanded = false; stack.add(Screen.Remote) }
                        key == "downloads" -> stack.add(Screen.Downloads)
                        key.startsWith("list:") -> stack.add(Screen.List(key.removePrefix("list:")))
                    }
                },
            )
        }

        // Picture-in-picture: only the video.
        if (inPip) {
            PlayerSurface(Modifier.fillMaxSize(), controls = false)
            return
        }

        val playerOpen = PlayerHolder.current != null && stack.lastOrNull() !is Screen.Shorts && tab != Tab.Shorts
        BackHandler(enabled = fullscreen) { changeFullscreen(false) }
        BackHandler(enabled = !fullscreen && playerOpen && PlayerHolder.expanded) { PlayerHolder.expanded = false }
        BackHandler(enabled = !(playerOpen && PlayerHolder.expanded) && stack.isNotEmpty()) { stack.removeAt(stack.lastIndex) }
        BackHandler(enabled = !(playerOpen && PlayerHolder.expanded) && stack.isEmpty() && tab != Tab.Home) { tab = Tab.Home }

        androidx.compose.runtime.CompositionLocalProvider(LocalNav provides nav) {
          // Surface gives every Text/Icon the theme's text colour (white on dark, black on light).
          Surface(color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground, modifier = Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize().then(if (stack.isNotEmpty()) Modifier.navigationBarsPadding() else Modifier)) {
                    Box(Modifier.weight(1f).fillMaxWidth().statusBarsPadding()) {
                        when (val s = stack.lastOrNull()) {
                            null -> Column {
                                if (tab != Tab.Shorts) TopAppBar(onSearch = { stack.add(Screen.Search) }, onRemote = { stack.add(Screen.Remote) }, onSettings = { stack.add(Screen.Settings) })
                                UpdateBanner()
                                val pad = PaddingValues(bottom = 16.dp)
                                when (tab) {
                                    Tab.Home -> HomeScreen(home, pad)
                                    Tab.Shorts -> ShortsTab()
                                    Tab.Subscriptions -> SubscriptionsScreen(pad, onImport = { importer.launch("*/*") })
                                    Tab.Library -> LibraryScreen(pad)
                                }
                            }
                            Screen.Search -> SearchScreen(search, onBack = { stack.removeAt(stack.lastIndex) })
                            Screen.Settings -> SettingsScreen(onBack = { stack.removeAt(stack.lastIndex) }, onImport = { importer.launch("*/*") })
                            Screen.Remote -> RemoteScreen(onBack = { stack.removeAt(stack.lastIndex) })
                            Screen.Downloads -> DownloadsScreen(onBack = { stack.removeAt(stack.lastIndex) })
                            is Screen.List -> VideoListScreen(s.key, onBack = { stack.removeAt(stack.lastIndex) })
                            is Screen.Channel -> androidx.compose.runtime.key(s.url) { ChannelScreen(s.url, onBack = { stack.removeAt(stack.lastIndex) }) }
                            is Screen.Playlist -> androidx.compose.runtime.key(s.url) { PlaylistScreen(s.url, onBack = { stack.removeAt(stack.lastIndex) }) }
                            is Screen.MyPlaylist -> MyPlaylistScreen(s.id, onBack = { stack.removeAt(stack.lastIndex) })
                            is Screen.Shorts -> ShortsPager(s.list, s.index)
                        }
                    }
                    if (playerOpen && !PlayerHolder.expanded) MiniPlayer()
                    if (stack.isEmpty()) BottomBar(tab) { t ->
                        if (t == tab && t == Tab.Home) home.refresh()
                        tab = t
                    }
                }
                AnimatedVisibility(
                    visible = playerOpen && PlayerHolder.expanded,
                    enter = slideInVertically { it },
                    exit = slideOutVertically { it },
                ) {
                    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).then(if (fullscreen) Modifier else Modifier.statusBarsPadding())) {
                        WatchScreen(fullscreen = fullscreen, onFullscreen = ::changeFullscreen)
                    }
                }
                menuFor?.let { VideoMenuSheet(it, onDismiss = { menuFor = null }) }
            }
          }
        }
    }

    @Composable
    private fun TopAppBar(onSearch: () -> Unit, onRemote: () -> Unit, onSettings: () -> Unit) {
        Row(Modifier.fillMaxWidth().height(52.dp).padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(painterResource(R.drawable.logo_mark), "Mera Youtube", modifier = Modifier.size(30.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                buildAnnotatedString {
                    withStyle(SpanStyle(color = MaterialTheme.colorScheme.onBackground)) { append("Mera") }
                    withStyle(SpanStyle(color = BrandRed)) { append(" Youtube") }
                },
                fontSize = 19.sp, fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onRemote) { Icon(Icons.Default.Cast, "TV", tint = if (TvConnection.connected) BrandRed else MaterialTheme.colorScheme.onBackground) }
            IconButton(onClick = onSearch) { Icon(Icons.Default.Search, "Search") }
            IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "Settings") }
        }
    }

    @Composable
    private fun UpdateBanner() {
        val st = Updater.state
        if (st !is Updater.State.Available && st !is Updater.State.Downloading) return
        val context = LocalContext.current
        val scope = rememberCoroutineScope()
        Surface(color = MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(if (st is Updater.State.Downloading) "Downloading update… ${st.percent}%" else "A new version of Mera Youtube is available", fontSize = 13.sp, modifier = Modifier.weight(1f))
                if (st is Updater.State.Available) Button(onClick = { startUpdate(context, scope) }, colors = ButtonDefaults.buttonColors(containerColor = BrandRed)) { Text("Install") }
            }
        }
    }

    @Composable
    private fun BottomBar(selected: Tab, onSelect: (Tab) -> Unit) {
        NavigationBar(containerColor = MaterialTheme.colorScheme.background, tonalElevation = 0.dp) {
            Tab.entries.forEach { t ->
                NavigationBarItem(
                    selected = t == selected, onClick = { onSelect(t) },
                    icon = { Icon(if (t == selected) t.selectedIcon else t.icon, t.label) },
                    label = { Text(t.label, fontSize = 11.sp) },
                    colors = NavigationBarItemDefaults.colors(indicatorColor = MaterialTheme.colorScheme.surfaceVariant),
                )
            }
        }
    }
}
