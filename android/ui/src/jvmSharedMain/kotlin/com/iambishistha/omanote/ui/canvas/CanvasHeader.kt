package com.iambishistha.omanote.ui.canvas

import com.iambishistha.omanote.ui.tour.tourAnchor
import com.iambishistha.omanote.ui.hints.hintAnchor

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.domain.fromDateKey

import com.iambishistha.omanote.ui.theme.Omanote
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.math.abs

private val FULL_DATE = DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.US)

/** The canvas's big heading: "Today", "Yesterday", or the weekday further back. */
internal fun dayHeading(dateKey: String, todayKey: String): String {
    val date = fromDateKey(dateKey)
    val today = fromDateKey(todayKey)
    return when (date) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        else -> date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US)
    }
}

/** How far a sideways drag on the heading goes before it steps a day (BottomNav's 56px). */
private val STEP_DISTANCE = 56.dp

/** "2 todos · 1 note · 1 event": zeros left out; empty when the day has nothing. */
fun formatDayCounts(counts: DayCounts): String = listOf(
    counts.todos to "todo", counts.notes to "note", counts.bookmarks to "bookmark", counts.events to "event", counts.files to "file",
).filter { it.first > 0 }.joinToString(" · ") { (n, word) -> "$n ${if (n == 1) word else "${word}s"}" }

/**
 * The canvas's day heading (spec §3): the short weekday, large; the full date under
 * it (tap for a calendar); the day's counts (tap for Insights); a "Today" pill on a past day.
 * A sideways drag on the heading steps a day — rows below own their own sideways swipes.
 */
@Composable
fun CanvasHeader(
    dateKey: String,
    todayKey: String,
    counts: DayCounts,
    earliestKey: String,
    dayActivity: Map<String, Int>,
    avatar: @Composable () -> Unit,
    onPickDay: (String) -> Unit,
    onStepDay: (Int) -> Unit,
    onToday: () -> Unit,
    onOpenInsights: () -> Unit,
) {
    val c = Omanote.colors
    val date = fromDateKey(dateKey)
    var picking by remember { mutableStateOf(false) }
    val hints = com.iambishistha.omanote.ui.hints.LocalHints.current
    var dragged by remember { mutableFloatStateOf(0f) }
    val stepPx = with(LocalDensity.current) { STEP_DISTANCE.toPx() }
    Column(
        Modifier
            .fillMaxWidth()
            .testTag("canvas-header")
            .draggable(
                rememberDraggableState { delta -> dragged += delta },
                Orientation.Horizontal,
                onDragStopped = {
                    // Right shows the day before; left the day after.
                    if (abs(dragged) > stepPx) onStepDay(if (dragged > 0) -1 else 1)
                    dragged = 0f
                },
            ),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            Column(
                // Read aloud as the day and date it shows, with "Change day" as what a tap does.
                Modifier.tourAnchor(com.iambishistha.omanote.ui.tour.TourTarget.DATE).testTag("change-day").clickable(onClickLabel = "Change day", role = Role.Button) { picking = true }
                    .semantics(mergeDescendants = true) {},
            ) {
                Text(dayHeading(dateKey, todayKey), Modifier.height(40.dp).wrapContentHeight(unbounded = true).alpha(if (com.iambishistha.omanote.ui.shell.LocalNavTitleHidden.current) 0f else 1f), color = c.ink, fontFamily = com.iambishistha.omanote.ui.theme.LocalTitleFont.current, fontSize = com.iambishistha.omanote.ui.shell.titleSize(), lineHeight = com.iambishistha.omanote.ui.shell.titleSize(40f), overflow = androidx.compose.ui.text.style.TextOverflow.Visible, fontWeight = FontWeight.ExtraBold)
                // The chevron says the date opens something: the day jump.
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                    Text(date.format(FULL_DATE), color = c.inkFaint, fontSize = 13.sp, fontWeight = FontWeight.Bold)
                    androidx.compose.material3.Icon(com.iambishistha.omanote.ui.icons.Phosphor.CaretDown, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(14.dp))
                }
            }
            Spacer(Modifier.weight(1f))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (dateKey != todayKey) {
                    Text(
                        "Today",
                        Modifier.clip(CircleShape).background(c.surfaceMuted).clickable(onClick = onToday).padding(horizontal = 10.dp, vertical = 4.dp),
                        color = c.ink, fontSize = 12.sp, fontWeight = FontWeight.Bold,
                    )
                }
                avatar()
            }
        }
        // Always there: it is the way into Insights, even before the day's first capture.
        val line = formatDayCounts(counts).ifEmpty { "Nothing saved" }
        run {
            Text(
                line,
                // Read aloud as the counts it shows, with "Open insights" as what a tap does.
                Modifier.testTag("open-insights").clickable(onClickLabel = "Open insights", onClick = onOpenInsights),
                color = c.inkFaint, fontSize = 13.sp,
            )
        }
    }
    if (picking) {
        DayJumpSheet(dateKey, earliestKey, todayKey, dayActivity, onDismiss = { picking = false }) {
            picking = false
            onPickDay(it)
        }
    }
}

/** The sidebar's name for a past day: "Yesterday", or "Mon, Dec 8" further back. */
fun sideDayLabel(dateKey: String, todayKey: String): String {
    val date = fromDateKey(dateKey)
    return if (date == fromDateKey(todayKey).minusDays(1)) "Yesterday" else date.format(SIDE_DATE)
}

private val SIDE_DATE = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)
