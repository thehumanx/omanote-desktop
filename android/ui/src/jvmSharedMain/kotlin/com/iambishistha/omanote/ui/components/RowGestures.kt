package com.iambishistha.omanote.ui.components

import com.iambishistha.omanote.platform.onSecondaryClick
import androidx.compose.ui.draw.drawBehind
import com.iambishistha.omanote.ui.theme.frosted
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntOffset
import com.iambishistha.omanote.ui.theme.Motion
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.PopupProperties
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.Omanote
import kotlinx.coroutines.withTimeoutOrNull

/** One action in a row's long-press menu (and its TalkBack custom action). */
data class RowMenuEntry(val label: String, val icon: ImageVector?, val destructive: Boolean = false, val onClick: () -> Unit)

/**
 * A row whose actions live behind gestures instead of icons: swipe left to delete (the caller
 * shows the Undo toast), long-press for [menu]. TalkBack gets every action as a custom action.
 * Taps still reach the row's own content (or [onClick]).
 */
@Composable
fun GestureRow(
    onDelete: (() -> Unit)?,
    menu: List<RowMenuEntry>,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    deleteLabel: String = "Delete",
    /** A double-click (double tap): a note's way into editing. */
    onDoubleClick: (() -> Unit)? = null,
    /** Text a mouse can select (a note): on a computer a drag selects it instead of swiping the row away. */
    selectableText: Boolean = false,
    content: @Composable () -> Unit,
) {
    val selecting = selectableText && com.iambishistha.omanote.platform.isDesktop
    val currentDouble by rememberUpdatedState(onDoubleClick)
    val c = Omanote.colors
    val currentDelete by rememberUpdatedState(onDelete)
    // The row follows the finger left; past 35% of its width (or a fling) the delete runs, and
    // the row always springs back, so a row a scope dialog or Undo keeps is never left swiped.
    val offset = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var width by remember { mutableStateOf(1) }
    var menuOpen by remember { mutableStateOf(false) }
    if (menu.isNotEmpty()) com.iambishistha.omanote.platform.ActionProbe("row-menu") { menuOpen = true }
    val tour = com.iambishistha.omanote.ui.tour.LocalTour.current
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val longPressMs = LocalViewConfiguration.current.longPressTimeoutMillis
    val actions = buildList {
        for (entry in menu) add(CustomAccessibilityAction(entry.label) { entry.onClick(); true })
        if (menu.none { it.label == deleteLabel }) onDelete?.let { add(CustomAccessibilityAction(deleteLabel) { it(); true }) }
    }

    Box(
        modifier
            // One TalkBack node per row: its text, its tap and its actions together.
            .semantics(mergeDescendants = true) { customActions = actions }
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            // Watched on the Initial pass without consuming, so selecting a word on the first click still works.
            .then(if (onDoubleClick != null) Modifier.pointerInput(Unit) {
                var lastUp = 0L
                var lastAt = androidx.compose.ui.geometry.Offset.Zero
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    val second = down.uptimeMillis - lastUp <= viewConfiguration.doubleTapTimeoutMillis && (down.position - lastAt).getDistance() <= viewConfiguration.touchSlop * 2
                    var moved = false
                    while (true) {
                        val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: break
                        if ((change.position - down.position).getDistance() > viewConfiguration.touchSlop) moved = true
                        if (!change.pressed) {
                            if (second && !moved) { lastUp = 0L; currentDouble?.invoke() } else if (!moved) { lastUp = change.uptimeMillis; lastAt = change.position } else lastUp = 0L
                            break
                        }
                    }
                }
            } else Modifier)
            // A right-click (desktop) opens the menu at once, as a long-press does on the phone. Desktop
            // Compose doesn't count a right-button press as "down", so it's watched as a raw press.
            .then(if (menu.isNotEmpty()) Modifier.onSecondaryClick { menuOpen = true } else Modifier)
            // Long-press watched on the Initial pass, before the row's own clickables, and the
            // release consumed so a long-press never also counts as a tap.
            .pointerInput(menu.isNotEmpty()) {
                if (menu.isEmpty()) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                    // Ends early (non-null) on a release or once the finger moves past touch slop:
                    // only a still, held press becomes a long-press.
                    val ended = withTimeoutOrNull(longPressMs) {
                        while (true) {
                            val change = awaitPointerEvent(PointerEventPass.Initial).changes.firstOrNull { it.id == down.id } ?: return@withTimeoutOrNull true
                            if (!change.pressed || (change.position - down.position).getDistance() > viewConfiguration.touchSlop) return@withTimeoutOrNull true
                        }
                        @Suppress("UNREACHABLE_CODE") true
                    }
                    if (ended == null) {
                        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                        menuOpen = true
                        do {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            event.changes.forEach { it.consume() }
                        } while (event.changes.any { it.pressed })
                    }
                }
            },
    ) {
        if (onDelete != null && offset.value < 0f) {
            // No red band: a round bin badge fades and grows in at the right edge as the row
            // slides; past the delete point it fills solid, so letting go reads as "delete".
            val progress = (-offset.value / (width * 0.35f)).coerceIn(0f, 1f)
            val armed = progress >= 1f
            val fill by androidx.compose.animation.animateColorAsState(if (armed) c.dangerSolid else c.dangerSurface, tween(Motion.FAST, easing = Motion.EaseOut), label = "swipe-fill")
            val ink by androidx.compose.animation.animateColorAsState(if (armed) c.dangerSolidInk else c.dangerInk, tween(Motion.FAST, easing = Motion.EaseOut), label = "swipe-ink")
            Box(Modifier.matchParentSize().padding(end = 12.dp), contentAlignment = Alignment.CenterEnd) {
                Box(
                    Modifier
                        .graphicsLayer {
                            alpha = progress
                            val s = 0.6f + 0.4f * progress
                            scaleX = s; scaleY = s
                        }
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(fill),
                    contentAlignment = Alignment.Center,
                ) { Icon(Phosphor.Trash, contentDescription = null, tint = ink, modifier = Modifier.size(16.dp)) }
            }
        }
        // While its menu is open, the row it belongs to is marked: a soft wash with a hairline
        // ring, a little wider than the row, so you can see whose options these are.
        val held by androidx.compose.animation.core.animateFloatAsState(if (menuOpen) 1f else 0f, tween(Motion.BASE, easing = Motion.EaseOut), label = "row-held")
        val wash = c.ink.copy(alpha = c.ink.alpha * 0.06f)
        val ring = c.lineFocus
        Box(
            Modifier
                .fillMaxWidth()
                .onSizeChanged { width = it.width.coerceAtLeast(1) }
                .offset { IntOffset(offset.value.roundToInt(), 0) }
                .drawBehind {
                    if (held <= 0.01f) return@drawBehind
                    val padX = 8.dp.toPx()
                    val padY = 4.dp.toPx()
                    val corner = androidx.compose.ui.geometry.CornerRadius(12.dp.toPx())
                    val at = androidx.compose.ui.geometry.Offset(-padX, -padY)
                    val box = androidx.compose.ui.geometry.Size(size.width + padX * 2, size.height + padY * 2)
                    drawRoundRect(wash, topLeft = at, size = box, cornerRadius = corner, alpha = held)
                    drawRoundRect(ring, topLeft = at, size = box, cornerRadius = corner, alpha = held, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
                }
                .draggable(
                    rememberDraggableState { delta -> scope.launch { offset.snapTo((offset.value + delta).coerceIn(-width.toFloat(), 0f)) } },
                    Orientation.Horizontal,
                    enabled = onDelete != null && !selecting,
                    onDragStopped = { velocity ->
                        if (offset.value < -width * 0.35f || velocity < -1200f) { tour?.report(com.iambishistha.omanote.ui.tour.TourEvent.RowSwiped); currentDelete?.invoke() }
                        offset.animateTo(0f, tween(Motion.BASE, easing = Motion.EaseOut))
                    },
                ),
        ) { if (selecting) androidx.compose.foundation.text.selection.SelectionContainer { content() } else content() }
        if (menuOpen) {
            // The tour's hold step ends when the menu goes (dismissed, an action picked, the row gone),
            // so its next card never lands on top of the open menu.
            androidx.compose.runtime.DisposableEffect(Unit) { onDispose { tour?.report(com.iambishistha.omanote.ui.tour.TourEvent.RowMenuClosed) } }
            MenuDrawer("Actions", menu.map { DrawerItem(it.label, it.icon, it.destructive, onClick = it.onClick) }, onDismiss = { menuOpen = false })
        }
    }
}
