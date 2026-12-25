package com.iambishistha.omanote.ui.search

import com.iambishistha.omanote.platform.typing
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import com.iambishistha.omanote.ui.components.scrollEdgeFade

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.domain.DayData
import com.iambishistha.omanote.domain.fromDateKey
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.Motion
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.placeholder
import com.iambishistha.omanote.ui.theme.OverlayColors
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What global search looks through: everything, or one kind. */
enum class SearchKind(val label: String) { ALL("All"), TODOS("Todos"), NOTES("Notes"), BOOKMARKS("Bookmarks"), EVENTS("Events"), PAGES("Pages"), FILES("Files") }

/** One result: where it lives in time, so a tap can open that day (or the thing itself). */
data class SearchHit(val kind: SearchKind, val id: String, val title: String, val dateKey: String, val sortAt: Long)

private val TEXT_NODE = Regex(""""text"\s*:\s*"((?:\\.|[^"\\])*)"""")

/** A page's words: the text of every text node in its document (not the JSON's own keys). */
fun pageText(docJson: String): String = TEXT_NODE.findAll(docJson).joinToString(" ") { m ->
    runCatching { kotlinx.serialization.json.Json.decodeFromString<String>("\"${m.groupValues[1]}\"") }.getOrDefault(m.groupValues[1])
}

/** Case-insensitive search across live artifacts, newest day first; under two characters finds nothing. */
fun searchEverything(data: DayData, raw: String, kind: SearchKind): List<SearchHit> {
    val q = raw.trim().lowercase()
    if (q.length < 2) return emptyList()
    fun has(vararg values: String?) = values.any { it?.lowercase()?.contains(q) == true }
    fun on(k: SearchKind) = kind == SearchKind.ALL || kind == k
    val hits = mutableListOf<SearchHit>()
    if (on(SearchKind.TODOS)) data.todos.filter { it.deletedAt == null && it.pageId == null && has(it.title, it.notes) }.forEach { hits += SearchHit(SearchKind.TODOS, it.id, it.title, it.createdDateKey, it.createdAt) }
    if (on(SearchKind.NOTES)) data.notes.filter { it.deletedAt == null && has(it.title, it.body) }.forEach { hits += SearchHit(SearchKind.NOTES, it.id, it.title?.takeIf { t -> t.isNotBlank() } ?: it.body.lineSequence().firstOrNull { l -> l.isNotBlank() }.orEmpty(), it.createdDateKey, it.createdAt) }
    if (on(SearchKind.BOOKMARKS)) data.bookmarks.filter { it.deletedAt == null && it.pageId == null && has(it.title, it.url, it.description) }.forEach { hits += SearchHit(SearchKind.BOOKMARKS, it.id, it.title.ifBlank { it.url }, it.createdDateKey, it.createdAt) }
    if (on(SearchKind.EVENTS)) data.events.filter { it.deletedAt == null && has(it.label, it.notes) }.forEach { hits += SearchHit(SearchKind.EVENTS, it.id, it.label, it.createdDateKey, it.createdAt) }
    if (on(SearchKind.PAGES)) data.pages.filter { it.deletedAt == null && (has(it.title) || pageText(it.docJson).lowercase().contains(q)) }.forEach { hits += SearchHit(SearchKind.PAGES, it.id, it.title.orEmpty(), it.createdDateKey, it.createdAt) }
    if (on(SearchKind.FILES)) com.iambishistha.omanote.domain.fileSends(data.files).forEach { s -> s.files.firstOrNull { has(it.name) }?.let { hits += SearchHit(SearchKind.FILES, s.sendId, it.name, s.dateKey, s.createdAt) } }
    return hits.sortedWith(compareByDescending<SearchHit> { it.dateKey }.thenByDescending { it.sortAt })
}

/** What was found for [query], which may still be the one before what's typed now. */
data class SearchResults(val query: String, val hits: List<SearchHit>)

class SearchModel(repos: Repositories, scope: CoroutineScope) {
    val query = MutableStateFlow("")
    val kind = MutableStateFlow(SearchKind.ALL)
    private val live = combine(repos.todos.observeLive(), repos.notes.observeLive(), repos.bookmarks.observeLive(), repos.events.observeLive(), combine(repos.pages.observeLive(), repos.files.observeLive(), ::Pair)) { t, n, b, e, (p, f) -> DayData(t, n, b, e, p, f) }
    /** Every kind's matches; the panel filters by [kind] and counts each kind for its tabs. */
    val hits: StateFlow<SearchResults> = combine(live, query) { d, q -> SearchResults(q, searchEverything(d, q, SearchKind.ALL)) }
        // Reading every page takes longer than a frame (30 ms for 100 pages on a fast computer), so never on the UI thread.
        .flowOn(Dispatchers.Default)
        .stateIn(scope, SharingStarted.Eagerly, SearchResults("", emptyList()))

    fun reset() {
        query.value = ""
        kind.value = SearchKind.ALL
    }
}

private val DAY = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.US)

/**
 * Global search (the canvas's search button): a full-screen panel that slides up, with the field
 * focused, kind filters under it and results grouped by nothing but time. A result opens its day
 * on the canvas, or the thing itself ([onOpen] decides).
 */
@Composable
fun GlobalSearch(visible: Boolean, model: SearchModel, onOpen: (SearchHit) -> Unit, onClose: () -> Unit) {
    AnimatedVisibility(
        visible = visible,
        // Enter on the strong ease-out, leave a little faster (exits should never linger).
        enter = slideInVertically(tween(Motion.SLOW, easing = Motion.EaseOut)) { it / 12 } + fadeIn(tween(Motion.BASE, easing = Motion.EaseOut)),
        exit = slideOutVertically(tween(Motion.FAST, easing = Motion.EaseOut)) { it / 16 } + fadeOut(tween(Motion.FAST, easing = Motion.EaseOut)),
    ) {
        OverlayColors { GlobalSearchContent(model, onOpen, onClose) }
    }
}

@Composable
private fun GlobalSearchContent(model: SearchModel, onOpen: (SearchHit) -> Unit, onClose: () -> Unit) {
    // A solid page: the scene's canvas colour is see-through, so take the base palette's.
    val base = com.iambishistha.omanote.ui.theme.LocalBaseColors.current
    val c = Omanote.colors
    val query by model.query.collectAsState()
    val kind by model.kind.collectAsState()
    val results by model.hits.collectAsState()
    val all = results.hits
    val hits = if (kind == SearchKind.ALL) all else all.filter { it.kind == kind }
    val counts = all.groupingBy { it.kind }.eachCount()
    val typed = query.trim().length >= 2
    val today = com.iambishistha.omanote.domain.toDateKey(com.iambishistha.omanote.ui.components.LocalClock.current.now(), com.iambishistha.omanote.ui.components.LocalClock.current.zone)
    val focus = remember { FocusRequester() }
    BackHandler(onBack = onClose)
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    // The background fills the window; in a wide one (desktop) the search sits in the app's centred column.
    Column(Modifier.fillMaxSize().background(base.canvas).wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = com.iambishistha.omanote.ui.shell.LocalContentMaxWidth.current).statusBarsPadding().imePadding().testTag("global-search")) {
        Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Icon(Phosphor.MagnifyingGlass, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(18.dp))
            Box(Modifier.weight(1f).padding(horizontal = 8.dp)) {
                BasicTextField(
                    query, { model.query.value = it }, singleLine = true,
                    textStyle = TextStyle(color = c.ink, fontSize = 18.sp, fontFamily = androidx.compose.material3.MaterialTheme.typography.bodyLarge.fontFamily), cursorBrush = SolidColor(c.ink),
                    modifier = Modifier.typing().fillMaxWidth().focusRequester(focus).semantics { contentDescription = "Search everything" },
                )
                if (query.isEmpty()) Text("Search", color = c.placeholder, fontSize = 18.sp)
            }
            Text("Cancel", Modifier.clip(RoundedCornerShape(8.dp)).clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onClose).padding(horizontal = 10.dp, vertical = 8.dp), color = c.inkMuted, fontSize = 15.sp)
        }
        // The kinds in omanote chrome, the bead sliding to the chosen one; once you type, each
        // carries its count so you can see where things are.
        Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(start = 12.dp, end = 12.dp, top = 4.dp, bottom = 10.dp)) {
            com.iambishistha.omanote.ui.components.ChromeSegmented(
                items = SearchKind.entries.map { k ->
                    val n = if (k == SearchKind.ALL) all.size else counts[k] ?: 0
                    com.iambishistha.omanote.ui.components.ChromeSegment(
                        k.name,
                        label = if (typed && k != SearchKind.ALL) "${k.label} $n" else k.label,
                        description = if (typed) "${k.label}, $n ${if (n == 1) "match" else "matches"}" else k.label,
                        // No matches: faint, in place, so nothing shifts as you type.
                        quiet = typed && n == 0,
                    )
                },
                activeKey = kind.name,
                onChange = { model.kind.value = SearchKind.valueOf(it) },
                label = "Search in",
                height = 36.dp,
            )
        }
        Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
        val resultsState = androidx.compose.foundation.lazy.rememberLazyListState()
        when {
            !typed -> SearchEmpty(SearchArt.Idle, "Search everything you've written", "Find anything you've written: todos, notes, links, events, pages and files.")
            // Not until this query has been looked for: "nothing" would flash as you type.
            hits.isEmpty() && results.query != query -> Unit
            hits.isEmpty() -> SearchEmpty(
                SearchArt.Nothing,
                "Nothing matches “${query.trim()}”",
                if (kind == SearchKind.ALL) "Try fewer letters, or another word." else "Nothing in ${kind.label.lowercase()}. Try All.",
            )
            else -> LazyColumn(Modifier.fillMaxSize().scrollEdgeFade(resultsState), state = resultsState, contentPadding = androidx.compose.foundation.layout.PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 24.dp)) {
                // Grouped by day, newest first: a small grey day label, then that day's matches.
                val byDay = hits.groupBy { it.dateKey }
                for ((day, dayHits) in byDay) {
                    item(key = "day-$day") {
                        Text(
                            if (day == today) "Today" else runCatching { fromDateKey(day).format(DAY) }.getOrDefault(day),
                            Modifier.padding(start = 4.dp, top = 16.dp, bottom = 4.dp), color = c.inkFaint, fontSize = 12.sp, fontWeight = FontWeight.Medium,
                        )
                    }
                    items(dayHits, key = { it.kind.name + it.id }) { hit ->
                        Row(
                            Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).clickable { onOpen(hit) }.padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(iconFor(hit.kind), contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(15.dp))
                            Text(highlight(hit.title.ifBlank { "Untitled" }, query.trim(), c.ink), Modifier.weight(1f), color = c.inkMuted, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
    }
}

private enum class SearchArt { Idle, Nothing }

/** A centred line drawing over a title and one quiet line. */
@Composable
private fun SearchEmpty(art: SearchArt, title: String, line: String) {
    val c = Omanote.colors
    Column(
        Modifier.fillMaxSize().padding(horizontal = 40.dp).padding(bottom = 80.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        SearchIllustration(art, c.inkFaint, c.line, Modifier.size(width = 132.dp, height = 104.dp))
        Text(title, Modifier.padding(top = 20.dp), color = c.ink, fontSize = 16.sp, fontWeight = FontWeight.Medium, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        Text(line, Modifier.padding(top = 6.dp), color = c.inkFaint, fontSize = 14.sp, lineHeight = 20.sp, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
    }
}

/**
 * Line art, one stroke weight. Idle: two notes, one tucked behind the other, with a lens over
 * the front one. Nothing: a single empty note drawn in dashes, the lens set down beside it.
 */
@Composable
private fun SearchIllustration(art: SearchArt, ink: androidx.compose.ui.graphics.Color, soft: androidx.compose.ui.graphics.Color, modifier: Modifier) {
    androidx.compose.foundation.Canvas(modifier) {
        val u = size.width / 132f
        val stroke = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.6f * u, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round)
        fun card(x: Float, y: Float, w: Float, h: Float, color: androidx.compose.ui.graphics.Color, dashed: Boolean = false) = drawRoundRect(
            color, androidx.compose.ui.geometry.Offset(x * u, y * u), androidx.compose.ui.geometry.Size(w * u, h * u), androidx.compose.ui.geometry.CornerRadius(8 * u),
            style = if (dashed) androidx.compose.ui.graphics.drawscope.Stroke(1.6f * u, cap = androidx.compose.ui.graphics.StrokeCap.Round, pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(5 * u, 5 * u))) else stroke,
        )
        fun line(x1: Float, y1: Float, x2: Float, y2: Float, color: androidx.compose.ui.graphics.Color) = drawLine(color, androidx.compose.ui.geometry.Offset(x1 * u, y1 * u), androidx.compose.ui.geometry.Offset(x2 * u, y2 * u), 1.6f * u, cap = androidx.compose.ui.graphics.StrokeCap.Round)
        fun lens(cx: Float, cy: Float, r: Float) {
            drawCircle(ink, r * u, androidx.compose.ui.geometry.Offset(cx * u, cy * u), style = stroke)
            line(cx + r * 0.72f, cy + r * 0.72f, cx + r * 1.45f, cy + r * 1.45f, ink)
        }
        when (art) {
            SearchArt.Idle -> {
                card(34f, 8f, 64f, 76f, soft)
                card(22f, 18f, 64f, 76f, ink)
                line(32f, 34f, 70f, 34f, ink); line(32f, 46f, 62f, 46f, ink); line(32f, 58f, 66f, 58f, soft); line(32f, 70f, 52f, 70f, soft)
                lens(86f, 62f, 14f)
            }
            SearchArt.Nothing -> {
                card(30f, 12f, 60f, 74f, ink, dashed = true)
                line(42f, 32f, 78f, 32f, soft); line(42f, 44f, 70f, 44f, soft)
                lens(104f, 70f, 11f)
            }
        }
    }
}

/** The title with the typed words in ink and medium weight; the rest muted. */
private fun highlight(text: String, query: String, ink: androidx.compose.ui.graphics.Color) = androidx.compose.ui.text.buildAnnotatedString {
    append(text)
    if (query.length < 2) return@buildAnnotatedString
    var from = 0
    val lower = text.lowercase()
    val q = query.lowercase()
    while (true) {
        val i = lower.indexOf(q, from)
        if (i < 0) break
        addStyle(androidx.compose.ui.text.SpanStyle(color = ink, fontWeight = FontWeight.Medium), i, i + q.length)
        from = i + q.length
    }
}

private fun iconFor(kind: SearchKind): ImageVector = when (kind) {
    SearchKind.TODOS -> Phosphor.CheckSquare
    SearchKind.NOTES -> Phosphor.FileText
    SearchKind.BOOKMARKS -> Phosphor.BookmarkSimple
    SearchKind.EVENTS -> Phosphor.Clock
    SearchKind.PAGES -> Phosphor.FileText
    SearchKind.FILES -> Phosphor.Copy
    SearchKind.ALL -> Phosphor.MagnifyingGlass
}

/** The search button beside the avatar on the canvas heading. */
@Composable
fun SearchButton(onClick: () -> Unit) {
    val c = Omanote.colors
    // Beside the sidebar, Search sits at its foot: no second one in the heading (as with the avatar).
    if (com.iambishistha.omanote.ui.shell.LocalAvatarControls.current.inSideNav) return
    // A 40dp disc inside a 48dp touch target.
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable(onClick = onClick).semantics { contentDescription = "Search"; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(40.dp).border(1.dp, c.line, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Phosphor.MagnifyingGlass, contentDescription = null, tint = c.inkMuted, modifier = Modifier.size(18.dp))
        }
    }
}
