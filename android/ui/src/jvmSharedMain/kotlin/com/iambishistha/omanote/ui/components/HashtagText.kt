package com.iambishistha.omanote.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.Modifier
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.withLink
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import com.iambishistha.omanote.domain.hashtagColor
import com.iambishistha.omanote.domain.hashtagHighlightSegments
import com.iambishistha.omanote.ui.theme.Omanote

/**
 * What a tap on a hashtag in read-only text does: opens that tag under Tags. Provided by the app's
 * shell; null (the walkthrough, tests) leaves tags as plain coloured text.
 */
val LocalOpenTag = staticCompositionLocalOf<((String) -> Unit)?> { null }

/** A tag's ink, as everywhere a tag is drawn (HashtagChip's colours). */
fun hashtagInk(name: String, dark: Boolean): Color = hashtagColor(name).let { Color(android.graphics.Color.parseColor(if (dark) it.darkText else it.lightText)) }

/** A tag's wash, drawn as a rounded box behind it by [tagBackgrounds]. */
fun hashtagWash(name: String, dark: Boolean): Color = hashtagColor(name).let { Color(if (dark) it.darkBg else it.lightBg) }

/**
 * Where a tag's rounded wash goes: a string annotation over the tag, its item the wash's ARGB. A
 * SpanStyle background can only be a square box, so the text marks the range and [tagBackgrounds]
 * draws it.
 */
const val TAG_WASH = "omanote.tag-wash"

/** Marks [start] until [end] as tag [name]: its ink and weight, and its wash for [tagBackgrounds]. */
fun AnnotatedString.Builder.styleHashtag(name: String, start: Int, end: Int, dark: Boolean) {
    addStyle(SpanStyle(color = hashtagInk(name, dark), fontWeight = FontWeight.Medium), start, end)
    addStringAnnotation(TAG_WASH, hashtagWash(name, dark).toArgb().toString(), start, end)
}

/** Appends `#name` in its colours, as a link to the tag when [open] is given. */
internal fun AnnotatedString.Builder.appendHashtag(name: String, text: String, dark: Boolean, open: ((String) -> Unit)?) {
    val start = length
    if (open == null) append(text)
    else withLink(LinkAnnotation.Clickable("tag:$name", TextLinkStyles(SpanStyle(color = hashtagInk(name, dark)))) { open(name) }) { append(text) }
    styleHashtag(name, start, length, dark)
}

/** The last layout of a text whose tags [tagBackgrounds] washes: hand [onLayout] to its onTextLayout. */
class TagLayout {
    internal var result by mutableStateOf<TextLayoutResult?>(null)
    val onLayout: (TextLayoutResult) -> Unit = { result = it }
}

@Composable
fun rememberTagLayout(): TagLayout = remember { TagLayout() }

/**
 * Draws each tag's wash ([TAG_WASH]) as a rounded box behind its letters, line by line: from a
 * little above the capitals to a little below the baseline, 2dp wider on each side.
 */
fun Modifier.tagBackgrounds(layout: TagLayout): Modifier = drawBehind {
    val r = layout.result ?: return@drawBehind
    val text = r.layoutInput.text
    val washes = text.getStringAnnotations(TAG_WASH, 0, text.length)
    if (washes.isEmpty()) return@drawBehind
    val size = r.layoutInput.style.fontSize.let { if (it.isSp) it.toPx() else 14.sp.toPx() }
    val padX = 2.dp.toPx()
    val radius = CornerRadius(4.dp.toPx())
    for (w in washes) {
        val color = Color(w.item.toInt())
        val start = w.start.coerceIn(0, text.length)
        val end = w.end.coerceIn(start, text.length)
        if (end <= start) continue
        for (line in r.getLineForOffset(start)..r.getLineForOffset(end - 1)) {
            val a = maxOf(start, r.getLineStart(line))
            val b = minOf(end, r.getLineEnd(line, visibleEnd = true))
            if (b <= a) continue
            val left = r.getHorizontalPosition(a, usePrimaryDirection = true)
            val right = r.getHorizontalPosition(b, usePrimaryDirection = true)
            val base = r.getLineBaseline(line)
            drawRoundRect(color, Offset(minOf(left, right) - padX, base - size * 0.92f), Size(kotlin.math.abs(right - left) + 2 * padX, size * 1.22f), radius)
        }
    }
}

/** Text with its hashtags in their own colours, as the web highlights them (HashtagChip); each opens its tag. */
@Composable
fun hashtagAnnotated(text: String): AnnotatedString {
    val dark = Omanote.dark
    val open = LocalOpenTag.current
    return buildAnnotatedString {
        for (segment in hashtagHighlightSegments(text)) {
            val name = segment.name
            if (!segment.isHashtag || name == null) {
                append(segment.text)
                continue
            }
            appendHashtag(name, segment.text, dark, open)
        }
    }
}
