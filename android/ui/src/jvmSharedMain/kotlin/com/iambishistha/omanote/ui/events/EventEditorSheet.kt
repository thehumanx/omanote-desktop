package com.iambishistha.omanote.ui.events

import com.iambishistha.omanote.platform.typing
import com.iambishistha.omanote.ui.components.suggestionKeys
import com.iambishistha.omanote.ui.components.tagBackgrounds
import com.iambishistha.omanote.ui.composer.EditorPanel
import com.iambishistha.omanote.ui.composer.FolderChoice
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.domain.EventEntry
import com.iambishistha.omanote.ui.components.ButtonVariant
import com.iambishistha.omanote.ui.components.LocalClock
import com.iambishistha.omanote.ui.components.OButton
import com.iambishistha.omanote.ui.components.RichTextPreview
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.placeholder
import java.time.Instant
import java.time.format.DateTimeFormatter

/** A labelled field of the event sheets. [suggest] adds the `#`/`:` pickers and hashtag colours (label and notes). */
@Composable
internal fun SheetField(value: String, onChange: (String) -> Unit, placeholder: String, label: String, singleLine: Boolean = true, big: Boolean = false, suggest: Boolean = false) {
    val c = Omanote.colors
    var field by remember { mutableStateOf(androidx.compose.ui.text.input.TextFieldValue(value, androidx.compose.ui.text.TextRange(value.length))) }
    if (field.text != value) field = androidx.compose.ui.text.input.TextFieldValue(value, androidx.compose.ui.text.TextRange(value.length))
    var focused by remember { mutableStateOf(false) }
    val keys = com.iambishistha.omanote.ui.components.rememberSuggestionKeys()
    val tags = com.iambishistha.omanote.ui.components.rememberTagLayout()
    Box {
        BasicTextField(
            value = field,
            onValueChange = { next ->
                val text = if (singleLine) next.text.replace("\n", "") else next.text
                field = if (text == next.text) next else androidx.compose.ui.text.input.TextFieldValue(text, androidx.compose.ui.text.TextRange(text.length))
                if (text != value) onChange(text)
            },
            singleLine = singleLine,
            textStyle = TextStyle(color = c.ink, fontSize = if (big) 17.sp else 15.sp, lineHeight = 24.sp, fontFamily = androidx.compose.material3.MaterialTheme.typography.bodyLarge.fontFamily),
            cursorBrush = SolidColor(c.ink),
            visualTransformation = if (suggest) com.iambishistha.omanote.ui.components.rememberHashtagHighlight() else androidx.compose.ui.text.input.VisualTransformation.None,
            onTextLayout = tags.onLayout,
            modifier = Modifier.typing().suggestionKeys(keys).tagBackgrounds(tags).fillMaxWidth().onFocusChanged { focused = it.isFocused }.semantics { contentDescription = label },
            decorationBox = { inner ->
                Box {
                    if (value.isEmpty()) Text(placeholder, color = c.placeholder, fontSize = if (big) 17.sp else 15.sp, lineHeight = 24.sp)
                    inner()
                }
            },
        )
        if (suggest && focused) com.iambishistha.omanote.ui.components.TextSuggestions(field, keys) { picked ->
            field = picked
            onChange(picked.text)
        }
    }
}

/**
 * EventEditorModal: the label ("What happened?"), the time, notes ("Add notes") and Delete. An
 * event a completed todo made is shown read-only, with no Save or Delete.
 */
@Composable
fun EventEditorSheet(event: EventEntry, onSave: (label: String, time: String, notes: String?) -> Unit, onDelete: () -> Unit, onClose: () -> Unit) {
    val c = Omanote.colors
    val zone = LocalClock.current.zone
    val readOnly = event.sourceType == "todo_completed"
    var label by remember { mutableStateOf(event.label) }
    var time by remember { mutableStateOf(DateTimeFormatter.ofPattern("HH:mm").format(Instant.ofEpochMilli(event.loggedAt).atZone(zone))) }
    var notes by remember { mutableStateOf(event.notes.orEmpty()) }
    EditorPanel(
        title = "Edit event",
        folder = FolderChoice("", "Events"),
        onDismiss = onClose,
        onSave = if (readOnly) null else ({ onSave(label, time, notes) }),
        // A time the editor can't read keeps Save off and says so, rather than saving the old one.
        canSave = label.isNotBlank() && com.iambishistha.omanote.domain.parseEventTime(time) != null,
        onDelete = if (readOnly) null else onDelete,
        edits = listOf(label, time, notes),
    ) {
        Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            if (readOnly) {
                RichTextPreview(event.label)
                Text(formatEventTime(event.loggedAt, zone), color = c.inkFaint, fontSize = 13.sp)
            } else {
                SheetField(label, { label = it }, "What happened?", "Event label", big = true, suggest = true)
                SheetField(time, { time = it }, "9:30 or 9pm", "Event time")
                if (time.isNotBlank() && com.iambishistha.omanote.domain.parseEventTime(time) == null) {
                    Text("Write a time like 9:30 or 9pm.", color = c.dangerInk, fontSize = 12.sp)
                }
                SheetField(notes, { notes = it }, "Add notes", "Event notes", singleLine = false, suggest = true)
            }
        }
    }
}
