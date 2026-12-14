package com.iambishistha.omanote.ui.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.domain.normalizeLegacyNoteBodyForTiptap
import com.iambishistha.omanote.editor.markdown.NoteMarkdown
import com.iambishistha.omanote.editor.model.Caret
import com.iambishistha.omanote.editor.model.EditorState
import com.iambishistha.omanote.editor.model.Schema
import com.iambishistha.omanote.editor.model.richText
import com.iambishistha.omanote.editor.ui.BlockEditor
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.Omanote

/** A note body as editor state, with the caret at the end (autofocus "end"). */
fun noteEditorState(body: String): EditorState {
    val state = EditorState.open(Schema.NOTE, NoteMarkdown.toBlocks(normalizeLegacyNoteBodyForTiptap(body)))
    val last = state.blocks.lastOrNull() ?: return state
    return state.withCaret(Caret(last.id, last.richText?.text?.length ?: 0))
}

fun EditorState.noteMarkdown(): String = NoteMarkdown.toMarkdown(blocks).trim()

/**
 * NoteInlineEditor, layout "canvas", for an existing note: the note editor with the phone's
 * round Cancel and Save buttons, and no folder picker (editing must not move a note).
 */
@Composable
fun NoteInlineEditor(initialBody: String, onAutosave: (String) -> Unit, modifier: Modifier = Modifier, onChange: (String) -> Unit = {}) {
    com.iambishistha.omanote.platform.RecomposeProbe("NoteInlineEditor")
    var state by remember { mutableStateOf(noteEditorState(initialBody)) }
    // No Save or Cancel: the note saves itself a moment after typing stops, and again when you
    // leave it (back, or a tap outside it).
    val body = state.noteMarkdown()
    androidx.compose.runtime.LaunchedEffect(body) {
        if (body == initialBody) return@LaunchedEffect
        kotlinx.coroutines.delay(AUTOSAVE_MS)
        onAutosave(body)
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BlockEditor(state, { state = it; onChange(it.noteMarkdown()) }, scrollable = false, contentPadding = 4.dp, placeholder = "Write a note")
    }
}

/** How long typing must pause before a note saves itself. */
private const val AUTOSAVE_MS = 900L

