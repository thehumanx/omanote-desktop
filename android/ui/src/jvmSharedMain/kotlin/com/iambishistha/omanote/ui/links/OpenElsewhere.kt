package com.iambishistha.omanote.ui.links

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.platform.isDesktop
import com.iambishistha.omanote.system.sync.SyncHost
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.shell.ToastQueue
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.SurfaceRadius
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** A paired device an open link could go to. */
data class LinkDevice(val id: String, val name: String, val state: State) {
    enum class State { READY, AWAY, OLD_APP }
}

/** Sends the link open here to a paired device, to open there (spec 2026-12-25-open-on-other-device). */
class OpenElsewhere(private val sync: SyncHost) {
    val devices: Flow<List<LinkDevice>> = combine(sync.peers, sync.connected, sync.takesLinks) { peers, connected, takes ->
        peers.map { LinkDevice(it.deviceId, it.name, if (it.deviceId in takes) LinkDevice.State.READY else if (it.deviceId in connected) LinkDevice.State.OLD_APP else LinkDevice.State.AWAY) }
    }

    /** Whether it went, and what to say. */
    suspend fun open(url: String, device: LinkDevice): Pair<Boolean, String> = when {
        device.state == LinkDevice.State.OLD_APP -> false to "Update omanote there first"
        device.state == LinkDevice.State.READY && sync.openLink(device.id, url) -> true to "Sent to ${device.name}"
        else -> false to "omanote isn't open there"
    }
}

/** The button's name: the one paired device's, or a choice of them. */
fun openElsewhereLabel(devices: List<LinkDevice>): String = "Open on " + (devices.singleOrNull()?.name ?: "another device")

/** The kind of device on the other end: a phone from the computer, a computer from the phone. */
val openElsewhereIcon: ImageVector get() = if (isDesktop) Phosphor.DeviceMobile else Phosphor.Monitor

/** The paired devices to choose from. */
@Composable
fun LinkDeviceRows(devices: List<LinkDevice>, onChoose: (LinkDevice) -> Unit) {
    val c = Omanote.colors
    Column(Modifier.fillMaxWidth()) {
        for (d in devices) Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(SurfaceRadius)).clickable(role = Role.Button) { onChoose(d) }.heightIn(min = 56.dp).padding(horizontal = 8.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(openElsewhereIcon, null, Modifier.size(20.dp), tint = c.inkFaint)
            Column {
                Text(d.name, color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    when (d.state) { LinkDevice.State.READY -> "Connected"; LinkDevice.State.AWAY -> "omanote isn't open there"; LinkDevice.State.OLD_APP -> "Needs a newer omanote" },
                    color = c.inkFaint, fontSize = 13.sp, lineHeight = 18.sp,
                )
            }
        }
    }
}

/** Opens each page a paired device sends, the way a tapped link opens here, and says where it came from. */
suspend fun openLinksIn(sync: SyncHost, toasts: ToastQueue, open: (String) -> Unit) = sync.linksIn.collect {
    toasts.show("Opened from", it.from)
    open(it.url)
}
