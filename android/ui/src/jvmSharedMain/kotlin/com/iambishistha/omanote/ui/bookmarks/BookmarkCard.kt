package com.iambishistha.omanote.ui.bookmarks

import androidx.compose.foundation.background
import androidx.compose.runtime.LaunchedEffect
import com.iambishistha.omanote.ui.components.needsPreview
import com.iambishistha.omanote.ui.components.linkCursor
import com.iambishistha.omanote.ui.components.LocalLinkPreviews
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.platform.RemoteImage
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.aspectRatio
import com.iambishistha.omanote.domain.Bookmark
import com.iambishistha.omanote.domain.prettyHostname
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.components.GestureRow
import com.iambishistha.omanote.ui.components.RowMenuEntry

/**
 * cards.tsx's BookmarkCard: the thumbnail (or a bookmark glyph), the favicon and site, the title,
 * the description (left out when there's none) and the category; tap opens the link.
 * [stacked] is the two-across grid card: the thumbnail across the top, the details under it.
 */
@Composable
fun BookmarkCard(
    bookmark: Bookmark,
    categoryName: String?,
    onEdit: ((Bookmark) -> Unit)?,
    onDelete: ((Bookmark) -> Unit)?,
    modifier: Modifier = Modifier,
    stacked: Boolean = false,
) {
    val c = Omanote.colors
    val uri = LocalUriHandler.current
    val clipboard = LocalClipboardManager.current
    val domain = runCatching { prettyHostname(bookmark.url) }.getOrNull()?.takeIf { it.isNotEmpty() } ?: bookmark.url
    val title = bookmark.title.trim().ifEmpty { domain }
    val site = bookmark.siteName?.trim()?.takeIf { it.isNotEmpty() } ?: domain
    var thumbFailed by remember(bookmark.thumbnailUrl) { mutableStateOf(false) }
    var copied by remember { mutableStateOf(false) }
    // "Link copied" stands in for the site name for a moment after Copy link.
    LaunchedEffect(copied) { if (copied) { kotlinx.coroutines.delay(1_500); copied = false } }
    // Still on its fallback (made offline, or the fetch failed): try again now it's on screen.
    val previews = LocalLinkPreviews.current
    LaunchedEffect(bookmark.id, bookmark.updatedAt) { if (bookmark.needsPreview()) previews?.fillBookmark(bookmark) }
    // On desktop a bookmark can sit in the sidebar as a pinned link (spec 2026-12-11-zen-shell-design).
    val tabs = com.iambishistha.omanote.ui.shell.LocalSideTabs.current
    val pinned = tabs?.isPinned(bookmark.id) == true
    GestureRow(
        onDelete = onDelete?.let { { it(bookmark) } },
        menu = buildList {
            onEdit?.let { add(RowMenuEntry("Edit", Phosphor.PencilSimple) { it(bookmark) }) }
            add(RowMenuEntry("Copy link", Phosphor.Copy) { clipboard.setText(AnnotatedString(bookmark.url)); copied = true })
            tabs?.let { t ->
                if (pinned) add(RowMenuEntry("Unpin from sidebar", Phosphor.PushPinSlash) { t.unpin(bookmark.id) })
                else add(RowMenuEntry("Pin to sidebar", Phosphor.PushPin) { t.pin(bookmark.id) })
            }
            onDelete?.let { add(RowMenuEntry("Delete", Phosphor.Trash, destructive = true) { it(bookmark) }) }
        },
        modifier = modifier.fillMaxWidth(),
    ) {
        val style = LocalLinkStyle.current
        val open = { if (bookmark.url.startsWith("http")) runCatching { uri.openUri(bookmark.url) } }
        if (style == "link") {
            LinkLine(bookmark, title, onOpen = { open() })
            return@GestureRow
        }
        if (style == "compact") {
            CompactCard(bookmark, title, if (copied) "Link copied" else site, thumbFailed, { thumbFailed = true }, onOpen = { open() })
            return@GestureRow
        }
        if (stacked) {
            StackedCard(bookmark, title, if (copied) "Link copied" else site, thumbFailed, { thumbFailed = true }) { if (bookmark.url.startsWith("http")) runCatching { uri.openUri(bookmark.url) } }
            return@GestureRow
        }
        Row(
            Modifier
                .fillMaxWidth()
                .testTag("bookmark-card")
                .semantics { contentDescription = title }
                .clip(RoundedCornerShape(8.dp))
                .border(1.dp, c.surfaceMuted, RoundedCornerShape(8.dp))
                .background(c.surface)
                .linkCursor()
                .clickable { if (bookmark.url.startsWith("http")) runCatching { uri.openUri(bookmark.url) } }
                .padding(12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Inside the card's 8dp corner and 12dp padding, so a smaller corner and no second border.
            Box(Modifier.size(96.dp).clip(RoundedCornerShape(com.iambishistha.omanote.ui.theme.Radius.appField)).background(c.surfaceMuted), contentAlignment = Alignment.Center) {
                val thumb = bookmark.thumbnailUrl?.trim()?.takeIf { it.isNotEmpty() && !thumbFailed }
                if (thumb != null) {
                    RemoteImage(model = thumb, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(96.dp), onError = { thumbFailed = true })
                } else {
                    Icon(Phosphor.BookmarkSimple, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(32.dp))
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Box(Modifier.size(16.dp).clip(RoundedCornerShape(3.dp)).background(c.surfaceMuted), contentAlignment = Alignment.Center) {
                        Icon(Phosphor.BookmarkSimple, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(12.dp))
                        bookmark.faviconUrl?.trim()?.takeIf { it.isNotEmpty() }?.let { RemoteImage(model = it, contentDescription = null, modifier = Modifier.size(16.dp)) }
                    }
                    Text(if (copied) "Link copied" else site, color = c.inkFaint, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                Text(title, color = c.ink, fontSize = 16.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                bookmark.description?.trim()?.takeIf { it.isNotEmpty() }?.let { Text(it, color = c.inkMuted, fontSize = 12.sp, lineHeight = 20.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                if (categoryName != null) {
                    Text(categoryName, Modifier.clip(RoundedCornerShape(99.dp)).background(c.surfaceMuted).padding(horizontal = 10.dp, vertical = 4.dp), color = c.inkMuted, fontSize = 12.sp, maxLines = 1)
                }
            }
        }
    }
}

/** How saved links show everywhere (Settings → Links): "link", "compact" or "card". */
val LocalLinkStyle = androidx.compose.runtime.staticCompositionLocalOf { "card" }

/** The site's icon in its small rounded square, a bookmark glyph until (or unless) it loads. */
@Composable
private fun Favicon(bookmark: Bookmark, size: androidx.compose.ui.unit.Dp) {
    val c = Omanote.colors
    Box(Modifier.size(size).clip(RoundedCornerShape(3.dp)).background(c.surfaceMuted), contentAlignment = Alignment.Center) {
        Icon(Phosphor.BookmarkSimple, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(size * 0.72f))
        bookmark.faviconUrl?.trim()?.takeIf { it.isNotEmpty() }?.let { RemoteImage(model = it, contentDescription = null, modifier = Modifier.size(size)) }
    }
}

/** The Link style: the site's icon and the title underlined, sitting in the text like a link. */
@Composable
private fun LinkLine(bookmark: Bookmark, title: String, onOpen: () -> Unit) {
    val c = Omanote.colors
    Row(
        Modifier
            .fillMaxWidth()
            .testTag("bookmark-card")
            .semantics { contentDescription = title }
            .clip(RoundedCornerShape(6.dp))
            .linkCursor()
            .clickable(onClick = onOpen)
            .padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        // Lines up with the title's first line.
        Box(Modifier.padding(top = 4.dp)) { Favicon(bookmark, 16.dp) }
        Text(title, color = c.ink, fontSize = 16.sp, lineHeight = 24.sp, textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline)
    }
}

/** The Compact style: a small square picture beside the site and a two-line title. */
@Composable
private fun CompactCard(bookmark: Bookmark, title: String, site: String, thumbFailed: Boolean, onThumbFailed: () -> Unit, onOpen: () -> Unit) {
    val c = Omanote.colors
    Row(
        Modifier
            .fillMaxWidth()
            .testTag("bookmark-card")
            .semantics { contentDescription = title }
            .clip(RoundedCornerShape(8.dp))
            .border(1.dp, c.surfaceMuted, RoundedCornerShape(8.dp))
            .background(c.surface)
            .linkCursor()
            .clickable(onClick = onOpen)
            .padding(8.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(6.dp)).background(c.surfaceMuted), contentAlignment = Alignment.Center) {
            val thumb = bookmark.thumbnailUrl?.trim()?.takeIf { it.isNotEmpty() && !thumbFailed }
            if (thumb != null) {
                RemoteImage(model = thumb, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(56.dp), onError = { onThumbFailed() })
            } else {
                Icon(Phosphor.BookmarkSimple, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(20.dp))
            }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Favicon(bookmark, 14.dp)
                Text(site, color = c.inkFaint, fontSize = 12.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(title, color = c.ink, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The grid card: a 16:10 thumbnail edge to edge, then the site and a two-line title. */
@Composable
private fun StackedCard(bookmark: Bookmark, title: String, site: String, thumbFailed: Boolean, onThumbFailed: () -> Unit, onOpen: () -> Unit) {
    val c = Omanote.colors
    val shape = RoundedCornerShape(12.dp)
    Column(
        Modifier
            .fillMaxWidth()
            .testTag("bookmark-card")
            .semantics { contentDescription = title }
            .clip(shape)
            .border(1.dp, c.line, shape)
            .background(c.surface)
            .linkCursor()
            .clickable(onClick = onOpen),
    ) {
        Box(Modifier.fillMaxWidth().aspectRatio(1.6f).background(c.surfaceMuted), contentAlignment = Alignment.Center) {
            val thumb = bookmark.thumbnailUrl?.trim()?.takeIf { it.isNotEmpty() && !thumbFailed }
            if (thumb != null) {
                RemoteImage(model = thumb, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize(), onError = { onThumbFailed() })
            } else {
                Icon(Phosphor.BookmarkSimple, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(28.dp))
            }
        }
        // Padding at least the card's corner; the site and title only, so cards side by side end level.
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Box(Modifier.size(14.dp).clip(RoundedCornerShape(3.dp)).background(c.surfaceMuted), contentAlignment = Alignment.Center) {
                    Icon(Phosphor.BookmarkSimple, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(10.dp))
                    bookmark.faviconUrl?.trim()?.takeIf { it.isNotEmpty() }?.let { RemoteImage(model = it, contentDescription = null, modifier = Modifier.size(14.dp)) }
                }
                Text(site, color = c.inkFaint, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(title, color = c.ink, fontSize = 14.sp, lineHeight = 19.sp, fontWeight = FontWeight.Bold, maxLines = 2, minLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}
