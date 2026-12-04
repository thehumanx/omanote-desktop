package com.iambishistha.omanote.ui.insights

import androidx.compose.ui.layout.layout
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.domain.Breakdown
import com.iambishistha.omanote.domain.FOLLOW_MIN
import com.iambishistha.omanote.domain.FollowThrough
import com.iambishistha.omanote.domain.HeatmapDay
import com.iambishistha.omanote.domain.Insights
import com.iambishistha.omanote.domain.InsightsPeriod
import com.iambishistha.omanote.domain.Recap
import com.iambishistha.omanote.domain.Resurface
import com.iambishistha.omanote.domain.ResurfaceItem
import com.iambishistha.omanote.domain.RhythmKind
import com.iambishistha.omanote.domain.Streaks
import com.iambishistha.omanote.domain.captureSentence
import com.iambishistha.omanote.domain.followLegend
import com.iambishistha.omanote.domain.followThroughHeadline
import com.iambishistha.omanote.domain.foldersLine
import com.iambishistha.omanote.domain.fromDateKey
import com.iambishistha.omanote.domain.keepCounts
import com.iambishistha.omanote.domain.openLine
import com.iambishistha.omanote.domain.recapChange
import com.iambishistha.omanote.domain.recapSentence
import com.iambishistha.omanote.domain.rhythmSentence
import com.iambishistha.omanote.domain.toDateKey
import com.iambishistha.omanote.domain.withTarget
import com.iambishistha.omanote.ui.components.LocalClock
import com.iambishistha.omanote.ui.components.SegmentItem
import com.iambishistha.omanote.ui.components.SegmentedPill
import com.iambishistha.omanote.ui.components.fadingVerticalScroll
import com.iambishistha.omanote.ui.shell.BottomNavClearance
import com.iambishistha.omanote.ui.theme.Omanote
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

private val PERIOD_ITEMS = listOf(SegmentItem("week", "This week"), SegmentItem("month", "This month"), SegmentItem("all", "All time"))

/**
 * Insights as the mirror of your omanote habits (spec 2026-11-15-android-insights-redesign, calm
 * lab): one surface of sections under hairlines, each a heading, a plain line and at most one
 * quiet chart, with the period pill floating at the bottom. [onOpenDay] opens a day's canvas;
 * [onOpenItem] opens something from before on its day.
 */
@Composable
fun InsightsScreen(model: InsightsModel, onOpenDay: (String) -> Unit = {}, onOpenItem: (ResurfaceItem) -> Unit = {}) {
    val c = Omanote.colors
    val insights by model.state.collectAsState()
    val habits by model.habits.collectAsState()
    val period by model.period.collectAsState()
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().fadingVerticalScroll().padding(horizontal = PAGE_SIDE).padding(bottom = BottomNavClearance + 56.dp)) {
            val i = insights
            val h = habits
            if (i != null && h != null) Body(i, h, period, onOpenDay, onOpenItem)
        }
        Box(Modifier.align(Alignment.BottomStart).navigationBarsPadding().padding(start = 16.dp, bottom = 16.dp)) {
            SegmentedPill(
                PERIOD_ITEMS,
                activeKey = period.name.lowercase(),
                onChange = { key -> model.period.value = InsightsPeriod.valueOf(key.uppercase()) },
                label = "Insights period",
                modifier = Modifier.background(c.surface, CircleShape),
            )
        }
    }
}

@Composable
private fun Body(i: Insights, h: Habits, period: InsightsPeriod, onOpenDay: (String) -> Unit, onOpenItem: (ResurfaceItem) -> Unit) {
    Column {
        RecapSection(h.recap, i.productivity.hourBreakdown, period)
        DaysSection(h.recap, i.streaks, i.heatmap, period, onOpenDay)
        WhenSection(i, h)
        FinishingSection(h.followThrough, period)
        KeepSection(i, period)
        FromBeforeSection(h.resurface, onOpenItem)
    }
}

@Composable
private fun RecapSection(r: Recap, hours: List<Breakdown>, period: InsightsPeriod) {
    val c = Omanote.colors
    InsightSection(null, first = true) {
        val sentence = recapSentence(r, hours, period)
        // The sentence's figures in full ink, the words around them muted.
        Text(
            buildAnnotatedString {
                var last = 0
                for (m in Regex("\\d+ (things?|todos?|of \\d+ days)").findAll(sentence)) {
                    append(sentence.substring(last, m.range.first))
                    pushStyle(SpanStyle(color = c.ink, fontWeight = FontWeight.Bold)); append(m.value); pop()
                    last = m.range.last + 1
                }
                append(sentence.substring(last))
            },
            Modifier.semantics { contentDescription = sentence },
            color = c.inkMuted, fontSize = 20.sp, lineHeight = 29.sp,
        )
        if (r.captured > 0 || r.done > 0) recapChange(r, period)?.let { QuietLine(it) }
    }
}

@Composable
private fun DaysSection(r: Recap, streaks: Streaks, heatmap: List<HeatmapDay>, period: InsightsPeriod, onOpenDay: (String) -> Unit) {
    val c = Omanote.colors
    val clock = LocalClock.current
    val today = fromDateKey(toDateKey(clock.now(), clock.zone))
    val activeKeys = remember(heatmap) { heatmap.filter { it.count > 0 }.map { it.dateKey }.toSet() }
    InsightSection("Your days") {
        if (r.dayCount == 0 || heatmap.none { it.count > 0 }) { EmptyLine("Your days will show up here."); return@InsightSection }
        Headline("Active ${r.activeDays} of ${r.dayCount} days" + if (period == InsightsPeriod.ALL) " since you started" else "")
        // The period's days as small dots: a week's seven, or a month's.
        when (period) {
            InsightsPeriod.WEEK -> Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                val monday = today.minusDays((today.dayOfWeek.value - 1).toLong())
                for (d in 0 until 7) DayDot(toDateKey(monday.plusDays(d.toLong())) in activeKeys, 10.dp)
            }
            InsightsPeriod.MONTH -> Row(Modifier.padding(top = 12.dp).fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                val first = today.withDayOfMonth(1)
                for (d in 0 until today.lengthOfMonth()) DayDot(toDateKey(first.plusDays(d.toLong())) in activeKeys, 6.dp)
            }
            InsightsPeriod.ALL -> Unit
        }
        val run = when (streaks.currentStreak) { 0 -> null; 1 -> "1 day in a row"; else -> "${streaks.currentStreak} days in a row" }
        QuietLine(listOfNotNull(run, "longest ${streaks.longestStreak}".takeIf { streaks.longestStreak > 0 }).joinToString(" · "))
        YearHeatmap(heatmap, today, onOpenDay)
    }
}

@Composable
private fun DayDot(active: Boolean, size: Dp) {
    val c = Omanote.colors
    Box(Modifier.size(size).clip(CircleShape).then(if (active) Modifier.background(c.ink) else Modifier.border(1.dp, c.lineStrong, CircleShape)))
}

/**
 * The last 52 weeks, Monday-first columns ending this week, in quiet ink shades. Each day is a
 * 40dp square, so the year is wider than the screen: it scrolls sideways (no bar), opening on this
 * week, with the month named over its first week. A tap picks the day and shows its line with
 * "Open day".
 */
@Composable
private fun YearHeatmap(days: List<HeatmapDay>, today: LocalDate, onOpenDay: (String) -> Unit) {
    val c = Omanote.colors
    val byDate = remember(days) { days.associateBy { it.dateKey } }
    var picked by remember { mutableStateOf<String?>(null) }
    val weeks = 52
    val cell = 40.dp
    val gap = 4.dp
    val thisMonday = today.minusDays((today.dayOfWeek.value - 1).toLong())
    val max = (days.maxOfOrNull { it.count } ?: 0).coerceAtLeast(1)
    fun shade(n: Int) = if (n == 0) c.surfaceMuted else c.ink.copy(alpha = 0.15f + 0.55f * n / max)
    // Opens scrolled all the way along: this week sits at the right edge.
    val scroll = rememberScrollState(Int.MAX_VALUE)
    // Edge to edge while scrolling (the Settings background row's way): the strip reaches past the
    // page's margins to the screen's edges, with the margin inside the scroll, so at either end the
    // first or last week rests in line with the page.
    Row(
        Modifier
            .padding(top = 14.dp)
            .bleed(PAGE_SIDE)
            .testTag("heatmap-scroll")
            .horizontalScroll(scroll)
            .padding(horizontal = PAGE_SIDE),
        horizontalArrangement = Arrangement.spacedBy(gap),
    ) {
        for (w in 0 until weeks) {
            val monday = thisMonday.minusWeeks((weeks - 1 - w).toLong())
            Column(verticalArrangement = Arrangement.spacedBy(gap)) {
                val newMonth = w == 0 || monday.month != monday.minusWeeks(1).month
                Box(Modifier.size(width = cell, height = 16.dp)) {
                    if (newMonth) Text(
                        monday.month.getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.getDefault()),
                        color = c.inkFaint, fontSize = 11.sp, maxLines = 1, softWrap = false,
                    )
                }
                for (d in 0 until 7) {
                    val date = monday.plusDays(d.toLong())
                    val key = toDateKey(date)
                    val n = byDate[key]?.count ?: 0
                    val future = date.isAfter(today)
                    Box(
                        Modifier
                            .size(cell)
                            .clip(RoundedCornerShape(6.dp))
                            .background(if (future) Color.Transparent else shade(n))
                            .then(if (date == today) Modifier.border(2.dp, c.ink, RoundedCornerShape(6.dp)).testTag("heatmap-today") else Modifier)
                            .then(if (key == picked && date != today) Modifier.border(2.dp, c.inkFaint, RoundedCornerShape(6.dp)) else Modifier)
                            .clickable(enabled = !future) { picked = key }
                            // Screen readers get the days with activity, each named; empty days stay silent.
                            .then(if (n > 0) Modifier.semantics { contentDescription = heatmapLine(key, n, byDate[key]!!.breakdown) } else Modifier.clearAndSetSemantics {}),
                    )
                }
            }
        }
    }
    Row(Modifier.padding(top = 10.dp).clearAndSetSemantics {}, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Less", color = c.inkFaint, fontSize = 11.sp)
        for (n in listOf(0, 1, max / 2, (3 * max) / 4, max).map { it.coerceAtMost(max) }) {
            Box(Modifier.size(12.dp).clip(RoundedCornerShape(3.dp)).background(shade(n)))
        }
        Text("More", color = c.inkFaint, fontSize = 11.sp)
    }
    val p = picked
    if (p == null) {
        QuietLine(com.iambishistha.omanote.platform.forDevice("The last 12 months · tap a day", "The last 12 months · click a day"))
    } else {
        val d = byDate[p]
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(heatmapLine(p, d?.count ?: 0, d?.breakdown ?: Breakdown(0, 0, 0, 0)), Modifier.weight(1f), color = c.inkMuted, fontSize = 12.sp)
            Box(Modifier.heightIn(min = 48.dp).clip(CircleShape).clickable(role = Role.Button) { onOpenDay(p) }.padding(horizontal = 8.dp), contentAlignment = Alignment.Center) {
                Text("Open day", color = c.ink, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

/**
 * A row of plain words to choose from: the chosen one in bold ink and underlined, the others faint.
 * Each word is a 48dp-tall target.
 */
@Composable
private fun <T> WordSwitch(options: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit, enabled: (T) -> Boolean = { true }, tag: (T) -> String? = { null }, role: Role = Role.Tab) {
    val c = Omanote.colors
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        for ((value, label) in options) {
            val on = value == selected
            val ok = enabled(value)
            Box(
                Modifier
                    .alpha(if (ok) 1f else 0.35f)
                    .clickable(enabled = ok, role = role) { onPick(value) }
                    .semantics { this.selected = on; if (!ok) disabled() }
                    .then(tag(value)?.let { Modifier.testTag(it) } ?: Modifier)
                    .heightIn(min = 48.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    label,
                    Modifier.drawBehind {
                        if (on) drawLine(c.ink, Offset(0f, size.height + 1.dp.toPx()), Offset(size.width, size.height + 1.dp.toPx()), 1.5.dp.toPx())
                    },
                    color = if (on) c.ink else c.inkFaint,
                    fontSize = 13.sp,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                )
            }
        }
    }
}

private val DAY_NAMES = listOf("Mondays", "Tuesdays", "Wednesdays", "Thursdays", "Fridays", "Saturdays", "Sundays")

@Composable
private fun WhenSection(i: Insights, h: Habits) {
    val c = Omanote.colors
    var finishing by remember { mutableStateOf(false) }
    var kind by remember { mutableStateOf(RhythmKind.ALL) }
    val shownKind = if (finishing) RhythmKind.TODO else kind
    val p = i.productivity
    fun pick(b: Breakdown, k: RhythmKind) = when (k) {
        RhythmKind.ALL -> b.total
        RhythmKind.TODO -> b.todo
        RhythmKind.NOTE -> b.note
        RhythmKind.BOOKMARK -> b.bookmark
        RhythmKind.EVENT -> b.event
    }
    val added = p.hourBreakdown.map { pick(it, shownKind) }
    val hours = if (finishing) h.finishingHours else added
    val days = if (finishing) h.finishingDays else p.dayBreakdown.map { pick(it, shownKind) }
    InsightSection("When you work") {
        WordSwitch(listOf(false to "Adding", true to "Finishing"), finishing, { finishing = it })
        // Finishing exists only for todos: the kind words lock to Todos.
        WordSwitch(
            listOf(RhythmKind.ALL to "All", RhythmKind.TODO to "Todos", RhythmKind.NOTE to "Notes", RhythmKind.BOOKMARK to "Links", RhythmKind.EVENT to "Events"),
            shownKind,
            { kind = it },
            enabled = { !finishing || it == RhythmKind.TODO },
            tag = { "rhythm-kind-${it.name}" },
        )
        InsightLine(rhythmSentence(shownKind, finishing, added, h.finishingHours, p.hourBreakdown))
        // Nothing to draw yet: the sentence says so, no empty bars.
        if (hours.sum() == 0) return@InsightSection
        // The hours in one quiet tone, the busiest picked out in full ink.
        val top = maxOf(1, hours.max())
        val peak = hours.indexOf(hours.max())
        Row(Modifier.padding(top = 14.dp).fillMaxWidth().height(56.dp).testTag("rhythm-hours"), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom) {
            for (hr in 0 until 24) {
                val v = hours[hr]
                Box(
                    Modifier.weight(1f).fillMaxHeight(maxOf(v.toFloat() / top, 0.04f)).clip(RoundedCornerShape(2.dp))
                        .background(c.ink.copy(alpha = if (hr == peak) 1f else if (v > 0) 0.28f else 0.1f)),
                )
            }
        }
        // Labels centred under their own bars (midnight, 6am, noon, 6pm, 11pm).
        val labels = mapOf(0 to "12a", 6 to "6a", 12 to "12p", 18 to "6p", 23 to "11p")
        Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            for (hr in 0 until 24) Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                labels[hr]?.let { Text(it, Modifier.wrapContentWidth(unbounded = true), color = c.inkFaint, fontSize = 10.sp, maxLines = 1, softWrap = false) }
            }
        }
        // The week, in a few words rather than a second chart.
        if (days.max() > 0) QuietLine("Busiest on ${DAY_NAMES[days.indexOf(days.max())]}")
    }
}

/** Todos with a date: how they get finished, in greys (late is a fact here, not a failing), and what's open now. */
@Composable
private fun FinishingSection(f: FollowThrough, period: InsightsPeriod) {
    val c = Omanote.colors
    val open = openLine(f, period)
    // Not "Finishing": that word is already the switch in When you work.
    InsightSection("Todos with a date") {
        val headline = followThroughHeadline(f)
        if (f.withTarget < FOLLOW_MIN) {
            EmptyLine(headline)
        } else {
            Headline(headline)
            InsightLine("${f.early + f.onTime} of ${f.withTarget} done by their date.")
            SplitBar(listOf(f.early.toFloat() to c.inkMuted, f.onTime.toFloat() to c.ink, f.late.toFloat() to c.inkFaint, f.later.toFloat() to c.lineStrong))
            QuietLine(followLegend(f))
        }
        open?.let { QuietLine(it) }
    }
}

/** What the period held, by kind, and where it went. Hidden until there is something. */
@Composable
private fun KeepSection(i: Insights, period: InsightsPeriod) {
    val c = Omanote.colors
    val ct = i.content
    val counts = Breakdown(ct.todos, ct.notes, ct.bookmarks, ct.events)
    if (counts.total == 0) return
    InsightSection("What you keep") {
        Text(captureSentence(counts, i.comparison, period), color = c.inkMuted, fontSize = 14.sp, lineHeight = 20.sp)
        SplitBar(listOf(ct.bookmarks.toFloat() to c.chartBookmark, ct.todos.toFloat() to c.chartTodo, ct.notes.toFloat() to c.chartNote, ct.events.toFloat() to c.chartEvent))
        QuietLine(keepCounts(counts))
        foldersLine(i.folderHighlights)?.let { QuietLine(it) }
        ct.topHashtags.take(3).takeIf { it.isNotEmpty() }?.let { tags -> QuietLine(tags.joinToString(" · ") { "#${it.name} ${it.count}" }) }
    }
}

private val SHORT_DATE = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)
private val LONG_DATE = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH)

/** A month and a year ago today, and todos open for a while. Hidden when there's nothing. */
@Composable
private fun FromBeforeSection(r: Resurface, onOpenItem: (ResurfaceItem) -> Unit) {
    if (r.onThisDay.isEmpty() && r.staleCount == 0) return
    val monthAgo = r.onThisDay.filter { it.ageLabel == "1 month ago" }
    val yearAgo = r.onThisDay.filter { it.ageLabel == "1 year ago" }
    InsightSection("From before") {
        var firstGroup = true
        @Composable
        fun group(label: String, items: List<ResurfaceItem>, right: (ResurfaceItem) -> String) {
            if (items.isEmpty()) return
            Subhead(label, firstGroup)
            firstGroup = false
            items.forEachIndexed { n, item -> PlainRow(item.title, right(item), first = n == 0) { onOpenItem(item) } }
        }
        group("A month ago", monthAgo) { fromDateKey(it.dateKey).format(SHORT_DATE) }
        group("A year ago", yearAgo) { fromDateKey(it.dateKey).format(LONG_DATE) }
        group(if (r.staleCount > r.stale.size) "Open for a while · ${r.staleCount}" else "Open for a while", r.stale) { it.ageLabel }
    }
}

@Composable
private fun Subhead(text: String, first: Boolean) =
    Text(text, Modifier.padding(top = if (first) 0.dp else 14.dp), color = Omanote.colors.inkFaint, fontSize = 12.sp)

@Composable
private fun PlainRow(title: String, right: String, first: Boolean, onClick: () -> Unit) {
    val c = Omanote.colors
    Row(
        Modifier
            .fillMaxWidth()
            .then(if (first) Modifier else Modifier.drawBehind { drawRect(c.line, size = androidx.compose.ui.geometry.Size(size.width, 1.dp.toPx())) })
            .clickable(onClick = onClick)
            .heightIn(min = 44.dp)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(title, Modifier.weight(1f), color = c.ink, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(right, color = c.inkFaint, fontSize = 12.sp, maxLines = 1)
    }
}

private val CELL_DATE = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.ENGLISH)

/** One heatmap day's line, shown when its cell is tapped (the web's hover tooltip). */
fun heatmapLine(dateKey: String, count: Int, b: Breakdown): String {
    val parts = listOf(b.todo to "todo", b.note to "note", b.bookmark to "bookmark", b.event to "event").filter { it.first > 0 }.joinToString(" · ") { (n, w) -> "$n $w${if (n == 1) "" else "s"}" }
    return "${fromDateKey(dateKey).format(CELL_DATE)}: $count action${if (count == 1) "" else "s"}" + if (parts.isEmpty()) "" else " · $parts"
}

/** The Insights page's side margin. */
private val PAGE_SIDE = 20.dp

/** Lays this out [side] wider on both sides than its parent allows, reaching past the page's margins to the screen's edges. */
private fun Modifier.bleed(side: Dp): Modifier = layout { m, cs ->
    val extra = side.roundToPx()
    val wide = cs.maxWidth + 2 * extra
    val p = m.measure(cs.copy(minWidth = wide, maxWidth = wide))
    layout(cs.maxWidth, p.height) { p.place(-extra, 0) }
}
