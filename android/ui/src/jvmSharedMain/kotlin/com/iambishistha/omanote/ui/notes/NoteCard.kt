package com.iambishistha.omanote.ui.notes

import androidx.compose.foundation.clickable
import com.iambishistha.omanote.ui.components.AttachmentLinkPreview
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.domain.Note
import com.iambishistha.omanote.domain.noteFirstLine
import com.iambishistha.omanote.domain.normalizeLegacyNoteBodyForTiptap
import com.iambishistha.omanote.ui.components.RichTextPreview
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.Radius
import com.iambishistha.omanote.ui.components.GestureRow
import com.iambishistha.omanote.ui.components.RowMenuEntry

/** cards.tsx's NoteCard, surface="list": the rich body, tap to edit, a delete button in the corner. */
@Composable
fun NoteCard(note: Note, onEdit: (Note) -> Unit, onDelete: ((Note) -> Unit)?, modifier: Modifier = Modifier) {
    com.iambishistha.omanote.platform.RecomposeProbe("NoteCard")
    GestureRow(
        onDelete = onDelete?.let { { it(note) } },
        menu = buildList {
            add(RowMenuEntry("Edit", Phosphor.PencilSimple) { onEdit(note) })
            onDelete?.let { add(RowMenuEntry("Delete", Phosphor.Trash, destructive = true) { it(note) }) }
        },
        modifier = modifier
            .fillMaxWidth()
            .testTag("note-row")
            .semantics { contentDescription = noteFirstLine(note) },
        // A computer: a double-click edits, so a drag can select the words. A phone: a tap edits.
        onClick = if (com.iambishistha.omanote.platform.isDesktop) null else ({ onEdit(note) }),
        onDoubleClick = if (com.iambishistha.omanote.platform.isDesktop) ({ onEdit(note) }) else null,
        selectableText = true,
    ) {
        androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
            RichTextPreview(normalizeLegacyNoteBodyForTiptap(note.body), style = com.iambishistha.omanote.editor.ui.noteBodyStyle(), blankGap = com.iambishistha.omanote.editor.ui.NoteText.blockGap)
            AttachmentLinkPreview(listOf(note.body))
        }
    }
}
