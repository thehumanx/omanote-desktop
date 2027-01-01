package com.iambishistha.omanote.ui.composer

import com.iambishistha.omanote.platform.typing
import com.iambishistha.omanote.ui.components.suggestionKeys
import com.iambishistha.omanote.ui.components.tagBackgrounds
import com.iambishistha.omanote.editor.model.selectAllRange

import com.iambishistha.omanote.ui.todo.onFirstLine
import androidx.compose.ui.layout.onPlaced
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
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
import com.iambishistha.omanote.ui.components.edgeDissolve
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.placeholder
import com.iambishistha.omanote.editor.ui.BlockEditor
import com.iambishistha.omanote.domain.NoteFolder
import androidx.compose.foundation.layout.height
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
    /** The folders each kind can save into (todo folders, note folders, bookmark categories). */
    choices: (DraftMode) -> List<FolderChoice> = { emptyList() },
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
    LaunchedEffect(model) { model.keepDraft() }
    var error by remember { mutableStateOf<String?>(null) }
    // The kind whose field takes the cursor the moment it's placed.
    var arriving by remember { mutableStateOf<DraftMode?>(null) }
    val previews = com.iambishistha.omanote.ui.components.LocalLinkPreviews.current

    // The composer's tip: the folder tab (the walkthrough teaches the kinds).
    val hints = com.iambishistha.omanote.ui.hints.LocalHints.current
    val tipOwner = remember { Any() }
    androidx.compose.runtime.DisposableEffect(hints) {
        hints?.offer(com.iambishistha.omanote.ui.hints.HintId.FOLDER_TAB, tipOwner)
        onDispose { hints?.withdraw(com.iambishistha.omanote.ui.hints.HintId.FOLDER_TAB, tipOwner) }
    }
    LaunchedEffect(picking) { if (picking) hints?.done(com.iambishistha.omanote.ui.hints.HintId.FOLDER_TAB) }

    // On the practice canvas a save ends step 2, reported before the composer closes (so the close isn't read as "left unsaved").
    val tour = com.iambishistha.omanote.ui.tour.LocalTour.current
    // It stays open for the next one, unless it was opened for a single thing: the walkthrough's step,
    // or a time picked in the week.
    val onceOnly = remember { tour != null || model.slot != null }
    fun saved() {
        tour?.report(com.iambishistha.omanote.ui.tour.TourEvent.ItemSaved)
        // The emptied field takes the cursor in the same frame, so the keyboard stays up.
        if (onceOnly) onClose() else { error = null; arriving = model.mode }
    }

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
    LaunchedEffect(arriving) {
        if (arriving != DraftMode.NOTE) return@LaunchedEffect
        repeat(6) {
            if (noteFocus.value?.invoke() == true) { arriving = null; return@LaunchedEffect }
            androidx.compose.runtime.withFrameNanos { }
        }
        arriving = null
    }
    val closing = LocalComposerLeaving.current != null
    LaunchedEffect(closing) {
        if (closing) return@LaunchedEffect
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
    // "/" then a kind's name as the whole draft: a list of the other kinds (the web's slash menu).
    val slashKeys = com.iambishistha.omanote.ui.components.rememberSuggestionKeys()
    val slashQuery = if (picking) null else model.slashQuery
    val slashKinds = slashQuery?.let { model.slashKinds(it) }.orEmpty()
    val slashMenu: @Composable () -> Unit = {
        com.iambishistha.omanote.ui.components.KeyedMenu(
            slashQuery?.let { "/$it" },
            slashKinds.map { com.iambishistha.omanote.ui.components.MenuRow(it.label.replaceFirstChar { ch -> ch.uppercase() }, kindIcon(it)) },
            slashKeys,
        ) { i -> slashKinds[i].let { kind -> arriving = kind; model.pickKind(kind) } }
    }
    ComposerDock(
        tab = if (model.mode == DraftMode.EVENT) ComposerTab(FolderChoice("", "Events"), fixed = true) else ComposerTab(current, fixed = false),
        onTab = { picking = !picking },
        onDismiss = onClose,
        onSave = ::save,
        canSave = model.canSave,
        kinds = { ModeSwitcher(model.mode) { next -> arriving = if (imeUp) next else null; model.switchMode(next) } },
        folders = if (!picking || model.mode == DraftMode.EVENT) null else { { FolderStack(folderChoices, current, model.recentFolders[model.mode].orEmpty()) { value -> model.pickFolder(value); picking = false; if (imeUp) arriving = model.mode } } },
        onTapBody = {
            picking = false
            when (model.mode) {
                // A note: the cursor at the end of its text, as a click below a note does in Notion.
                DraftMode.NOTE -> model.noteState.selectAllRange()?.focus?.let { end ->
                    scope.launch {
                        // Through null first: the editor moves the field's cursor only when the caret changes.
                        model.noteState = model.noteState.withCaret(null)
                        androidx.compose.runtime.withFrameNanos { }
                        model.noteState = model.noteState.withCaret(end)
                    }
                } ?: noteFocus.value?.invoke()
                DraftMode.TODO -> runCatching { focus[model.lines.last().id]!!.requestFocus() }
                DraftMode.EVENT -> runCatching { focus[model.eventLines.last().id]!!.requestFocus() }
                DraftMode.BOOKMARK -> runCatching { bookmarkFocus.requestFocus() }
            }
        },
    ) {
        if (model.mode == DraftMode.BOOKMARK) {
            Column(Modifier.suggestionKeys(slashKeys).padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                ComposerField(model.bookmarkUrl, { model.bookmarkUrl = it.replace("\n", "") }, "Paste a link", "Link", onDone = ::save, modifier = Modifier.focusRequester(bookmarkFocus).focusOnArrival(arriving == DraftMode.BOOKMARK, bookmarkFocus) { arriving = null })
                if (slashQuery != null) slashMenu()
                error?.let { Text(it, color = c.dangerInk, fontSize = 12.sp) }
            }
            return@ComposerDock
        }
        if (model.mode == DraftMode.EVENT) {
            Column(Modifier.weight(1f, fill = false).suggestionKeys(slashKeys).fadingScroll().padding(start = 18.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                model.eventLines.forEachIndexed { index, line ->
                    val requester = focus.getOrPut(line.id) { FocusRequester() }
                    SuggestingComposerField(
                        line,
                        onNewline = ::save,
                        onPaste = { text -> focusLine = model.eventLines[model.pasteLines(index, text, model.eventLines)].id },
                        placeholder = if (index == 0) "What happened?" else "",
                        onStart = model::startEvents,
                        label = "Event line",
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
                if (slashQuery != null) slashMenu()
            }
            return@ComposerDock
        }
        if (model.mode == DraftMode.NOTE) {
            Column(Modifier.weight(1f, fill = false).suggestionKeys(slashKeys).fadingScroll().padding(start = 14.dp, end = 4.dp, top = 11.dp, bottom = 11.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BlockEditor(model.noteState, { model.noteState = it }, scrollable = false, contentPadding = 4.dp, placeholder = "Write a note", focusHandle = { noteFocus.value = it }, onLinkIntoEmpty = { url -> model.pasteLinkAsBookmark(url).also { if (it) arriving = DraftMode.BOOKMARK } })
                if (slashQuery != null) slashMenu()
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
                        com.iambishistha.omanote.ui.components.OButton("Make it a todo", { model.makeTodo() }, variant = com.iambishistha.omanote.ui.components.ButtonVariant.Soft)
                    }
                }
                error?.let { Text(it, color = c.dangerInk, fontSize = 12.sp) }
            }
            return@ComposerDock
        }
        Column(Modifier.weight(1f, fill = false).suggestionKeys(slashKeys).fadingScroll().padding(start = 12.dp, end = 8.dp, top = 12.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            model.lines.forEachIndexed { index, line ->
                val requester = focus.getOrPut(line.id) { FocusRequester() }
                val lineKeys = com.iambishistha.omanote.ui.components.rememberSuggestionKeys()
                val lineTags = com.iambishistha.omanote.ui.components.rememberTagLayout()
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                    val firstLine = com.iambishistha.omanote.ui.todo.rememberFirstLine()
                    TodoCheckmark(checked = false, onClick = null, modifier = onFirstLine(15.sp, firstLine))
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
                            onTextLayout = { firstLine.onTextLayout(it); lineTags.onLayout(it) },
                            cursorBrush = SolidColor(c.ink),
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { save() }),
                            modifier = Modifier.typing()
                                .suggestionKeys(lineKeys)
                                .tagBackgrounds(lineTags)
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
                                    if (line.text.isEmpty() && index == 0) Text(TODO_PLACEHOLDER, color = c.placeholder, fontSize = 15.sp, lineHeight = 24.sp)
                                    inner()
                                }
                            },
                        )
                        if (active == index) com.iambishistha.omanote.ui.components.TextSuggestions(line.value, lineKeys) { line.value = it }
                        }
                    }
                }
            }
            if (slashQuery != null) Box(Modifier.padding(start = 30.dp)) { slashMenu() }
            error?.let { Text(it, Modifier.padding(start = 38.dp), color = c.dangerInk, fontSize = 12.sp) }
            val activeLine = model.lines.getOrNull(active) ?: model.lines.first()
            // Opened from the week: the day and time it goes to, following what's typed ("at 5", "tomorrow").
            model.slot?.let { slot ->
                val plan = model.parsed(activeLine).takeIf { it.title.isNotBlank() }
                val day = plan?.dueDateKey ?: slot.day
                val time = if (plan != null) plan.dueTime else slot.time
                WhenRow(com.iambishistha.omanote.ui.events.formatDateLabel(day, todayKey = "") + (time?.let { ", " + com.iambishistha.omanote.ui.events.formatTodoDueTime(it) } ?: ""))
            }
            if (model.slot == null) model.readWhen(activeLine, dateKey)?.let { WhenRow(it) }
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

/** Scrolls once the box is as tall as it gets, its text fading at whichever edge has more beyond it (the space under the last line doesn't count). */
@Composable
private fun Modifier.fadingScroll(): Modifier {
    val scroll = rememberScrollState()
    val reach = with(androidx.compose.ui.platform.LocalDensity.current) { 24.dp.toPx() }
    val more = scroll.maxValue in 1 until Int.MAX_VALUE
    return this
        .then(if (more) Modifier.edgeDissolve(24.dp, 24.dp, topReach = { scroll.value / reach }, bottomReach = { (scroll.maxValue - scroll.value - reach / 2) / reach }) else Modifier)
        .verticalScroll(scroll)
}

/** The day and time a todo goes to, under its text. */
@Composable
private fun WhenRow(text: String) {
    val c = Omanote.colors
    Row(Modifier.padding(start = 38.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Phosphor.CalendarDots, contentDescription = null, tint = c.inkMuted, modifier = Modifier.size(12.dp))
        Text(text, color = c.inkMuted, fontSize = 12.sp)
    }
}

private fun kindIcon(mode: DraftMode) = when (mode) {
    DraftMode.NOTE -> Phosphor.FileText
    DraftMode.TODO -> Phosphor.CheckSquare
    DraftMode.EVENT -> Phosphor.CalendarDots
    DraftMode.BOOKMARK -> Phosphor.BookmarkSimple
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
                icon = kindIcon(option),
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
private fun SuggestingComposerField(line: DraftLine, onNewline: () -> Unit, onPaste: (String) -> Unit, placeholder: String, label: String, onDone: () -> Unit, modifier: Modifier = Modifier, onStart: () -> Unit = {}) {
    val c = Omanote.colors
    var focused by remember { mutableStateOf(false) }
    val keys = com.iambishistha.omanote.ui.components.rememberSuggestionKeys()
    val tags = com.iambishistha.omanote.ui.components.rememberTagLayout()
    Box {
        BasicTextField(
            value = line.value,
            onValueChange = { next ->
                if (line.text.isBlank()) onStart()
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
            onTextLayout = tags.onLayout,
            modifier = Modifier.typing().suggestionKeys(keys).tagBackgrounds(tags).then(modifier).fillMaxWidth().onFocusChanged { focused = it.isFocused }.semantics { contentDescription = label },
            decorationBox = { inner ->
                Box {
                    if (line.text.isEmpty() && placeholder.isNotEmpty()) Text(placeholder, color = c.placeholder, fontSize = 15.sp, lineHeight = 24.sp)
                    inner()
                }
            },
        )
        if (focused) com.iambishistha.omanote.ui.components.TextSuggestions(line.value, keys) { line.value = it }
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
        modifier = Modifier.typing().then(modifier).fillMaxWidth().semantics { contentDescription = label },
        decorationBox = { inner ->
            Box {
                if (value.isEmpty() && placeholder.isNotEmpty()) Text(placeholder, color = c.placeholder, fontSize = 15.sp, lineHeight = 24.sp)
                inner()
            }
        },
    )
}

/** The todo field's example: it shows that a date and time can just be typed (TodoPlaceholderTest checks it parses). */
internal const val TODO_PLACEHOLDER = "Pay bill at 5pm tomorrow"

/** How long typing has to pause before the note is checked for a date (the "Make it a todo" offer). */
private const val TODO_OFFER_PAUSE_MS = 300L
