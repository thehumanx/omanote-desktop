package com.iambishistha.omanote.ui.canvas

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import com.iambishistha.omanote.domain.EventEntry
import com.iambishistha.omanote.ui.events.EventEditorSheet
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.Radius
import com.iambishistha.omanote.ui.components.GestureRow
import com.iambishistha.omanote.ui.components.RowMenuEntry

/**
 * CanvasEventBlock on a phone: the time badge and the label; a long press opens the editor in the
 * drawer, and delete takes it off with undo. An event a completed todo made is read-only.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CanvasEventBlock(event: EventEntry, onSave: (EventEntry, String, String, String?) -> Unit, onDelete: (EventEntry) -> Unit) {
    var editing by remember { mutableStateOf(false) }
    val readOnly = event.sourceType == "todo_completed"
    GestureRow(
        onDelete = if (readOnly) null else ({ onDelete(event) }),
        menu = if (readOnly) emptyList() else listOf(
            RowMenuEntry("Edit", Phosphor.PencilSimple) { editing = true },
            RowMenuEntry("Delete", Phosphor.Trash, destructive = true) { onDelete(event) },
        ),
        modifier = Modifier.fillMaxWidth().testTag("event-row"),
        // A "todo completed" event has no actions; a tap shows it read-only.
        onClick = if (readOnly) ({ editing = true }) else null,
    ) { EventRow(event) }
    if (editing) {
        EventEditorSheet(
            event,
            onSave = { label, time, notes -> onSave(event, label, time, notes); editing = false },
            onDelete = { onDelete(event); editing = false },
            onClose = { editing = false },
        )
    }
}
