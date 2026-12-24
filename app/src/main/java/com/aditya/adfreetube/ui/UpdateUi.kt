package com.aditya.adfreetube.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.aditya.adfreetube.BuildConfig
import com.aditya.adfreetube.update.Updater
import kotlinx.coroutines.launch

/** Starts the install, first sending the user to "Install unknown apps" if Android needs permission. */
fun startUpdate(context: android.content.Context, scope: kotlinx.coroutines.CoroutineScope) {
    if (!Updater.canInstall(context)) {
        if (!Updater.openInstallPermission(context)) {
            android.widget.Toast.makeText(
                context,
                "Allow Sharma’s Tube in Settings → Apps → Security & restrictions → Install unknown apps, then press Install again.",
                android.widget.Toast.LENGTH_LONG,
            ).show()
        }
        return
    }
    scope.launch { Updater.downloadAndInstall(context) }
}

/** Small "Update available" strip shown at the top of Home. */
@Composable
fun UpdateStrip() {
    val st = Updater.state
    if (st !is Updater.State.Available && st !is Updater.State.Downloading && st !is Updater.State.Installing) return
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    Row(
        Modifier.padding(start = ContentStart, end = 32.dp, bottom = 4.dp)
            .background(Color(0xFF2A1414), RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(YtIcons.Update, null, tint = BrandRed, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            when (st) {
                is Updater.State.Downloading -> "Downloading update… ${st.percent}%"
                Updater.State.Installing -> "Installing update…"
                else -> "A new version of Sharma’s Tube is available"
            },
            color = BrandText, fontSize = 13.sp,
        )
        if (st is Updater.State.Available) {
            Spacer(Modifier.width(12.dp))
            Pill("Install", true, { startUpdate(context, scope) })
        }
    }
}

/** Settings section: version, "Check for updates", install. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun UpdateSettings() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val st = Updater.state
    Column(Modifier.padding(start = ContentStart, end = 32.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("About & updates", fontSize = 16.sp, fontWeight = FontWeight.Bold, color = Color.White)
        Text("Sharma’s Tube ${BuildConfig.VERSION_NAME}  •  Checks for updates once a day", fontSize = 12.sp, color = SubText)
        Text(
            when (st) {
                Updater.State.Idle -> ""
                Updater.State.Checking -> "Checking…"
                Updater.State.UpToDate -> "You have the latest version ✓"
                is Updater.State.Available -> "New version ${st.release.versionName} is available." +
                    (st.release.notes.takeIf { it.isNotBlank() }?.let { "\n$it" } ?: "")
                is Updater.State.Downloading -> "Downloading… ${st.percent}%"
                Updater.State.Installing -> "Installing… confirm on the screen that appears."
                is Updater.State.Failed -> st.message
            },
            fontSize = 13.sp, color = if (st is Updater.State.Failed) BrandRed else BrandText,
            modifier = Modifier.padding(vertical = 4.dp),
        )
        Row(Modifier.focusRestorer(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Pill("Check for updates", false, { scope.launch { Updater.check(context) } })
            if (st is Updater.State.Available) Pill("Install update", true, { startUpdate(context, scope) })
        }
        if (st is Updater.State.Available && !Updater.canInstall(context)) {
            Text(
                "First time only: Android will ask you to allow Sharma’s Tube to install apps. Allow it, come back, and press Install again.",
                fontSize = 11.sp, color = SubText,
            )
        }
    }
}
