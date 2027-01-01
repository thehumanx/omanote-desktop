package com.iambishistha.omanote.ui.sync

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.data.sync.Recopy
import com.iambishistha.omanote.data.sync.SyncStatus
import com.iambishistha.omanote.ui.components.ButtonVariant
import com.iambishistha.omanote.ui.components.ConfirmDialog
import com.iambishistha.omanote.ui.components.DialogAction
import com.iambishistha.omanote.ui.components.OButton
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.Motion
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.scene.reducedMotion

/** A paired device as Settings shows it. [connected]: connected to it right now (same Wi-Fi, omanote open on both). */
data class PairedDevice(val id: String, val name: String, val lastSyncedAt: Long?, val connected: Boolean)

data class SyncSettingsState(val devices: List<PairedDevice>, val status: SyncStatus, val now: Long)

/** "Last synced 2 min ago", from when it was to now. */
fun formatLastSynced(at: Long, now: Long): String {
    val minutes = ((now - at).coerceAtLeast(0) / 60_000).toInt()
    val hours = minutes / 60
    val days = hours / 24
    val ago = when {
        minutes < 1 -> "just now"
        minutes < 60 -> "$minutes min ago"
        hours < 24 -> "$hours h ago"
        days == 1 -> "yesterday"
        else -> "$days days ago"
    }
    return "Last synced $ago"
}

/** A paired device's state in a line, as Settings and the profile menu show it. Why it isn't connected can't be told from here: another network, or omanote closed there. */
fun deviceStatus(d: PairedDevice, now: Long): String {
    val last = d.lastSyncedAt?.let { formatLastSynced(it, now) }
    return listOfNotNull(if (d.connected) "Connected" else "Not connected", last).joinToString(" · ")
}

/** When sync couldn't start (the phone's key store or network service failed). */
val UNAVAILABLE_MESSAGE = com.iambishistha.omanote.platform.forDevice("Sync couldn't start on this phone. Close omanote and open it again; if it keeps happening, restart the phone.", "Sync couldn't start on this computer. Close omanote and open it again; if it keeps happening, check the Wi-Fi is on and your firewall lets omanote in.")

/** The clock message (spec §3): sync stops until the times agree. */
const val CLOCK_SKEW_MESSAGE = "This device's clock is off by more than 10 minutes. Fix the time on one device to sync."

/**
 * Settings → Sync (spec §10): each paired device with how recently it synced (or that it isn't
 * connected) and Unpair, a problem when there is one, and Pair a device. Rows sit in a Settings card.
 */
@Composable
fun SyncSection(state: SyncSettingsState, onPair: () -> Unit, onUnpair: (String) -> Unit, onChoose: (String, Recopy) -> Unit) {
    val c = Omanote.colors
    var unpairing by remember { mutableStateOf<PairedDevice?>(null) }
    val line = c.line
    val rule = Modifier.drawBehind { drawRect(line, size = androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx())) }
    for ((i, d) in state.devices.withIndex()) {
        Row(
            (if (i > 0) rule else Modifier).fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 12.dp, bottom = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Phosphor.Monitor, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(18.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(d.name, color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                Text(deviceStatus(d, state.now), color = c.inkFaint, fontSize = 13.sp, lineHeight = 18.sp)
            }
            Text(
                "Unpair",
                Modifier.clip(RoundedCornerShape(8.dp)).clickable { unpairing = d }.padding(horizontal = 10.dp, vertical = 8.dp),
                color = c.inkMuted, fontSize = 13.sp,
            )
        }
    }
    val choosing = (state.status as? SyncStatus.NeedsChoice)?.let { s -> state.devices.firstOrNull { it.id == s.peerId } }
    if (choosing != null) {
        Column(rule.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("${com.iambishistha.omanote.platform.forDevice("This phone", "This computer")} and ${choosing.name} haven't synced in over 6 months. Keep which one's copy? What's only on the other comes over after.", color = c.ink, fontSize = 14.sp, lineHeight = 20.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OButton(com.iambishistha.omanote.platform.forDevice("Keep this phone's", "Keep this computer's"), { onChoose(choosing.id, Recopy.KEEP_THIS) }, variant = ButtonVariant.Soft)
                OButton("Keep ${choosing.name}'s", { onChoose(choosing.id, Recopy.KEEP_PEER) }, variant = ButtonVariant.Soft)
            }
        }
    }
    if (state.status is SyncStatus.Unavailable) {
        Text(UNAVAILABLE_MESSAGE, rule.fillMaxWidth().padding(16.dp), color = c.dangerInk, fontSize = 14.sp, lineHeight = 20.sp)
    }
    if (state.status == SyncStatus.ClockSkew) {
        Text(CLOCK_SKEW_MESSAGE, rule.fillMaxWidth().padding(16.dp), color = c.dangerInk, fontSize = 14.sp, lineHeight = 20.sp)
    }
    Column((if (state.devices.isEmpty()) Modifier else rule).fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (state.devices.isEmpty()) {
            Text("${com.iambishistha.omanote.platform.forDevice("Pair your computer or another phone", "Pair your phone or another computer")} once; then, whenever both have omanote open on the same Wi-Fi, what you write on one shows up on the other.", color = c.inkFaint, fontSize = 13.sp, lineHeight = 18.sp)
        }
        OButton("Pair a device", onPair, variant = ButtonVariant.Soft, icon = Phosphor.Plus)
    }
    unpairing?.let { d ->
        ConfirmDialog(
            title = "Unpair ${d.name}?",
            message = com.iambishistha.omanote.platform.forDevice("It stops syncing with this phone. What's already on each stays.", "It stops syncing with this computer. What's already on each stays."),
            actions = listOf(
                DialogAction("Cancel", ButtonVariant.Ghost) { unpairing = null },
                DialogAction("Unpair", ButtonVariant.Danger) { unpairing = null; onUnpair(d.id) },
            ),
            onDismiss = { unpairing = null },
        )
    }
}

/**
 * On the avatar's corner, once a device is paired: a dot, green while a paired device is connected
 * (same Wi-Fi, omanote open on both) and grey when none is. While a sync runs a turning mark takes
 * its place, then a tick ("Synced" to a screen reader) for a moment. Nothing when no device is paired.
 *
 * [ring] is the colour behind the avatar, cut around the dot so it reads apart from the photo;
 * [dotOffset] and [badgeOffset] move each from the caller's bottom-end corner (positive: outward).
 */
@Composable
fun SyncMark(
    status: SyncStatus,
    hasPeers: Boolean,
    connected: Boolean = false,
    ring: androidx.compose.ui.graphics.Color = Omanote.colors.canvas,
    dotSize: androidx.compose.ui.unit.Dp = 10.dp,
    dotOffset: androidx.compose.ui.unit.Dp = 0.dp,
    badgeSize: androidx.compose.ui.unit.Dp = 20.dp,
    badgeOffset: androidx.compose.ui.unit.Dp = 0.dp,
) {
    if (!hasPeers) return
    val c = Omanote.colors
    var showSynced by remember { mutableStateOf(false) }
    LaunchedEffect(status) {
        if (status is SyncStatus.Synced) { showSynced = true; kotlinx.coroutines.delay(2_000); showSynced = false }
    }
    val syncing = status == SyncStatus.Syncing
    val badge = androidx.compose.foundation.shape.CircleShape
    if (!syncing && !showSynced) {
        val fill by androidx.compose.animation.animateColorAsState(if (connected) c.successSolid else c.inkFaint, tween(Motion.SLOW, easing = Motion.EaseOut), label = "sync-dot")
        androidx.compose.foundation.layout.Box(
            Modifier.offset(dotOffset, dotOffset).size(dotSize + 4.dp).clip(badge).background(ring).padding(2.dp).clip(badge).background(fill).testTag("sync-dot")
                .semantics { contentDescription = if (connected) "Connected to a paired device" else "No paired device connected" },
        )
        return
    }
    androidx.compose.foundation.layout.Box(
        Modifier.offset(badgeOffset, badgeOffset).size(badgeSize).clip(badge).background(c.surfaceRaised).border(1.dp, c.line, badge).testTag("sync-mark")
            .semantics { contentDescription = if (syncing) "Syncing" else "Synced" },
        contentAlignment = Alignment.Center,
    ) {
        if (syncing) {
            val turn = if (reducedMotion()) 0f else rememberInfiniteTransition(label = "sync").animateFloat(0f, -360f, infiniteRepeatable(tween(1_200, easing = LinearEasing), RepeatMode.Restart), label = "turn").value
            Icon(Phosphor.ArrowCounterClockwise, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(badgeSize * 0.6f).rotate(turn))
        } else {
            Icon(Phosphor.Check, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(badgeSize * 0.6f))
        }
    }
}

/** What the avatar's sync mark means, for its hover tip: the dot alone doesn't say. */
fun syncMarkTip(status: SyncStatus, connected: Boolean): String = when {
    status == SyncStatus.Syncing -> "Syncing with your paired device."
    connected -> "Connected to your paired device. What you write shows up there within seconds."
    else -> "Your paired device isn't connected. Open omanote on both, on the same Wi-Fi, to sync."
}

/** Sync's state for the avatar's mark: provided by the activity, empty in tests and the walkthrough. [connected]: a paired device is connected now. */
data class SyncMarkState(val status: SyncStatus = SyncStatus.Idle, val hasPeers: Boolean = false, val connected: Boolean = false, val devices: List<PairedDevice> = emptyList())

val LocalSyncMark = androidx.compose.runtime.compositionLocalOf { SyncMarkState() }

/** Settings → Sync, on the computer: the folder received files go to, and changing it. [usual] is the one omanote starts with. */
@Composable
fun ReceivedFilesRow(folder: java.io.File, usual: java.io.File, onChange: (java.io.File?) -> Unit) {
    val c = Omanote.colors
    val line = c.line
    val pick = com.iambishistha.omanote.platform.rememberFolderPicker("Received files") { onChange(it) }
    val home = remember { System.getProperty("user.home").orEmpty() }
    Column(
        Modifier.drawBehind { drawRect(line, size = androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx())) }.fillMaxWidth().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text("Received files", color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
            Text("Files sent to this computer are saved in ${if (home.isNotEmpty() && folder.path.startsWith(home + java.io.File.separator)) "~" + folder.path.removePrefix(home) else folder.path}", color = c.inkFaint, fontSize = 13.sp, lineHeight = 18.sp)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OButton("Change folder", pick, variant = ButtonVariant.Soft)
            if (folder != usual) OButton("Use the omanote folder", { onChange(null) }, variant = ButtonVariant.Ghost)
        }
    }
}
