package com.aditya.adfreetube.ui

import androidx.compose.foundation.Image
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text
import com.aditya.adfreetube.R
import com.aditya.adfreetube.data.Profiles

enum class Tab(val label: String, val icon: ImageVector) {
    Search("Search", Icons.Default.Search),
    Home("Home", Icons.Default.Home),
    Explore("Explore", YtIcons.Explore),
    Shorts("Shorts", YtIcons.Shorts),
    Subscriptions("Subscriptions", YtIcons.Subscriptions),
    Library("Library", YtIcons.Library),
    You("You", YtIcons.ThumbUp),
    Music("Music", YtIcons.Headphones),
    Live("Live", YtIcons.Live),
    Movies("Movies & TV", YtIcons.Movies),
    Gaming("Gaming", YtIcons.Gaming),
    News("News", YtIcons.News),
    Sports("Sports", YtIcons.Sports),
    Podcasts("Podcasts", YtIcons.Mic),
    History("History", YtIcons.History),
    WatchLater("Watch later", YtIcons.WatchLater),
    Playlists("Playlists", YtIcons.PlaylistPlay),
    Liked("Liked videos", YtIcons.ThumbUp),
    Settings("Settings", Icons.Default.Settings),
}

private val MAIN = listOf(Tab.Search, Tab.Home, Tab.Shorts, Tab.Explore, Tab.Music, Tab.Gaming, Tab.News, Tab.Sports, Tab.Subscriptions)
private val YOU = listOf(Tab.You, Tab.Library, Tab.History, Tab.WatchLater, Tab.Playlists)

/**
 * Expand labels only while the remote is in the menu. Keep Settings pinned at the bottom.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun NavRail(
    selected: Tab?,
    expanded: Boolean,
    onSelect: (Tab) -> Unit,
    selectedRequester: FocusRequester,
    onRailFocus: (Boolean) -> Unit,
    onRight: () -> Unit,
    onProfile: () -> Unit,
) {
    val display = LocalAppearance.current
    val showLabels = display.sidebar == "Expanded" || (expanded && display.sidebar != "Icons")
    val width = animateDpAsState(if (showLabels) RailWidth else 58.dp,
        animationSpec = androidx.compose.animation.core.tween(if (display.animate) 170 else 0), label = "navigation width").value
    val labels = width > 156.dp
    LaunchedEffect(expanded) {
        if (expanded && selected != null) selectedRequester.requestFocus()
    }
    Column(
        Modifier
            .fillMaxHeight()
            .width(width)
            .background(LocalTvBackground.current)
            .onFocusChanged { onRailFocus(it.hasFocus) }
            .focusProperties { enter = { selectedRequester } }
            .focusGroup()
            .onPreviewKeyEvent { e ->
                if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionRight) { onRight(); true } else false
            }
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp),
    ) {
        // Profile
        val p = Profiles.current
        Surface(
            onClick = onProfile,
            modifier = Modifier.fillMaxWidth().height(44.dp),
            shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(22.dp)),
            colors = ClickableSurfaceDefaults.colors(
                containerColor = Color.Transparent, contentColor = Color.White,
                focusedContainerColor = Color.White, focusedContentColor = Color.Black,
            ),
            scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
        ) {
            Row(Modifier.fillMaxHeight().padding(start = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                ProfileAvatar(p, 28.dp)
                Spacer(Modifier.width(12.dp))
                if (labels) Text(p.name, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.height(6.dp))
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            MAIN.forEach { RailItem(it, it == selected, selectedRequester, onSelect, labels, expanded) }
            Divider()
            YOU.forEach { RailItem(it, it == selected, selectedRequester, onSelect, labels, expanded) }
        }
        Divider()
        RailItem(Tab.Settings, selected == Tab.Settings, selectedRequester, onSelect, labels, expanded)
    }
}

@Composable
private fun Divider() {
    Box(Modifier.padding(horizontal = 8.dp, vertical = 5.dp).fillMaxWidth().height(1.dp).background(Color(0xFF2A2A2A)))
}

@Composable
private fun RailItem(tab: Tab, isSelected: Boolean, selectedRequester: FocusRequester, onSelect: (Tab) -> Unit, labels: Boolean, expanded: Boolean) {
    Surface(
        onClick = { onSelect(tab) },
        modifier = Modifier
            .fillMaxWidth()
            .height(31.dp)
            .then(if (isSelected) Modifier.focusRequester(selectedRequester) else Modifier),
        shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(10.dp)),
        colors = ClickableSurfaceDefaults.colors(
            containerColor = if (isSelected && !expanded) Chip else Color.Transparent,
            contentColor = if (isSelected || expanded) Color.White else SubText,
            focusedContainerColor = Color.White,
            focusedContentColor = Color.Black,
        ),
        scale = ClickableSurfaceDefaults.scale(focusedScale = 1.02f),
    ) {
        Row(Modifier.fillMaxHeight().padding(start = 11.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(tab.icon, contentDescription = tab.label, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(16.dp))
            if (labels) Text(tab.label, fontSize = 14.sp, maxLines = 1, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal)
        }
    }
}

/** Mera Youtube logo for the top-right corner of every screen, like the YouTube logo in YouTube TV. */
@Composable
fun BrandLogo(modifier: Modifier = Modifier, label: String? = null) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (label == "Shorts") {
            Icon(YtIcons.Shorts, null, tint = BrandRed, modifier = Modifier.size(30.dp))
            Spacer(Modifier.width(6.dp))
            Text("Shorts", color = BrandText, fontSize = 22.sp, fontWeight = FontWeight.Bold)
            return@Row
        }
        Image(painterResource(R.drawable.logo_mark), "Mera Youtube", modifier = Modifier.size(34.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            buildAnnotatedString {
                withStyle(SpanStyle(color = BrandText)) { append("Mera") }
                withStyle(SpanStyle(color = Color(0xFFFF541C))) { append(" Youtube") }
            },
            fontSize = 20.sp, fontWeight = FontWeight.Bold,
        )
    }
}
