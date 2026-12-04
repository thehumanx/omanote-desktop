package com.iambishistha.omanote.platform

import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.fillMaxSize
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
            client.newCall(Request.Builder().url(model).build()).execute().use { r -> if (r.isSuccessful) r.body?.bytes() else null }
        } else File(model).takeIf { it.isFile }?.readBytes()
        else -> null
    } ?: return null
    return org.jetbrains.skia.Image.makeFromEncoded(bytes).toComposeImageBitmap()
}

@Composable
actual fun RemoteImage(model: Any?, contentDescription: String?, modifier: Modifier, contentScale: ContentScale, onError: (() -> Unit)?) {
    val key = when (model) { is File -> model.absolutePath; null -> ""; else -> model.toString() }
    val image by produceState(images[key], key) {
        if (value != null || model == null || key in failed) return@produceState
        value = withContext(Dispatchers.IO) { runCatching { load(model) }.getOrNull() }?.also { images[key] = it }
        if (value == null) failed += key
    }
    val bitmap = image
    if (bitmap != null) Image(bitmap, contentDescription = contentDescription, modifier = modifier, contentScale = contentScale)
    else if (model == null || key in failed) LaunchedEffect(key) { onError?.invoke() }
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
private class Overlay(val id: Long, val menu: Boolean) {
    var shown by androidx.compose.runtime.mutableStateOf(true)
    var locals by androidx.compose.runtime.mutableStateOf<androidx.compose.runtime.CompositionLocalContext?>(null)
    var content by androidx.compose.runtime.mutableStateOf<@Composable () -> Unit>({})
    var onDismiss: () -> Unit = {}
}

private val overlays = androidx.compose.runtime.mutableStateListOf<Overlay>()
private var nextOverlay = 0L

/**
 * Keeps an overlay in [MenuHost] while its caller shows it, with the theme and settings of where it
 * was opened. A menu declared inside a row of buttons takes no room there (it would shift them).
 */
@Composable
private fun rememberOverlay(menu: Boolean, onDismiss: () -> Unit, content: @Composable () -> Unit) {
    val locals = androidx.compose.runtime.currentCompositionLocalContext
    val overlay = remember { Overlay(nextOverlay++, menu) }
    overlay.locals = locals
    overlay.content = content
    overlay.onDismiss = onDismiss
    androidx.compose.runtime.DisposableEffect(overlay) {
        overlays += overlay
        onDispose { overlay.shown = false }
    }
}

/** Draws the window's overlays (dialogs, then menus) over everything; the desktop window puts this at its root. */
@Composable
fun MenuHost() {
    for (overlay in overlays.toList()) androidx.compose.runtime.key(overlay.id) {
        val state = remember { androidx.compose.animation.core.MutableTransitionState(false) }
        state.targetState = overlay.shown
        androidx.compose.animation.AnimatedVisibility(
            state,
            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(if (overlay.menu) 120 else 180)),
            // Closing: it fades and drops a little (a menu just fades), as the phone's windows leave.
            exit = if (overlay.menu) androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(110))
            else androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(200)) +
                androidx.compose.animation.slideOutVertically(androidx.compose.animation.core.tween(220)) { it / 8 },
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
    val position = object : androidx.compose.ui.window.PopupPositionProvider {
        override fun calculatePosition(anchorBounds: androidx.compose.ui.unit.IntRect, windowSize: androidx.compose.ui.unit.IntSize, layoutDirection: androidx.compose.ui.unit.LayoutDirection, popupContentSize: androidx.compose.ui.unit.IntSize): androidx.compose.ui.unit.IntOffset {
            // At the click, kept inside the window: flipped left or up where it would run off.
            val x0 = if (at.isSpecified) at.x.toInt() else (windowSize.width - popupContentSize.width) / 2
            val y0 = if (at.isSpecified) at.y.toInt() else (windowSize.height - popupContentSize.height) / 2
            val x = if (x0 + popupContentSize.width > windowSize.width) (x0 - popupContentSize.width).coerceAtLeast(0) else x0
            val y = if (y0 + popupContentSize.height > windowSize.height) (windowSize.height - popupContentSize.height).coerceAtLeast(0) else y0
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
