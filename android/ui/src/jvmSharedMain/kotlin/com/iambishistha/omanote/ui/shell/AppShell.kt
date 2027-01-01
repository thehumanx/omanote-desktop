package com.iambishistha.omanote.ui.shell

import androidx.compose.ui.input.key.isAltPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.layout.layout
import androidx.compose.ui.unit.offset
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import com.iambishistha.omanote.platform.resizeCursor
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.layout.width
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
import androidx.compose.ui.draw.clipToBounds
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
import com.iambishistha.omanote.ui.icons.Phosphor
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
    /**
     * The open page ([Navigator.page]): beside the screen when the sidebar shows ([beside] true),
     * otherwise over everything (spec 2026-12-11-page-beside-design).
     */
    pageContent: @Composable (id: String, beside: Boolean) -> Unit = { _, _ -> },
    /** The sidebar's open pages and pinned links (desktop). */
    sideTabs: SideTabsContent? = null,
    /** The sidebar's name for a past day open on the canvas ("Yesterday", "Mon, Dec 8"); null on today. */
    canvasDay: String? = null,
    /** Back to today's canvas, from the sidebar's day row. */
    onCanvasToday: () -> Unit = {},
    /** A section's floating add pill: its words and what it opens, or null where there's none. */
    addPill: (Route) -> Pair<String, () -> Unit>? = { null },
    /** Over the whole of a screen's card, its heading and pill too (dropping files in). */
    screenLayer: @Composable (Route) -> Unit = {},
    /** Whether the screen showing would use the window's whole width, given at least [WEEK_MIN]: Events' week. */
    fillsWindow: Boolean = false,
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
    com.iambishistha.omanote.platform.RecomposeProbe("AppShell")
    val c = Omanote.colors
    BackHandler(enabled = navigator.canGoBack && !navigator.composerOpen) { navigator.back() }
    val keyboardOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var sheetOpen by remember { mutableStateOf(false) }
    // The desktop's sidebar (spec 2026-12-02-desktop-sidebar-design), sized by the window; never on the phone.
    var shellWidth by remember { mutableStateOf(0.dp) }
    val sideCollapse = LocalSideNavCollapse.current
    // A folder open beside its section's list. A page or tag beside the screen never folds the sidebar.
    val sharesWindow = navigator.screen.hasOpenFolder
    val sideMode = sideNavMode(LocalSideNav.current, shellWidth, sideCollapse?.collapsed == true, sharesWindow)
    // Folding by hand needs room for the labels.
    val canFold = sideCollapse != null && sideNavMode(LocalSideNav.current, shellWidth, beside = sharesWindow) == SideNavMode.FULL
    // Folding by hand, or making room for a folder, slides the sidebar (and everything beside it); a resize or the first frame doesn't.
    val sideFold = remember { androidx.compose.animation.core.Animatable(if (sideMode == SideNavMode.FULL) 1f else 0f) }
    val handCollapsed = sideCollapse?.collapsed == true
    var lastCollapsed by remember { mutableStateOf(handCollapsed) }
    var lastShares by remember { mutableStateOf(sharesWindow) }
    androidx.compose.runtime.LaunchedEffect(sideMode, handCollapsed, sharesWindow) {
        val target = if (sideMode == SideNavMode.FULL) 1f else 0f
        val byHand = handCollapsed != lastCollapsed && canFold
        val forFolder = sharesWindow != lastShares
        lastCollapsed = handCollapsed
        lastShares = sharesWindow
        if (byHand || forFolder) sideFold.animateTo(target, tween(SIDE_FOLD_MS, easing = Motion.EaseOut)) else sideFold.snapTo(target)
    }
    val sideWidth = if (sideMode == SideNavMode.NONE) 0.dp else androidx.compose.ui.unit.lerp(SideNavMode.RAIL.width, SideNavMode.FULL.width, sideFold.value)
    // Beside the sidebar the window is a frame with the screens as cards on it (spec 2026-12-11-zen-shell-design).
    val framed = sideMode != SideNavMode.NONE
    // The fold disc shows only while the cursor is near it.
    var foldNear by remember { mutableStateOf(false) }
    val currentSideWidth by androidx.compose.runtime.rememberUpdatedState(sideWidth)
    // A page beside the screen: shown while it opens, stays and closes (kept until it has slid away).
    val fitsBeside = pageFitsBeside(shellWidth, sideMode)
    val besideTarget = navigator.page.takeIf { fitsBeside }
    var besideKept by remember { mutableStateOf(besideTarget) }
    if (besideTarget != null) besideKept = besideTarget
    // As this composition has it. Layout reading the state itself could see the page gone a step before
    // the screen is composed for that, and spread it across the whole card for one frame.
    val besideShown = besideKept
    val beside = remember { androidx.compose.animation.core.Animatable(if (besideTarget != null) 1f else 0f) }
    androidx.compose.runtime.LaunchedEffect(besideTarget != null) {
        beside.animateTo(if (besideTarget != null) 1f else 0f, tween(PAGE_SPLIT_MS, easing = Motion.EaseOut))
        if (besideTarget == null) besideKept = null
    }
    val pageOver = navigator.page != null && !fitsBeside

    val headingActions = remember { HeadingActionsSlot() }
    val shellOverlay = remember { ShellOverlaySlot() }
    // The tips stay away from anything the person is in: the drawer, the composer, an open folder, the page row.
    var pullShowing by remember { mutableStateOf(false) }
    val backdropSrc = com.iambishistha.omanote.ui.theme.rememberBackdropSource()
    val density = LocalDensity.current
    // The desktop's keyboard shortcuts (the window passes its keys here): Ctrl+N writes, Ctrl+K or
    // Ctrl+F searches, Ctrl+, opens Settings, Ctrl+1…7 the sections in the sidebar's order.
    if (com.iambishistha.omanote.platform.isDesktop) {
        val latestSearch by androidx.compose.runtime.rememberUpdatedState(onSearch)
        androidx.compose.runtime.DisposableEffect(navigator) {
            com.iambishistha.omanote.platform.KeyShortcuts.handler = handler@{ e ->
                if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown || !e.isCtrlPressed) return@handler false
                val sections = NAV_SECTIONS.map { it.second }
                val number = listOf(androidx.compose.ui.input.key.Key.One, androidx.compose.ui.input.key.Key.Two, androidx.compose.ui.input.key.Key.Three, androidx.compose.ui.input.key.Key.Four, androidx.compose.ui.input.key.Key.Five, androidx.compose.ui.input.key.Key.Six, androidx.compose.ui.input.key.Key.Seven).indexOf(e.key)
                when {
                    e.key == androidx.compose.ui.input.key.Key.N -> { navigator.composerOpen = true; true }
                    e.key == androidx.compose.ui.input.key.Key.K && com.iambishistha.omanote.platform.KeyShortcuts.link?.invoke() == true -> true
                    e.key == androidx.compose.ui.input.key.Key.K || e.key == androidx.compose.ui.input.key.Key.F -> latestSearch?.let { it(); true } ?: false
                    e.key == androidx.compose.ui.input.key.Key.Comma -> { navigator.go(Route.Settings); true }
                    number >= 0 -> { navigator.go(sections[number]); true }
                    else -> false
                }
            }
            // "/" with nothing being typed in writes, as on the web: the composer opens.
            com.iambishistha.omanote.platform.KeyShortcuts.fallback = fallback@{ e ->
                if (e.type != androidx.compose.ui.input.key.KeyEventType.KeyDown || e.key != androidx.compose.ui.input.key.Key.Slash) return@fallback false
                if (e.isCtrlPressed || e.isAltPressed || e.isMetaPressed || e.isShiftPressed || navigator.composerOpen || com.iambishistha.omanote.platform.Typing.active) return@fallback false
                navigator.composerOpen = true
                true
            }
            onDispose { com.iambishistha.omanote.platform.KeyShortcuts.handler = null; com.iambishistha.omanote.platform.KeyShortcuts.fallback = null }
        }
    }
    val composerEnd = remember { mutableStateOf(0.dp) }
    // The composer opens in the bar's place and stays composed until it has closed back into it.
    val spot = remember { com.iambishistha.omanote.ui.composer.ComposerSpot() }
    var composerKept by remember { mutableStateOf(navigator.composerOpen) }
    if (navigator.composerOpen) composerKept = true
    androidx.compose.runtime.SideEffect { if (composerKept && !spot.up) spot.up = true }
    Box(Modifier.fillMaxSize().background(c.canvas).onSizeChanged { shellWidth = with(density) { it.width.toDp() } }.then(if (framed && canFold) Modifier.pointerInput(Unit) {
        awaitPointerEventScope {
            while (true) {
                val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                val at = e.changes.firstOrNull()?.position
                val disc = androidx.compose.ui.geometry.Offset(currentSideWidth.toPx(), (FOLD_DISC_TOP + 12.dp).toPx())
                val near = e.type != androidx.compose.ui.input.pointer.PointerEventType.Exit && at != null && (at - disc).getDistance() < FOLD_DISC_REACH.toPx()
                if (near != foldNear) foldNear = near
            }
        }
    } else Modifier)) { ShellHints(hints, composing = composerKept, blocked = if (composerKept) spot.picking || !navigator.composerOpen else sheetOpen || pageOver || pullShowing || shellOverlay.content != null || overlayOpen || keyboardOpen) { androidx.compose.runtime.CompositionLocalProvider(
        com.iambishistha.omanote.ui.theme.LocalBackdrop provides backdropSrc,
        com.iambishistha.omanote.ui.composer.LocalComposerSpot provides spot,
        // Sheets and dialogs centre on the screens beside the sidebar. Its settled width: the folding
        // one would recompose every screen on each frame of the fold.
        LocalSideInset provides sideMode.width,
    ) {
        // The scene and screen, recorded so overlays above can frost what's behind them.
        Box(Modifier.fillMaxSize().backdropSource(backdropSrc)) { androidx.compose.runtime.CompositionLocalProvider(com.iambishistha.omanote.ui.theme.LocalInsideBackdrop provides true) {
        // An open page frosts the scene behind it (Android 12+), easing in and out with the page.
        val pageBlur by androidx.compose.animation.core.animateFloatAsState(if (pageOver) 1f else 0f, tween(Motion.SLOW, easing = Motion.EaseOut), label = "page-blur")
        // An open folder frosts the screen and the scene behind it (Android 12+), easing in and out with the fold.
        // It frosts in with the lift and clears at once on closing, so the folder's glide home is sharp.
        val folderBlur by androidx.compose.animation.core.animateFloatAsState(
            if (shellOverlay.frosted) 1f else 0f,
            if (shellOverlay.frosted) tween(com.iambishistha.omanote.ui.folders.FOLD_MS, easing = Motion.EaseOut) else androidx.compose.animation.core.snap(),
            label = "folder-blur",
        )
        val blurs = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
        // Read only where blur exists: reading the animations here would recompose the shell on every frame.
        val sceneBlur = if (blurs) maxOf(pageBlur, folderBlur) else 0f
        // The window past omanote's own edge (an open link's room, on the desktop): on the frame the
        // scene and the frame run under it too, so the link's card sits on the same scene as the rest.
        val beyond = LocalWindowBeyond.current
        val reach = { if (framed) beyond?.room?.invoke() ?: 0.dp else 0.dp }
        val sceneShown = com.iambishistha.omanote.ui.theme.LocalSceneOn.current
        androidx.compose.runtime.SideEffect { beyond?.framed = framed; beyond?.sceneOn = sceneShown }
        // The scene, recorded once so the frame can draw a frosted copy of it.
        val sceneLayer = androidx.compose.ui.graphics.rememberGraphicsLayer()
        Box(Modifier.fillMaxSize().reachRight(reach).then(if (blurs && sceneBlur > 0.01f) Modifier.blur((24f * sceneBlur).dp) else Modifier).drawWithContent {
            sceneLayer.record { this@drawWithContent.drawContent() }
            drawLayer(sceneLayer)
        }) { backdrop() }
        // A wide window (desktop) keeps the phone's column, centred over the full-width scene.
        // With the sidebar showing, an open folder sits beside its section's list, so the column widens.
        val columnGrow by androidx.compose.animation.core.animateFloatAsState(if (sideMode != SideNavMode.NONE && (navigator.screen.hasOpenFolder || besideTarget != null)) 1f else 0f, androidx.compose.animation.core.tween(320, easing = com.iambishistha.omanote.ui.theme.Motion.EaseOut), label = "column")
        // The animated widths are functions read in layout and draw, never here: a read in composition
        // recomposed the whole shell on every frame of a page's slide.
        val contentMax = LocalContentMaxWidth.current
        // Settings is laid out as an open folder is, and opens at that width: nothing was there to widen from.
        val settingsWide = sideMode != SideNavMode.NONE && navigator.screen == Route.Settings
        // The week takes the window's whole width while there's room for seven days, beside a page too.
        // It opens at that width; switching to the timeline and back slides between the two.
        val weekFits = sideMode != SideNavMode.NONE && shellWidth - sideWidth - (if (besideTarget == null) 0.dp else if (framed && LocalPageSplit.current != null) shellWidth - sideWidth - pageSplitLeft(shellWidth - sideWidth, LocalPageSplit.current!!.left) else shellWidth - sideWidth - PAGE_SPLIT_LEFT) >= com.iambishistha.omanote.ui.events.WEEK_MIN
        val filling = fillsWindow && weekFits
        val fill = remember(screenKey(navigator.screen)) { androidx.compose.animation.core.Animatable(if (filling) 1f else 0f) }
        androidx.compose.runtime.LaunchedEffect(fill, filling) { fill.animateTo(if (filling) 1f else 0f, tween(320, easing = Motion.EaseOut)) }
        val columnMax = { if (fill.value > 0f) androidx.compose.ui.unit.lerp(contentMax, maxOf(contentMax, shellWidth - sideWidth), fill.value) else if (settingsWide) SPLIT_COLUMN else if (sideMode != SideNavMode.NONE && columnGrow > 0f) androidx.compose.ui.unit.lerp(contentMax, SPLIT_COLUMN, columnGrow) else contentMax }
        // With a page beside, the column's left PAGE_SPLIT_LEFT holds the screen and the rest the page.
        val columnWidth = { (minOf(shellWidth, columnMax() + sideWidth) - sideWidth).coerceAtLeast(0.dp) }
        // On the frame the screen's width beside a page is the window's own, dragged by the line between the cards.
        val pageSplit = LocalPageSplit.current
        val splitLeft = if (framed && pageSplit != null) pageSplitLeft(shellWidth - sideWidth, pageSplit.left) else PAGE_SPLIT_LEFT
        val pageRoomAt = { p: Float ->
            when {
                besideShown == null -> 0.dp
                // On the frame the page's card runs to the window's edge.
                framed -> (shellWidth - sideWidth - splitLeft).coerceAtLeast(0.dp) * p
                else -> (columnWidth() - PAGE_SPLIT_LEFT).coerceAtLeast(0.dp) * p
            }
        }
        val pageRoom = { pageRoomAt(beside.value) }
        // The composer (drawn further out) centres clear of the panel.
        val endInset = if (besideTarget != null) pageRoomAt(1f) else 0.dp
        androidx.compose.runtime.SideEffect { composerEnd.value = endInset }
        // Where the page's room ends up: the screen beside it is laid out at this width the whole slide.
        // Closing on the frame, that is the room around the centred column the screen goes back to, so
        // it doesn't spread across the whole card and then snap into its column once the page is gone.
        val settledColumnMax = if (filling) maxOf(contentMax, shellWidth - sideWidth) else if (settingsWide) SPLIT_COLUMN else if (sideMode != SideNavMode.NONE && navigator.screen.hasOpenFolder) SPLIT_COLUMN else contentMax
        val pageRoomSettled = {
            if (framed && besideTarget == null && besideShown != null) {
                ((shellWidth - sideWidth) - (minOf(shellWidth, settledColumnMax + sideWidth) - sideWidth)).coerceAtLeast(0.dp)
            } else pageRoomAt(if (besideTarget != null) 1f else 0f)
        }
        // The page's width once it's in: it's laid out at this width the whole way, so its text
        // doesn't reflow on every frame of the slide; the card's edge only uncovers more of it.
        val pageFull = when {
            besideShown == null -> 0.dp
            framed -> (shellWidth - sideWidth - splitLeft).coerceAtLeast(0.dp) - FRAME_INSET * 2
            else -> (columnWidth() - PAGE_SPLIT_LEFT).coerceAtLeast(0.dp) - PAGE_SPLIT_GAP - 16.dp
        }
        val besideFramed = framed && besideShown != null
        // Over a scene the frame (the sidebar and the gaps between the cards) is the scene frosted; the
        // screen's card is the scene itself under a faint wash of the canvas.
        // What's open beside the screen (a page, a folder, a tag) has an open folder's own fill, over the
        // frosted scene where there is one, so it reads as lying on the app rather than part of it.
        val paneFill = com.iambishistha.omanote.ui.folders.paneFill()
        if (framed && !com.iambishistha.omanote.ui.theme.LocalSceneOn.current && besideShown != null) {
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize()) {
                frameCards(size, sideWidth.toPx(), pageRoom().toPx(), FRAME_INSET.toPx()).getOrNull(1)?.let { drawRoundRect(paneFill, it.topLeft, it.size, androidx.compose.ui.geometry.CornerRadius(CARD_RADIUS.toPx())) }
            }
        }
        if (framed && com.iambishistha.omanote.ui.theme.LocalSceneOn.current) {
            val dark = com.iambishistha.omanote.ui.theme.LocalDarkTheme.current
            val wash = if (dark) androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.18f) else androidx.compose.ui.graphics.Color.White.copy(alpha = 0.28f)
            val veil = if (dark) androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.22f) else androidx.compose.ui.graphics.Color.White.copy(alpha = 0.30f)
            val frost = androidx.compose.ui.graphics.rememberGraphicsLayer()
            val frosts = !com.iambishistha.omanote.ui.theme.LocalPowerSave.current
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize().reachRight(reach)) {
                val r = androidx.compose.ui.geometry.CornerRadius(CARD_RADIUS.toPx())
                val cards = windowCards(size, sideWidth.toPx(), pageRoom().toPx(), reach().toPx(), FRAME_INSET.toPx())
                val own = frameCards(size.copy(width = size.width - reach().toPx()), sideWidth.toPx(), pageRoom().toPx(), FRAME_INSET.toPx())
                val pane = own.getOrNull(1)
                fun holes(of: List<androidx.compose.ui.geometry.Rect>) = androidx.compose.ui.graphics.Path().apply { for (card in of) addRoundRect(androidx.compose.ui.geometry.RoundRect(card, r)) }
                if (frosts) {
                    clipPath(holes(cards.filter { it != pane }), androidx.compose.ui.graphics.ClipOp.Difference) {
                        frost.renderEffect = androidx.compose.ui.graphics.BlurEffect(32.dp.toPx(), 32.dp.toPx(), androidx.compose.ui.graphics.TileMode.Clamp)
                        frost.record { drawLayer(sceneLayer) }
                        drawLayer(frost)
                    }
                }
                clipPath(holes(cards), androidx.compose.ui.graphics.ClipOp.Difference) { drawRect(veil) }
                for (card in own) drawRoundRect(if (card == pane) paneFill else wash, card.topLeft, card.size, r)
            }
        }
        val density = LocalDensity.current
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
        // Between screens: the one you leave goes at once and the one you open fades in whole (its
        // heading, body and add pill together), with no slide, so nothing arrives in pieces or from a side.
        // A folder opening inside its section is the same screen and keeps its own motion.
        val still = com.iambishistha.omanote.ui.scene.reducedMotion()
        val screenFade = remember(screenKey(navigator.screen)) { androidx.compose.animation.core.Animatable(if (still) 1f else 0f) }
        androidx.compose.runtime.LaunchedEffect(screenFade) { screenFade.animateTo(1f, tween(SCREEN_FADE_MS, easing = androidx.compose.animation.core.LinearOutSlowInEasing)) }
        Column(Modifier.align(Alignment.TopCenter).then(if (besideFramed) Modifier else Modifier.maxWidthBy { columnMax() + sideWidth }).fillMaxSize().padding(start = sideWidth).endRoom({ pageRoom() }, { pageRoomSettled() }).then(if (blurs && folderBlur > 0.01f) Modifier.blur((20f * folderBlur).dp) else Modifier).statusBarsPadding().padding(top = DESKTOP_TOP_GAP)) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                androidx.compose.runtime.CompositionLocalProvider(LocalNavTitleHidden provides (pull.showing && navAt != null), LocalSideNavMode provides sideMode, LocalPageBeside provides (framed && besideTarget != null), LocalPanelFits provides fitsBeside, LocalWeekFits provides weekFits) {
                Column(
                    Modifier
                        .fillMaxSize()
                        .graphicsLayer { alpha = screenFade.value }
                        // The tour's pull step lights the whole page: a pull can start anywhere on it.
                        .tourAnchor(com.iambishistha.omanote.ui.tour.TourTarget.PULL)
                        .offset { androidx.compose.ui.unit.IntOffset(0, pull.offset.toInt()) }
                        .nestedScroll(connection)
                        // The week scrolls its hours under its days: the heading stays.
                        .then(if (filling) Modifier else Modifier.nestedScroll(header.connection))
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
                            SectionHeading(title, Modifier.quickReturn(header), afterTitle = headingActions.afterTitle[screenKey(navigator.screen)], actions = {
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
                    // Clipped: a screen sliding in or out stays inside omanote (beside an open link, it would draw over the page).
                    Box(Modifier.weight(1f).fillMaxWidth().clipToBounds().testTag("shell-content")) {
                        androidx.compose.runtime.CompositionLocalProvider(LocalAvatarControls provides AvatarControls(open = { sheetOpen = true }, inSideNav = sideMode != SideNavMode.NONE), LocalHeadingActions provides headingActions, LocalShellOverlay provides shellOverlay) {
                            // Each screen keeps its saved state (its scroll) while you're elsewhere, so coming back finds it where it was.
                            val screenStates = androidx.compose.runtime.saveable.rememberSaveableStateHolder()
                            val shown = navigator.screen
                            // The canvas stays composed once it has been shown, laid aside (not measured, drawn or
                            // touchable) while another screen is up: composing it afresh on the way back cost a
                            // 70-80 ms frame. Every other screen is composed only while it shows.
                            var canvasKept by remember { mutableStateOf(shown == Route.Canvas) }
                            if (shown == Route.Canvas) canvasKept = true
                            if (canvasKept) {
                                Box(Modifier.fillMaxSize().laidAsideUnless(shown == Route.Canvas)) {
                                    screenStates.SaveableStateProvider(screenKey(Route.Canvas).toString()) {
                                        androidx.compose.runtime.CompositionLocalProvider(LocalScreenKey provides screenKey(Route.Canvas)) { screen(Route.Canvas) }
                                    }
                                }
                            }
                            if (shown != Route.Canvas) androidx.compose.runtime.key(screenKey(shown)) {
                                Box(Modifier.fillMaxSize()) {
                                    screenStates.SaveableStateProvider(screenKey(shown).toString()) {
                                        androidx.compose.runtime.CompositionLocalProvider(LocalScreenKey provides screenKey(shown)) { screen(shown) }
                                    }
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
        besideShown?.let { id ->
            Box(if (framed) Modifier.fillMaxSize() else Modifier.align(Alignment.TopCenter).maxWidthBy { columnMax() + sideWidth }.fillMaxSize().padding(start = sideWidth).statusBarsPadding().padding(top = DESKTOP_TOP_GAP)) {
                Box(
                    Modifier
                        .align(Alignment.TopEnd)
                        // On the frame: its own card, FRAME_INSET from the screen's card and the window's edges.
                        .widthBy { (if (framed) pageRoom() else pageRoom() - PAGE_SPLIT_GAP * beside.value).coerceAtLeast(0.dp) }
                        .fillMaxHeight()
                        .then(if (framed) Modifier.padding(start = FRAME_INSET, top = FRAME_INSET, end = FRAME_INSET, bottom = FRAME_INSET) else Modifier.padding(end = 16.dp, bottom = 16.dp))
                        .clipToBounds()
                        .graphicsLayer {
                            val p = beside.value
                            alpha = (p * 1.4f).coerceAtMost(1f)
                            translationX = (1f - p) * 32.dp.toPx()
                        }
                        .testTag("page-beside"),
                ) {
                    Box(Modifier.fillMaxHeight().wrapContentWidth(Alignment.Start, unbounded = true).requiredWidth(pageFull.coerceAtLeast(0.dp))) {
                        val sceneOn = com.iambishistha.omanote.ui.theme.LocalSceneOn.current
                        val onPane = remember(c, sceneOn) { com.iambishistha.omanote.ui.theme.paneColors(c, sceneOn) }
                        androidx.compose.runtime.CompositionLocalProvider(com.iambishistha.omanote.ui.theme.LocalOmanoteColors provides onPane) {
                            androidx.compose.runtime.key(id) { pageContent(id, true) }
                        }
                    }
                }
            }
        }
        // The gap between the screen's card and the page's is the handle that resizes them.
        val besideIn by remember { androidx.compose.runtime.derivedStateOf { beside.value > 0.99f } }
        if (framed && pageSplit != null && besideShown != null && besideIn) {
            PageSplitHandle(pageSplit, room = shellWidth - sideWidth, Modifier.offset { androidx.compose.ui.unit.IntOffset((shellWidth - pageRoom() - (PAGE_SPLIT_GRIP - FRAME_INSET) / 2).roundToPx(), 0) })
        }
        // An open folder: the whole screen dimmed, its card on top (the pill stays above it).
        // Beside the desktop's sidebar, not under it.
        // Beside an open page, inside the screen's card: the page stays as it is.
        // On the frame, trimmed to the screen's card: its dim keeps the card's edges and corners.
        val toCard = if (framed) Modifier.clip(remember(besideShown == null) { CardShape(end = if (besideShown == null) FRAME_INSET else 0.dp) }) else Modifier
        Box(Modifier.fillMaxSize().padding(start = sideWidth).padEndBy { pageRoom() }.then(toCard)) {
            androidx.compose.runtime.CompositionLocalProvider(LocalCardTop provides if (framed) FRAME_INSET else 0.dp) { shellOverlay.content?.invoke() }
        }
        // The section's add pill, floating at the bottom like the canvas's slip (not while the row is out).
        val add = addPill(navigator.screen)
        // Where the composer opens: with no bar on this screen it picks the same place itself.
        androidx.compose.runtime.SideEffect { if (add == null && navigator.screen != Route.Canvas) spot.bar = null }
        if (add != null && (composerKept || !keyboardOpen) && !pull.showing) {
            com.iambishistha.omanote.ui.canvas.CaptureSlip(
                prompt = add.first,
                onOpen = { add.second() },
                // In a wide window it sits under the app's column, beside the sidebar.
                // Beside an open page, under the screen on the left.
                modifier = Modifier.graphicsLayer { alpha = screenFade.value }.then(if (besideFramed) Modifier.align(Alignment.BottomStart).fillMaxWidth().padding(start = sideWidth).padEndBy { pageRoom() } else if (besideShown != null) Modifier.align(Alignment.BottomCenter).maxWidthBy { columnMax() + sideWidth }.fillMaxWidth().padding(start = sideWidth).padEndBy { pageRoom() } else Modifier.align(Alignment.BottomCenter).widthIn(max = LocalContentMaxWidth.current + sideWidth).fillMaxWidth().padding(start = sideWidth)).navigationBarsPadding().padding(horizontal = 12.dp).padding(top = 12.dp, bottom = if (framed) FRAME_INSET * 2 else 12.dp),
                label = add.first,
            )
        }
        Box(Modifier.fillMaxSize().padding(start = sideWidth).padEndBy { pageRoom() }.then(if (framed) Modifier.padding(FRAME_INSET) else Modifier)) { screenLayer(navigator.screen) }
        // The frame: painted round the cards (none over a scene, which is the frame there), each card edged with a hairline.
        if (framed) {
            val sceneOn = com.iambishistha.omanote.ui.theme.LocalSceneOn.current
            val frame = com.iambishistha.omanote.ui.theme.frameColor(com.iambishistha.omanote.ui.theme.LocalDarkTheme.current)
            val edge = cardEdge(c.line, sceneOn)
            androidx.compose.foundation.Canvas(Modifier.fillMaxSize().reachRight(reach).testTag("frame")) {
                val r = androidx.compose.ui.geometry.CornerRadius(CARD_RADIUS.toPx())
                val cards = windowCards(size, sideWidth.toPx(), pageRoom().toPx(), reach().toPx(), FRAME_INSET.toPx())
                if (!sceneOn) {
                    val holes = androidx.compose.ui.graphics.Path().apply { for (card in cards) addRoundRect(androidx.compose.ui.geometry.RoundRect(card, r)) }
                    clipPath(holes, androidx.compose.ui.graphics.ClipOp.Difference) { drawRect(frame) }
                }
                for (card in cards.take(cards.size - (if (reach() > FRAME_INSET * 2) 1 else 0))) drawRoundRect(edge, card.topLeft, card.size, r, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            }
        }
        // While the row is open, back closes it first.
        BackHandler(enabled = pull.open) { pull.close() }
        } }
        // Beside a sidebar, the close button sits at the end of the app's column, not the window's corner.
        val navModifier = Modifier.align(Alignment.BottomCenter).widthIn(max = LocalContentMaxWidth.current + sideWidth).padding(start = sideWidth).navigationBarsPadding().padding(bottom = 16.dp)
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
            reveal = sideFold.value,
            width = sideWidth,
            tabs = sideTabs,
            canvasDay = canvasDay,
            onCanvasToday = onCanvasToday,
        )
        if (sideMode != SideNavMode.NONE && canFold) FoldHandle(sideWidth, handCollapsed, foldNear, sideCollapse::toggle)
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
        // Without the sidebar (or room beside it) a page opens over everything, rising over a still background.
        if (!fitsBeside || navigator.page == null) PageLayer(navigator.page?.takeIf { !fitsBeside }?.let { Route.Page(it) }, backdrop = backdrop) { route -> pageContent(route.id, false) }
        if (composerKept) androidx.compose.runtime.CompositionLocalProvider(
            LocalSideInset provides sideWidth,
            LocalEndInset provides composerEnd.value,
            com.iambishistha.omanote.ui.composer.LocalComposerLeaving provides if (navigator.composerOpen) null else { { composerKept = false; spot.up = false } },
        ) { composer { navigator.composerOpen = false } }
        // Search opens beside the sidebar, as every section does.
        Box(Modifier.fillMaxSize().padding(start = sideWidth)) { overlay() }
    } }
        ToastHost(toasts, Modifier.align(Alignment.TopCenter))
    }
}

/** The tips, above the screen and below toasts: while [composing] only the composer's own, else all the others. Plain content without a store. */
@Composable
private fun ShellHints(hints: com.iambishistha.omanote.ui.hints.HintStore?, composing: Boolean, blocked: Boolean, content: @Composable () -> Unit) {
    if (hints == null) return content()
    val own = setOf(com.iambishistha.omanote.ui.hints.HintId.FOLDER_TAB)
    val ids = if (composing) own else com.iambishistha.omanote.ui.hints.HintId.entries.toSet() - own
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

/** How long a screen you open takes to fade in. */
internal const val SCREEN_FADE_MS = 200

/**
 * Laid aside: kept composed but not measured, placed, drawn or reached by touch, unless [shown].
 * Hidden from screen readers too, which still see a node that isn't placed.
 */
private fun Modifier.laidAsideUnless(shown: Boolean): Modifier = this.then(if (shown) Modifier else Modifier.clearAndSetSemantics { }).then(Modifier.layout { measurable, constraints ->
    if (!shown) return@layout layout(0, 0) {}
    val placeable = measurable.measure(constraints)
    layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
})

/** The large heading over a route: a section's name (folders open in place under it), Settings, Insights; null elsewhere. */
private fun sectionTitle(route: Route): String? = when {
    route is Route.Todos -> "Todos"
    route is Route.Notes -> "Notes"
    route == Route.Pages -> "Pages"
    route == Route.Files -> "Files"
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
fun SectionHeading(title: String, modifier: Modifier = Modifier, afterTitle: (@Composable () -> Unit)? = null, actions: (@Composable () -> Unit)? = null) {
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
            Modifier.then(if (afterTitle == null) Modifier.weight(1f) else Modifier).alpha(if (LocalNavTitleHidden.current) 0f else 1f).semantics { heading() },
            color = c.ink,
            fontFamily = com.iambishistha.omanote.ui.theme.LocalTitleFont.current,
            // The same size as the pulled-down names, which take its place.
            fontSize = titleSize(size),
            lineHeight = titleSize(size + 4f),
            fontWeight = FontWeight.ExtraBold,
            maxLines = 1,
            softWrap = false,
            // Drawn past its 40dp line, so the tails of g, p and y aren't cut off.
            overflow = androidx.compose.ui.text.style.TextOverflow.Visible,
            onTextLayout = { if (it.didOverflowWidth && size > 24f) size -= 2f },
        )
        afterTitle?.let { Box(Modifier.weight(1f)) { it() } }
        actions?.let { Row(Modifier.wrapContentHeight(unbounded = true), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) { it() } }
    }
}


/** Whether seven days fit beside the sidebar (a computer's window); never on the phone. */
val LocalWeekFits = androidx.compose.runtime.staticCompositionLocalOf { false }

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

/**
 * The cards on the frame in a [size] window: the screen's, from the sidebar's [side] edge, and with
 * a page beside ([pageRoom] wide at the right) the page's; [inset] from the window's top, right and
 * bottom and from each other.
 */
internal fun frameCards(size: androidx.compose.ui.geometry.Size, side: Float, pageRoom: Float, inset: Float): List<androidx.compose.ui.geometry.Rect> {
    val screenRight = size.width - maxOf(inset, pageRoom)
    val screen = androidx.compose.ui.geometry.Rect(side, inset, screenRight, size.height - inset)
    if (pageRoom <= inset * 2) return listOf(screen)
    return listOf(screen, androidx.compose.ui.geometry.Rect(size.width - pageRoom + inset, inset, size.width - inset, size.height - inset))
}


/**
 * [frameCards] in a window wider than omanote by [reach] at the right (an open link's room): omanote's
 * cards, then the link's, [inset] from the window's edges and from omanote's.
 */
internal fun windowCards(size: androidx.compose.ui.geometry.Size, side: Float, pageRoom: Float, reach: Float, inset: Float): List<androidx.compose.ui.geometry.Rect> {
    val own = size.width - reach
    val cards = frameCards(size.copy(width = own), side, pageRoom, inset)
    if (reach <= inset * 2) return cards
    return cards + androidx.compose.ui.geometry.Rect(own, inset, size.width - inset, size.height - inset)
}

/**
 * How far the floating slip sits above the bottom: on the frame, as far above the card's edge as
 * the card is above the window's (FRAME_INSET each); elsewhere 12 dp.
 */
@androidx.compose.runtime.Composable
fun slipBottomGap(): androidx.compose.ui.unit.Dp = if (LocalSideNavMode.current != SideNavMode.NONE) FRAME_INSET * 2 else 12.dp

/** True while a page is open beside the screen: the screen has a narrow card, so a folder lifts over its list instead of opening beside it. */
val LocalPageBeside = androidx.compose.runtime.compositionLocalOf { false }

/** The screen's card within the room it has on the frame: [FRAME_INSET] in at the top and foot, [end] at the right. */
private class CardShape(private val end: androidx.compose.ui.unit.Dp) : androidx.compose.ui.graphics.Shape {
    override fun createOutline(size: androidx.compose.ui.geometry.Size, layoutDirection: androidx.compose.ui.unit.LayoutDirection, density: androidx.compose.ui.unit.Density) = with(density) {
        val inset = FRAME_INSET.toPx()
        androidx.compose.ui.graphics.Outline.Rounded(androidx.compose.ui.geometry.RoundRect(0f, inset, (size.width - end.toPx()).coerceAtLeast(0f), (size.height - inset).coerceAtLeast(inset), androidx.compose.ui.geometry.CornerRadius(CARD_RADIUS.toPx())))
    }
}

/** A card's hairline edge on the frame: quiet over a scene. */
fun cardEdge(line: androidx.compose.ui.graphics.Color, sceneOn: Boolean): androidx.compose.ui.graphics.Color = line.copy(alpha = if (sceneOn) 0.22f else 0.8f)

/**
 * The window beside omanote on the desktop: how far it reaches past omanote's right edge (an open
 * link's room), read as it moves, and whether omanote paints its frame there (it does beside its sidebar).
 */
class WindowBeyond(val room: () -> androidx.compose.ui.unit.Dp) {
    var framed by androidx.compose.runtime.mutableStateOf(false)
    var sceneOn by androidx.compose.runtime.mutableStateOf(false)
}

val LocalWindowBeyond = androidx.compose.runtime.staticCompositionLocalOf<WindowBeyond?> { null }

/** Lays its content out [reach] wider than its own room, running on past its right edge. */
private fun Modifier.reachRight(reach: () -> androidx.compose.ui.unit.Dp): Modifier = this.then(Modifier.layout { measurable, constraints ->
    val extra = if (constraints.hasBoundedWidth) reach().roundToPx().coerceAtLeast(0) else 0
    val w = constraints.maxWidth + extra
    val placeable = measurable.measure(if (extra == 0) constraints else constraints.copy(minWidth = w, maxWidth = w))
    layout(constraints.maxWidth, placeable.height) { placeable.placeRelative(0, 0) }
})

/** How wide the handle between the screen's card and an open page's is: the frame's gap and a little either side. */
private val PAGE_SPLIT_GRIP = 12.dp

/**
 * The handle in the frame's gap between the screen and a page beside it: drag it to resize both
 * cards, double-click it for the default split. [room] is the width past the sidebar. The pointer
 * is followed by where it is in the window, since the handle moves under it as it drags.
 */
@Composable
private fun PageSplitHandle(split: PageSplit, room: androidx.compose.ui.unit.Dp, modifier: Modifier) {
    val at = remember { floatArrayOf(0f) }
    val start = remember { floatArrayOf(0f) }
    Box(
        modifier
            .width(PAGE_SPLIT_GRIP)
            .fillMaxHeight()
            .onGloballyPositioned { at[0] = it.positionInWindow().x }
            .resizeCursor()
            .testTag("page-split")
            .pointerInput(room) {
                var lastTap = -1L
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val startX = at[0] + down.position.x
                    start[0] = split.left.toPx()
                    var dragged = false
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            if (!dragged) {
                                if (lastTap >= 0 && change.uptimeMillis - lastTap < viewConfiguration.doubleTapTimeoutMillis) { split.reset(); lastTap = -1L }
                                else lastTap = change.uptimeMillis
                            } else split.settle()
                            break
                        }
                        val x = at[0] + change.position.x
                        if (!dragged && kotlin.math.abs(x - startX) < 2f) continue
                        dragged = true
                        change.consume()
                        split.drag(pageSplitLeft(room, (start[0] + x - startX).toDp()))
                    }
                }
            },
    )
}


/**
 * Room at the end for a page sliding in or out, without laying the screen out again on every frame:
 * the screen is measured at the width it [settled] at, kept centred in the room it has [now], and
 * cut at that room's edge. A reflow per frame cost 13-18 ms a frame for the whole slide.
 */
private fun Modifier.endRoom(now: androidx.compose.ui.unit.Density.() -> androidx.compose.ui.unit.Dp, settled: androidx.compose.ui.unit.Density.() -> androidx.compose.ui.unit.Dp): Modifier =
    this.then(Modifier.drawWithContent {
        clipRect(right = (size.width - now().toPx()).coerceAtLeast(0f)) { this@drawWithContent.drawContent() }
    }).then(Modifier.layout { measurable, constraints ->
        if (!constraints.hasBoundedWidth) {
            val placeable = measurable.measure(constraints)
            return@layout layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
        }
        val e = now().roundToPx().coerceIn(0, constraints.maxWidth)
        val f = settled().roundToPx().coerceIn(0, constraints.maxWidth)
        val w = constraints.maxWidth - f
        val placeable = measurable.measure(constraints.copy(minWidth = minOf(constraints.minWidth, w), maxWidth = w))
        val room = constraints.maxWidth - e
        // Centred in the room the page leaves, but never left of it: closing, the screen is already at
        // its wider width while the page still covers part of it.
        layout(constraints.maxWidth, placeable.height) { placeable.placeRelative(((room - placeable.width) / 2).coerceAtLeast(0), 0) }
    })

/** `padding(end = …)` read at layout time, so an animated value relayouts instead of recomposing. */
private fun Modifier.padEndBy(end: androidx.compose.ui.unit.Density.() -> androidx.compose.ui.unit.Dp): Modifier =
    this.then(Modifier.layout { measurable, constraints ->
        val e = end().roundToPx().coerceAtLeast(0)
        val placeable = measurable.measure(constraints.offset(horizontal = -e))
        layout((placeable.width + e).coerceIn(constraints.minWidth, constraints.maxWidth), placeable.height) { placeable.placeRelative(0, 0) }
    })

/** `width(…)` read at layout time. */
private fun Modifier.widthBy(width: androidx.compose.ui.unit.Density.() -> androidx.compose.ui.unit.Dp): Modifier =
    this.then(Modifier.layout { measurable, constraints ->
        val w = width().roundToPx().coerceAtLeast(0).coerceIn(constraints.minWidth, constraints.maxWidth)
        val placeable = measurable.measure(constraints.copy(minWidth = w, maxWidth = w))
        layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
    })

/** `widthIn(max = …)` read at layout time; an unspecified max (a phone) leaves the width alone, as widthIn does. */
private fun Modifier.maxWidthBy(max: androidx.compose.ui.unit.Density.() -> androidx.compose.ui.unit.Dp): Modifier =
    this.then(Modifier.layout { measurable, constraints ->
        val maxDp = max()
        if (maxDp.value.isNaN()) {
            val placeable = measurable.measure(constraints)
            return@layout layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
        }
        val m = maxDp.roundToPx().coerceAtLeast(0)
        val c = constraints.copy(maxWidth = minOf(constraints.maxWidth, m), minWidth = minOf(constraints.minWidth, m))
        val placeable = measurable.measure(c)
        layout(placeable.width, placeable.height) { placeable.placeRelative(0, 0) }
    })
