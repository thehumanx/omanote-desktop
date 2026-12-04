package com.iambishistha.omanote.ui.insights

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.ui.theme.LocalTitleFont
import com.iambishistha.omanote.ui.theme.Omanote

/**
 * The Insights page is one surface (o-taste: less chrome): sections one under another, a hairline
 * between them, each with a small heading in the title font. No boxes, tiles or legends.
 */
@Composable
fun InsightSection(title: String?, first: Boolean = false, content: @Composable ColumnScope.() -> Unit) {
    val c = Omanote.colors
    Column(Modifier.fillMaxWidth()) {
        if (!first) Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
        Column(Modifier.fillMaxWidth().padding(top = if (first) 4.dp else 22.dp, bottom = 22.dp)) {
            title?.let {
                Text(it, Modifier.padding(bottom = 10.dp).semantics { heading() }, color = c.inkMuted, fontFamily = LocalTitleFont.current, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            }
            content()
        }
    }
}

/** A section's main line ("Active 5 of 7 days", "Usually a day late"). */
@Composable
fun Headline(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, color = Omanote.colors.ink, fontSize = 18.sp, lineHeight = 24.sp, fontWeight = FontWeight.Bold)

/** The plain sentence that says what the section shows. */
@Composable
fun InsightLine(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.padding(top = 6.dp), color = Omanote.colors.inkMuted, fontSize = 14.sp, lineHeight = 20.sp)

/** Small faint facts, joined by the caller with " · ". */
@Composable
fun QuietLine(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier.padding(top = 10.dp), color = Omanote.colors.inkFaint, fontSize = 13.sp, lineHeight = 18.sp)

/** A section's one line when there isn't enough to show yet. */
@Composable
fun EmptyLine(text: String) = Text(text, color = Omanote.colors.inkFaint, fontSize = 14.sp, lineHeight = 20.sp)

/** One thin bar split into parts by weight, with a 2dp gap between them. */
@Composable
fun SplitBar(parts: List<Pair<Float, Color>>, modifier: Modifier = Modifier) {
    val shown = parts.filter { it.first > 0f }
    Row(modifier.padding(top = 12.dp).fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        for ((w, color) in shown) Box(Modifier.weight(w).height(6.dp).background(color))
    }
}
