package com.iambishistha.omanote.editor.ui

import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.editor.model.Schema

/** One slash-menu entry, mirroring `SLASH_COMMANDS` in the web's `src/lib/tiptap-slash-menu.ts`. */
data class SlashCommand(val id: String, val label: String, val keywords: List<String>)

object Slash {
    val COMMANDS = listOf(
        SlashCommand("heading1", "Heading 1", listOf("h1", "title", "big")),
        SlashCommand("heading2", "Heading 2", listOf("h2", "subtitle")),
        SlashCommand("heading3", "Heading 3", listOf("h3")),
        SlashCommand("paragraph", "Text", listOf("body", "plain", "p")),
        SlashCommand("pageTodo", "To-do", listOf("todo", "task", "checklist", "check", "checkbox")),
        SlashCommand("bulletList", "Bulleted list", listOf("ul", "unordered", "bullet")),
        SlashCommand("orderedList", "Numbered list", listOf("ol", "ordered", "number")),
        SlashCommand("blockquote", "Quote", listOf("citation", "blockquote")),
        SlashCommand("codeBlock", "Code block", listOf("snippet", "pre", "monospace")),
        SlashCommand("pageImage", "Image", listOf("image", "picture", "photo", "img", "upload")),
        SlashCommand("horizontalRule", "Divider", listOf("hr", "rule", "separator", "line")),
    )

    /** The web's `matchSlashCommands`. */
    fun match(query: String): List<SlashCommand> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return COMMANDS
        return COMMANDS.filter { c -> c.label.lowercase().contains(q) || c.keywords.any { it.startsWith(q) } }
    }

    /** The web's `findActiveSlashQuery`: a "/" that opens the block (or a line), with no space after. */
    fun activeQuery(textBeforeCaret: String): String? =
        Regex("""(?:^|\n)/([^\s/]*)$""").find(textBeforeCaret)?.groupValues?.get(1)
}

@Composable
fun SlashMenu(query: String, onPick: (SlashCommand) -> Unit, modifier: Modifier = Modifier) {
    val items = Slash.match(query)
    if (items.isEmpty()) return
    // Solid, like the app's other menus: nothing behind shows through.
    val base = com.iambishistha.omanote.ui.theme.LocalBaseColors.current
    val shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp)
    Box(
        modifier
            .testTag("slash-menu")
            .shadow(8.dp, shape, ambientColor = base.ink.copy(alpha = 0.12f), spotColor = base.ink.copy(alpha = 0.12f))
            .clip(shape)
            .background(base.surfaceRaised)
            .border(1.dp, base.line, shape),
    ) {
        Column(Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState()).padding(vertical = 4.dp)) {
            items.forEach { item ->
                Text(
                    item.label,
                    color = base.ink,
                    fontSize = 15.sp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("slash-item-${item.id}")
                        .clickable { onPick(item) }
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
        }
    }
}

