package com.iambishistha.omanote.ui.components

import androidx.compose.foundation.background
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.platform.RemoteImage
import com.iambishistha.omanote.domain.Bookmark
import com.iambishistha.omanote.domain.LinkPreview
import com.iambishistha.omanote.domain.extractAllPreviewableUrls
import com.iambishistha.omanote.domain.isEmptyXPreview
import com.iambishistha.omanote.domain.xStandInTitle
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.Omanote
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf

/** Where screens get link previews: the cache, a fetch, and filling a bookmark in. Absent in tests that don't care. */
interface LinkPreviewSource {
    fun cached(url: String): Flow<LinkPreview?>
    suspend fun fetch(url: String): LinkPreview?
    /** This session's last answer for [url], at once: a row scrolled back into view starts from it. */
    fun remembered(url: String): LinkPreview? = null
    /** [url] was just fetched and has no preview: don't show the placeholder or fetch it again yet. */
    fun knownMissing(url: String): Boolean = false
    /** A bookmark still on its fallback: fetch its preview in the background and write it to the row. */
    fun fillBookmark(bookmark: Bookmark)
}

val LocalLinkPreviews = staticCompositionLocalOf<LinkPreviewSource?> { null }

/** A bookmark with none of its preview fields yet, or an X link still called "X" or by its @handle alone. */
fun Bookmark.needsPreview(): Boolean = description.isNullOrBlank() && thumbnailUrl.isNullOrBlank() &&
    ((siteName.isNullOrBlank() && faviconUrl.isNullOrBlank()) || isEmptyXPreview(url, title, description, thumbnailUrl) || title == xStandInTitle(url))

/**
 * AttachmentLinkPreview: the first previewable link in the text, as a card (thumbnail, favicon and
 * site, title, description). While it's fetched, a quiet card of the same shape holds its place (only
 * after a moment, so a preview already saved never flashes it); the preview fades in over it. Nothing
 * when there's no link, or the page has no preview.
 */
@Composable
fun AttachmentLinkPreview(textValues: List<String?>, modifier: Modifier = Modifier) {
    val source = LocalLinkPreviews.current ?: return
    val url = remember(textValues) { extractAllPreviewableUrls(*textValues.toTypedArray()).firstOrNull() } ?: return
    // A preview this session has seen shows on the row's first frame: scrolled back into view, the
    // row doesn't wait on the database, flash the placeholder or fade the card in again.
    val cached by remember(url) { source.cached(url) }.collectAsState(remember(url) { source.remembered(url) })
    var waiting by remember(url) { mutableStateOf(false) }
    var failed by remember(url) { mutableStateOf(false) }
    LaunchedEffect(url) {
        if (cached != null || source.knownMissing(url)) return@LaunchedEffect
        kotlinx.coroutines.delay(PREVIEW_WAIT_MS)
        if (cached != null) return@LaunchedEffect
        waiting = true
        if (source.fetch(url) == null && cached == null) failed = true
        waiting = false
    }
    val preview = cached
    androidx.compose.animation.Crossfade(preview ?: if (waiting && !failed) Placeholder else null, label = "link preview") { shown ->
        when (shown) {
            is LinkPreview -> LinkPreviewCard(shown, modifier)
            Placeholder -> LinkPreviewPlaceholder(modifier)
            else -> Unit
        }
    }
}

/** Stands for the card while its preview is fetched. */
private object Placeholder

/** How long a link waits for a saved preview before showing the placeholder. */
private const val PREVIEW_WAIT_MS = 150L

/** [LinkPreviewCard]'s shape with muted bars where its words go: no motion, just held space. */
@Composable
private fun LinkPreviewPlaceholder(modifier: Modifier) {
    val c = Omanote.colors
    Row(
        modifier.fillMaxWidth().clearAndSetSemantics { contentDescription = "Loading link preview" }
            .clip(RoundedCornerShape(12.dp)).border(1.dp, c.line, RoundedCornerShape(12.dp)).background(c.surface).padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(80.dp).clip(RoundedCornerShape(8.dp)).background(c.surfaceMuted))
        Column(Modifier.weight(1f).padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.fillMaxWidth(0.35f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(c.surfaceMuted))
            Box(Modifier.fillMaxWidth(0.85f).height(14.dp).clip(RoundedCornerShape(7.dp)).background(c.surfaceMuted))
            Box(Modifier.fillMaxWidth(0.6f).height(10.dp).clip(RoundedCornerShape(5.dp)).background(c.surfaceMuted))
        }
    }
}

@Composable
fun LinkPreviewCard(preview: LinkPreview, modifier: Modifier = Modifier) {
    val c = Omanote.colors
    val uri = LocalUriHandler.current
    Row(
        modifier
            .fillMaxWidth()
            .testTag("link-preview")
            .clip(RoundedCornerShape(12.dp))
            .border(1.dp, c.line, RoundedCornerShape(12.dp))
            .background(c.surface)
            .linkCursor()
            .clickable { runCatching { uri.openUri(preview.url) } }
            .padding(10.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(Modifier.size(80.dp).clip(RoundedCornerShape(8.dp)).border(1.dp, c.line, RoundedCornerShape(8.dp)).background(c.surfaceMuted), contentAlignment = Alignment.Center) {
            Icon(Phosphor.BookmarkSimple, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(24.dp))
            preview.thumbnailUrl?.let { RemoteImage(model = it, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.size(80.dp)) }
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(16.dp).clip(RoundedCornerShape(3.dp)).background(c.surfaceMuted), contentAlignment = Alignment.Center) {
                    Icon(Phosphor.BookmarkSimple, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(12.dp))
                    preview.faviconUrl?.let { RemoteImage(model = it, contentDescription = null, modifier = Modifier.size(16.dp)) }
                }
                Text(preview.siteName ?: preview.url, color = c.inkFaint, fontSize = 12.sp, fontWeight = FontWeight.Medium, textDecoration = TextDecoration.Underline, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text(preview.title, color = c.ink, fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            preview.description?.let { Text(it, color = c.inkMuted, fontSize = 12.sp, lineHeight = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis) }
        }
    }
}

