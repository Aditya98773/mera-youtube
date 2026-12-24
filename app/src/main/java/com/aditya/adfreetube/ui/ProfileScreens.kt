package com.aditya.adfreetube.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.aditya.adfreetube.data.Profile
import com.aditya.adfreetube.data.Profiles

/** Coloured circle with the profile's first letter. */
@Composable
fun ProfileAvatar(p: Profile, size: Dp, modifier: Modifier = Modifier) {
    Box(modifier.size(size).background(Color(p.color), CircleShape), contentAlignment = Alignment.Center) {
        Text(
            p.name.trim().take(1).uppercase().ifEmpty { "?" },
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.45f).sp,
        )
    }
}

/** Netflix-style "Who's watching?" screen. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ProfilePicker(onPicked: () -> Unit) {
    val context = LocalContext.current
    val first = remember { FocusRequester() }
    var adding by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { runCatching { first.requestFocus() } }

    Column(
        Modifier.fillMaxSize().background(BrandBackground),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("Who's watching?", color = BrandText, fontSize = 30.sp, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(36.dp))
        Row(Modifier.focusRestorer(), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
            Profiles.all.forEach { p ->
                ProfileTile(
                    label = p.name,
                    modifier = if (p.id == Profiles.current.id || (Profiles.current == Profiles.guest && p == Profiles.all.first())) Modifier.focusRequester(first) else Modifier,
                    onClick = {
                        if (p.id != Profiles.current.id) Profiles.select(context, p)
                        onPicked()
                    },
                ) { ProfileAvatar(p, 96.dp) }
            }
            ProfileTile("Guest", onClick = {
                Profiles.select(context, Profiles.guest)
                onPicked()
            }) { ProfileAvatar(Profiles.guest, 96.dp) }
            if (Profiles.all.size < 6) {
                ProfileTile("Add profile", onClick = { adding = true }) {
                    Box(Modifier.size(96.dp).background(Chip, CircleShape), contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Add, null, tint = Color.White, modifier = Modifier.size(40.dp))
                    }
                }
            }
        }
    }

    if (adding) {
        TextEntryDialog(
            title = "New profile name",
            onDone = { name ->
                adding = false
                if (name.isNotBlank()) {
                    Profiles.select(context, Profiles.add(name))
                    onPicked()
                }
            },
            onCancel = { adding = false },
        )
    }
}

@Composable
private fun ProfileTile(label: String, onClick: () -> Unit, modifier: Modifier = Modifier, avatar: @Composable () -> Unit) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Surface(
            onClick = onClick,
            modifier = modifier,
            shape = ClickableSurfaceDefaults.shape(CircleShape),
            colors = ClickableSurfaceDefaults.colors(containerColor = Color.Transparent, focusedContainerColor = Color.White),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1.1f),
        ) {
            Box(Modifier.padding(4.dp)) { avatar() }
        }
        Spacer(Modifier.height(12.dp))
        Text(label, color = BrandText, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.width(110.dp), textAlign = TextAlign.Center)
    }
}

/** Name entry with the app's own on-screen keyboard (no system keyboard covering the screen). */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun TextEntryDialog(title: String, initial: String = "", onDone: (String) -> Unit, onCancel: () -> Unit) {
    var text by remember { mutableStateOf(initial) }
    val firstKey = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { firstKey.requestFocus() } }
    Dialog(onDismissRequest = onCancel, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Column(
            Modifier.background(Color(0xFF1C1C1C), RoundedCornerShape(16.dp)).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(title, color = BrandText, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Box(
                Modifier.width(KEY_W * 7 + 36.dp).height(42.dp).background(Chip, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(text.ifEmpty { "Type a name" } + if (text.isNotEmpty()) "|" else "", color = if (text.isEmpty()) SubText else BrandText, fontSize = 16.sp, maxLines = 1)
            }
            Spacer(Modifier.height(6.dp))
            Column(Modifier.focusRestorer(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                KEY_ROWS.forEachIndexed { r, row ->
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        row.forEachIndexed { i, ch ->
                            Key(
                                ch.toString(),
                                onClick = {
                                    if (text.length < 30) {
                                        // Capitalise the first letter of each word automatically.
                                        val c = if (text.isEmpty() || text.endsWith(" ")) ch.uppercaseChar() else ch
                                        text += c
                                    }
                                },
                                modifier = if (r == 0 && i == 0) Modifier.focusRequester(firstKey) else Modifier,
                            )
                        }
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Key("Space", width = KEY_W * 3 + 12.dp, onClick = { if (text.isNotEmpty() && !text.endsWith(" ")) text += " " })
                    Key("⌫", width = KEY_W * 2 + 6.dp, onClick = { text = text.dropLast(1) })
                    Key("Clear", width = KEY_W * 2 + 6.dp, onClick = { text = "" })
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Key("Cancel", width = KEY_W * 3 + 12.dp, onClick = onCancel)
                    Key("Done", width = KEY_W * 4 + 18.dp, primary = true, onClick = { onDone(text.trim()) })
                }
            }
        }
    }
}

/** Settings section to rename / delete profiles. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ProfilesSettings() {
    val context = LocalContext.current
    var renaming by remember { mutableStateOf<Profile?>(null) }
    var confirmDelete by remember { mutableStateOf<Profile?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Profiles.all.forEach { p ->
            Row(Modifier.focusRestorer(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                ProfileAvatar(p, 32.dp)
                Text(p.name + if (p.id == Profiles.current.id) "  (current)" else "", color = BrandText, fontSize = 14.sp, modifier = Modifier.width(180.dp))
                Pill("Rename", false, { renaming = p })
                if (Profiles.all.size > 1) {
                    Pill(if (confirmDelete == p) "Press again to delete" else "Delete", confirmDelete == p, {
                        if (confirmDelete == p) { Profiles.delete(context, p.id); confirmDelete = null } else confirmDelete = p
                    })
                }
            }
        }
    }
    renaming?.let { p ->
        TextEntryDialog("Rename ${p.name}", initial = p.name, onDone = { Profiles.rename(p.id, it); renaming = null }, onCancel = { renaming = null })
    }
}
