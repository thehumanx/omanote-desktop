package com.iambishistha.omanote.ui.composer

import com.iambishistha.omanote.ui.hints.hintAnchor
import com.iambishistha.omanote.ui.todo.onFirstLine
import androidx.compose.ui.layout.onPlaced
import androidx.compose.foundation.layout.ime
import com.iambishistha.omanote.ui.theme.frosted
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.animation.animateContentSize
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.domain.TodoFolder
import com.iambishistha.omanote.ui.components.FolderIconView
import com.iambishistha.omanote.ui.components.Sheet
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.Omanote
import androidx.compose.foundation.clickable
import com.iambishistha.omanote.editor.ui.BlockEditor
import com.iambishistha.omanote.domain.hasMeaningfulNoteInput
import com.iambishistha.omanote.domain.NoteFolder
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.semantics.selected
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import com.iambishistha.omanote.ui.todo.MenuItem
import com.iambishistha.omanote.ui.todo.TodoCheckmark
import com.iambishistha.omanote.ui.todo.rememberNotificationPermissionRequest
import kotlinx.coroutines.launch

/**
 * The "+" composer in todo mode (ComposerSheet + CanvasDraftBlock): checklist lines, the
 * folder they go in, and the active line's repeat. Enter saves; Shift+Enter (hardware
 * keyboard) adds a line; Backspace on an empty line removes it.
 */
@Composable
fun ComposerSheet(
    model: ComposerModel,
    folders: List<TodoFolder>,
    dateKey: String,
    onClose: () -> Unit,
    noteFolders: List<NoteFolder> = emptyList(),
    /** "Create new page" made a page: open it. */
    onOpenPage: (String) -> Unit = {},
    /** The folders each kind can save into (todo folders, note folders, bookmark categories). */
    choices: (DraftMode) -> List<FolderChoice> = { emptyList() },
    /** False hides "New page" (the walkthrough's practice composer, where a page has nowhere to open). */
    allowPages: Boolean = true,
) {
    com.iambishistha.omanote.platform.RecomposeProbe("ComposerSheet")
    val c = Omanote.colors
    val scope = rememberCoroutineScope()
    val requestNotifications = rememberNotificationPermissionRequest()
    var active by remember { mutableIntStateOf(0) }
    val focus = remember { mutableMapOf<String, FocusRequester>() }
    var focusLine by remember { mutableStateOf<String?>(model.lines.first().id) }
    // The composer is a folder card: its tab is the folder, and tapping it picks another.
    var picking by remember { mutableStateOf(false) }
    LaunchedEffect(model.mode) { picking = false }
    var error by remember { mutableStateOf<String?>(null) }
    val previews = com.iambishistha.omanote.ui.components.LocalLinkPreviews.current

    // The composer's tip: the folder tab (the walkthrough teaches the kinds).
    val hints = com.iambishistha.omanote.ui.hints.LocalHints.current
    val tipOwner = remember { Any() }
    androidx.compose.runtime.DisposableEffect(hints) {
        hints?.offer(com.iambishistha.omanote.ui.hints.HintId.FOLDER_TAB, tipOwner)
        onDispose { hints?.withdraw(com.iambishistha.omanote.ui.hints.HintId.FOLDER_TAB, tipOwner); hints?.withdraw(com.iambishistha.omanote.ui.hints.HintId.LONG_NOTE, tipOwner) }
    }
    // A note running past six lines: point at "New page" (spec: in-the-moment tips).
    val longNote = model.mode == DraftMode.NOTE && com.iambishistha.omanote.ui.hints.isLongNote(model.noteBody())
    LaunchedEffect(longNote, hints) { if (longNote) hints?.offer(com.iambishistha.omanote.ui.hints.HintId.LONG_NOTE, tipOwner) else hints?.withdraw(com.iambishistha.omanote.ui.hints.HintId.LONG_NOTE, tipOwner) }
    LaunchedEffect(picking) { if (picking) hints?.done(com.iambishistha.omanote.ui.hints.HintId.FOLDER_TAB) }

    // On the practice canvas a save ends step 2, reported before the composer closes (so the close isn't read as "left unsaved").
    val tour = com.iambishistha.omanote.ui.tour.LocalTour.current
    fun saved() { tour?.report(com.iambishistha.omanote.ui.tour.TourEvent.ItemSaved); onClose() }

    // Any failure (a refused name, a full disk) shows under the field; the draft keeps what wasn't saved.
    fun attempt(block: suspend () -> Unit) {
        scope.launch {
            try {
                block()
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = com.iambishistha.omanote.ui.components.friendlyError(e)
            }
        }
    }

    fun save() {
        when (model.mode) {
            DraftMode.EVENT -> attempt { if (model.commitEvents(dateKey) > 0) saved() }
            DraftMode.BOOKMARK -> attempt { model.commitBookmark(dateKey)?.let { previews?.fillBookmark(it); saved() } }
            DraftMode.NOTE -> attempt { if (model.commitNote(dateKey, noteFolders) != null) saved() }
            DraftMode.TODO -> {
                val hasReminder = model.lines.any { model.parsed(it).dueTime != null }
                attempt {
                    if (model.commit(dateKey, folders) > 0) {
                        requestNotifications(hasReminder)
                        saved()
                    }
                }
            }
        }
    }

    // Opening focuses the kind's field (a frame or two after it's built, so keep asking).
    // Switching kind keeps the keyboard as it was. If it was up, the new kind's field takes focus
    // the moment it's placed, in the same frame the old field leaves: focusing it a frame later let
    // Android drop the keyboard with the old field and raise it again, a visible bounce (the note
    // editor already took focus that way, which is why notes never bounced). If you had put the
    // keyboard away, nothing takes focus and it stays away.
    val bookmarkFocus = remember { FocusRequester() }
    val noteFocus = remember { mutableStateOf<(() -> Boolean)?>(null) }
    val imeUp = LocalKeyboardUp.current ?: (androidx.compose.foundation.layout.WindowInsets.Companion.ime.getBottom(androidx.compose.ui.platform.LocalDensity.current) > 0)
    var arriving by remember { mutableStateOf<DraftMode?>(null) }
    LaunchedEffect(arriving) {
        if (arriving != DraftMode.NOTE) return@LaunchedEffect
        repeat(6) {
            if (noteFocus.value?.invoke() == true) { arriving = null; return@LaunchedEffect }
            androidx.compose.runtime.withFrameNanos { }
        }
        arriving = null
    }
    LaunchedEffect(Unit) {
        repeat(6) {
            androidx.compose.runtime.withFrameNanos { }
            val ok = when (model.mode) {
                DraftMode.TODO -> runCatching { focus[model.lines.last().id]!!.requestFocus() }.isSuccess
                DraftMode.EVENT -> runCatching { focus[model.eventLines.last().id]!!.requestFocus() }.isSuccess
                DraftMode.BOOKMARK -> runCatching { bookmarkFocus.requestFocus() }.isSuccess
                DraftMode.NOTE -> noteFocus.value?.invoke() == true
            }
            if (ok) return@LaunchedEffect
        }
    }
    LaunchedEffect(focusLine) {
        focusLine?.let { id -> runCatching { focus[id]?.requestFocus() } }
        focusLine = null
    }

    val folderChoices = choices(model.mode)
    val current = model.folderValue().trim().let { value ->
        folderChoices.firstOrNull { it.value.equals(value, ignoreCase = true) }
            ?: FolderChoice(value, value.ifEmpty { if (model.mode == DraftMode.BOOKMARK) "Saved" else "No folder" })
    }
    ComposerPanel(
        onDismiss = onClose,
        onSave = ::save,
        canSave = model.canSave,
        onNewPage = if (!allowPages) null else ({
            hints?.done(com.iambishistha.omanote.ui.hints.HintId.LONG_NOTE)
            scope.launch {
                val page = model.createPage(dateKey)
                onClose()
                onOpenPage(page.id)
            }
        }),
        header = { Box(Modifier) { ModeSwitcher(model.mode) { next -> arriving = if (imeUp) next else null; model.switchMode(next) } } },
        hintsBlocked = picking,
        tab = {
            if (model.mode == DraftMode.EVENT) ComposerFolderTab(FolderChoice("", "Events"), picking = false, fixed = true) {}
            else Box(Modifier.hintAnchor(com.iambishistha.omanote.ui.hints.HintId.FOLDER_TAB)) { ComposerFolderTab(current, picking, fixed = false) { picking = !picking } }
        },
        border = if (model.mode == DraftMode.EVENT) null else folderCardBorder(current),
    ) {
        if (picking && model.mode != DraftMode.EVENT) {
            FolderStack(folderChoices, current, model.recentFolders[model.mode].orEmpty()) { value -> model.pickFolder(value); picking = false }
            return@ComposerPanel
        }
        if (model.mode == DraftMode.BOOKMARK) {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ComposerField(model.bookmarkUrl, { model.bookmarkUrl = it.replace("\n", "") }, "Paste a link", "Link", onDone = ::save, modifier = Modifier.focusRequester(bookmarkFocus).focusOnArrival(arriving == DraftMode.BOOKMARK, bookmarkFocus) { arriving = null })
                error?.let { Text(it, color = c.dangerInk, fontSize = 12.sp) }
            }
            return@ComposerPanel
        }
        if (model.mode == DraftMode.EVENT) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                model.eventLines.forEachIndexed { index, line ->
                    val requester = focus.getOrPut(line.id) { FocusRequester() }
                    SuggestingComposerField(
                        line,
                        onNewline = ::save,
                        onPaste = { text -> focusLine = model.eventLines[model.pasteLines(index, text, model.eventLines)].id },
                        placeholder = if (index == 0) "What happened?" else "",
                        "Event line",
                        onDone = ::save,
                        modifier = Modifier.focusRequester(requester).focusOnArrival(arriving == DraftMode.EVENT && line.id == model.eventLines.last().id, requester) { arriving = null }.onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when {
                                event.key == Key.Enter && event.isShiftPressed -> {
                                    model.eventLines.add(index + 1, DraftLine())
                                    focusLine = model.eventLines[index + 1].id
                                    true
                                }
                                event.key == Key.Backspace && line.text.isEmpty() && index > 0 -> {
                                    model.eventLines.removeAt(index)
                                    focusLine = model.eventLines[index - 1].id
                                    true
                                }
                                else -> false
                            }
                        },
                    )
                }
            }
            return@ComposerPanel
        }
        if (model.mode == DraftMode.NOTE) {
            Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 20.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BlockEditor(model.noteState, { model.noteState = it }, scrollable = false, contentPadding = 4.dp, placeholder = "Write a note", focusHandle = { noteFocus.value = it })
                // Checked once typing pauses, not on every key: reading a date out of the text took
                // a seventh of the UI thread's time while typing.
                var looksLikeTodo by remember { mutableStateOf(false) }
                LaunchedEffect(model.noteState) {
                    kotlinx.coroutines.delay(TODO_OFFER_PAUSE_MS)
                    looksLikeTodo = model.noteLooksLikeTodo
                }
                if (looksLikeTodo) {
                    Row(Modifier.padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("This has a date or time.", color = c.inkMuted, fontSize = 13.sp)
                        com.iambishistha.omanote.ui.components.OButton("Make it a todo", { model.switchMode(DraftMode.TODO) }, variant = com.iambishistha.omanote.ui.components.ButtonVariant.Soft)
                    }
                }
                error?.let { Text(it, color = c.dangerInk, fontSize = 12.sp) }
            }
            return@ComposerPanel
        }
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 20.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            model.lines.forEachIndexed { index, line ->
                val requester = focus.getOrPut(line.id) { FocusRequester() }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                    TodoCheckmark(checked = false, onClick = null, modifier = onFirstLine(15.sp))
                    Column(Modifier.weight(1f).alignBy(androidx.compose.ui.layout.FirstBaseline)) {
                        Box {
                        BasicTextField(
                            value = line.value,
                            onValueChange = { next ->
                                // A soft keyboard's Enter arrives as one newline added to the text: it saves,
                                // like the web's Enter. More than that is a paste: a list becomes one line per item.
                                val enter = next.text.count { it == '\n' } == 1 && next.text.replace("\n", "") == line.text
                                if (enter) {
                                    line.text = next.text.replace("\n", "")
                                    save()
                                } else if (next.text.contains('\n')) {
                                    model.pasteLines(index, next.text)
                                } else {
                                    line.value = next
                                }
                            },
                            visualTransformation = com.iambishistha.omanote.ui.components.rememberHashtagHighlight(),
                            textStyle = TextStyle(color = c.ink, fontSize = 15.sp, lineHeight = 24.sp, fontFamily = androidx.compose.material3.MaterialTheme.typography.bodyLarge.fontFamily),
                            cursorBrush = SolidColor(c.ink),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { save() }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(requester)
                                .focusOnArrival(arriving == DraftMode.TODO && line.id == model.lines.last().id, requester) { arriving = null }
                                .onFocusChanged { if (it.isFocused) active = index }
                                .onPreviewKeyEvent { event ->
                                    if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                                    when {
                                        event.key == Key.Enter && event.isShiftPressed -> {
                                            val next = model.addLineAfter(index)
                                            focusLine = model.lines[next].id
                                            true
                                        }
                                        event.key == Key.Backspace && line.text.isEmpty() -> {
                                            val previous = model.removeEmptyLine(index)
                                            if (previous != null) focusLine = model.lines[previous].id
                                            previous != null
                                        }
                                        else -> false
                                    }
                                }
                                .semantics { contentDescription = "Todo line" },
                            decorationBox = { inner ->
                                Box {
                                    if (line.text.isEmpty() && index == 0) Text(TODO_PLACEHOLDER, color = c.inkFaint, fontSize = 15.sp, lineHeight = 24.sp)
                                    inner()
                                }
                            },
                        )
                        if (active == index) com.iambishistha.omanote.ui.components.TextSuggestions(line.value) { line.value = it }
                        }
                    }
                }
            }
            error?.let { Text(it, Modifier.padding(start = 38.dp), color = c.dangerInk, fontSize = 12.sp) }
            val activeLine = model.lines.getOrNull(active) ?: model.lines.first()
            val recurrence = activeLine.text.trim().takeIf { it.isNotEmpty() }?.let { model.parsed(activeLine).recurrence }
            if (recurrence != null) {
                Row(Modifier.padding(start = 38.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Phosphor.Repeat, contentDescription = null, tint = c.inkMuted, modifier = Modifier.size(12.dp))
                    Text(recurrence.description, color = c.inkMuted, fontSize = 12.sp)
                }
            }
        }
    }
}

/** Focuses this field the moment it's first placed, while [arriving] (a kind switch with the keyboard up). */
private fun Modifier.focusOnArrival(arriving: Boolean, requester: FocusRequester, done: () -> Unit): Modifier =
    if (!arriving) this else onPlaced { if (runCatching { requester.requestFocus() }.isSuccess) done() }

/** Whether the keyboard is up, for tests (which have none); null reads the window's insets. */
internal val LocalKeyboardUp = androidx.compose.runtime.compositionLocalOf<Boolean?> { null }

/**
 * The mobile artifact-type switcher (DraftModeSwitcher) in omanote chrome: the kinds as icons in a
 * sunken track, the chosen one opening to show its name under the chrome bead, which glides from
 * kind to kind on one ease ([ChromeIconSwitch]).
 */
@Composable
private fun ModeSwitcher(mode: DraftMode, onPick: (DraftMode) -> Unit) {
    com.iambishistha.omanote.ui.components.ChromeIconSwitch(
        items = DraftMode.entries.map { option ->
            com.iambishistha.omanote.ui.components.ChromeSegment(
                option.name,
                label = option.label.replaceFirstChar { it.uppercase() },
                icon = when (option) {
                    DraftMode.NOTE -> Phosphor.FileText
                    DraftMode.TODO -> Phosphor.CheckSquare
                    DraftMode.EVENT -> Phosphor.CalendarDots
                    DraftMode.BOOKMARK -> Phosphor.BookmarkSimple
                },
                description = "Switch to ${option.label}",
            )
        },
        activeKey = mode.name,
        onChange = { onPick(DraftMode.valueOf(it)) },
        label = "Kind of item",
        height = 36.dp,
    )
}


/** An event line: a composer line with hashtags highlighted and the `#`/`:` pickers. */
@Composable
private fun SuggestingComposerField(line: DraftLine, onNewline: () -> Unit, onPaste: (String) -> Unit, placeholder: String, label: String, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val c = Omanote.colors
    var focused by remember { mutableStateOf(false) }
    Box {
        BasicTextField(
            value = line.value,
            onValueChange = { next ->
                // Enter arrives as one added newline and saves; more than that is a pasted list, one event per item.
                val enter = next.text.count { it == '\n' } == 1 && next.text.replace("\n", "") == line.text
                when {
                    enter -> { line.text = next.text.replace("\n", ""); onNewline() }
                    next.text.contains('\n') -> onPaste(next.text)
                    else -> line.value = next
                }
            },
            textStyle = TextStyle(color = c.ink, fontSize = 15.sp, lineHeight = 24.sp, fontFamily = androidx.compose.material3.MaterialTheme.typography.bodyLarge.fontFamily),
            cursorBrush = SolidColor(c.ink),
            visualTransformation = com.iambishistha.omanote.ui.components.rememberHashtagHighlight(),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = modifier.fillMaxWidth().onFocusChanged { focused = it.isFocused }.semantics { contentDescription = label },
            decorationBox = { inner ->
                Box {
                    if (line.text.isEmpty() && placeholder.isNotEmpty()) Text(placeholder, color = c.inkFaint, fontSize = 15.sp, lineHeight = 24.sp)
                    inner()
                }
            },
        )
        if (focused) com.iambishistha.omanote.ui.components.TextSuggestions(line.value) { line.value = it }
    }
}

/** One plain composer line: Enter saves (the web's Enter), a placeholder when empty. */
@Composable
internal fun ComposerField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    label: String,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
    faint: Boolean = false,
) {
    val c = Omanote.colors
    BasicTextField(
        value = value,
        onValueChange = onChange,
        textStyle = TextStyle(color = if (faint) c.inkFaint else c.ink, fontSize = 15.sp, lineHeight = 24.sp, fontFamily = androidx.compose.material3.MaterialTheme.typography.bodyLarge.fontFamily),
        cursorBrush = SolidColor(c.ink),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { onDone() }),
        modifier = modifier.fillMaxWidth().semantics { contentDescription = label },
        decorationBox = { inner ->
            Box {
                if (value.isEmpty() && placeholder.isNotEmpty()) Text(placeholder, color = c.inkFaint, fontSize = 15.sp, lineHeight = 24.sp)
                inner()
            }
        },
    )
}

/** The todo field's example: it shows that a date and time can just be typed (TodoPlaceholderTest checks it parses). */
internal const val TODO_PLACEHOLDER = "Pay bill at 5pm tomorrow"

/** How long typing has to pause before the note is checked for a date (the "Make it a todo" offer). */
private const val TODO_OFFER_PAUSE_MS = 300L
