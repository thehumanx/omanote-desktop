package com.iambishistha.omanote.ui.composer

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.util.lerp
import com.iambishistha.omanote.ui.components.chromeBead
import com.iambishistha.omanote.ui.folders.folderTabColor
import com.iambishistha.omanote.ui.hints.HintId
import com.iambishistha.omanote.ui.hints.hintAnchor
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.scene.reducedMotion
import com.iambishistha.omanote.ui.shell.LocalContentMaxWidth
import com.iambishistha.omanote.ui.shell.LocalEndInset
import com.iambishistha.omanote.ui.shell.LocalSideInset
import com.iambishistha.omanote.ui.theme.LocalBaseColors
import com.iambishistha.omanote.ui.theme.Motion
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.OverlayColors
import com.iambishistha.omanote.ui.tour.TourTarget
import com.iambishistha.omanote.ui.tour.tourAnchor

/** The folder the composer's tab names; [fixed] when it isn't a folder to change (Events). */
internal data class ComposerTab(val choice: FolderChoice, val fixed: Boolean)

/**
 * The composer, in the bar's own place (spec 2027-01-01-composer-in-place-design): the box opens
 * exactly over the bar and grows upward with what's written; the folder's tab comes up from behind
 * it, the [kinds] stand at its top right, and the [folders] list, when there is one, rises behind it.
 * Nothing dims: a tap outside closes it, and the screen behind still scrolls.
 */
@Composable
internal fun ComposerDock(
    tab: ComposerTab,
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    canSave: Boolean,
    onTab: () -> Unit,
    kinds: @Composable () -> Unit,
    /** The folders to pick from, while picking. */
    folders: (@Composable () -> Unit)?,
    /** A tap on the box where nothing else takes it. */
    onTapBody: () -> Unit,
    content: @Composable ColumnScope.() -> Unit,
) = OverlayColors {
    val spot = LocalComposerSpot.current
    val leaving = LocalComposerLeaving.current
    val still = reducedMotion()
    val focus = LocalFocusManager.current
    val inTour = com.iambishistha.omanote.ui.tour.LocalTour.current != null
    fun ms(full: Int) = if (still) 0 else full

    // 0 is the bar, 1 the open composer.
    val open = remember { Animatable(0f) }
    LaunchedEffect(leaving != null) {
        if (leaving == null) open.animateTo(1f, tween(ms(OPEN_MS), easing = Motion.EaseOut))
        else { focus.clearFocus(); open.animateTo(0f, tween(ms(CLOSE_MS), easing = Motion.EaseOut)); leaving() }
    }
    val picking = folders != null && leaving == null
    val rise by animateFloatAsState(if (picking) 1f else 0f, tween(ms(if (picking) RISE_MS else CLOSE_MS), easing = Motion.EaseOut), label = "folder-rise")
    // Kept while it goes back down.
    var list by remember { mutableStateOf(folders) }
    if (folders != null) list = folders
    SideEffect { spot?.picking = picking }
    DisposableEffect(spot) { onDispose { spot?.rise = 0; spot?.picking = false } }

    // Another folder: the tab ducks behind the box and comes back as the new one.
    var shownTab by remember { mutableStateOf(tab) }
    val duck = remember { Animatable(0f) }
    LaunchedEffect(tab) {
        if (tab == shownTab) return@LaunchedEffect
        duck.animateTo(1f, tween(ms(DUCK_MS), easing = Motion.EaseInOut))
        shownTab = tab
        duck.animateTo(0f, tween(ms(OPEN_MS), easing = Motion.EaseOut))
    }

    // Back (Esc) puts the folders away first. In the walkthrough, Back leaves the tour.
    BackHandler(enabled = leaving == null && !inTour) { if (picking) onTab() else onDismiss() }
    if (leaving == null) Box(Modifier.fillMaxSize().testTag("composer-outside").tapOnly(onDismiss))

    val base = LocalBaseColors.current
    val side = LocalSideInset.current
    val end = LocalEndInset.current
    val contentMax = LocalContentMaxWidth.current
    val ime = WindowInsets.ime
    val navBar = WindowInsets.navigationBars
    val statusBar = WindowInsets.statusBars
    var origin by remember { mutableStateOf(Offset.Zero) }
    Layout(
        contents = listOf(
            { if (rise > 0f) Box(Modifier.pointerInput(Unit) { }.background(folderTabColor(base, shownTab.choice.color)).padding(bottom = TUCK)) { list?.invoke() } },
            {
                // The clip ends inside the box: the tab can only ever show above its top edge.
                Box(Modifier.clipToBounds().testTag("composer-tab")) {
                    Box(
                        Modifier.graphicsLayer {
                            val down = (1f - open.value * (1f - duck.value)) * size.height
                            translationY = down
                            // Wholly behind the box: not drawn, so nothing shows past the bar's round corners.
                            alpha = if (down >= size.height - TUCK.toPx()) 0f else 1f
                        }.then(if (tab.fixed) Modifier else Modifier.hintAnchor(HintId.FOLDER_TAB)),
                    ) { ComposerFolderTab(shownTab.choice, picking, shownTab.fixed, tuck = TUCK, onClick = onTab) }
                }
            },
            {
                Box(
                    Modifier
                        .graphicsLayer {
                            val t = ((open.value - KINDS_AFTER) / (1f - KINDS_AFTER)).coerceIn(0f, 1f)
                            alpha = t
                            translationY = (1f - t) * 12.dp.toPx()
                        }
                        .shadow(6.dp, CircleShape, ambientColor = base.ink.copy(alpha = 0.10f), spotColor = base.ink.copy(alpha = 0.16f))
                        .clip(CircleShape)
                        .background(base.surface.copy(alpha = 1f))
                        .pointerInput(Unit) { }
                        .tourAnchor(TourTarget.KINDS),
                ) { kinds() }
            },
            { ComposerBox({ open.value }, canSave, leaving != null, onSave, onDismiss, onTapBody, content) },
            { Spacer(Modifier.tourAnchor(TourTarget.COMPOSER)) },
        ),
        modifier = Modifier.fillMaxSize().onGloballyPositioned { val at = it.positionInRoot(); if (at != origin) origin = at },
    ) { (drawerM, tabM, kindsM, boxM, allM), cs ->
        val p = open.value
        val bar = spot?.bar?.translate(-origin) ?: run {
            // No bar on this screen: where one would be.
            val room = cs.maxWidth - (side + end).roundToPx()
            val w = (if (contentMax == Dp.Unspecified) room else minOf(room, contentMax.roundToPx())) - 24.dp.roundToPx()
            val left = side.roundToPx() + (room - w) / 2f
            val foot = cs.maxHeight - navBar.getBottom(this) - 12.dp.toPx()
            Rect(left, foot - 48.dp.toPx(), left + w, foot)
        }
        val keyboard = ime.getBottom(this)
        val foot = (if (keyboard > 0) minOf(bar.bottom, cs.maxHeight - keyboard - 8.dp.toPx()) else bar.bottom).toInt()
        val barH = bar.height.toInt()
        val width = bar.width.toInt().coerceAtLeast(0)
        val left = bar.left.toInt()
        val avail = (foot - statusBar.getTop(this) - 8.dp.roundToPx()).coerceAtLeast(barH)

        val tuck = TUCK.roundToPx()
        val gap = 8.dp.roundToPx()
        val kindsP = kindsM.single().measure(Constraints(maxWidth = width))
        val tabP = tabM.single().measure(Constraints(maxWidth = (width - kindsP.width - gap).coerceAtLeast(0)))
        val row = maxOf(kindsP.height + gap, tabP.height - tuck)
        val drawerP = drawerM.firstOrNull()?.measure(Constraints(minWidth = width, maxWidth = width, maxHeight = (avail / 2).coerceAtLeast(tuck)))
        val drawer = (((drawerP?.height ?: tuck) - tuck) * rise).toInt()
        // A tall box gives the folder list its room.
        val most = minOf((avail * MOST).toInt(), avail - row - drawer).coerceAtLeast(barH)
        val boxP = boxM.single().measure(Constraints(width, width, barH, lerp(barH, most, p)))
        val top = foot - boxP.height
        val covered = (bar.top.toInt() - top + ((row + drawer) * p).toInt()).coerceAtLeast(0)
        if (spot != null && spot.rise != covered) spot.rise = covered
        val allP = allM.single().measure(Constraints.fixed(width, boxP.height + drawer + row))
        layout(cs.maxWidth, cs.maxHeight) {
            tabP.place(left, top - drawer - (tabP.height - tuck))
            kindsP.place(left + width - kindsP.width, top - drawer - gap - kindsP.height)
            if (drawerP != null && drawer > 0) drawerP.placeWithLayer(left, top - drawer) {
                clip = true
                shape = GenericShape { s, _ ->
                    val r = androidx.compose.ui.geometry.CornerRadius(COMPOSER_RADIUS.toPx())
                    addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(0f, 0f, s.width, (drawer + tuck).toFloat()), topRight = r))
                }
            }
            boxP.place(left, top)
            allP.place(left, top - drawer - row)
        }
    }
}

/** The box itself: the bar's surface, its corners easing from the pill's to a card's, and one button at its end. */
@Composable
private fun ComposerBox(open: () -> Float, canSave: Boolean, leaving: Boolean, onSave: () -> Unit, onDismiss: () -> Unit, onTapBody: () -> Unit, content: @Composable ColumnScope.() -> Unit) {
    val c = Omanote.colors
    val base = LocalBaseColors.current
    val p = open()
    val shape = RoundedCornerShape(lerp(BAR_RADIUS, COMPOSER_RADIUS, p))
    val tapBody by rememberUpdatedState(onTapBody)
    val latestCanSave by rememberUpdatedState(canSave)
    val latestSave by rememberUpdatedState(onSave)
    val still = reducedMotion()
    Box(
        Modifier
            .fillMaxWidth()
            .shadow(10.dp, shape, ambientColor = c.ink.copy(alpha = 0.10f), spotColor = c.ink.copy(alpha = 0.16f))
            .clip(shape)
            // Solid, as the bar is.
            .background(base.surface.copy(alpha = 1f))
            .border(1.dp, c.line, shape)
            // A pointer tap only: a clickable also clicks on Space and Enter typed in the field inside.
            .pointerInput(Unit) { detectTapGestures { tapBody() } }
            .testTag("composer-panel")
            .semantics { paneTitle = "New item" },
        contentAlignment = Alignment.CenterStart,
    ) {
        Column(
            Modifier
                // A new line opens smoothly; while the box itself is opening, it follows that instead.
                .then(if (p == 1f && !still) Modifier.animateContentSize(tween(GROW_MS, easing = Motion.EaseOut)) else Modifier)
                .fillMaxWidth()
                .padding(end = 48.dp)
                .onPreviewKeyEvent { e ->
                    // Ctrl+Enter (Cmd+Enter on a Mac) saves from any field; in a note, where Enter makes
                    // a new line, it's the keyboard's only way to save.
                    val save = e.type == KeyEventType.KeyDown && e.key == Key.Enter && (e.isCtrlPressed || e.isMetaPressed)
                    if (save && latestCanSave) latestSave()
                    save
                },
            content = content,
        )
        EndButton(canSave, leaving, { if (canSave) onSave() else onDismiss() }, Modifier.align(Alignment.BottomEnd).padding(6.dp))
    }
}

/** + on the bar, ✕ while there's nothing to save, ✓ once there is. */
@Composable
private fun EndButton(canSave: Boolean, leaving: Boolean, onClick: () -> Unit, modifier: Modifier) {
    val c = Omanote.colors
    val still = reducedMotion()
    val tick by animateFloatAsState(if (canSave && !leaving) 1f else 0f, tween(if (still) 0 else Motion.BASE, easing = Motion.EaseOut), label = "tick")
    // Starts as the bar's +, turning to ✕.
    val turn = remember { Animatable(0f) }
    LaunchedEffect(leaving) { turn.animateTo(if (leaving) 0f else 1f, tween(if (still) 0 else Motion.BASE, easing = Motion.EaseOut)) }
    val quiet = !canSave && !leaving
    Box(
        modifier
            .size(36.dp)
            .then(if (quiet) Modifier.clip(CircleShape).background(LocalBaseColors.current.surfaceMuted) else Modifier.chromeBead(CircleShape, elevation = 2.dp))
            .clickable(onClick = onClick)
            .semantics { contentDescription = if (canSave) "Save" else "Close"; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) {
        Icon(Phosphor.Plus, contentDescription = null, tint = if (quiet) c.inkMuted else c.navActiveInk, modifier = Modifier.size(18.dp).graphicsLayer { alpha = 1f - tick; rotationZ = 45f * turn.value })
        Icon(Phosphor.Check, contentDescription = null, tint = c.navActiveInk, modifier = Modifier.size(18.dp).graphicsLayer { alpha = tick; scaleX = 0.6f + 0.4f * tick; scaleY = scaleX })
    }
}

private const val OPEN_MS = 320
private const val CLOSE_MS = 200
private const val RISE_MS = 380
private const val DUCK_MS = 120
private const val GROW_MS = 160

/** How far open the composer is before the kinds start to show. */
private const val KINDS_AFTER = 0.3f

/** The most of the room above the keyboard the box takes before it scrolls inside. */
private const val MOST = 0.6f

/** How much of the tab and the folder list stays behind the box, filling in behind its corners. */
private val TUCK = 16.dp

/** Half the bar's height: a pill. */
private val BAR_RADIUS = 24.dp
