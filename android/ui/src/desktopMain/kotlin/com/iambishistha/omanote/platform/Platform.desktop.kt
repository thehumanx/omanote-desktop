package com.iambishistha.omanote.platform

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.unit.dp
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.Image
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.DialogProperties
import com.iambishistha.omanote.system.net.guardedImageClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import okhttp3.Request
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** The bundled files, from the classpath (the same folder Android packs as assets). */
@Composable
actual fun rememberAssets(): AssetSource = AssetSource { path ->
    AssetSource::class.java.getResourceAsStream("/$path") ?: throw java.io.FileNotFoundException(path)
}

private val images = ConcurrentHashMap<String, ImageBitmap>()
private val failed = ConcurrentHashMap.newKeySet<String>()
private val client by lazy { guardedImageClient() }

/** Decodes a local file or fetches a URL (through the same guarded client the phone uses: public hosts only, capped size). */
private fun load(model: Any): ImageBitmap? {
    val bytes = when (model) {
        is File -> model.takeIf { it.isFile }?.readBytes()
        is String -> if (model.startsWith("http://") || model.startsWith("https://")) {
            val fetch = { client.newCall(Request.Builder().url(model).build()).execute().use { r -> if (r.isSuccessful) r.body?.bytes() else null } }
            // On disk, so a link's picture isn't downloaded again every time omanote starts.
            RemoteImages.cache?.get(model, fetch) ?: if (RemoteImages.cache == null) fetch() else null
        } else File(model).takeIf { it.isFile }?.readBytes()
        else -> null
    } ?: return null
    return org.jetbrains.skia.Image.makeFromEncoded(bytes).toComposeImageBitmap()
}

@Composable
actual fun RemoteImage(model: Any?, contentDescription: String?, modifier: Modifier, contentScale: ContentScale, onError: (() -> Unit)?, onLoaded: (() -> Unit)?) {
    val key = when (model) { is File -> model.absolutePath; null -> ""; else -> model.toString() }
    val image by produceState(images[key], key) {
        if (value != null || model == null || key in failed) return@produceState
        value = withContext(Dispatchers.IO) { runCatching { load(model) }.getOrNull() }?.also { images[key] = it }
        if (value == null) failed += key
    }
    val bitmap = image
    // A picture fetched now fades in; one already in memory is just there.
    val fresh = remember(key) { images[key] == null }
    val fade = remember(key) { androidx.compose.animation.core.Animatable(if (fresh) 0f else 1f) }
    if (bitmap != null && fresh) LaunchedEffect(bitmap) { fade.animateTo(1f, androidx.compose.animation.core.tween(220)) }
    if (bitmap != null) {
        Image(bitmap, contentDescription = contentDescription, modifier = modifier.graphicsLayer { alpha = fade.value }, contentScale = contentScale)
        if (onLoaded != null) LaunchedEffect(bitmap) { onLoaded() }
    }
    else if (model == null || key in failed) LaunchedEffect(key) { onError?.invoke() }
    // Still loading: hold the picture's place, so what's beside it doesn't move when it arrives.
    // A larger picture (a link's thumbnail) shows a quiet placeholder; a site's icon stays clear.
    else {
        val muted = com.iambishistha.omanote.ui.theme.Omanote.colors.surfaceMuted
        androidx.compose.foundation.layout.Box(modifier.drawBehind { if (size.minDimension > 40.dp.toPx()) drawRect(muted) })
    }
}

@Composable
actual fun rememberFilesPicker(multiple: Boolean, onPicked: (List<String>) -> Unit): () -> Unit =
    rememberSystemDialog(ask = { askForFiles(if (multiple) "Send files" else "Pick the file", multiple) }) { files -> onPicked(files.map { it.absolutePath }) }

@Composable
actual fun rememberFolderPicker(title: String, onPicked: (File) -> Unit): () -> Unit =
    rememberSystemDialog(ask = { askForFolder(title) }) { onPicked(it.first()) }

@Composable
actual fun FileThumbnail(location: String, modifier: Modifier, onError: () -> Unit) {
    val image by produceState(Thumbnails.ready(location), location) {
        if (value == null) { value = Thumbnails.load(location); if (value == null) onError() }
    }
    image?.let { Image(it, contentDescription = null, modifier = modifier, contentScale = ContentScale.Crop) }
}

actual fun edgeToEdgeDialogProperties(): DialogProperties = DialogProperties(usePlatformDefaultWidth = false)

@Composable
actual fun EdgeToEdgeDialogWindow(dimBehind: Float?) = Unit

@Composable
actual fun rememberPowerSave(): Boolean = false

actual fun isEmojiCodePoint(codePoint: Int): Boolean =
    codePoint in 0x1F000..0x1FAFF || codePoint in 0x2600..0x27BF || codePoint in 0x2300..0x23FF ||
        codePoint in 0x2B00..0x2BFF || codePoint == 0x00A9 || codePoint == 0x00AE || codePoint == 0x203C ||
        codePoint == 0x2049 || codePoint in 0x2190..0x21FF || codePoint == 0x3030 || codePoint == 0x303D ||
        codePoint == 0x3297 || codePoint == 0x3299

private object DesktopWindow

@Composable
actual fun currentWindowKey(): Any = DesktopWindow

actual val canBlurBehind: Boolean get() = true

@Composable
actual fun rememberImagePicker(maxBytes: Long, onPicked: (Pair<ByteArray, String>?) -> Unit): () -> Unit {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val latest = androidx.compose.runtime.rememberUpdatedState(onPicked)
    return {
        // The system's file chooser, filtered to pictures.
        val dialog = java.awt.FileDialog(null as java.awt.Frame?, "Add a picture", java.awt.FileDialog.LOAD).apply {
            setFilenameFilter { _, name -> name.substringAfterLast('.').lowercase() in setOf("png", "jpg", "jpeg", "webp", "gif", "avif") }
            isVisible = true
        }
        val name = dialog.file
        val dir = dialog.directory
        if (name != null && dir != null) scope.launch {
            val picked = withContext(Dispatchers.IO) {
                val file = File(dir, name)
                if (!file.isFile || file.length() > maxBytes) null
                else runCatching { file.readBytes() to (java.nio.file.Files.probeContentType(file.toPath()) ?: mimeFor(name)) }.getOrNull()
            }
            latest.value(picked)
        }
    }
}

private fun mimeFor(name: String) = when (name.substringAfterLast('.').lowercase()) {
    "png" -> "image/png"; "webp" -> "image/webp"; "gif" -> "image/gif"; "avif" -> "image/avif"; else -> "image/jpeg"
}

@Composable
actual fun OnAppBackground(action: () -> Unit) = Unit

@Composable
actual fun rememberCreateFile(mime: String, onCreated: (open: () -> java.io.OutputStream?) -> Unit): (suggestedName: String) -> Unit {
    val latest = androidx.compose.runtime.rememberUpdatedState(onCreated)
    return { name ->
        val dialog = java.awt.FileDialog(null as java.awt.Frame?, "Export", java.awt.FileDialog.SAVE).apply { file = name; isVisible = true }
        val file = dialog.file?.let { File(dialog.directory, it) }
        if (file != null) latest.value { file.outputStream() }
    }
}

@Composable
actual fun rememberOpenFile(onOpened: (open: () -> java.io.InputStream?) -> Unit): (mimeTypes: Array<String>) -> Unit {
    val latest = androidx.compose.runtime.rememberUpdatedState(onOpened)
    return { _ ->
        val dialog = java.awt.FileDialog(null as java.awt.Frame?, "Import", java.awt.FileDialog.LOAD).apply {
            setFilenameFilter { _, n -> n.substringAfterLast('.').lowercase() in setOf("zip", "json") }
            isVisible = true
        }
        val file = dialog.file?.let { File(dialog.directory, it) }
        if (file != null) latest.value { file.inputStream() }
    }
}

actual val receivesShares: Boolean = false

actual val isDesktop: Boolean = true

/**
 * One overlay drawn by [MenuHost]: a dialog layer or a menu. It stays after its caller lets it go
 * ([shown] false) for as long as its closing animation runs, then leaves.
 */
internal class Overlay(val id: Long, val menu: Boolean) {
    var shown by androidx.compose.runtime.mutableStateOf(true)
    var locals by androidx.compose.runtime.mutableStateOf<androidx.compose.runtime.CompositionLocalContext?>(null)
    var content by androidx.compose.runtime.mutableStateOf<@Composable () -> Unit>({})
    var onDismiss: () -> Unit = {}
}

/**
 * One pane's overlays (dialogs, sheets, menus), drawn by its [MenuHost]. Each [OverlayArea] has its
 * own, so an overlay only ever shows in the pane it was opened in (never in another window or an
 * offscreen scene's).
 */
class OverlayStack {
    internal val overlays = androidx.compose.runtime.mutableStateListOf<Overlay>()

    /** Whether a dialog, sheet or menu is open here. */
    fun layerOpen(): Boolean = overlays.any { it.shown }
}

/** The overlays of the pane being composed; a scene without an [OverlayArea] shares this default one. */
private val defaultOverlays = OverlayStack()
val LocalOverlayStack = androidx.compose.runtime.staticCompositionLocalOf { defaultOverlays }

private val nextOverlay = java.util.concurrent.atomic.AtomicLong()

/**
 * Keeps an overlay in [MenuHost] while its caller shows it, with the theme and settings of where it
 * was opened. A menu declared inside a row of buttons takes no room there (it would shift them).
 */
@Composable
private fun rememberOverlay(menu: Boolean, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val locals = androidx.compose.runtime.currentCompositionLocalContext
    val stack = LocalOverlayStack.current
    val overlay = remember { Overlay(nextOverlay.getAndIncrement(), menu) }
    overlay.locals = locals
    overlay.content = content
    overlay.onDismiss = onDismiss
    androidx.compose.runtime.DisposableEffect(overlay) {
        stack.overlays += overlay
        onDispose { overlay.shown = false }
    }
}

/** Whether omanote has a layer open in [stack] (a dialog, sheet or menu), or the composer: Escape closes it before an open link. */
fun layerOpen(stack: OverlayStack): Boolean = OpenLayers.composer || stack.layerOpen()

/** The part of the window omanote's overlays may use, in window pixels; null means the whole window. */
val LocalOverlayArea = androidx.compose.runtime.compositionLocalOf<androidx.compose.ui.unit.IntRect?> { null }

/**
 * omanote's own pane: [content], then its overlays (dialogs, menus) drawn inside it, clipped to it.
 * With a page open beside omanote, no overlay crosses onto the page. The content itself isn't
 * clipped: its scene and frame run on under the page's card (AppShell's reach), which covers the rest.
 */
@Composable
fun OverlayArea(stack: OverlayStack = remember { OverlayStack() }, content: @Composable () -> Unit) {
    var area by remember { androidx.compose.runtime.mutableStateOf<androidx.compose.ui.unit.IntRect?>(null) }
    androidx.compose.foundation.layout.Box(
        Modifier.fillMaxSize().onGloballyPositioned { c ->
            val b = c.boundsInWindow()
            area = androidx.compose.ui.unit.IntRect(b.left.toInt(), b.top.toInt(), b.right.toInt(), b.bottom.toInt())
        }.pointerInput(Unit) {
            // Every press, seen first and left for whatever it lands on: a menu it opens starts here.
            awaitPointerEventScope {
                while (true) {
                    val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                    if (e.type == androidx.compose.ui.input.pointer.PointerEventType.Press) {
                        val origin = area?.let { androidx.compose.ui.geometry.Offset(it.left.toFloat(), it.top.toFloat()) } ?: androidx.compose.ui.geometry.Offset.Zero
                        e.changes.firstOrNull()?.let { PointerAnchor.at = origin + it.position }
                    }
                }
            }
        },
    ) {
        androidx.compose.runtime.CompositionLocalProvider(LocalOverlayArea provides area, LocalOverlayStack provides stack) {
            content()
            androidx.compose.foundation.layout.Box(Modifier.fillMaxSize().clipToBounds()) { MenuHost() }
        }
    }
}

/** Draws the window's overlays (dialogs, then menus) over everything; the desktop window puts this at its root. */
@Composable
fun MenuHost() {
    val overlays = LocalOverlayStack.current.overlays
    for (overlay in overlays.toList()) androidx.compose.runtime.key(overlay.id) {
        val state = remember { androidx.compose.animation.core.MutableTransitionState(false) }
        state.targetState = overlay.shown
        androidx.compose.animation.AnimatedVisibility(
            state,
            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(if (overlay.menu) 120 else 180)),
            // Closing: it fades where it is. The layer holds the dim as well as the card, so a drop
            // here slid the whole dimmed window down with it.
            exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(if (overlay.menu) 110 else 150)),
        ) {
            val locals = overlay.locals
            val body: @Composable () -> Unit = {
                // Escape (the back gesture) closes a dialog layer; a menu's popup handles its own keys.
                if (!overlay.menu) androidx.activity.compose.BackHandler(enabled = overlay.shown) { overlay.onDismiss() }
                androidx.compose.foundation.layout.Box(Modifier.fillMaxSize()) { overlay.content() }
            }
            if (locals != null) androidx.compose.runtime.CompositionLocalProvider(locals) { body() } else body()
        }
        if (!overlay.shown && state.isIdle && !state.currentState) androidx.compose.runtime.SideEffect { overlays.remove(overlay) }
    }
}

@Composable
actual fun WindowLayer(onDismissRequest: () -> Unit, content: @Composable () -> Unit) = rememberOverlay(menu = false, onDismissRequest, content)

@Composable
actual fun AnchoredMenu(label: String, onDismiss: () -> Unit, width: androidx.compose.ui.unit.Dp, content: @Composable () -> Unit) {
    val at = remember { PointerAnchor.at }
    rememberOverlay(menu = true, onDismiss) { MenuPopup(label, at, onDismiss, width, content) }
}

@Composable
private fun MenuPopup(label: String, at: androidx.compose.ui.geometry.Offset, onDismiss: () -> Unit, width: androidx.compose.ui.unit.Dp, content: @Composable () -> Unit) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val pane = LocalOverlayArea.current
    val position = object : androidx.compose.ui.window.PopupPositionProvider {
        override fun calculatePosition(anchorBounds: androidx.compose.ui.unit.IntRect, windowSize: androidx.compose.ui.unit.IntSize, layoutDirection: androidx.compose.ui.unit.LayoutDirection, popupContentSize: androidx.compose.ui.unit.IntSize): androidx.compose.ui.unit.IntOffset {
            // At the click, kept inside omanote's pane (the window, when no page is open beside it):
            // flipped left or up where it would run off.
            val area = pane ?: androidx.compose.ui.unit.IntRect(0, 0, windowSize.width, windowSize.height)
            val x0 = if (at.isSpecified) at.x.toInt() else area.left + (area.width - popupContentSize.width) / 2
            val y0 = if (at.isSpecified) at.y.toInt() else area.top + (area.height - popupContentSize.height) / 2
            val x = if (x0 + popupContentSize.width > area.right) (x0 - popupContentSize.width).coerceAtLeast(area.left) else x0
            val y = if (y0 + popupContentSize.height > area.bottom) (area.bottom - popupContentSize.height).coerceAtLeast(area.top) else y0
            return androidx.compose.ui.unit.IntOffset(x, y)
        }
    }
    androidx.compose.ui.window.Popup(
        popupPositionProvider = position,
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.PopupProperties(focusable = true),
        onKeyEvent = { e -> if (e.key == androidx.compose.ui.input.key.Key.Escape && e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown) { onDismiss(); true } else false },
    ) {
        com.iambishistha.omanote.ui.theme.OverlayColors {
            val c = com.iambishistha.omanote.ui.theme.Omanote.colors
            val shape = androidx.compose.foundation.shape.RoundedCornerShape(14.dp)
            androidx.compose.foundation.layout.Column(
                Modifier
                    .then(if (width.isSpecified) Modifier.width(width) else Modifier.width(240.dp))
                    .shadow(16.dp, shape)
                    .clip(shape)
                    .background(c.surfaceRaised)
                    .border(1.dp, c.line, shape)
                    .padding(vertical = 6.dp)
                    .semantics { paneTitle = label },
            ) { content() }
        }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
actual fun sidewaysButton(event: androidx.compose.ui.input.pointer.PointerEvent): Int = when {
    event.type != androidx.compose.ui.input.pointer.PointerEventType.Press -> 0
    event.button == androidx.compose.ui.input.pointer.PointerButton.Back -> -1
    event.button == androidx.compose.ui.input.pointer.PointerButton.Forward -> 1
    else -> 0
}

actual fun androidx.compose.ui.Modifier.resizeCursor(): androidx.compose.ui.Modifier =
    pointerHoverIcon(androidx.compose.ui.input.pointer.PointerIcon(java.awt.Cursor(java.awt.Cursor.E_RESIZE_CURSOR)))
