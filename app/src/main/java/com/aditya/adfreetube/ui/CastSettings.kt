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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import com.aditya.adfreetube.remote.Lounge
import kotlinx.coroutines.delay

/** "Cast from your phone": the 12-digit Link with TV code and connection status. */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun CastSettings() {
    var on by remember { mutableStateOf(Lounge.enabled) }
    var delayed by remember { mutableStateOf(false) }
    LaunchedEffect(on, Lounge.pairingCode) {
        delayed = false
        if (on && Lounge.pairingCode == null) { delay(15000); delayed = true }
    }
    // Codes expire after ~5 minutes; refresh while this section is on screen.
    LaunchedEffect(on) {
        while (on) {
            Lounge.refreshPairingCode()
            delay(4 * 60_000L)
        }
    }
    Row(
        Modifier.padding(start = ContentStart, end = 32.dp).background(Chip, RoundedCornerShape(14.dp)).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(YtIcons.Cast, null, tint = BrandRed, modifier = Modifier.size(40.dp))
        Spacer(Modifier.width(16.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Cast from the YouTube app on your phone", color = BrandText, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            if (on) {
                Text("Link once: on your phone open YouTube → Settings → Watch on TV → Enter TV code, and type:", color = SubText, fontSize = 13.sp)
                val code = Lounge.pairingCode
                val valid = code?.filter(Char::isDigit)?.length == 12
                Text(code ?: if (delayed) "Pairing unavailable. Try New code." else "Getting code…", color = BrandRed,
                    fontSize = if (valid) 26.sp else 15.sp, fontWeight = FontWeight.Bold, letterSpacing = if (valid) 2.sp else 0.sp)
                Text(
                    "After that, tap the Cast button in YouTube and choose \"Mera Youtube\".",
                    color = SubText, fontSize = 12.sp,
                )
                Text(
                    "Status: " + (Lounge.connectedPhone?.let { "Connected to $it ✓" } ?: Lounge.status),
                    color = if (Lounge.connectedPhone != null) Color(0xFF6FCF97) else Color(0x99FFFFFF), fontSize = 12.sp,
                )
            } else {
                Text("Casting is turned off.", color = SubText, fontSize = 13.sp)
            }
            Row(Modifier.focusRestorer().padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Pill("On", on, { on = true; Lounge.enabled = true })
                Pill("Off", !on, { on = false; Lounge.enabled = false })
                if (on) Pill("New code", false, { Lounge.refreshPairingCode() })
            }
        }
    }
}
