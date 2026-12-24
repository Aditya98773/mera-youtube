package com.aditya.adfreetube.ui

import android.graphics.Bitmap
import androidx.compose.foundation.Image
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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.aditya.adfreetube.remote.PhoneServer
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter

fun qrBitmap(text: String, px: Int = 360): ImageBitmap {
    val m = QRCodeWriter().encode(text, BarcodeFormat.QR_CODE, px, px, mapOf(EncodeHintType.MARGIN to 1))
    val pixels = IntArray(px * px) { i -> if (m[i % px, i / px]) 0xFF000000.toInt() else 0xFFFFFFFF.toInt() }
    return Bitmap.createBitmap(pixels, px, px, Bitmap.Config.RGB_565).asImageBitmap()
}

/** QR code + address of the phone page (send videos, import subscriptions). */
@Composable
fun PhonePageCard(title: String = "Use your phone", qrSize: Dp = 150.dp) {
    val address = remember { PhoneServer.address() }
    Row(
        Modifier.padding(start = ContentStart, end = 32.dp).background(Chip, RoundedCornerShape(14.dp)).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (address == null) {
            Text("Connect the TV to Wi-Fi to use your phone with Sharma’s Tube.", color = SubText, fontSize = 13.sp)
            return@Row
        }
        val qr = remember(address) { qrBitmap(address) }
        Image(qr, "QR code", modifier = Modifier.size(qrSize).background(BrandText, RoundedCornerShape(8.dp)).padding(6.dp))
        Spacer(Modifier.width(18.dp))
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, color = BrandText, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Text("Scan with your phone's camera, or open:", color = SubText, fontSize = 13.sp)
            Text(address, color = BrandRed, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            Text("• Search by typing or speaking on your phone\n• Send a YouTube link to play here\n• Import your YouTube subscriptions (Google Takeout)", color = SubText, fontSize = 12.sp, lineHeight = 18.sp)
            Text("Phone and TV must be on the same Wi-Fi, and Sharma’s Tube must be open.", color = androidx.compose.ui.graphics.Color(0x88FFFFFF), fontSize = 11.sp)
        }
    }
}
