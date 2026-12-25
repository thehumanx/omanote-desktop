package com.iambishistha.omanote.ui.update

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.ui.components.ButtonVariant
import com.iambishistha.omanote.ui.components.ODialog
import com.iambishistha.omanote.ui.components.OButton
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.Omanote
import kotlinx.coroutines.flow.StateFlow

/**
 * The desktop app's updates (spec 2026-12-04-apps-only-website-and-desktop-releases §4), as the
 * shared screens see them. Only the desktop provides one ([LocalUpdates]); the phone updates
 * through Play and shows none of this.
 */
interface UpdatesHost {
    val state: StateFlow<UpdateState>
    /** Checks on launch and every few hours; off in Settings → About. */
    val autoCheck: StateFlow<Boolean>
    /** The running version, for Settings → About. */
    val version: String
    /** An AppImage with no app-menu entry yet. */
    val canAddMenuEntry: StateFlow<Boolean>
    fun setAutoCheck(on: Boolean)
    fun checkNow()
    /** Downloads, verifies and installs the available update (once sync is idle). */
    fun install()
    fun addMenuEntry()
}

val LocalUpdates = staticCompositionLocalOf<UpdatesHost?> { null }

/** The sidebar's line for an update: nothing until there is one; then it opens the notes and Install. */
@Composable
fun UpdateLine(full: Boolean) {
    val updates = LocalUpdates.current ?: return
    val state by updates.state.collectAsState()
    var open by remember { mutableStateOf(false) }
    val release = when (val s = state) {
        is UpdateState.Available -> s.release
        is UpdateState.Ready -> s.release
        else -> null
    }
    val label = when (val s = state) {
        is UpdateState.Downloading -> "Downloading update… ${(s.fraction * 100).toInt()}%"
        is UpdateState.Failed -> "Update didn't install"
        else -> release?.let { "Update ready, v${it.version}" }
    } ?: return
    val c = Omanote.colors
    Row(
        Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(10.dp)).clickable { open = true }
            .padding(horizontal = if (full) 12.dp else 0.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = if (full) Arrangement.Start else Arrangement.Center,
    ) {
        Icon(Phosphor.DownloadSimple, contentDescription = if (full) null else label, tint = c.ink, modifier = Modifier.size(18.dp))
        if (full) {
            Spacer(Modifier.width(12.dp))
            Text(label, color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1)
        }
    }
    // Downloading and failing don't say which release: the dialog keeps the last one, or its version and
    // notes would vanish as Install is pressed.
    val shown = remember { arrayOfNulls<Release>(1) }
    if (release != null) shown[0] = release
    if (open) UpdateDialog(updates, state, shown[0], onClose = { open = false })
}

@Composable
private fun UpdateDialog(updates: UpdatesHost, state: UpdateState, release: Release?, onClose: () -> Unit) {
    ODialog(onDismissRequest = onClose) {
        val c = Omanote.colors
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(c.surface).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(release?.let { "omanote ${it.version}" } ?: "Update", color = c.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            release?.notes?.takeIf { it.isNotBlank() }?.let { notes ->
                Column(Modifier.heightIn(max = 320.dp).verticalScroll(rememberScrollState())) { com.iambishistha.omanote.ui.guide.MarkdownView(notes) }
            }
            when (state) {
                is UpdateState.Downloading -> Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Downloading… ${(state.fraction * 100).toInt()}%", color = c.inkFaint, fontSize = 13.sp)
                    Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(c.surfaceMuted).semantics { progressBarRangeInfo = ProgressBarRangeInfo(state.fraction, 0f..1f) }) {
                        Box(Modifier.fillMaxWidth(state.fraction.coerceIn(0f, 1f)).height(4.dp).clip(CircleShape).background(c.ink))
                    }
                }
                is UpdateState.Failed -> Text(state.message, color = c.inkMuted, fontSize = 13.sp)
                else -> Text("omanote closes and opens again on the new version. What you've written is saved.", color = c.inkFaint, fontSize = 13.sp, lineHeight = 19.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OButton("Install and restart", { updates.install() }, enabled = state is UpdateState.Available || state is UpdateState.Ready || state is UpdateState.Failed)
                OButton("Later", onClose, variant = ButtonVariant.Ghost)
            }
        }
    }
}
