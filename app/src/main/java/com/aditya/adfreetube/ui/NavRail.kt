package com.aditya.adfreetube.ui

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Image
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import com.aditya.adfreetube.R
import com.aditya.adfreetube.data.Profiles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.ClickableSurfaceDefaults
import androidx.tv.material3.Icon
import androidx.tv.material3.Surface
import androidx.tv.material3.Text

enum class Tab(val label: String, val icon: ImageVector) {
    Search("Search", Icons.Default.Search),
    Home("Home", Icons.Default.Home),
    Explore("Explore", YtIcons.Explore),
    Shorts("Shorts", YtIcons.Shorts),
    Subscriptions("Subscriptions", YtIcons.Subscriptions),
    Library("Library", YtIcons.Library),
    Settings("Settings", Icons.Default.Settings),
}

/**
 * YouTube TV style side menu: icons only, expands with labels when it has focus.
 * Focus entering the rail always lands on the selected tab.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun NavRail(
    selected: Tab,
    onSelect: (Tab) -> Unit,
    selectedRequester: FocusRequester,
    onRailFocus: (Boolean) -> Unit,
    onRight: () -> Unit,
    onProfile: () -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    val width by animateDpAsState(if (expanded) 230.dp else RailWidth, label = "rail")

    Row(Modifier.fillMaxHeight()) {
    Column(
        Modifier
            .fillMaxHeight()
            .width(width)
            .background(if (expanded) Color(0xFF0A0A0A) else Bg)
            .onFocusChanged {
                expanded = it.hasFocus
                onRailFocus(it.hasFocus)
            }
            .focusProperties { enter = { selectedRequester } }
            .onPreviewKeyEvent { e ->
                // Right always jumps back into the content (to the last focused item), like YouTube.
                if (e.type == KeyEventType.KeyDown && e.key == Key.DirectionRight) { onRight(); true } else false
            }
            .padding(vertical = 24.dp, horizontal = 12.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        // Mera Youtube logo: the mark, plus the name and tagline when the menu is open.
        Row(Modifier.padding(start = 6.dp, bottom = 18.dp).height(30.dp), verticalAlignment = Alignment.CenterVertically) {
            Image(
                painterResource(R.drawable.logo_mark),
                contentDescription = "Mera Youtube",
                modifier = Modifier.size(34.dp),
            )
            if (expanded) {
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        buildAnnotatedString {
                            withStyle(SpanStyle(color = BrandText)) { append("Mera") }
                            withStyle(SpanStyle(color = BrandRed)) { append(" Youtube") }
                        },
                        fontWeight = FontWeight.Bold,
                        fontSize = 17.sp,
                        maxLines = 1,
                    )
                    Text("JUST WATCH. NO ADS.", color = SubText, fontSize = 8.sp, letterSpacing = 1.5.sp, maxLines = 1)
                }
            }
        }
        Tab.entries.forEach { tab ->
            if (tab == Tab.Settings) {
                Spacer(Modifier.weight(1f))
                // Current profile; opens "Who's watching?"
                val p = Profiles.current
                Surface(
                    onClick = onProfile,
                    modifier = Modifier.fillMaxWidth().height(44.dp),
                    shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(22.dp)),
                    colors = ClickableSurfaceDefaults.colors(
                        containerColor = Color.Transparent, contentColor = SubText,
                        focusedContainerColor = Color.White, focusedContentColor = Color.Black,
                    ),
                    scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
                ) {
                    Row(Modifier.fillMaxHeight().padding(start = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                        ProfileAvatar(p, 28.dp)
                        if (expanded) {
                            Spacer(Modifier.width(13.dp))
                            Text(p.name, fontSize = 15.sp, maxLines = 1)
                        }
                    }
                }
            }
            val isSelected = tab == selected
            Surface(
                onClick = { onSelect(tab) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(44.dp)
                    .then(if (isSelected) Modifier.focusRequester(selectedRequester) else Modifier),
                shape = ClickableSurfaceDefaults.shape(RoundedCornerShape(22.dp)),
                colors = ClickableSurfaceDefaults.colors(
                    containerColor = if (isSelected && !expanded) Chip else Color.Transparent,
                    contentColor = if (isSelected) Color.White else SubText,
                    focusedContainerColor = Color.White,
                    focusedContentColor = Color.Black,
                ),
                scale = ClickableSurfaceDefaults.scale(focusedScale = 1f),
            ) {
                Row(
                    Modifier.fillMaxHeight().padding(start = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(tab.icon, contentDescription = tab.label, modifier = Modifier.size(22.dp))
                    if (expanded) {
                        Spacer(Modifier.width(16.dp))
                        Text(tab.label, fontSize = 15.sp, fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal)
                    }
                }
            }
        }
    }
    // Soft shadow that dims the content behind the open menu
    if (expanded) {
        Box(
            Modifier
                .fillMaxHeight()
                .width(160.dp)
                .background(Brush.horizontalGradient(listOf(Color(0xE60A0A0A), Color(0x000A0A0A))))
        )
    }
    }
}
