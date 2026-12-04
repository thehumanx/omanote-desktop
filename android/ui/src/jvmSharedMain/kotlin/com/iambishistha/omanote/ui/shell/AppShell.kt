package com.iambishistha.omanote.ui.shell

import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.layout.onSizeChanged
import com.iambishistha.omanote.ui.hints.hintAnchor

import com.iambishistha.omanote.ui.components.quickReturn
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsTopHeight
import com.iambishistha.omanote.ui.theme.Motion
import com.iambishistha.omanote.ui.theme.backdropSource
import androidx.compose.animation.core.tween
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.onClick
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.iambishistha.omanote.ui.tour.tourAnchor
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.animation.togetherWith
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.domain.fromDateKey
import com.iambishistha.omanote.ui.icons.Lucide
import com.iambishistha.omanote.ui.theme.Omanote
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs




/**
 * The app's frame: the date row at the top on the canvas, the screen for the current
 * route, the floating bottom nav, the composer sheet and the toasts. Screens are slots so
 * the frame can be tested on its own.
 */
@Composable
fun AppShell(
    todayKey: String,
    toasts: ToastQueue,
    screen: @Composable (Route) -> Unit,
    composer: @Composable (onClose: () -> Unit) -> Unit,
    navigator: Navigator = remember { Navigator() },
    themeMode: String = "system",
    onThemeMode: (String) -> Unit = {},
    version: String = "",
    /** The background scene, drawn behind everything when one is set. */
    backdrop: @Composable () -> Unit = {},
    /** The avatar sheet's counts beside each section. */
    counts: SectionCounts = SectionCounts(0, 0, 0, 0),
    /** Drawn over everything but toasts: global search. */
    overlay: @Composable () -> Unit = {},
    /** A section's floating add pill: its words and what it opens, or null where there's none. */
    addPill: (Route) -> Pair<String, () -> Unit>? = { null },
    /** Opens global search; null leaves the search button off the section headings. */
    onSearch: (() -> Unit)? = null,
    /** The background scene and texture, and picking another, for the profile drawer's swatches. */
    scene: String? = null,
    texture: String = "grain",
    onScene: (String) -> Unit = {},
    /** The first-use tips; null (tests, previews) shows none. */
    hints: com.iambishistha.omanote.ui.hints.HintStore? = null,
    /** Whether [overlay] (global search) is up, so no tip shows over it. */
    overlayOpen: Boolean = false,
    /** Closes [overlay] (a sidebar click while search is open goes to that section). */
    onCloseOverlay: () -> Unit = {},
    /** "Start walkthrough" in the profile menu; null leaves it out (the practice shell, tests). */
    onStartTour: (() -> Unit)? = null,
    tourHidden: Boolean = false,
    onHideTour: () -> Unit = {},
    /** The name beside the avatar in the desktop's sidebar. */
    profileName: String = "",
) {
    val c = Omanote.colors
    BackHandler(enabled = navigator.canGoBack && !navigator.composerOpen) { navigator.back() }
    val keyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var sheetOpen by remember { mutableStateOf(false) }
    // The desktop's sidebar (spec 2026-12-02-desktop-sidebar-design), sized by the window; never on the phone.
    var shellWidth by remember { mutableStateOf(0.dp) }
    val sideMode = sideNavMode(LocalSideNav.current, shellWidth)

    val headingActions = remember { HeadingActionsSlot() }
    val shellOverlay = remember { ShellOverlaySlot() }
    // The tips stay away from anything the person is in: the drawer, the composer, an open folder, the page row.
    var pullShowing by remember { mutableStateOf(false) }
    val backdropSrc = com.iambishistha.omanote.ui.theme.rememberBackdropSource()
    val density = LocalDensity.current
    // The desktop's keyboard shortcuts (the window passes its keys here): Ctrl+N writes, Ctrl+K or
    // Ctrl+F searches, Ctrl+, opens Settings, Ctrl+1…6 the sections in the sidebar's order.
    if (com.iambishistha.omanote.platform.isDesktop) {
        val latestSearch by androidx.compose.runtime.rememberUpdatedState(onSearch)
        androidx.compose.runtime.DisposableEffect(navigator) {
            com.iambishistha.omanote.platform.KeyShortcuts.handler = handler@{ e ->
                if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown || !e.isCtrlPressed) return@handler false
                val sections = listOf(Route.Canvas, Route.Todos(), Route.Notes(), Route.Pages, Route.Bookmarks(), Route.Events)
                val number = listOf(androidx.compose.ui.input.key.Key.One, androidx.compose.ui.input.key.Key.Two, androidx.compose.ui.input.key.Key.Three, androidx.compose.ui.input.key.Key.Four, androidx.compose.ui.input.key.Key.Five, androidx.compose.ui.input.key.Key.Six).indexOf(e.key)
                when {
                    e.key == androidx.compose.ui.input.key.Key.N -> { navigator.composerOpen = true; true }
                    e.key == androidx.compose.ui.input.key.Key.K || e.key == androidx.compose.ui.input.key.Key.F -> latestSearch?.let { it(); true } ?: false
                    e.key == androidx.compose.ui.input.key.Key.Comma -> { navigator.go(Route.Settings); true }
                    number >= 0 -> { navigator.go(sections[number]); true }
                    else -> false
                }
            }
            onDispose { com.iambishistha.omanote.platform.KeyShortcuts.handler = null }
        }
    }
    Box(Modifier.fillMaxSize().background(c.canvas).onSizeChanged { shellWidth = with(density) { it.width.toDp() } }) { ShellHints(hints, blocked = sheetOpen || navigator.composerOpen || navigator.current is Route.Page || pullShowing || shellOverlay.content != null || overlayOpen || keyboardOpen) { androidx.compose.runtime.CompositionLocalProvider(com.iambishistha.omanote.ui.theme.LocalBackdrop provides backdropSrc) {
        // The scene and screen, recorded so overlays above can frost what's behind them.
        Box(Modifier.fillMaxSize().backdropSource(backdropSrc)) { androidx.compose.runtime.CompositionLocalProvider(com.iambishistha.omanote.ui.theme.LocalInsideBackdrop provides true) {
        // An open page frosts the scene behind it (Android 12+), easing in and out with the page.
        val pageBlur by androidx.compose.animation.core.animateFloatAsState(if (navigator.current is Route.Page) 1f else 0f, tween(Motion.SLOW, easing = Motion.EaseOut), label = "page-blur")
        // An open folder frosts the screen and the scene behind it (Android 12+), easing in and out with the fold.
        // It frosts in with the lift and clears at once on closing, so the folder's glide home is sharp.
        val folderBlur by androidx.compose.animation.core.animateFloatAsState(
            if (shellOverlay.frosted) 1f else 0f,
            if (shellOverlay.frosted) tween(com.iambishistha.omanote.ui.folders.FOLD_MS, easing = Motion.EaseOut) else androidx.compose.animation.core.snap(),
            label = "folder-blur",
        )
        val blurs = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
        val sceneBlur = maxOf(pageBlur, folderBlur)
        Box(Modifier.fillMaxSize().then(if (blurs && sceneBlur > 0.01f) Modifier.blur((24f * sceneBlur).dp) else Modifier)) { backdrop() }
        val density = LocalDensity.current
    // The desktop's keyboard shortcuts (the window passes its keys here): Ctrl+N writes, Ctrl+K or
    // Ctrl+F searches, Ctrl+, opens Settings, Ctrl+1…6 the sections in the sidebar's order.
    if (com.iambishistha.omanote.platform.isDesktop) {
        val latestSearch by androidx.compose.runtime.rememberUpdatedState(onSearch)
        androidx.compose.runtime.DisposableEffect(navigator) {
            com.iambishistha.omanote.platform.KeyShortcuts.handler = handler@{ e ->
                if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown || !e.isCtrlPressed) return@handler false
                val sections = listOf(Route.Canvas, Route.Todos(), Route.Notes(), Route.Pages, Route.Bookmarks(), Route.Events)
                val number = listOf(androidx.compose.ui.input.key.Key.One, androidx.compose.ui.input.key.Key.Two, androidx.compose.ui.input.key.Key.Three, androidx.compose.ui.input.key.Key.Four, androidx.compose.ui.input.key.Key.Five, androidx.compose.ui.input.key.Key.Six).indexOf(e.key)
                when {
                    e.key == androidx.compose.ui.input.key.Key.N -> { navigator.composerOpen = true; true }
                    e.key == androidx.compose.ui.input.key.Key.K || e.key == androidx.compose.ui.input.key.Key.F -> latestSearch?.let { it(); true } ?: false
                    e.key == androidx.compose.ui.input.key.Key.Comma -> { navigator.go(Route.Settings); true }
                    number >= 0 -> { navigator.go(sections[number]); true }
                    else -> false
                }
            }
            onDispose { com.iambishistha.omanote.platform.KeyShortcuts.handler = null }
        }
    }
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        val pull = remember(density) { PullNavState(with(density) { 88.dp.toPx() }, scope) }
        androidx.compose.runtime.SideEffect { pullShowing = pull.showing }
        // The walkthrough's steps that end here: the composer opening, and the sections opening either way.
        val tour = com.iambishistha.omanote.ui.tour.LocalTour.current
        androidx.compose.runtime.LaunchedEffect(navigator.composerOpen, tour) { tour?.report(if (navigator.composerOpen) com.iambishistha.omanote.ui.tour.TourEvent.ComposerOpened else com.iambishistha.omanote.ui.tour.TourEvent.ComposerClosed) }
        // The pull and photo steps end when what they opened (the page row, the menu) closes again, so
        // the next card never lands on top of it and the menu can be looked around first.
        var pullWasOpen by remember { mutableStateOf(false) }
        androidx.compose.runtime.LaunchedEffect(pull.open, tour) {
            if (pull.open) pullWasOpen = true else if (pullWasOpen) { pullWasOpen = false; tour?.report(com.iambishistha.omanote.ui.tour.TourEvent.PullClosed) }
        }
        var sheetWasOpen by remember { mutableStateOf(false) }
        androidx.compose.runtime.LaunchedEffect(sheetOpen, tour) {
            if (sheetOpen) sheetWasOpen = true else if (sheetWasOpen) { sheetWasOpen = false; tour?.report(com.iambishistha.omanote.ui.tour.TourEvent.SectionsClosed) }
        }
        // While the pull step is up, the page dips now and then on its own to show what a pull does.
        val tourPhase = tour?.phase?.collectAsState()?.value
        val peeking = (tourPhase as? com.iambishistha.omanote.ui.tour.TourPhase.Step)?.step == com.iambishistha.omanote.ui.tour.TourStep.PULL && !pull.open && !com.iambishistha.omanote.ui.scene.reducedMotion()
        androidx.compose.runtime.LaunchedEffect(peeking) {
            if (!peeking) return@LaunchedEffect
            while (true) {
                kotlinx.coroutines.delay(900)
                pull.peek().join()
                kotlinx.coroutines.delay(2200)
            }
        }
        val stepPx = with(density) { 64.dp.toPx() }
        val navAt = navIndex(navigator.screen)
        // With the desktop sidebar showing every section, the pull-down row has nothing to add.
        val pullable = navAt != null && !navigator.composerOpen && !keyboardOpen && !sheetOpen && sideMode == SideNavMode.NONE
        // Leaving the sections (a folder, a page, the composer) puts the page straight back.
        androidx.compose.runtime.LaunchedEffect(pullable) { if (!pullable) pull.reset() }
        // The connection outlives this composition: it reads the latest pullable (an open folder, a
        // sheet, the keyboard), not the value from the first frame.
        val canPull by androidx.compose.runtime.rememberUpdatedState(pullable)
        val connection = remember(pull) { PullNavConnection(pull) { canPull } }
        val select = { i: Int -> navigator.go(NAV_SECTIONS[i].second) }
        val step = { d: Int -> navStep(navigator.screen, d)?.let { navigator.go(it) }; Unit }
        // The section's heading scrolls away with the page and comes back on the way up.
        val header = remember { com.iambishistha.omanote.ui.components.QuickReturnState() }
        androidx.compose.runtime.LaunchedEffect(screenKey(navigator.screen)) { header.show() }
        // A wide window (desktop) keeps the phone's column, centred over the full-width scene.
        // With the sidebar showing, an open folder sits beside its section's list, so the column widens.
        val columnGrow by androidx.compose.animation.core.animateFloatAsState(if (sideMode != SideNavMode.NONE && navigator.screen.hasOpenFolder) 1f else 0f, androidx.compose.animation.core.tween(320, easing = com.iambishistha.omanote.ui.theme.Motion.EaseOut), label = "column")
        val columnMax = if (sideMode != SideNavMode.NONE && columnGrow > 0f) androidx.compose.ui.unit.lerp(LocalContentMaxWidth.current, SPLIT_COLUMN, columnGrow) else LocalContentMaxWidth.current
        Column(Modifier.align(Alignment.TopCenter).widthIn(max = columnMax + sideMode.width).fillMaxSize().padding(start = sideMode.width).then(if (blurs && folderBlur > 0.01f) Modifier.blur((20f * folderBlur).dp) else Modifier).statusBarsPadding().padding(top = DESKTOP_TOP_GAP)) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                androidx.compose.runtime.CompositionLocalProvider(LocalNavTitleHidden provides (pull.showing && navAt != null), LocalSideNavMode provides sideMode) {
                Column(
                    Modifier
                        .fillMaxSize()
                        // The tour's pull step lights the whole page: a pull can start anywhere on it.
                        .tourAnchor(com.iambishistha.omanote.ui.tour.TourTarget.PULL)
                        .offset { androidx.compose.ui.unit.IntOffset(0, pull.offset.toInt()) }
                        .nestedScroll(connection)
                        .nestedScroll(header.connection)
                        // Where nothing scrolls (the heading, an empty page), a drag down pulls directly;
                        // lists take their own drags and hand the pull over through the connection.
                        .draggable(
                            androidx.compose.foundation.gestures.rememberDraggableState { if (pullable && !pull.open) pull.dragBy(it) },
                            androidx.compose.foundation.gestures.Orientation.Vertical,
                            enabled = pullable,
                            onDragStopped = { v -> if (!pull.open && pull.offset > 0f) pull.settle(v) },
                        ),
                ) {
                    // A section: its name, large, where the pull starts. No back arrow; back still returns to the canvas.
                    sectionTitle(navigator.screen)?.let { title ->
                        // The section's own controls, then search and the avatar, as on the canvas.
                        androidx.compose.runtime.CompositionLocalProvider(LocalAvatarControls provides AvatarControls(open = { sheetOpen = true }, inSideNav = sideMode != SideNavMode.NONE)) {
                            SectionHeading(title, Modifier.quickReturn(header), actions = {
                                HeadingSlotContent(headingActions, screenKey(navigator.screen))
                                // Not on Settings and Insights: they close with their own ✕ instead.
                                if (navigator.screen != Route.Settings && navigator.screen != Route.Insights) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        if (onSearch != null) com.iambishistha.omanote.ui.search.SearchButton(onSearch)
                                        AvatarButton()
                                    }
                                }
                            })
                        }
                    }
                    Box(Modifier.weight(1f).fillMaxWidth().testTag("shell-content")) {
                        androidx.compose.runtime.CompositionLocalProvider(LocalAvatarControls provides AvatarControls(open = { sheetOpen = true }, inSideNav = sideMode != SideNavMode.NONE), LocalHeadingActions provides headingActions, LocalShellOverlay provides shellOverlay) {
                            // Between screens: a short fade with a small drift, deeper screens coming in
                            // from the right. Keyed by the screen, not its folder, so opening a folder
                            // keeps its own panel slide.
                            val screenStates = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                            androidx.compose.animation.AnimatedContent(
                                targetState = navigator.screen,
                                contentKey = { screenKey(it) },
                                transitionSpec = {
                                    val forward = screenDepth(targetState) >= screenDepth(initialState)
                                    val shift = if (forward) 1 else -1
                                    (androidx.compose.animation.fadeIn(tween(Motion.BASE, delayMillis = 40, easing = Motion.EaseOut)) +
                                        androidx.compose.animation.slideInHorizontally(tween(Motion.SLOW, easing = Motion.EaseOut)) { it / 14 * shift })
                                        .togetherWith(
                                            androidx.compose.animation.fadeOut(tween(Motion.FAST, easing = Motion.EaseOut)) +
                                                androidx.compose.animation.slideOutHorizontally(tween(Motion.FAST, easing = Motion.EaseOut)) { -it / 20 * shift },
                                        )
                                },
                                label = "screen",
                            ) { route ->
                                // Each screen keeps its saved state (its scroll) while you're elsewhere, so coming back finds it where it was.
                                screenStates.SaveableStateProvider(screenKey(route).toString()) {
                                    androidx.compose.runtime.CompositionLocalProvider(LocalScreenKey provides screenKey(route)) { screen(route) }
                                }
                            }
                        }
                    }
                }
                }
                // The name row stands in the heading's place (sticky) while the rest of the page drops.
                if (pull.showing && navAt != null) {
                    NavRow(
                        current = navAt,
                        reveal = (pull.offset / pull.openPx).coerceIn(0f, 1f),
                        onSelect = select,
                        modifier = Modifier.fillMaxWidth().padding(top = 16.dp),
                    )
                }
                // The lowered page takes no touches of its own: a tap or push up closes the row,
                // sideways steps through the pages.
                if (pull.open) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .offset { androidx.compose.ui.unit.IntOffset(0, pull.offset.toInt()) }
                            .navGestures(
                                stepPx,
                                onStep = step,
                                onVertical = { dy -> pull.dragBy(dy) },
                                onVerticalEnd = { v -> pull.settle(v) },
                                onTap = { pull.close() },
                            )
                            .semantics { contentDescription = "Close page switcher"; role = Role.Button; onClick { pull.close(); true } }
                            .testTag("nav-scrim"),
                    )
                }
            }
        }
        // An open folder: the whole screen dimmed, its card on top (the pill stays above it).
        // Beside the desktop's sidebar, not under it.
        Box(Modifier.fillMaxSize().padding(start = sideMode.width)) { shellOverlay.content?.invoke() }
        // The section's add pill, floating at the bottom like the canvas's slip (not while the row is out).
        val add = addPill(navigator.screen)
        if (add != null && !navigator.composerOpen && !keyboardOpen && !pull.showing) {
            com.iambishistha.omanote.ui.canvas.CaptureSlip(
                prompt = add.first,
                onOpen = { add.second() },
                // In a wide window it sits under the app's column, beside the sidebar.
                modifier = Modifier.align(Alignment.BottomCenter).widthIn(max = LocalContentMaxWidth.current + sideMode.width).fillMaxWidth().padding(start = sideMode.width).navigationBarsPadding().padding(horizontal = 12.dp, vertical = 12.dp),
                label = add.first,
            )
        }
        // While the row is open, back closes it first.
        BackHandler(enabled = pull.open) { pull.close() }
        } }
        // Beside a sidebar, the close button sits at the end of the app's column, not the window's corner.
        val navModifier = Modifier.align(Alignment.BottomCenter).widthIn(max = LocalContentMaxWidth.current + sideMode.width).padding(start = sideMode.width).navigationBarsPadding().padding(bottom = 16.dp)
        // Tags, Insights, Settings and Trash are in the sidebar when it shows: nothing to close.
        val inSidebar = sideMode != SideNavMode.NONE
        if (!keyboardOpen) {
            when (navigator.screen) {
                is Route.Explore -> if (!inSidebar) CloseNav("Close tags", navModifier) { navigator.back() }
                Route.Insights -> if (!inSidebar) CloseNav("Close insights", navModifier) { navigator.back() }
                Route.Settings -> if (!inSidebar) CloseNav("Close settings", navModifier) { navigator.back() }
                Route.Trash -> if (!inSidebar) CloseNav("Close trash", navModifier) { navigator.back() }
                is Route.Guide -> CloseNav("Close guide", navModifier) { navigator.back() }
                Route.Updates -> CloseNav("Close updates", navModifier) { navigator.back() }
                else -> Unit
            }
        }
        if (sideMode != SideNavMode.NONE) SideNav(
            sideMode, navigator.screen, counts, profileName,
            onSelect = { route -> if (overlayOpen) onCloseOverlay(); navigator.go(route) },
            onProfile = { sheetOpen = true },
            onSearch = onSearch,
            searching = overlayOpen,
        )
        run {
            AvatarSheet(
                visible = sheetOpen,
                counts = counts,
                themeMode = themeMode,
                onThemeMode = onThemeMode,
                version = version,
                onOpen = { route -> sheetOpen = false; navigator.push(route) },
                onDismiss = { sheetOpen = false },
                scene = scene,
                texture = texture,
                onScene = onScene,
                onStartTour = onStartTour?.let { start -> { sheetOpen = false; start() } },
                tourHidden = tourHidden,
                onHideTour = { onHideTour(); toasts.show("Moved to Learn more.") },
                sectionsInSidebar = sideMode != SideNavMode.NONE,
            )
        }
        if (navigator.composerOpen) androidx.compose.runtime.CompositionLocalProvider(LocalSideInset provides sideMode.width) { composer { navigator.composerOpen = false } }
        // Search opens beside the sidebar, as every section does.
        Box(Modifier.fillMaxSize().padding(start = sideMode.width)) { overlay() }
    } }
        ToastHost(toasts, Modifier.align(Alignment.TopCenter))
    }
}

/** The shell's tips (all but the composer's own), above the screen and below toasts; plain content without a store. */
@Composable
private fun ShellHints(hints: com.iambishistha.omanote.ui.hints.HintStore?, blocked: Boolean, content: @Composable () -> Unit) {
    if (hints == null) return content()
    val ids = remember { com.iambishistha.omanote.ui.hints.HintId.entries.toSet() - com.iambishistha.omanote.ui.hints.HintId.FOLDER_TAB - com.iambishistha.omanote.ui.hints.HintId.LONG_NOTE }
    val paused by hints.paused.collectAsState()
    com.iambishistha.omanote.ui.hints.HintHost(hints, ids, blocked || paused > 0) {
        androidx.compose.runtime.CompositionLocalProvider(com.iambishistha.omanote.ui.hints.LocalHints provides hints, content = content)
    }
}

/** One key per screen; a folder opening inside a section stays the same screen. */
private fun screenKey(route: Route): Any = when (route) {
    is Route.Todos -> "todos"
    is Route.Notes -> "notes"
    is Route.Bookmarks -> "bookmarks"
    else -> route
}

/** How deep a screen sits: the canvas, then sections, then everything opened from them. */
private fun screenDepth(route: Route): Int = when (route) {
    Route.Canvas -> 0
    is Route.Todos, is Route.Notes, is Route.Bookmarks, Route.Events, Route.Pages -> 1
    else -> 2
}

/** The large heading over a route: a section's name (folders open in place under it), Settings, Insights; null elsewhere. */
private fun sectionTitle(route: Route): String? = when {
    route is Route.Todos -> "Todos"
    route is Route.Notes -> "Notes"
    route == Route.Pages -> "Pages"
    route is Route.Bookmarks -> "Bookmarks"
    route == Route.Events -> "Events"
    route == Route.Settings -> "Settings"
    route == Route.Trash -> "Trash"
    route == Route.Insights -> "Insights"
    else -> null
}

/**
 * The current screen's heading controls, read here so that a screen handing over new ones (each
 * time it recomposes) redraws only the heading, not the shell and the screen with it.
 */
@Composable
private fun HeadingSlotContent(slot: HeadingActionsSlot, screen: Any) {
    slot.byScreen[screen]?.invoke()
}

/**
 * A section's name, large like the canvas's day (spec: pull-down navigation), with the screen's
 * own controls ([actions]: view switch, sort) at the right of the same row, as the canvas has its
 * avatar. Both give way to the name row while it's pulled out.
 */
@Composable
fun SectionHeading(title: String, modifier: Modifier = Modifier, actions: (@Composable () -> Unit)? = null) {
    val c = Omanote.colors
    // The row is the title's line (40dp), exactly where the pull-down name row draws its names, so
    // the two hand over without the title moving. Taller controls (the 48dp search and avatar
    // targets) centre on that line and reach past it rather than pushing the title down.
    Row(
        modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 8.dp).height(40.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // While the page row is pulled out, only the title gives way to it; the actions ride down
        // with the page, as the canvas's search and avatar do.
        // 36sp, stepping down (to 24sp at most) when a long name ("Bookmarks") would not fit beside
        // the controls, rather than cutting it off.
        var size by remember(title) { mutableStateOf(36f) }
        Text(
            title,
            Modifier.weight(1f).alpha(if (LocalNavTitleHidden.current) 0f else 1f).semantics { heading() },
            color = c.ink,
            fontFamily = com.iambishistha.omanote.ui.theme.LocalTitleFont.current,
            // The title already is large; at a larger font size it keeps to its 40dp line instead
            // of spilling over the screen below. Sized in dp (converted back through the phone's
            // own font scaling, which isn't linear from Android 14), so it never ends up smaller.
            fontSize = with(androidx.compose.ui.platform.LocalDensity.current) { size.dp.toSp() },
            lineHeight = with(androidx.compose.ui.platform.LocalDensity.current) { (size + 4f).dp.toSp() },
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            softWrap = false,
            onTextLayout = { if (it.didOverflowWidth && size > 24f) size -= 2f },
        )
        actions?.let { Row(Modifier.wrapContentHeight(unbounded = true), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { it() } }
    }
}


/**
 * The widest the app's column grows: unlimited on the phone; the desktop's window sets a readable
 * width (spec 2026-11-27-shared-ui-desktop-parity-design.md §5), and the scene still fills it.
 */
val LocalContentMaxWidth = androidx.compose.runtime.staticCompositionLocalOf { androidx.compose.ui.unit.Dp.Unspecified }

/**
 * A full-screen step's controls (the welcome, the background previewer, the walkthrough's cards):
 * a phone's width in a wide window, centred, while the scene behind them fills it. Unlimited on the phone.
 */
val StepMaxWidth: androidx.compose.ui.unit.Dp
    @androidx.compose.runtime.Composable get() = LocalContentMaxWidth.current.let { if (it.value.isNaN()) it else minOf(it, 480.dp) }

/** A computer's window has no status bar above the page: this much room keeps the heading off its edge. */
private val DESKTOP_TOP_GAP: androidx.compose.ui.unit.Dp get() = if (com.iambishistha.omanote.platform.isDesktop) 24.dp else 0.dp
