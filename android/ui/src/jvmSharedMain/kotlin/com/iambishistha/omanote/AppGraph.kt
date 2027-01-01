package com.iambishistha.omanote

import kotlinx.coroutines.cancel
import kotlinx.coroutines.cancelAndJoin
import com.iambishistha.omanote.domain.reminderPrefs
import com.iambishistha.omanote.data.todo.FolderActions
import com.iambishistha.omanote.data.todo.TodoActions
import com.iambishistha.omanote.domain.ReminderPrefs
import com.iambishistha.omanote.system.reminders.TodayTicker
import com.iambishistha.omanote.system.reminders.hourlyTicks
import com.iambishistha.omanote.ui.canvas.CanvasModel
import com.iambishistha.omanote.ui.composer.ComposerModel
import com.iambishistha.omanote.ui.todos.TodosModel
import com.iambishistha.omanote.ui.notes.NotesModel
import com.iambishistha.omanote.ui.pages.PageModel
import com.iambishistha.omanote.data.note.NoteActions
import com.iambishistha.omanote.data.note.NoteFolderActions
import com.iambishistha.omanote.data.bookmark.BookmarkActions
import com.iambishistha.omanote.data.event.EventActions
import com.iambishistha.omanote.data.bookmark.BookmarkCategoryActions
import com.iambishistha.omanote.ui.bookmarks.BookmarksModel
import com.iambishistha.omanote.ui.events.EventsModel
import com.iambishistha.omanote.system.net.LinkPreviewService
import com.iambishistha.omanote.data.page.PageActions
import com.iambishistha.omanote.ui.shell.ToastQueue
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue

/**
 * Everything the screens and receivers share, built once per process: the actions, the
 * reminder scheduler, today's date, the toasts, and the screens' state holders. Living
 * here rather than in an Activity is what keeps state across rotation.
 */
class AppGraph(val platform: AppPlatform, val container: AppContainer) {
    val clock get() = container.clock
    val repos get() = container.repos

    /** What a note or page refused to save, until it's saved. */
    private val unsavedText = com.iambishistha.omanote.ui.components.UnsavedText(java.io.File(platform.filesDir, "unsaved")).also { store ->
        container.scope.launch { store.prune({ container.db.notes().get(it) != null }, { container.db.pages().get(it) != null }) }
    }

    /** Uncaught crashes, kept on the phone for Settings → Crash log. */
    val crashLog = com.iambishistha.omanote.system.crash.CrashLog(platform.filesDir, version = platform.version)

    /** The profile photo, kept on this phone only. */
    val profilePhotoFiles: ProfilePhotoFiles? = platform.profilePhoto()?.also { photo -> container.scope.launch { photo.load() } }

    /** The user's settings on this device (theme, scene, reminders, onboarding). */
    val userSettings = com.iambishistha.omanote.data.prefs.UserSettingsStore(platform.preferences("omanote.settings"))

    /** Reminder lead and snooze, from Settings. */
    val reminderPrefs: ReminderPrefs get() = userSettings.settings.value.reminderPrefs()

    val reminders: AppReminders = platform.reminders(container.db, { reminderPrefs }, container.clock)
    val todoActions = TodoActions(container.db, container.repos, container.clock, reminders)
    val folderActions = FolderActions(container.db, container.repos, container.clock, todoActions)
    val noteActions = NoteActions(container.db, container.repos, container.clock)
    val noteFolderActions = NoteFolderActions(container.db, container.repos, container.clock)
    val bookmarkActions = BookmarkActions(container.db, container.repos, container.clock)
    val eventActions = EventActions(container.db, container.repos, container.clock)
    val bookmarkCategoryActions = BookmarkCategoryActions(container.db, container.repos, container.clock)
    val pageActions = PageActions(container.db, container.repos, container.clock, todoActions)

    /** Direct sync with paired devices on the same Wi-Fi, while the app is open (spec 2026-11-26-direct-sync). */
    val sync: com.iambishistha.omanote.system.sync.SyncHost = platform.sync(container, onTodosChanged = todoActions::notifyChanged)

    /** Google Calendar (spec 2026-12-24-calendar-sync-design); null where this build can't sign in to Google. */
    val calendarSignIn = platform.calendarSignIn(container)?.takeIf { it.available }
    val calendar: com.iambishistha.omanote.data.calendar.CalendarSync? = calendarSignIn?.let { signIn ->
        com.iambishistha.omanote.data.calendar.CalendarSync(container.db, container.repos, com.iambishistha.omanote.system.calendar.OkHttpCalendar(okhttp3.OkHttpClient()), signIn, todoActions, container.clock)
    }
    /** Settings → Google Calendar. */
    val calendarModel = calendar?.let { com.iambishistha.omanote.ui.calendar.CalendarModel(calendarSignIn!!, it, container.scope) }

    /** The todos Google Calendar holds, for the editor: from links another device made too. */
    val todosInCalendar: kotlinx.coroutines.flow.StateFlow<Map<String, com.iambishistha.omanote.ui.calendar.TodoInCalendar>> =
        kotlinx.coroutines.flow.combine(container.repos.calendarLinks.observeLive(), calendar?.settings ?: kotlinx.coroutines.flow.flowOf(null)) { links, settings -> com.iambishistha.omanote.ui.calendar.todosInCalendar(links, settings) }
            .stateIn(container.scope, kotlinx.coroutines.flow.SharingStarted.Eagerly, emptyMap())
    private var calendarJob: kotlinx.coroutines.Job? = null

    /** The calendar keeps up while omanote is open. */
    fun startCalendar() { if (calendarJob?.isActive != true) calendarJob = calendar?.start(container.scope) }
    fun stopCalendar() { calendarJob?.cancel(); calendarJob = null }

    private val openPages: MutableSet<PageModel> = java.util.concurrent.ConcurrentHashMap.newKeySet()

    /** Links that open a page in a browser (spec 2026-12-30-share-a-page-design). Nothing leaves until someone makes one. */
    private val sharing = com.iambishistha.omanote.data.share.PageSharing(
        container.db, container.repos, com.iambishistha.omanote.system.share.OkHttpShareServer(okhttp3.OkHttpClient()),
        com.iambishistha.omanote.system.share.DeviceSharePictures(container.images, com.iambishistha.omanote.system.net.guardedImageClient(), previews = { linkPreviews.found(it) }), container.clock,
    )
    val shareModel = com.iambishistha.omanote.ui.share.ShareModel(sharing, container.scope, container.clock, linkStyle = { userSettings.settings.value.linkStyle }, save = { id -> openPages.forEach { if (it.pageId == id) it.flush() } })
    private var sharingJob: kotlinx.coroutines.Job? = null

    /** Shared pages keep up while omanote is open. */
    fun startSharing() { if (sharingJob?.isActive != true) sharingJob = container.scope.launch { sharing.run() } }

    /** Leaving: what hasn't gone out yet goes now, in the moments the phone still gives omanote. */
    fun stopSharing() {
        sharingJob?.cancel(); sharingJob = null
        container.scope.launch { finishSharing() }
    }

    /** The last edits to shared pages, sent without waiting for them to be still. */
    suspend fun finishSharing() {
        openPages.forEach { it.flush() }
        kotlinx.coroutines.withTimeoutOrNull(10_000) { runCatching { sharing.leave() } }
    }

    /** Emitted when the clock or time zone changes; moves today's date and every due time. */
    val zoneChanges = MutableSharedFlow<Unit>(extraBufferCapacity = 1)
    val todayTicker = TodayTicker(container.clock, zoneChanges, container.scope)
    val toasts = ToastQueue()

    val composerModel = ComposerModel(todoActions, container.clock, noteActions, eventActions, bookmarkActions, drafts = com.iambishistha.omanote.ui.composer.ComposerDraftStore(platform.preferences("omanote.ui"))).also { it.restoreDraft() }

    private val uiPrefs = platform.preferences("omanote.ui")

    /**
     * The walkthrough (spec 2026-11-17-android-walkthrough-design). It and its practice session live
     * here, not in composition, so a rotation or theme change mid-tour keeps the step and the items.
     */
    val tour = com.iambishistha.omanote.ui.tour.TourRunner()
    var practice: com.iambishistha.omanote.data.practice.PracticeSession? by androidx.compose.runtime.mutableStateOf(null)
        private set

    /** Opens a fresh practice canvas, seeded, and shows the intro. */
    fun startTour() {
        // A second start (a double tap on onboarding's Done) keeps the tour that's already running.
        if (practice != null) return
        val session = com.iambishistha.omanote.data.practice.PracticeSession(platform.practiceDatabase(), container.clock, todayTicker.todayKey, uiScope, tour)
        practice = session
        tour.start()
        session.start()
    }

    /** However the tour ends (Skip, Done, Back), the practice canvas is thrown away. */
    fun endTour() {
        // Left from the intro or end card (a screen of its own): the real canvas eases in from under it.
        if (practice != null && tour.phase.value.let { it == com.iambishistha.omanote.ui.tour.TourPhase.Intro || it == com.iambishistha.omanote.ui.tour.TourPhase.End }) cardExitPending = true
        practice?.close()
        practice = null
        tour.skip()
    }

    /** The tour just ended from a full-screen card: [com.iambishistha.omanote.ui.tour.TourCardExit] fades it off the canvas, then clears this. */
    var cardExitPending by androidx.compose.runtime.mutableStateOf(false)

    /** New installs start on the tour, and on an empty real canvas. */
    fun onOnboardingFinished() = startTour()

    /** Whether "Start walkthrough" was moved off the profile menu's main list. */
    val tourPrefs = com.iambishistha.omanote.ui.tour.TourPrefs(uiPrefs)

    /** The Get started list's ticks, followed from the real repositories for the app's lifetime. */
    val getStarted = com.iambishistha.omanote.ui.canvas.GetStartedStore(uiPrefs).also { store ->
        container.scope.launch {
            val r = container.repos
            store.follow(r.todos.observeLive(), r.notes.observeLive(), r.bookmarks.observeLive(), r.bookmarkCategories.observeLive())
        }
    }

    /** Each module's folder list / gallery choice. */
    val folderViewModes = com.iambishistha.omanote.ui.folders.FolderViewModes(uiPrefs)

    /**
     * The canvas. Its first ever showing says "Welcome to omanote" (CANVAS_WELCOME_SEEN_KEY on
     * the web), so the flag is read and set the moment the canvas is first built.
     */
    val canvasModel: CanvasModel by lazy {
        com.iambishistha.omanote.platform.PerfProbe.markOnce("canvas-model")
        val firstVisit = !uiPrefs.getBoolean(CANVAS_WELCOME_SEEN, false)
        if (firstVisit) uiPrefs.edit().putBoolean(CANVAS_WELCOME_SEEN, true).apply()
        CanvasModel(container.repos, todoActions, container.clock, todayTicker.todayKey, uiScope, firstVisit, onError = { toasts.show(it) }, timeTicks = hourlyTicks(container.clock), noteActions = noteActions, pageActions = pageActions, bookmarkActions = bookmarkActions, eventActions = eventActions, work = kotlinx.coroutines.Dispatchers.Default, noteEdits = noteEdits)
    }

    /** Notes being edited, on the canvas or in a folder. */
    val noteEdits by lazy { com.iambishistha.omanote.ui.notes.NoteEdits(noteActions, uiScope, onError = { toasts.show(it) }, onTooLong = { tooLongToSync("note") }, kept = unsavedText) }

    /** Said when it's opened, to someone with another device: it won't get there until it's shorter. */
    private fun tooLongToSync(kind: String) {
        container.scope.launch { if (container.db.sync().peers().isNotEmpty()) toasts.show("This $kind is too long to sync. Split it in two and both halves will.") }
    }

    /**
     * Before quitting: what's typed in an open note or page and not saved yet. The composer keeps its
     * own draft. Returns why something couldn't be saved, or null.
     */
    suspend fun saveOpenEditors(): String? {
        val notes = noteEdits.saveAll()
        openPages.forEach { it.flush() }
        return notes ?: openPages.firstNotNullOfOrNull { it.lastFailure }
    }

    /** An open page's model, on a scope of its own: cancel it when the page closes (its saves are flushed first). */
    fun openPage(id: String): Pair<PageModel, kotlinx.coroutines.CoroutineScope> {
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)
        return PageModel(id, container.repos, pageActions, todoActions, bookmarkActions, scope, onError = { toasts.show(it) }, onTooLong = { tooLongToSync("page") }, images = container.images, flushScope = container.scope, kept = unsavedText).also { openPages += it } to scope
    }

    /** Saves [page]'s last edit, then ends its scope. */
    fun closePage(page: PageModel, scope: kotlinx.coroutines.CoroutineScope) {
        page.flushDetached().invokeOnCompletion {
            scope.cancel()
            openPages -= page
            sharing.pageClosed(page.pageId)
        }
    }

    /** Link previews fetched on the phone (OkHttp behind the URL guard), cached in Room. */
    val linkPreviews: LinkPreviewService by lazy {
        val previewer = com.iambishistha.omanote.domain.LinkPreviewer(com.iambishistha.omanote.system.net.OkHttpSafeFetch(okhttp3.OkHttpClient()))
        LinkPreviewService(com.iambishistha.omanote.system.net.LinkPreviews(container.db, previewer, container.clock), bookmarkActions, container.scope)
    }

    val sectionCounts: com.iambishistha.omanote.ui.shell.SectionCountsModel by lazy {
        com.iambishistha.omanote.ui.shell.SectionCountsModel(container.repos, container.clock, todayTicker.todayKey, uiScope)
    }

    val searchModel: com.iambishistha.omanote.ui.search.SearchModel by lazy {
        com.iambishistha.omanote.ui.search.SearchModel(container.repos, uiScope)
    }

    /** The first-use tips: which have been seen (on this device) and which to show now. */
    val hints: com.iambishistha.omanote.ui.hints.HintStore by lazy {
        com.iambishistha.omanote.ui.hints.HintStore(platform.preferences("omanote.ui"))
    }

    /** Trash (spec 2026-11-19-android-trash). */
    val trashModel: com.iambishistha.omanote.ui.trash.TrashModel by lazy {
        com.iambishistha.omanote.ui.trash.TrashModel(
            container.db, container.repos, todoActions, noteActions, bookmarkActions, eventActions, pageActions,
            com.iambishistha.omanote.data.trash.TrashPurger(container.db, container.images, container.clock), uiScope,
        )
    }

    val exploreModel: com.iambishistha.omanote.ui.explore.ExploreModel by lazy {
        com.iambishistha.omanote.ui.explore.ExploreModel(container.repos, uiScope, work = kotlinx.coroutines.Dispatchers.Default)
    }

    val insightsModel: com.iambishistha.omanote.ui.insights.InsightsModel by lazy {
        com.iambishistha.omanote.ui.insights.InsightsModel(container.repos, container.clock, uiScope)
    }


    val settingsModel: com.iambishistha.omanote.ui.settings.SettingsModel by lazy {
        com.iambishistha.omanote.ui.settings.SettingsModel(
            userSettings,
            com.iambishistha.omanote.data.io.Exporter(container.db, container.images, container.clock, settings = { userSettings.settings.value }, profilePhoto = { profilePhotoFiles?.savedFile() }),
            com.iambishistha.omanote.data.io.Importer(container.db, container.repos, container.images, container.clock, applySettings = { s -> userSettings.update { s.applyTo(it) } }, restoreProfilePhoto = { profilePhotoFiles?.setFromBytes(it) }),
            uiScope,
            onRemindersChanged = { reminders.rescheduleAll() },
            storageBytes = {
                val db = platform.databaseBytes()
                val images = java.io.File(platform.filesDir, "images").walkTopDown().filter { it.isFile }.sumOf { it.length() }
                db to images
            },
            crashLog = crashLog,
        )
    }

    val pagesModel: com.iambishistha.omanote.ui.pages.PagesModel by lazy {
        com.iambishistha.omanote.ui.pages.PagesModel(container.repos, pageActions, todayTicker.todayKey, uiScope, onError = { toasts.show(it) })
    }
    /** Files between your devices (spec 2026-12-24-file-sending). */
    val filesModel: com.iambishistha.omanote.ui.files.FilesModel by lazy {
        com.iambishistha.omanote.ui.files.FilesModel(
            container.db, container.repos, container.files, platform.fileAccess(), platform.fileShelf(container), sync.files, uiScope, sync.peers, say = { toasts.show(it) },
        )
    }

    /** Sending files picked, dropped, pasted or shared; on the app's own scope, so a rotation doesn't drop them. */
    val sendFiles by lazy { com.iambishistha.omanote.ui.files.SendFiles(container.files, platform.fileAccess(), sync.peers, sync.connected, container.clock, container.scope) { toasts.show(it) } }

    val eventsModel: EventsModel by lazy {
        EventsModel(container.repos, eventActions, todoActions, container.clock, todayTicker.todayKey, uiScope, onError = { toasts.show(it) })
    }

    val bookmarksModel: BookmarksModel by lazy {
        BookmarksModel(container.repos, bookmarkActions, bookmarkCategoryActions, uiScope, onError = { toasts.show(it) })
    }

    val notesModel: NotesModel by lazy {
        NotesModel(container.repos, noteActions, noteFolderActions, container.clock, todayTicker.todayKey, uiScope, onError = { toasts.show(it) }, noteEdits = noteEdits)
    }

    val todosModel: TodosModel by lazy {
        TodosModel(container.repos, todoActions, folderActions, container.clock, todayTicker.todayKey, uiScope, onError = { toasts.show(it) })
    }

    /** Screen state holders run on the main thread and live as long as the process. */
    private val uiScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.Main.immediate)

    /**
     * Stops the graph's own work (the screens' models and the container's background jobs) and waits
     * for it, so the database can close with nothing still reading it (a closed SQLite under a running
     * query fails, or crashes natively). The desktop calls this on closing the window; the phone's
     * process just ends.
     */
    suspend fun stopWork() {
        uiScope.coroutineContext[kotlinx.coroutines.Job]?.cancelAndJoin()
        container.scope.coroutineContext[kotlinx.coroutines.Job]?.cancelAndJoin()
    }

    private companion object {
        const val CANVAS_WELCOME_SEEN = "canvas-welcome-seen"
    }
}
