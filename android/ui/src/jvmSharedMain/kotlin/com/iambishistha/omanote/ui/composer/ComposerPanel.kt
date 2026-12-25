package com.iambishistha.omanote.ui.composer

import androidx.compose.foundation.layout.widthIn
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.isMetaPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.iambishistha.omanote.ui.components.ODialog
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.Motion
import com.iambishistha.omanote.ui.tour.tourAnchor
import com.iambishistha.omanote.ui.hints.hintAnchor
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.Radius
import com.iambishistha.omanote.ui.theme.frosted
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * The composer as its own panel (spec §4): no close button — back, a tap on the dimmed canvas
 * or a drag down on the handle closes it; [header] (the type switcher) centred on top; Save a
 * round ✓ floating bottom-right over the writing area. At
 * least half the space above the keyboard, growing with its content.
 */
@Composable
fun ComposerPanel(
    onDismiss: () -> Unit,
    onSave: () -> Unit,
    canSave: Boolean,
    header: @Composable () -> Unit,
    /** The folder tab on top of the card (the composer is a folder card), and the card's border colour. */
    tab: (@Composable () -> Unit)? = null,
    border: Color? = null,
    /** While the folder stack is open, the composer's tips stay hidden. */
    hintsBlocked: Boolean = false,
    /** What a screen reader calls the panel. */
    title: String = "New item",
    /** False: no Save (a read-only view). */
    showSave: Boolean = true,
    /** A tap on the card where nothing else takes it: the text it holds gets the cursor. */
    onTapBody: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val scope = rememberCoroutineScope()
    val tapBody by androidx.compose.runtime.rememberUpdatedState(onTapBody)
    val density = LocalDensity.current
    val enter = remember { Animatable(1f) }
    val drag = remember { Animatable(0f) }
    // Opens the way a lifted folder does: a short rise on a fast-start curve, fading in early, so
    // it's there the moment you tap rather than travelling up the whole screen.
    LaunchedEffect(Unit) { enter.animateTo(0f, tween(com.iambishistha.omanote.ui.folders.FOLD_MS, easing = Motion.EaseOut)) }
    ODialog(onDismissRequest = onDismiss, properties = com.iambishistha.omanote.platform.edgeToEdgeDialogProperties()) {
        val c = Omanote.colors // the overlay surfaces ODialog provides
        com.iambishistha.omanote.platform.EdgeToEdgeDialogWindow()
        // The composer's own tips (kinds, folder tab) live in its window, over its panel.
        ComposerHints(hintsBlocked) { Box(Modifier.fillMaxSize()) {
            Box(
                Modifier
                    .fillMaxSize()
                    .alpha(1f - enter.value)
                    .background(Color.Black.copy(alpha = com.iambishistha.omanote.ui.components.SCRIM))
                    .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
            )
            // The space the panel may use: above the keyboard and the system bars.
            BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                val room = maxHeight
                val roomPx = constraints.maxHeight
                val dismissPx = roomPx * 0.25f
                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(start = 8.dp, end = 8.dp, bottom = 8.dp)
                        .offset { IntOffset(0, (composerRiseOffset(enter.value, roomPx) + drag.value).roundToInt()) }
                        .alpha(composerRiseAlpha(enter.value))
                        // Centred on the content beside the desktop's sidebar (and, with a panel open, on the screen's column beside it).
                        .offset(x = (com.iambishistha.omanote.ui.shell.LocalSideInset.current - com.iambishistha.omanote.ui.shell.LocalEndInset.current) / 2)
                        .widthIn(max = minOf(com.iambishistha.omanote.ui.shell.LocalContentMaxWidth.current, if (com.iambishistha.omanote.ui.shell.LocalEndInset.current > 0.dp) maxWidth - com.iambishistha.omanote.ui.shell.LocalSideInset.current - com.iambishistha.omanote.ui.shell.LocalEndInset.current - 16.dp else maxWidth))
                        .fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Column(Modifier.fillMaxWidth().tourAnchor(com.iambishistha.omanote.ui.tour.TourTarget.COMPOSER)) {
                    if (tab != null) Box(Modifier.fillMaxWidth()) { tab() }
                    // Under a tab the card's top-left corner is square, as a folder card's is.
                    val shape = if (tab != null) RoundedCornerShape(topEnd = COMPOSER_RADIUS, bottomStart = COMPOSER_RADIUS, bottomEnd = COMPOSER_RADIUS) else RoundedCornerShape(COMPOSER_RADIUS)
                    Box(
                        Modifier
                            .fillMaxWidth()
                            // A steady height: the panel never resizes to its content (a kind switch, the
                            // folder stack), so it doesn't bounce; it only follows the keyboard, frame by frame.
                            .height(minOf(room * 0.92f, PANEL_HEIGHT))
                            .shadow(8.dp, shape)
                            .clip(shape)
                            // Solid: nothing shows through the composer.
                            .background(com.iambishistha.omanote.ui.folders.cardBody(com.iambishistha.omanote.ui.theme.LocalBaseColors.current))
                            .then(if (border != null) Modifier.border(1.dp, border, shape) else Modifier)
                            // The panel swallows taps, so only a tap on the dim area outside closes it; one
                            // on the card's empty space puts the cursor in its text, as if the whole card
                            // were the field. A pointer tap only: a clickable also clicks on Space and Enter
                            // typed in the field inside, which would jump the cursor mid-sentence.
                            .pointerInput(Unit) { detectTapGestures { tapBody?.invoke() } }
                            .testTag("composer-panel")
                            .semantics { paneTitle = title },
                    ) {
                        val latestCanSave by androidx.compose.runtime.rememberUpdatedState(canSave)
                        val latestSave by androidx.compose.runtime.rememberUpdatedState(onSave)
                        Column(
                            Modifier.fillMaxWidth().padding(bottom = 64.dp).onPreviewKeyEvent { e ->
                                // Ctrl+Enter (Cmd+Enter on a Mac) saves from any field, as Save does; in a
                                // note, where Enter makes a new line, it's the keyboard's only way to save.
                                val save = e.type == androidx.compose.ui.input.key.KeyEventType.KeyDown &&
                                    e.key == androidx.compose.ui.input.key.Key.Enter && (e.isCtrlPressed || e.isMetaPressed)
                                if (save && latestCanSave) latestSave()
                                save
                            },
                        ) {
                            // The handle: drag down to close.
                            Box(
                                Modifier
                                    .fillMaxWidth()
                                    .draggable(
                                        rememberDraggableState { delta -> scope.launch { drag.snapTo((drag.value + delta).coerceAtLeast(0f)) } },
                                        Orientation.Vertical,
                                        onDragStopped = { velocity ->
                                            if (drag.value > dismissPx || velocity > 1200f) {
                                                onDismiss()
                                                // Still here after that: a save was refused, so the panel goes back up.
                                                kotlinx.coroutines.delay(CLOSED_BY_MS)
                                            }
                                            drag.animateTo(0f, tween(Motion.BASE, easing = Motion.EaseOut))
                                        },
                                    )
                                    .padding(top = 10.dp, bottom = 8.dp),
                                contentAlignment = Alignment.Center,
                            ) { Box(Modifier.width(30.dp).height(4.dp).clip(CircleShape).background(c.line)) }
                            content()
                        }
                        // The kind switch and Save share the card's foot.
                        Box(Modifier.align(Alignment.BottomStart).padding(start = 12.dp, bottom = 12.dp).tourAnchor(com.iambishistha.omanote.ui.tour.TourTarget.KINDS)) { header() }
                        // Save shows only once there's something to save: a faded one still reads as tappable.
                        androidx.compose.animation.AnimatedVisibility(
                            visible = showSave && canSave,
                            modifier = Modifier.align(Alignment.BottomEnd).padding(12.dp),
                            enter = androidx.compose.animation.fadeIn(tween(Motion.BASE)) + androidx.compose.animation.scaleIn(tween(Motion.BASE, easing = Motion.EaseOut), initialScale = 0.8f),
                            exit = androidx.compose.animation.fadeOut(tween(Motion.BASE)) + androidx.compose.animation.scaleOut(tween(Motion.BASE), targetScale = 0.8f),
                        ) { SaveButton(true, onSave, Modifier) }
                    }
                    }
                }
            }
        } }
    }
}

@Composable
private fun SaveButton(enabled: Boolean, onSave: () -> Unit, modifier: Modifier) {
    val c = Omanote.colors
    Box(
        modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(if (enabled) c.actionPrimary else c.surfaceMuted)
            .then(if (enabled) Modifier.clickable(onClick = onSave) else Modifier)
            .semantics { contentDescription = "Save"; role = Role.Button; if (!enabled) disabled() },
        contentAlignment = Alignment.Center,
    ) { Icon(Phosphor.Check, contentDescription = null, tint = if (enabled) c.actionPrimaryInk else c.inkFaint, modifier = Modifier.size(18.dp)) }
}

/** The composer's height when there's room for it. */
private val PANEL_HEIGHT = 440.dp

/** The composer window's tips host (its kinds and folder-tab tips); plain content without a tip store. */
@Composable
private fun ComposerHints(blocked: Boolean, content: @Composable () -> Unit) {
    // The walkthrough's spotlight in this window too, while a tour is running (spec: "The tour runner").
    val tour = com.iambishistha.omanote.ui.tour.LocalTour.current
    if (tour != null) return com.iambishistha.omanote.ui.tour.TourHost(tour, com.iambishistha.omanote.ui.tour.LocalTourLeave.current) { ComposerTips(blocked, content) }
    ComposerTips(blocked, content)
}

@Composable
private fun ComposerTips(blocked: Boolean, content: @Composable () -> Unit) {
    val hints = com.iambishistha.omanote.ui.hints.LocalHints.current ?: return content()
    com.iambishistha.omanote.ui.hints.HintHost(hints, setOf(com.iambishistha.omanote.ui.hints.HintId.FOLDER_TAB), blocked, content = content)
}

/** How far below its place the composer starts: a fifth of the room, like a folder rising from mid-screen. */
private const val RISE = 0.2f

/** The panel's offset at [enter] (1 = just opened, 0 = settled), in a room [roomPx] tall. */
internal fun composerRiseOffset(enter: Float, roomPx: Int): Float = enter * roomPx * RISE

/** The panel's opacity at [enter]: fully there a third of the way in, as a lifted folder is. */
internal fun composerRiseAlpha(enter: Float): Float = ((1f - enter) * 3f).coerceIn(0f, 1f)

/** By when a panel dragged down to close has gone. */
private const val CLOSED_BY_MS = 500L
