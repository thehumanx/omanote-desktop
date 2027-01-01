package com.iambishistha.omanote

import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.layout.widthIn
import com.iambishistha.omanote.ui.shell.hasOpenFolder
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.ui.Alignment
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxSize
import com.iambishistha.omanote.ui.settings.coveredByBackgroundLayer
import kotlinx.coroutines.launch
import com.iambishistha.omanote.ui.canvas.CanvasScreen
import com.iambishistha.omanote.ui.events.EventsScreen
import com.iambishistha.omanote.ui.bookmarks.BookmarksScreen
import kotlinx.coroutines.cancel
import com.iambishistha.omanote.ui.shell.ToastHost
import com.iambishistha.omanote.ui.pages.PageScreen
import com.iambishistha.omanote.ui.notes.NotesScreen
import com.iambishistha.omanote.ui.components.LocalClock
import com.iambishistha.omanote.ui.components.LocalLinkPreviews
import com.iambishistha.omanote.ui.composer.ComposerSheet
import com.iambishistha.omanote.ui.composer.DraftMode
import com.iambishistha.omanote.ui.shell.AppShell
import com.iambishistha.omanote.ui.shell.Navigator
import com.iambishistha.omanote.ui.shell.Route
import com.iambishistha.omanote.ui.theme.OmanoteTheme
import com.iambishistha.omanote.ui.todos.TodosScreen
import com.iambishistha.omanote.ui.settings.CalendarSection
import kotlinx.coroutines.flow.map

/**
 * What the app's root needs from the window it runs in (the phone's activity, the desktop's
 * window): links, the system bars, reminder notices and status.
 */
interface AppHost {
    /** Opens links (in the app's own sheet on the phone when that's on; the browser on desktop). */
    val uriHandler: androidx.compose.ui.platform.UriHandler

    /** Wraps the app in the host's own composition locals (the phone's profile photo). */
    @Composable fun Locals(content: @Composable () -> Unit) = content()

    /** The status and navigation bar icons, light or dark to match the app's theme. */
    @Composable fun SystemBars(dark: Boolean) = Unit

    /** An opened link's sheet over every screen (phone). */
    @Composable fun LinkOverlay() = Unit

    /** The canvas's "Reminders" card lines (the phone's alarm and battery settings). */
    @Composable fun reminderNotices(): List<com.iambishistha.omanote.ui.shell.Notice> = emptyList()

    /** Settings → Reminders' status. */
    @Composable fun reminderStatus(): com.iambishistha.omanote.ui.settings.ReminderStatus
}

/**
 * The whole app: theme, scene, onboarding, the walkthrough, the shell and every section, an open
 * page. The phone's MainActivity and the desktop's window both show this.
 */
@Composable
fun OmanoteApp(graph: AppGraph, host: AppHost, openTodo: String? = null, onOpenTodoHandled: () -> Unit = {}, startRoute: Route? = null, startComposerOpen: Boolean = false, startPage: String? = null) = host.Locals {
            val hashtagUsages = graph.exploreModel.state.collectAsState().value.allUsages
            CompositionLocalProvider(androidx.compose.ui.platform.LocalUriHandler provides host.uriHandler, LocalClock provides graph.container.clock, com.iambishistha.omanote.ui.share.LocalShares provides graph.shareModel, com.iambishistha.omanote.ui.folders.LocalFolderViewModes provides graph.folderViewModes, LocalLinkPreviews provides graph.linkPreviews, com.iambishistha.omanote.ui.components.LocalHashtagUsages provides hashtagUsages, com.iambishistha.omanote.ui.todo.LocalCompleteTodoOnRowClick provides graph.userSettings.settings.collectAsState().value.completeTodoOnRowClick, com.iambishistha.omanote.ui.components.LocalEdgeBlur provides graph.userSettings.settings.collectAsState().value.edgeBlur, com.iambishistha.omanote.ui.canvas.LocalShowFolderTitles provides graph.userSettings.settings.collectAsState().value.showFolderTitles, com.iambishistha.omanote.ui.bookmarks.LocalLinkStyle provides graph.userSettings.settings.collectAsState().value.linkStyle, com.iambishistha.omanote.ui.shell.LocalSidebarStyle provides graph.userSettings.settings.collectAsState().value.sidebarStyle, com.iambishistha.omanote.ui.sync.LocalSyncMark provides syncMark(graph), com.iambishistha.omanote.ui.calendar.LocalTodosInCalendar provides graph.todosInCalendar) {
                val settings by graph.userSettings.settings.collectAsState()
                OmanoteTheme(dark = when (settings.themeMode) { "dark" -> true; "light" -> false; else -> androidx.compose.foundation.isSystemInDarkTheme() }, scene = settings.backgroundScene != "none", fontFamily = settings.fontFamily, textured = settings.sceneGrain != "off" && settings.texture != "plain", sceneId = settings.backgroundScene) {
                // Status and navigation bar icons follow omanote's theme, not the phone's: a light app on a
                // phone in dark mode would otherwise get white icons on a white page.
                val darkTheme = com.iambishistha.omanote.ui.theme.LocalDarkTheme.current
                host.SystemBars(darkTheme)
                // An opened link's sheet (its own window, so it sits over every screen).
                host.LinkOverlay()
                com.iambishistha.omanote.ui.share.SharePanelHost(graph.shareModel)
                // The scene sits behind everything (shell, pages, onboarding); page fills clear over it.
                androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().background(com.iambishistha.omanote.ui.theme.LocalBaseColors.current.canvas)) {
                val sceneDark = com.iambishistha.omanote.ui.theme.LocalDarkTheme.current
                val scene: @Composable () -> Unit = {
                    if (settings.backgroundScene == "none") com.iambishistha.omanote.ui.scene.PlainBackdrop(sceneDark, settings.texture, settings.sceneGrain)
                    else com.iambishistha.omanote.ui.scene.SceneBackdrop(settings.backgroundScene, sceneDark, grain = settings.sceneGrain, texture = settings.texture)
                }
                    val todayKey by graph.todayTicker.todayKey.collectAsState()
                    val folders by graph.repos.todoFolders.observeLive().collectAsState(emptyList())
                    val noteFolders by graph.repos.noteFolders.observeLive().collectAsState(emptyList())
                    val navigator = androidx.compose.runtime.saveable.rememberSaveable(saver = Navigator.Saver) { Navigator() }
                    // Debug only (the desktop's perf overlay): open a page by key, making one if there's none.
                    val perfScope = androidx.compose.runtime.rememberCoroutineScope()
                    com.iambishistha.omanote.platform.ActionProbe("open-page") {
                        perfScope.launch {
                            val id = graph.repos.pages.observeLive().first().firstOrNull()?.id ?: graph.pageActions.create(graph.todayTicker.todayKey.value).id
                            navigator.openPage(id)
                        }
                    }
                    // And a todo folder by key (F10), to see a folder open beside a page.
                    com.iambishistha.omanote.platform.ActionProbe("open-folder") {
                        graph.todosModel.state.value.cards.firstOrNull()?.folder?.id?.let { navigator.go(Route.Todos()); navigator.push(Route.Todos(it)) }
                    }
                    // And a past day on the canvas (F11), to see it named in the sidebar.
                    com.iambishistha.omanote.platform.ActionProbe("past-day") {
                        graph.canvasModel.selectDay(java.time.LocalDate.parse(graph.todayTicker.todayKey.value).minusDays(3).toString()); navigator.go(Route.Canvas)
                    }
                    remember(startRoute) { startRoute?.let { navigator.go(it) }; if (startComposerOpen) navigator.composerOpen = true; startPage?.let { navigator.openPage(it) } }
                    // Watched: a SideEffect's read of composerOpen wouldn't run again when it changed.
                    androidx.compose.runtime.LaunchedEffect(navigator) { androidx.compose.runtime.snapshotFlow { navigator.composerOpen }.collect { com.iambishistha.omanote.platform.OpenLayers.composer = it } }
                    // Settings' full-screen background previewer; kept open across a rotation.
                    var backgroundOpen by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(false) }
                    // Raised to close the previewer from outside, putting the old choice back (a reminder opening its todo).
                    var backgroundCloseRequests by remember { androidx.compose.runtime.mutableIntStateOf(0) }
                    // Once one hashtag is on three items, the avatar points the way to Explore; opening it ends the tip.
                    val exploreTag = remember(hashtagUsages) { com.iambishistha.omanote.ui.hints.tagWorthExploring(hashtagUsages) }
                    LaunchedEffect(exploreTag) { exploreTag?.let { graph.hints.offer(com.iambishistha.omanote.ui.hints.HintId.EXPLORE_TAG, "explore", "Everything tagged #$it is under Tags. Tap the circle in the top corner to find it.") } }
                    LaunchedEffect(navigator.current) { if (navigator.current is Route.Explore) graph.hints.done(com.iambishistha.omanote.ui.hints.HintId.EXPLORE_TAG) }
                    LaunchedEffect(openTodo) {
                        val id = openTodo ?: return@LaunchedEffect
                        // The editor opens on the canvas: the background previewer mustn't hide it.
                        if (backgroundOpen) backgroundCloseRequests++
                        navigator.go(Route.Canvas)
                        graph.canvasModel.openEditorById(id)
                        onOpenTodoHandled()
                    }
                    // In the shell the scene is drawn inside its recorded backdrop, so menus and sheets frost it;
                    // onboarding and an open page draw it themselves.
                    if (!settings.onboardingCompleted) scene()
                    if (!settings.onboardingCompleted) {
                        com.iambishistha.omanote.ui.onboarding.OnboardingScreen(graph.userSettings, onFinish = { graph.onOnboardingFinished() })
                        return@OmanoteTheme
                    }
                    // The walkthrough: the real shell on the practice canvas, under the spotlight, until it ends.
                    graph.practice?.let { practice ->
                        PracticeShell(graph, practice, todayKey, scene, settings.displayName, settings.themeMode, version = graph.platform.version)
                        return@OmanoteTheme
                    }
                    // The app's own scope, not this screen's: rotating or switching theme mid-import
                    // must not cancel it (and report a cancelled import as a bad file).
                    val ioScope = graph.container.scope
                    val exportFile = com.iambishistha.omanote.platform.rememberCreateFile("application/zip") { open ->
                        ioScope.launch(Dispatchers.IO) { graph.settingsModel.exportTo { open() } }
                    }
                    val importFile = com.iambishistha.omanote.platform.rememberOpenFile { open ->
                        ioScope.launch(Dispatchers.IO) { graph.settingsModel.importFrom { open() } }
                    }
                    var searchOpen by remember { mutableStateOf(false) }
                    // The settings group a link elsewhere leads to.
                    var settingsAt by remember { mutableStateOf<String?>(null) }
                    val pickFiles = com.iambishistha.omanote.platform.rememberFilesPicker { graph.sendFiles.send(it) }
                    com.iambishistha.omanote.ui.files.SendFilesQuestion(graph.sendFiles, graph.sync)
                    if (com.iambishistha.omanote.platform.isDesktop) androidx.compose.runtime.DisposableEffect(graph) {
                        com.iambishistha.omanote.platform.KeyShortcuts.paste = paste@{
                            val here = navigator.screen == Route.Canvas || navigator.screen == Route.Files
                            // Typing in an open page or in search: the paste is that field's.
                            val writing = com.iambishistha.omanote.platform.Typing.active && navigator.page != null && !navigator.composerOpen
                            if (!here || searchOpen || writing) return@paste false
                            graph.platform.copiedFiles().also { if (it.isNotEmpty()) graph.sendFiles.send(it) }.isNotEmpty()
                        }
                        onDispose { com.iambishistha.omanote.platform.KeyShortcuts.paste = null }
                    }
                    // A folder tapped on the canvas opens over the canvas, not on its own page.
                    var canvasFolder by androidx.compose.runtime.saveable.rememberSaveable(
                        stateSaver = androidx.compose.runtime.saveable.Saver<com.iambishistha.omanote.domain.FolderTarget?, List<String>>(
                            save = { t -> t?.let { listOf(it.kind, it.folderKey) } ?: emptyList() },
                            restore = { l -> if (l.size == 2) com.iambishistha.omanote.domain.FolderTarget(l[0], l[1]) else null },
                        ),
                    ) { mutableStateOf<com.iambishistha.omanote.domain.FolderTarget?>(null) }
                    val canvasAnchors = remember { com.iambishistha.omanote.ui.folders.FolderAnchors() }
                    // Whether the window has room for the right panel, as the shell last laid it out.
                    val panelFits = remember { androidx.compose.runtime.mutableStateOf(false) }
                    // What the panel holds when it isn't a page: a folder or a tag.
                    val panelItem = navigator.page?.let { com.iambishistha.omanote.ui.folders.PanelItem.of(it) }
                    val panelFolder = (panelItem as? com.iambishistha.omanote.ui.folders.PanelItem.Folder)?.target
                    // A folder opens in the panel, or (no room) lifts over the canvas.
                    val openFolder: (com.iambishistha.omanote.domain.FolderTarget) -> Unit = { target ->
                        if (panelFits.value) navigator.openPage(com.iambishistha.omanote.ui.folders.PanelItem.id(com.iambishistha.omanote.ui.folders.PanelItem.Folder(target))) else canvasFolder = target
                    }
                    // The composer opening with a folder in the panel starts in that folder.
                    LaunchedEffect(navigator) {
                        androidx.compose.runtime.snapshotFlow { navigator.composerOpen }.collect { open ->
                            val target = navigator.page?.let { com.iambishistha.omanote.ui.folders.PanelItem.of(it) as? com.iambishistha.omanote.ui.folders.PanelItem.Folder }?.target
                            if (open && target != null) intoFolder(graph, target)
                        }
                    }
                    if (navigator.screen != Route.Canvas && canvasFolder != null) canvasFolder = null
                    val version = graph.platform.version
                    // The window's tabs (desktop): the pages open in it and the links pinned to its sidebar.
                    val tabsState = com.iambishistha.omanote.ui.shell.LocalSideTabs.current
                    val sideTabs = tabsState?.let { sideTabsContent(graph, navigator, it) }
                    // While Settings' background previewer covers it, TalkBack can't reach the app beneath.
                    androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize().coveredByBackgroundLayer(backgroundOpen)) {
                    // A past day open on the canvas: the sidebar's Today row names it and offers the way back.
                    val viewedDay = graph.canvasModel.viewedDay.collectAsState().value
                    CompositionLocalProvider(com.iambishistha.omanote.ui.files.LocalMovingFiles provides graph.filesModel.moving, com.iambishistha.omanote.ui.components.LocalOpenTag provides { tag ->
                        if (panelFits.value) navigator.openPage(com.iambishistha.omanote.ui.folders.PanelItem.id(com.iambishistha.omanote.ui.folders.PanelItem.Tag(tag.lowercase()))) else navigator.go(Route.Explore(tag))
                    }) { AppShell(
                        sideTabs = sideTabs,
                        fillsWindow = navigator.screen == Route.Events && graph.eventsModel.view.collectAsState().value == com.iambishistha.omanote.ui.events.EventView.AGENDA,
                        canvasDay = viewedDay?.let { com.iambishistha.omanote.ui.canvas.sideDayLabel(it, todayKey) },
                        onCanvasToday = { graph.canvasModel.goToday(); navigator.go(Route.Canvas) },
                        profileName = settings.displayName,
                        // From a section, search opens on that section's kind.
                        onSearch = {
                            graph.searchModel.kind.value = when (navigator.screen) {
                                is Route.Todos -> com.iambishistha.omanote.ui.search.SearchKind.TODOS
                                is Route.Notes -> com.iambishistha.omanote.ui.search.SearchKind.NOTES
                                is Route.Bookmarks -> com.iambishistha.omanote.ui.search.SearchKind.BOOKMARKS
                                Route.Events -> com.iambishistha.omanote.ui.search.SearchKind.EVENTS
                                Route.Pages -> com.iambishistha.omanote.ui.search.SearchKind.PAGES
                                Route.Files -> com.iambishistha.omanote.ui.search.SearchKind.FILES
                                else -> com.iambishistha.omanote.ui.search.SearchKind.ALL
                            }
                            searchOpen = true
                        },
                        navigator = navigator,
                        backdrop = scene,
                        // Every section's floating add pill: it opens the composer in that section's kind.
                        screenLayer = { route ->
                            if (com.iambishistha.omanote.platform.isDesktop && (route == Route.Canvas || route == Route.Files)) com.iambishistha.omanote.ui.files.FileDropLayer(graph.sendFiles::send)
                        },
                        addPill = { route ->
                            fun open(mode: DraftMode, then: () -> Unit = {}) { graph.composerModel.openIn(mode); then(); navigator.composerOpen = true }
                            when (route) {
                                is Route.Todos -> {
                                    // With a folder open in place, the pill adds into it and says so.
                                    val name = route.folderId?.let { id -> graph.todosModel.state.value.cards.firstOrNull { it.folder.id == id }?.folder?.name }
                                    if (name == null) "Add a todo" to { open(DraftMode.TODO) } else "Add to $name" to { open(DraftMode.TODO) { graph.composerModel.folderText = name } }
                                }
                                // Inside a folder or category the composer starts in it; from the section, in none.
                                is Route.Notes -> (route.folder?.let { key -> "Add to " + (graph.notesModel.state.value.row(key)?.name ?: key) } ?: "Write a note") to {
                                    open(DraftMode.NOTE) { graph.composerModel.noteFolderText = route.folder?.let { key -> graph.notesModel.state.value.row(key)?.let { it.folder?.name.orEmpty() } ?: key }.orEmpty() }
                                }
                                is Route.Bookmarks -> (route.category?.let { key -> graph.bookmarksModel.state.value.row(key)?.name?.let { "Add to $it" } } ?: "Save a link") to {
                                    open(DraftMode.BOOKMARK) { graph.composerModel.bookmarkCategoryText = route.category?.let { key -> graph.bookmarksModel.state.value.row(key)?.category?.name }.orEmpty() }
                                }
                                Route.Events -> "Add an event" to { open(DraftMode.EVENT) }
                                Route.Files -> "Send files" to { graph.sendFiles.start(pickFiles) }
                                Route.Pages -> "New page" to { graph.pagesModel.create { navigator.openPage(it) } }
                                // A folder open over the canvas: the pill adds into it.
                                Route.Canvas -> (canvasFolder ?: panelFolder)?.let { target ->
                                    when (target.kind) {
                                        "todo" -> graph.todosModel.state.value.cards.firstOrNull { it.folder.id == target.folderKey }?.folder?.name?.let { name -> "Add to $name" to { open(DraftMode.TODO) { graph.composerModel.folderText = name } } }
                                        "note" -> graph.notesModel.state.value.row(target.folderKey)?.let { row -> "Add to ${row.name}" to { open(DraftMode.NOTE) { graph.composerModel.noteFolderText = row.folder?.name.orEmpty() } } }
                                        else -> graph.bookmarksModel.state.value.row(target.folderKey)?.let { row -> "Add to ${row.name}" to { open(DraftMode.BOOKMARK) { graph.composerModel.bookmarkCategoryText = row.category?.name.orEmpty() } } }
                                    }
                                }
                                else -> null
                            }
                        },
                        themeMode = settings.themeMode,
                        scene = settings.backgroundScene,
                        texture = settings.texture,
                        onScene = graph.settingsModel::setScene,
                        onThemeMode = { mode -> graph.userSettings.update { it.copy(themeMode = mode) } },
                        version = version,
                        counts = graph.sectionCounts.counts.collectAsState().value,
                        overlayOpen = searchOpen,
                        onCloseOverlay = { searchOpen = false; graph.searchModel.reset() },
                        // The open page: beside the screen with the sidebar showing, over everything without.
                        pageContent = { id, beside ->
                            when (val item = com.iambishistha.omanote.ui.folders.PanelItem.of(id)) {
                                null -> OpenPage(graph, id, beside, onClose = navigator::closePage)
                                else -> PanelCard(beside) {
                                    when (item) {
                                        is com.iambishistha.omanote.ui.folders.PanelItem.Tag -> com.iambishistha.omanote.ui.explore.TagPanel(item.tag, graph.exploreModel, graph.canvasModel, graph.toasts, onClose = navigator::closePage)
                                        is com.iambishistha.omanote.ui.folders.PanelItem.Folder -> {
                                            val target = item.target
                                            when (target.kind) {
                                                "todo" -> com.iambishistha.omanote.ui.todos.TodoFolderPanel(graph.todosModel, target.folderKey, graph.toasts, onAddTodo = { folderName ->
                                                    graph.composerModel.openIn(DraftMode.TODO)
                                                    graph.composerModel.folderText = folderName
                                                    navigator.composerOpen = true
                                                }, onClose = navigator::closePage)
                                                "note" -> com.iambishistha.omanote.ui.notes.NoteFolderPanel(graph.notesModel, target.folderKey, graph.toasts, onClose = navigator::closePage, onRenamed = { navigator.openPage(com.iambishistha.omanote.ui.folders.PanelItem.id(com.iambishistha.omanote.ui.folders.PanelItem.Folder(target.copy(folderKey = it)))) })
                                                else -> com.iambishistha.omanote.ui.bookmarks.BookmarkCategoryPanel(graph.bookmarksModel, target.folderKey, graph.toasts, onClose = navigator::closePage)
                                            }
                                        }
                                    }
                                }
                            }
                        },
                        overlay = {
                            com.iambishistha.omanote.ui.search.GlobalSearch(
                                visible = searchOpen,
                                model = graph.searchModel,
                                onOpen = { hit ->
                                    searchOpen = false
                                    graph.searchModel.reset()
                                    when (hit.kind) {
                                        com.iambishistha.omanote.ui.search.SearchKind.PAGES -> navigator.openPage(hit.id)
                                        else -> {
                                            // Everything else opens on its day's canvas; a todo opens its editor there too.
                                            // It scrolls into view and glows there; a todo that isn't on that day opens its editor.
                                            graph.canvasModel.selectDay(hit.dateKey)
                                            navigator.go(Route.Canvas)
                                            val isTodo = hit.kind == com.iambishistha.omanote.ui.search.SearchKind.TODOS
                                            graph.canvasModel.revealItem(hit.id) { if (isTodo) graph.canvasModel.openEditorById(hit.id) }
                                        }
                                    }
                                },
                                onClose = { searchOpen = false; graph.searchModel.reset() },
                            )
                        },
                        hints = graph.hints,
                        onStartTour = graph::startTour,
                        tourHidden = graph.tourPrefs.hidden.collectAsState().value,
                        onHideTour = graph.tourPrefs::hide,
                        todayKey = todayKey,
                        toasts = graph.toasts,
                        screen = { route ->
                            val fits = com.iambishistha.omanote.ui.shell.LocalPanelFits.current
                            androidx.compose.runtime.SideEffect { panelFits.value = fits }
                            when (route) {
                                Route.Canvas -> androidx.compose.runtime.CompositionLocalProvider(com.iambishistha.omanote.ui.folders.LocalFolderAnchors provides canvasAnchors) {
                                    CanvasScreen(
                                    graph.canvasModel, graph.toasts, folders, host.reminderNotices(),
                                    name = settings.displayName,
                                    // A folder opens where it was tapped: lifted over the canvas.
                                    onOpenFolder = openFolder,
                                    onOpenPage = { navigator.openPage(it) },
                                    onOpenInsights = { navigator.push(Route.Insights) },
                                    onOpenComposer = { mode ->
                                        mode?.let { graph.composerModel.openIn(it) }
                                        navigator.composerOpen = true
                                    },
                                    draft = { graph.composerModel.firstLine },
                                    getStarted = graph.getStarted.state.collectAsState().value,
                                    onDismissGetStarted = graph.getStarted::dismiss,
                                    files = graph.filesModel,
                                    onOpenFiles = { navigator.push(Route.Files) },
                                    calendarNotices = if (graph.calendarModel?.settings?.collectAsState()?.value?.let { it.account != null && it.needsSignIn && !it.paused } != true) emptyList()
                                    else listOf(com.iambishistha.omanote.ui.shell.Notice("Google needs you to sign in again.", "What you change here is kept and sent afterwards.") { settingsAt = "calendar"; navigator.go(Route.Settings) }),
                                    onHowToShare = { navigator.push(Route.Guide("saving-from-other-apps")) },
                                    avatar = {
                                        // The two 48dp targets touch; their 40dp discs keep an 8dp gap.
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            com.iambishistha.omanote.ui.search.SearchButton { searchOpen = true }
                                            com.iambishistha.omanote.ui.shell.AvatarButton()
                                        }
                                    },
                                )
                                    androidx.activity.compose.BackHandler(enabled = canvasFolder != null) { canvasFolder = null }
                                    com.iambishistha.omanote.ui.folders.LiftedFolderLayer(canvasFolder, canvasAnchors, onClose = { canvasFolder = null }) { key, lifted ->
                                        val target = key as com.iambishistha.omanote.domain.FolderTarget
                                        when (target.kind) {
                                            "todo" -> com.iambishistha.omanote.ui.todos.TodoFolderLifted(graph.todosModel, target.folderKey, graph.toasts, onAddTodo = { folderName ->
                                                graph.composerModel.openIn(DraftMode.TODO)
                                                graph.composerModel.folderText = folderName
                                                navigator.composerOpen = true
                                            }, lifted = lifted)
                                            "note" -> com.iambishistha.omanote.ui.notes.NoteFolderLifted(graph.notesModel, target.folderKey, graph.toasts, lifted, onRenamed = { canvasFolder = target.copy(folderKey = it) })
                                            else -> com.iambishistha.omanote.ui.bookmarks.BookmarkCategoryLifted(graph.bookmarksModel, target.folderKey, graph.toasts, lifted)
                                        }
                                    }
                                }
                                // One folder open at a time: opening another replaces it, so back folds it.
                                is Route.Todos -> TodosScreen(
                                    graph.todosModel,
                                    route.folderId,
                                    graph.toasts,
                                    onOpenFolder = { if (navigator.screen.hasOpenFolder) navigator.replace(Route.Todos(it)) else navigator.push(Route.Todos(it)) },
                                    onCloseFolder = { navigator.back() },
                                    onAddTodo = { folderName ->
                                        graph.composerModel.openIn(DraftMode.TODO)
                                        graph.composerModel.folderText = folderName
                                        navigator.composerOpen = true
                                    },
                                )
                                is Route.Notes -> NotesScreen(
                                    graph.notesModel,
                                    route.folder,
                                    graph.toasts,
                                    onOpenFolder = { if (navigator.screen.hasOpenFolder) navigator.replace(Route.Notes(it)) else navigator.push(Route.Notes(it)) },
                                    onFolderChanged = { name -> if (name == null) navigator.back() else navigator.replace(Route.Notes(name)) },
                                    onCloseFolder = { navigator.back() },
                                    onAddNote = { folderName ->
                                        graph.composerModel.openIn(DraftMode.NOTE)
                                        graph.composerModel.noteFolderText = folderName.orEmpty()
                                        navigator.composerOpen = true
                                    },
                                )
                                is Route.Bookmarks -> BookmarksScreen(
                                    graph.bookmarksModel,
                                    route.category,
                                    graph.toasts,
                                    onOpenCategory = { if (navigator.screen.hasOpenFolder) navigator.replace(Route.Bookmarks(it)) else navigator.push(Route.Bookmarks(it)) },
                                    onAddBookmark = { name -> graph.composerModel.openIn(DraftMode.BOOKMARK); graph.composerModel.bookmarkCategoryText = name.orEmpty(); navigator.composerOpen = true },
                                    onCategoryChanged = { key -> if (key == null) navigator.back() else navigator.replace(Route.Bookmarks(key)) },
                                    onCloseCategory = { navigator.back() },
                                )
                                Route.Pages -> com.iambishistha.omanote.ui.pages.PagesScreen(graph.pagesModel, graph.toasts, onOpenPage = { navigator.openPage(it) })
                                Route.Files -> com.iambishistha.omanote.ui.files.FilesScreen(
                                    graph.filesModel, graph.toasts, todayKey,
                                    paired = graph.sync.peers.collectAsState(initial = null).value?.isNotEmpty() ?: true,
                                    onPair = { graph.sendFiles.start(pickFiles) },
                                )
                                Route.Events -> {
                                    EventsScreen(
                                        graph.eventsModel, graph.toasts,
                                        onAddEvent = { graph.composerModel.openIn(DraftMode.EVENT); navigator.composerOpen = true },
                                        onOpenTodo = { graph.todosModel.openEditor(it) },
                                        onPlanTodo = { day, time -> graph.composerModel.planTodo(day, time); navigator.composerOpen = true },
                                    )
                                    com.iambishistha.omanote.ui.todos.TodoEditorHost(graph.todosModel)
                                }
                                is Route.Explore -> {
                                    // A tag opened from somewhere (a tap on it in a note or todo): filtered to it, its items open.
                                    LaunchedEffect(route.hashtag) { route.hashtag?.let { graph.exploreModel.filter.value = listOf(it); graph.exploreModel.selected.value = it.lowercase() } }
                                    // The web keeps Explore's filter in the screen, so leaving Explore resets it.
                                    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { graph.exploreModel.reset() } }
                                    com.iambishistha.omanote.ui.explore.ExploreScreen(graph.exploreModel, graph.canvasModel, graph.toasts, onOpenTag = if (fits) { tag -> navigator.openPage(com.iambishistha.omanote.ui.folders.PanelItem.id(com.iambishistha.omanote.ui.folders.PanelItem.Tag(tag))) } else null)
                                }
                                Route.Settings -> com.iambishistha.omanote.ui.settings.SettingsScreen(
                                    graph.settingsModel,
                                    onOpenBackground = { backgroundOpen = true },
                                    onResetTips = { graph.hints.reset(); graph.toasts.show("Tips are back") },
                                    onExport = { exportFile("omanote-export-$todayKey.zip") },
                                    onImport = { importFile(arrayOf("application/zip", "application/json", "application/octet-stream")) },
                                    reminderStatus = host.reminderStatus(),
                                    openAt = settingsAt,
                                    onOpened = { settingsAt = null },
                                    calendar = graph.calendarModel?.let { model -> { CalendarPane(model, graph.container.clock) } },
                                    sync = {
                                        val peers by graph.sync.peers.collectAsState(initial = emptyList())
                                        val status by graph.sync.status.collectAsState()
                                        val connected by graph.sync.connected.collectAsState()
                                        var pairing by remember { mutableStateOf(false) }
                                        val state = com.iambishistha.omanote.ui.sync.SyncSettingsState(
                                            peers.map { com.iambishistha.omanote.ui.sync.PairedDevice(it.deviceId, it.name, it.lastSyncedAt, it.deviceId in connected) },
                                            status,
                                            graph.container.clock.now(),
                                        )
                                        com.iambishistha.omanote.ui.sync.SyncSection(state, onPair = { pairing = true }, onUnpair = graph.sync::unpair, onChoose = graph.sync::choose)
                                        graph.platform.receivedFolder?.let { usual ->
                                            com.iambishistha.omanote.ui.sync.ReceivedFilesRow(settings.filesFolder?.let { java.io.File(it) } ?: usual, usual) { chosen ->
                                                graph.userSettings.update { it.copy(filesFolder = chosen?.path) }
                                                graph.sync.files?.lookAgain()
                                            }
                                        }
                                        if (pairing) com.iambishistha.omanote.ui.sync.PairSheet(graph.sync, onClose = { pairing = false })
                                    },
                                )
                                is Route.Guide -> androidx.compose.runtime.key(route.topic) { com.iambishistha.omanote.ui.guide.GuideScreen(route.topic, onOpenTopic = { navigator.push(Route.Guide(it)) }, onTurnPage = { navigator.replace(Route.Guide(it)) }) }
                                Route.Updates -> com.iambishistha.omanote.ui.guide.UpdatesScreen()
                                Route.Trash -> com.iambishistha.omanote.ui.trash.TrashScreen(graph.trashModel, graph.toasts)
                                Route.Insights -> com.iambishistha.omanote.ui.insights.InsightsScreen(
                                    graph.insightsModel,
                                    onOpenDay = { key -> graph.canvasModel.selectDay(key); navigator.go(Route.Canvas) },
                                    onOpenItem = { item ->
                                        graph.canvasModel.selectDay(item.dateKey)
                                        navigator.go(Route.Canvas)
                                        // As search does: a todo not shown on that day opens its editor instead.
                                        graph.canvasModel.revealItem(item.id) { if (item.kind == com.iambishistha.omanote.domain.ResurfaceKind.TODO) graph.canvasModel.openEditorById(item.id) }
                                    },
                                )
                                else -> Unit
                            }
                        },
                        composer = { onClose ->
                            // Each kind's folders for the composer's folder tab, with their counts.
                            val todoCards by graph.todosModel.state.collectAsState()
                            val noteRows by graph.notesModel.state.collectAsState()
                            val bookmarkRows by graph.bookmarksModel.state.collectAsState()
                            ComposerSheet(
                                graph.composerModel, folders, if (navigator.screen == Route.Canvas) graph.canvasModel.state.collectAsState().value.dateKey else todayKey, { graph.composerModel.persistDraft(); graph.composerModel.slot = null; onClose() },
                                noteFolders = noteFolders,
                                choices = { mode ->
                                    when (mode) {
                                        DraftMode.TODO -> todoCards.cards.map { com.iambishistha.omanote.ui.composer.FolderChoice(it.folder.name, it.folder.name, it.folder.icon, it.folder.color, it.folder.pinned == true, (it.total - it.done).takeIf { n -> n > 0 }) }
                                        DraftMode.NOTE -> noteRows.rows.map { com.iambishistha.omanote.ui.composer.FolderChoice(it.folder?.name.orEmpty(), it.name, it.folder?.icon, it.folder?.color, it.folder?.pinned == true) }
                                        DraftMode.BOOKMARK -> bookmarkRows.rows.map { com.iambishistha.omanote.ui.composer.FolderChoice(it.category?.name.orEmpty(), it.name, it.category?.icon, it.category?.color, it.category?.pinned == true) }
                                        DraftMode.EVENT -> emptyList()
                                    }
                                },
                            )
                        },
                    ) }
                    }
                    // Settings' Background, full screen over everything (spec 2026-11-20-android-background-previewer).
                    com.iambishistha.omanote.ui.settings.BackgroundLayer(
                        backgroundOpen,
                        settings,
                        apply = { c -> graph.settingsModel.setScene(c.scene); graph.settingsModel.setTexture(c.texture); graph.settingsModel.setThemeMode(c.themeMode) },
                        onDone = { backgroundOpen = false },
                        closeRequests = backgroundCloseRequests,
                    )
                    // Skip or Done on the tour's intro or end card: that card's scene fades off the canvas.
                    CompositionLocalProvider(com.iambishistha.omanote.ui.tour.LocalTourBackdrop provides scene) {
                        com.iambishistha.omanote.ui.tour.TourCardExit(graph.cardExitPending, onDone = { graph.cardExitPending = false })
                    }
                }
                }
            }
}

/**
 * The walkthrough's practice canvas (spec 2026-11-17-android-walkthrough-design): the real shell,
 * canvas and composer on [practice]'s throwaway data, inside the tour's spotlight. Only the canvas
 * can open; however the tour ends, [AppGraph.endTour] discards it.
 */
@Composable
internal fun PracticeShell(graph: AppGraph, practice: com.iambishistha.omanote.data.practice.PracticeSession, todayKey: String, scene: @Composable () -> Unit, name: String, themeMode: String, version: String) {
    val navigator = remember(practice) { Navigator { it == Route.Canvas } }
    val folders by practice.repos.todoFolders.observeLive().collectAsState(emptyList())
    com.iambishistha.omanote.ui.tour.ProvidePracticeLocals(graph, practice) {
        // The intro and end cards stand on the app's own scene, as screens of their own.
        androidx.compose.runtime.CompositionLocalProvider(com.iambishistha.omanote.ui.tour.LocalTourBackdrop provides scene) {
        com.iambishistha.omanote.ui.tour.TourHost(graph.tour, onLeave = graph::endTour) {
            AppShell(
                todayKey = todayKey,
                toasts = graph.toasts,
                navigator = navigator,
                backdrop = scene,
                themeMode = themeMode,
                version = version,
                screen = {
                    CanvasScreen(
                        practice.canvasModel, graph.toasts, folders, emptyList(),
                        name = name,
                        onOpenComposer = { mode -> mode?.let { practice.composerModel.openIn(it) }; navigator.composerOpen = true },
                        avatar = { com.iambishistha.omanote.ui.shell.AvatarButton() },
                    )
                },
                composer = { onClose ->
                    ComposerSheet(practice.composerModel, folders, practice.canvasModel.state.collectAsState().value.dateKey, onClose)
                },
            )
        }
        }
    }
}

/** The open page [id]: its model for as long as it's open, saved before its scope ends however it's left. */
/** The panel's card around a folder or tag: the page's own, beside the screen or (no room) over it. */
@Composable
private fun PanelCard(beside: Boolean, content: @Composable () -> Unit) {
    val c = com.iambishistha.omanote.ui.theme.Omanote.colors
    if (beside) {
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize()) { content() }
    } else {
        androidx.compose.foundation.layout.Box(
            androidx.compose.ui.Modifier.fillMaxSize().background(c.canvas).then(androidx.compose.ui.Modifier.safeDrawingPadding()).then(androidx.compose.ui.Modifier.padding(16.dp))
                .then(androidx.compose.ui.Modifier.clip(androidx.compose.foundation.shape.RoundedCornerShape(com.iambishistha.omanote.ui.theme.SurfaceRadius)).background(c.surfaceRaised)),
        ) { content() }
    }
}

/** The composer opening with [target] in the panel: in its kind (unless the kind showing has words in it), with the folder chosen. */
private fun intoFolder(graph: AppGraph, target: com.iambishistha.omanote.domain.FolderTarget) {
    val composer = graph.composerModel
    val kind = when (target.kind) {
        "todo" -> DraftMode.TODO
        "note" -> DraftMode.NOTE
        else -> DraftMode.BOOKMARK
    }
    if (composer.mode != kind && !composer.canSave) composer.openIn(kind)
    if (composer.mode != kind) return
    when (kind) {
        DraftMode.TODO -> graph.todosModel.state.value.cards.firstOrNull { it.folder.id == target.folderKey }?.folder?.name?.let { composer.folderText = it }
        DraftMode.NOTE -> graph.notesModel.state.value.row(target.folderKey)?.let { composer.noteFolderText = it.folder?.name.orEmpty() }
        else -> graph.bookmarksModel.state.value.row(target.folderKey)?.let { composer.bookmarkCategoryText = it.category?.name.orEmpty() }
    }
}

@Composable
private fun OpenPage(graph: AppGraph, id: String, beside: Boolean, onClose: () -> Unit) {
    val (pageModel, pageScope) = remember(id) { graph.openPage(id) }
    // However the page is left (back, close, another page, a notification opening something else), its last edit is saved before its scope ends.
    DisposableEffect(id) { onDispose { graph.closePage(pageModel, pageScope) } }
    if (beside) PageScreen(pageModel, graph.toasts, onClose = onClose, beside = true)
    else androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.TopCenter) {
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.widthIn(max = com.iambishistha.omanote.ui.shell.LocalContentMaxWidth.current).fillMaxSize()) {
            PageScreen(pageModel, graph.toasts, onClose = onClose)
        }
    }
}

/** Settings → Google Calendar, kept up to date: "2 min ago" moves on while you look at it. */
@Composable
private fun androidx.compose.foundation.layout.ColumnScope.CalendarPane(model: com.iambishistha.omanote.ui.calendar.CalendarModel, clock: com.iambishistha.omanote.domain.Clock) {
    val settings = model.settings.collectAsState().value ?: return
    val now by androidx.compose.runtime.produceState(clock.now(), settings.lastSyncedAt) { while (true) { value = clock.now(); kotlinx.coroutines.delay(20_000) } }
    CalendarSection(
        com.iambishistha.omanote.ui.settings.CalendarSectionState(settings, model.status.collectAsState().value, model.connecting.collectAsState().value, model.problem.collectAsState().value, now),
        remember(model) { com.iambishistha.omanote.ui.settings.CalendarSectionActions(model::connect, model::cancel, model::syncNow, model::setKeepInSync, model::setTickMeetings, model::disconnect) },
    )
}

/** Sync's state for the avatar's mark and the profile menu: the paired devices, which are connected, and when each last synced. */
@Composable
private fun syncMark(graph: AppGraph): com.iambishistha.omanote.ui.sync.SyncMarkState {
    val peers = graph.sync.peers.collectAsState(initial = emptyList()).value
    val connected = graph.sync.connected.collectAsState().value
    return com.iambishistha.omanote.ui.sync.SyncMarkState(
        graph.sync.status.collectAsState().value,
        peers.isNotEmpty(),
        connected.isNotEmpty(),
        peers.map { com.iambishistha.omanote.ui.sync.PairedDevice(it.deviceId, it.name, it.lastSyncedAt, it.deviceId in connected) },
    )
}

/**
 * The sidebar's tabs from [tabs]: each open page by its title and each pinned bookmark by its title
 * and site icon. Opening a page gives it a tab; closing it closes the tab; a page or bookmark that's
 * gone (deleted here or on another device) loses its tab.
 */
@Composable
private fun sideTabsContent(graph: AppGraph, navigator: Navigator, tabs: com.iambishistha.omanote.ui.shell.SideTabs): com.iambishistha.omanote.ui.shell.SideTabsContent {
    val pages by remember(graph) { graph.repos.pages.observeLive() }.collectAsState(initial = null)
    val links by remember(graph) { graph.repos.bookmarks.observeLive() }.collectAsState(initial = null)
    val uri = androidx.compose.ui.platform.LocalUriHandler.current
    // Only pages become tabs: a folder or tag in the panel is passing through.
    androidx.compose.runtime.LaunchedEffect(navigator.page) { navigator.page?.takeIf { com.iambishistha.omanote.ui.folders.PanelItem.of(it) == null }?.let(tabs::openPage) }
    DisposableEffect(navigator, tabs) {
        navigator.onPageClosed = tabs::closePage
        onDispose { navigator.onPageClosed = null }
    }
    // A pin's address: its own, or its bookmark's.
    fun pinUrl(id: String): String? = com.iambishistha.omanote.ui.shell.pinAddress(id)?.first ?: links?.find { it.id == id }?.url
    androidx.compose.runtime.LaunchedEffect(pages, links) { tabs.keepOnly(pages?.map { it.id }?.toSet(), links?.map { it.id }?.toSet()) }
    return com.iambishistha.omanote.ui.shell.SideTabsContent(
        // A pinned page has its row under Pinned already, so it isn't listed again under Open.
        pages = tabs.pages.mapNotNull { id -> pages?.find { it.id == id && it.pinned != true }?.let(::pageTab) },
        // The oldest first, so a row never moves when a page is edited.
        pinnedPages = pages.orEmpty().filter { it.pinned == true }.sortedBy { it.createdAt }.map(::pageTab),
        onUnpinPage = { id -> pages?.find { it.id == id }?.let(graph.pagesModel::togglePin) },
        shownPage = navigator.page,
        onOpenPage = navigator::openPage,
        onClosePage = { id -> if (navigator.page == id) navigator.closePage() else tabs.closePage(id) },
        onNewPage = { graph.pagesModel.create { navigator.openPage(it) } },
        links = tabs.links.mapNotNull { id ->
            com.iambishistha.omanote.ui.shell.pinAddress(id)?.let { (url, title) ->
                val host = runCatching { java.net.URI(url).host?.removePrefix("www.") }.getOrNull()
                return@mapNotNull com.iambishistha.omanote.ui.shell.SideTab(id, title ?: host ?: url, host?.let { "https://$it/favicon.ico" })
            }
            links?.find { it.id == id }?.let { b ->
                val host = runCatching { com.iambishistha.omanote.domain.prettyHostname(b.url) }.getOrNull().orEmpty()
                com.iambishistha.omanote.ui.shell.SideTab(id, b.title.trim().ifEmpty { host.ifEmpty { b.url } }, b.faviconUrl?.trim()?.ifEmpty { null })
            }
        },
        shownLink = tabs.openLink?.let { open -> tabs.links.firstOrNull { id -> pinUrl(id)?.let { sameAddress(it, open) } == true } },
        onOpenLink = { id -> pinUrl(id)?.takeIf { it.startsWith("http") }?.let { runCatching { uri.openUri(it) } } },
        onUnpin = tabs::unpin,
        openLink = tabs.openLink?.takeIf { open -> tabs.links.none { id -> pinUrl(id)?.let { sameAddress(it, open) } == true } }?.let { open ->
            val host = runCatching { java.net.URI(open).host?.removePrefix("www.") }.getOrNull()
            com.iambishistha.omanote.ui.shell.SideTab("open-link", tabs.openLinkTitle?.trim()?.ifEmpty { null } ?: host ?: open, host?.let { "https://$it/favicon.ico" })
        },
        onCloseLink = { tabs.closeLink() },
    )
}


private fun pageTab(page: com.iambishistha.omanote.domain.Page) =
    com.iambishistha.omanote.ui.shell.SideTab(page.id, page.title?.trim()?.ifEmpty { null } ?: "Untitled page")

/** Two addresses for the same page, whatever their scheme, www or trailing slash. */
internal fun sameAddress(a: String, b: String): Boolean {
    fun norm(u: String) = u.trim().substringAfter("://").removePrefix("www.").trimEnd('/')
    return norm(a).equals(norm(b), ignoreCase = true)
}
