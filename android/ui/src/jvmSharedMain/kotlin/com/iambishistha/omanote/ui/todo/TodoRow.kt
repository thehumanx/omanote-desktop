package com.iambishistha.omanote.ui.todo

import com.iambishistha.omanote.ui.tour.tourAnchor
import androidx.compose.ui.layout.FirstBaseline
import androidx.compose.foundation.layout.Column
import com.iambishistha.omanote.ui.components.GestureRow
import com.iambishistha.omanote.ui.components.RowMenuEntry

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.domain.Todo
import com.iambishistha.omanote.domain.daysBetweenKeys
import com.iambishistha.omanote.domain.describeRecurrenceRule
import com.iambishistha.omanote.domain.formatCompletedLabel
import com.iambishistha.omanote.domain.formatClockTime
import com.iambishistha.omanote.domain.formatTimeLabel
import com.iambishistha.omanote.domain.formatLongDateKey
import com.iambishistha.omanote.domain.toDateKey
import com.iambishistha.omanote.domain.formatDueChip
import com.iambishistha.omanote.domain.formatFutureTodoCanvasLabel
import com.iambishistha.omanote.domain.formatShortDate
import com.iambishistha.omanote.domain.isFutureDateKey
import com.iambishistha.omanote.ui.components.richTextAnnotated
import com.iambishistha.omanote.ui.components.tagBackgrounds
import com.iambishistha.omanote.ui.components.AttachmentLinkPreview
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.Radius
import com.iambishistha.omanote.ui.components.LocalClock
import java.time.ZoneId

/** Settings → com.iambishistha.omanote.platform.forDevice("Tap anywhere on a todo to tick it", "Click anywhere on a todo to tick it"): tapping a todo's text completes it too. */
val LocalCompleteTodoOnRowClick = androidx.compose.runtime.compositionLocalOf { false }

/**
 * A todo on the canvas or in a list (CanvasTodoBlock): the checkmark (or, for a todo due on
 * a later day, a "Todo for …" label), the title with its badges, and the row actions. A
 * long press opens the editor, as on the web's mobile layout.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalLayoutApi::class)
@Composable
fun TodoRow(
    todo: Todo,
    canvasDateKey: String,
    todayKey: String,
    onToggle: (Todo) -> Unit,
    onOpenEditor: (Todo) -> Unit,
    onDelete: (Todo) -> Unit,
    onReschedule: ((Todo, RescheduleTarget) -> Unit)? = null,
    zone: ZoneId = LocalClock.current.zone,
    /** A series occurrence that went by unticked (TodoOccurrence's MISSED state). */
    missed: Boolean = false,
    /** In a Done list grouped by this day (its due day): the title isn't struck through, and the
     *  right shows when it was done — the time, with the day above it when that's another day. */
    doneUnder: String? = null,
    modifier: Modifier = Modifier,
) {
    val c = Omanote.colors
    val dueChip = formatDueChip(todo.dueDateKey, todo.dueTime, canvasDateKey, todo.createdDateKey)
    val due = todo.dueDateKey
    val rule = todo.recurrence
    val overdueDays = if (todo.status == "open" && due != null && due < todayKey) daysBetweenKeys(due, todayKey) else 0
    val isFuture = isFutureDateKey(canvasDateKey, due)
    val futureLabel = if (rule != null && due != null) {
        "Starts ${formatShortDate(due)} · ${describeRecurrenceRule(rule)}"
    } else {
        formatFutureTodoCanvasLabel(todo.dueDateKey, todo.dueTime)
    }
    val done = todo.status == "done"
    val doneAt = todo.completedAt?.takeIf { it != 0L } ?: todo.updatedAt
    val inDoneList = done && doneUnder != null
    val completedLabel = if (done && !inDoneList) formatCompletedLabel(doneAt, zone) else ""

    val completeOnRowClick = LocalCompleteTodoOnRowClick.current && !isFuture
    val menu = buildList {
        add(RowMenuEntry("Edit", Phosphor.PencilSimple) { onOpenEditor(todo) })
        if (onReschedule != null) {
            add(RowMenuEntry("Move to today", Phosphor.SunHorizon) { onReschedule(todo, RescheduleTarget.Today) })
            add(RowMenuEntry("Move to next week", Phosphor.CalendarDots) { onReschedule(todo, RescheduleTarget.NextWeek) })
        }
        add(RowMenuEntry("Delete", Phosphor.Trash, destructive = true) { onDelete(todo) })
    }
    // On the practice canvas, a seeded todo is a step's target (swipe it, hold it, tick its circle).
    val tourTarget = com.iambishistha.omanote.ui.tour.LocalTourItemTargets.current[todo.id]
    GestureRow(
        onDelete = { onDelete(todo) },
        menu = menu,
        modifier = modifier.fillMaxWidth().testTag("todo-row").then(if (tourTarget == com.iambishistha.omanote.ui.tour.TourTarget.SWIPE || tourTarget == com.iambishistha.omanote.ui.tour.TourTarget.HOLD) Modifier.tourAnchor(tourTarget) else Modifier),
        // Always tappable, as before; it completes only when the setting is on (read at tap time).
        onClick = { if (completeOnRowClick) onToggle(todo) },
    ) {
    // The title and what goes with it: badges, the completed time, notes, a link preview.
    val firstLine = com.iambishistha.omanote.ui.todo.rememberFirstLine()
    val details: @Composable (Modifier) -> Unit = { m ->
        FlowRow(
            m,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            val titleTags = com.iambishistha.omanote.ui.components.rememberTagLayout()
            Text(
                richTextAnnotated(todo.title),
                Modifier.tagBackgrounds(titleTags),
                color = if (done) c.inkFaint else if (isFuture) c.inkMuted else c.ink,
                fontSize = 16.sp,
                lineHeight = 24.sp,
                textDecoration = if (done && !inDoneList) TextDecoration.LineThrough else null,
                onTextLayout = { firstLine.onTextLayout(it); titleTags.onLayout(it) },
            )
            if (todo.priority == "high") Badge("HIGH", bordered = true)
            if (todo.recurrence != null || todo.recurringSourceId != null) {
                Row(
                    Modifier
                        .align(Alignment.CenterVertically)
                        .clip(RoundedCornerShape(Radius.appBadge))
                        .background(if (missed) c.warningSurface else c.surfaceMuted)
                        .padding(horizontal = 8.dp, vertical = 4.dp)
                        .semantics { contentDescription = todo.recurrence?.let { "Repeats ${describeRecurrenceRule(it)}" } ?: "recurring" },
                ) {
                    Icon(Phosphor.Repeat, contentDescription = null, tint = if (missed) c.warningInk else c.inkFaint, modifier = Modifier.size(12.dp))
                    if (missed) Text("missed", Modifier.padding(start = 4.dp), color = c.warningInk, fontSize = 11.sp, lineHeight = 12.sp)
                }
            }
            if (completedLabel.isNotEmpty()) {
                Row(Modifier.align(Alignment.CenterVertically), horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Phosphor.CheckCircle, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(12.dp))
                    Text(completedLabel, color = c.inkFaint, fontSize = 12.sp)
                }
            }
            // A meeting's description can run to pages: its row is its name and time, the rest is in its editor.
            val notes = todo.notes?.takeIf { it.isNotBlank() && com.iambishistha.omanote.ui.calendar.todoInCalendar(todo.id)?.meeting != true }
            notes?.let { Text(it, Modifier.fillMaxWidth(), color = c.inkMuted, fontSize = 14.sp, lineHeight = 24.sp) }
            // CanvasTodoBlock: a preview of the title's or notes' first link.
            AttachmentLinkPreview(listOf(todo.title, notes), Modifier.padding(top = 4.dp))
        }
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalAlignment = Alignment.Top,
    ) {
        // A todo for a later day is a row like the others: a dashed circle (still tappable, to
        // finish it early) and its day on the right.
        TodoCheckmark(checked = done, onClick = { onToggle(todo) }, modifier = onFirstLine(16.sp, firstLine).then(if (tourTarget == com.iambishistha.omanote.ui.tour.TourTarget.TICK) Modifier.tourAnchor(tourTarget) else Modifier), dashed = isFuture)
        details(Modifier.weight(1f).alignBy(FirstBaseline))
        // The due time faint on the right (spec §2): no chip. An overdue todo shows only how many
        // days late it is: when it was due no longer matters, and the row keeps its room.
        if (inDoneList) {
            val doneDay = toDateKey(doneAt, zone)
            val time = formatClockTime(doneAt, zone)
            Column(
                Modifier.alignBy(FirstBaseline).padding(start = 8.dp).semantics(mergeDescendants = true) {},
                horizontalAlignment = Alignment.End,
            ) {
                if (doneDay != doneUnder) Text(formatLongDateKey(doneDay), color = c.inkFaint, fontSize = 12.sp)
                Text(time, color = c.inkFaint, fontSize = 12.sp)
            }
        } else if (isFuture && due != null) {
            // How far off it is, in blue, the way an overdue shows how late it is.
            val aheadDays = daysBetweenKeys(canvasDateKey, due)
            // With a time, both read as one "when": "in 1d · 8PM".
            val time = formatTimeLabel(todo.dueTime)
            Text(
                if (time.isEmpty()) "in ${aheadDays}d" else "in ${aheadDays}d · $time",
                Modifier.alignBy(FirstBaseline).padding(start = 8.dp).semantics { contentDescription = "Due in $aheadDays ${if (aheadDays == 1) "day" else "days"}, ${futureLabel.removePrefix("Todo for ")}" },
                color = c.infoInk,
                fontSize = 12.sp,
            )
        } else if (overdueDays > 0) {
            Text(
                "${overdueDays}d",
                Modifier.alignBy(FirstBaseline).padding(start = 8.dp).semantics { contentDescription = "$overdueDays ${if (overdueDays == 1) "day" else "days"} overdue" },
                color = c.warningInk,
                fontSize = 12.sp,
            )
        } else if (dueChip.isNotEmpty()) {
            Text(dueChip, Modifier.alignBy(FirstBaseline).padding(start = 8.dp), color = c.inkFaint, fontSize = 12.sp)
        }
    }
    }
}

@Composable
private fun Badge(text: String, bordered: Boolean) {
    val c = Omanote.colors
    var m = Modifier.clip(RoundedCornerShape(Radius.appBadge))
    if (bordered) m = m.border(1.dp, c.line, RoundedCornerShape(Radius.appBadge))
    Text(text, m.padding(horizontal = 8.dp, vertical = 2.dp), color = c.inkMuted, fontSize = 11.sp)
}
