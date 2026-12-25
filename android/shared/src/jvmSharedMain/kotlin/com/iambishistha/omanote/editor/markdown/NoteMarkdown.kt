package com.iambishistha.omanote.editor.markdown

import com.iambishistha.omanote.editor.model.Block
import com.iambishistha.omanote.editor.model.RichText
import com.iambishistha.omanote.editor.model.Span
import com.iambishistha.omanote.editor.model.normalizeSpans
import com.iambishistha.omanote.editor.pm.PmBlocks
import com.iambishistha.omanote.editor.pm.PmMark
import com.iambishistha.omanote.editor.pm.PmNode
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull

/**
 * Note bodies: Markdown <-> blocks.
 *
 * The serializer reproduces what the web note editor writes (tiptap-markdown 0.9 on
 * prosemirror-markdown 1.13, `breaks: true`, tight lists, `-` bullets, with `\\\n` already
 * turned into `\n` by `readNoteMarkdown`). The parser reads it the way the web's markdown-it does,
 * limited to what a note can hold: paragraphs with hard breaks, bullet and numbered lists, and
 * bold / italic / strike / code / link marks. Underline has no Markdown form and is dropped, as
 * on the web.
 *
 * Three things the web's serializer loses are kept here: spaces a line starts with (stored as
 * no-break spaces, which read back as spaces), a typed "&lt;", and a line that only looks like a list.
 */
object NoteMarkdown {
    // ================================================================ parse

    private val LIST_LINE = Regex("""^( *)([-+*]|(\d{1,9})([.)]))(?:[ \t]+(.*))?$""")

    private sealed interface Raw {
        data class Para(val text: StringBuilder) : Raw
        data class Item(
            val ordered: Boolean,
            val depth: Int,
            val text: StringBuilder,
            val startsList: Boolean,
            val continuation: Boolean,
            val start: Int?,
        ) : Raw
    }

    private data class Frame(val markerCol: Int, val contentCol: Int, val ordered: Boolean)

    fun toBlocks(md: String): List<Block> {
        val raws = mutableListOf<Raw>()
        val stack = mutableListOf<Frame>()
        val lastMarkerAtDepth = mutableMapOf<Int, Char>()
        var inList = false
        var blanks = 0

        for (line in md.split('\n')) {
            if (line.isBlank()) {
                blanks++
                continue
            }
            val match = LIST_LINE.matchEntire(line)
            val last = raws.lastOrNull()
            val number = match?.groups?.get(3)?.value
            val content = match?.groups?.get(5)?.value.orEmpty()
            // CommonMark: an item can only interrupt a paragraph if it isn't empty and, when
            // numbered, starts at 1.
            val interruptsParagraph = last is Raw.Para && blanks == 0
            val isItem = match != null &&
                !(interruptsParagraph && (content.isBlank() || (number != null && number.toInt() != 1)))

            if (isItem) {
                val m = match!!
                val indent = m.groups[1]!!.value.length
                val marker = m.groups[2]!!.value
                val ordered = number != null
                val contentCol = indent + marker.length + 1
                if (!inList) stack.clear()
                while (stack.isNotEmpty() && indent < stack.last().contentCol && indent < stack.last().markerCol) {
                    stack.removeAt(stack.lastIndex)
                }
                val depth: Int
                if (stack.isNotEmpty() && indent >= stack.last().contentCol) {
                    depth = stack.size
                    stack += Frame(indent, contentCol, ordered)
                } else if (stack.isNotEmpty()) {
                    depth = stack.size - 1
                    stack[stack.lastIndex] = Frame(indent, contentCol, ordered)
                } else {
                    depth = 0
                    stack += Frame(indent, contentCol, ordered)
                }
                val markerChar = if (ordered) m.groups[4]!!.value[0] else marker[0]
                val startsList = !inList || blanks >= 2 || lastMarkerAtDepth[depth] != markerChar
                lastMarkerAtDepth[depth] = markerChar
                lastMarkerAtDepth.keys.removeAll { it > depth }
                raws += Raw.Item(
                    ordered = ordered,
                    depth = depth,
                    text = StringBuilder(content.trimStart(' ', '\t')),
                    startsList = startsList,
                    continuation = false,
                    start = if (ordered && startsList) number!!.toInt() else null,
                )
                inList = true
            } else if (last != null && blanks == 0) {
                // A line right after text continues it: with `breaks: true` that's a hard break.
                val text = when (last) {
                    is Raw.Para -> last.text
                    is Raw.Item -> last.text
                }
                text.append('\n').append(line.trimStart(' ', '\t'))
            } else if (inList && stack.isNotEmpty() && line.indentWidth() >= stack.first().contentCol) {
                // An indented paragraph after a blank line: another paragraph in the deepest open item.
                val depth = stack.indexOfLast { line.indentWidth() >= it.contentCol }
                raws += Raw.Item(
                    ordered = stack[depth].ordered,
                    depth = depth,
                    text = StringBuilder(line.trimStart(' ', '\t')),
                    startsList = false,
                    continuation = true,
                    start = null,
                )
                stack.subList(depth + 1, stack.size).clear()
            } else {
                raws += Raw.Para(StringBuilder(line.trimStart(' ', '\t')))
                inList = false
                stack.clear()
                lastMarkerAtDepth.clear()
            }
            blanks = 0
        }

        return raws.map { raw ->
            when (raw) {
                is Raw.Para -> Block.Paragraph(text = parseLines(raw.text.toString()))
                is Raw.Item -> Block.ListItem(
                    ordered = raw.ordered,
                    depth = raw.depth,
                    text = parseLines(raw.text.toString()),
                    startsList = raw.startsList,
                    continuation = raw.continuation,
                    listAttrs = raw.start?.let { JsonObject(mapOf("start" to JsonPrimitive(it))) },
                )
            }
        }
    }

    private fun parseLines(text: String): RichText = parseInline(
        if (NBSP !in text) text else text.split('\n').joinToString("\n") { line -> line.takeWhile { it == NBSP }.let { lead -> " ".repeat(lead.length) + line.substring(lead.length) } },
    )

    /** [renderInline]'s text, each line written so that it reads back as the same line. */
    private fun renderLines(rich: RichText): String = renderInline(rich).split('\n').joinToString("\n") { line ->
        val lead = line.takeWhile { it == ' ' || it == '\t' }
        val marker = LIST_LINE.matchEntire(line)?.groups?.get(2)?.value
        when {
            lead.isNotEmpty() -> lead.replace("\t", "    ").replace(' ', NBSP) + line.substring(lead.length)
            marker != null -> marker.dropLast(1) + "\\" + marker.last() + line.substring(marker.length)
            else -> line
        }
    }

    private const val NBSP = '\u00A0'

    private fun String.indentWidth(): Int = takeWhile { it == ' ' }.length

    // ---------------------------------------------------------------- inline parse

    private val BOLD = PmMark("bold")
    private val ITALIC = PmMark("italic")
    private val STRIKE = PmMark("strike")
    private val CODE = PmMark("code")
    private fun link(href: String) = PmMark("link", JsonObject(mapOf("href" to JsonPrimitive(href))))

    private sealed interface Tok {
        class Lit(val text: String) : Tok
        class Chunk(val rich: RichText) : Tok
        class Delim(val ch: Char, val count: Int, val canOpen: Boolean, val canClose: Boolean) : Tok {
            var left = 0 // consumed as a closer, from the run's left side
            var right = 0 // consumed as an opener, from the run's right side
            val remaining get() = count - left - right
            var startOffset = 0
            var endOffset = 0
        }
    }

    private val ENTITY = Regex("""&(#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6}|[a-zA-Z][a-zA-Z0-9]{1,31});""")
    private val AUTOLINK = Regex("""<([a-zA-Z][a-zA-Z0-9+.\-]{1,31}:[^<>\s]*)>""")
    private val NAMED_ENTITIES = mapOf("lt" to "<", "gt" to ">", "amp" to "&", "quot" to "\"", "apos" to "'", "nbsp" to " ")

    private fun isAsciiPunct(c: Char) = c.code in 33..47 || c.code in 58..64 || c.code in 91..96 || c.code in 123..126

    private fun isPunct(c: Char): Boolean = isAsciiPunct(c) || when (Character.getType(c).toByte()) {
        Character.CONNECTOR_PUNCTUATION, Character.DASH_PUNCTUATION, Character.START_PUNCTUATION,
        Character.END_PUNCTUATION, Character.INITIAL_QUOTE_PUNCTUATION, Character.FINAL_QUOTE_PUNCTUATION,
        Character.OTHER_PUNCTUATION,
        -> true
        else -> false
    }

    fun parseInline(s: String): RichText {
        val toks = mutableListOf<Tok>()
        val lit = StringBuilder()
        fun flush() {
            if (lit.isNotEmpty()) toks += Tok.Lit(lit.toString()).also { lit.clear() }
        }
        var i = 0
        while (i < s.length) {
            val c = s[i]
            when {
                c == '\\' && i + 1 < s.length && isAsciiPunct(s[i + 1]) -> {
                    lit.append(s[i + 1]); i += 2
                }
                c == '`' -> {
                    val run = s.runLength(i, '`')
                    val close = findBacktickRun(s, i + run, run)
                    if (close < 0) {
                        lit.append("`".repeat(run)); i += run
                    } else {
                        var code = s.substring(i + run, close)
                        if (code.length >= 2 && code.first() == ' ' && code.last() == ' ' && code.isNotBlank()) {
                            code = code.substring(1, code.length - 1)
                        }
                        flush()
                        toks += Tok.Chunk(RichText(code, if (code.isEmpty()) emptyList() else listOf(Span(0, code.length, CODE))))
                        i = close + run
                    }
                }
                c == '&' -> {
                    val m = ENTITY.matchAt(s, i)
                    val decoded = m?.let { decodeEntity(it.groupValues[1]) }
                    if (m != null && decoded != null) {
                        lit.append(decoded); i += m.value.length
                    } else {
                        lit.append(c); i++
                    }
                }
                c == '<' -> {
                    val m = AUTOLINK.matchAt(s, i)
                    if (m != null) {
                        flush()
                        val url = m.groupValues[1]
                        toks += Tok.Chunk(RichText(url, listOf(Span(0, url.length, link(url)))))
                        i += m.value.length
                    } else {
                        lit.append(c); i++
                    }
                }
                c == '[' -> {
                    val parsed = parseLink(s, i)
                    if (parsed != null) {
                        flush()
                        val (rich, end) = parsed
                        toks += Tok.Chunk(rich)
                        i = end
                    } else {
                        lit.append(c); i++
                    }
                }
                c == '*' || c == '_' || c == '~' -> {
                    val run = s.runLength(i, c)
                    if (c == '~' && run != 2) {
                        lit.append("~".repeat(run)); i += run
                    } else {
                        flush()
                        val before = if (i == 0) ' ' else s[i - 1]
                        val after = if (i + run >= s.length) ' ' else s[i + run]
                        val leftFlanking = !after.isWhitespace() &&
                            (!isPunct(after) || before.isWhitespace() || isPunct(before))
                        val rightFlanking = !before.isWhitespace() &&
                            (!isPunct(before) || after.isWhitespace() || isPunct(after))
                        val canOpen = if (c == '_') leftFlanking && (!rightFlanking || isPunct(before)) else leftFlanking
                        val canClose = if (c == '_') rightFlanking && (!leftFlanking || isPunct(after)) else rightFlanking
                        toks += Tok.Delim(c, run, canOpen, canClose)
                        i += run
                    }
                }
                else -> {
                    lit.append(c); i++
                }
            }
        }
        flush()
        return resolveEmphasis(toks)
    }

    private fun resolveEmphasis(toks: List<Tok>): RichText {
        data class Match(val opener: Tok.Delim, val closer: Tok.Delim, val mark: PmMark)

        val matches = mutableListOf<Match>()
        val dead = mutableSetOf<Tok.Delim>()
        for ((ci, closer) in toks.withIndex()) {
            if (closer !is Tok.Delim || !closer.canClose) continue
            while (closer.remaining > 0 && closer !in dead) {
                var oi = ci - 1
                var opener: Tok.Delim? = null
                while (oi >= 0) {
                    val t = toks[oi]
                    if (t is Tok.Delim && t !in dead && t.ch == closer.ch && t.canOpen && t.remaining > 0) {
                        val ruleOfThree = t.ch != '~' && (t.canClose || closer.canOpen) &&
                            (t.count + closer.count) % 3 == 0 && !(t.count % 3 == 0 && closer.count % 3 == 0)
                        if (!ruleOfThree) {
                            opener = t
                            break
                        }
                    }
                    oi--
                }
                if (opener == null) break
                val use = if (closer.ch == '~') 2 else if (opener.remaining >= 2 && closer.remaining >= 2) 2 else 1
                if (closer.ch == '~' && (opener.remaining < 2 || closer.remaining < 2)) break
                opener.right += use
                closer.left += use
                matches += Match(opener, closer, if (closer.ch == '~') STRIKE else if (use == 2) BOLD else ITALIC)
                for (k in oi + 1 until ci) (toks[k] as? Tok.Delim)?.let { dead += it }
            }
        }

        val text = StringBuilder()
        val spans = mutableListOf<Span>()
        for (t in toks) {
            when (t) {
                is Tok.Lit -> text.append(t.text)
                is Tok.Chunk -> {
                    val base = text.length
                    text.append(t.rich.text)
                    t.rich.spans.forEach { spans += it.copy(start = it.start + base, end = it.end + base) }
                }
                is Tok.Delim -> {
                    t.startOffset = text.length
                    text.append(t.ch.toString().repeat(t.count - t.left - t.right))
                    t.endOffset = text.length
                }
            }
        }
        for (m in matches) {
            if (m.closer.startOffset > m.opener.endOffset) spans += Span(m.opener.endOffset, m.closer.startOffset, m.mark)
        }
        return RichText(text.toString(), normalizeSpans(spans))
    }

    private fun String.runLength(from: Int, c: Char): Int {
        var j = from
        while (j < length && this[j] == c) j++
        return j - from
    }

    private fun findBacktickRun(s: String, from: Int, len: Int): Int {
        var j = from
        while (j < s.length) {
            if (s[j] == '`') {
                val run = s.runLength(j, '`')
                if (run == len) return j
                j += run
            } else {
                j++
            }
        }
        return -1
    }

    private fun decodeEntity(body: String): String? = when {
        body.startsWith("#x") || body.startsWith("#X") -> body.substring(2).toIntOrNull(16)?.takeIf { Character.isValidCodePoint(it) && it != 0 }?.let { String(Character.toChars(it)) }
        body.startsWith("#") -> body.substring(1).toIntOrNull()?.takeIf { Character.isValidCodePoint(it) && it != 0 }?.let { String(Character.toChars(it)) }
        else -> NAMED_ENTITIES[body]
    }

    /** `[text](dest)` starting at [start]; returns the link text with its link span and the end index. */
    private fun parseLink(s: String, start: Int): Pair<RichText, Int>? {
        var depth = 0
        var j = start
        var close = -1
        while (j < s.length) {
            when (s[j]) {
                '\\' -> j++
                '[' -> depth++
                ']' -> {
                    depth--
                    if (depth == 0) {
                        close = j
                        break
                    }
                }
                '`' -> {
                    val run = s.runLength(j, '`')
                    val end = findBacktickRun(s, j + run, run)
                    if (end >= 0) j = end + run - 1 else j += run - 1
                }
            }
            j++
        }
        if (close < 0 || close + 1 >= s.length || s[close + 1] != '(') return null
        var k = close + 2
        var parens = 0
        val dest = StringBuilder()
        while (k < s.length) {
            val c = s[k]
            if (c == '\\' && k + 1 < s.length && isAsciiPunct(s[k + 1])) {
                dest.append(s[k + 1]); k += 2; continue
            }
            if (c == '(') parens++
            if (c == ')') {
                if (parens == 0) break
                parens--
            }
            if (c == ' ' || c == '\n') return null
            dest.append(c)
            k++
        }
        if (k >= s.length) return null
        val inner = parseInline(s.substring(start + 1, close))
        val href = dest.toString()
        val spans = inner.spans + Span(0, inner.text.length, link(href))
        return RichText(inner.text, normalizeSpans(spans)) to k + 1
    }

    // ================================================================ serialize

    fun toMarkdown(blocks: List<Block>): String {
        data class Part(val listOrdered: Boolean?, val text: String)

        val parts = mutableListOf<Part>()
        var i = 0
        while (i < blocks.size) {
            when (val block = blocks[i]) {
                is Block.ListItem -> {
                    var end = i
                    while (end < blocks.size && blocks[end] is Block.ListItem) end++
                    ListTree.build(blocks.subList(i, end).map { it as Block.ListItem }).forEach {
                        parts += Part(it.ordered, renderList(it))
                    }
                    i = end
                    continue
                }
                is Block.Paragraph -> if (block.text.text.isNotEmpty()) parts += Part(null, renderLines(block.text))
                else -> {} // Notes hold only paragraphs and lists.
            }
            i++
        }
        val out = StringBuilder()
        parts.forEachIndexed { index, part ->
            if (index > 0) {
                val prev = parts[index - 1]
                out.append(if (prev.listOrdered != null && prev.listOrdered == part.listOrdered) "\n\n\n" else "\n\n")
            }
            out.append(part.text)
        }
        return out.toString()
    }

    private class ListTree(val ordered: Boolean, val start: Int) {
        val items = mutableListOf<MutableList<Any>>() // each item: RichText paragraphs and ListTree children, in order

        companion object {
            fun build(items: List<Block.ListItem>): List<ListTree> {
                var pos = 0
                fun buildList(depth: Int): ListTree {
                    val first = items[pos]
                    val start = (first.listAttrs?.get("start") as? JsonPrimitive)?.intOrNull ?: 1
                    val tree = ListTree(first.ordered, start)
                    while (pos < items.size) {
                        val item = items[pos]
                        val current = tree.items.lastOrNull()
                        if (item.depth < depth && tree.items.isNotEmpty()) break
                        if (item.depth > depth && current != null) {
                            current += buildList(depth + 1)
                            continue
                        }
                        if (item.continuation && current != null) {
                            current += item.text
                            pos++
                            continue
                        }
                        if (current != null && (item.startsList || item.ordered != first.ordered)) break
                        tree.items += mutableListOf<Any>(item.text)
                        pos++
                    }
                    return tree
                }
                val lists = mutableListOf<ListTree>()
                while (pos < items.size) lists += buildList(0)
                return lists
            }
        }
    }

    private fun renderList(list: ListTree): String {
        val maxWidth = (list.start + list.items.size - 1).toString().length
        val indent = if (list.ordered) " ".repeat(maxWidth + 2) else "  "
        return list.items.mapIndexed { index, content ->
            val marker = if (list.ordered) {
                val n = (list.start + index).toString()
                " ".repeat(maxWidth - n.length) + n + ". "
            } else {
                "- "
            }
            val out = StringBuilder()
            content.forEachIndexed { ci, piece ->
                when {
                    ci == 0 && piece is RichText -> out.append(marker).append(indentRest(renderLines(piece), indent))
                    piece is RichText -> out.append("\n\n").append(indentAll(renderLines(piece), indent))
                    piece is ListTree -> out.append("\n").append(indentAll(renderList(piece), indent))
                }
            }
            out.toString()
        }.joinToString("\n")
    }

    private fun indentRest(text: String, indent: String): String =
        text.split('\n').mapIndexed { i, line -> if (i == 0 || line.isEmpty()) line else indent + line }.joinToString("\n")

    private fun indentAll(text: String, indent: String): String =
        text.split('\n').joinToString("\n") { if (it.isEmpty()) it else indent + it }

    // ---------------------------------------------------------------- inline serialize

    private val MIXABLE = setOf("bold", "italic")
    private val EXPEL = setOf("bold", "italic", "strike")
    private val SERIALIZABLE = setOf("link", "bold", "code", "italic", "strike")

    /** prosemirror-markdown's `renderInline`, for the marks a note can hold. */
    fun renderInline(rich: RichText, atBlockStart: Boolean = true): String {
        val nodes = PmBlocks.inlineNodes(rich)?.map { node ->
            node.copy(marks = node.marks?.filter { it.type in SERIALIZABLE }?.takeIf { it.isNotEmpty() })
        } ?: return ""
        val out = StringBuilder()
        val active = mutableListOf<PmMark>()
        var trailing = ""
        var atStart = atBlockStart
        var inAutolink = false

        fun marksOf(n: PmNode?) = n?.marks.orEmpty()

        fun markString(mark: PmMark, open: Boolean, index: Int): String = when (mark.type) {
            "bold" -> "**"
            "italic" -> "*"
            "strike" -> "~~"
            "code" -> if (open) backticksFor(nodes.getOrNull(index), -1) else backticksFor(nodes.getOrNull(index - 1), 1)
            "link" -> {
                val href = (mark.attrs?.get("href") as? JsonPrimitive)?.contentOrNull.orEmpty()
                if (open) {
                    inAutolink = isPlainUrl(mark, href, nodes, index)
                    if (inAutolink) "<" else "["
                } else {
                    val wasAutolink = inAutolink
                    inAutolink = false
                    if (wasAutolink) ">" else "](" + href.replace(Regex("""[()"]""")) { "\\" + it.value } + ")"
                }
            }
            else -> ""
        }

        for (index in 0..nodes.size) {
            var node: PmNode? = nodes.getOrNull(index)
            var marks = marksOf(node)
            if (node?.type == "hardBreak") {
                val next = nodes.getOrNull(index + 1)
                marks = marks.filter { m ->
                    next != null && m in marksOf(next) && (next.type != "text" || next.text.orEmpty().any { !it.isWhitespace() })
                }
            }
            var leading = trailing
            trailing = ""
            if (node != null && node.type == "text" && marks.any { it.type in EXPEL && it !in active }) {
                val text = node.text.orEmpty()
                val lead = text.takeWhile { it.isWhitespace() }
                if (lead.isNotEmpty()) {
                    leading += lead
                    val rest = text.substring(lead.length)
                    node = if (rest.isNotEmpty()) node.copy(text = rest) else null
                    if (node == null) marks = active.toList()
                }
            }
            if (node != null && node.type == "text" && marks.any { m ->
                    m.type in EXPEL && (index == nodes.lastIndex || m !in marksOf(nodes[index + 1]))
                }
            ) {
                val text = node.text.orEmpty()
                val trail = text.takeLastWhile { it.isWhitespace() }
                if (trail.isNotEmpty()) {
                    trailing = trail
                    val rest = text.substring(0, text.length - trail.length)
                    node = if (rest.isNotEmpty()) node.copy(text = rest) else null
                    if (node == null) marks = active.toList()
                }
            }
            val inner = marks.lastOrNull()
            val noEsc = inner?.type == "code"
            val len = marks.size - if (noEsc) 1 else 0

            // Reorder mixable marks (bold/italic) so one already open can stay open.
            var ms = marks
            outer@ for (a in 0 until len) {
                val mark = ms[a]
                if (mark.type !in MIXABLE) break
                for (b in active.indices) {
                    val other = active[b]
                    if (other.type !in MIXABLE) break
                    if (mark == other) {
                        ms = when {
                            a > b -> ms.subList(0, b) + mark + ms.subList(b, a) + ms.subList(a + 1, len)
                            b > a -> ms.subList(0, a) + ms.subList(a + 1, b) + mark + ms.subList(b, len)
                            else -> ms
                        } + ms.subList(len, ms.size)
                        continue@outer
                    }
                }
            }

            var keep = 0
            while (keep < minOf(active.size, len) && ms[keep] == active[keep]) keep++
            while (keep < active.size) out.append(markString(active.removeAt(active.lastIndex), false, index))
            out.append(leading)
            if (node != null) {
                while (active.size < len) {
                    val add = ms[active.size]
                    active += add
                    out.append(markString(add, true, index))
                    atStart = false
                }
                if (noEsc && node.type == "text") {
                    out.append(markString(inner!!, true, index)).append(node.text).append(markString(inner, false, index + 1))
                } else if (node.type == "text") {
                    out.append(if (inAutolink) node.text else esc(escapeHtml(node.text.orEmpty()), atStart))
                } else if (node.type == "hardBreak") {
                    if ((index + 1 until nodes.size).any { nodes[it].type != "hardBreak" }) out.append('\n')
                }
                atStart = false
            }
        }
        return out.toString()
    }

    private fun isPlainUrl(mark: PmMark, href: String, nodes: List<PmNode>, index: Int): Boolean {
        if (mark.attrs?.get("title")?.let { it is JsonPrimitive && it.contentOrNull != null } == true) return false
        if (!Regex("""^\w+:""").containsMatchIn(href)) return false
        val content = nodes.getOrNull(index) ?: return false
        if (content.type != "text" || content.text != href || content.marks?.lastOrNull() != mark) return false
        return index == nodes.lastIndex || mark !in nodes[index + 1].marks.orEmpty()
    }

    private fun backticksFor(node: PmNode?, side: Int): String {
        var len = 0
        if (node?.type == "text") Regex("`+").findAll(node.text.orEmpty()).forEach { len = maxOf(len, it.value.length) }
        val sb = StringBuilder(if (len > 0 && side > 0) " `" else "`")
        repeat(len) { sb.append('`') }
        if (len > 0 && side < 0) sb.append(' ')
        return sb.toString()
    }

    private fun escapeHtml(s: String) =
        ENTITY.replace(s) { m -> if (decodeEntity(m.groupValues[1]) == null) m.value else "&amp;" + m.value.drop(1) }.replace("<", "&lt;").replace(">", "&gt;")

    /** prosemirror-markdown's `esc`. */
    private fun esc(input: String, startOfLine: Boolean): String {
        var str = Regex("""[`*\\~\[\]_]""").replace(input) { m ->
            val i = m.range.first
            if (m.value == "_" && i > 0 && i + 1 < input.length && input[i - 1].isWordChar() && input[i + 1].isWordChar()) m.value
            else "\\" + m.value
        }
        if (startOfLine) {
            str = Regex("""^(\+ |[\-*>])""").replace(str) { "\\" + it.value }
            str = Regex("""^(\s*)(#{1,6})(\s|$)""").replace(str) { it.groupValues[1] + "\\" + it.groupValues[2] + it.groupValues[3] }
            str = Regex("""^(\s*\d+)\.\s""").replace(str) { it.groupValues[1] + "\\. " }
        }
        return str
    }

    /** JavaScript's `\w`: ASCII letters, digits and underscore. */
    private fun Char.isWordChar() = this in 'a'..'z' || this in 'A'..'Z' || this in '0'..'9' || this == '_'
}
