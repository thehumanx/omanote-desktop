package com.iambishistha.omanote.ui.canvas

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.domain.fromDateKey
import com.iambishistha.omanote.domain.toDateKey
import com.iambishistha.omanote.ui.components.Sheet
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.Motion
import com.iambishistha.omanote.ui.theme.Omanote
import kotlinx.coroutines.launch
import java.time.DayOfWeek
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val WEEKDAY_LABELS = listOf("S", "M", "T", "W", "T", "F", "S")
private val MONTH_LABEL = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)
private val MONTH_SHORT = DateTimeFormatter.ofPattern("MMM", Locale.ENGLISH)
private val DAY_LABEL = DateTimeFormatter.ofPattern("EEEE, MMMM d", Locale.ENGLISH)

/** A day cell's height; six weeks of them always fit, so the sheet doesn't change size between months. */
private val CELL = 46.dp
private val CELL_GAP = 4.dp

/** A day this full (or fuller) gets the deepest shade. */
private const val BUSY_DAY = 6

/** buildMonthCells: one month's days, padded with nulls so the 1st lands on its weekday (weeks start Sunday). */
fun buildMonthCells(month: YearMonth): List<String?> {
    val pad = month.atDay(1).dayOfWeek.value % 7
    return List(pad) { null } + (1..month.lengthOfMonth()).map { toDateKey(month.atDay(it)) }
}

/**
 * The canvas's day jump (spec 2026-11-14-android-day-jump): a sheet with a month of large day cells,
 * each shaded by how much was saved on it ([activity]), today ringed and the open day filled. Quick
 * jumps (Today, Yesterday, A week ago) sit above; the month name opens the year's months; a sideways
 * swipe or the arrows change month. Days outside [minDateKey, maxDateKey] can't be picked. Picking
 * a day calls [onSelect].
 */
@Composable
fun DayJumpSheet(
    selectedDateKey: String,
    minDateKey: String,
    maxDateKey: String,
    activity: Map<String, Int>,
    onDismiss: () -> Unit,
    onSelect: (String) -> Unit,
) {
    val c = Omanote.colors
    val first = YearMonth.from(fromDateKey(minDateKey))
    val last = YearMonth.from(fromDateKey(maxDateKey))
    var month by remember { mutableStateOf(YearMonth.from(fromDateKey(selectedDateKey))) }
    var months by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val slide = remember { Animatable(0f) }
    val today = fromDateKey(maxDateKey)
    Sheet("Jump to a day", onDismiss = onDismiss, onSave = null, handle = true) {
        Column(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 18.dp)) {
            val canPrev = if (months) month.year > first.year else month > first
            val canNext = if (months) month.year < last.year else month < last
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val chevron by animateFloatAsState(if (months) 180f else 0f, tween(Motion.BASE, easing = Motion.EaseOut), label = "month-chevron")
                Row(
                    Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClickLabel = if (months) "Show days" else "Pick a month") { months = !months }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(if (months) "${month.year}" else month.format(MONTH_LABEL), color = c.ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    Icon(Phosphor.CaretDown, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(16.dp).graphicsLayer { rotationZ = chevron })
                }
                Box(Modifier.weight(1f))
                fun step(by: Int) {
                    if (months) { month = month.plusYears(by.toLong()).let { if (it > last) last else if (it < first) first else it }; return }
                    scope.launch { slideMonth(slide, by) { month = month.plusMonths(by.toLong()) } }
                }
                MonthStep(if (months) "Previous year" else "Previous month", Phosphor.CaretLeft, canPrev) { step(-1) }
                MonthStep(if (months) "Next year" else "Next month", Phosphor.CaretRight, canNext) { step(1) }
            }
            if (months) {
                MonthGrid(month, first, last, activity) { month = it; months = false }
            } else {
                Row(Modifier.padding(top = 12.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for ((label, back) in listOf("Today" to 0L, "Yesterday" to 1L, "A week ago" to 7L)) {
                        val key = toDateKey(today.minusDays(back))
                        if (key >= minDateKey) QuickJump(label) { onSelect(key) }
                    }
                }
                Row(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                    for (label in WEEKDAY_LABELS) Text(label, Modifier.weight(1f), color = c.inkFaint, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center)
                }
                BoxWithConstraints(Modifier.fillMaxWidth().clip(RoundedCornerShape(0.dp))) {
                    val widthPx = constraints.maxWidth.toFloat()
                    val density = LocalDensity.current
                    val threshold = with(density) { 60.dp.toPx() }
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(CELL * 6 + CELL_GAP * 5)
                            .draggable(
                                rememberDraggableState { d ->
                                    val next = slide.value + d
                                    // No pulling past the first or last month.
                                    val bounded = if ((next > 0 && month <= first) || (next < 0 && month >= last)) next * 0.3f else next
                                    scope.launch { slide.snapTo(bounded.coerceIn(-widthPx, widthPx)) }
                                },
                                Orientation.Horizontal,
                                onDragStopped = {
                                    val by = when {
                                        slide.value < -threshold && month < last -> 1
                                        slide.value > threshold && month > first -> -1
                                        else -> 0
                                    }
                                    if (by == 0) slide.animateTo(0f, tween(Motion.BASE, easing = Motion.EaseOut))
                                    else slideMonth(slide, by, from = slide.value, width = widthPx) { month = month.plusMonths(by.toLong()) }
                                },
                            ),
                    ) {
                        Box(Modifier.offset { IntOffset(slide.value.roundToInt(), 0) }.alpha(1f - (abs(slide.value) / widthPx.coerceAtLeast(1f)).coerceIn(0f, 0.6f))) {
                            DayGrid(month, selectedDateKey, maxDateKey, minDateKey, activity, onSelect)
                        }
                    }
                }
            }
        }
    }
}

/** Slides the grid out [by] a month, swaps the month, and slides the new one in from the other side. */
private suspend fun slideMonth(s: Animatable<Float, androidx.compose.animation.core.AnimationVector1D>, by: Int, from: Float = 0f, width: Float = 600f, swap: () -> Unit) {
    s.snapTo(from)
    s.animateTo(-by * width * 0.35f, tween(Motion.FAST, easing = Motion.EaseOut))
    swap()
    s.snapTo(by * width * 0.35f)
    s.animateTo(0f, tween(Motion.BASE, easing = Motion.EaseOut))
}

@Composable
private fun DayGrid(month: YearMonth, selectedDateKey: String, maxDateKey: String, minDateKey: String, activity: Map<String, Int>, onSelect: (String) -> Unit) {
    val cells = remember(month) { buildMonthCells(month) }
    Column(verticalArrangement = Arrangement.spacedBy(CELL_GAP)) {
        for (week in cells.chunked(7)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(CELL_GAP)) {
                for (i in 0 until 7) {
                    val key = week.getOrNull(i)
                    Box(Modifier.weight(1f).height(CELL)) {
                        if (key != null) DayCell(key, key in minDateKey..maxDateKey, key == selectedDateKey, key == maxDateKey, activity[key] ?: 0) { onSelect(key) }
                    }
                }
            }
        }
    }
}

@Composable
private fun DayCell(key: String, selectable: Boolean, selected: Boolean, today: Boolean, count: Int, onClick: () -> Unit) {
    val c = Omanote.colors
    val date = fromDateKey(key)
    val weekend = date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY
    val shape = RoundedCornerShape(com.iambishistha.omanote.ui.theme.SurfaceRadius)
    // Busier days are a deeper shade; an empty day stays plain.
    val shade = if (count > 0 && selectable) c.chartTodo.copy(alpha = 0.10f + 0.30f * (count.coerceAtMost(BUSY_DAY) / BUSY_DAY.toFloat())) else Color.Transparent
    Box(
        Modifier
            .fillMaxWidth()
            .height(CELL)
            .clip(shape)
            .background(if (selected) c.ink else shade)
            .then(if (today && !selected) Modifier.border(1.5.dp, c.ink, shape) else Modifier)
            .clickable(enabled = selectable, onClick = onClick)
            .semantics {
                role = Role.Button
                this.selected = selected
                contentDescription = date.format(DAY_LABEL) + if (count > 0) ", $count saved" else ""
                if (!selectable) disabled()
            },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            "${date.dayOfMonth}",
            color = when {
                selected -> c.inkInverted
                !selectable -> c.inkFaint.copy(alpha = 0.5f)
                weekend -> c.inkMuted
                else -> c.ink
            },
            fontSize = 16.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
        )
    }
}

/** The year's months, three to a row; each shows how many of its days have something on them. */
@Composable
private fun MonthGrid(current: YearMonth, first: YearMonth, last: YearMonth, activity: Map<String, Int>, onPick: (YearMonth) -> Unit) {
    val c = Omanote.colors
    Column(Modifier.padding(top = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        for (row in (1..12).chunked(3)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (m in row) {
                    val ym = YearMonth.of(current.year, m)
                    val open = ym in first..last
                    val chosen = ym == current
                    val prefix = "%04d-%02d-".format(ym.year, m)
                    val full = activity.keys.count { it.startsWith(prefix) } / ym.lengthOfMonth().toFloat()
                    Column(
                        Modifier
                            .weight(1f)
                            .height(64.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(if (chosen) c.ink else if (open) c.surfaceMuted else Color.Transparent)
                            .clickable(enabled = open) { onPick(ym) }
                            .semantics { role = Role.Button; selected = chosen; if (!open) disabled() },
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
                    ) {
                        Text(ym.format(MONTH_SHORT), color = if (chosen) c.inkInverted else if (open) c.ink else c.inkFaint.copy(alpha = 0.5f), fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                        if (open) {
                            Box(Modifier.width(36.dp).height(3.dp).clip(CircleShape).background(if (chosen) c.inkInverted.copy(alpha = 0.25f) else c.lineStrong)) {
                                Box(Modifier.fillMaxWidth(full.coerceIn(0f, 1f)).height(3.dp).background(if (chosen) c.inkInverted else c.chartTodo))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickJump(label: String, onClick: () -> Unit) {
    val c = Omanote.colors
    Text(
        label,
        Modifier.clip(CircleShape).background(c.surfaceMuted).clickable(onClick = onClick).semantics { role = Role.Button }.padding(horizontal = 12.dp, vertical = 6.dp),
        color = c.inkMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun MonthStep(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, enabled: Boolean, onClick: () -> Unit) {
    val c = Omanote.colors
    Box(
        Modifier.size(36.dp).alpha(if (enabled) 1f else 0.3f).clip(CircleShape).clickable(enabled = enabled, onClick = onClick).semantics { contentDescription = label; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) { Icon(icon, contentDescription = null, tint = c.inkMuted, modifier = Modifier.size(18.dp)) }
}
