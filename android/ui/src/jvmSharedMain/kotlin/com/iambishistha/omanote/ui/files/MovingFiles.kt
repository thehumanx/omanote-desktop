package com.iambishistha.omanote.ui.files

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.domain.FileSend
import com.iambishistha.omanote.platform.isDesktop
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.LocalBaseColors
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.OverlayColors
import com.iambishistha.omanote.ui.theme.SurfaceRadius
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Everything moving right now, as one line: for the sidebar, the phone's canvas and its notification. */
data class MovingFiles(val title: String, val line: String, /** Null when a file's size isn't known. */ val percent: Int?) {
    /** "48%", where there's room for nothing else. */
    val short: String get() = percent?.let { "$it%" } ?: "…"
}

/** The same numbers as the cards: a send counts whole, so its files that have arrived stay in the sum. */
fun movingFiles(active: List<FileSend>, facts: FileFacts, onComputer: Boolean = isDesktop): MovingFiles? {
    val sends = active.map { sendView(it, facts, onComputer) }.filter { v -> v.files.any { it.status is FileStatus.Sending } }
    if (sends.isEmpty()) return null
    val files = sends.flatMap { it.files }.filter { it.status != FileStatus.Cancelled }
    val going = sends.count { it.sentFromHere }
    val what = sends.singleOrNull()?.title ?: "${files.size} files"
    val title = when (going) {
        sends.size -> "Sending $what"
        0 -> "Receiving $what"
        else -> "Sending and receiving files"
    }
    val now = togetherSending(files, facts)
    return MovingFiles(title, statusText(now, true, ""), now.percent)
}

/** What's moving now. A flow, so only what shows it redraws as it counts. */
val LocalMovingFiles = staticCompositionLocalOf<StateFlow<MovingFiles?>> { MutableStateFlow(null) }

/** How far, on the sidebar's Files: a pill like a count's, filling up. */
@Composable
internal fun MovingPill(ink: Color, small: Boolean, modifier: Modifier = Modifier) {
    val moving by LocalMovingFiles.current.collectAsState()
    val now = moving ?: return
    Box(
        modifier.testTag("files-moving").then(if (small) Modifier else Modifier.height(20.dp).widthIn(min = 44.dp)).clip(RoundedCornerShape(50))
            .background(ink.copy(alpha = 0.1f)).fillTo(now.percent, ink.copy(alpha = 0.16f))
            .padding(horizontal = if (small) 5.dp else 7.dp, vertical = if (small) 1.dp else 0.dp),
        contentAlignment = Alignment.Center,
    ) { Text(now.short, color = ink, fontSize = if (small) 10.sp else 12.sp, lineHeight = 12.sp, maxLines = 1, style = tabular()) }
}

/** The same with only the icon to sit under (the folded sidebar): a short line that fills. */
@Composable
internal fun MovingBar(ink: Color, modifier: Modifier = Modifier) {
    val moving by LocalMovingFiles.current.collectAsState()
    val now = moving ?: return
    Box(modifier.testTag("files-moving").size(width = 20.dp, height = 3.dp).clip(RoundedCornerShape(50)).background(ink.copy(alpha = 0.25f)).fillTo(now.percent, ink))
}

private fun Modifier.fillTo(percent: Int?, ink: Color) = drawBehind { if (percent != null) drawRect(ink, size = Size(size.width * percent / 100f, size.height)) }

@Composable
private fun tabular() = LocalTextStyle.current.copy(fontFeatureSettings = "tnum")

/** Files on their way, over the phone's canvas: what, how far and how long. Tapping it opens Files. */
@Composable
internal fun MovingStrip(now: MovingFiles, onOpen: () -> Unit, modifier: Modifier = Modifier) = OverlayColors {
    val c = Omanote.colors
    val shape = RoundedCornerShape(SurfaceRadius)
    Row(
        modifier
            .fillMaxWidth()
            .testTag("moving-files")
            .shadow(6.dp, shape, ambientColor = c.ink.copy(alpha = 0.08f), spotColor = c.ink.copy(alpha = 0.12f))
            .clip(shape).background(LocalBaseColors.current.surface).border(1.dp, c.line, shape)
            .clickable(onClickLabel = "Open Files", role = Role.Button, onClick = onOpen)
            .progressLine(now.percent?.let { it / 100f }, c.ink, null)
            .height(48.dp).padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(Phosphor.Copy, null, Modifier.size(16.dp), tint = c.inkFaint)
        Text(now.title, Modifier.weight(1f), color = c.ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(now.line, color = c.inkFaint, fontSize = 12.sp, maxLines = 1, style = tabular())
    }
}
