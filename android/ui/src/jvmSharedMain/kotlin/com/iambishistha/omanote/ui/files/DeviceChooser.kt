package com.iambishistha.omanote.ui.files

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.platform.fileDropTarget
import com.iambishistha.omanote.system.sync.SyncHost
import com.iambishistha.omanote.ui.components.ButtonVariant
import com.iambishistha.omanote.ui.components.ConfirmDialog
import com.iambishistha.omanote.ui.components.DialogAction
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.SurfaceRadius

/** What sending files asks, over any screen: which device, or pairing one first. */
@Composable
fun SendFilesQuestion(send: SendFiles, sync: SyncHost) {
    when (val asking = send.asking.collectAsState().value) {
        null -> {}
        Asking.Pair -> com.iambishistha.omanote.ui.sync.PairSheet(sync, onClose = send::dismiss)
        is Asking.Which -> DeviceChooser(asking, send::choose, send::dismiss)
    }
}

@Composable
fun DeviceChooser(asking: Asking.Which, onChoose: (String) -> Unit, onDismiss: () -> Unit) {
    ConfirmDialog(
        title = if (asking.count == 1) "Send 1 file to" else "Send ${asking.count} files to",
        message = "",
        actions = listOf(DialogAction("Cancel", ButtonVariant.Ghost, onClick = onDismiss)),
        onDismiss = onDismiss,
    ) {
        val c = Omanote.colors
        Column(Modifier.fillMaxWidth()) {
            for (d in asking.devices) Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(SurfaceRadius)).clickable(role = Role.Button) { onChoose(d.id) }.heightIn(min = 56.dp).padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Icon(Phosphor.Monitor, null, Modifier.size(20.dp), tint = c.inkFaint)
                Column {
                    Text(d.name, color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text(if (d.connected) "Connected" else "Sends when it connects", color = c.inkFaint, fontSize = 13.sp, lineHeight = 18.sp)
                }
            }
        }
    }
}

/** Takes files dragged in from the computer's file manager, saying where they'd go while they're over it. */
@Composable
fun FileDropLayer(onDrop: (List<String>) -> Unit) {
    var over by remember { mutableStateOf<Int?>(null) }
    Box(Modifier.fillMaxSize().fileDropTarget(onHover = { over = it }, onDrop = { over = null; onDrop(it) })) { over?.let { DropHint(it) } }
}

/** [count] is 0 where the system doesn't say until they're dropped. */
@Composable
fun DropHint(count: Int) {
    val c = Omanote.colors
    Box(
        Modifier.fillMaxSize().padding(12.dp).clip(RoundedCornerShape(SurfaceRadius)).background(c.canvas.copy(alpha = 0.9f)).testTag("drop-hint").drawBehind {
            drawRoundRect(c.inkFaint, cornerRadius = CornerRadius(SurfaceRadius.toPx()), style = Stroke(1.5.dp.toPx() * 2, pathEffect = PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(), 5.dp.toPx()))))
        },
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Phosphor.UploadSimple, null, Modifier.size(28.dp), tint = c.ink)
            Text("Drop to send to $otherDevice", color = c.ink, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)
            if (count > 0) Text(if (count == 1) "1 file" else "$count files", color = c.inkFaint, fontSize = 13.sp)
        }
    }
}
