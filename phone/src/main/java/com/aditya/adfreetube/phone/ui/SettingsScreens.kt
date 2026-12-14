package com.aditya.adfreetube.phone.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FastForward
import androidx.compose.material.icons.filled.FastRewind
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.aditya.adfreetube.AppInfo
import com.aditya.adfreetube.data.History
import com.aditya.adfreetube.data.Takeout
import com.aditya.adfreetube.data.Video
import com.aditya.adfreetube.data.formatDuration
import com.aditya.adfreetube.phone.Downloads
import com.aditya.adfreetube.phone.PhoneSettings
import com.aditya.adfreetube.phone.TvConnection
import com.aditya.adfreetube.update.Updater
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// ------------------------------------------------------------------ Settings

@Composable
fun SettingsScreen(onBack: () -> Unit, onImport: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tick by remember { mutableStateOf(0) } // refresh after toggles
    Column(Modifier.fillMaxSize()) {
        TopBar("Settings", onBack)
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 96.dp)) {
            Group("Appearance") {
                Choice("Theme", listOf("dark" to "Dark", "light" to "Light", "system" to "Phone setting"), PhoneSettings.theme) { PhoneSettings.changeTheme(it) }
            }
            Group("Playback") {
                Toggle("SponsorBlock", "Skip sponsors, self-promotion, intros and outros", History.sponsorBlock) { History.sponsorBlock = it; tick++ }
                Toggle("Autoplay", "Play the next video when one ends", History.autoplay) { History.autoplay = it; tick++ }
                Toggle("Captions", "Show captions when available", History.captions) { History.captions = it; tick++ }
                Toggle("Background play", "Keep playing with the screen off or in other apps", PhoneSettings.backgroundPlay) { PhoneSettings.backgroundPlay = it; tick++ }
                Toggle("Picture-in-picture", "Small floating video when you leave the app", PhoneSettings.pipEnabled) { PhoneSettings.pipEnabled = it; tick++ }
                Choice("Quality on Wi-Fi", listOf(2160, 1440, 1080, 720, 480).map { it to "${it}p" }, History.preferredQuality) { History.preferredQuality = it; tick++ }
            }
            Group("Data saver") {
                Toggle("Data saver", "Lower quality on mobile data", PhoneSettings.dataSaver) { PhoneSettings.dataSaver = it; tick++ }
                if (PhoneSettings.dataSaver) Choice("Quality on mobile data", listOf(720, 480, 360, 240).map { it to "${it}p" }, PhoneSettings.mobileQuality) { PhoneSettings.mobileQuality = it; tick++ }
            }
            Group("Downloads") {
                Choice("Download quality", listOf(1080, 720, 480, 360).map { it to "${it}p" }, PhoneSettings.downloadQuality) { PhoneSettings.downloadQuality = it; tick++ }
                Text("Using " + Downloads.formatSize(Downloads.items.sumOf { it.doneBytes }), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
            }
            Group("TV (Wi-Fi sync & remote)") { TvSettings() }
            Group("Your subscriptions") {
                Text("Import all your YouTube subscriptions from Google Takeout (subscriptions.csv).", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp))
                Button(onClick = onImport, colors = ButtonDefaults.buttonColors(containerColor = BrandRed), modifier = Modifier.padding(16.dp, 8.dp)) { Text("Import subscriptions") }
            }
            Group("About & updates") {
                Text("Mera Youtube ${AppInfo.versionName}", modifier = Modifier.padding(horizontal = 16.dp))
                val st = Updater.state
                Text(
                    when (st) {
                        Updater.State.Idle -> "Checks for updates once a day"
                        Updater.State.Checking -> "Checking…"
                        Updater.State.UpToDate -> "You have the latest version ✓"
                        is Updater.State.Available -> "New version ${st.release.versionName} available"
                        is Updater.State.Downloading -> "Downloading… ${st.percent}%"
                        Updater.State.Installing -> "Installing…"
                        is Updater.State.Failed -> st.message
                    },
                    fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
                )
                Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    TextButton(onClick = { scope.launch { Updater.check(context) } }) { Text("Check for updates") }
                    if (st is Updater.State.Available) Button(onClick = { startUpdate(context, scope) }, colors = ButtonDefaults.buttonColors(containerColor = BrandRed)) { Text("Install") }
                }
            }
            Group("Privacy") {
                var cleared by remember { mutableStateOf(false) }
                TextButton(onClick = { History.clearHistory(); cleared = true }, modifier = Modifier.padding(horizontal = 8.dp)) {
                    Text(if (cleared) "History cleared" else "Clear watch & search history")
                }
            }
            if (tick < 0) Text("")
        }
    }
}

fun startUpdate(context: android.content.Context, scope: kotlinx.coroutines.CoroutineScope) {
    if (!Updater.canInstall(context)) {
        Updater.openInstallPermission(context)
        Toast.makeText(context, "Allow Mera Youtube to install apps, then press Install again.", Toast.LENGTH_LONG).show()
        return
    }
    scope.launch { Updater.downloadAndInstall(context) }
}

@Composable
private fun TvSettings() {
    val scope = rememberCoroutineScope()
    var manual by remember { mutableStateOf("") }
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            TvConnection.tvName?.let { "Connected to $it ✓" } ?: "TV not found. Open Mera Youtube on the TV, on the same Wi-Fi.",
            fontSize = 14.sp,
        )
        if (TvConnection.profiles.isNotEmpty()) {
            Text("Sync with this TV profile:", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TvConnection.profiles.forEach { p ->
                    FilterChip(
                        selected = TvConnection.syncProfile == p.id, onClick = { TvConnection.syncProfile = p.id },
                        label = { Text(p.name) }, border = null,
                        leadingIcon = { Box(Modifier.size(18.dp).background(Color(p.color), CircleShape)) },
                        colors = FilterChipDefaults.filterChipColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
                    )
                }
            }
            Text("Subscriptions, Watch later, likes, playlists and history sync automatically on Wi-Fi.", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (TvConnection.lastSync > 0) Text("Last synced: " + java.text.DateFormat.getDateTimeInstance().format(java.util.Date(TvConnection.lastSync)), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (TvConnection.syncMessage.isNotBlank()) Text(TvConnection.syncMessage, fontSize = 12.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TextButton(onClick = { scope.launch { if (!TvConnection.syncNow()) TvConnection.onForeground() } }) { Text("Sync now") }
            TextButton(onClick = { TvConnection.onForeground() }) { Text("Find TV") }
        }
        OutlinedTextField(
            value = manual, onValueChange = { manual = it }, singleLine = true,
            label = { Text("Or enter the TV address (e.g. 192.168.1.36)") },
            modifier = Modifier.fillMaxWidth(),
        )
        if (manual.isNotBlank()) TextButton(onClick = { TvConnection.connectManually(manual) }) { Text("Connect") }
    }
}

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Column(Modifier.padding(vertical = 10.dp)) {
        Text(title, color = BrandRed, fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
        content()
        HorizontalDivider(Modifier.padding(top = 10.dp), color = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f))
    }
}

@Composable
private fun Toggle(title: String, sub: String, value: Boolean, onChange: (Boolean) -> Unit) {
    var v by remember(value) { mutableStateOf(value) }
    Row(Modifier.fillMaxWidth().clickable { v = !v; onChange(v) }.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontSize = 15.sp)
            Text(sub, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = v, onCheckedChange = { v = it; onChange(it) }, colors = SwitchDefaults.colors(checkedTrackColor = BrandRed))
    }
}

@Composable
private fun <T> Choice(title: String, options: List<Pair<T, String>>, value: T, onChange: (T) -> Unit) {
    var v by remember(value) { mutableStateOf(value) }
    Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
        Text(title, fontSize = 15.sp)
        Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            options.forEach { (key, label) ->
                FilterChip(
                    selected = key == v, onClick = { v = key; onChange(key) }, label = { Text(label) }, border = null,
                    colors = FilterChipDefaults.filterChipColors(
                        containerColor = MaterialTheme.colorScheme.surfaceVariant,
                        selectedContainerColor = MaterialTheme.colorScheme.onBackground, selectedLabelColor = MaterialTheme.colorScheme.background,
                    ),
                )
            }
        }
    }
}

// ------------------------------------------------------------------ TV remote

@Composable
fun RemoteScreen(onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf<org.json.JSONObject?>(null) }
    var seeking by remember { mutableStateOf<Float?>(null) }
    LaunchedEffect(Unit) {
        if (!TvConnection.connected) TvConnection.onForeground()
        while (true) {
            status = TvConnection.status()
            delay(1000)
        }
    }
    fun act(a: String, ms: Long = 0) = scope.launch { status = TvConnection.control(a, ms) ?: status }
    Column(Modifier.fillMaxSize()) {
        TopBar("TV remote", onBack)
        val s = status
        if (s == null) {
            CenterMessage("Looking for Mera Youtube on your TV…\nMake sure the TV app is open and both are on the same Wi-Fi.")
            return@Column
        }
        Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(TvConnection.tvName ?: "TV", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            val state = s.optInt("state", -1)
            if (state == -1) {
                Text("Nothing is playing on the TV.\nOpen a video here and tap \"Play on TV\".", color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@Column
            }
            AsyncImage(s.optString("thumbnail").ifEmpty { null }, null, contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant))
            Text(s.optString("title"), fontSize = 17.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(s.optString("channel"), color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp)
            val dur = s.optLong("duration").coerceAtLeast(1)
            val pos = s.optLong("position")
            Slider(
                value = seeking ?: (pos.toFloat() / dur), onValueChange = { seeking = it },
                onValueChangeFinished = { seeking?.let { act("seek", (it * dur).toLong()) }; seeking = null },
                colors = SliderDefaults.colors(thumbColor = BrandRed, activeTrackColor = BrandRed),
            )
            Text("${formatDuration(pos / 1000).ifEmpty { "0:00" }} / ${formatDuration(dur / 1000)}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                RemoteButton(Icons.Default.FastRewind) { act("back") }
                FilledIconButton(onClick = { act("toggle") }, modifier = Modifier.size(72.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = BrandRed)) {
                    Icon(if (state == 1) Icons.Default.Pause else Icons.Default.PlayArrow, "Play/pause", tint = Color.White, modifier = Modifier.size(36.dp))
                }
                RemoteButton(Icons.Default.FastForward) { act("forward") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                RemoteButton(Icons.AutoMirrored.Filled.VolumeDown) { act("volumeDown") }
                RemoteButton(Icons.Default.Stop) { act("stop") }
                RemoteButton(Icons.AutoMirrored.Filled.VolumeUp) { act("volumeUp") }
            }
            Text("TV volume: ${s.optInt("volume")}%", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun RemoteButton(icon: ImageVector, onClick: () -> Unit) {
    FilledIconButton(onClick = onClick, modifier = Modifier.size(56.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)) {
        Icon(icon, null, tint = MaterialTheme.colorScheme.onBackground)
    }
}

// ------------------------------------------------------------------ Video menu (⋮ / long press)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoMenuSheet(v: Video, onDismiss: () -> Unit) {
    val nav = LocalNav.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var choosePlaylist by remember { mutableStateOf(false) }
    if (choosePlaylist) {
        PlaylistChooser(v, onDismiss)
        return
    }
    ModalBottomSheet(onDismissRequest = onDismiss) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            AsyncImage(v.thumbnail, null, contentScale = ContentScale.Crop, modifier = Modifier.width(110.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)))
            Spacer(Modifier.width(12.dp))
            Column {
                Text(v.title, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(v.channel, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        val later = v.url in History.watchLater
        MenuItem(Icons.Default.WatchLater, if (later) "Remove from Watch later" else "Save to Watch later") { History.watchLater.toggle(v); onDismiss() }
        MenuItem(Icons.AutoMirrored.Filled.PlaylistAdd, "Save to playlist") { choosePlaylist = true }
        MenuItem(Icons.Default.Download, "Download") { Downloads.add(v, false); Toast.makeText(context, "Downloading…", Toast.LENGTH_SHORT).show(); onDismiss() }
        MenuItem(Icons.Default.Headphones, "Download audio only") { Downloads.add(v, true); Toast.makeText(context, "Downloading audio…", Toast.LENGTH_SHORT).show(); onDismiss() }
        MenuItem(Icons.Default.Cast, "Play on TV") {
            scope.launch {
                val ok = TvConnection.playOnTv(v, 0)
                Toast.makeText(context, if (ok) "Playing on TV" else "TV not found. Open Mera Youtube on the TV.", Toast.LENGTH_SHORT).show()
                onDismiss()
            }
        }
        v.channelUrl?.takeIf { it.isNotBlank() }?.let { url -> MenuItem(Icons.Default.Person, "Go to channel") { onDismiss(); nav.channel(url) } }
        MenuItem(Icons.Default.Share, "Share") {
            context.startActivity(android.content.Intent.createChooser(android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, v.url), "Share"))
            onDismiss()
        }
        if (v.url in History.history) MenuItem(Icons.Default.Stop, "Remove from history") { History.history.remove(v.url); onDismiss() }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun MenuItem(icon: ImageVector, text: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null)
        Spacer(Modifier.width(20.dp))
        Text(text, fontSize = 15.sp)
    }
}

@Composable
private fun PlaylistChooser(v: Video, onDismiss: () -> Unit) {
    var naming by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (naming) "New playlist" else "Save to playlist") },
        text = {
            if (naming) {
                OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Name") })
            } else {
                Column {
                    Row(Modifier.fillMaxWidth().clickable { naming = true }.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Add, null); Spacer(Modifier.width(12.dp)); Text("New playlist")
                    }
                    History.myPlaylists.forEach { p ->
                        val inIt = p.videos.any { it.url == v.url }
                        Row(Modifier.fillMaxWidth().clickable {
                            if (inIt) History.removeFromPlaylist(p.id, v.url) else History.addToPlaylist(p.id, v)
                            onDismiss()
                        }.padding(vertical = 10.dp)) { Text((if (inIt) "✓  " else "") + "${p.name} (${p.videos.size})") }
                    }
                }
            }
        },
        confirmButton = {
            if (naming) TextButton(onClick = { History.createPlaylist(name, v); onDismiss() }) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Imports a subscriptions.csv picked with the phone's file picker. */
fun importTakeout(context: android.content.Context, uri: android.net.Uri) {
    val text = runCatching { context.contentResolver.openInputStream(uri)?.bufferedReader()?.readText() }.getOrNull().orEmpty()
    val channels = Takeout.parseSubscriptions(text)
    if (channels.isEmpty()) {
        Toast.makeText(context, "No channels found. Pick subscriptions.csv from your Google Takeout download.", Toast.LENGTH_LONG).show()
        return
    }
    val added = History.importSubscriptions(channels)
    Toast.makeText(context, "Imported ${channels.size} channels ($added new)", Toast.LENGTH_LONG).show()
}
