package com.aditya.adfreetube.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import coil.compose.AsyncImage
import com.aditya.adfreetube.player.ExternalYouTube
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException

internal fun playbackMessage(e: Throwable): String {
    val reason = "${e.javaClass.simpleName} ${e.message}".lowercase()
    return when {
        e is PrivateContentException || "private" in reason -> "This video is private."
        "age-restricted" in reason || "agerestricted" in reason || "confirm your age" in reason -> "This video requires age verification in YouTube."
        "country" in reason || "region" in reason || "geographic" in reason -> "This video is unavailable in your region."
        "recaptcha" in reason || "429" in reason || "quota" in reason -> "YouTube has limited requests. Try again later."
        "sign in" in reason || "login" in reason -> "Sign-in is required in YouTube."
        "timeout" in reason || e is java.io.IOException -> "Can't reach YouTube. Check your connection and retry."
        "format" in reason || "codec" in reason -> "No supported playback format was found for this device."
        e is ContentNotAvailableException -> "This video is unavailable or has been removed."
        else -> "Unable to start playback. Please retry."
    }
}

/**
 * True when YouTube refuses to give this video to third-party apps (currently every
 * "Made for Kids" video, e.g. cartoons), as opposed to a network or decoder problem.
 */
fun isBlockedByYouTube(e: Throwable): Boolean {
    if (e is PrivateContentException) return false
    val msg = e.message.orEmpty().lowercase()
    return e is ContentNotAvailableException || "not available" in msg || "unavailable" in msg
}

/** Launches the official YouTube app, with a toast if it isn't installed. */
fun openInYouTubeApp(context: android.content.Context, url: String) {
    if (!ExternalYouTube.open(context, url)) {
        Toast.makeText(context, "The YouTube app isn't installed on this TV", Toast.LENGTH_LONG).show()
    }
}

/** Full-screen explanation shown in the player for a blocked video, with an "Open in YouTube app" button. */
@Composable
fun BlockedVideoPanel(
    url: String, title: String, thumbnail: String?, onBack: () -> Unit,
    headline: String = "YouTube doesn't let ad-free apps play this video",
    detail: String = "This happens with videos marked \"Made for Kids\", such as cartoons. " +
        "You can watch it in the official YouTube app instead (it shows ads).",
) {
    val context = LocalContext.current
    val openFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { openFocus.requestFocus() } }

    Box(Modifier.fillMaxSize()) {
        AsyncImage(thumbnail, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
        Box(Modifier.fillMaxSize().background(Color(0xE6101010)))
        Column(
            Modifier.align(Alignment.Center).widthIn(max = 640.dp).padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (title.isNotBlank()) {
                Text(
                    title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(14.dp))
            }
            Text(headline, color = Color.White, fontSize = 16.sp, textAlign = TextAlign.Center)
            Spacer(Modifier.height(6.dp))
            Text(
                detail,
                color = SubText, fontSize = 13.sp, lineHeight = 19.sp, textAlign = TextAlign.Center,
            )
            Spacer(Modifier.height(24.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    onClick = { openInYouTubeApp(context, url) },
                    modifier = Modifier.focusRequester(openFocus),
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(22.dp)),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = BrandRed, contentColor = Color.White,
                        focusedContainerColor = Color.White, focusedContentColor = Color.Black,
                    ),
                ) {
                    Row(Modifier.padding(horizontal = 20.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.PlayArrow, null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Open in YouTube app", fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    }
                }
                Surface(
                    onClick = onBack,
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(22.dp)),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = Chip, contentColor = Color.White,
                        focusedContainerColor = Color.White, focusedContentColor = Color.Black,
                    ),
                ) {
                    Text("Go back", fontSize = 14.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 20.dp, vertical = 10.dp))
                }
            }
        }
    }
}
