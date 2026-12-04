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
import com.iambishistha.omanote.ui.icons.Lucide
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.scene.reducedMotion

/** A paired device as Settings shows it. [connected]: syncing with it right now (it's on this Wi-Fi). */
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

/** When sync couldn't start (the phone's key store or network service failed). */
val UNAVAILABLE_MESSAGE = com.iambishistha.omanote.platform.forDevice("Sync couldn't start on this phone. Close omanote and open it again; if it keeps happening, restart the phone.", "Sync couldn't start on this computer. Close omanote and open it again; if it keeps happening, check the Wi-Fi is on and your firewall lets omanote in.")

/** The clock message (spec §3): sync stops until the times agree. */
const val CLOCK_SKEW_MESSAGE = "This device's clock is off by more than 10 minutes. Fix the time on one device to sync."

/**
 * Settings → Sync (spec §10): each paired device with how recently it synced (or that it isn't on
 * this Wi-Fi) and Unpair, a problem when there is one, and Pair a device. Rows sit in a Settings card.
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
            Icon(Lucide.Monitor, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(18.dp))
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(d.name, color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                val last = d.lastSyncedAt?.let { formatLastSynced(it, state.now) }
                val line2 = when {
                    d.connected -> last ?: "Syncing…"
                    last != null -> "Not on this Wi-Fi · $last"
                    else -> "Not on this Wi-Fi"
                }
                Text(line2, color = c.inkFaint, fontSize = 13.sp, lineHeight = 18.sp)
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
        OButton("Pair a device", onPair, variant = ButtonVariant.Soft, icon = Lucide.Plus)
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
 * On the avatar's corner: a turning mark while a sync runs, then a tick ("Synced" to a screen
 * reader) for a moment; nothing when no device is paired or nothing is happening.
 */
@Composable
fun SyncMark(status: SyncStatus, hasPeers: Boolean) {
    if (!hasPeers) return
    val c = Omanote.colors
    var showSynced by remember { mutableStateOf(false) }
    LaunchedEffect(status) {
        if (status is SyncStatus.Synced) { showSynced = true; kotlinx.coroutines.delay(2_000); showSynced = false }
    }
    val syncing = status == SyncStatus.Syncing
    if (!syncing && !showSynced) return
    val badge = androidx.compose.foundation.shape.CircleShape
    androidx.compose.foundation.layout.Box(
        Modifier.size(20.dp).clip(badge).background(c.surfaceRaised).border(1.dp, c.line, badge).testTag("sync-mark")
            .semantics { contentDescription = if (syncing) "Syncing" else "Synced" },
        contentAlignment = Alignment.Center,
    ) {
        if (syncing) {
            val turn = if (reducedMotion()) 0f else rememberInfiniteTransition(label = "sync").animateFloat(0f, -360f, infiniteRepeatable(tween(1_200, easing = LinearEasing), RepeatMode.Restart), label = "turn").value
            Icon(Lucide.RotateCcw, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(12.dp).rotate(turn))
        } else {
            Icon(Lucide.Check, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(12.dp))
        }
    }
}

/** Sync's state for the avatar's mark: provided by the activity, empty in tests and the walkthrough. */
data class SyncMarkState(val status: SyncStatus = SyncStatus.Idle, val hasPeers: Boolean = false)

val LocalSyncMark = androidx.compose.runtime.compositionLocalOf { SyncMarkState() }
