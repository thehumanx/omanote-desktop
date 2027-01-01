package com.iambishistha.omanote.editor.model

import com.iambishistha.omanote.editor.pm.PmMark
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

/** One mark over the half-open UTF-16 range [start, end). */
data class Span(val start: Int, val end: Int, val mark: PmMark)

/** A text block's content: plain text (a hard break is '\n') plus its marks. */
data class RichText(val text: String = "", val spans: List<Span> = emptyList()) {

    /**
     * The text field reported [newText]: keep spans aligned. The change is found as one replaced
     * range (common prefix and suffix). Text typed at the end of a span joins it, except for
     * `code` and `link`; text typed at its start doesn't. Replacing a selection that ends at or
     * inside a span takes that span's mark.
     */
    fun applyEdit(newText: String): RichText = applyEdit(newText, null)

    /**
     * [applyEdit], with [typing] (when not null) as exactly the marks of text typed at a cursor:
     * the page keyboard bar's B with nothing selected, or B turned off inside bold text.
     */
    fun applyEdit(newText: String, typing: Set<PmMark>?): RichText {
        if (newText == text) return this
        val old = text
        var p = 0
        val maxP = minOf(old.length, newText.length)
        while (p < maxP && old[p] == newText[p]) p++
        if (p > 0 && old[p - 1].isHighSurrogate()) p--
        var s = 0
        val maxS = minOf(old.length, newText.length) - p
        while (s < maxS && old[old.length - 1 - s] == newText[newText.length - 1 - s]) s++
        if (s > 0 && old.length - s < old.length && old[old.length - s].isLowSurrogate()) s--

        val removedStart = p
        val removedEnd = old.length - s
        val inserted = newText.length - s - p
        val delta = newText.length - old.length
        val pure = removedStart == removedEnd

        val mapped = spans.mapNotNull { span ->
            val extendable = span.mark.type != "code" && span.mark.type != "link"
            val start = when {
                span.start < removedStart -> span.start
                span.start > removedEnd -> span.start + delta
                pure -> span.start + inserted
                span.start == removedStart -> span.start
                else -> removedStart + inserted
            }
            val end = when {
                span.end < removedStart -> span.end
                span.end > removedEnd -> span.end + delta
                pure -> if (extendable) span.end + inserted else span.end
                span.end == removedEnd -> removedStart + inserted
                else -> removedStart
            }
            if (end > start) span.copy(start = start, end = end) else null
        }
        val edited = RichText(newText, normalizeSpans(mapped))
        if (typing == null || !pure || inserted <= 0) return edited
        val from = removedStart
        val to = removedStart + inserted
        val outside = edited.spans.flatMap { span ->
            if (span.end <= from || span.start >= to) listOf(span)
            else listOfNotNull(span.copy(end = from).takeIf { it.end > it.start }, span.copy(start = to).takeIf { it.end > it.start })
        }
        return RichText(newText, normalizeSpans(outside + typing.map { Span(from, to, it) }))
    }

    /** Where [newText] differs from this text: (start, end of the new text's changed part). */
    fun changedRange(newText: String): Pair<Int, Int> {
        var p = 0
        val maxP = minOf(text.length, newText.length)
        while (p < maxP && text[p] == newText[p]) p++
        var s = 0
        val maxS = minOf(text.length, newText.length) - p
        while (s < maxS && text[text.length - 1 - s] == newText[newText.length - 1 - s]) s++
        return p to newText.length - s
    }

    /** The address of the link the letter at [offset] belongs to, or null. */
    fun linkAt(offset: Int): String? = spans.firstOrNull { it.mark.type == "link" && offset >= it.start && offset < it.end }
        ?.mark?.attrs?.get("href")?.let { (it as? JsonPrimitive)?.contentOrNull }

    /** The marks text typed at [offset] would take: those it joins (code and link don't stretch past their end). */
    fun marksForTypingAt(offset: Int): Set<PmMark> = spans.filter { span ->
        span.start < offset && (span.end > offset || (span.end == offset && span.mark.type != "code" && span.mark.type != "link"))
    }.map { it.mark }.toSet()

    /** Removes [mark]'s type from [start, end) if the whole range has it, otherwise adds [mark] there. */
    fun toggleMark(start: Int, end: Int, mark: PmMark): RichText {
        if (start >= end) return this
        return if (mark.type in marksAt(start, end)) {
            val kept = spans.flatMap { span ->
                if (span.mark.type != mark.type || span.end <= start || span.start >= end) listOf(span)
                else listOfNotNull(
                    span.copy(end = start).takeIf { it.end > it.start },
                    span.copy(start = end).takeIf { it.end > it.start },
                )
            }
            copy(spans = normalizeSpans(kept))
        } else {
            val withoutType = spans.flatMap { span ->
                // A link re-applied with a new href replaces the old one in the range.
                if (span.mark.type != mark.type || span.mark == mark || span.end <= start || span.start >= end) listOf(span)
                else listOfNotNull(
                    span.copy(end = start).takeIf { it.end > it.start },
                    span.copy(start = end).takeIf { it.end > it.start },
                )
            }
            copy(spans = normalizeSpans(withoutType + Span(start, end, mark)))
        }
    }

    /** Mark types covering all of [start, end); for an empty range, the marks just before it. */
    fun marksAt(start: Int, end: Int): Set<String> {
        if (start == end) return spans.filter { it.start < start && it.end >= start }.map { it.mark.type }.toSet()
        return spans.map { it.mark.type }.toSet().filter { type ->
            var covered = start
            for (span in spans.filter { it.mark.type == type }.sortedBy { it.start }) {
                if (span.start <= covered && span.end > covered) covered = span.end
            }
            covered >= end
        }.toSet()
    }

    fun split(at: Int): Pair<RichText, RichText> {
        val left = spans.mapNotNull { s -> s.copy(end = minOf(s.end, at)).takeIf { s.start < at && it.end > it.start } }
        val right = spans.mapNotNull { s ->
            if (s.end <= at) null else s.copy(start = maxOf(s.start, at) - at, end = s.end - at)
        }
        return RichText(text.substring(0, at), left) to RichText(text.substring(at), right)
    }

    operator fun plus(other: RichText): RichText {
        val shift = text.length
        return RichText(text + other.text, normalizeSpans(spans + other.spans.map { it.copy(start = it.start + shift, end = it.end + shift) }))
    }

    /** Ranges of `#tags`, using the web's regex from `src/lib/tiptap-note.ts`. */
    fun hashtagRanges(): List<IntRange> =
        HASHTAG.findAll(text).map { it.groups[1]!!.range }.toList()

    companion object {
        val EMPTY = RichText()
        private val HASHTAG = Regex("""(?:^|\s)(#[a-zA-Z]\w*)""")
    }
}

/** Spans sorted, empty ones dropped, and touching or overlapping spans of the same mark merged. */
fun normalizeSpans(spans: List<Span>): List<Span> {
    val merged = mutableListOf<Span>()
    for (span in spans.filter { it.end > it.start }.sortedWith(compareBy({ it.mark.type }, { it.mark.attrs.toString() }, { it.start }))) {
        val last = merged.lastOrNull()
        if (last != null && last.mark == span.mark && last.end >= span.start) {
            merged[merged.lastIndex] = last.copy(end = maxOf(last.end, span.end))
        } else {
            merged += span
        }
    }
    return merged.sortedWith(compareBy({ it.start }, { it.end }, { it.mark.type }))
}
