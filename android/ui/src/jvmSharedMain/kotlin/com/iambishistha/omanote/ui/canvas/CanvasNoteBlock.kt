package com.iambishistha.omanote.ui.canvas

import androidx.compose.foundation.ExperimentalFoundationApi
import com.iambishistha.omanote.ui.components.AttachmentLinkPreview
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.domain.Note
import com.iambishistha.omanote.domain.normalizeLegacyNoteBodyForTiptap
import com.iambishistha.omanote.editor.ui.BlockEditor
import com.iambishistha.omanote.ui.components.RichTextPreview
import androidx.compose.foundation.verticalScroll
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.notes.noteEditorState
import com.iambishistha.omanote.ui.notes.noteMarkdown
import com.iambishistha.omanote.ui.theme.Radius
import com.iambishistha.omanote.ui.components.GestureRow
import com.iambishistha.omanote.ui.components.RowMenuEntry

/**
 * CanvasNoteBlock on a phone: the note's rich body; a long press opens it in the edit drawer
 * (MobileEditDrawer), which saves on Save or when dismissed with a change.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CanvasNoteBlock(note: Note, onSave: (Note, String) -> Unit, onDelete: (Note) -> Unit, onEditingChange: (Boolean) -> Unit = {}) {
    var editing by remember { mutableStateOf(false) }
    GestureRow(
        onDelete = { onDelete(note) },
        menu = listOf(
            RowMenuEntry("Edit", Phosphor.PencilSimple) { editing = true; onEditingChange(true) },
            RowMenuEntry("Delete", Phosphor.Trash, destructive = true) { onDelete(note) },
        ),
        modifier = Modifier.fillMaxWidth(),
        // A double-click (double tap) edits; on a computer a drag selects the words.
        onDoubleClick = { editing = true; onEditingChange(true) },
        selectableText = true,
    ) {
        androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().padding(start = 12.dp, end = 4.dp, top = 4.dp, bottom = 4.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
            RichTextPreview(normalizeLegacyNoteBodyForTiptap(note.body), style = com.iambishistha.omanote.editor.ui.noteBodyStyle(), blankGap = com.iambishistha.omanote.editor.ui.NoteText.blockGap)
            AttachmentLinkPreview(listOf(note.body))
        }
    }
    if (editing) {
        var state by remember { mutableStateOf(noteEditorState(note.body)) }
        val finish = { save: Boolean ->
            if (save) onSave(note, state.noteMarkdown())
            editing = false
            onEditingChange(false)
        }
        // As the composer's note mode: the folder as a (fixed) tab; closing keeps the edit.
        com.iambishistha.omanote.ui.composer.EditorPanel(
            title = "Edit note",
            folder = com.iambishistha.omanote.ui.composer.FolderChoice(note.folderName.orEmpty(), note.folderName?.takeIf { it.isNotBlank() } ?: "No folder"),
            onDismiss = { finish(true) },
            onSave = { finish(true) },
            canSave = state.noteMarkdown().isNotEmpty(),
            onDelete = { finish(false); onDelete(note) },
        ) {
            androidx.compose.foundation.layout.Column(Modifier.weight(1f, fill = false).verticalScroll(androidx.compose.foundation.rememberScrollState()).padding(start = 12.dp, end = 20.dp, bottom = 20.dp)) {
                BlockEditor(state, { state = it }, scrollable = false, contentPadding = 4.dp, placeholder = "Write a note")
            }
        }
    }
}
