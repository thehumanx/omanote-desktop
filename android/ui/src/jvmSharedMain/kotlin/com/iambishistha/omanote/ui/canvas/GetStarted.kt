package com.iambishistha.omanote.ui.canvas

import android.content.SharedPreferences
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.ui.composer.DraftMode
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.scene.reducedMotion
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.SurfaceRadius
import com.iambishistha.omanote.ui.todo.TodoCheckmark
import com.iambishistha.omanote.ui.todo.onFirstLine
import com.iambishistha.omanote.domain.Bookmark
import com.iambishistha.omanote.domain.BookmarkCategory
import com.iambishistha.omanote.domain.Note
import com.iambishistha.omanote.domain.Todo
import com.iambishistha.omanote.system.share.isShareFolder
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine

/** Where a new person is on the Get started list (spec 2026-11-17-android-craft-pass-design, §1). */
/** [ready]: the real data has been looked at once, so the ticks are true; until then the list doesn't show. */
data class GetStartedState(val shared: Boolean, val todo: Boolean, val note: Boolean, val dismissed: Boolean, val ready: Boolean = false) {
    val allDone: Boolean get() = shared && todo && note
    val visible: Boolean get() = ready && !dismissed && !allDone
}

/**
 * The Get started list's ticks, kept on this phone beside the tour and tip flags. Each tick latches:
 * deleting the first todo later doesn't untick it. The share receiver marks "shared" itself, so a
 * link shared while the app is closed is ticked when it opens.
 */
class GetStartedStore(private val prefs: SharedPreferences) {
    private val _state = MutableStateFlow(read())
    val state: StateFlow<GetStartedState> = _state

    /** Written at once: the share screen finishes right after, and its process may not live to flush. */
    fun markShared() = set(SHARED, now = true)
    fun markTodo() = set(TODO)
    fun markNote() = set(NOTE)
    fun dismiss() = set(DISMISSED)

    /**
     * Ticks todo and note from the real repositories (never the practice canvas's), and once, for an
     * install that had them before this list existed, "shared" from a bookmark in a share folder.
     */
    suspend fun follow(todos: Flow<List<Todo>>, notes: Flow<List<Note>>, bookmarks: Flow<List<Bookmark>>, categories: Flow<List<BookmarkCategory>>) {
        combine(todos, notes, bookmarks, categories) { t, n, b, c -> Quad(t.isNotEmpty(), n.isNotEmpty(), b, c) }.collect { (anyTodo, anyNote, b, c) ->
            if (anyTodo) markTodo()
            if (anyNote) markNote()
            // With no share sheet (desktop), saving any link is the step.
            if (!com.iambishistha.omanote.platform.receivesShares && b.isNotEmpty()) markShared()
            if (!prefs.getBoolean(SEEDED, false)) {
                val shareFolders = c.filter { isShareFolder(it.name) }.map { it.id }.toSet()
                if (b.any { it.categoryId in shareFolders }) markShared()
                prefs.edit().putBoolean(SEEDED, true).apply()
                _state.value = read()
            }
        }
    }

    private data class Quad(val todo: Boolean, val note: Boolean, val bookmarks: List<Bookmark>, val categories: List<BookmarkCategory>)

    /** Write and publish together: ticks come from the IO scope (the repositories, a share) and Main (×). */
    @Synchronized
    private fun set(key: String, now: Boolean = false) {
        if (prefs.getBoolean(key, false)) return
        val edit = prefs.edit().putBoolean(key, true)
        if (now) edit.commit() else edit.apply()
        _state.value = read()
    }

    private fun read() = GetStartedState(prefs.getBoolean(SHARED, false), prefs.getBoolean(TODO, false), prefs.getBoolean(NOTE, false), prefs.getBoolean(DISMISSED, false), prefs.getBoolean(SEEDED, false))

    private companion object {
        const val SHARED = "getStarted.shared"
        const val TODO = "getStarted.todo"
        const val NOTE = "getStarted.note"
        const val DISMISSED = "getStarted.dismissed"
        const val SEEDED = "getStarted.seeded"
    }
}

/** How long "You're set" shows before the list folds away. */
private const val SET_MILLIS = 1600L

/**
 * The Get started section on today's canvas, built like Updates: a capital label with a rule and a ×,
 * then a card with one row per thing to try. Rows tick themselves (the todo circle's own tick);
 * tapping an unticked todo or note row opens the composer on that kind. The link row has no
 * composer, so its how-to always shows. Once all three are ticked the label says "You're set" for a
 * moment, then the section folds away; a list already done when the canvas opens never shows.
 */
@Composable
fun GetStartedSection(state: GetStartedState, onOpen: (DraftMode) -> Unit, onDismiss: () -> Unit, onShowing: (Boolean) -> Unit = {}, onHowToShare: (() -> Unit)? = null) {
    val c = Omanote.colors
    val still = reducedMotion()
    // Whether the list was already done when it first became ready: an install that had done all
    // three before this list existed (or before the first look at its data) never sees it.
    var doneAtStart by remember { mutableStateOf<Boolean?>(null) }
    if (state.ready && doneAtStart == null) doneAtStart = state.allDone
    var finishing by remember { mutableStateOf(false) }
    LaunchedEffect(state.allDone, doneAtStart) {
        if (state.allDone && doneAtStart == false) { finishing = true; kotlinx.coroutines.delay(SET_MILLIS); finishing = false }
    }
    val show = state.ready && !state.dismissed && (!state.allDone || finishing)
    androidx.compose.runtime.SideEffect { onShowing(show) }
    AnimatedVisibility(show, exit = if (still) ExitTransition.None else shrinkVertically() + fadeOut()) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(if (state.allDone) "YOU'RE SET" else "GET STARTED", color = if (state.allDone) c.ink else c.inkFaint, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                Box(Modifier.weight(1f).height(1.dp).background(c.line))
                if (!state.allDone) Box(
                    Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).clickable(role = Role.Button, onClick = onDismiss).semantics { contentDescription = "Hide Get started" },
                    contentAlignment = Alignment.Center,
                ) { Icon(Phosphor.X, null, tint = c.inkFaint, modifier = Modifier.size(14.dp)) }
            }
            val shape = RoundedCornerShape(SurfaceRadius)
            Column(Modifier.fillMaxWidth().clip(shape).background(c.surface).border(1.dp, c.line, shape)) {
                // Tapping it opens the guide's how-to (the step itself happens in another app).
                if (com.iambishistha.omanote.platform.receivesShares) {
                    GetStartedRow("Save a link from another app", "In Instagram or YouTube, tap Share (or Share via…), then choose omanote.", state.shared, onClick = onHowToShare)
                } else {
                    // A computer has no share sheet: a link is pasted into the composer as a bookmark.
                    GetStartedRow("Save a link", "Copy a link, then press + and choose Bookmark.", state.shared, onClick = { onOpen(DraftMode.BOOKMARK) })
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                GetStartedRow("Add your first todo", null, state.todo, onClick = { onOpen(DraftMode.TODO) })
                Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                GetStartedRow("Write a note", null, state.note, onClick = { onOpen(DraftMode.NOTE) })
            }
        }
    }
}

@Composable
private fun GetStartedRow(title: String, how: String?, done: Boolean, onClick: (() -> Unit)?) {
    val c = Omanote.colors
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (onClick != null && !done) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .semantics(mergeDescendants = true) { contentDescription = if (done) "$title, done" else "$title, not done yet" }
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Centred on the title's first line, as a todo row's circle is.
        val firstLine = com.iambishistha.omanote.ui.todo.rememberFirstLine()
        TodoCheckmark(done, onClick = null, modifier = onFirstLine(15.sp, firstLine))
        Column(Modifier.weight(1f).alignBy(androidx.compose.ui.layout.FirstBaseline)) {
            Text(title, color = if (done) c.inkFaint else c.ink, fontSize = 15.sp, textDecoration = if (done) TextDecoration.LineThrough else null, onTextLayout = firstLine.onTextLayout)
            if (how != null && !done) Text(how, Modifier.padding(top = 2.dp), color = c.inkMuted, fontSize = 13.sp, lineHeight = 18.sp)
        }
    }
}
