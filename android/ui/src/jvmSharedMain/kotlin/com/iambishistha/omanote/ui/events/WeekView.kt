package com.iambishistha.omanote.ui.events

import androidx.compose.ui.semantics.onClick
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layoutId
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.domain.Todo
import com.iambishistha.omanote.ui.components.HoverTip
import com.iambishistha.omanote.ui.components.LocalClock
import com.iambishistha.omanote.ui.components.folderColorStyle
import com.iambishistha.omanote.ui.folders.paneFill
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.BrandCta
import com.iambishistha.omanote.ui.theme.LocalBaseColors
import com.iambishistha.omanote.ui.theme.LocalDarkTheme
import com.iambishistha.omanote.ui.theme.LocalSceneOn
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.OmanoteColors
import com.iambishistha.omanote.ui.theme.SurfaceRadius
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.delay
import kotlin.math.roundToInt

/** The least a week needs beside the sidebar for seven columns you can read; narrower, Events lists its days instead. */
val WEEK_MIN = 760.dp

private val HOUR = 48.dp
private val GUTTER = 56.dp
/** Room under 11PM, so the floating pill never sits on the last hours. */
private val UNDER_PILL = 84.dp
/** Clicking an empty place picks the half hour it's in. */
private const val SLOT = 30

/**
 * Seven days side by side, the hours down (spec 2026-12-24-week-view-design). It scrolls to the
 * hour it is; the days and what lasts all day stay above.
 */
@Composable
fun WeekView(week: Week, scroll: ScrollState, onToggle: (Todo) -> Unit, onOpen: (WeekItem) -> Unit, onPlan: (day: String, time: String?) -> Unit, modifier: Modifier = Modifier) {
    val c = Omanote.colors
    val clock = LocalClock.current
    val now by produceState(minutesNow(clock.now(), clock.zone), clock) {
        while (true) {
            delay(60_000 - Math.floorMod(clock.now(), 60_000L))
            value = minutesNow(clock.now(), clock.zone)
        }
    }
    val shape = RoundedCornerShape(topStart = SurfaceRadius, topEnd = SurfaceRadius)
    val rule = c.line
    Column(modifier.fillMaxSize().clip(shape).then(if (LocalSceneOn.current) Modifier.background(paneFill()) else Modifier).testTag("week")) {
        Row(Modifier.fillMaxWidth().under(rule).padding(vertical = 8.dp)) {
            Box(Modifier.width(GUTTER))
            for (day in week.days) DayName(day.dateKey, today = day.dateKey == week.todayKey)
        }
        Row(Modifier.fillMaxWidth().under(rule).height(androidx.compose.foundation.layout.IntrinsicSize.Min)) {
            Text("All day", Modifier.width(GUTTER).padding(top = 8.dp, end = 8.dp), color = c.inkMuted, fontSize = 11.sp, lineHeight = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.End)
            for (day in week.days) AllDay(day, rule, onToggle, onOpen, onPlan)
        }
        Row(Modifier.weight(1f).fillMaxWidth().verticalScroll(scroll).padding(bottom = UNDER_PILL)) {
            Box(Modifier.width(GUTTER).height(HOUR * 24)) {
                for (h in 1..23) Text(
                    formatMinutes(h * 60),
                    Modifier.fillMaxWidth().offset(y = HOUR * h - 7.dp).padding(end = 8.dp),
                    color = c.inkMuted, fontSize = 11.sp, lineHeight = 14.sp, textAlign = androidx.compose.ui.text.style.TextAlign.End, maxLines = 1,
                )
            }
            for (day in week.days) DayHours(day, rule, now.takeIf { day.dateKey == week.todayKey }, onToggle, onOpen, onPlan)
        }
    }
}

private fun minutesNow(at: Long, zone: java.time.ZoneId) = Instant.ofEpochMilli(at).atZone(zone).let { it.hour * 60 + it.minute }

/** Where the hours start out: a little before now, so what's just been is still in view. */
@Composable
fun rememberWeekScroll(): ScrollState {
    val clock = LocalClock.current
    val hour = with(LocalDensity.current) { HOUR.toPx() }
    return rememberScrollState(remember { nowScroll(minutesNow(clock.now(), clock.zone), hour) })
}

internal fun nowScroll(now: Int, hourPx: Float): Int = ((now / 60f - 2f).coerceAtLeast(0f) * hourPx).roundToInt()

/** ‹ Today › and the days on screen, beside the heading. */
@Composable
fun WeekStepper(week: Week, onStep: (Int) -> Unit, onToday: () -> Unit) {
    val c = Omanote.colors
    Row(Modifier.padding(start = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        StepButton(Phosphor.CaretLeft, "Previous week") { onStep(-1) }
        com.iambishistha.omanote.ui.components.OButton("Today", onToday, variant = com.iambishistha.omanote.ui.components.ButtonVariant.Soft)
        StepButton(Phosphor.CaretRight, "Next week") { onStep(1) }
        Text(weekLabel(week.days.first().dateKey, week.days.last().dateKey), Modifier.padding(start = 8.dp), color = c.inkMuted, fontSize = 15.sp, maxLines = 1, softWrap = false, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun StepButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    Box(
        Modifier.size(32.dp).clip(CircleShape).hoverable(hover).clickable(role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = null, tint = Omanote.colors.inkMuted, modifier = Modifier.size(16.dp))
        HoverTip(label, hovered)
    }
}

@Composable
private fun RowScope.DayName(dateKey: String, today: Boolean) {
    val c = Omanote.colors
    val date = LocalDate.parse(dateKey)
    Column(Modifier.weight(1f).semantics(mergeDescendants = true) { if (today) contentDescription = "Today, ${LONG_DAY.format(date)}" }, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(SHORT_DAY.format(date), color = if (today) c.ink else c.inkMuted, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = if (today) FontWeight.Bold else FontWeight.Normal)
        Box(Modifier.size(32.dp).then(if (today) Modifier.clip(CircleShape).background(c.actionPrimary) else Modifier), contentAlignment = Alignment.Center) {
            Text(date.dayOfMonth.toString(), color = if (today) c.actionPrimaryInk else c.ink, fontSize = 18.sp, lineHeight = 22.sp, fontWeight = if (today) FontWeight.Bold else FontWeight.Normal)
        }
    }
}

private val SHORT_DAY = DateTimeFormatter.ofPattern("EEE", Locale.US)
private val LONG_DAY = DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.US)

@Composable
private fun RowScope.AllDay(day: WeekDay, rule: Color, onToggle: (Todo) -> Unit, onOpen: (WeekItem) -> Unit, onPlan: (String, String?) -> Unit) {
    val plan by rememberUpdatedState(onPlan)
    Column(
        Modifier.weight(1f).fillMaxHeight().beside(rule)
            .pointerInput(day.dateKey) { detectTapGestures { plan(day.dateKey, null) } }
            .semantics {
                contentDescription = "All day, ${LONG_DAY.format(LocalDate.parse(day.dateKey))}"
                // The empty space takes a click; this is for whoever has no pointer.
                onClick("Add something to this day") { plan(day.dateKey, null); true }
            }
            .heightIn(min = 34.dp, max = 116.dp).verticalScroll(rememberScrollState()).padding(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (item in day.allDay) WeekBlock(item, oneLine = true, showTime = false, onToggle, onOpen, Modifier.fillMaxWidth().height(22.dp))
    }
}

@Composable
private fun RowScope.DayHours(day: WeekDay, rule: Color, now: Int?, onToggle: (Todo) -> Unit, onOpen: (WeekItem) -> Unit, onPlan: (String, String?) -> Unit) {
    val c = Omanote.colors
    val faint = rule.copy(alpha = rule.alpha * 0.6f)
    val plan by rememberUpdatedState(onPlan)
    val items by rememberUpdatedState(day.timed)
    // The half hour under the pointer, while nothing is there.
    var slot by remember(day.dateKey) { mutableStateOf<Int?>(null) }
    Layout(
        modifier = Modifier.weight(1f).height(HOUR * 24).testTag("hours-${day.dateKey}")
            .semantics { contentDescription = LONG_DAY.format(LocalDate.parse(day.dateKey)) }
            .drawBehind {
                drawRect(rule, size = Size(1.dp.toPx(), size.height))
                for (h in 1..23) drawRect(faint, Offset(0f, (HOUR * h).toPx()), Size(size.width, 1.dp.toPx()))
                if (now != null) {
                    val y = HOUR.toPx() * now / 60
                    drawRect(BrandCta, Offset(0f, y - 1.dp.toPx()), Size(size.width, 2.dp.toPx()))
                    drawCircle(BrandCta, 4.dp.toPx(), Offset(0f, y))
                }
            }
            .pointerInput(day.dateKey) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent()
                        val at = e.changes.first().position
                        slot = if (e.type == PointerEventType.Exit) null else slotAt(at, size.width, HOUR.toPx(), items)
                    }
                }
            }
            .pointerInput(day.dateKey) { detectTapGestures { at -> slotAt(at, size.width, HOUR.toPx(), items)?.let { plan(day.dateKey, clockTime(it)) } } },
        content = {
            for (item in day.timed) androidx.compose.runtime.key(item.key) {
                val height = blockHeight(item)
                WeekBlock(item, oneLine = height < 36.dp, showTime = item.lanes == 1 || height >= 36.dp, onToggle, onOpen, Modifier.layoutId(item))
            }
            slot?.let { at ->
                Row(
                    Modifier.layoutId(at).padding(horizontal = 3.dp).dashed(c.inkFaint).padding(horizontal = 6.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Icon(Phosphor.Plus, contentDescription = null, tint = c.inkMuted, modifier = Modifier.size(10.dp))
                    Text(formatMinutes(at), color = c.inkMuted, fontSize = 11.sp, lineHeight = 14.sp, maxLines = 1)
                }
            }
        },
    ) { measurables, constraints ->
        val hour = HOUR.toPx()
        val gap = 3.dp.roundToPx()
        val placed = measurables.map { m ->
            val item = m.layoutId as? WeekItem
            val lane = if (item == null) constraints.maxWidth else constraints.maxWidth / item.lanes
            val h = if (item == null) 22.dp.roundToPx() else blockHeight(item).roundToPx()
            val w = (if (item == null) lane else lane - gap * 2).coerceAtLeast(0)
            val top = ((item?.start ?: m.layoutId as Int) * hour / 60).roundToInt() + 1.dp.roundToPx()
            // Something short at 11:45PM still shows whole.
            Triple(m.measure(Constraints.fixed(w, h)), if (item == null) 0 else lane * item.lane + gap, minOf(top, constraints.maxHeight - h))
        }
        layout(constraints.maxWidth, constraints.maxHeight) { for ((p, x, y) in placed) p.place(x, y) }
    }
}

private fun blockHeight(item: WeekItem) = maxOf(HOUR * (item.minutes / 60f) - 2.dp, 22.dp)

/** The half hour at [at], or null over something that's already there. */
internal fun slotAt(at: Offset, width: Int, hourPx: Float, items: List<WeekItem>): Int? {
    if (width <= 0 || at.x < 0 || at.x >= width) return null
    val minute = (at.y / hourPx * 60).toInt()
    if (minute !in 0 until DAY_MINUTES) return null
    val lane = at.x / width
    if (items.any { minute >= it.start && minute < it.end && lane >= it.lane / it.lanes.toFloat() && lane < (it.lane + 1) / it.lanes.toFloat() }) return null
    return minute / SLOT * SLOT
}

private fun clockTime(minutes: Int) = "%02d:%02d".format(minutes / 60, minutes % 60)

private val BLOCK = RoundedCornerShape(6.dp)

/** A block's fill and words, from its folder's colour, or the greys without one. Ticked, the fill steps back and the words stay readable. */
internal fun blockColors(base: OmanoteColors, key: String?, dark: Boolean, done: Boolean): Pair<Color, Color> {
    val style = folderColorStyle(base, key)
    // The folder colours are paler than a frosted card can show, so they're deepened toward their ink, as a folder's tab is.
    val fill = if (style != null) lerp(style.surface, style.ink, 0.12f) else lerp(base.surfaceRaised, base.ink, if (dark) 0.12f else 0.08f)
    val ink = if (style != null) lerp(style.ink, base.ink, 0.25f) else base.ink
    return (if (done) lerp(fill, base.surfaceRaised, 0.55f) else fill) to ink
}

@Composable
private fun WeekBlock(item: WeekItem, oneLine: Boolean, showTime: Boolean, onToggle: (Todo) -> Unit, onOpen: (WeekItem) -> Unit, modifier: Modifier) {
    val (fill, ink) = blockColors(LocalBaseColors.current, item.color, LocalDarkTheme.current, item.done)
    val title = item.title.trim().ifEmpty { "Untitled" }
    val time = when {
        !showTime -> null
        !oneLine && item.lanes == 1 -> "${formatMinutes(item.start)} – ${formatMinutes(item.start + item.minutes)}"
        else -> formatMinutes(item.start)
    }
    Row(
        modifier.clip(BLOCK).background(fill).clickable(onClickLabel = "Open") { onOpen(item) }.padding(start = if (item.todo == null) 6.dp else 0.dp, end = 4.dp),
        verticalAlignment = if (oneLine) Alignment.CenterVertically else Alignment.Top,
    ) {
        item.todo?.let { Tick(it, title, ink, onToggle) }
        val name = TextStyle(color = ink, fontSize = 12.sp, lineHeight = 16.sp, fontWeight = if (item.done) FontWeight.Normal else FontWeight.Bold, textDecoration = if (item.done) TextDecoration.LineThrough else null)
        val at = TextStyle(color = ink, fontSize = 11.sp, lineHeight = 14.sp)
        if (oneLine) {
            // Where the two don't both fit the name takes the room: the block's place already says when.
            Layout(content = {
                Text(title, style = name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                time?.let { Text(it, Modifier.padding(start = 6.dp), style = at, maxLines = 1, softWrap = false) }
            }, modifier = Modifier.weight(1f)) { m, cs ->
                val loose = cs.copy(minWidth = 0, minHeight = 0)
                val whenever = m.getOrNull(1)?.takeIf { m[0].maxIntrinsicWidth(cs.maxHeight) + it.maxIntrinsicWidth(cs.maxHeight) <= cs.maxWidth }?.measure(loose)
                val what = m[0].measure(loose)
                val h = maxOf(what.height, whenever?.height ?: 0)
                layout(cs.maxWidth, h) {
                    what.place(0, (h - what.height) / 2)
                    whenever?.place(what.width, (h - whenever.height) / 2)
                }
            }
        } else {
            Column(Modifier.weight(1f).padding(top = 3.dp)) {
                Text(title, Modifier.weight(1f, fill = false), style = name, overflow = TextOverflow.Ellipsis)
                time?.let { Text(it, style = at, maxLines = 1, overflow = TextOverflow.Ellipsis) }
            }
        }
    }
}

/** The todo's circle, small enough for one line of the grid; its square around it takes the click. */
@Composable
private fun Tick(todo: Todo, title: String, ink: Color, onToggle: (Todo) -> Unit) {
    val done = todo.status == "done"
    Box(
        Modifier.size(22.dp).clip(BLOCK).clickable(role = Role.Checkbox) { onToggle(todo) }.semantics { contentDescription = if (done) "Reopen $title" else "Complete $title" },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(12.dp).clip(CircleShape).then(if (done) Modifier.background(ink) else Modifier.border(1.4.dp, ink, CircleShape)), contentAlignment = Alignment.Center) {
            if (done) Icon(Phosphor.Check, contentDescription = null, tint = LocalBaseColors.current.surfaceRaised, modifier = Modifier.size(8.dp))
        }
    }
}

private fun Modifier.under(rule: Color) = drawBehind { drawRect(rule, Offset(0f, size.height - 1.dp.toPx()), Size(size.width, 1.dp.toPx())) }

private fun Modifier.beside(rule: Color) = drawBehind { drawRect(rule, size = Size(1.dp.toPx(), size.height)) }

private fun Modifier.dashed(color: Color) = drawBehind {
    val w = 1.dp.toPx()
    drawRoundRect(color, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), CornerRadius(6.dp.toPx()), style = Stroke(w, pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))))
}
