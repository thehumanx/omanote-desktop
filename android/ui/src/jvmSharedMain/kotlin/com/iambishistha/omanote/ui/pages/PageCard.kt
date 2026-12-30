package com.iambishistha.omanote.ui.pages

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.domain.Page
import com.iambishistha.omanote.domain.pageCardMeta
import com.iambishistha.omanote.ui.components.LocalClock
import com.iambishistha.omanote.ui.components.folderColorStyle
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.Radius
import com.iambishistha.omanote.ui.components.GestureRow
import com.iambishistha.omanote.ui.components.RowMenuEntry

/**
 * A page in the day's feed as a card (the owner prefers cards for pages): its icon, title and
 * "edited · words · todos · links · images". Tap opens it; long-press for its actions.
 */
@Composable
fun PageCard(page: Page, onOpen: () -> Unit, onToggleHidden: (() -> Unit)?, onTogglePin: (() -> Unit)?, onDelete: (() -> Unit)?, tag: String) {
    val c = Omanote.colors
    val style = folderColorStyle(c, page.color)
    GestureRow(onDelete = onDelete, menu = pageMenu(page, onToggleHidden, onTogglePin, onDelete, shareAction(page)), modifier = Modifier.fillMaxWidth().testTag(tag), onClick = onOpen) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(com.iambishistha.omanote.ui.theme.SurfaceRadius))
                .background(c.surface)
                .border(1.dp, c.line, RoundedCornerShape(com.iambishistha.omanote.ui.theme.SurfaceRadius))
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            // Inside the card's corner and 12dp padding: a smaller corner, so the two don't meet as a seam.
            Box(Modifier.size(36.dp).clip(RoundedCornerShape(Radius.appField)).background(style?.surface ?: c.surfaceMuted), contentAlignment = Alignment.Center) {
                com.iambishistha.omanote.ui.components.IconValue(page.icon, Phosphor.FileText, 16.dp, style?.ink ?: c.inkFaint)
            }
            Text(page.title?.trim()?.takeIf { it.isNotEmpty() } ?: "Untitled page", color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text((if (com.iambishistha.omanote.ui.share.isShared(page.id)) "Shared · " else "") + pageCardMeta(page, LocalClock.current.now(), LocalClock.current.zone), color = c.inkFaint, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Opens the page's share panel; null where pages can't be shared. */
@Composable
private fun shareAction(page: Page): (() -> Unit)? = com.iambishistha.omanote.ui.share.LocalShares.current?.let { shares -> { shares.open(page.id) } }

/** A page's long-press menu: pin, share, hide from Continue, delete — whichever the surface offers. */
fun pageMenu(page: Page, onToggleHidden: (() -> Unit)?, onTogglePin: (() -> Unit)?, onDelete: (() -> Unit)?, onShare: (() -> Unit)? = null): List<RowMenuEntry> = buildList {
    onTogglePin?.let { add(RowMenuEntry(if (page.pinned == true) "Unpin" else "Pin", Phosphor.PushPin, onClick = it)) }
    onShare?.let { add(RowMenuEntry("Share link", Phosphor.LinkSimple, onClick = it)) }
    onToggleHidden?.let { add(RowMenuEntry(if (page.hidden == true) "Show in Continue" else "Hide from Continue", Phosphor.EyeSlash, onClick = it)) }
    onDelete?.let { add(RowMenuEntry("Delete", Phosphor.Trash, destructive = true, onClick = it)) }
}

/**
 * Continue (spec §3): pinned pages first, one quiet line each with a pin, then one line for the
 * most recently edited page that isn't pinned; nothing at all when there's nothing to show.
 * Long-press any line for the page's actions.
 */
@Composable
fun ContinueLine(pages: List<Page>, onOpen: (Page) -> Unit, onToggleHidden: (Page) -> Unit, onTogglePin: (Page) -> Unit) {
    val pinned = pages.filter { it.pinned == true }
    val recent = pages.firstOrNull { it.pinned != true }
    if (pinned.isEmpty() && recent == null) return
    androidx.compose.foundation.layout.Column {
        for (page in pinned) PageLine(page, Phosphor.PushPin, null, "pinned-page", onOpen, onToggleHidden, onTogglePin)
        recent?.let { PageLine(it, Phosphor.ArrowCounterClockwise, "Continue", "continue-line", onOpen, onToggleHidden, onTogglePin) }
    }
}

@Composable
private fun PageLine(page: Page, glyph: androidx.compose.ui.graphics.vector.ImageVector, lead: String?, tag: String, onOpen: (Page) -> Unit, onToggleHidden: (Page) -> Unit, onTogglePin: (Page) -> Unit) {
    val c = Omanote.colors
    GestureRow(
        onDelete = null,
        menu = pageMenu(page, { onToggleHidden(page) }, { onTogglePin(page) }, null, shareAction(page)),
        modifier = Modifier.fillMaxWidth().testTag(tag),
        onClick = { onOpen(page) },
    ) {
        Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            com.iambishistha.omanote.ui.todo.RowGlyph(glyph)
            lead?.let { Text(it, color = c.inkFaint, fontSize = 13.sp) }
            Text(page.title?.trim()?.takeIf { it.isNotEmpty() } ?: "Untitled page", color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
