package com.iambishistha.omanote.ui.events

import androidx.compose.foundation.lazy.itemsIndexed

import androidx.compose.ui.geometry.Offset

import androidx.compose.ui.draw.drawBehind

import com.iambishistha.omanote.ui.components.pillEdgeFade
import com.iambishistha.omanote.ui.components.scrollEdgeFade
import com.iambishistha.omanote.ui.shell.aboveBottomNav
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import com.iambishistha.omanote.domain.EventEntry
import com.iambishistha.omanote.domain.Todo
import com.iambishistha.omanote.ui.components.LocalClock
import com.iambishistha.omanote.ui.components.OButton
import com.iambishistha.omanote.ui.components.RichTextPreview
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.shell.ToastQueue
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.components.GestureRow
import com.iambishistha.omanote.ui.components.RowMenuEntry
import com.iambishistha.omanote.ui.todo.TodoCheckmark

/** The Events tab at 375px (EventScreen.tsx): the agenda or the timeline, search, and "+" for a new event. */
@Composable
fun EventsScreen(
    model: EventsModel,
    toasts: ToastQueue,
    onAddEvent: () -> Unit,
    /** Opens a todo in its editor, from the week. */
    onOpenTodo: (Todo) -> Unit = {},
    /** Writes a todo for a day and a time ("14:00"), or for the whole day. */
    onPlanTodo: (day: String, time: String?) -> Unit = { _, _ -> },
) {
    val c = Omanote.colors
    val state by model.state.collectAsState()
    val view by model.view.collectAsState()
    val search by model.search.collectAsState()
    var editing by remember { mutableStateOf<EventEntry?>(null) }
    val onDelete = { e: EventEntry -> model.delete(e) { title, undo -> toasts.showDeleted("event", title, undo) }; Unit }

    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    // With room for seven days beside each other (a computer), the calendar is the week.
    val weekFits = com.iambishistha.omanote.ui.shell.LocalWeekFits.current
    // The view switch sits on the heading row beside "Events" (in its own row when shown alone).
    val viewSwitch: @Composable () -> Unit = {
        com.iambishistha.omanote.ui.components.ChromeSegmented(
            items = listOf(
                com.iambishistha.omanote.ui.components.ChromeSegment(EventView.AGENDA.name, label = if (weekFits) "Week" else null, icon = if (weekFits) null else Phosphor.CalendarDots, description = if (weekFits) "Week view" else "Calendar view"),
                com.iambishistha.omanote.ui.components.ChromeSegment(EventView.TIMELINE.name, label = if (weekFits) "Timeline" else null, icon = if (weekFits) null else Phosphor.List, description = "Timeline view"),
            ),
            activeKey = view.name,
            onChange = { model.view.value = EventView.valueOf(it) },
            label = "Event view",
        )
    }
    val switchInHeading = com.iambishistha.omanote.ui.shell.HeadingActions(viewSwitch)
    if (weekFits && view == EventView.AGENDA) {
        val scroll = rememberWeekScroll()
        val scope = androidx.compose.runtime.rememberCoroutineScope()
        val clock = LocalClock.current
        val hour = with(androidx.compose.ui.platform.LocalDensity.current) { 48.dp.toPx() }
        // A frame after opening, while it's read from the database, the space stays empty.
        model.week.collectAsState().value?.let { week ->
            com.iambishistha.omanote.ui.shell.AfterHeading {
                WeekStepper(week, onStep = { model.weekOffset.value += it }, onToday = {
                    model.weekOffset.value = 0
                    val now = java.time.Instant.ofEpochMilli(clock.now()).atZone(clock.zone).let { it.hour * 60 + it.minute }
                    scope.launch { scroll.animateScrollTo(nowScroll(now, hour)) }
                })
            }
            WeekView(week, scroll, onToggle = model::toggleTodo, onOpen = { item -> item.todo?.let(onOpenTodo) ?: item.event?.let { editing = it } }, onPlan = onPlanTodo, Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp))
        }
        EventEditor(editing, model, onDelete) { editing = null }
        return
    }

    androidx.compose.foundation.layout.Column(Modifier.fillMaxSize()) {
    Box(Modifier.weight(1f).fillMaxWidth()) {
        // The timeline's days sit flush (no gap): each draws its piece of the rule joining them.
        LazyColumn(Modifier.fillMaxSize().pillEdgeFade(listState), state = listState, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 132.dp), verticalArrangement = Arrangement.spacedBy(if (view == EventView.AGENDA) 16.dp else 0.dp)) {
            if (!switchInHeading) item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.weight(1f))
                    viewSwitch()
                }
            }
            if (view == EventView.AGENDA) {
                items(state.agenda, key = { "a-" + it.dateKey }) { day -> AgendaDayView(day, state.todayKey, onToggle = model::toggleTodo, onEdit = { editing = it }) }
            } else {
                val last = state.timeline.lastIndex
                itemsIndexed(state.timeline, key = { _, it -> "t-" + it.first }) { i, (day, events) -> TimelineDay(day, state.todayKey, events, first = i == 0, last = i == last, onEdit = { editing = it }, onDelete = onDelete, onLogEvent = onAddEvent) }
            }
        }
    }
    }
    EventEditor(editing, model, onDelete) { editing = null }
}

@Composable
private fun EventEditor(editing: EventEntry?, model: EventsModel, onDelete: (EventEntry) -> Unit, onClose: () -> Unit) {
    val e = editing ?: return
    EventEditorSheet(e, onSave = { label, time, notes -> model.save(e, label, time, notes); onClose() }, onDelete = { onDelete(e); onClose() }, onClose = onClose)
}

/** AgendaView's day: its label, the all-day todos, then the timed events and todos. */
@Composable
private fun AgendaDayView(day: AgendaDay, todayKey: String, onToggle: (Todo) -> Unit, onEdit: (EventEntry) -> Unit) {
    val c = Omanote.colors
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(formatDateLabel(day.dateKey, todayKey), color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.Bold)
        if (day.allDayTodos.isEmpty() && day.timed.isEmpty()) Text("Nothing scheduled", Modifier.padding(horizontal = 8.dp, vertical = 6.dp), color = c.inkFaint, fontSize = 14.sp)
        for (todo in day.allDayTodos) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("All day", Modifier.width(56.dp), color = c.inkFaint, fontSize = 11.sp)
                TodoBox(todo, onToggle)
                Text(todo.title, color = if (todo.status == "done") c.inkFaint else c.ink, fontSize = 14.sp)
            }
        }
        for (entry in day.timed) {
            Row(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).then(if (entry.event != null) Modifier.clickable { onEdit(entry.event) } else Modifier).padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Text(entry.timeLabel, Modifier.width(56.dp), color = c.inkFaint, fontSize = 11.sp)
                entry.todo?.let { TodoBox(it, onToggle) }
                Text(entry.title, color = c.ink, fontSize = 14.sp)
            }
        }
    }
}

@Composable
private fun TodoBox(todo: Todo, onToggle: (Todo) -> Unit) {
    Box(Modifier.semantics(mergeDescendants = true) { contentDescription = if (todo.status == "done") "Reopen ${todo.title}" else "Complete ${todo.title}" }) {
        TodoCheckmark(checked = todo.status == "done", onClick = { onToggle(todo) }, modifier = Modifier.size(28.dp))
    }
}

/**
 * TimelineView's day, as on the web: a ringed dot on a rule running down the page, the day's label
 * in the title font with its count, then its events (newest first) on their own inner rule, each
 * with a round icon (a clock, or a double check for a completed todo, which is read-only).
 */
@Composable
private fun TimelineDay(day: String, todayKey: String, events: List<EventEntry>, first: Boolean, last: Boolean, onEdit: (EventEntry) -> Unit, onDelete: (EventEntry) -> Unit, onLogEvent: () -> Unit) {
    val c = Omanote.colors
    val zone = LocalClock.current.zone
    val rule = c.line
    Column(
        Modifier.fillMaxWidth().drawBehind {
            // The outer rule at x = 11dp, broken around the day's dot (17dp down, 10dp across).
            val x = 11.dp.toPx() + 0.5f
            if (!first) drawLine(rule, Offset(x, 0f), Offset(x, 12.dp.toPx()), 1.dp.toPx())
            if (!last) drawLine(rule, Offset(x, 22.dp.toPx()), Offset(x, size.height), 1.dp.toPx())
        },
    ) {
        Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(Modifier.size(width = 22.dp, height = 14.dp), contentAlignment = Alignment.Center) {
                Box(Modifier.size(10.dp).border(2.dp, c.inkFaint, CircleShape))
            }
            Text(formatDateLabel(day, todayKey), color = c.ink, fontFamily = com.iambishistha.omanote.ui.theme.LocalTitleFont.current, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(
                events.size.toString(),
                Modifier.testTag("day-count-$day").clip(RoundedCornerShape(com.iambishistha.omanote.ui.theme.Radius.appBadge)).background(c.surfaceMuted).padding(horizontal = 8.dp, vertical = 2.dp),
                color = c.inkMuted, fontSize = 11.sp, fontWeight = FontWeight.Medium,
            )
        }
        if (day == todayKey && events.isEmpty()) {
            // TimelineView's today empty state.
            Column(
                Modifier.padding(start = 40.dp, bottom = 12.dp).fillMaxWidth().clip(RoundedCornerShape(com.iambishistha.omanote.ui.theme.SurfaceRadius)).background(c.surfaceMuted).padding(horizontal = 20.dp, vertical = 24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(c.surface), contentAlignment = Alignment.Center) {
                    Icon(Phosphor.CalendarDots, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(16.dp))
                }
                Text("No events today.", color = c.inkFaint, fontSize = 14.sp)
                OButton("Add an event", onLogEvent, icon = Phosphor.Plus)
            }
        }
        if (events.isNotEmpty()) {
            Column(Modifier.padding(start = 24.dp, bottom = 12.dp)) {
                events.forEachIndexed { index, e ->
                    val readOnly = e.sourceType == "todo_completed"
                    Row(
                        Modifier.fillMaxWidth().drawBehind {
                            // The inner rule at x = 10dp, broken around the event's icon.
                            val x = 10.dp.toPx() + 0.5f
                            if (index > 0) drawLine(rule, Offset(x, 0f), Offset(x, 6.dp.toPx()), 1.dp.toPx())
                            if (index < events.lastIndex) drawLine(rule, Offset(x, 26.dp.toPx()), Offset(x, size.height), 1.dp.toPx())
                        },
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(Modifier.padding(vertical = 6.dp).width(21.dp), contentAlignment = Alignment.Center) {
                            Box(Modifier.size(20.dp).clip(CircleShape).background(c.surfaceMuted), contentAlignment = Alignment.Center) {
                                Icon(if (readOnly) Phosphor.Checks else Phosphor.ClockAfternoon, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(12.dp))
                            }
                        }
                        GestureRow(
                            onDelete = if (readOnly) null else ({ onDelete(e) }),
                            menu = if (readOnly) emptyList() else listOf(
                                RowMenuEntry("Edit", Phosphor.PencilSimple) { onEdit(e) },
                                RowMenuEntry("Delete", Phosphor.Trash, destructive = true) { onDelete(e) },
                            ),
                            modifier = Modifier.weight(1f),
                            onClick = { onEdit(e) },
                        ) {
                            Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                // The time takes the event line's 20sp line box, centred, so the two read as one line.
                                Text(
                                    formatEventTime(e.loggedAt, zone),
                                    Modifier.width(68.dp),
                                    style = TextStyle(color = c.inkFaint, fontSize = 12.sp, lineHeight = 20.sp, lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center, androidx.compose.ui.text.style.LineHeightStyle.Trim.None)),
                                )
                                Column(Modifier.weight(1f)) {
                                    RichTextPreview(e.label, style = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, color = c.inkMuted))
                                    e.notes?.takeIf { it.isNotBlank() }?.let { RichTextPreview(it, style = TextStyle(fontSize = 12.sp, lineHeight = 18.sp, color = c.inkFaint)) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
