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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
import com.iambishistha.omanote.domain.hashtagColor
import com.iambishistha.omanote.domain.richTextLines
import com.iambishistha.omanote.domain.richTextSegments
import com.iambishistha.omanote.ui.theme.Omanote

/** One line of rich text (rich-text.tsx's inlineNodes): links open in the browser, hashtags in their colour. */
@Composable
fun richTextAnnotated(text: String): AnnotatedString = richTextAnnotated(richTextSegments(text))

@Composable
fun richTextAnnotated(segments: List<RichSegment>): AnnotatedString {
    val c = Omanote.colors
    val dark = Omanote.dark
    val link = TextLinkStyles(SpanStyle(color = c.ink, fontWeight = FontWeight.Bold, textDecoration = TextDecoration.Underline))
    return buildAnnotatedString {
        for (segment in segments) {
            when (segment) {
                is RichSegment.Text -> append(segment.text)
                is RichSegment.Link -> withLink(LinkAnnotation.Url(segment.href, link)) { append(segment.label) }
                is RichSegment.Hashtag -> {
                    val color = hashtagColor(segment.name)
                    withStyle(
                        SpanStyle(
                            color = Color(android.graphics.Color.parseColor(if (dark) color.darkText else color.lightText)),
                            background = Color(if (dark) color.darkBg else color.lightBg),
                            fontWeight = FontWeight.Medium,
                        ),
                    ) { append("#${segment.name}") }
                }
                is RichSegment.Mention -> withStyle(SpanStyle(color = c.inkMuted, fontWeight = FontWeight.Medium)) { append("@${segment.email}") }
                is RichSegment.Code -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = c.surfaceMuted, fontSize = 0.92.em())) { append(segment.text) }
                is RichSegment.Bold -> withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(segment.text) }
                is RichSegment.Italic -> withStyle(SpanStyle(fontStyle = FontStyle.Italic)) { append(segment.text) }
            }
        }
    }
}

private fun Double.em() = androidx.compose.ui.unit.TextUnit(this.toFloat(), androidx.compose.ui.unit.TextUnitType.Em)

/** A note body or title as the web's RichTextPreview draws it: paragraphs, blank-line spacers, nested lists. */
@Composable
fun RichTextPreview(value: String, modifier: Modifier = Modifier, style: TextStyle = TextStyle(fontSize = 15.sp, lineHeight = 24.sp), blankGap: androidx.compose.ui.unit.Dp = 24.dp) {
    val c = Omanote.colors
    val textStyle = style.copy(color = if (style.color == Color.Unspecified) c.ink else style.color)
    Column(modifier) {
        for (line in richTextLines(value)) {
            when (line) {
                RichLine.Blank -> Spacer(Modifier.height(blankGap))
                is RichLine.Paragraph -> Text(richTextAnnotated(line.segments), style = textStyle)
                // A bullet just before its text, as the editor draws it (NoteText).
                is RichLine.ListItem -> Row(Modifier.padding(start = com.iambishistha.omanote.editor.ui.NoteText.nestIndent * line.depth)) {
                    Text(line.number?.let { "$it." } ?: "•", style = textStyle, modifier = Modifier.widthIn(min = com.iambishistha.omanote.editor.ui.NoteText.markerMinWidth).padding(end = com.iambishistha.omanote.editor.ui.NoteText.markerGap))
                    Text(richTextAnnotated(line.segments), style = textStyle)
                }
            }
        }
    }
}
