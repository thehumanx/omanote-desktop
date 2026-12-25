package com.iambishistha.omanote.ui.todo

import com.iambishistha.omanote.platform.typing
import com.iambishistha.omanote.ui.composer.EditorPanel
import com.iambishistha.omanote.ui.composer.FolderChoice

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.data.todo.Change
import com.iambishistha.omanote.data.todo.TodoEdit
import com.iambishistha.omanote.domain.ParsedRecurrence
import com.iambishistha.omanote.domain.RecurrenceRule
import com.iambishistha.omanote.domain.Todo
import com.iambishistha.omanote.domain.TodoFolder
import com.iambishistha.omanote.domain.formatDueChip
import com.iambishistha.omanote.domain.formatNaturalLanguageDueInput
import com.iambishistha.omanote.domain.materializeReminderFields
import com.iambishistha.omanote.domain.parseNaturalLanguageDueInput
import com.iambishistha.omanote.domain.parseRecurrencePhrase
import com.iambishistha.omanote.domain.ruleToEditablePhrase
import com.iambishistha.omanote.domain.toDateKey
import com.iambishistha.omanote.ui.components.ButtonVariant
import com.iambishistha.omanote.ui.components.OButton
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.placeholder
import com.iambishistha.omanote.ui.theme.Radius
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * `mergeEditedRule` (TodoEditorModal.tsx): editing an existing series' Repeat text keeps its
 * original start unless the new text names one, and keeps the days deleted from it.
 */
fun mergeEditedRule(previous: RecurrenceRule, parsed: RecurrenceRule, anchorSource: String): RecurrenceRule {
    fun dayPart(dateKey: String) = dateKey.substring(if (parsed.interval % 12 == 0) 5 else 8)
    val keepAnchor = anchorSource == "today" ||
        (anchorSource == "day" && parsed.freq == previous.freq && dayPart(previous.anchorDateKey) == dayPart(parsed.anchorDateKey))
    return parsed.copy(
        anchorDateKey = if (keepAnchor) previous.anchorDateKey else parsed.anchorDateKey,
        exceptions = if (!previous.exceptions.isNullOrEmpty()) previous.exceptions else parsed.exceptions,
    )
}

private val QUICK_WHEN = listOf("Today", "Tomorrow", "Next Monday", "1 hour later", "2 hours later")
private val COMPLETED_AT = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.ENGLISH)

/** `formatCompletedAt`: "3:05PM, Sat, Nov 7". */
private fun formatCompletedAt(value: Long?, zone: ZoneId): String {
    if (value == null || value == 0L) return ""
    val z = Instant.ofEpochMilli(value).atZone(zone)
    val hour = if (z.hour % 12 == 0) 12 else z.hour % 12
    val time = (if (z.minute == 0) "$hour" else "$hour:%02d".format(z.minute)) + if (z.hour < 12) "AM" else "PM"
    return "$time, ${z.format(COMPLETED_AT)}"
}

/**
 * TodoEditorModal's mobile drawer: title, when (natural language), folder, and repeat,
 * with the quick "when" chips along the bottom. A completed todo opens read-only.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TodoEditorSheet(
    todo: Todo,
    folders: List<TodoFolder>,
    selectedDateKey: String,
    now: Long,
    zone: ZoneId,
    onSave: (TodoEdit) -> Unit,
    onToggle: (Todo) -> Unit,
    onClose: () -> Unit,
) {
    val c = Omanote.colors
    val inCalendar = com.iambishistha.omanote.ui.calendar.todoInCalendar(todo.id)
    val folderName = todo.folderName ?: todo.folderId?.let { id -> folders.firstOrNull { it.id == id }?.name }
    fun choiceFor(name: String): FolderChoice = folders.firstOrNull { it.name.equals(name, ignoreCase = true) }
        ?.let { FolderChoice(it.name, it.name, it.icon, it.color, it.pinned == true) } ?: FolderChoice(name, name.ifEmpty { "No folder" })
    if (todo.status == "done") {
        EditorPanel(title = "Completed todo", folder = choiceFor(folderName.orEmpty()), onDismiss = onClose, onSave = null) {
            Row(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 20.dp, bottom = 20.dp), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val firstLine = rememberFirstLine()
                TodoCheckmark(checked = true, onClick = { onToggle(todo) }, modifier = onFirstLine(16.sp, firstLine))
                Column(Modifier.weight(1f).alignBy(androidx.compose.ui.layout.FirstBaseline).padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(todo.title, color = c.inkMuted, fontSize = 16.sp, textDecoration = TextDecoration.LineThrough, onTextLayout = firstLine.onTextLayout)
                    val chip = formatDueChip(todo.dueDateKey, todo.dueTime, selectedDateKey, todo.createdDateKey)
                    if (chip.isNotEmpty()) Text(chip, Modifier.clip(RoundedCornerShape(Radius.appBadge)).background(c.surfaceMuted).padding(horizontal = 8.dp, vertical = 2.dp), color = c.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    val completed = formatCompletedAt(todo.completedAt, zone)
                    if (completed.isNotEmpty()) {
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(Phosphor.CheckCircle, contentDescription = null, tint = c.inkMuted, modifier = Modifier.size(16.dp))
                            Text(completed, color = c.inkMuted, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        }
                    }
                    if (inCalendar?.meeting == true) com.iambishistha.omanote.ui.calendar.MeetingDetailRows(todo, inCalendar.zone, Modifier.padding(top = 8.dp))
                }
            }
        }
        return
    }

    val initialFolder = folderName
        ?: folders.firstOrNull { it.name.lowercase() == "others" }?.name ?: folders.firstOrNull()?.name ?: ""
    var title by remember(todo.id) { mutableStateOf(todo.title) }
    val initialWhen = remember(todo.id) { formatNaturalLanguageDueInput(todo.dueDateKey ?: selectedDateKey, todo.dueTime, now, zone) }
    var whenText by remember(todo.id) { mutableStateOf(initialWhen) }
    var folderText by remember(todo.id) { mutableStateOf(initialFolder) }
    val initialRepeat = remember(todo.id) {
        todo.recurrence?.let { ruleToEditablePhrase(it) } ?: todo.reminderEveryMinutes?.let { "every $it minutes" } ?: ""
    }
    var repeatText by remember(todo.id) { mutableStateOf(initialRepeat) }
    var error by remember { mutableStateOf("") }
    val todayKey = toDateKey(now, zone)
    val parsedRepeat = remember(repeatText) { repeatText.trim().takeIf { it.isNotEmpty() }?.let { parseRecurrencePhrase(it, todayKey, zone) } }
    val requestNotifications = rememberNotificationPermissionRequest()

    fun save() {
        val cleanTitle = title.trim()
        if (cleanTitle.isEmpty()) {
            error = "Give it a title, like Team sync."
            return
        }
        val dueWhen = whenText.trim()
        val parsedDue = if (dueWhen.isNotEmpty()) parseNaturalLanguageDueInput(dueWhen, now, zone)?.let {
            // Untouched, it keeps its day: "tomorrow" is another one when midnight has passed meanwhile.
            if (dueWhen == initialWhen.trim()) it.copy(dateKey = todo.dueDateKey ?: selectedDateKey, time = todo.dueTime) else it
        } else null
        if (dueWhen.isNotEmpty() && parsedDue == null) {
            error = "Couldn't read that date. Try tomorrow 9pm or in 5 days."
            return
        }
        val repeat = repeatText.trim()
        val parsed = if (repeat.isNotEmpty()) parseRecurrencePhrase(repeat, todayKey, zone) else null
        if (repeat.isNotEmpty() && parsed == null) {
            error = "Couldn't read that repeat. Try every day, every Mon and Fri, or every month on the 5th."
            return
        }
        var dueDateKey = parsedDue?.dateKey
        var dueTime = parsedDue?.time
        var recurrence: Change<RecurrenceRule> = Change.Keep
        var every: Change<Int> = Change.Keep
        var until: Change<Long> = Change.Keep
        // Untouched, a series keeps its pattern whole: its text can't say everything ("every other Monday").
        if (todo.recurrence == null || repeat != initialRepeat) when (parsed) {
            is ParsedRecurrence.Series -> {
                recurrence = Change.Set(todo.recurrence?.let { mergeEditedRule(it, parsed.rule, parsed.anchorSource) } ?: parsed.rule)
                every = Change.Clear
                until = Change.Clear
            }
            is ParsedRecurrence.Reminder -> {
                val fields = materializeReminderFields(parsed, now, zone)
                recurrence = Change.Clear
                every = Change.Set(fields.reminderEveryMinutes)
                until = Change.Set(fields.reminderUntil)
                if (parsedDue == null) {
                    dueDateKey = fields.dueDateKey
                    dueTime = fields.dueTime
                }
            }
            null -> if (todo.recurrence != null || todo.reminderEveryMinutes != null) {
                recurrence = Change.Clear
                every = Change.Clear
                until = Change.Clear
            }
        }
        val trimmedFolder = folderText.trim()
        val exact = folders.firstOrNull { it.name.lowercase() == trimmedFolder.lowercase() }
        requestNotifications(dueTime != null)
        onSave(TodoEdit(cleanTitle, dueDateKey, dueTime, exact?.id, trimmedFolder.ifEmpty { exact?.name ?: "Others" }, recurrence, every, until))
    }

    val titleFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) { runCatching { titleFocus.requestFocus() } }
    // The composer's frame: the folder is the tab (tap it for the folder stack), Save the ✓. The
    // fields stay the editor's own: the date and repeat are read from When and Repeat, not the title.
    EditorPanel(
        title = "Edit todo",
        folder = choiceFor(folderText),
        onDismiss = onClose,
        onSave = ::save,
        canSave = title.isNotBlank(),
        folders = folders.map { FolderChoice(it.name, it.name, it.icon, it.color, it.pinned == true) },
        onPickFolder = { folderText = it },
        edits = listOf(title, whenText, folderText, repeatText),
    ) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(start = 12.dp, end = 20.dp, bottom = 20.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.Top) {
                val firstLine = rememberFirstLine()
                TodoCheckmark(checked = false, onClick = { onToggle(todo) }, modifier = onFirstLine(16.sp, firstLine))
                Field(title, { title = it; error = "" }, "Todo title", "Todo title", 16.sp, c.ink, Modifier.weight(1f).alignBy(androidx.compose.ui.layout.FirstBaseline).padding(top = 4.dp).focusRequester(titleFocus), singleLine = false, onTextLayout = firstLine.onTextLayout)
            }
            Column(Modifier.padding(start = 8.dp, top = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Field(whenText, { whenText = it; error = "" }, "Todo due date", "Tomorrow 9:30pm, 1 hour later, 5 days later", 15.sp, c.inkFaint, Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Phosphor.Repeat, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(16.dp))
                    Field(repeatText, { repeatText = it; error = "" }, "Repeat", "Repeat, like every day or every Mon and Fri", 15.sp, c.inkFaint, Modifier.weight(1f))
                }
                if (error.isNotEmpty()) Text(error, color = c.dangerInk, fontSize = 12.sp)
                parsedRepeat?.description?.let { description ->
                    Row(
                        Modifier.clip(RoundedCornerShape(Radius.appBadge)).background(c.surfaceMuted).padding(horizontal = 8.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Phosphor.Repeat, contentDescription = null, tint = c.inkMuted, modifier = Modifier.size(12.dp))
                        Text(description, color = c.inkMuted, fontSize = 12.sp)
                    }
                }
                FlowRow(
                    Modifier.fillMaxWidth().padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for (label in QUICK_WHEN) {
                        val value = label.lowercase()
                        OButton(label, { whenText = value; error = "" }, variant = if (whenText.trim().lowercase() == value) ButtonVariant.Default else ButtonVariant.Soft)
                    }
                }
                if (inCalendar?.meeting == true) com.iambishistha.omanote.ui.calendar.MeetingDetailRows(todo, inCalendar.zone, Modifier.padding(top = 4.dp))
            }
        }
        inCalendar?.line?.let { com.iambishistha.omanote.ui.calendar.InCalendarLine(it) }
    }
}

/** An underlined single field, as the editor's inputs are on the web. */
@Composable
private fun Field(
    value: String,
    onChange: (String) -> Unit,
    label: String,
    placeholder: String,
    size: TextUnit,
    color: androidx.compose.ui.graphics.Color,
    modifier: Modifier,
    singleLine: Boolean = true,
    onTextLayout: (androidx.compose.ui.text.TextLayoutResult) -> Unit = {},
) {
    val c = Omanote.colors
    var focused by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    // The web's editors: a hairline under the field, stronger while typing.
    val underline = if (focused) c.lineFocus else c.line
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = singleLine,
        onTextLayout = onTextLayout,
        textStyle = TextStyle(color = color, fontSize = size, lineHeight = 24.sp, fontFamily = androidx.compose.material3.MaterialTheme.typography.bodyLarge.fontFamily),
        cursorBrush = SolidColor(c.ink),
        modifier = Modifier.typing().then(modifier)
            .semantics { contentDescription = label }
            .onFocusChanged { focused = it.isFocused }
            .drawBehind { drawLine(underline, Offset(0f, this.size.height), Offset(this.size.width, this.size.height), 1.dp.toPx()) }
            .padding(vertical = 8.dp),
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) Text(placeholder, color = c.placeholder, fontSize = size)
                inner()
            }
        },
    )
}
