package com.iambishistha.omanote.ui.notes

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.data.note.NoteActions
import com.iambishistha.omanote.domain.Note
import com.iambishistha.omanote.domain.normalizeLegacyNoteBodyForTiptap
import com.iambishistha.omanote.editor.markdown.NoteMarkdown
import com.iambishistha.omanote.editor.model.Caret
import com.iambishistha.omanote.editor.model.EditorState
import com.iambishistha.omanote.editor.model.Schema
import com.iambishistha.omanote.editor.model.richText
import com.iambishistha.omanote.editor.ui.BlockEditor
import com.iambishistha.omanote.ui.components.friendlyError
import com.iambishistha.omanote.ui.components.isActionFailure
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/** A note body as editor state, with the caret at the end (autofocus "end"). */
fun noteEditorState(body: String): EditorState {
    val state = EditorState.open(Schema.NOTE, NoteMarkdown.toBlocks(normalizeLegacyNoteBodyForTiptap(body)))
    val last = state.blocks.lastOrNull() ?: return state
    return state.withCaret(Caret(last.id, last.richText?.text?.length ?: 0))
}

fun EditorState.noteMarkdown(): String = NoteMarkdown.toMarkdown(blocks).trimEnd().trimStart('\n')

/** An existing note open in an editor: its text, and what still has to be saved. */
class NoteEditing(body: String) {
    var state by mutableStateOf(noteEditorState(body))

    /** The note's stored body when it was opened or last saved. */
    private var base = body

    /** The editor's text at that point: it can differ from [base] in markdown's details, which isn't an edit. */
    private var saved = state.noteMarkdown()

    /** Hashes of what this editor stored: the database reports them back late, and they aren't someone else's edit. */
    private val written = mutableSetOf<Int>()
    private val saving = Mutex()

    /** How many places show this editor. */
    internal var shown = 0

    /** Over the limit as stored: only one written before there was a limit, or on an older app. */
    internal val tooLong get() = com.iambishistha.omanote.domain.isTooLong(base)

    /** The text a save couldn't store, and the body it's based on. */
    internal fun unsaved() = com.iambishistha.omanote.ui.components.UnsavedText.NoteText(state.noteMarkdown(), base)

    /** Text an earlier run of the app couldn't save: it's in the editor again, still to be saved. */
    internal fun bringBack(kept: com.iambishistha.omanote.ui.components.UnsavedText.NoteText) {
        base = kept.basedOn
        saved = noteEditorState(kept.basedOn).noteMarkdown()
        state = noteEditorState(kept.text)
    }

    /** Drops what isn't saved: the note is being deleted. */
    fun discard() { saved = state.noteMarkdown() }

    /** The stored body changed. Another device's edit is shown, unless something here isn't saved yet. */
    fun adopt(body: String) {
        if (body == base || body.hashCode() in written || saving.isLocked || state.noteMarkdown() != saved) return
        state = noteEditorState(body)
        written.clear()
        base = body
        saved = state.noteMarkdown()
    }

    /**
     * Calls [write] with the text and the body it's based on, if there's an edit that isn't saved.
     * An emptied note isn't. When [write] throws, the text still counts as unsaved.
     */
    suspend fun save(write: suspend (body: String, basedOn: String) -> Unit) = saving.withLock {
        val text = state.noteMarkdown()
        if (text == saved || text.isEmpty()) return@withLock
        write(text, base)
        written += text.hashCode()
        base = text
        saved = text
    }
}

/** The notes open in an editor. One whose save failed stays here, so its text is there when it's opened again. */
class NoteEdits(private val actions: NoteActions?, private val scope: CoroutineScope, private val onError: (String) -> Unit = {}, private val onTooLong: () -> Unit = {}, private val kept: com.iambishistha.omanote.ui.components.UnsavedText? = null) {
    private val open = ConcurrentHashMap<String, NoteEditing>()

    fun of(note: Note): NoteEditing = open.getOrPut(note.id) { NoteEditing(note.body).also { e -> kept?.note(note.id)?.let(e::bringBack) } }

    /** On screen: kept until it's saved and gone from every place that shows it. */
    fun show(id: String, editing: NoteEditing) {
        if (editing.shown++ == 0 && editing.tooLong) onTooLong()
        open[id] = editing
    }

    /** Saves what isn't saved yet, then says whether everything typed is stored. */
    fun save(id: String, editing: NoteEditing, then: (Boolean) -> Unit = {}) = scope.launch {
        val failure = trySave(id, editing)
        if (failure != null) onError(failure) else if (editing.shown == 0) open.remove(id, editing)
        then(failure == null)
    }

    fun discard(id: String, editing: NoteEditing) {
        editing.discard()
        kept?.dropNote(id)
        open.remove(id, editing)
    }

    /** For quitting, which doesn't wait for [scope]. Returns why something couldn't be saved, or null. */
    suspend fun saveAll(): String? = open.entries.mapNotNull { (id, editing) -> trySave(id, editing) }.firstOrNull()

    private suspend fun trySave(id: String, editing: NoteEditing): String? = try {
        editing.save { body, basedOn -> actions?.saveBody(id, body, basedOn) }
        kept?.dropNote(id)
        null
    } catch (e: Exception) {
        if (!isActionFailure(e)) throw e
        kept?.let { withContext(Dispatchers.IO) { it.keepNote(id, editing.unsaved()) } }
        friendlyError(e)
    }
}

/**
 * [note]'s editor: takes in an edit that syncs in, and saves when it leaves the screen, whatever
 * took it away, and when the app goes to the background.
 */
@Composable
fun rememberNoteEditing(note: Note, edits: NoteEdits): NoteEditing {
    val editing = remember(note.id) { edits.of(note) }
    LaunchedEffect(editing, note.body) { editing.adopt(note.body) }
    com.iambishistha.omanote.platform.OnAppBackground { edits.save(note.id, editing) }
    DisposableEffect(editing) {
        val id = note.id
        edits.show(id, editing)
        onDispose { editing.shown--; edits.save(id, editing) }
    }
    return editing
}

/**
 * An existing note, edited in its folder. No Save or Cancel: the note saves itself a moment after
 * typing stops, and when the editor goes away for any reason (back, a tap outside it, scrolled off,
 * the app going to the background).
 */
@Composable
fun NoteInlineEditor(note: Note, edits: NoteEdits, modifier: Modifier = Modifier) {
    com.iambishistha.omanote.platform.RecomposeProbe("NoteInlineEditor")
    val editing = rememberNoteEditing(note, edits)
    val body = editing.state.noteMarkdown()
    LaunchedEffect(body) {
        kotlinx.coroutines.delay(AUTOSAVE_MS)
        edits.save(note.id, editing)
    }
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BlockEditor(editing.state, { editing.state = it }, scrollable = false, contentPadding = 4.dp, placeholder = "Write a note")
    }
}

/** How long typing must pause before a note saves itself. */
private const val AUTOSAVE_MS = 900L
