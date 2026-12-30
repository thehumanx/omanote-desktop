package com.iambishistha.omanote.ui.share

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.data.share.ShareStatus
import com.iambishistha.omanote.data.share.ShareTrouble
import com.iambishistha.omanote.platform.isDesktop
import com.iambishistha.omanote.platform.rememberSendText
import com.iambishistha.omanote.ui.components.ButtonVariant
import com.iambishistha.omanote.ui.components.ConfirmDialog
import com.iambishistha.omanote.ui.components.DrawerItem
import com.iambishistha.omanote.ui.components.LocalClock
import com.iambishistha.omanote.ui.components.MenuDrawer
import com.iambishistha.omanote.ui.components.OButton
import com.iambishistha.omanote.ui.components.SegmentItem
import com.iambishistha.omanote.ui.components.SegmentedPill
import com.iambishistha.omanote.ui.components.Sheet
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.Radius
import kotlinx.coroutines.delay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private const val WHO_CAN_READ = "Anyone with the link can read it. The title and icon are public; omanote can't read the rest."

/** The panel of the page [ShareModel.open] names, over whatever is on screen. */
@Composable
fun SharePanelHost(model: ShareModel) {
    val pageId = model.open.collectAsState().value ?: return
    androidx.compose.runtime.key(pageId) { SharePanel(model, pageId) }
}

/** Makes a page's link, copies it, sets how it looks and when it ends, and stops it (spec 2026-12-30-share-a-page-design). */
@Composable
private fun SharePanel(model: ShareModel, pageId: String) {
    val status = model.shares.collectAsState().value[pageId]
    val making = pageId in model.making.collectAsState().value
    val problem = model.problems.collectAsState().value[pageId]
    // Stopped while this panel is open: it says so, rather than only going back to how it started.
    var wasShared by remember { mutableStateOf(false) }
    LaunchedEffect(status != null) { if (status != null) wasShared = true }

    val (title, message) = when {
        status == null && problem != null -> "Share this page" to createProblem(problem)
        status == null && wasShared -> "Sharing has stopped" to "The link doesn't open any more. Sharing the page again makes a new one."
        status == null -> "Share this page" to WHO_CAN_READ
        status.stopping && status.trouble == null -> "Stopping…" to "Closing the link."
        status.stopping && status.trouble is ShareTrouble.Offline -> "Stopping when you're online" to "People can still open the link until omanote is open here with a connection. It will stop it then."
        status.stopping -> "Not stopped yet" to "People can still open the link. omanote couldn't stop it just now and keeps trying."
        else -> "This page is shared" to ""
    }
    Frame(title, message, model::close) {
        when {
            status == null -> OButton(if (making) "Creating link…" else if (problem != null) "Try again" else "Create link", { model.create(pageId) }, Modifier.fillMaxWidth(), enabled = !making, large = true)
            status.stopping -> if (status.trouble != null) OButton("Keep sharing", { model.keep(pageId) }, Modifier.fillMaxWidth(), large = true)
            else -> Shared(model, pageId, status)
        }
    }
}

/** A dialog on a computer, a sheet on the phone. */
@Composable
private fun Frame(title: String, message: String, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    if (isDesktop) return ConfirmDialog(title, message, emptyList(), onDismiss, content)
    Sheet(title, onDismiss, onSave = null, handle = true) {
        val c = Omanote.colors
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 20.dp)) {
            Text(title, color = c.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            if (message.isNotEmpty()) Text(message, Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = c.inkMuted, fontSize = 14.sp, lineHeight = 21.sp)
            Box(Modifier.padding(top = 16.dp)) { content() }
        }
    }
}

@Composable
private fun Shared(model: ShareModel, pageId: String, status: ShareStatus) {
    val c = Omanote.colors
    val clipboard = LocalClipboardManager.current
    val clock = LocalClock.current
    val send = rememberSendText()
    var copied by remember { mutableStateOf(false) }
    val copy = { clipboard.setText(AnnotatedString(status.share.link)); copied = true }
    LaunchedEffect(copied) { if (copied) { delay(COPIED_MS); copied = false } }
    // A new link is on the clipboard at once: it's what it was made for.
    val made = model.made.collectAsState().value
    LaunchedEffect(made) { if (made == pageId) { copy(); model.made.value = null } }
    // "Just now" moves on while you look at it.
    var now by remember { mutableStateOf(clock.now()) }
    LaunchedEffect(status.sentAt) { while (true) { now = clock.now(); delay(20_000) } }
    var picking by remember { mutableStateOf(false) }

    @Composable fun CopyButton(modifier: Modifier) =
        OButton(if (copied) "Copied" else "Copy link", copy, modifier, icon = if (copied) Phosphor.Check else Phosphor.Copy)

    // Round like the button inside it; on the phone the buttons are underneath.
    val shape = if (send == null) CircleShape else RoundedCornerShape(Radius.appField)
    Column {
        Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(shape).border(1.dp, c.line, shape).padding(start = if (send == null) 16.dp else 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(status.share.link.removePrefix("https://"), Modifier.weight(1f), color = c.ink, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (send == null) CopyButton(Modifier.width(132.dp))
        }
        if (send != null) Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            CopyButton(Modifier.weight(1f))
            OButton("Send", { send(status.share.link) }, Modifier.weight(1f), variant = ButtonVariant.Soft)
        }
        Text(statusLine(status, now), Modifier.padding(top = 8.dp, bottom = 16.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = c.inkFaint, fontSize = 12.sp, lineHeight = 18.sp)
        Setting("Links on the page") {
            SegmentedPill(LINK_STYLE_NAMES, status.share.linkStyle, { model.setLinkStyle(status, it) }, "Links on the page")
        }
        Box {
            Setting("Link ends", Modifier.clickable(role = Role.Button) { picking = true }) {
                Text(endsLabel(status.share.endsAt, clock.zone), color = c.inkMuted, fontSize = 14.sp)
                Icon(Phosphor.CaretDown, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(14.dp))
            }
            if (picking) MenuDrawer("Link ends", ENDS.map { (label, days) -> DrawerItem(label, selected = days == null && status.share.endsAt == null) { model.setEnds(status, days) } }, onDismiss = { picking = false })
        }
        Setting("Stop sharing", Modifier.clickable(role = Role.Button) { model.stop(pageId) }, danger = true) {}
    }
}

/** A line of the panel under a hairline: what it is, and its control at the end. */
@Composable
private fun Setting(label: String, modifier: Modifier = Modifier, danger: Boolean = false, control: @Composable () -> Unit) {
    val c = Omanote.colors
    Column(Modifier.fillMaxWidth()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
        Row(modifier.fillMaxWidth().heightIn(min = 52.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(label, Modifier.weight(1f), color = if (danger) c.dangerInk else c.ink, fontSize = 14.sp)
            control()
        }
    }
}

private const val COPIED_MS = 1_600L
private val LINK_STYLE_NAMES = listOf(SegmentItem("link", "Link"), SegmentItem("compact", "Compact"), SegmentItem("card", "Card"))
private val ENDS = listOf("Never" to null, "In 1 day" to 1, "In 7 days" to 7, "In 30 days" to 30)
private val END_DATE = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

internal fun endsLabel(at: Long?, zone: ZoneId): String = if (at == null) "Never" else "On " + END_DATE.format(Instant.ofEpochMilli(at).atZone(zone))

/** What the link shows now, and what happens to later edits. */
internal fun statusLine(status: ShareStatus, now: Long): String = when (val t = status.trouble) {
    is ShareTrouble.Offline -> "Will update when you're online"
    is ShareTrouble.PictureTooBig, is ShareTrouble.PageTooBig -> "${tooBig(t)} Until then the link shows the page as it was."
    null -> (status.sentAt?.let { "Updated ${ago(it, now)}. " } ?: "") + "Later edits reach the link by themselves."
    else -> "Couldn't update the link just now. omanote will try again by itself."
}

internal fun createProblem(trouble: ShareTrouble): String = when (trouble) {
    is ShareTrouble.Offline -> "omanote couldn't connect. Check your internet connection and try again."
    is ShareTrouble.PictureTooBig, is ShareTrouble.PageTooBig -> "${tooBig(trouble)} Then try again."
    is ShareTrouble.Busy -> "The share server is busy. Wait a minute and try again."
    is ShareTrouble.Closed -> "New links are switched off for now. Try again later."
    else -> "The link couldn't be made. Try again."
}

private fun tooBig(trouble: ShareTrouble): String =
    if (trouble is ShareTrouble.PictureTooBig) "${trouble.under?.let { "The picture under “$it”" } ?: "The picture at the top"} is ${megabytes(trouble.bytes)}, and a shared page takes pictures up to 10 MB. Make it smaller or take it out."
    else "This page and its pictures are over 20 MB together, more than a shared page can hold. Make some pictures smaller or take some out."

/** Rounded up: a picture just over the limit never reads as being at it. */
private fun megabytes(bytes: Long) = "${(bytes + 1024 * 1024 - 1) / (1024 * 1024)} MB"

private fun ago(at: Long, now: Long): String {
    val minutes = (now - at).coerceAtLeast(0) / 60_000
    val hours = minutes / 60
    val days = hours / 24
    return when {
        minutes < 1 -> "just now"
        hours < 1 -> "$minutes min ago"
        days < 1 -> if (hours == 1L) "1 hour ago" else "$hours hours ago"
        else -> if (days == 1L) "yesterday" else "$days days ago"
    }
}
