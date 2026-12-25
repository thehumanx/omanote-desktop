package com.iambishistha.omanote.ui.shell

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.Radius



/** One line of the canvas's "Reminders" card: a lead in ink, the rest muted, and what tapping it does. */
data class Notice(val lead: String, val rest: String, val onClick: () -> Unit)

/** CanvasSystemNotice: a "Reminders" header (or another [title]) (not "Updates", which is What's new) and a card with the notice. */
@Composable
fun SystemNotice(notices: List<Notice>, title: String = "REMINDERS") {
    if (notices.isEmpty()) return
    val c = Omanote.colors
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, color = c.inkFaint, fontSize = 11.sp, fontWeight = FontWeight.ExtraBold)
            Box(Modifier.weight(1f).height(1.dp).background(c.line))
        }
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(com.iambishistha.omanote.ui.theme.SurfaceRadius)).background(c.surface).border(1.dp, c.line, RoundedCornerShape(com.iambishistha.omanote.ui.theme.SurfaceRadius)),
        ) {
            notices.forEachIndexed { i, notice ->
                if (i > 0) Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
                Row(
                    Modifier.fillMaxWidth().clickable(onClick = notice.onClick).padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(Modifier.padding(top = 6.dp).size(6.dp).clip(CircleShape).background(c.dangerSolid))
                    Text(
                        buildAnnotatedString {
                            withStyle(SpanStyle(color = c.ink)) { append(notice.lead) }
                            append(" ${notice.rest}")
                        },
                        Modifier.widthIn(min = 0.dp),
                        color = c.inkMuted,
                        fontSize = 14.sp,
                    )
                }
            }
        }
    }
}

