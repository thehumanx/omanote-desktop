package com.iambishistha.omanote.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.foundation.text.selection.DisableSelection
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import com.iambishistha.omanote.domain.RichSegment
import com.iambishistha.omanote.ui.theme.Omanote

/** A web address shown as itself, not under words of its own. */
private fun RichSegment.isAddress() = this is RichSegment.Link && (label.startsWith("http://") || label.startsWith("https://"))

/**
 * Read-only rich text in which a web address never takes more than one line: one too long for the
 * width ends in "…", and resting the pointer on it shows it whole. Selecting and copying still
 * gives the full address, which stays in the text itself.
 */
@Composable
fun LinkedText(segments: List<RichSegment>, modifier: Modifier = Modifier, style: TextStyle, onTextLayout: (TextLayoutResult) -> Unit = {}) {
    val tags = rememberTagLayout()
    val laidOut: (TextLayoutResult) -> Unit = { tags.onLayout(it); onTextLayout(it) }
    if (segments.none { it.isAddress() }) {
        Text(richTextAnnotated(segments), modifier.tagBackgrounds(tags), style = style, onTextLayout = laidOut)
        return
    }
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val struck = style.textDecoration == TextDecoration.LineThrough
    // Without a line height of its own, so its letters sit level with the words around it.
    val address = style.copy(
        color = Omanote.colors.ink,
        fontWeight = FontWeight.Bold,
        textDecoration = if (struck) TextDecoration.combine(listOf(TextDecoration.Underline, TextDecoration.LineThrough)) else TextDecoration.Underline,
        lineHeight = TextUnit.Unspecified,
        lineHeightStyle = null,
    )
    val parts = segments.map { if (it.isAddress()) null else richTextAnnotated(listOf(it)) }
    BoxWithConstraints(modifier) {
        val room = constraints.maxWidth
        val inline = HashMap<String, InlineTextContent>()
        val text = buildAnnotatedString {
            segments.forEachIndexed { i, segment ->
                val part = parts[i]
                if (part != null) { append(part); return@forEachIndexed }
                val link = segment as RichSegment.Link
                val whole = remember(link.label, address, density) { measurer.measure(link.label, address, softWrap = false, maxLines = 1).size }
                val placeholder = with(density) { Placeholder(minOf(whole.width + 1, room).toSp(), whole.height.toSp(), PlaceholderVerticalAlign.TextCenter) }
                inline["address-$i"] = InlineTextContent(placeholder) { Address(link, address, cut = whole.width + 1 > room) }
                appendInlineContent("address-$i", link.label)
            }
        }
        Text(text, Modifier.tagBackgrounds(tags), style = style, inlineContent = inline, onTextLayout = laidOut)
    }
}

@Composable
private fun Address(link: RichSegment.Link, style: TextStyle, cut: Boolean) {
    val uri = LocalUriHandler.current
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    val open = { runCatching { uri.openUri(link.href) }; Unit }
    // The address is already in the text around it, for selecting: here it would be copied twice.
    DisableSelection {
        Box(
            Modifier.hoverable(hover).pointerHoverIcon(PointerIcon.Hand)
                .clickable(interactionSource = hover, indication = null, role = Role.Button, onClick = open)
                .clearAndSetSemantics { contentDescription = link.label; onClick("Open link") { open(); true } },
        ) {
            Text(link.label, style = style, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
            if (cut) HoverTip(link.label, hovered, long = true)
        }
    }
}
