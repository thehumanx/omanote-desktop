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
import androidx.compose.ui.platform.testTag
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.ui.input.pointer.onPointerEvent
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.animation.togetherWith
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

    /** The open page's title, once it has loaded (the sidebar names an unpinned link by it). */
    var title: String? by mutableStateOf(null)

    /** The open page's background (null until known), for the strip that rounds the card's foot. */
    var pageColour: androidx.compose.ui.graphics.Color? by mutableStateOf(null)
}

/**
 * Pinning the open page to the sidebar: [links] are the live bookmarks, [tabs] the window's pins,
 * and [save] makes a bookmark of a link that isn't one yet (a pin is always a bookmark).
 */
class LinkPinning(
    val links: kotlinx.coroutines.flow.Flow<List<com.iambishistha.omanote.domain.Bookmark>>,
    val tabs: com.iambishistha.omanote.ui.shell.SideTabs,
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
 * The pages visited in the panel since it opened, for the back and forward lists (a long press or a
 * right click on either). The web view keeps its own history but doesn't share it, so this follows
 * what it loads: a page that loads after Back or Forward moves along the list, any other starts a
 * new branch after the current one, the way a browser's does.
 */
class LinkHistory {
    class Entry(val url: String, title: String?) { var title: String? by mutableStateOf(title) }
    val entries = androidx.compose.runtime.mutableStateListOf<Entry>()
    var index: Int by mutableIntStateOf(-1)
        private set
    private var pending = 0

    /** A fresh open of [url]: the list starts again. */
    fun reset(url: String) { entries.clear(); entries.add(Entry(url, null)); index = 0; pending = 0 }

    /** Back or Forward by [steps] (negative is back), before the web view is told to go. */
    fun go(steps: Int) { pending += steps }

    /** The web view finished loading [url]; [atStart]: it has nothing to go back to. */
    fun loaded(url: String, atStart: Boolean) {
        when {
            pending != 0 -> { index = (index + pending).coerceIn(0, entries.lastIndex); pending = 0; if (!sameLink(entries[index].url, url)) entries[index] = Entry(url, null) }
            // The same page again (a reload), or a redirect from the first address: no new step.
            index >= 0 && sameLink(entries[index].url, url) -> Unit
            atStart -> { entries.clear(); entries.add(Entry(url, null)); index = 0 }
            else -> { while (entries.lastIndex > index) entries.removeAt(entries.lastIndex); entries.add(Entry(url, null)); index = entries.lastIndex }
        }
    }

    /** The pages behind the current one, nearest first, with how many steps back each is. */
    fun behind(): List<Pair<Int, Entry>> = (index - 1 downTo 0).map { (it - index) to entries[it] }

    /** The pages ahead of the current one, nearest first. */
    fun ahead(): List<Pair<Int, Entry>> = (index + 1..entries.lastIndex).map { (it - index) to entries[it] }
}

/**
 * The page panel: a bar (Back, Forward, Reload, the address, Copy link, Pin to sidebar, Open on a paired
 * device, Open in browser, close) over the system's web view, with a line along the bar's foot while a page loads. [url] is
 * the page the panel shows; it keeps its own history as you follow links. Without [pinning] (tests)
 * there's no pin. It tells [state] the page's background, so the card's foot can match it.
 */
@Composable
fun LinkPanel(state: LinkPanelState, url: String, openInBrowser: (String) -> Unit, modifier: Modifier = Modifier, pinning: LinkPinning? = null, elsewhere: com.iambishistha.omanote.ui.links.OpenElsewhere? = null) {
    val c = Omanote.colors
    // One way in: each open (state.revision) loads its link once, the same link again reloads it.
    val web = remember { WebViewState(WebContent.NavigatorOnly) }
    val nav = rememberWebViewNavigator()
    val history = remember { LinkHistory() }
    LaunchedEffect(state.revision) { history.reset(url); state.pageColour = null; state.title = null; nav.loadUrl(url) }
    val current = web.lastLoadedUrl ?: url
    var noVideo by remember { mutableStateOf(false) }
    val videoHelp = remember { videoHelp() }
    LaunchedEffect(web.lastLoadedUrl, web.isLoading) {
        val loaded = web.lastLoadedUrl ?: return@LaunchedEffect
        if (web.isLoading) return@LaunchedEffect
        history.loaded(loaded, atStart = !nav.canGoBack)
        // The page's own background, for the strip under it that rounds the card's corners.
        nav.evaluateJavaScript(PAGE_COLOUR_JS) { state.pageColour = parseCssColour(it) }
        // A video this computer can't decode (on Linux the codecs are the system's GStreamer plugins).
        noVideo = false
        nav.evaluateJavaScript(VIDEO_PROBE_JS) { noVideo = it?.trim('"') == "no" }
    }
    LaunchedEffect(web.pageTitle) { state.title = web.pageTitle?.takeIf { it.isNotBlank() } }
    LaunchedEffect(web.pageTitle, history.index) { history.entries.getOrNull(history.index)?.let { e -> web.pageTitle?.takeIf { it.isNotBlank() }?.let { e.title = it } } }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { kotlinx.coroutines.delay(COPIED_MS); copied = false } }
    var listing by remember { mutableStateOf<Boolean?>(null) } // true: back list, false: forward
    Column(modifier.background(c.surface)) {
        Row(
            Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            BarButton(Phosphor.CaretLeft, "Back", enabled = nav.canGoBack, tipToEnd = true, onList = { if (history.behind().isNotEmpty()) listing = true }) { history.go(-1); nav.navigateBack() }
            BarButton(Phosphor.CaretRight, "Forward", enabled = nav.canGoForward, tipToEnd = true, onList = { if (history.ahead().isNotEmpty()) listing = false }) { history.go(1); nav.navigateForward() }
            BarButton(Phosphor.ArrowClockwise, "Reload", tipToEnd = true) { nav.reload() }
            listing?.let { back ->
                HistoryMenu(if (back) history.behind() else history.ahead(), if (back) "Back" else "Forward", onDismiss = { listing = null }) { steps ->
                    history.go(steps)
                    nav.evaluateJavaScript("history.go($steps)") {}
                }
            }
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
            // Copy link turns to a tick for a moment, its label to "Copied".
            BarButton(if (copied) Phosphor.Check else Phosphor.Copy, if (copied) "Copied" else "Copy link", active = copied, tipNow = copied) { clipboard.setText(AnnotatedString(current)); copied = true }
            pinning?.let { PinButton(it, current) }
            elsewhere?.let { ElsewhereButton(it, current) }
            BarButton(Phosphor.ArrowSquareOut, "Open in browser") { openInBrowser(current) }
            BarButton(Phosphor.X, "Close") { state.close() }
        }
        LoadLine(web)
        // The page couldn't be reached: say so where the person is looking, with the two ways on.
        // A strip, not a card over the page: nothing omanote draws can sit over the web view.
        val failed = !web.isLoading && web.errorsForCurrentRequest.any { it.isFromMainFrame }
        androidx.compose.animation.AnimatedVisibility(failed) { PageNotice("This page didn't load.", "Try again", { nav.loadUrl(current) }, onBrowser = { openInBrowser(current) }) }
        androidx.compose.animation.AnimatedVisibility(!failed && noVideo) { VideoNotice(videoHelp) { openInBrowser(current) } }
        WebView(state = web, navigator = nav, modifier = Modifier.fillMaxSize())
    }
}

/**
 * The bar's foot: a hairline, and while a page loads a line that runs along it. The web view's own
 * progress moves it when it reports any; until then it creeps on its own so it never sits still,
 * slowing as it goes; on load it runs to the end and fades.
 */
@Composable
private fun LoadLine(web: WebViewState) {
    val c = Omanote.colors
    val loading = web.isLoading
    val reported by androidx.compose.runtime.rememberUpdatedState((web.loadingState as? dev.nucleusframework.webview.web.LoadingState.Loading)?.progress ?: 0f)
    val run = remember { androidx.compose.animation.core.Animatable(0f) }
    val shown = remember { androidx.compose.animation.core.Animatable(0f) }
    LaunchedEffect(loading) {
        if (loading) {
            run.snapTo(0.08f); shown.snapTo(1f)
            // Creep toward 90%: quick at first, then slower.
            while (true) {
                val goal = maxOf(reported, run.value + (0.9f - run.value) * 0.12f)
                run.animateTo(goal.coerceAtMost(0.95f), androidx.compose.animation.core.tween(240))
            }
        } else if (shown.value > 0f) {
            run.animateTo(1f, androidx.compose.animation.core.tween(180))
            shown.animateTo(0f, androidx.compose.animation.core.tween(220))
            run.snapTo(0f)
        }
    }
    // Drawn over the hairline and the web view's first pixel (it's 2dp; the hairline is 1).
    Box(
        Modifier.fillMaxWidth().height(1.dp).background(c.line)
            .drawBehind { if (shown.value > 0f) drawRect(c.inkMuted.copy(alpha = shown.value), size = size.copy(width = size.width * run.value, height = 2.dp.toPx())) },
    )
}

/** The pages behind (or ahead of) the current one, nearest first; a click goes straight there. */
@Composable
private fun HistoryMenu(pages: List<Pair<Int, LinkHistory.Entry>>, label: String, onDismiss: () -> Unit, go: (steps: Int) -> Unit) =
    com.iambishistha.omanote.platform.AnchoredMenu(label, onDismiss, width = 300.dp) {
        val c = Omanote.colors
        for ((steps, page) in pages.take(15)) {
            val (host, _) = addressParts(page.url)
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 6.dp).clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                    .clickable { onDismiss(); go(steps) }.padding(horizontal = 10.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(Phosphor.Globe, contentDescription = null, tint = c.inkMuted, modifier = Modifier.size(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(page.title ?: host, color = c.ink, fontSize = androidx.compose.ui.unit.TextUnit(14f, androidx.compose.ui.unit.TextUnitType.Sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (page.title != null) Text(host, color = c.inkFaint, fontSize = androidx.compose.ui.unit.TextUnit(12f, androidx.compose.ui.unit.TextUnitType.Sp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }

/** Under the bar when the page didn't load or can't play its video: what happened, and the ways on. */
@Composable
private fun PageNotice(message: String, action: String?, onAction: () -> Unit, onBrowser: () -> Unit) {
    val c = Omanote.colors
    Row(
        Modifier.fillMaxWidth().background(c.surfaceMuted).padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp).testTag("link-notice"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(message, color = c.inkMuted, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
        if (action != null) androidx.compose.material3.TextButton(onClick = onAction) { Text(action, color = c.ink, style = MaterialTheme.typography.bodySmall) }
        androidx.compose.material3.TextButton(onClick = onBrowser) { Text("Open in browser", color = c.ink, style = MaterialTheme.typography.bodySmall) }
    }
}

/** The page has a video this computer can't decode: what's missing, and on Linux the command that installs it. */
@Composable
internal fun VideoNotice(help: VideoHelp, onBrowser: () -> Unit) {
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    var copied by remember { mutableStateOf(false) }
    LaunchedEffect(copied) { if (copied) { kotlinx.coroutines.delay(COPIED_MS); copied = false } }
    PageNotice(help.message, help.command?.let { if (copied) "Copied" else "Copy install command" }, { clipboard.setText(AnnotatedString(help.command!!)); copied = true }, onBrowser)
}

/**
 * "no" when the page has a video and none of the formats the big sites stream (H.264, VP9, AV1)
 * can be decoded here. WebKitGTK decodes through the system's GStreamer plugins, so a Linux without
 * gst-libav and the good/bad plugin sets shows YouTube's "can't play this video".
 */
private const val VIDEO_PROBE_JS = "(function(){var v=document.querySelector('video');if(!v)return 'none';var m=window.MediaSource;var t=['video/mp4; codecs=\"avc1.42E01E\"','video/webm; codecs=\"vp9\"','video/mp4; codecs=\"av01.0.05M.08\"'];for(var i=0;i<t.length;i++){if((m&&m.isTypeSupported&&m.isTypeSupported(t[i]))||v.canPlayType(t[i])!=='')return 'ok'}return 'no'})()"

/** The page's background colour, as CSS gives it (the body's, or the root's when the body's is clear). */
private const val PAGE_COLOUR_JS = "(function(){var b=getComputedStyle(document.body||document.documentElement).backgroundColor;if(!b||b==='rgba(0, 0, 0, 0)'||b==='transparent'){b=getComputedStyle(document.documentElement).backgroundColor}return b})()"

/** "rgb(r, g, b)" or "rgba(r, g, b, a)" as a colour; null for anything clear or unreadable. */
internal fun parseCssColour(css: String?): androidx.compose.ui.graphics.Color? {
    val n = Regex("""[\d.]+""").findAll(css?.trim('"') ?: return null).map { it.value.toFloat() }.toList()
    if (n.size < 3) return null
    val a = n.getOrElse(3) { 1f }
    if (a < 0.5f) return null
    return androidx.compose.ui.graphics.Color(n[0].toInt().coerceIn(0, 255), n[1].toInt().coerceIn(0, 255), n[2].toInt().coerceIn(0, 255))
}

/**
 * Opens this page on a paired device: the one there is, or a choice of them. Its label says how that went;
 * nothing shows until a device is paired.
 */
@Composable
internal fun ElsewhereButton(elsewhere: com.iambishistha.omanote.ui.links.OpenElsewhere, current: String) {
    val devices by remember(elsewhere) { elsewhere.devices }.collectAsState(emptyList())
    if (devices.isEmpty()) return
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var result by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    LaunchedEffect(result) { if (result != null) { kotlinx.coroutines.delay(if (result!!.first) COPIED_MS else 2 * COPIED_MS); result = null } }
    var choosing by remember { mutableStateOf(false) }
    val send = { d: com.iambishistha.omanote.ui.links.LinkDevice -> choosing = false; scope.launch { result = elsewhere.open(current, d) }; Unit }
    BarButton(
        if (result?.first == true) Phosphor.Check else com.iambishistha.omanote.ui.links.openElsewhereIcon,
        result?.second ?: com.iambishistha.omanote.ui.links.openElsewhereLabel(devices),
        active = result?.first == true, tipNow = result != null,
    ) { devices.singleOrNull()?.let(send) ?: run { choosing = true } }
    if (choosing) com.iambishistha.omanote.platform.AnchoredMenu("Open on", { choosing = false }, width = 260.dp) { com.iambishistha.omanote.ui.links.LinkDeviceRows(devices, send) }
}

/** How long Copy link shows its tick. */
private const val COPIED_MS = 1_600L

/**
 * Pins the open page to the sidebar, or unpins it. A page that's a bookmark pins as that bookmark;
 * any other pins by its address and title, and isn't saved as a bookmark (the owner: a pin only
 * keeps a link at hand; saving it is Save's job).
 */
@Composable
private fun PinButton(pinning: LinkPinning, current: String) {
    val links by remember(pinning) { pinning.links }.collectAsState(initial = null)
    val match = links?.find { sameLink(it.url, current) }
    val byAddress = pinning.tabs.pinnedAddress(current)
    val pinned = byAddress != null || (match != null && pinning.tabs.isPinned(match.id))
    BarButton(if (pinned) Phosphor.PushPinSlash else Phosphor.PushPin, if (pinned) "Unpin from sidebar" else "Pin to sidebar", enabled = links != null, active = pinned) {
        when {
            byAddress != null -> pinning.tabs.unpin(byAddress)
            pinned -> pinning.tabs.unpin(match!!.id)
            match != null -> pinning.tabs.pin(match.id)
            else -> pinning.tabs.pinAddress(current, pinning.tabs.openLinkTitle)
        }
    }
}

/**
 * A bar button: its name in a tip beside it while hovered (beside, since the web view under the bar
 * covers anything below it; [tipToEnd] for the buttons at the bar's start). [onList]: a long press
 * or a right click opens a list (Back's and Forward's history). A change of [icon] pops in.
 */
@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class, androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun BarButton(icon: ImageVector, label: String, enabled: Boolean = true, active: Boolean = false, tipToEnd: Boolean = false, tipNow: Boolean = false, onList: (() -> Unit)? = null, onClick: () -> Unit) {
    val c = Omanote.colors
    val hover = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    Box(
        Modifier.size(32.dp).clip(CircleShape).semantics { contentDescription = label }
            .hoverable(hover)
            .then(if (onList != null) Modifier.onPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Press) { e -> if (e.buttons.isSecondaryPressed) onList() } else Modifier)
            .combinedClickable(enabled = enabled, interactionSource = hover, indication = androidx.compose.foundation.LocalIndication.current, onLongClick = onList, onClick = onClick)
            .alpha(if (enabled) 1f else 0.35f),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.animation.AnimatedContent(
            icon,
            transitionSpec = {
                (androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(120)) + androidx.compose.animation.scaleIn(androidx.compose.animation.core.spring(dampingRatio = 0.5f, stiffness = 700f), initialScale = 0.5f)) togetherWith
                    androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(90))
            },
            label = "bar icon",
        ) { shown -> Icon(shown, contentDescription = null, tint = if (active) c.ink else c.inkMuted, modifier = Modifier.size(18.dp)) }
        com.iambishistha.omanote.ui.components.HoverTip(label, hovered || tipNow, instant = tipNow, placement = if (tipToEnd) com.iambishistha.omanote.ui.components.TipPlacement.End else com.iambishistha.omanote.ui.components.TipPlacement.Start)
    }
}
