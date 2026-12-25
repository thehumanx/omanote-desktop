package com.iambishistha.omanote.desktop.link

import androidx.compose.foundation.layout.padding
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.platform.DesktopBackDispatcher
import com.iambishistha.omanote.ui.theme.LocalPowerSave
import com.iambishistha.omanote.ui.theme.Motion

/** The page's share of the window until it's dragged, and its narrowest. Picked in the link panel lab. */
const val PANEL_SHARE = 0.45f
val PANEL_MIN: Dp = 420.dp

/** Narrower than this beside the panel, omanote gives the page the whole window instead. */
val OMANOTE_MIN: Dp = 480.dp

/** Dragged, neither side goes below this share of the window (nor below its own minimum). */
const val MIN_SHARE = 0.3f

/** How wide the divider's grip is, on omanote's side of the line (a web view on top would swallow it). */
private val GRIP: Dp = 8.dp

/**
 * The page's width in a window [window] wide at [share]: kept between the page's minimum
 * ([PANEL_MIN], or 30% if more) and what leaves omanote its own ([OMANOTE_MIN], or 30%). When the
 * window can't fit both minimums, the page takes all of it.
 */
fun panelWidth(window: Dp, share: Float = PANEL_SHARE): Dp {
    val pageMin = maxOf(PANEL_MIN, window * MIN_SHARE)
    val appMin = maxOf(OMANOTE_MIN, window * MIN_SHARE)
    if (window - pageMin < appMin) return window
    return (window * share).coerceIn(pageMin, window - appMin)
}

/**
 * Escape: a layer of omanote's (a sheet, the composer, a menu: [layerOpen]) first, then the open
 * page, then omanote's own going back (a screen, a folder, the note being edited).
 */
fun escape(back: DesktopBackDispatcher, panel: LinkPanelState, layerOpen: () -> Boolean): Boolean {
    if (panel.url != null && !layerOpen()) {
        panel.close()
        return true
    }
    if (back.back()) return true
    if (panel.url == null) return false
    panel.close()
    return true
}

/**
 * The window: omanote ([app]) and, while a link is open, the page beside it on the right.
 * Opening slides the page in as omanote narrows in step; closing slides it back out. When the
 * window is too narrow for both, the page slides over omanote at the window's full width.
 */
@Composable
fun DesktopWindowContent(panel: LinkPanelState, app: @Composable () -> Unit, page: @Composable (url: String, Modifier) -> Unit) {
    val still = LocalPowerSave.current
    val open = panel.url != null
    // The page stays drawn while it slides out.
    var shown by remember { mutableStateOf(panel.url) }
    if (panel.url != null) shown = panel.url
    val progress = remember { Animatable(if (open) 1f else 0f) }
    LaunchedEffect(open) {
        val target = if (open) 1f else 0f
        if (still) progress.snapTo(target)
        else progress.animateTo(target, tween(Motion.DRAWER, easing = if (open) Motion.EaseOut else Motion.EaseInOut))
        if (!open) shown = null
    }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val full = maxWidth
        val pw = panelWidth(full, panel.share)
        val over = pw == full
        val p = progress.value
        val url = shown
        // omanote's frame and scene run on under the page's card, so its gaps match omanote's own.
        val room by androidx.compose.runtime.rememberUpdatedState(if (over || url == null) 0.dp else pw)
        val beyond = remember { com.iambishistha.omanote.ui.shell.WindowBeyond { room * progress.value } }
        Row(Modifier.fillMaxSize()) {
            Box(
                Modifier.width(if (over) full else full - pw * p).fillMaxHeight()
                    // A press on omanote's side takes the keyboard back from the page (GtkKeyboard).
                    // Only watched: the press still reaches whatever is under it.
                    .then(if (url != null) Modifier.pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                                if (e.type == androidx.compose.ui.input.pointer.PointerEventType.Press) GtkKeyboard.takeBack()
                            }
                        }
                    } else Modifier),
            ) {
                androidx.compose.runtime.CompositionLocalProvider(com.iambishistha.omanote.ui.shell.LocalWindowBeyond provides beyond) { app() }
            }
        }
        // The line between the two, which is also the handle that resizes them.
        // Beside omanote's frame (its sidebar showing), the frame's gap is the line: the handle stays, unseen.
        val framed = full - pw * p >= com.iambishistha.omanote.ui.shell.SIDEBAR_MIN_WIDTH
        if (url != null && p > 0f && !over) Divider(panel, full, Modifier.offset(x = full - pw * p - GRIP), showLine = !framed)
        if (url != null && p > 0f) {
            Box(
                Modifier.align(Alignment.TopEnd).width(pw * p).fillMaxHeight().clipToBounds(),
            ) {
                Box(
                    Modifier.wrapContentWidth(Alignment.Start, unbounded = true).requiredWidth(pw).fillMaxHeight()
                        .graphicsLayer { alpha = (p * 1.4f).coerceAtMost(1f) },
                ) {
                    // On the frame the page is a card too, as in Zen's split view (spec 2026-12-11-zen-shell-design).
                    // One place for the page either way: a resize across the frame's width moved it between
                    // two, which built a new web view and reloaded the page.
                    val card = if (framed) {
                        val shape = androidx.compose.foundation.shape.RoundedCornerShape(com.iambishistha.omanote.ui.shell.CARD_RADIUS)
                        val inset = com.iambishistha.omanote.ui.shell.FRAME_INSET
                        // omanote paints the frame round the card beside its sidebar; else the card brings its own.
                        val edge = if (beyond.framed) com.iambishistha.omanote.ui.shell.cardEdge(com.iambishistha.omanote.ui.theme.Omanote.colors.line, beyond.sceneOn) else com.iambishistha.omanote.ui.theme.Omanote.colors.line
                        // The web view is drawn by the system over the window, so it can't be clipped to the
                        // card's corners: it stops short of the card's edge (the border shows round it) and of
                        // its foot, where a strip in the page's own colour carries the rounded corners.
                        val foot = panel.pageColour ?: com.iambishistha.omanote.ui.theme.Omanote.colors.surface
                        Modifier
                            .then(if (beyond.framed) Modifier else Modifier.background(com.iambishistha.omanote.ui.theme.frameColor(com.iambishistha.omanote.ui.theme.LocalDarkTheme.current)))
                            .padding(top = inset, end = inset, bottom = inset)
                            .clip(shape)
                            .background(foot)
                            .border(1.dp, edge, shape)
                    } else Modifier
                    Box(Modifier.fillMaxSize().then(card)) {
                        page(url, if (framed) Modifier.padding(start = 1.dp, top = 1.dp, end = 1.dp, bottom = com.iambishistha.omanote.ui.shell.CARD_RADIUS) else Modifier)
                    }
                }
            }
        }
    }
}

/**
 * The line between omanote and the page, at the right edge of a [GRIP]-wide handle: drag it to
 * resize both sides, double-click it for the default split. The pointer is followed by where it is
 * in the window, since the handle moves under it as it drags.
 */
@Composable
private fun Divider(panel: LinkPanelState, full: Dp, modifier: Modifier, showLine: Boolean = true) {
    val line = com.iambishistha.omanote.ui.theme.Omanote.colors.line
    val left = remember { floatArrayOf(0f) }
    Box(
        modifier
            .width(GRIP)
            .fillMaxHeight()
            .onGloballyPositioned { left[0] = it.positionInWindow().x }
            .pointerHoverIcon(PointerIcon(java.awt.Cursor(java.awt.Cursor.E_RESIZE_CURSOR)))
            .pointerInput(full) {
                val fullPx = full.toPx()
                val gripPx = GRIP.toPx()
                var lastTap = -1L
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val startX = left[0] + down.position.x
                    // Where on the grip it was taken, so the line keeps that distance from the pointer.
                    val grab = down.position.x
                    var dragged = false
                    while (true) {
                        val change = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            if (!dragged) {
                                if (lastTap >= 0 && change.uptimeMillis - lastTap < viewConfiguration.doubleTapTimeoutMillis) { panel.reset(); lastTap = -1L }
                                else lastTap = change.uptimeMillis
                            } else panel.settle()
                            break
                        }
                        val x = left[0] + change.position.x
                        if (!dragged && kotlin.math.abs(x - startX) < 2f) continue
                        dragged = true
                        change.consume()
                        val pageWidth = fullPx - (x - grab + gripPx)
                        panel.drag(panelWidth(full, pageWidth / fullPx).value * density / fullPx)
                    }
                }
            }
            .drawBehind { if (showLine) drawLine(line, Offset(size.width - 0.5f, 0f), Offset(size.width - 0.5f, size.height), 1f) },
    )
}

