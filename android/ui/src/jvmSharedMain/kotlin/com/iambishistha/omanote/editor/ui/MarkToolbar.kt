package com.iambishistha.omanote.editor.ui

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.editor.model.Schema
import com.iambishistha.omanote.ui.theme.Omanote

private val PAGE_MARKS = listOf("bold" to "B", "italic" to "I", "strike" to "S", "underline" to "U", "code" to "</>", "link" to "Link")

/** Note bodies are Markdown, which has no underline (the web drops it on save). */
private val NOTE_MARKS = PAGE_MARKS.filter { it.first != "underline" }

/** Mark buttons shown above the keyboard while a text block is focused. */
@Composable
fun MarkToolbar(schema: Schema, active: Set<String>, onToggle: (type: String, href: String?) -> Unit, modifier: Modifier = Modifier) {
    var askLink by remember { mutableStateOf(false) }
    val c = Omanote.colors
    androidx.compose.foundation.layout.Box(modifier.fillMaxWidth().background(c.surfaceRaised).testTag("mark-toolbar")) {
        Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 8.dp)) {
            (if (schema == Schema.NOTE) NOTE_MARKS else PAGE_MARKS).forEach { (type, label) ->
                androidx.compose.foundation.layout.Box(
                    Modifier
                        .testTag("mark-$type")
                        .heightIn(min = 48.dp)
                        .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
                        .clickable(role = androidx.compose.ui.semantics.Role.Button) { if (type == "link" && "link" !in active) askLink = true else onToggle(type, null) }
                        .padding(horizontal = 12.dp),
                    contentAlignment = androidx.compose.ui.Alignment.Center,
                ) {
                    Text(label, color = if (type in active) c.ink else c.inkMuted, fontWeight = if (type in active) FontWeight.Bold else FontWeight.Normal)
                }
            }
        }
    }
    if (askLink) {
        var url by remember { mutableStateOf("https://") }
        com.iambishistha.omanote.ui.components.ConfirmDialog(
            title = "Add a link",
            message = "",
            actions = listOf(
                com.iambishistha.omanote.ui.components.DialogAction("Cancel", com.iambishistha.omanote.ui.components.ButtonVariant.Soft) { askLink = false },
                com.iambishistha.omanote.ui.components.DialogAction("Add", com.iambishistha.omanote.ui.components.ButtonVariant.Default, tag = "link-confirm") { askLink = false; onToggle("link", url.trim()) },
            ),
            onDismiss = { askLink = false },
        ) {
            com.iambishistha.omanote.ui.components.OField(url, { url = it }, Modifier.testTag("link-url"), placeholder = "Paste a link", description = "Link")
        }
    }
}
