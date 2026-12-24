package com.aditya.adfreetube.ui

import android.content.Context
import android.os.Build
import androidx.compose.foundation.Image
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil.imageLoader
import com.aditya.adfreetube.BuildConfig
import com.aditya.adfreetube.data.History
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class Appearance(context: Context) {
    private val prefs = History.prefsFor(context, History.currentPrefs)
    var theme by mutableStateOf(prefs.getString("theme", "AMOLED")!!)
    var text by mutableStateOf(prefs.getInt("font", 100))
    var scale by mutableStateOf(prefs.getInt("scale", 100))
    var thumbnail by mutableStateOf(prefs.getInt("thumbnail", 100))
    var animate by mutableStateOf(prefs.getBoolean("animate", true))
    var sidebar by mutableStateOf(prefs.getString("rail", "Auto")!!)
    fun save() = prefs.edit().putString("theme", theme).putInt("font", text).putInt("scale", scale)
        .putInt("thumbnail", thumbnail).putBoolean("animate", animate).putString("rail", sidebar).apply()
}

val LocalAppearance = staticCompositionLocalOf<Appearance> { error("Missing appearance preferences") }

@Composable
fun DisplayHost(content: @Composable () -> Unit) {
    val context = LocalContext.current
    val display = remember(History.generation) { Appearance(context) }
    val density = LocalDensity.current
    val dark = display.theme == "Dark" || display.theme == "System" && !isSystemInDarkTheme()
    val background = if (dark) Color(0xFF17181B) else Color.Black
    CompositionLocalProvider(LocalAppearance provides display, LocalTvBackground provides background,
        LocalDensity provides Density(density.density * display.scale / 100f, density.fontScale * display.text / 100f),
        content = content)
}

val LocalTvBackground = staticCompositionLocalOf { Color.Black }

@Composable
fun DisplaySettings() {
    val a = LocalAppearance.current
    @Composable fun choices(label: String, values: List<String>, current: String, choose: (String) -> Unit) {
        Column(Modifier.padding(start = ContentStart)) {
            Text(label, color = Color.White, fontSize = 15.sp, modifier = Modifier.padding(bottom = 6.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(values) { v -> Pill(v, current == v, { choose(v); a.save() }) }
            }
        }
    }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionTitle("Appearance")
        choices("Background", listOf("AMOLED", "Dark", "System"), a.theme) { a.theme = it }
        choices("Text size (%)", listOf("90", "100", "110", "120"), a.text.toString()) { a.text = it.toInt() }
        choices("Interface scale (%)", listOf("90", "95", "100", "105"), a.scale.toString()) { a.scale = it.toInt() }
        choices("Home thumbnail size (%)", listOf("85", "100", "115"), a.thumbnail.toString()) { a.thumbnail = it.toInt() }
        choices("Sidebar", listOf("Auto", "Expanded", "Icons"), a.sidebar) { a.sidebar = it }
        choices("Screen transitions", listOf("On", "Off"), if (a.animate) "On" else "Off") { a.animate = it == "On" }
    }
}

@Composable
fun Diagnostics() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var report by remember { mutableStateOf(false) }
    var size by remember { mutableStateOf("Calculating…") }
    suspend fun usage() = withContext(Dispatchers.IO) {
        context.cacheDir.walkTopDown().filter { it.isFile }.sumOf { it.length() } / 1048576
    }
    LaunchedEffect(Unit) { size = "${usage()} MB" }
    Column(Modifier.padding(start = ContentStart), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("About Mera Youtube  •  ${BuildConfig.VERSION_NAME}", color = Color.White, fontSize = 18.sp)
        Text("${Build.MANUFACTURER} ${Build.MODEL}  •  Android ${Build.VERSION.RELEASE}  •  Cache: $size", color = SubText, fontSize = 13.sp)
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Pill("Clear images and feed cache", false, {
                context.imageLoader.memoryCache?.clear()
                scope.launch {
                    withContext(Dispatchers.IO) {
                        context.imageLoader.diskCache?.clear()
                        context.cacheDir.resolve("feeds").deleteRecursively()
                    }
                    size = "${usage()} MB"
                }
            })
            Pill("Report issue", false, { report = !report })
        }
        if (report) {
            Text("Scan with your phone to open GitHub. Nothing is submitted automatically.", color = SubText, fontSize = 13.sp)
            Image(remember { qrBitmap("https://github.com/${BuildConfig.UPDATE_REPO}/issues/new") }, "Issue link", Modifier.size(126.dp))
        }
    }
}
