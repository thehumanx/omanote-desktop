package com.iambishistha.omanote.desktop

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.unit.Density
import com.iambishistha.omanote.platform.OverlayArea
import com.iambishistha.omanote.platform.OverlayStack
import com.iambishistha.omanote.ui.composer.ComposerSheet
import com.iambishistha.omanote.ui.composer.DraftMode
import com.iambishistha.omanote.ui.theme.OmanoteTheme
import kotlinx.coroutines.runBlocking
import java.io.File

/**
 * Java loads and compiles code the first time it runs, so the first time the composer opened its
 * animation stalled for a few hundred milliseconds, then ran smooth every time after. This draws the
 * composer once, offscreen, in each of its kinds with a key typed, on throwaway data in [dir] (deleted
 * after) and in its own overlay pane, so the window's first one is as smooth as the rest. Returns
 * whether it ran; it never throws.
 */
@OptIn(androidx.compose.ui.InternalComposeUiApi::class)
fun warmUp(dir: File): Boolean = runCatching {
    val graph = desktopGraph(dir)
    try {
        val scene = ImageComposeScene(480, 720, Density(1f)) {
            OmanoteTheme(dark = false) {
                OverlayArea(OverlayStack()) {
                    ComposerSheet(graph.composerModel, emptyList(), dateKey = "2026-01-01", onClose = {})
                }
            }
        }
        try {
            var t = 0L
            fun frames(n: Int) = repeat(n) { scene.render(t); t += 16_666_667L }
            for (mode in listOf(DraftMode.TODO, DraftMode.EVENT, DraftMode.BOOKMARK, DraftMode.NOTE)) {
                graph.composerModel.switchMode(mode)
                frames(12)
                scene.sendKeyEvent(KeyEvent(Key.A, KeyEventType.KeyDown, codePoint = 'a'.code))
                frames(4)
            }
        } finally {
            scene.close()
        }
    } finally {
        runBlocking { shutdown(graph) }
        dir.deleteRecursively()
    }
    true
}.getOrDefault(false)

/** [warmUp] on a background thread at low priority, a moment after the window opens. */
fun warmUpInBackground() {
    Thread({
        Thread.sleep(1_500)
        warmUp(java.nio.file.Files.createTempDirectory("omanote-warmup").toFile())
    }, "omanote-warmup").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }.start()
}
