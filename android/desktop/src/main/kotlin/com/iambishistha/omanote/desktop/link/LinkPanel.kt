package com.iambishistha.omanote.desktop.link

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.Omanote
import dev.nucleusframework.webview.web.WebView
import dev.nucleusframework.webview.web.rememberWebViewNavigator
import dev.nucleusframework.webview.web.WebContent
import dev.nucleusframework.webview.web.WebViewState

/** The page open beside omanote, if any. [revision] counts opens, so opening the same link again reloads it. */
class LinkPanelState(
    /** The page's share of the window, as last dragged ([PANEL_SHARE] until then). */
    share: Float = PANEL_SHARE,
    /** Told the share once a drag ends or a double-click resets it, to keep it for next time. */
    private val onShare: (Float) -> Unit = {},
) {
    var url: String? by mutableStateOf(null)
        private set
    var share: Float by androidx.compose.runtime.mutableFloatStateOf(share)
        private set

    /** Mid-drag: the page's new share (already kept within both sides' limits). */
    fun drag(share: Float) { this.share = share }

    /** The drag ended: keep what it left. */
    fun settle() = onShare(share)

    /** A double-click on the divider: back to the default split. */
    fun reset() { share = PANEL_SHARE; onShare(share) }
    var revision: Int by mutableIntStateOf(0)
        private set

    fun open(url: String) {
        this.url = url
        revision++
    }

    fun close() {
        url = null
    }
}

/**
 * Pinning the open page to the sidebar: [links] are the live bookmarks, [tabs] the window's pins,
 * and [save] makes a bookmark of a link that isn't one yet (a pin is always a bookmark).
 */
class LinkPinning(
    val links: kotlinx.coroutines.flow.Flow<List<com.iambishistha.omanote.domain.Bookmark>>,
    val tabs: com.iambishistha.omanote.ui.shell.SideTabs,
    val save: suspend (url: String) -> com.iambishistha.omanote.domain.Bookmark,
)

/** Whether two addresses are the same page: the scheme, a leading www. and a trailing slash don't count. */
internal fun sameLink(a: String, b: String): Boolean {
    fun norm(u: String) = u.trim().substringAfter("://").removePrefix("www.").trimEnd('/')
    return norm(a).equals(norm(b), ignoreCase = true)
}

/** The address as the bar shows it: the host in ink, the path after it muted. */
internal fun addressParts(url: String): Pair<String, String> {
    val u = runCatching { java.net.URI(url) }.getOrNull() ?: return url to ""
    val host = u.host?.removePrefix("www.") ?: return url to ""
    val rest = (u.rawPath.orEmpty().takeIf { it != "/" } ?: "") + (u.rawQuery?.let { "?$it" } ?: "")
    return host to rest
}

/**
 * The page panel: a bar (Back, Forward, the address, Copy link, Pin to sidebar, Open in browser,
 * close) over the system's web view. [url] is the page the panel shows; it keeps its own history as
 * you follow links. Without [pinning] (tests) there's no pin.
 */
@Composable
fun LinkPanel(state: LinkPanelState, url: String, openInBrowser: (String) -> Unit, modifier: Modifier = Modifier, pinning: LinkPinning? = null) {
    val c = Omanote.colors
    // One way in: each open (state.revision) loads its link once, the same link again reloads it.
    val web = remember { WebViewState(WebContent.NavigatorOnly) }
    val nav = rememberWebViewNavigator()
    LaunchedEffect(state.revision) { nav.loadUrl(url) }
    val current = web.lastLoadedUrl ?: url
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    Column(modifier.background(c.surface)) {
        Row(
            Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            BarButton(Phosphor.CaretLeft, "Back", enabled = nav.canGoBack) { nav.navigateBack() }
            BarButton(Phosphor.CaretRight, "Forward", enabled = nav.canGoForward) { nav.navigateForward() }
            val (host, path) = addressParts(current)
            Box(
                Modifier.weight(1f).padding(horizontal = 6.dp).height(32.dp).clip(CircleShape).background(c.surfaceMuted).padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = c.ink)) { append(host) }
                        withStyle(SpanStyle(color = c.inkFaint)) { append(path) }
                    },
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            BarButton(Phosphor.Copy, "Copy link") { clipboard.setText(AnnotatedString(current)) }
            pinning?.let { PinButton(it, current) }
            BarButton(Phosphor.ArrowSquareOut, "Open in browser") { openInBrowser(current) }
            BarButton(Phosphor.X, "Close") { state.close() }
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
        WebView(state = web, navigator = nav, modifier = Modifier.fillMaxSize())
    }
}

/** Pins the open page to the sidebar (saving it as a bookmark first if it isn't one), or unpins it. */
@Composable
private fun PinButton(pinning: LinkPinning, current: String) {
    val links by remember(pinning) { pinning.links }.collectAsState(initial = null)
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val match = links?.find { sameLink(it.url, current) }
    val pinned = match != null && pinning.tabs.isPinned(match.id)
    BarButton(if (pinned) Phosphor.PushPinSlash else Phosphor.PushPin, if (pinned) "Unpin from sidebar" else "Pin to sidebar", enabled = links != null, active = pinned) {
        when {
            match == null -> scope.launch { runCatching { pinning.save(current) }.onSuccess { pinning.tabs.pin(it.id) } }
            pinned -> pinning.tabs.unpin(match.id)
            else -> pinning.tabs.pin(match.id)
        }
    }
}

@Composable
private fun BarButton(icon: ImageVector, label: String, enabled: Boolean = true, active: Boolean = false, onClick: () -> Unit) {
    val c = Omanote.colors
    Box(
        Modifier.size(32.dp).clip(CircleShape).semantics { contentDescription = label }
            .clickable(enabled = enabled, onClick = onClick).alpha(if (enabled) 1f else 0.35f),
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = if (active) c.ink else c.inkMuted, modifier = Modifier.size(18.dp)) }
}
