package com.iambishistha.omanote.ui.canvas

import androidx.compose.foundation.lazy.itemsIndexed
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.distinctUntilChanged
import com.iambishistha.omanote.ui.components.ShowAtTop
import com.iambishistha.omanote.ui.tour.tourAnchor

import androidx.compose.ui.input.nestedscroll.nestedScroll
import com.iambishistha.omanote.ui.components.quickReturn
import androidx.compose.animation.core.tween
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.lazy.items
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.animation.core.animateFloatAsState
import com.iambishistha.omanote.ui.components.LocalClock
import com.iambishistha.omanote.ui.bookmarks.BookmarkEditorSheet
import com.iambishistha.omanote.ui.bookmarks.BookmarkCard
import com.iambishistha.omanote.ui.pages.ContinueLine
import com.iambishistha.omanote.domain.FolderTarget
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import com.iambishistha.omanote.ui.components.edgeDissolve
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.layout.layout
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.domain.FeedItem
import com.iambishistha.omanote.domain.Todo
import com.iambishistha.omanote.domain.TodoFolder
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.shell.Notice
import com.iambishistha.omanote.ui.shell.SystemNotice
import com.iambishistha.omanote.ui.shell.ToastQueue
import com.iambishistha.omanote.ui.theme.Motion
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.todo.RecurringDeleteDialog
import com.iambishistha.omanote.ui.todo.TodoEditorSheet
import com.iambishistha.omanote.ui.todo.TodoRow

/** CanvasScreen.tsx: the greeting, the week card, notices, Overdues, and today's feed. */
@Composable
fun CanvasScreen(
    model: CanvasModel,
    toasts: ToastQueue,
    folders: List<TodoFolder>,
    notices: List<Notice>,
    onOpenFolder: (FolderTarget) -> Unit = {},
    onOpenPage: (String) -> Unit = {},
    onOpenInsights: () -> Unit = {},
    /** The slip: open the composer, in a kind or (null) its last one. */
    onOpenComposer: (com.iambishistha.omanote.ui.composer.DraftMode?) -> Unit = {},
    /** The avatar, top-right of the heading (it opens the avatar sheet). */
    avatar: @Composable () -> Unit = {},
    /** What's written and not saved yet, for the slip. */
    draft: () -> String? = { null },
    /** What to call you in the slip's greeting (blank for none). */
    name: String = "",
    /** The Get started list's ticks; null on the practice canvas, which never shows it. */
    getStarted: GetStartedState? = null,
    onDismissGetStarted: () -> Unit = {},
    /** Get started's "Save a link from another app": the guide's how-to. */
    onHowToShare: (() -> Unit)? = null,
    /** Files sent or received that day; null on the practice canvas, which has none. */
    files: com.iambishistha.omanote.ui.files.FilesModel? = null,
    /** Tapping the line about files on their way. */
    onOpenFiles: () -> Unit = {},
    /** Google Calendar needs signing in again. */
    calendarNotices: List<Notice> = emptyList(),
) {
    val fileActions = files?.let { com.iambishistha.omanote.ui.files.rememberFileCardActions(it, toasts) }
    val c = Omanote.colors
    val state by model.state.collectAsState()
    val recent by model.recentOverdueAction.collectAsState()
    val prompt by model.recurringDelete.collectAsState()
    val editing by model.editing.collectAsState()
    com.iambishistha.omanote.platform.RecomposeProbe("CanvasScreen")
    if (com.iambishistha.omanote.platform.PerfProbe.enabled && !state.loading && com.iambishistha.omanote.platform.PerfProbe.firstContentAt == 0L) androidx.compose.runtime.SideEffect { if (com.iambishistha.omanote.platform.PerfProbe.firstContentAt == 0L) com.iambishistha.omanote.platform.PerfProbe.firstContentAt = System.currentTimeMillis() }
    val today = state.todayKey
    val day = state.dateKey
    val viewingPast = day != today
    // Whether Get started is on screen (it stays a moment after it's done, saying "You're set").
    var getStartedShowing by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    // Back on a past day returns to today before it leaves the app.
    androidx.activity.compose.BackHandler(enabled = viewingPast) { model.goToday() }
    val onDelete = { todo: Todo -> model.delete(todo) { title, undo -> toasts.showDeleted("todo", title, undo) }; Unit }
    var editingBookmark by remember { mutableStateOf<com.iambishistha.omanote.domain.Bookmark?>(null) }
    editingBookmark?.let { b ->
        BookmarkEditorSheet(
            b,
            state.bookmarkCategories,
            onSave = { url, categoryId -> model.saveBookmark(b, url, categoryId); editingBookmark = null },
            onDelete = { model.deleteBookmark(b) { title, undo -> toasts.showDeleted("bookmark", title, undo) }; editingBookmark = null },
            onClose = { editingBookmark = null },
        )
    }

    // A plain Box: a BoxWithConstraints recomposed the whole canvas on every frame its width moved
    // (a page sliding in beside it).
    Box(Modifier.fillMaxSize()) {
        // Lazy, so a long day draws only what's on screen (a 650-item day cost 8.6 ms of drawing
        // per frame as a scrolling column, docs/archive/perf-baseline-2026-12-13.md).
        val list = androidx.compose.foundation.lazy.rememberLazyListState()
        com.iambishistha.omanote.platform.ScrollProbe("canvas", list)
        val rows = remember(state.groups) { feedRows(state.groups) }
        val folderEditing = remember { androidx.compose.runtime.mutableStateMapOf<String, Set<String>>() }
        // Above the feed: the head (notices, Get started, Continue, Overdue) as one item, then
        // "Today" or the empty-day line, then the feed's rows.
        val showLabel = !viewingPast && (state.overdue.isNotEmpty() || recent != null || (getStarted != null && getStartedShowing))
        val showEmpty = !state.loading && state.groups.isEmpty() && (viewingPast || (state.overdue.isEmpty() && recent == null))
        var headShowing by remember { mutableStateOf(false) }
        val feedStart = 2 + (if (showLabel || showEmpty) 1 else 0)
        // A search result opened here: glide to it (a third of the way down the screen) and let
        // it glow; if it isn't on this day, the caller's fallback runs.
        val reveal = remember { CanvasReveal() }
        val revealTarget by model.reveal.collectAsState()
        val latestRows by androidx.compose.runtime.rememberUpdatedState(rows)
        val latestStart by androidx.compose.runtime.rememberUpdatedState(feedStart)
        androidx.compose.runtime.LaunchedEffect(revealTarget) {
            val id = revealTarget ?: return@LaunchedEffect
            reveal.target = id
            // The day may still be loading: look for the item for up to a second.
            val index = withTimeoutOrNull(1_000) {
                androidx.compose.runtime.snapshotFlow { latestRows.indexOfFirst { it.itemId == id }.takeIf { it >= 0 }?.plus(latestStart) }
                    .first { it != null }
            }
            if (index == null) { reveal.target = null; model.revealDone(found = false); return@LaunchedEffect }
            list.animateScrollToItem(index, scrollOffset = -(list.layoutInfo.viewportSize.height * 0.3f).toInt())
            reveal.glowing = id
            model.revealDone(found = true)
            kotlinx.coroutines.delay(1400)
            reveal.glowing = null
            reveal.target = null
        }
        val reachPx = with(androidx.compose.ui.platform.LocalDensity.current) { 72.dp.toPx() }
        // The composer grows over the foot of the day: the day makes that much room, and if its end was
        // showing it stays in sight, moving up as the box grows. What you save lands there, in view.
        val spot = com.iambishistha.omanote.ui.composer.LocalComposerSpot.current
        androidx.compose.runtime.LaunchedEffect(spot, spot?.up) {
            if (spot?.up != true) return@LaunchedEffect
            val atEnd = list.layoutInfo.let { i -> i.visibleItemsInfo.lastOrNull()?.index == i.totalItemsCount - 1 }
            var before = 0
            if (atEnd) androidx.compose.runtime.snapshotFlow { spot.rise }.collect { now -> val by = now - before; before = now; if (by > 0) list.scrollBy(by.toFloat()) }
        }
        var rowsBefore by remember { mutableStateOf(rows.size) }
        androidx.compose.runtime.LaunchedEffect(rows.size) {
            val grew = rows.size > rowsBefore
            rowsBefore = rows.size
            if (grew && spot?.up == true) list.animateScrollToItem((list.layoutInfo.totalItemsCount - 1).coerceAtLeast(0))
        }
        // The header scrolls away with the day and comes back the moment you scroll up.
        val header = remember { com.iambishistha.omanote.ui.components.QuickReturnState() }
        // Files on their way, over the slip; the sidebar says it where there is one.
        val movingFiles = com.iambishistha.omanote.ui.files.LocalMovingFiles.current
        val sideNav = com.iambishistha.omanote.ui.shell.LocalSideNavMode.current != com.iambishistha.omanote.ui.shell.SideNavMode.NONE
        val stripShown by remember(movingFiles, sideNav) { movingFiles.map { it != null && !sideNav }.distinctUntilChanged() }.collectAsState(false)
        val stripRoom by androidx.compose.animation.core.animateDpAsState(if (stripShown) 56.dp else 0.dp, label = "moving-files")
        header.ShowAtTop(list)
        Column(Modifier.fillMaxSize().nestedScroll(header.connection)) {
        Box(Modifier.quickReturn(header).padding(start = 16.dp, end = 16.dp, top = 16.dp)) {
            CanvasHeader(
                dateKey = day,
                todayKey = today,
                counts = state.dayCounts,
                earliestKey = state.earliestKey,
                dayActivity = state.dayActivity,
                avatar = avatar,
                onPickDay = model::selectDay,
                onStepDay = model::stepDay,
                onToday = model::goToday,
                onOpenInsights = onOpenInsights,
            )
        }
        CanvasDayHints(state.groups)
        val navBottom = androidx.compose.foundation.layout.WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        androidx.compose.foundation.lazy.LazyColumn(
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .edgeDissolve(
                    top = 72.dp, bottom = com.iambishistha.omanote.ui.components.PILL_HEIGHT + stripRoom, bottomInset = com.iambishistha.omanote.ui.components.pillFadeInset(),
                    topReach = { if (list.firstVisibleItemIndex > 0) 1f else list.firstVisibleItemScrollOffset / reachPx },
                ),
            state = list,
            // The slip floats above the system navigation bar: keep the last row clear of both.
            contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 140.dp + navBottom + stripRoom),
        ) {
            item(key = "head", contentType = "head") {
                Column(Modifier.onSizeChanged { headShowing = it.height > 0 }, verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    if (!viewingPast) {
                        SystemNotice(notices)
                        SystemNotice(calendarNotices, title = "GOOGLE CALENDAR")
                        if (getStarted != null) GetStartedSection(getStarted, onOpen = { onOpenComposer(it) }, onDismiss = onDismissGetStarted, onShowing = { getStartedShowing = it }, onHowToShare = onHowToShare)
                        ContinueLine(
                            state.continueWriting,
                            onOpen = { onOpenPage(it.id) },
                            onToggleHidden = { model.setPageFlags(it.id, hidden = it.hidden != true) },
                            onTogglePin = { model.setPageFlags(it.id, pinned = it.pinned != true) },
                        )
                        OverdueSection(
                            overdue = state.overdue,
                            daysAway = state.daysAway,
                            recent = recent,
                            todayKey = today,
                            onToggle = model::toggleOverdue,
                            onOpenEditor = { model.openEditor(it) },
                            onDelete = onDelete,
                            onReschedule = { todo, target -> model.reschedule(todo, target) },
                            onMoveAllToToday = model::moveAllOverdueToToday,
                            onTickAll = model::tickAllOverdue,
                        )
                    }
                }
            }
            // The space the column's 20 dp (after the head) and 8 dp (inside the day) gaps made.
            item(key = "head-gap", contentType = "gap") { androidx.compose.foundation.layout.Spacer(Modifier.height(if (headShowing) 20.dp else 0.dp)) }
            if (showLabel || showEmpty) item(key = "day-label", contentType = "day-label") {
                Column(Modifier.padding(bottom = if (rows.isNotEmpty()) 8.dp else 0.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    // "Today" only as a quiet label when Overdue or Get started sits above it.
                    if (showLabel) SectionLabel("TODAY")
                    if (showEmpty) Text(
                        com.iambishistha.omanote.domain.emptyDayLine(day, today, everSaved = state.datesWithContent.isNotEmpty()),
                        color = c.inkMuted, fontSize = 14.sp, lineHeight = 20.sp,
                    )
                }
            }
            items(rows, key = { it.key }, contentType = { it.contentType }) { row ->
                androidx.compose.runtime.CompositionLocalProvider(LocalCanvasReveal provides reveal) {
                    FeedRowContent(
                        row, folderEditing, onOpenFolder,
                        page = { item -> CanvasPage(item, model, toasts, onOpenPage) },
                    ) { item, onEditingChange -> CanvasArtifact(item, day, today, model, toasts, onOpenPage, onEditBookmark = { editingBookmark = it }, onEditingChange, fileActions) }
                }
            }
            // Read in layout, so the composer growing doesn't recompose the day.
            item(key = "composer-room", contentType = "gap") { Box(Modifier.layout { m, cs -> val p = m.measure(cs.copy(minHeight = 0)); layout(p.width, spot?.rise ?: 0) { } }) }
        }
        }
        Column(Modifier.align(Alignment.BottomCenter)) {
            androidx.compose.animation.AnimatedVisibility(
                stripShown && spot?.up != true,
                enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.slideInVertically { it / 2 },
                exit = androidx.compose.animation.fadeOut(),
            ) {
                val now by movingFiles.collectAsState()
                // As it goes, it fades with what it last said.
                val last = remember { mutableStateOf(now) }
                androidx.compose.runtime.SideEffect { now?.let { last.value = it } }
                (now ?: last.value)?.let { com.iambishistha.omanote.ui.files.MovingStrip(it, onOpenFiles, Modifier.padding(horizontal = 12.dp)) }
            }
            CaptureSlip(
                // On a past day the prompt says where the writing goes.
                prompt = if (viewingPast) "Add to " + com.iambishistha.omanote.domain.fromDateKey(day).format(java.time.format.DateTimeFormatter.ofPattern("EEE, MMM d", java.util.Locale.US)) else "What's on your mind?",
                greeting = if (viewingPast) null else {
                    // state.greeting follows the clock's ticks, so this re-reads the hour with it.
                    // The very first visit still says welcome; after that, good morning (or afternoon…).
                    // With a name it's short, so the prompt after it isn't cut off: "Welcome, Sam."
                    if (state.greeting.text == FIRST_VISIT_GREETING) name.trim().let { if (it.isEmpty()) FIRST_VISIT_GREETING else "Welcome, $it" }
                    else state.greeting.let { com.iambishistha.omanote.domain.slipGreeting(model.hourNow(), name) }
                },
                onOpen = onOpenComposer,
                draft = if (spot?.up == true) null else draft(),
                modifier = Modifier.navigationBarsPadding().padding(horizontal = 12.dp).padding(top = 12.dp, bottom = com.iambishistha.omanote.ui.shell.slipBottomGap()).tourAnchor(com.iambishistha.omanote.ui.tour.TourTarget.CAPTURE),
            )
        }
    }

    prompt?.let {
        val deleted = { title: String, undo: () -> Unit -> toasts.showDeleted("todo", title, undo) }
        RecurringDeleteDialog(it.title, onThisDay = { model.deleteScope("day", onDeleted = deleted) }, onThisAndFuture = { model.deleteScope("future", onDeleted = deleted) }, onAll = { model.deleteScope("all", onDeleted = deleted) }, onClose = { model.recurringDelete.value = null })
    }
    editing?.let { todo ->
        TodoEditorSheet(
            todo = todo,
            folders = folders,
            selectedDateKey = todo.dueDateKey ?: todo.createdDateKey,
            now = LocalClock.current.now(),
            zone = LocalClock.current.zone,
            onSave = { model.save(todo.id, it) },
            onToggle = { model.toggleFromEditor(it) },
            onClose = { model.editing.value = null },
        )
    }
}


/** The canvas's first-use tips, offered while the day has something for them to point at. */
@Composable
private fun CanvasDayHints(groups: List<com.iambishistha.omanote.domain.DayGroup>) {
    val hints = com.iambishistha.omanote.ui.hints.LocalHints.current
    val hasFolder = remember(groups) { com.iambishistha.omanote.ui.hints.folderHintTarget(groups) != null }
    val tipOwner = remember { Any() }
    androidx.compose.runtime.LaunchedEffect(hints, hasFolder) {
        val h = hints ?: return@LaunchedEffect
        fun set(id: com.iambishistha.omanote.ui.hints.HintId, on: Boolean) = if (on) h.offer(id, tipOwner) else h.withdraw(id, tipOwner)
        set(com.iambishistha.omanote.ui.hints.HintId.OPEN_FOLDER, hasFolder)
    }
    androidx.compose.runtime.DisposableEffect(hints) {
        onDispose { hints?.let { h -> listOf(com.iambishistha.omanote.ui.hints.HintId.OPEN_FOLDER).forEach { h.withdraw(it, tipOwner) } } }
    }
}

/** A page card in a run of the day's pages. */
@Composable
private fun CanvasPage(item: FeedItem.PageItem, model: CanvasModel, toasts: ToastQueue, onOpenPage: (String) -> Unit) {
    androidx.compose.foundation.layout.Box(Modifier.revealAnchor(item.id)) { DayPageCard(
        item,
        onOpen = { onOpenPage(item.page.id) },
        onToggleHidden = { model.setPageFlags(item.page.id, hidden = item.page.hidden != true) },
        onTogglePin = { model.setPageFlags(item.page.id, pinned = item.page.pinned != true) },
        onDelete = { model.deletePage(item.page) { title, undo -> toasts.showDeleted("page", title, undo) } },
    ) }
}

/** One of the day's artifacts on the canvas. */
@Composable
private fun CanvasArtifact(
    item: FeedItem,
    canvasDateKey: String,
    todayKey: String,
    model: CanvasModel,
    toasts: ToastQueue,
    onOpenPage: (String) -> Unit,
    onEditBookmark: (com.iambishistha.omanote.domain.Bookmark) -> Unit,
    onEditingChange: (Boolean) -> Unit,
    fileActions: com.iambishistha.omanote.ui.files.FileCardActions?,
) {
    val onDelete = { todo: Todo -> model.delete(todo) { title, undo -> toasts.showDeleted("todo", title, undo) }; Unit }
    androidx.compose.foundation.layout.Box(Modifier.revealAnchor(item.id)) { when (item) {
        is FeedItem.TodoItem -> TodoRow(item.todo, canvasDateKey, todayKey, onToggle = { model.toggle(it) }, onOpenEditor = { model.openEditor(it) }, onDelete = onDelete, doneUnder = item.todo.dueDateKey ?: item.todo.createdDateKey)
        is FeedItem.EventItem -> CanvasEventBlock(
            item.event,
            onSave = model::saveEvent,
            onDelete = { e -> model.deleteEvent(e) { title, undo -> toasts.showDeleted("event", title, undo) } },
        )
        is FeedItem.NoteItem -> CanvasNoteBlock(
            item.note,
            edits = model.noteEdits,
            onDelete = { n -> model.deleteNote(n) { title, undo -> toasts.showDeleted("note", title, undo) } },
            onEditingChange = onEditingChange,
        )
        is FeedItem.BookmarkItem -> BookmarkCard(
            item.bookmark,
            categoryName = null,
            onEdit = onEditBookmark,
            onDelete = { b -> model.deleteBookmark(b) { title, undo -> toasts.showDeleted("bookmark", title, undo) } },
        )
        is FeedItem.FileSendItem -> if (fileActions != null) com.iambishistha.omanote.ui.files.FileCard(item.send, fileActions)
        is FeedItem.PageItem -> DayPageCard(item, onOpen = { onOpenPage(item.page.id) }, onToggleHidden = {}, onTogglePin = {}, onDelete = {})
    } }
}

/** The small uppercase label with a rule after it ("TODAY", "OVERDUE"). */
@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    val c = Omanote.colors
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(text, color = c.inkFaint, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
        trailing()
        Box(Modifier.weight(1f).height(1.dp).background(c.line))
    }
}

@OptIn(ExperimentalLayoutApi::class)

private fun overdueMessage(recent: OverdueRecentAction): String = if (recent.kind == "completed") {
    if (recent.count == 1) "1 overdue todo done."
    else "${recent.count} overdue todos done."
} else {
    if (recent.count == 1) "Moved to another day."
    else "${recent.count} todos moved to another day."
}

/** CanvasOverdueSection: a collapsible list of missed todos, or a one-off line once it's been cleared. */
@Composable
fun OverdueSection(
    overdue: List<Todo>,
    daysAway: Int,
    recent: OverdueRecentAction?,
    todayKey: String,
    onToggle: (Todo) -> Unit,
    onOpenEditor: (Todo) -> Unit,
    onDelete: (Todo) -> Unit,
    onReschedule: (Todo, com.iambishistha.omanote.ui.todo.RescheduleTarget) -> Unit,
    onMoveAllToToday: (List<Todo>) -> Unit = {},
    onTickAll: (List<Todo>) -> Unit = {},
) {
    val c = Omanote.colors
    var seeingAll by remember { mutableStateOf(false) }
    if (seeingAll && overdue.isNotEmpty()) {
        OverdueSheet(overdue, todayKey, onToggle, onOpenEditor, onDelete, onReschedule, onMoveAllToToday, onTickAll, onClose = { seeingAll = false })
    }
    if (overdue.isEmpty()) {
        if (recent != null) Text(overdueMessage(recent), color = c.inkFaint, fontSize = 14.sp)
        return
    }
    var collapsed by remember { mutableStateOf(false) }
    val rotation by animateFloatAsState(if (collapsed) -90f else 0f, androidx.compose.animation.core.tween(Motion.BASE, easing = Motion.EaseOut), label = "chevron")
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(8.dp))
                .clickable { collapsed = !collapsed }
                .semantics { contentDescription = if (collapsed) "Expand overdue todos" else "Collapse overdue todos" }
                .padding(vertical = 4.dp)
                .testTag("overdue-header"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("OVERDUE", color = c.inkFaint, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
            Box(
                Modifier.defaultMinSize(20.dp, 20.dp).clip(CircleShape).background(c.surfaceMuted).padding(horizontal = 4.dp).testTag("overdue-count"),
                contentAlignment = Alignment.Center,
            ) { Text("${overdue.size}", color = c.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) }
            Box(Modifier.weight(1f).height(1.dp).background(c.line))
            Icon(Phosphor.CaretDown, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(16.dp).rotate(rotation))
        }
        if (!collapsed) {
            if (daysAway > 1) Text("You were away $daysAway days. These are still open.", color = c.inkMuted, fontSize = 14.sp)
            // The first ten on the canvas, so a long absence can't push the day out of sight; the rest in a sheet.
            OverdueRows(overdue.take(OVERDUE_ON_CANVAS), todayKey, onToggle, onOpenEditor, onDelete, onReschedule)
            if (overdue.size > OVERDUE_ON_CANVAS) {
                Text(
                    "See all ${overdue.size}",
                    Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { seeingAll = true }
                        .semantics { role = androidx.compose.ui.semantics.Role.Button }
                        .padding(vertical = 8.dp)
                        .testTag("overdue-see-all"),
                    color = c.inkMuted,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                )
            }
        }
    }
}

/** How many overdue todos the canvas lists before "See all". */
const val OVERDUE_ON_CANVAS = 10

/** Overdue rows are split by dotted rules (the day's own rows are not). */
@Composable
private fun OverdueRows(
    todos: List<Todo>,
    todayKey: String,
    onToggle: (Todo) -> Unit,
    onOpenEditor: (Todo) -> Unit,
    onDelete: (Todo) -> Unit,
    onReschedule: (Todo, com.iambishistha.omanote.ui.todo.RescheduleTarget) -> Unit,
) {
    todos.forEachIndexed { i, todo ->
        if (i > 0) DottedRule()
        OverdueRow(todo, todayKey, onToggle, onOpenEditor, onDelete, onReschedule)
    }
}

@Composable
private fun OverdueRow(
    todo: Todo,
    todayKey: String,
    onToggle: (Todo) -> Unit,
    onOpenEditor: (Todo) -> Unit,
    onDelete: (Todo) -> Unit,
    onReschedule: (Todo, com.iambishistha.omanote.ui.todo.RescheduleTarget) -> Unit,
) = TodoRow(
    todo, todayKey, todayKey,
    onToggle = onToggle, onOpenEditor = onOpenEditor, onDelete = onDelete,
    // One day of a series can't be moved on its own; tick it or open the series.
    onReschedule = if (todo.recurrence != null) null else onReschedule,
    missed = todo.recurrence != null,
)

/**
 * Every overdue todo, for sorting through a long list at once: each row works as on the canvas,
 * and the whole lot can move to today or be ticked off. It closes itself when the list is empty.
 */
@Composable
private fun OverdueSheet(
    overdue: List<Todo>,
    todayKey: String,
    onToggle: (Todo) -> Unit,
    onOpenEditor: (Todo) -> Unit,
    onDelete: (Todo) -> Unit,
    onReschedule: (Todo, com.iambishistha.omanote.ui.todo.RescheduleTarget) -> Unit,
    onMoveAllToToday: (List<Todo>) -> Unit,
    onTickAll: (List<Todo>) -> Unit,
    onClose: () -> Unit,
) {
    var confirmingTick by remember { mutableStateOf(false) }
    com.iambishistha.omanote.ui.components.Sheet("Overdue todos", onDismiss = onClose, onSave = null, handle = true) {
        val c = Omanote.colors
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Text("OVERDUE", color = c.inkFaint, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
                Text("${overdue.size}", color = c.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (overdue.any { it.recurrence == null }) {
                    com.iambishistha.omanote.ui.components.OButton("Move all to today", { onMoveAllToToday(overdue) }, Modifier.testTag("overdue-move-all"), variant = com.iambishistha.omanote.ui.components.ButtonVariant.Soft, icon = Phosphor.SunHorizon)
                }
                com.iambishistha.omanote.ui.components.OButton("Tick all", { confirmingTick = true }, Modifier.testTag("overdue-tick-all"), variant = com.iambishistha.omanote.ui.components.ButtonVariant.Soft, icon = Phosphor.Checks)
            }
        }
        androidx.compose.foundation.lazy.LazyColumn(contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 16.dp)) {
            itemsIndexed(overdue, key = { _, todo -> todo.id }) { i, todo -> Column { if (i > 0) DottedRule(); OverdueRow(todo, todayKey, onToggle, onOpenEditor, onDelete, onReschedule) } }
        }
    }
    if (confirmingTick) {
        val n = overdue.size
        com.iambishistha.omanote.ui.components.ConfirmDialog(
            title = "Tick all $n?",
            message = "Every overdue todo is marked done.",
            actions = listOf(
                com.iambishistha.omanote.ui.components.DialogAction("Cancel", com.iambishistha.omanote.ui.components.ButtonVariant.Ghost) { confirmingTick = false },
                com.iambishistha.omanote.ui.components.DialogAction("Tick all", com.iambishistha.omanote.ui.components.ButtonVariant.Default, tag = "overdue-tick-all-confirm") { confirmingTick = false; onTickAll(overdue) },
            ),
            onDismiss = { confirmingTick = false },
        )
    }
}

/** greetingFor's first-visit line, which the slip keeps. */
private const val FIRST_VISIT_GREETING = "Welcome to omanote"
