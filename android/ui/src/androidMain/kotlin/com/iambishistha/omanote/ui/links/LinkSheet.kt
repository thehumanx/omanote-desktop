package com.iambishistha.omanote.ui.links

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.LocalBaseColors
import com.iambishistha.omanote.ui.theme.Motion
import com.iambishistha.omanote.ui.theme.Omanote
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Which link, if any, the in-app sheet is showing. */
class LinkSheetState {
    var url by mutableStateOf<String?>(null)
        private set

    fun open(link: String) { url = link }
    fun close() { url = null }
}

/**
 * Where omanote's links go. Web links open in omanote's own sheet ([LinkSheet]) when [inApp] says
 * so (Settings → Links, on by default), otherwise in the phone's default browser; anything that
 * isn't a web link (mail, phone, app links) always goes to its own app.
 */
class AppLinks(private val context: Context, private val sheet: LinkSheetState, private val inApp: () -> Boolean) : UriHandler {
    override fun openUri(uri: String) {
        val parsed = runCatching { Uri.parse(uri) }.getOrNull() ?: return
        if (isWeb(parsed) && inApp()) sheet.open(parsed.toString()) else openOutside(context, parsed)
    }
}

private fun isWeb(uri: Uri) = uri.scheme?.lowercase() in setOf("http", "https")

/**
 * Sign-in pages that refuse to work inside an app's web view (Google blocks it by policy): these
 * go to the browser instead of loading blank in the sheet.
 */
internal fun isBrowserOnlySignIn(uri: Uri): Boolean {
    val host = uri.host?.lowercase()?.removePrefix("www.") ?: return false
    val path = uri.path.orEmpty()
    return host == "accounts.google.com" ||
        host == "appleid.apple.com" ||
        (host == "facebook.com" || host == "m.facebook.com") && (path.startsWith("/login") || path.contains("/dialog/oauth"))
}

/** Hands [uri] to whichever app handles it (the default browser, for a web link). */
fun openOutside(context: Context, uri: Uri) {
    val intent = Intent(Intent.ACTION_VIEW, uri).addCategory(Intent.CATEGORY_BROWSABLE)
    if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    runCatching { context.startActivity(intent) }
}

/** The sheet's resting height, as a share of the screen, before it's dragged up to full. */
private const val PART = 0.78f

/**
 * Web links inside omanote, the way X shows them: a sheet rises from the bottom over the app, drag
 * its top bar up for the full screen or down to close, back steps back through the page's history
 * first. Its bar shows the page's title and site, Copy link, Open in browser and, once a device is
 * paired, Open on that device ([elsewhere]).
 *
 * The page is drawn by Android's own WebView, locked down to plain browsing: no bridge from the
 * page into omanote, no file or content access, no camera, microphone or location, Safe Browsing
 * on. Only web addresses load inside; other links go to their apps, and downloads to the browser.
 */
@Composable
fun LinkSheet(state: LinkSheetState, elsewhere: OpenElsewhere? = null) {
    var shown by remember { mutableStateOf<String?>(null) }
    val target = state.url
    if (target != null && target != shown) shown = target
    val url = shown ?: return
    com.iambishistha.omanote.ui.hints.PauseTips()
    Dialog(onDismissRequest = { state.close() }, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false, dismissOnBackPress = false)) {
        val window = (LocalView.current.parent as? DialogWindowProvider)?.window
        SideEffect { window?.setDimAmount(0f) }
        // A link sent from another device can come while one is open: it gets a sheet of its own.
        androidx.compose.runtime.key(url) { SheetBody(url, open = target != null, elsewhere, onClose = { state.close() }, onGone = { shown = null }) }
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun SheetBody(url: String, open: Boolean, elsewhere: OpenElsewhere?, onClose: () -> Unit, onGone: () -> Unit) {
    val base = LocalBaseColors.current
    val c = Omanote.colors
    val context = LocalContext.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    var title by remember { mutableStateOf("") }
    var current by remember { mutableStateOf(url) }
    var progress by remember { mutableFloatStateOf(0f) }
    // In place of the site's name for a moment: what a button just did.
    var said by remember { mutableStateOf<String?>(null) }
    var web by remember { mutableStateOf<WebView?>(null) }
    val clipboard = androidx.compose.ui.platform.LocalClipboardManager.current
    LaunchedEffect(said) { if (said != null) { kotlinx.coroutines.delay(2_000); said = null } }
    val devices by remember(elsewhere) { elsewhere?.devices ?: kotlinx.coroutines.flow.flowOf(emptyList()) }.collectAsState(emptyList())
    var choosing by remember { mutableStateOf(false) }
    val sendTo = { d: LinkDevice -> choosing = false; scope.launch { said = elsewhere!!.open(current, d).second }; Unit }
    if (choosing) com.iambishistha.omanote.ui.components.ConfirmDialog(
        "Open on", "", listOf(com.iambishistha.omanote.ui.components.DialogAction("Cancel", com.iambishistha.omanote.ui.components.ButtonVariant.Ghost) { choosing = false }), onDismiss = { choosing = false },
    ) { LinkDeviceRows(devices, sendTo) }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val screen = constraints.maxHeight.toFloat()
        val statusTop = WindowInsets.statusBars.getTop(density).toFloat()
        val partTop = screen * (1f - PART)
        val fullTop = statusTop
        // Where the sheet's top edge sits; it settles at part or full height.
        val top = remember { Animatable(screen) }
        var expanded by remember { mutableStateOf(false) }
        val restTop = if (expanded) fullTop else partTop
        LaunchedEffect(open) {
            if (open) top.animateTo(restTop, tween(Motion.DRAWER, easing = Motion.Drawer))
            else { top.animateTo(screen, tween(Motion.SLOW, easing = Motion.EaseOut)); onGone() }
        }
        BackHandler(enabled = open) { if (web?.canGoBack() == true) web?.goBack() else onClose() }
        val shade = ((screen - top.value) / (screen - partTop)).coerceIn(0f, 1f)
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = shade }
                .background(Color.Black.copy(alpha = 0.4f))
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClose),
        )
        Column(
            Modifier
                .offset { IntOffset(0, top.value.roundToInt()) }
                .fillMaxWidth()
                .height(with(density) { (screen - restTop).toDp() })
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(base.canvas)
                .semantics { paneTitle = "Link" }
                .testTag("link-sheet"),
        ) {
            // The bar: drag it up for full height, down to close.
            Column(
                Modifier
                    .fillMaxWidth()
                    .draggable(
                        rememberDraggableState { d -> scope.launch { top.snapTo((top.value + d).coerceIn(fullTop, screen)) } },
                        Orientation.Vertical,
                        onDragStopped = { v ->
                            val closeAt = partTop + (screen - partTop) * 0.3f
                            when {
                                v > 1800f || top.value > closeAt -> onClose()
                                v < -1500f || top.value < (partTop + fullTop) / 2f -> { expanded = true; top.animateTo(fullTop, tween(Motion.DRAWER, easing = Motion.Drawer)) }
                                else -> { expanded = false; top.animateTo(partTop, tween(Motion.DRAWER, easing = Motion.Drawer)) }
                            }
                        },
                    )
                    .padding(start = 8.dp, end = 8.dp, top = 8.dp, bottom = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.size(width = 32.dp, height = 4.dp).clip(CircleShape).background(c.lineStrong))
                Row(Modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    BarButton(Phosphor.X, "Close", onClose)
                    Column(Modifier.weight(1f).padding(horizontal = 4.dp)) {
                        Text(title.ifBlank { hostOf(current) }, color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(said ?: hostOf(current), color = c.inkFaint, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    BarButton(Phosphor.Copy, "Copy link") { clipboard.setText(androidx.compose.ui.text.AnnotatedString(current)); said = "Link copied" }
                    if (devices.isNotEmpty()) BarButton(openElsewhereIcon, openElsewhereLabel(devices)) { devices.singleOrNull()?.let(sendTo) ?: run { choosing = true } }
                    BarButton(Phosphor.ArrowSquareOut, "Open in browser") { openOutside(context, Uri.parse(current)); onClose() }
                }
            }
            // A hairline that fills while the page loads.
            Box(Modifier.fillMaxWidth().height(2.dp).background(c.line)) {
                if (progress in 0.01f..0.99f) Box(Modifier.fillMaxWidth(progress).height(2.dp).background(com.iambishistha.omanote.ui.theme.BrandCta))
            }
            // A page's pop-up window ("Sign in with…"): its own web view over the page, closed when the
            // pop-up closes itself, so the page that opened it gets its answer.
            var popup by remember { mutableStateOf<WebView?>(null) }
            Box(Modifier.fillMaxWidth().weight(1f).navigationBarsPadding().imePadding()) {
            AndroidView(
                factory = { ctx ->
                    WebView(ctx).apply {
                        lockDown(this, onOutside = { openOutside(context, it) })
                        webChromeClient = object : WebChromeClient() {
                            override fun onCreateWindow(view: WebView, isDialog: Boolean, isUserGesture: Boolean, resultMsg: android.os.Message): Boolean {
                                val child = WebView(view.context)
                                lockDown(child, onOutside = { openOutside(context, it) })
                                child.webViewClient = object : WebViewClient() {
                                    override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean {
                                        // Sign-in hands off to the browser only after a tap (or a redirect from one).
                                        if (isBrowserOnlySignIn(request.url)) { if (request.hasGesture() || request.isRedirect) openOutside(context, request.url); popup?.destroy(); popup = null; return true }
                                        if (isWeb(request.url)) return false
                                        handleNonWeb(v, request.url, request.hasGesture()) { openOutside(context, it) }
                                        return true
                                    }
                                    override fun onPageStarted(v: WebView, u: String?, favicon: Bitmap?) {
                                        val uri = u?.let { Uri.parse(it) } ?: return
                                        if (isBrowserOnlySignIn(uri)) { v.stopLoading(); if (isUserGesture) openOutside(context, uri); popup?.destroy(); popup = null }
                                    }
                                }
                                child.webChromeClient = object : WebChromeClient() {
                                    override fun onCloseWindow(window: WebView?) { popup?.destroy(); popup = null }
                                    override fun onPermissionRequest(request: PermissionRequest) = request.deny()
                                }
                                (resultMsg.obj as? WebView.WebViewTransport)?.webView = child
                                resultMsg.sendToTarget()
                                popup = child
                                return true
                            }
                            override fun onReceivedTitle(view: WebView?, t: String?) { title = t.orEmpty() }
                            override fun onProgressChanged(view: WebView?, p: Int) { progress = p / 100f }
                            override fun onPermissionRequest(request: PermissionRequest) = request.deny()
                            override fun onGeolocationPermissionsShowPrompt(origin: String?, callback: GeolocationPermissions.Callback?) { callback?.invoke(origin, false, false) }
                            override fun onShowFileChooser(view: WebView?, cb: ValueCallback<Array<Uri>>?, params: FileChooserParams?): Boolean = false
                        }
                        webViewClient = object : WebViewClient() {
                            override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                if (isBrowserOnlySignIn(request.url)) { if (request.hasGesture() || request.isRedirect) openOutside(context, request.url); return true }
                                if (isWeb(request.url)) return false
                                handleNonWeb(view, request.url, request.hasGesture()) { openOutside(context, it) }
                                return true
                            }
                            override fun onPageStarted(view: WebView?, u: String?, favicon: Bitmap?) { u?.let { current = it } }
                            override fun doUpdateVisitedHistory(view: WebView?, u: String?, isReload: Boolean) { u?.let { current = it } }
                        }
                        loadUrl(url)
                        web = this
                    }
                },
                onRelease = { it.stopLoading(); it.destroy(); web = null },
                modifier = Modifier.fillMaxSize(),
            )
            popup?.let { child ->
                Box(Modifier.fillMaxSize().background(base.canvas)) {
                    AndroidView(factory = { child }, modifier = Modifier.fillMaxSize())
                    Box(Modifier.align(Alignment.TopEnd).padding(8.dp).clip(CircleShape).background(base.surfaceRaised)) {
                        BarButton(Phosphor.X, "Close") { child.destroy(); popup = null }
                    }
                }
            }
            }
        }
    }
}

/** Plain browsing only: nothing from the page reaches omanote or the phone. */
@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
private fun lockDown(view: WebView, onOutside: (Uri) -> Unit) {
    view.settings.apply {
        javaScriptEnabled = true
        domStorageEnabled = true
        allowFileAccess = false
        allowContentAccess = false
        setGeolocationEnabled(false)
        mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        // Pop-ups (sign-in windows) open as their own view over the page; see onCreateWindow.
        setSupportMultipleWindows(true)
        javaScriptCanOpenWindowsAutomatically = true
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) safeBrowsingEnabled = true
    }
    // Sign-in pages often live on another domain: let them keep their cookies (they stay in the
    // web view; omanote never reads them).
    android.webkit.CookieManager.getInstance().setAcceptThirdPartyCookies(view, true)
    // A download leaves the app only just after you touched the page: a page can't start one
    // (and open the browser) on its own. The touch listener only notes the time.
    var touchedAt = 0L
    view.setOnTouchListener { _, _ -> touchedAt = android.os.SystemClock.uptimeMillis(); false }
    view.setDownloadListener { url, _, _, _, _ ->
        if (android.os.SystemClock.uptimeMillis() - touchedAt <= DOWNLOAD_TAP_WINDOW_MS) runCatching { onOutside(Uri.parse(url)) }
    }
}

/**
 * A non-web link from inside a page: an `intent:` link goes to the app it names (with its
 * component and selector stripped, so a page can't aim at a specific app screen), or to its web
 * fallback; anything else (mail, phone, maps) to its own app.
 */
private fun handleNonWeb(view: WebView, uri: Uri, userTapped: Boolean, onOutside: (Uri) -> Unit) {
    // A page can't send you to another app on its own: only a link you tapped leaves the browser.
    if (!mayLeaveBrowser(uri, userTapped)) return
    if (uri.scheme?.lowercase() == "intent") {
        val intent = safeIntentFor(uri) ?: return
        val started = runCatching { view.context.startActivity(intent) }.isSuccess
        if (!started) intent.getStringExtra("browser_fallback_url")?.let { Uri.parse(it) }?.takeIf { isWeb(it) }?.let { view.loadUrl(it.toString()) }
        return
    }
    onOutside(uri)
}

/** Whether a non-web link from a page may open another app: only when the person tapped it. */
internal fun mayLeaveBrowser(@Suppress("UNUSED_PARAMETER") uri: Uri, userTapped: Boolean): Boolean = userTapped

/**
 * An `intent:` link as Chrome launches one: no named component or selector, no flags (so no URI
 * permission grants or task tricks), no clip data, browsable only.
 */
internal fun safeIntentFor(uri: Uri): Intent? {
    val intent = runCatching { Intent.parseUri(uri.toString(), Intent.URI_INTENT_SCHEME) }.getOrNull() ?: return null
    intent.component = null
    intent.selector = null
    intent.flags = 0
    intent.clipData = null
    intent.addCategory(Intent.CATEGORY_BROWSABLE)
    return intent
}

private fun hostOf(url: String) = runCatching { Uri.parse(url).host?.removePrefix("www.") }.getOrNull().orEmpty()

@Composable
private fun BarButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    val c = Omanote.colors
    Box(
        Modifier.size(40.dp).clip(CircleShape).clickable(onClick = onClick).semantics { contentDescription = label; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = c.inkMuted, modifier = Modifier.size(18.dp)) }
}

/** How soon after a touch a download may hand off to another app. */
private const val DOWNLOAD_TAP_WINDOW_MS = 5_000L
