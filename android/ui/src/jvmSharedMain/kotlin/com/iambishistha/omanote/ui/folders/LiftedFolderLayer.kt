package com.iambishistha.omanote.ui.folders

import androidx.compose.foundation.layout.widthIn
import kotlinx.coroutines.flow.first
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.ui.theme.Motion

/** Where folders sit on a screen that opens them over itself (the canvas's folder tabs), by key. */
class FolderAnchors {
    val at = HashMap<Any, LayoutCoordinates>()
}

val LocalFolderAnchors = staticCompositionLocalOf<FolderAnchors?> { null }

/** Records this folder's place, so a lifted folder can rise from it and settle back into it. */
fun Modifier.folderAnchor(key: Any, anchors: FolderAnchors?): Modifier =
    if (anchors == null) this else onGloballyPositioned { anchors.at[key] = it }

/** A lifted folder's state, for the card the caller draws: open (or settling back), how far it has risen, and the room its body has. */
class LiftedFolder(val open: Boolean, val lift: Float, val room: Dp, val close: () -> Unit)

/**
 * The gap over an open folder. On a phone, a little under the status bar. On a computer, the same
 * 16 dp as at its sides, from the edge of the card the screen sits on.
 */
@Composable
internal fun liftTop(): Dp = com.iambishistha.omanote.ui.shell.LocalCardTop.current + if (com.iambishistha.omanote.platform.isDesktop) 16.dp else 8.dp

/**
 * A folder opened over a screen that isn't its own (the canvas): the screen dims (bars too), and
 * the folder's card fades in as it rises from its anchor to near the top; a tap on the dim, the
 * card's tab or back sends it back down. [card] draws the folder [key] for the given state.
 */
@Composable
fun LiftedFolderLayer(
    openKey: Any?,
    anchors: FolderAnchors,
    onClose: () -> Unit,
    card: @Composable (key: Any, state: LiftedFolder) -> Unit,
) {
    val density = LocalDensity.current
    var shown by remember { mutableStateOf(openKey) }
    if (openKey != null && openKey != shown) shown = openKey
    val lift = remember { Animatable(if (openKey != null) 1f else 0f) }
    var here by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var from by remember { mutableStateOf(0f) }
    fun anchorY(key: Any?): Float? {
        val me = here?.takeIf { it.isAttached } ?: return null
        val at = key?.let { anchors.at[it] }?.takeIf { it.isAttached } ?: return null
        return me.localPositionOf(at, Offset.Zero).y
    }
    LaunchedEffect(openKey) {
        if (openKey != null) {
            // The first time, this layer isn't on screen yet (the shell draws it a frame later), so
            // wait for it before measuring the tab: otherwise the folder rises from the top.
            if (anchorY(openKey) == null) {
                kotlinx.coroutines.withTimeoutOrNull(200) {
                    androidx.compose.runtime.snapshotFlow { here?.isAttached == true }.first { it }
                }
            }
            anchorY(openKey)?.let { from = it }
            lift.animateTo(1f, tween(FOLD_MS, easing = Motion.EaseOut))
        } else if (shown != null) {
            anchorY(shown)?.let { from = it }
            lift.animateTo(0f, tween(FOLD_MS, easing = Motion.EaseOut))
            shown = null
        }
    }
    val layer: @Composable () -> Unit = layer@{
        val key = shown ?: return@layer
        val t = lift.value
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer { alpha = t }
                // Over the frosted screen a light dim is enough; without blur (before Android 12) a deeper one.
                .background(Color.Black.copy(alpha = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) 0.2f else 0.35f))
                .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClose),
        )
        BoxWithConstraints(Modifier.fillMaxSize().onGloballyPositioned { here = it }) {
            val statusTop = WindowInsets.statusBars.getTop(density)
            val navBottom = WindowInsets.navigationBars.getBottom(density)
            // The whole screen, as an open folder on its own page: under the status bar down to the
            // navigation bar (or the keyboard), the add pill floating over its foot.
            val gap = liftTop()
            val top = statusTop + with(density) { gap.toPx() }
            val imeBottom = WindowInsets.ime.getBottom(density)
            val below = maxOf(with(density) { navBottom.toDp() } + PILL_TOP + 16.dp, with(density) { imeBottom.toDp() } + 8.dp)
            val room = (maxHeight - with(density) { statusTop.toDp() } - gap - 40.dp - below).coerceAtLeast(120.dp)
            Box(
                Modifier
                    // A wide window (desktop): the card keeps the app's column, centred.
                    .align(androidx.compose.ui.Alignment.TopCenter)
                    .widthIn(max = com.iambishistha.omanote.ui.shell.LocalContentMaxWidth.current)
                    .offset { IntOffset(0, (from + (top - from) * t).toInt()) }
                    .padding(horizontal = 16.dp)
                    .graphicsLayer { alpha = (t * 3f).coerceIn(0f, 1f) }
                    .testTag("lifted-folder")
                    .pointerInput(Unit) { detectTapGestures { } },
            ) {
                androidx.compose.runtime.CompositionLocalProvider(LocalLiftedListEnd provides 16.dp) {
                    card(key, LiftedFolder(openKey == key, t, room, onClose))
                }
            }
        }
    }
    // The screen behind unfrosts the moment the folder starts folding back, not after it lands.
    if (!com.iambishistha.omanote.ui.shell.ShellOverlay(shown != null, layer, frosted = openKey != null)) layer()
}
