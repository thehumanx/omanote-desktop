package com.iambishistha.omanote.ui.calendar

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withLink
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.data.calendar.CalendarSettings
import com.iambishistha.omanote.data.calendar.MeetingDetails
import com.iambishistha.omanote.data.calendar.meetingDetails
import com.iambishistha.omanote.domain.CalendarLink
import com.iambishistha.omanote.domain.RichSegment
import com.iambishistha.omanote.domain.Todo
import com.iambishistha.omanote.domain.formatTimeLabel
import com.iambishistha.omanote.domain.parseVirtualOccurrenceId
import com.iambishistha.omanote.domain.richTextSegments
import com.iambishistha.omanote.ui.components.LocalClock
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.Omanote
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What Google Calendar holds of a todo. [line]: what a change here does, or null when nothing goes there from here. */
data class TodoInCalendar(val meeting: Boolean, val line: String?, /** The zone the meeting's time is in. */ val zone: String? = null)

/** By todo id. [settings]: this device's own connection; what another device connected still shows its details. */
fun todosInCalendar(links: List<CalendarLink>, settings: CalendarSettings?): Map<String, TodoInCalendar> =
    links.filter { it.itemKind == "todo" }.sortedBy { it.account == settings?.account }.associate { link ->
        link.itemId to TodoInCalendar(
            link.fromGoogle,
            when {
                settings?.account == null || link.account != settings.account -> null
                !link.fromGoogle -> "Also in your Google Calendar."
                !link.owned -> "From Google Calendar, set up by someone else. What you change here stays in omanote."
                link.timeFixed -> "From Google Calendar. A new name goes there too; a new date stays in omanote."
                else -> "From Google Calendar. What you change here changes there too."
            },
            zone = link.zone.takeIf { link.fromGoogle },
        )
    }

val LocalTodosInCalendar = staticCompositionLocalOf<StateFlow<Map<String, TodoInCalendar>>> { MutableStateFlow(emptyMap()) }

@Composable
fun todoInCalendar(id: String): TodoInCalendar? = LocalTodosInCalendar.current.collectAsState().value[parseVirtualOccurrenceId(id)?.first ?: id]

/** "Kathmandu time. 8:45PM here.", when this device is somewhere the clock says something else at that moment. */
fun meetingTimeHere(todo: Todo, zone: String?, device: ZoneId): String? {
    val theirs = zone?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: return null
    val at = runCatching { LocalDate.parse(todo.dueDateKey).atTime(LocalTime.parse(todo.dueTime)).atZone(theirs) }.getOrNull() ?: return null
    val here = at.withZoneSameInstant(device)
    if (here.toLocalDateTime() == at.toLocalDateTime()) return null
    val day = if (here.toLocalDate() == at.toLocalDate()) "" else here.format(DateTimeFormatter.ofPattern(" 'on' EEE, MMM d", Locale.ENGLISH))
    return "${zone.substringAfterLast('/').replace('_', ' ')} time. ${formatTimeLabel("%02d:%02d".format(here.hour, here.minute))}$day here."
}

/** A meeting's own details, under its todo's fields: the video call, the place, and what its description says. */
@Composable
fun MeetingDetailRows(todo: Todo, zone: String?, modifier: Modifier = Modifier) {
    val device = LocalClock.current.zone
    val here = remember(todo.dueDateKey, todo.dueTime, zone, device) { meetingTimeHere(todo, zone, device) }
    val details = remember(todo.notes) { meetingDetails(todo.notes) } ?: if (here == null) return else MeetingDetails(null, null, null)
    val c = Omanote.colors
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        here?.let { DetailRow(Phosphor.Clock, AnnotatedString(it)) }
        details.call?.let { url ->
            val link = TextLinkStyles(SpanStyle(color = c.ink, textDecoration = TextDecoration.Underline))
            DetailRow(Phosphor.VideoCamera, buildAnnotatedString { withLink(LinkAnnotation.Url(url, link)) { append("Join the video call") } })
        }
        details.place?.let { DetailRow(Phosphor.MapPin, AnnotatedString(it)) }
        // Its links open; a "#4" in someone's description isn't one of your tags.
        details.text?.let { text ->
            com.iambishistha.omanote.ui.components.LinkedText(
                richTextSegments(text).map { if (it is RichSegment.Hashtag) RichSegment.Text("#${it.name}") else it },
                style = androidx.compose.material3.LocalTextStyle.current.copy(color = c.inkMuted, fontSize = 14.sp, lineHeight = 20.sp),
            )
        }
    }
}

@Composable
private fun DetailRow(icon: ImageVector, text: AnnotatedString) {
    val c = Omanote.colors
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, contentDescription = null, tint = c.inkFaint, modifier = Modifier.padding(top = 2.dp).size(16.dp))
        Text(text, color = c.inkMuted, fontSize = 14.sp, lineHeight = 20.sp)
    }
}

/** The last line of the editor: this todo is in Google Calendar, and what changing it does. */
@Composable
fun InCalendarLine(line: String) {
    val c = Omanote.colors
    val rule = c.line
    Row(
        Modifier.fillMaxWidth().drawBehind { drawRect(rule, size = Size(size.width, 1.dp.toPx())) }.padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(Phosphor.CalendarDots, contentDescription = null, tint = c.inkFaint, modifier = Modifier.padding(top = 1.dp).size(16.dp))
        Text(line, color = c.inkFaint, fontSize = 13.sp, lineHeight = 18.sp)
    }
}
