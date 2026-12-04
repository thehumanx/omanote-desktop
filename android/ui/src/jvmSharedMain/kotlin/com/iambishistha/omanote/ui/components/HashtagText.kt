package com.iambishistha.omanote.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import com.iambishistha.omanote.domain.hashtagColor
import com.iambishistha.omanote.domain.hashtagHighlightSegments
import com.iambishistha.omanote.ui.theme.Omanote

/** Text with its hashtags in their own colours, as the web highlights them (HashtagChip). */
@Composable
fun hashtagAnnotated(text: String): AnnotatedString {
    val dark = Omanote.dark
    return buildAnnotatedString {
        for (segment in hashtagHighlightSegments(text)) {
            val name = segment.name
            if (!segment.isHashtag || name == null) {
                append(segment.text)
                continue
            }
            val color = hashtagColor(name)
            withStyle(
                SpanStyle(
                    color = Color(android.graphics.Color.parseColor(if (dark) color.darkText else color.lightText)),
                    background = Color(if (dark) color.darkBg else color.lightBg),
                    fontWeight = FontWeight.Medium,
                ),
            ) { append(segment.text) }
        }
    }
}
