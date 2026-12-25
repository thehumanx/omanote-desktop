package com.iambishistha.omanote.platform

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.awtTransferable
import java.awt.datatransfer.DataFlavor
import java.awt.datatransfer.Transferable
import java.io.File

/** The files listed in a drag or on the clipboard, folders too; none for text, a picture or a web link. */
fun filesIn(from: Transferable?): List<String> = runCatching {
    if (from == null || !from.isDataFlavorSupported(DataFlavor.javaFileListFlavor)) emptyList()
    else (from.getTransferData(DataFlavor.javaFileListFlavor) as List<*>).filterIsInstance<File>().map { it.path }
}.getOrDefault(emptyList())

@OptIn(ExperimentalFoundationApi::class, ExperimentalComposeUiApi::class)
@Composable
actual fun Modifier.fileDropTarget(onHover: (Int?) -> Unit, onDrop: (List<String>) -> Unit): Modifier {
    val hover by rememberUpdatedState(onHover)
    val drop by rememberUpdatedState(onDrop)
    val target = remember {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) = hover(filesIn(event.awtTransferable).size)
            override fun onExited(event: DragAndDropEvent) = hover(null)
            override fun onEnded(event: DragAndDropEvent) = hover(null)
            override fun onDrop(event: DragAndDropEvent): Boolean {
                val files = filesIn(event.awtTransferable)
                hover(null)
                if (files.isNotEmpty()) drop(files)
                return files.isNotEmpty()
            }
        }
    }
    return dragAndDropTarget(shouldStartDragAndDrop = { e -> runCatching { e.awtTransferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor) }.getOrDefault(false) }, target = target)
}
