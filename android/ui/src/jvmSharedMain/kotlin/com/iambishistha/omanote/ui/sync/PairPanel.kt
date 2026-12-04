package com.iambishistha.omanote.ui.sync

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel
import com.iambishistha.omanote.ui.components.ButtonVariant
import com.iambishistha.omanote.ui.components.OButton
import com.iambishistha.omanote.ui.theme.Omanote

/**
 * Pair a device (spec §7): this device's pairing code as a QR code to scan from the other one,
 * and, where there's a camera ([onScan] isn't null), a button to scan the other device's code
 * instead. [status]: "Paired with Laptop", or why it didn't work.
 */
@Composable
fun PairPanel(qrText: String?, status: String?, onScan: (() -> Unit)?) {
    val c = Omanote.colors
    Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (qrText != null) {
            val modules = remember(qrText) {
                QRCodeWriter().encode(qrText, BarcodeFormat.QR_CODE, 0, 0, mapOf(EncodeHintType.ERROR_CORRECTION to ErrorCorrectionLevel.M, EncodeHintType.MARGIN to 0))
            }
            // Dark modules on white whatever the theme: scanners read that best.
            Box(Modifier.clip(RoundedCornerShape(16.dp)).background(Color.White).padding(12.dp)) {
                Canvas(Modifier.size(220.dp).semantics { contentDescription = "Pairing code" }) {
                    val cell = size.width / modules.width
                    for (y in 0 until modules.height) for (x in 0 until modules.width) {
                        if (modules[x, y]) drawRect(Color.Black, Offset(x * cell, y * cell), Size(cell + 0.5f, cell + 0.5f))
                    }
                }
            }
            Text("Scan this from the other device.", color = c.inkMuted, fontSize = 14.sp, textAlign = TextAlign.Center)
        }
        status?.let { Text(it, color = c.ink, fontSize = 15.sp, textAlign = TextAlign.Center) }
        if (onScan != null) OButton("Scan a code", onScan, variant = ButtonVariant.Soft)
    }
}

/** Opens the camera to scan a pairing code; [onResult] gets its text, or null when cancelled. Null where there's no camera (desktop). */
@Composable
expect fun rememberPairScanner(onResult: (String?) -> Unit): (() -> Unit)?
