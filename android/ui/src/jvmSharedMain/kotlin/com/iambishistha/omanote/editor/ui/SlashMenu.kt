package com.iambishistha.omanote.editor.ui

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
