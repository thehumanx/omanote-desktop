package com.iambishistha.omanote.desktop

import androidx.compose.runtime.Composable
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.unit.Density
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Runnable
import java.util.concurrent.ConcurrentLinkedQueue
import kotlin.coroutines.CoroutineContext

/**
 * A scene drawn off screen, all of it on Swing's thread: laying out, drawing and effects. ImageComposeScene
 * alone runs effects on whichever background thread wakes them, and Compose's own timer tidies its list of
 * what's where on Swing's thread; either one during a draw elsewhere breaks it ("LayoutNode … not found in
 * RectList"). In the app, Nucleus runs that timer's work after each frame instead.
 */
@OptIn(ExperimentalComposeUiApi::class)
class TestScene private constructor(private val queue: Queue, private val scene: ImageComposeScene) {
    constructor(width: Int, height: Int, density: Density, content: @Composable () -> Unit) : this(Queue(), width, height, density, content)
    private constructor(queue: Queue, width: Int, height: Int, density: Density, content: @Composable () -> Unit) :
        this(queue, onSwing { ImageComposeScene(width, height, density, queue, content) })

    fun render(nanos: Long): org.jetbrains.skia.Image = onSwing {
        queue.run()
        scene.render(nanos).also { queue.run() }
    }

    fun sendPointerEvent(
        eventType: PointerEventType,
        position: Offset,
        type: PointerType = PointerType.Mouse,
        buttons: PointerButtons? = null,
        button: PointerButton? = null,
    ) = onSwing { scene.sendPointerEvent(eventType, position, type = type, buttons = buttons, button = button) }

    fun close() = onSwing {
        scene.close()
        queue.run()
    }

    /** What waits for the next [render]. */
    private class Queue : CoroutineDispatcher() {
        private val waiting = ConcurrentLinkedQueue<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) { waiting += block }
        fun run() { while (true) (waiting.poll() ?: return).run() }
    }
}

/** Runs [block] on Swing's thread and waits for it; what it throws is thrown here. */
private fun <T> onSwing(block: () -> T): T {
    var result: Result<T>? = null
    javax.swing.SwingUtilities.invokeAndWait { result = runCatching(block) }
    return result!!.getOrThrow()
}
