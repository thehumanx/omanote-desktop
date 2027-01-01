package com.iambishistha.omanote.ui.composer

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.iambishistha.omanote.data.todo.NewTodo
import com.iambishistha.omanote.data.todo.TodoActions
import com.iambishistha.omanote.editor.model.richText
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.ParsedRecurrence
import com.iambishistha.omanote.domain.TodoDraft
import com.iambishistha.omanote.domain.TodoFolder
import com.iambishistha.omanote.domain.materializeReminderFields
import com.iambishistha.omanote.domain.parseTodoDraftInput
import com.iambishistha.omanote.domain.randomId
import com.iambishistha.omanote.data.note.NewNote
import com.iambishistha.omanote.data.bookmark.BookmarkActions
import com.iambishistha.omanote.data.bookmark.NewBookmark
import com.iambishistha.omanote.data.event.EventActions
import com.iambishistha.omanote.data.event.NewEvent
import com.iambishistha.omanote.domain.Bookmark
import com.iambishistha.omanote.domain.EventDraft
import com.iambishistha.omanote.domain.normalizeLinkUrl
import com.iambishistha.omanote.domain.parseEventDraftInput
import com.iambishistha.omanote.data.note.NoteActions
import com.iambishistha.omanote.domain.Note
import kotlinx.coroutines.flow.collectLatest
import com.iambishistha.omanote.domain.NoteFolder
import com.iambishistha.omanote.domain.hasMeaningfulNoteInput
import com.iambishistha.omanote.domain.isUncategorizedFolderName
import com.iambishistha.omanote.domain.resolveNoteFolderByName
import com.iambishistha.omanote.ui.notes.noteEditorState
import com.iambishistha.omanote.ui.notes.noteMarkdown

class DraftLine(val id: String = randomId()) {
    /** The field's whole state (caret and IME composition too), so the `#`/`:` pickers know where the caret is. */
    var value by mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(""))
    var text: String
        get() = value.text
        set(next) {
            if (next != value.text) value = androidx.compose.ui.text.input.TextFieldValue(next, androidx.compose.ui.text.TextRange(next.length))
        }
}

/**
 * The composer's todo draft (CanvasDraftBlock's todo mode). It lives in AppGraph, so a
 * half-typed draft survives closing the sheet and switching tabs, as on the web.
 */
/** The composer's modes (DraftMode). Plan 6 adds bookmark and event. */
enum class DraftMode(val label: String) { NOTE("note"), TODO("todo"), EVENT("event"), BOOKMARK("bookmark") }

private val SLASH_QUERY = Regex("/([a-zA-Z-]*)")
private val SLASH_WORDS = mapOf(
    DraftMode.NOTE to listOf("text", "write"),
    DraftMode.TODO to listOf("task", "to-do", "check"),
    DraftMode.EVENT to listOf("calendar", "date", "meeting"),
    DraftMode.BOOKMARK to listOf("link", "url", "save", "web"),
)

/** A day, and a time on it ("14:00"), picked in the week. */
data class TodoSlot(val day: String, val time: String?)

private val WORDS = Regex("""\s+""")

/** Words read out of a todo that name its day, so a picked one gives way. */
private val NAMED_DAY = Regex(
    """\b(today|tonight|tomorrow|tmrw?|yesterday|next|this|now|weekend|(mon|tues?|wed(nes)?|thu(rs?)?|fri|sat(ur)?|sun)(day)?|jan(uary)?|feb(ruary)?|mar(ch)?|apr(il)?|may|june?|july?|aug(ust)?|sept?(ember)?|oct(ober)?|nov(ember)?|dec(ember)?|in \d+)\b|\d(st|nd|rd|th)\b|\d[/-]\d""",
    RegexOption.IGNORE_CASE,
)

class ComposerModel(
    private val todoActions: TodoActions,
    private val clock: Clock,
    private val noteActions: NoteActions,
    private val eventActions: EventActions,
    private val bookmarkActions: BookmarkActions,
    /** Where the draft survives closing and process death; null in tests that don't care. */
    private val drafts: ComposerDraftStore? = null,
) {
    private fun draft() = ComposerDraft(mode, lines.map { it.text }, noteBody(), eventLines.map { it.text }, bookmarkUrl)

    /** Stores the draft whenever typing pauses, so a crash or a flat battery doesn't take it. */
    suspend fun keepDraft() {
        if (drafts != null) androidx.compose.runtime.snapshotFlow { draft() }.collectLatest {
            kotlinx.coroutines.delay(1_000)
            persistDraft()
        }
    }

    /** Stores what the composer holds, or clears the store when every mode is blank. */
    fun persistDraft() {
        val store = drafts ?: return
        if (DraftMode.entries.all(::isBlank)) store.clear() else store.write(draft())
    }

    /**
     * Opens the composer in [next] without carrying text across (the slip's kinds, a folder's
     * Add): each kind keeps its own draft. The switcher inside the composer uses [switchMode].
     */
    fun openIn(next: DraftMode) {
        mode = next
        slot = null
        if (next == DraftMode.EVENT) startEvents()
    }

    /**
     * "Now", for an event with no time of its own, is when it's written: the composer can sit open,
     * or closed, for hours before. A line already there keeps the time it was started.
     */
    fun startEvents() {
        if (eventLines.all { it.text.isBlank() }) eventStartedAt = clock.now()
    }

    /** The day and time picked in the week: new todos go there unless their own words say otherwise. */
    var slot by mutableStateOf<TodoSlot?>(null)

    /** Opens on a todo for [day] at [time] ("14:00"), or for the whole day. */
    fun planTodo(day: String, time: String?) {
        openIn(DraftMode.TODO)
        slot = TodoSlot(day, time)
    }

    /** Remembers where each kind last went, and the recent picks, across a restart. */
    private fun rememberFolders() {
        val store = drafts ?: return
        val last = mapOf(DraftMode.TODO to folderText, DraftMode.NOTE to noteFolderText, DraftMode.BOOKMARK to bookmarkCategoryText)
        store.writeFolders(ComposerFolders(last, recentFolders.toMap()))
    }

    /** Puts a stored draft back (at startup), and the folders each kind last used. */
    fun restoreDraft() {
        drafts?.readFolders()?.let { saved ->
            saved.last[DraftMode.TODO]?.let { folderText = it.ifEmpty { "Others" } }
            saved.last[DraftMode.NOTE]?.let { noteFolderText = it }
            saved.last[DraftMode.BOOKMARK]?.let { bookmarkCategoryText = it }
            recentFolders.putAll(saved.recent)
        }
        val draft = drafts?.read() ?: return
        fun fill(target: MutableList<DraftLine>, texts: List<String>) {
            target.clear()
            for (t in texts.ifEmpty { listOf("") }) target += DraftLine().also { it.text = t }
        }
        fill(lines, draft.todoLines)
        fill(eventLines, draft.eventLines)
        noteState = noteEditorState(draft.noteMarkdown)
        bookmarkUrl = draft.bookmarkUrl
        mode = draft.mode
    }

    /** Note is the default, as on the web. */
    var mode by mutableStateOf(DraftMode.NOTE)

    val lines = mutableStateListOf(DraftLine())

    /** The note draft (CanvasDraftBlock's note mode): the note editor's document. */
    var noteState by mutableStateOf(noteEditorState(""))

    /** Where a new note goes: the last folder used (readLastNoteFolder), blank for Uncategorized. */
    var noteFolderText by mutableStateOf("")

    fun noteBody(): String = noteState.noteMarkdown()

    /** Event mode's lines, each parsed from the moment the mode opened (eventStartedAtRef). */
    val eventLines = mutableStateListOf(DraftLine())
    var eventStartedAt by mutableStateOf(clock.now())
        private set

    /** Bookmark mode: the link, and its category (readLastBookmarkCategory; blank is the first category). */
    var bookmarkUrl by mutableStateOf("")
    var bookmarkCategoryText by mutableStateOf("")

    fun parsedEvent(line: DraftLine): EventDraft = parseEventDraftInput(line.text, eventStartedAt, clock.zone)

    /** commitEventDraft: one event per line with a title, on `dateKey`. Returns how many. */
    suspend fun commitEvents(dateKey: String): Int {
        // Written into a past day (the canvas's date picker): times are read on that day, as the web's EventScreen does.
        val today = com.iambishistha.omanote.domain.toDateKey(clock.now(), clock.zone)
        val parsed0 = eventLines
            .map { if (dateKey == today) parsedEvent(it) else com.iambishistha.omanote.domain.parseEventDraftInputForDate(it.text, eventStartedAt, dateKey, clock.zone) }
        val parsed = parsed0.filter { it.title.isNotBlank() }
        val pending = eventLines.zip(parsed0).filter { it.second.title.isNotBlank() }
        // Each line leaves the draft (and the stored draft) as soon as its event exists: if a later
        // one fails, saving again doesn't make the earlier ones twice, even after a restart.
        for ((draftLine, line) in pending) {
            eventActions.create(NewEvent(label = line.title, createdDateKey = dateKey, loggedAt = line.loggedAt))
            eventLines.remove(draftLine)
            persistDraft()
        }
        if (parsed.isNotEmpty()) {
            eventLines.clear()
            eventLines += DraftLine()
            eventStartedAt = clock.now()
            persistDraft()
        }
        return parsed.size
    }

    /** The bookmark save: the link (normalised) in the typed category, remembered for next time. */
    suspend fun commitBookmark(dateKey: String): Bookmark? {
        val text = bookmarkUrl.trim()
        if (text.isEmpty()) return null
        val category = bookmarkCategoryText.trim()
        val bookmark = bookmarkActions.create(NewBookmark(url = normalizeLinkUrl(text) ?: text, createdDateKey = dateKey, categoryName = category.ifEmpty { null }))
        bookmarkUrl = ""
        bookmarkCategoryText = category
        persistDraft()
        rememberFolders()
        return bookmark
    }

    /** Whether [kind]'s draft has nothing worth keeping in it. */
    private fun isBlank(kind: DraftMode): Boolean = when (kind) {
        DraftMode.NOTE -> !hasMeaningfulNoteInput(noteBody())
        DraftMode.TODO -> lines.all { it.text.isBlank() }
        DraftMode.EVENT -> eventLines.all { it.text.isBlank() }
        DraftMode.BOOKMARK -> bookmarkUrl.isBlank()
    }

    private fun textOf(kind: DraftMode): String = when (kind) {
        DraftMode.NOTE -> noteBody()
        DraftMode.TODO -> lines.joinToString("\n") { it.text }
        DraftMode.EVENT -> eventLines.joinToString("\n") { it.text }
        DraftMode.BOOKMARK -> bookmarkUrl
    }

    private fun setText(kind: DraftMode, text: String) {
        fun fill(target: MutableList<DraftLine>) {
            target.clear()
            text.split(Regex("\r?\n")).forEach { t -> target += DraftLine().also { it.text = t } }
        }
        when (kind) {
            DraftMode.NOTE -> noteState = noteEditorState(text)
            DraftMode.TODO -> fill(lines)
            DraftMode.EVENT -> fill(eventLines)
            DraftMode.BOOKMARK -> bookmarkUrl = text.trim()
        }
    }

    /**
     * Switches kind, and the words written move with it: a note's lines become todo lines, todo
     * lines join into the note. Words already waiting in [next] are never replaced: then both
     * drafts stay as they are, and [next]'s shows.
     */
    fun switchMode(next: DraftMode) {
        if (next == mode) return
        if (!isBlank(mode) && isBlank(next)) {
            setText(next, textOf(mode))
            setText(mode, "")
            if (next == DraftMode.EVENT) eventStartedAt = clock.now()
        } else if (next == DraftMode.EVENT) {
            startEvents()
        }
        mode = next
    }

    /** "Make it a todo": the note's lines become todos, below any already waiting. */
    fun makeTodo() {
        if (!isBlank(DraftMode.TODO)) {
            setText(DraftMode.TODO, listOf(textOf(DraftMode.TODO).trimEnd(), noteBody()).joinToString("\n"))
            setText(DraftMode.NOTE, "")
        }
        switchMode(DraftMode.TODO)
    }

    /**
     * "/" then a few letters as the whole draft (the web's parseSlashCommand): what follows the
     * slash, for the kind picker. Null when the draft is anything else.
     */
    val slashQuery: String?
        get() {
            return SLASH_QUERY.matchEntire(textOf(mode).trim())?.groupValues?.get(1)?.lowercase()
        }

    /** The other kinds that [query] names, by their name or a word for them ("link", "task"). */
    fun slashKinds(query: String): List<DraftMode> = DraftMode.entries.filter { kind ->
        kind != mode && (kind.label.startsWith(query) || SLASH_WORDS[kind].orEmpty().any { it.startsWith(query) })
    }

    /** A kind picked from the slash list: the "/…" goes, and the draft becomes that kind. */
    fun pickKind(next: DraftMode) {
        setText(mode, "")
        switchMode(next)
    }

    /** A link pasted into an empty note (applyBookmarkFromUrl): the draft becomes that bookmark. False when another link is waiting there: it stays, and the paste goes into the note. */
    fun pasteLinkAsBookmark(url: String): Boolean {
        if (!isBlank(DraftMode.BOOKMARK) && bookmarkUrl.trim() != url) return false
        noteState = noteEditorState("")
        bookmarkUrl = url
        mode = DraftMode.BOOKMARK
        return true
    }

    /** CanvasDraftBlock's note save: the body on `dateKey`, in the typed folder unless it's "Uncategorized". Null when there's nothing to save. */
    suspend fun commitNote(dateKey: String, folders: List<NoteFolder>): Note? {
        val body = noteBody()
        if (!hasMeaningfulNoteInput(body)) return null
        val folderValue = noteFolderText.trim()
        val asFolder = folderValue.isNotEmpty() && !isUncategorizedFolderName(folderValue)
        val note = noteActions.create(NewNote(body = body, createdDateKey = dateKey, folderId = resolveNoteFolderByName(folders, folderValue)?.id, folderName = if (asFolder) folderValue else null))
        if (!asFolder) noteFolderText = "" else noteFolderText = folderValue
        noteState = noteEditorState("")
        persistDraft()
        rememberFolders()
        return note
    }

    /**
     * Text with line breaks pasted into todo/event line [index] (a list from Keep or Notes): the
     * first item stays on this line and each other non-empty one becomes a line below it. Returns
     * the index of the last line.
     */
    fun pasteLines(index: Int, text: String, target: MutableList<DraftLine> = lines): Int {
        val parts = text.split('\n').map { it.trimEnd('\r') }
        target[index].text = parts.first()
        var at = index
        for (part in parts.drop(1).filter { it.isNotBlank() }) {
            at++
            target.add(at, DraftLine().also { it.text = part.trim() })
        }
        return at
    }

    /** Folders picked lately, newest first, per kind: the folder picker's "Recent". */
    val recentFolders = androidx.compose.runtime.mutableStateMapOf<DraftMode, List<String>>()

    /** The folder text for the current kind (events have none). */
    fun folderValue(): String = when (mode) {
        DraftMode.TODO -> folderText
        DraftMode.NOTE -> noteFolderText
        DraftMode.BOOKMARK -> bookmarkCategoryText
        DraftMode.EVENT -> ""
    }

    /** Puts the draft in [value] (a folder's name, or "" for none), and remembers it as recent. */
    fun pickFolder(value: String) {
        when (mode) {
            DraftMode.TODO -> folderText = value.ifEmpty { "Others" }
            DraftMode.NOTE -> noteFolderText = value
            DraftMode.BOOKMARK -> bookmarkCategoryText = value
            DraftMode.EVENT -> return
        }
        if (value.isNotEmpty()) recentFolders[mode] = (listOf(value) + recentFolders[mode].orEmpty().filter { !it.equals(value, ignoreCase = true) }).take(3)
        rememberFolders()
    }

    /** The folder new todos go in: the last one used, "Others" at first (readLastTodoFolder); kept by [rememberFolders]. */
    var folderText by mutableStateOf("Others")

    fun parsed(line: DraftLine): TodoDraft = parseTodoDraftInput(line.text, clock.now(), clock.zone).let { d -> slot?.let { atSlot(d, line.text, it) } ?: d }

    /** [d] at the picked [slot], keeping whatever day or time the words name. */
    private fun atSlot(d: TodoDraft, text: String, slot: TodoSlot): TodoDraft {
        if (d.title.isBlank() || d.recurrence is ParsedRecurrence.Reminder) return d
        if (d.recurrence != null) {
            // "Every week" starts on the day picked.
            val then = java.time.LocalDate.parse(slot.day).atTime(java.time.LocalTime.parse(slot.time ?: "00:00")).atZone(clock.zone).toInstant().toEpochMilli()
            return parseTodoDraftInput(text, then, clock.zone).let { it.copy(dueTime = it.dueTime ?: slot.time) }
        }
        val kept = d.title.split(WORDS).toSet()
        val read = text.split(WORDS).filter { it.isNotEmpty() && it !in kept }.joinToString(" ")
        return if (NAMED_DAY.containsMatchIn(read)) d else d.copy(dueDateKey = slot.day, dueTime = d.dueTime ?: slot.time)
    }

    /**
     * A one-line note that reads like a todo with a date, a time or a repeat ("Pay bill at 5pm
     * tomorrow"): the composer offers to make it a todo, so the date and reminder aren't lost.
     */
    val noteLooksLikeTodo: Boolean get() {
        if (mode != DraftMode.NOTE) return false
        val body = noteBody().trim()
        if (body.isEmpty() || body.contains('\n')) return false
        // Numbers like "3.14" or "2.50" aren't times here: only words for a date or time count.
        val text = body.replace(Regex("""(\d)[.,](\d)"""), "$1x$2").replace(Regex("""\s+"""), " ")
        val d = parseTodoDraftInput(text, clock.now(), clock.zone)
        // Every todo gets today by default, so a date counts only when words for it were read out of the text.
        return d.dueTime != null || d.recurrence != null || d.title.trim() != text
    }

    /** "Tomorrow, 5:00 PM": the day and time read out of [line]'s words, or null when it names neither (or repeats, which says its own). */
    fun readWhen(line: DraftLine, today: String): String? {
        val text = line.text.trim().replace(WORDS, " ")
        if (text.isEmpty()) return null
        val d = parsed(line)
        if (d.recurrence != null || d.title.isBlank() || (d.dueTime == null && d.title.trim() == text)) return null
        val day = d.dueDateKey ?: return d.dueTime?.let { com.iambishistha.omanote.ui.events.formatTodoDueTime(it) }
        val tomorrow = java.time.LocalDate.parse(today).plusDays(1).toString()
        val named = if (day == tomorrow) "Tomorrow" else com.iambishistha.omanote.ui.events.formatDateLabel(day, today)
        return named + (d.dueTime?.let { ", " + com.iambishistha.omanote.ui.events.formatTodoDueTime(it) } ?: "")
    }

    /** What the closed bar shows of an unsaved draft: the current kind's first line, or null when it's blank. */
    val firstLine: String? get() = when (mode) {
        DraftMode.NOTE -> noteState.blocks.asSequence().mapNotNull { it.richText?.text }.firstOrNull { it.isNotBlank() }
        DraftMode.TODO -> lines.firstOrNull { it.text.isNotBlank() }?.text
        DraftMode.EVENT -> eventLines.firstOrNull { it.text.isNotBlank() }?.text
        DraftMode.BOOKMARK -> bookmarkUrl
    }?.trim()?.takeIf { it.isNotEmpty() }

    val canSave: Boolean get() = when (mode) {
        DraftMode.NOTE -> hasMeaningfulNoteInput(noteBody())
        DraftMode.TODO -> lines.any { it.text.isNotBlank() }
        DraftMode.EVENT -> eventLines.any { parsedEvent(it).title.isNotBlank() }
        DraftMode.BOOKMARK -> bookmarkUrl.isNotBlank()
    }

    /** Shift+Enter: a new line below. Returns its index. */
    fun addLineAfter(index: Int): Int {
        lines.add(index + 1, DraftLine())
        return index + 1
    }

    /** Backspace on an empty line that isn't the first: it goes, and the line above takes the caret. */
    fun removeEmptyLine(index: Int): Int? {
        if (index == 0 || lines[index].text.isNotEmpty()) return null
        lines.removeAt(index)
        return index - 1
    }

    /**
     * `commitTodoDraft`: one todo per line with a title, filed under `dateKey`. Sub-daily
     * phrases ("every 30 minutes for 6 hours") become a repeating reminder; day-and-up
     * cadences a series anchored no earlier than the day being composed. Returns how many
     * were created; the draft resets when any were.
     */
    suspend fun commit(dateKey: String, folders: List<TodoFolder>): Int {
        val pending = lines.map { it to parsed(it) }.filter { it.second.title.isNotBlank() }
        val parsedLines = pending.map { it.second }
        if (parsedLines.isEmpty()) return 0
        val folderName = folderText.trim().ifEmpty { "Others" }
        val exact = folders.firstOrNull { it.name.lowercase() == folderName.lowercase() }
        folderText = folderName
        // Each line leaves the draft as soon as its todo exists: if a later line fails, a retry
        // saves only what's left instead of making the earlier todos again.
        for ((draftLine, line) in pending) {
            val reminder = (line.recurrence as? ParsedRecurrence.Reminder)?.let { materializeReminderFields(it, clock.now(), clock.zone) }
            val rule = (line.recurrence as? ParsedRecurrence.Series)?.rule?.let { it.copy(anchorDateKey = if (dateKey > it.anchorDateKey) dateKey else it.anchorDateKey) }
            todoActions.create(
                NewTodo(
                    title = line.title,
                    createdDateKey = dateKey,
                    dueDateKey = reminder?.dueDateKey ?: line.dueDateKey,
                    dueTime = reminder?.dueTime ?: line.dueTime,
                    folderId = exact?.id,
                    folderName = folderName,
                    recurrence = rule,
                    reminderEveryMinutes = reminder?.reminderEveryMinutes,
                    reminderUntil = reminder?.reminderUntil,
                ),
            )
            lines.remove(draftLine)
            persistDraft()
        }
        lines.clear()
        lines += DraftLine()
        slot = null
        persistDraft()
        rememberFolders()
        return parsedLines.size
    }
}
