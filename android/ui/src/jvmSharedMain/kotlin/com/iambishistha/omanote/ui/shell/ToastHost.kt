package com.iambishistha.omanote.ui.shell

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.domain.randomId
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.Omanote
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class Toast(
    val id: String,
    val title: String,
    val highlight: String? = null,
    val actionLabel: String? = null,
    val action: (() -> Unit)? = null,
    val durationMs: Long = 5_000,
)

/** The app's toasts (ToastHost.tsx): a short stack at the top, each gone after five seconds. */
class ToastQueue {
    private val state = MutableStateFlow<List<Toast>>(emptyList())
    val toasts: StateFlow<List<Toast>> = state

    fun show(title: String, highlight: String? = null, actionLabel: String? = null, action: (() -> Unit)? = null) {
        state.value = (state.value + Toast(randomId(), title, highlight, actionLabel, action)).takeLast(3)
    }

    /** `showDeleteToast`: "Deleted todo: <title>" with Undo. */
    fun showDeleted(kind: String, content: String, undo: (() -> Unit)?) =
        show("Deleted $kind:", truncateForToast(content), if (undo != null) "Undo" else null, undo)

    fun remove(id: String) {
        state.value = state.value.filterNot { it.id == id }
    }

    companion object {
        fun truncateForToast(value: String, max: Int = 72): String {
            val normalized = value.replace(Regex("\\s+"), " ").trim()
            if (normalized.isEmpty()) return "Untitled"
            return if (normalized.length > max) normalized.take(max - 1).trimEnd() + "…" else normalized
        }
    }
}

@Composable
fun ToastHost(queue: ToastQueue, modifier: Modifier = Modifier) = com.iambishistha.omanote.ui.theme.OverlayColors { ToastHostContent(queue = queue, modifier = modifier) }

@Composable
private fun ToastHostContent(queue: ToastQueue, modifier: Modifier = Modifier) {
    val toasts by queue.toasts.collectAsState()
    val c = Omanote.colors
    Column(
        modifier.statusBarsPadding().padding(top = 16.dp).widthIn(max = 420.dp).fillMaxWidth(0.92f),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Keyed whole: one toast going mustn't start the next one's time again.
        for (toast in toasts) androidx.compose.runtime.key(toast.id) {
            // With TalkBack or similar on, Android's recommended time (longer) so Undo can be reached.
            val a11y = androidx.compose.ui.platform.LocalAccessibilityManager.current
            LaunchedEffect(toast.id) {
                delay(a11y?.calculateRecommendedTimeoutMillis(toast.durationMs, containsIcons = false, containsText = true, containsControls = toast.actionLabel != null) ?: toast.durationMs)
                queue.remove(toast.id)
            }
            // Each toast starts hidden and comes down from above the top edge as it fades in (a
            // `visible = true` from the start never plays its entrance). Still with reduced motion.
            val still = com.iambishistha.omanote.ui.scene.reducedMotion()
            val arrive = androidx.compose.runtime.remember { androidx.compose.animation.core.MutableTransitionState(still).apply { targetState = true } }
            val glide = androidx.compose.animation.core.tween<androidx.compose.ui.unit.IntOffset>(com.iambishistha.omanote.ui.theme.Motion.DRAWER, easing = com.iambishistha.omanote.ui.theme.Motion.EaseOut)
            AnimatedVisibility(
                visibleState = arrive,
                enter = fadeIn(androidx.compose.animation.core.tween(com.iambishistha.omanote.ui.theme.Motion.SLOW)) + slideInVertically(glide) { h -> -h * 3 / 2 },
                exit = fadeOut(),
            ) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .shadow(8.dp, RoundedCornerShape(12.dp), ambientColor = c.ink.copy(alpha = 0.06f), spotColor = c.ink.copy(alpha = 0.06f))
                        .clip(RoundedCornerShape(12.dp))
                        .background(c.surface)
                        .border(1.dp, c.line, RoundedCornerShape(12.dp))
                        // Announced as it appears ("Deleted · Undo"), without moving the screen reader's focus.
                        .semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }
                        .padding(start = 16.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        buildAnnotatedString {
                            withStyle(SpanStyle(fontWeight = FontWeight.Medium)) { append(toast.title) }
                            toast.highlight?.let { withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(" $it") } }
                        },
                        Modifier.weight(1f).padding(vertical = 4.dp),
                        color = c.ink,
                        fontSize = 14.sp,
                    )
                    if (toast.actionLabel != null) {
                        Text(
                            toast.actionLabel,
                            Modifier
                                .padding(start = 12.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(c.surfaceMuted)
                                .clickable(role = androidx.compose.ui.semantics.Role.Button) {
                                    toast.action?.invoke()
                                    queue.remove(toast.id)
                                }
                                .padding(horizontal = 12.dp, vertical = 6.dp),
                            color = c.ink,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(Modifier.size(4.dp))
                    Icon(
                        Phosphor.X,
                        contentDescription = "Dismiss",
                        tint = c.inkMuted,
                        modifier = Modifier.clip(RoundedCornerShape(8.dp)).clickable { queue.remove(toast.id) }.padding(8.dp).size(16.dp),
                    )
                }
            }
        }
    }
}
