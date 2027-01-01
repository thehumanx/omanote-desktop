package com.iambishistha.omanote.ui.pages

import com.iambishistha.omanote.data.bookmark.BookmarkActions
import com.iambishistha.omanote.data.bookmark.NewBookmark
import com.iambishistha.omanote.data.files.ImageImport
import com.iambishistha.omanote.data.files.ImageStore
import com.iambishistha.omanote.data.files.ImportResult
import com.iambishistha.omanote.data.page.PageActions
import com.iambishistha.omanote.data.page.PageEdit
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.data.todo.ActionError
import com.iambishistha.omanote.data.todo.NewTodo
import com.iambishistha.omanote.data.todo.TodoActions
import com.iambishistha.omanote.data.todo.TodoEdit
import com.iambishistha.omanote.domain.Bookmark
import com.iambishistha.omanote.domain.BookmarkBlockRef
import com.iambishistha.omanote.domain.Page
import com.iambishistha.omanote.domain.Todo
import com.iambishistha.omanote.domain.TodoBlockRef
import com.iambishistha.omanote.domain.diffBookmarkBlocks
import com.iambishistha.omanote.domain.diffTodoBlocks
import com.iambishistha.omanote.domain.emptyPageDoc
import com.iambishistha.omanote.domain.PageDocStats
import com.iambishistha.omanote.domain.pageDocStats
import com.iambishistha.omanote.domain.findOrphanedTodoKeys
import com.iambishistha.omanote.domain.nextMaterializedKeys
import com.iambishistha.omanote.domain.randomId
import com.iambishistha.omanote.editor.model.Block
import com.iambishistha.omanote.editor.model.EditorState
import com.iambishistha.omanote.editor.model.Schema
import com.iambishistha.omanote.editor.pm.PmBlocks
import com.iambishistha.omanote.editor.pm.PmJson
import com.iambishistha.omanote.editor.pm.PmNode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** PAGE_AUTOSAVE_DEBOUNCE_MS: a page saves this long after the last edit. */
const val PAGE_AUTOSAVE_DEBOUNCE_MS = 800L

/**
 * One open page (PageScreen.tsx + usePageAutosave + usePageArtifactSync). The page is read
 * when it opens; after that the editor is the source of truth and every edit schedules a save.
 * An edit that syncs in replaces what's open when nothing here is unsaved; otherwise the save
 * keeps both versions. A save first reconciles the checklist and link blocks with their todo and bookmark
 * rows (the document owns text, the row owns status), then writes the document.
 */
class PageModel(
    val pageId: String,
    private val repos: Repositories,
    private val pageActions: PageActions,
    private val todoActions: TodoActions,
    private val bookmarkActions: BookmarkActions,
    private val scope: CoroutineScope,
    private val debounceMs: Long = PAGE_AUTOSAVE_DEBOUNCE_MS,
    private val onError: (String) -> Unit = {},
    /** The page opened is over the limit: only one written before there was a limit, or on an older app. */
    private val onTooLong: () -> Unit = {},
    /** The page image store; null in tests that don't touch images. */
    private val images: ImageStore? = null,
    /** Lives as long as the process: a flush started as the page goes away still finishes. */
    private val flushScope: CoroutineScope = scope,
    /** Where text a save couldn't store waits, past the end of the app. */
    private val kept: com.iambishistha.omanote.ui.components.UnsavedText? = null,
) {
    /** The files behind this page's image blocks, by key (resolved as blocks appear). */
    val imageFiles = MutableStateFlow<Map<String, java.io.File>>(emptyMap())
    val loaded = MutableStateFlow(false)
    val editor = MutableStateFlow(EditorState.open(Schema.PAGE, PmBlocks.toBlocks(PmJson.parse(emptyPageDoc()))))
    val title = MutableStateFlow("")
    val icon = MutableStateFlow<String?>(null)
    val color = MutableStateFlow<String?>(null)

    /** The metadata line's counts, following the saved document (PageScreen re-reads docJson at autosave cadence). */
    val stats = MutableStateFlow(PageDocStats(0, 0, 0, 0))

    /** The live row, for what the header and metadata show (pinned, dates). */
    val page: StateFlow<Page?> = repos.pages.observeLive().map { pages -> pages.firstOrNull { it.id == pageId } }.stateIn(scope, SharingStarted.Eagerly, null)

    val todosByClientKey: StateFlow<Map<String, Todo>> = repos.todos.observeLive()
        .map { list -> list.filter { it.clientKey != null }.associateBy { it.clientKey!! } }
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())
    val bookmarksByClientKey: StateFlow<Map<String, Bookmark>> = repos.bookmarks.observeLive()
        .map { list -> list.filter { it.clientKey != null }.associateBy { it.clientKey!! } }
        .stateIn(scope, SharingStarted.Eagerly, emptyMap())

    /** How many saves reached the database (for tests: autosave must not save per keystroke). */
    @Volatile var saveCount = 0
        private set

    private var original: PmNode? = null
    private var createdDateKey = ""
    private var materializedTodos: Set<String> = emptySet()
    private var materializedBookmarks: Set<String> = emptySet()
    /** Keys this page just created whose rows haven't come through the row flows yet. */
    private val awaitingTodoRows: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    private val awaitingLinkRows: MutableSet<String> = java.util.concurrent.ConcurrentHashMap.newKeySet()
    /**
     * The rows this page's own edits removed, by key. Undo, or a line made a to-do again, brings the
     * block back with its key, and the save then brings back the same row: its date, folder and tick with it.
     */
    private val removedTodos = mutableMapOf<String, String>()
    private val removedBookmarks = mutableMapOf<String, String>()
    /** A to-do line turned into something else, by block: its key, in case it's turned back. */
    private val turnedTodos = mutableMapOf<String, String>()
    /** The row as it was when last read or written: what the open text is based on. */
    private var lastSaved: PageEdit? = null
    /** The row last read into the editor, readable or not. */
    private var shown: PageEdit? = null
    /** What the editor held then: a document can read back differently without having been edited. */
    private var unedited: PageEdit? = null
    /** What the editor holds when all that changed is a line whose todo or link went away elsewhere: nobody typed that. */
    private var tidied: PageEdit? = null
    /** The message last shown for a save that failed: each retry failing the same way doesn't say it again. */
    var lastFailure: String? = null
        private set
    private var pending: Job? = null
    private val saving = Mutex()

    init {
        scope.launch {
            val row = pageActions.page(pageId)?.takeIf { it.deletedAt == null }
            if (row != null) show(row)
            if (row != null) kept?.page(pageId)?.let(::bringBack)
            if (row != null && com.iambishistha.omanote.domain.isTooLong(row)) onTooLong()
            loaded.value = true
            launch { page.collect { adoptSyncedEdit() } }
            resolveImages()
            launch { todosByClientKey.collect { onTodoRows(it) } }
            launch { bookmarksByClientKey.collect { onBookmarkRows(it) } }
        }
    }

    private fun show(row: Page) {
        // An unreadable document opens empty (PageEditor's safeParse).
        val node = runCatching { PmJson.parse(row.docJson) }.getOrNull()
        shown = PageEdit(row)
        original = node ?: PmJson.parse(emptyPageDoc())
        stats.value = pageDocStats(row.docJson)
        createdDateKey = row.createdDateKey
        editor.value = EditorState.open(Schema.PAGE, node?.let { PmBlocks.toBlocks(it) } ?: PmBlocks.toBlocks(PmJson.parse(emptyPageDoc())))
        title.value = row.title.orEmpty()
        icon.value = row.icon
        color.value = row.color
        // Based on nothing that's shown, so the first save keeps the unreadable version beside it.
        lastSaved = if (node == null) PageEdit(row).copy(docJson = "") else PageEdit(row)
        unedited = current()
        tidied = null
    }

    /** Text an earlier run of the app couldn't save: it's in the editor again, still to be saved. */
    private fun bringBack(text: com.iambishistha.omanote.ui.components.UnsavedText.PageText) {
        val doc = runCatching { PmJson.parse(text.edit.docJson) }.getOrNull() ?: return
        editor.value = EditorState.open(Schema.PAGE, PmBlocks.toBlocks(doc))
        title.value = text.edit.title.orEmpty()
        icon.value = text.edit.icon
        color.value = text.edit.color
        lastSaved = text.basedOn
    }

    private fun current() = PageEdit(PmJson.stringify(PmBlocks.toDoc(editor.value.blocks, original)), title.value.trim().ifEmpty { null }, icon.value, color.value)

    private fun untouched(): Boolean = current().let { it == unedited || it == tidied }

    private suspend fun inTrash() = pageActions.page(pageId)?.deletedAt != null

    /** The row changed and not by this editor: another device's edit. Shown unless something here isn't saved yet. */
    private suspend fun adoptSyncedEdit() = saving.withLock {
        val row = pageActions.page(pageId)?.takeIf { it.deletedAt == null } ?: return@withLock
        if (original == null || PageEdit(row) == lastSaved || PageEdit(row) == shown || !untouched()) return@withLock
        show(row)
        // A block the other device removed isn't one removed here: its todo or link isn't ours to delete.
        val blocks = editor.value.blocks
        materializedTodos = materializedTodos intersect blocks.mapNotNull { (it as? Block.TodoBlock)?.todoKey }.toSet()
        materializedBookmarks = materializedBookmarks intersect blocks.mapNotNull { (it as? Block.BookmarkBlock)?.bookmarkKey }.toSet()
        resolveImages()
    }

    fun materializedTodoKeys(): Set<String> = materializedTodos

    fun toggleTodo(todo: Todo) = launchAction { todoActions.toggle(todo.id) }

    /** A picked photo: stored (compressed past 800 KB), then an image block after `afterBlockId`. */
    suspend fun importImage(afterBlockId: String, bytes: ByteArray, mimeType: String): ImportResult {
        val store = images ?: return ImportResult.Refused("Try again.")
        val result = ImageImport(store).import(bytes, mimeType)
        if (result is ImportResult.Stored) {
            editor.update { it.insertImageAfter(afterBlockId, result.key, result.bytes) }
            resolveImages()
            schedule()
        }
        return result
    }

    private suspend fun resolveImages() {
        val store = images ?: return
        val keys = editor.value.blocks.filterIsInstance<Block.ImageBlock>().mapNotNull { it.objectKey }.filter { it !in imageFiles.value }
        if (keys.isEmpty()) return
        val found = keys.mapNotNull { k -> store.fileFor(k)?.let { k to it } }
        imageFiles.update { it + found }
    }

    /** Enter in the title moves into the body, at its start. */
    fun focusBodyStart() {
        val first = editor.value.blocks.firstOrNull() ?: return
        editor.value = editor.value.withCaret(com.iambishistha.omanote.editor.model.Caret(first.id, 0))
    }

    fun onEdit(state: EditorState) {
        editor.update { current ->
            val kept = keepAssignedKeys(current.blocks, state.blocks, todosByClientKey.value.keys + awaitingTodoRows, bookmarksByClientKey.value.keys + awaitingLinkRows)
            state.copy(blocks = ownKeys(current.blocks, kept))
        }
        schedule()
    }

    fun onTitle(value: String) {
        title.value = value
        schedule()
    }

    /** Icon and colour picks save at once rather than through the debounce, as the web does. */
    fun setIcon(value: String?) {
        icon.value = value
        scope.launch { flush() }
    }

    fun setColor(value: String?) {
        color.value = value
        scope.launch { flush() }
    }

    fun togglePin() = launchAction { pageActions.setFlags(pageId, pinned = page.value?.pinned != true) }

    /**
     * Deletes the page (and what its blocks made), saving any pending edit first. Runs on the
     * process-wide scope: Delete closes the page at once, and closing cancels the page's own scope.
     */
    fun delete(onDeleted: (title: String, undo: () -> Unit) -> Unit) = flushScope.launch {
        try {
            flush()
            pageActions.delete(pageId)
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                onDeleted(title.value.trim().ifEmpty { "Untitled page" }) { flushScope.launch { runCatching { pageActions.restore(pageId) } } }
            }
        } catch (e: Exception) {
            if (!com.iambishistha.omanote.ui.components.isActionFailure(e)) throw e
            onError(com.iambishistha.omanote.ui.components.friendlyError(e))
        }
    }

    private fun launchAction(block: suspend () -> Unit) = scope.launch {
        try {
            block()
        } catch (e: Exception) {
            if (!com.iambishistha.omanote.ui.components.isActionFailure(e)) throw e
            onError(com.iambishistha.omanote.ui.components.friendlyError(e))
        }
    }

    private fun schedule() {
        if (!loaded.value || original == null) return
        pending?.cancel()
        pending = scope.launch {
            delay(debounceMs)
            save(force = false)
        }
    }

    /** Saves now if anything is waiting (close, back). `force` saves even an unchanged page. */
    suspend fun flush(force: Boolean = false) {
        pending?.cancel()
        pending = null
        save(force)
    }

    /**
     * For onStop and for leaving the page by any route: saves on the process-wide scope without
     * blocking the main thread (an autosave mid-write holds the save lock and resumes there).
     */
    fun flushDetached(): Job = flushScope.launch { flush() }

    private suspend fun save(force: Boolean) = saving.withLock {
        if (original == null) return@withLock
        try {
            // Deleted on another device: what was typed here brings it back, as an edit does when syncing.
            if (inTrash()) {
                if (untouched() || pageActions.wasDeletedHere(pageId)) { lastFailure = null; kept?.dropPage(pageId); return@withLock }
                pageActions.restoreFor(pageId, current())
                // Its todos and links are back too, which the flows may not say yet.
                editor.value.blocks.forEach { b ->
                    (b as? Block.TodoBlock)?.todoKey?.let { awaitingTodoRows += it }
                    (b as? Block.BookmarkBlock)?.bookmarkKey?.let { awaitingLinkRows += it }
                }
            }
            // A todo or link that can't be written mustn't keep the page's own text from being saved.
            val failed = try { reconcile(); null } catch (e: ActionError) { e }
            val edit = current()
            if (force || edit != unedited) {
                pageActions.update(pageId, edit, basedOn = lastSaved)
                lastSaved = edit
                unedited = edit
                tidied = null
                stats.value = pageDocStats(edit.docJson)
                saveCount++
            }
            if (failed != null) throw failed
            lastFailure = null
            kept?.dropPage(pageId)
        } catch (e: Exception) {
            if (!com.iambishistha.omanote.ui.components.isActionFailure(e)) throw e
            kept?.let { store -> lastSaved?.let { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { store.keepPage(pageId, com.iambishistha.omanote.ui.components.UnsavedText.PageText(current(), it)) } } }
            val message = com.iambishistha.omanote.ui.components.friendlyError(e)
            if (message != lastFailure) onError(message)
            lastFailure = message
        }
    }

    /** Document -> rows, on every save (usePageArtifactSync's reconcile). */
    private suspend fun reconcile() {
        val blocks = editor.value.blocks
        for (b in blocks) {
            (b as? Block.TodoBlock)?.todoKey?.let { key -> removedTodos.remove(key)?.let { todoActions.restore(it); awaitingTodoRows += key } }
            (b as? Block.BookmarkBlock)?.bookmarkKey?.let { key -> removedBookmarks.remove(key)?.let { bookmarkActions.restore(it); awaitingLinkRows += key } }
        }
        val todoBlocks = blocks.filterIsInstance<Block.TodoBlock>()
        // Rows this page just made may not have reached the flow yet; then read them straight from the database.
        val todoMap = if (awaitingTodoRows.isEmpty()) todosByClientKey.value
            else repos.todos.observeLive().first().filter { it.clientKey != null }.associateBy { it.clientKey!! }
        val diff = diffTodoBlocks(todoBlocks.map { TodoBlockRef(it.todoKey, it.text.text) }, todoMap, materializedTodos) { "todo_${randomId()}" }
        if (diff.create.isNotEmpty()) {
            // Keys go on the blocks first, in order, so the saved document already carries them.
            val unassigned = todoBlocks.filter { it.todoKey == null && it.text.text.isNotBlank() }.map { it.id }
            val keyById = unassigned.zip(diff.create.map { it.key }).toMap()
            editor.update { s -> s.copy(blocks = s.blocks.map { b -> if (b is Block.TodoBlock && b.id in keyById) b.copy(todoKey = keyById.getValue(b.id)) else b }) }
            awaitingTodoRows += diff.create.map { it.key }
            for (created in diff.create) todoActions.create(NewTodo(title = created.text, createdDateKey = createdDateKey, clientKey = created.key, pageId = pageId))
        }
        for (changed in diff.update) {
            val todo = todoMap[changed.key] ?: continue
            // No folder given: it stays in its own, or, when that's been deleted, in one of the same name.
            todoActions.update(todo.id, TodoEdit(changed.text, todo.dueDateKey, todo.dueTime, null, null))
        }
        for (key in diff.remove) {
            val todo = todoMap[key] ?: continue
            materializedTodos = materializedTodos - key
            // A repeating one asks which days go, which a page can't: it isn't deleted, so there's nothing to bring back.
            if (todoActions.delete(todo.id) is com.iambishistha.omanote.data.todo.DeleteOutcome.Deleted) removedTodos[key] = todo.id
        }

        val linkBlocks = editor.value.blocks.filterIsInstance<Block.BookmarkBlock>()
        val bookmarkMap = if (awaitingLinkRows.isEmpty()) bookmarksByClientKey.value
            else repos.bookmarks.observeLive().first().filter { it.clientKey != null }.associateBy { it.clientKey!! }
        val links = diffBookmarkBlocks(linkBlocks.map { BookmarkBlockRef(it.bookmarkKey, it.url) }, bookmarkMap, materializedBookmarks) { "bookmark_${randomId()}" }
        if (links.create.isNotEmpty()) {
            val unassigned = linkBlocks.filter { it.bookmarkKey == null && it.url.isNotBlank() }.map { it.id }
            val keyById = unassigned.zip(links.create.map { it.key }).toMap()
            editor.update { s -> s.copy(blocks = s.blocks.map { b -> if (b is Block.BookmarkBlock && b.id in keyById) b.copy(bookmarkKey = keyById.getValue(b.id)) else b }) }
            awaitingLinkRows += links.create.map { it.key }
            for (created in links.create) bookmarkActions.create(NewBookmark(url = created.text, createdDateKey = createdDateKey, categoryName = "Saved", clientKey = created.key, pageId = pageId))
        }
        for (key in links.remove) {
            val bookmark = bookmarkMap[key] ?: continue
            materializedBookmarks = materializedBookmarks - key
            bookmarkActions.delete(bookmark.id)
            removedBookmarks[key] = bookmark.id
        }
    }

    /** Rows -> document: a todo deleted elsewhere takes its block with it. */
    private suspend fun onTodoRows(map: Map<String, Todo>) {
        awaitingTodoRows.removeAll(map.keys)
        val refs = editor.value.blocks.filterIsInstance<Block.TodoBlock>().map { TodoBlockRef(it.todoKey, it.text.text) }
        val orphaned = findOrphanedTodoKeys(refs, map, materializedTodos).toSet()
        // Deleted with the whole page, they come back with it.
        if (orphaned.isNotEmpty() && inTrash()) return
        materializedTodos = nextMaterializedKeys(refs, map, materializedTodos) - orphaned
        if (orphaned.isNotEmpty()) dropBlocks { it is Block.TodoBlock && it.todoKey in orphaned }
    }

    /**
     * A save writes new todo and link keys onto the blocks, but an edit may have been built from the
     * state before that save: a keystroke before the next frame, or undo to an older snapshot. Such
     * an edit would drop the key, and the next save would make the todo or link a second time.
     * A block that lost its key gets it back when the key is nowhere else in the edit and its row
     * is still live. Enter in a todo also clears the key on the same block id, but there the key
     * stays on the line before, so it isn't brought back.
     */
    internal fun keepAssignedKeys(current: List<Block>, incoming: List<Block>, liveTodoKeys: Set<String>, liveBookmarkKeys: Set<String>): List<Block> {
        val todoKeyById = current.filterIsInstance<Block.TodoBlock>().mapNotNull { b -> b.todoKey?.let { b.id to it } }.toMap()
        val linkKeyById = current.filterIsInstance<Block.BookmarkBlock>().mapNotNull { b -> b.bookmarkKey?.let { b.id to it } }.toMap()
        if (todoKeyById.isEmpty() && linkKeyById.isEmpty()) return incoming
        val todoKeysInEdit = incoming.mapNotNullTo(HashSet()) { (it as? Block.TodoBlock)?.todoKey }
        val linkKeysInEdit = incoming.mapNotNullTo(HashSet()) { (it as? Block.BookmarkBlock)?.bookmarkKey }
        return incoming.map { b ->
            when {
                b is Block.TodoBlock && b.todoKey == null -> {
                    val key = todoKeyById[b.id]
                    if (key != null && key in liveTodoKeys && key !in todoKeysInEdit) b.copy(todoKey = key) else b
                }
                b is Block.BookmarkBlock && b.bookmarkKey == null -> {
                    val key = linkKeyById[b.id]
                    if (key != null && key in liveBookmarkKeys && key !in linkKeysInEdit) b.copy(bookmarkKey = key) else b
                }
                else -> b
            }
        }
    }

    /** A line that was a to-do gets its key back when it's one again; a key that came in from another page doesn't count here. */
    private fun ownKeys(current: List<Block>, incoming: List<Block>): List<Block> {
        val kinds = incoming.associateBy { it.id }
        for (b in current) if (b is Block.TodoBlock && b.todoKey != null && kinds[b.id].let { it != null && it !is Block.TodoBlock }) turnedTodos[b.id] = b.todoKey!!
        val here = current.mapNotNullTo(HashSet()) { (it as? Block.TodoBlock)?.todoKey } + current.mapNotNull { (it as? Block.BookmarkBlock)?.bookmarkKey }
        val used = incoming.mapNotNullTo(HashSet()) { (it as? Block.TodoBlock)?.todoKey }
        fun mine(key: String) = key in here || key in turnedTodos.values || key in removedTodos || key in removedBookmarks || key in awaitingTodoRows || key in awaitingLinkRows ||
            todosByClientKey.value[key]?.pageId == pageId || bookmarksByClientKey.value[key]?.pageId == pageId
        return incoming.map { b ->
            when {
                b is Block.TodoBlock && b.todoKey == null -> turnedTodos[b.id]?.takeIf { it !in used }?.let { b.copy(todoKey = it) } ?: b
                b is Block.TodoBlock && !mine(b.todoKey!!) -> b.copy(todoKey = null, nodeAttrs = null)
                b is Block.BookmarkBlock && b.bookmarkKey != null && !mine(b.bookmarkKey!!) -> b.copy(bookmarkKey = null, nodeAttrs = null)
                else -> b
            }
        }
    }

    private suspend fun onBookmarkRows(map: Map<String, Bookmark>) {
        awaitingLinkRows.removeAll(map.keys)
        val blocks = editor.value.blocks.filterIsInstance<Block.BookmarkBlock>()
        val orphaned = blocks.mapNotNull { it.bookmarkKey }.filter { it in materializedBookmarks && (map[it] == null || map[it]!!.deletedAt != null) }.toSet()
        if (orphaned.isNotEmpty() && inTrash()) return
        materializedBookmarks = materializedBookmarks + blocks.mapNotNull { it.bookmarkKey }.filter { k -> map[k]?.deletedAt == null && map[k] != null } - orphaned
        if (orphaned.isNotEmpty()) dropBlocks { it is Block.BookmarkBlock && it.bookmarkKey in orphaned }
    }

    private fun dropBlocks(gone: (Block) -> Boolean) {
        val untouched = untouched()
        editor.update { s -> s.copy(blocks = s.blocks.filterNot(gone).ifEmpty { listOf(Block.Paragraph()) }) }
        if (untouched) tidied = current()
        schedule()
    }
}
