package com.iambishistha.omanote.ui.canvas

import com.iambishistha.omanote.ui.todo.onFirstLine
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.domain.EventEntry
import com.iambishistha.omanote.domain.formatTimeLabel
import com.iambishistha.omanote.ui.components.LocalClock
import com.iambishistha.omanote.ui.components.hashtagAnnotated
import com.iambishistha.omanote.ui.components.tagBackgrounds
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.Radius
import java.time.Instant
import java.time.ZoneId

private fun hhmm(epochMillis: Long, zone: ZoneId): String = Instant.ofEpochMilli(epochMillis).atZone(zone).let { "%02d:%02d".format(it.hour, it.minute) }

/** CanvasEventBlock's read view on a phone: the time badge, then the label. Editing events comes with plan 6. */
@Composable
fun EventRow(event: EventEntry) {
    val c = Omanote.colors
    // The label with its time faint on the right (spec §2): no time chip.
    Column(Modifier.fillMaxWidth().testTag("event-row").padding(vertical = 2.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        // The icon sits where a todo's checkmark does, on the label's first line.
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            val firstLine = com.iambishistha.omanote.ui.todo.rememberFirstLine()
            com.iambishistha.omanote.ui.todo.RowGlyph(com.iambishistha.omanote.ui.icons.Phosphor.Clock, onFirstLine(16.sp, firstLine))
            val labelTags = com.iambishistha.omanote.ui.components.rememberTagLayout()
            Text(hashtagAnnotated(event.label), Modifier.weight(1f).alignBy(androidx.compose.ui.layout.FirstBaseline).tagBackgrounds(labelTags), color = c.ink, fontSize = 16.sp, lineHeight = 24.sp, onTextLayout = { firstLine.onTextLayout(it); labelTags.onLayout(it) })
            Text(formatTimeLabel(hhmm(event.loggedAt, LocalClock.current.zone)), Modifier.alignBy(androidx.compose.ui.layout.FirstBaseline).padding(start = 8.dp), color = c.inkFaint, fontSize = 12.sp)
        }
        event.notes?.takeIf { it.isNotBlank() }?.let { Text(it, Modifier.padding(start = 30.dp), color = c.inkMuted, fontSize = 14.sp, lineHeight = 28.sp) }
    }
}

