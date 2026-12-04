package com.iambishistha.omanote.editor.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Note and page text, the same whether it's being read or edited: the app's body font (the
 * Typography setting), 16sp on 26sp lines, blocks 8dp apart (list items sit tight), and a bullet
 * or number just before its text.
 */
object NoteText {
    val blockGap = 8.dp
    /** A bullet's (or number's) column, then the gap before its text. */
    val markerMinWidth = 10.dp
    val markerGap = 4.dp
    val nestIndent = 20.dp
}

@Composable
// No trimming of the first and last lines' leading: a list item or a one-line paragraph is its own
// text, and trimmed it was a line shorter than the lines of a wrapped paragraph, so lists read tight.
fun noteBodyStyle(): TextStyle = MaterialTheme.typography.bodyLarge.copy(
    fontSize = 16.sp,
    lineHeight = 26.sp,
    lineHeightStyle = androidx.compose.ui.text.style.LineHeightStyle(
        androidx.compose.ui.text.style.LineHeightStyle.Alignment.Center,
        androidx.compose.ui.text.style.LineHeightStyle.Trim.None,
    ),
)
