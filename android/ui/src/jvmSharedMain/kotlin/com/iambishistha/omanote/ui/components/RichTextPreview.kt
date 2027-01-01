package com.iambishistha.omanote.ui.components

import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.domain.RichLine
import com.iambishistha.omanote.domain.RichSegment
import com.iambishistha.omanote.domain.normalizeLegacyNoteBodyForTiptap
import com.iambishistha.omanote.domain.noteLines
import com.iambishistha.omanote.domain.richTextLines
import com.iambishistha.omanote.domain.richTextSegments
import com.iambishistha.omanote.editor.ui.NoteText
import com.iambishistha.omanote.editor.ui.noteBodyStyle
import com.iambishistha.omanote.ui.theme.Omanote

/** One line of rich text (rich-text.tsx's inlineNodes): links open in the browser, hashtags in their colour open their tag. */
@Composable
fun richTextAnnotated(text: String): AnnotatedString = richTextAnnotated(richTextSegments(text))

@Composable
fun richTextAnnotated(segments: List<RichSegment>): AnnotatedString {
    val c = Omanote.colors
    val dark = Omanote.dark
    val open = LocalOpenTag.current
    val link = TextLinkStyles(SpanStyle(color = c.ink, fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline))
    return buildAnnotatedString {
        for (segment in segments) {
            when (segment) {
                is RichSegment.Text -> append(segment.text)
                is RichSegment.Link -> withLink(LinkAnnotation.Url(segment.href, link)) { append(segment.label) }
                is RichSegment.Hashtag -> appendHashtag(segment.name, "#${segment.name}", dark, open)
                is RichSegment.Mention -> withStyle(SpanStyle(color = c.inkMuted, fontWeight = FontWeight.Medium)) { append("@${segment.email}") }
                is RichSegment.Code -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = c.surfaceMuted, fontSize = 0.92.em())) { append(segment.text) }
                is RichSegment.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(segment.text) }
                is RichSegment.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(segment.text) }
                is RichSegment.Styled -> {
                    val marks = segment.marks
                    val look = SpanStyle(
                        fontWeight = if ("bold" in marks || segment.href != null) FontWeight.Bold else null,
                        fontStyle = if ("italic" in marks) FontStyle.Italic else null,
                        textDecoration = TextDecoration.combine(listOfNotNull(TextDecoration.LineThrough.takeIf { "strike" in marks }, TextDecoration.Underline.takeIf { segment.href != null })).takeIf { "strike" in marks || segment.href != null },
                        fontFamily = if ("code" in marks) FontFamily.Monospace else null,
                        background = if ("code" in marks) c.surfaceMuted else Color.Unspecified,
                    )
                    if (segment.href != null) withLink(LinkAnnotation.Url(segment.href!!, TextLinkStyles(look.copy(color = c.ink)))) { append(segment.text) } else withStyle(look) { append(segment.text) }
                }
            }
        }
    }
}

private fun Double.em() = androidx.compose.ui.unit.TextUnit(this.toFloat(), androidx.compose.ui.unit.TextUnitType.Em)

/** Plain writing with the odd link or tag in it (an event's name and notes): paragraphs, blank-line spacers, nested lists. */
@Composable
fun RichTextPreview(value: String, modifier: Modifier = Modifier, style: TextStyle = TextStyle(fontSize = 15.sp, lineHeight = 24.sp), blankGap: androidx.compose.ui.unit.Dp = 24.dp) =
    RichLines(remember(value) { richTextLines(value) }, modifier, style, blankGap)

/** A saved note being read, laid out line for line as it is while being edited. */
@Composable
fun NotePreview(body: String, modifier: Modifier = Modifier) =
    RichLines(remember(body) { noteLines(normalizeLegacyNoteBodyForTiptap(body)) }, modifier, noteBodyStyle(), NoteText.blockGap)

@Composable
private fun RichLines(lines: List<RichLine>, modifier: Modifier, style: TextStyle, blankGap: androidx.compose.ui.unit.Dp) {
    val c = Omanote.colors
    val textStyle = style.copy(color = if (style.color == Color.Unspecified) c.ink else style.color)
    Column(modifier) {
        for (line in lines) {
            when (line) {
                RichLine.Blank -> Spacer(Modifier.height(blankGap))
                is RichLine.Paragraph -> LinkedText(line.segments, style = textStyle)
                // A bullet just before its text, as the editor draws it (NoteText).
                is RichLine.ListItem -> Row(Modifier.padding(start = NoteText.nestIndent * line.depth)) {
                    // A further line of the item keeps the marker's room, so its words sit under the first line's.
                    val marker = if (line.goesOn) Modifier.alpha(0f).clearAndSetSemantics {} else Modifier
                    Text(line.number?.let { "$it." } ?: "•", style = textStyle, modifier = marker.widthIn(min = NoteText.markerMinWidth).padding(end = NoteText.markerGap))
                    LinkedText(line.segments, style = textStyle)
                }
            }
        }
    }
}
