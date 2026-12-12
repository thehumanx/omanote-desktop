package com.iambishistha.omanote.platform

import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

// The few things the shared screens need from the platform they run on (spec
// 2026-11-27-shared-ui-desktop-parity-design.md §2). Android's actuals are what the app did before
// the move; the desktop's are in desktopMain.

/** The app's bundled files: the guide, the changelog, the emoji table. */
fun interface AssetSource {
    fun open(path: String): java.io.InputStream
}

@Composable
expect fun rememberAssets(): AssetSource

/** An image from a URL or a local file (bookmark thumbnails, favicons, page pictures). */
@Composable
expect fun RemoteImage(
    model: Any?,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Fit,
    onError: (() -> Unit)? = null,
)

/** A full-screen dialog's properties: edge to edge on Android, so the sheet can sit on the keyboard. */
expect fun edgeToEdgeDialogProperties(): DialogProperties

/**
 * Inside a full-screen dialog: lets the system bars and keyboard through to its content (Android),
 * and dims behind it by [dimBehind] when given.
 */
@Composable
expect fun EdgeToEdgeDialogWindow(dimBehind: Float? = null)

/** True while the device saves power (Android's battery saver): frosted glass goes opaque. */
@Composable
expect fun rememberPowerSave(): Boolean

/** Whether [codePoint] is an emoji (Unicode's Emoji property). */
expect fun isEmojiCodePoint(codePoint: Int): Boolean

/** Identifies the window a composable is in (an Android View; the desktop's one window). */
@Composable
expect fun currentWindowKey(): Any

/** Whether a surface can blur what's behind it (Android 12+; the desktop always). */
expect val canBlurBehind: Boolean

/** The sideways-resize pointer over a divider (the desktop); nothing where there's no pointer. */
expect fun androidx.compose.ui.Modifier.resizeCursor(): androidx.compose.ui.Modifier

/**
 * Opens the system's photo picker. [onPicked] gets the picked image's bytes and type, or null when
 * it couldn't be read (over [maxBytes], or unreadable); a cancelled pick calls nothing.
 */
@Composable
expect fun rememberImagePicker(maxBytes: Long, onPicked: (Pair<ByteArray, String>?) -> Unit): () -> Unit

/** Runs [action] when the app goes to the background (Android's onStop); the desktop has none. */
@Composable
expect fun OnAppBackground(action: () -> Unit)

/** Asks where to save a new file ([mime]); [onCreated] gets a way to open it for writing. Returns: ask, with a suggested name. */
@Composable
expect fun rememberCreateFile(mime: String, onCreated: (open: () -> java.io.OutputStream?) -> Unit): (suggestedName: String) -> Unit

/** Asks for a file to open; [onOpened] gets a way to read it. Returns: ask, with the types to offer. */
@Composable
expect fun rememberOpenFile(onOpened: (open: () -> java.io.InputStream?) -> Unit): (mimeTypes: Array<String>) -> Unit

/** Whether other apps can share into omanote here (Android's share sheet; not on desktop). */
expect val receivesShares: Boolean

/**
 * A computer with a mouse and a keyboard (the desktop app) rather than a touch phone: menus open
 * where you clicked, right-click opens a row's actions, and the words say "click".
 */
expect val isDesktop: Boolean

/** The phone's words or the computer's, for text that names a gesture or the device ("Tap"/"Click"). */
fun forDevice(phone: String, desktop: String): String = if (isDesktop) desktop else phone

/** Where the pointer last went down, in the window (desktop): a menu opens there. */
object PointerAnchor {
    var at by androidx.compose.runtime.mutableStateOf(androidx.compose.ui.geometry.Offset.Unspecified)
}

/** Layers of the app's own open right now, for the desktop window's Escape (which closes them before an open link). */
object OpenLayers {
    @Volatile var composer: Boolean = false
}

/**
 * A menu at [PointerAnchor] (the desktop's in place of the phone's drawers): its [sections] of rows,
 * closed by a click outside or Escape. Not used on the phone.
 */
@Composable
expect fun AnchoredMenu(label: String, onDismiss: () -> Unit, width: androidx.compose.ui.unit.Dp = androidx.compose.ui.unit.Dp.Unspecified, content: @Composable () -> Unit)

/** Right-click (the desktop's secondary button) runs [action]: a row's long-press menu, by mouse. */
fun Modifier.onSecondaryClick(action: () -> Unit): Modifier = this.then(
    Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                if (e.type == androidx.compose.ui.input.pointer.PointerEventType.Press && e.buttons.isSecondaryPressed) {
                    e.changes.forEach { it.consume() }
                    action()
                }
            }
        }
    },
)

/** The desktop window's keyboard shortcuts, answered by the app's shell while it shows (see AppShell). */
object KeyShortcuts {
    var handler: ((androidx.compose.ui.input.key.KeyEvent) -> Boolean)? = null
}

/**
 * A full-window layer in place of a dialog window (desktop): drawn by the window's overlay host,
 * which animates it in and out (a window-less layer would otherwise vanish on closing).
 */
@Composable
expect fun WindowLayer(onDismissRequest: () -> Unit, content: @Composable () -> Unit)

/**
 * A press of the mouse's Back (-1) or Forward (+1) button, else 0. On Linux (X11, XWayland) Java
 * reports a touchpad's sideways scroll as these buttons. Always 0 on the phone.
 */
expect fun sidewaysButton(event: androidx.compose.ui.input.pointer.PointerEvent): Int
