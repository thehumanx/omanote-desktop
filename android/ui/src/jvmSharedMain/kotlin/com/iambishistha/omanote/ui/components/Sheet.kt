package com.iambishistha.omanote.ui.components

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
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.Motion
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.Radius
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** Dragged down this far and let go, the sheet closes (useDrawerDrag). */
private val DISMISS_DRAG = 120.dp

/**
 * The web's floating mobile drawer (ComposerSheet / MobileEditDrawer): inset from the
 * edges, rounded, over a dimmed backdrop, with Cancel and Save in its top row
 * (DrawerHeaderRow). Drag the top row down or tap the backdrop to close.
 */
@Composable
fun Sheet(
    label: String,
    onDismiss: () -> Unit,
    onSave: (() -> Unit)?,
    canSave: Boolean = true,
    /** True: no Cancel / Save row, only a strip that drags the sheet closed (a sheet you pick from and that closes itself). */
    handle: Boolean = false,
    /** On a computer, narrower than the app's column (a small picker). */
    maxWidth: androidx.compose.ui.unit.Dp? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Omanote.colors
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val enter = remember { Animatable(1f) }
    val drag = remember { Animatable(0f) }
    LaunchedEffect(Unit) { enter.animateTo(0f, tween(Motion.DRAWER, easing = Motion.Drawer)) }
    val dismissPx = with(density) { DISMISS_DRAG.toPx() }
    com.iambishistha.omanote.ui.components.ODialog(onDismissRequest = onDismiss, properties = com.iambishistha.omanote.platform.edgeToEdgeDialogProperties()) {
        val c = com.iambishistha.omanote.ui.theme.Omanote.colors // the overlay surfaces OPopup/ODialog provide, not the scene ones outside
        // Compose 1.7 leaves the dialog window fitting the system bars and keyboard itself, so
        // those insets never reach imePadding/navigationBarsPadding and the keyboard covers the
        // sheet. Set the window up edge-to-edge the way Compose 1.9's DialogWrapper does.
        com.iambishistha.omanote.platform.EdgeToEdgeDialogWindow()
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val height = constraints.maxHeight
            Box(
                Modifier
                    .fillMaxSize()
                    .alpha(1f - enter.value)
                    .background(Color.Black.copy(alpha = 0.65f))
                    .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
            )
            Column(
                Modifier
                    // A computer's sheets sit in the middle of the window; a phone's rise from the bottom.
                    .align(if (com.iambishistha.omanote.platform.isDesktop) Alignment.Center else Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .imePadding()
                    .padding(start = 16.dp, end = 16.dp, bottom = 16.dp)
                    .offset { IntOffset(0, (enter.value * height + drag.value).roundToInt()) }
                    // Centred on the content beside the desktop's sidebar.
                    .offset(x = com.iambishistha.omanote.ui.shell.LocalSideInset.current / 2)
                    // A wide window (desktop): the sheet keeps the app column's width, centred.
                    .widthIn(max = if (maxWidth != null && com.iambishistha.omanote.platform.isDesktop) minOf(maxWidth, com.iambishistha.omanote.ui.shell.LocalContentMaxWidth.current) else com.iambishistha.omanote.ui.shell.LocalContentMaxWidth.current)
                    .fillMaxWidth()
                    .heightIn(max = maxHeight * 0.85f)
                    .shadow(8.dp, RoundedCornerShape(com.iambishistha.omanote.ui.theme.SurfaceRadius))
                    .clip(RoundedCornerShape(com.iambishistha.omanote.ui.theme.SurfaceRadius))
                    .background(c.surfaceRaised)
                    .semantics { paneTitle = label },
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .draggable(
                            rememberDraggableState { delta -> scope.launch { drag.snapTo((drag.value + delta).coerceAtLeast(0f)) } },
                            Orientation.Vertical,
                            onDragStopped = {
                                if (drag.value > dismissPx) onDismiss() else drag.animateTo(0f, tween(Motion.BASE, easing = Motion.EaseOut))
                            },
                        )
                        .padding(start = 16.dp, end = 16.dp, top = if (handle) 10.dp else 12.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = if (handle) Arrangement.Center else Arrangement.Start,
                ) {
                    // [handle]: no pill drawn (it read as a grip); the row still drags the sheet closed.
                    if (!handle) {
                        RoundIconButton(Phosphor.X, "Cancel", onClick = onDismiss)
                        Box(Modifier.weight(1f))
                        if (onSave != null) RoundIconButton(Phosphor.Check, "Save", enabled = canSave, onClick = onSave)
                    }
                }
                content()
            }
        }
    }
}


/** The 32dp round Cancel / Save buttons of DrawerHeaderRow. */
@Composable
fun RoundIconButton(icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    val c = Omanote.colors
    Box(
        Modifier
            .alpha(if (enabled) 1f else 0.4f)
            .size(32.dp)
            .clip(CircleShape)
            .background(c.surfaceMuted)
            .border(1.dp, c.line, CircleShape)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = label; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = c.inkMuted, modifier = Modifier.size(16.dp))
    }
}
