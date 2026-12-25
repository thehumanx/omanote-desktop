package com.iambishistha.omanote.ui.explore

import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.requiredSize
import kotlinx.coroutines.launch
import com.iambishistha.omanote.platform.typing
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.iambishistha.omanote.domain.HashtagCount
import com.iambishistha.omanote.domain.graphEdges
import com.iambishistha.omanote.domain.hashtagColor
import com.iambishistha.omanote.ui.canvas.CanvasEventBlock
import com.iambishistha.omanote.ui.canvas.CanvasModel
import com.iambishistha.omanote.ui.canvas.CanvasNoteBlock
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.shell.BottomNavClearance
import com.iambishistha.omanote.ui.shell.ToastQueue
import com.iambishistha.omanote.ui.theme.LocalDarkTheme
import com.iambishistha.omanote.ui.theme.Motion
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.placeholder
import com.iambishistha.omanote.ui.todo.TodoRow
import kotlin.math.roundToInt
import kotlin.random.Random

private fun hex(value: String) = Color(android.graphics.Color.parseColor(value))

private fun snapshot(nodes: List<SimNode>) = FloatArray(nodes.size * 2).also { out -> nodes.forEachIndexed { i, n -> out[i * 2] = n.x; out[i * 2 + 1] = n.y } }

private class GraphData(val nodes: List<SimNode>, val edges: List<SimEdge>)

private fun buildGraph(tags: List<HashtagCount>, usages: List<com.iambishistha.omanote.domain.HashtagUsage>, filter: List<String>): GraphData {
    val visible = if (filter.isEmpty()) tags else tags.filter { it.nameLower in filter }
    val names = visible.map { it.nameLower }.toSet()
    val counts = usages.filter { it.hashtagName in names }.groupingBy { it.hashtagName }.eachCount()
    val nodes = visible.map { t ->
        val count = counts[t.nameLower] ?: 0
        val (x, y) = seedPosition(t.nameLower)
        SimNode(t.nameLower, t.nameLower, count, x, y, r = chipWidth(t.nameLower, count) / 2 + 8)
    }
    val index = nodes.withIndex().associate { it.value.id to it.index }
    val edges = graphEdges(usages, names).mapNotNull { e -> val a = index[e.a]; val b = index[e.b]; if (a != null && b != null) SimEdge(a, b, e.weight) else null }
    return GraphData(nodes, edges)
}

/** ExploreScreen.tsx + HashtagGraph.tsx at 375px: the info button, the tag filter, the mind map, and the tagged-items sheet. */
@Composable
fun ExploreScreen(
    model: ExploreModel,
    canvas: CanvasModel,
    toasts: ToastQueue,
    /** With room for the right panel: a tag opens there instead of in a sheet over the graph. */
    onOpenTag: ((String) -> Unit)? = null,
) {
    val c = Omanote.colors
    val state by model.state.collectAsState()
    val filter by model.filter.collectAsState()
    val selected by model.selected.collectAsState()
    var infoOpen by remember { mutableStateOf(false) }
    var comboOpen by remember { mutableStateOf(false) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            Row(Modifier.fillMaxWidth().height(48.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(24.dp).clip(CircleShape).clickable { infoOpen = true }.semantics { contentDescription = "About Tags"; role = Role.Button }, contentAlignment = Alignment.Center) {
                    Icon(Phosphor.Info, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(16.dp))
                }
                if (state.tags.isNotEmpty()) ComboTrigger(state.tags, filter, onOpen = { comboOpen = !comboOpen }, onClear = { model.filter.value = emptyList() })
            }
            Box(Modifier.weight(1f).fillMaxWidth()) {
                when {
                    state.loading -> Unit
                    state.tags.isEmpty() -> Column(Modifier.fillMaxSize().padding(horizontal = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterVertically), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("No hashtags yet", color = c.inkFaint, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("Type a #word in any note or todo, like #trip, and it shows up here.", color = c.inkFaint, fontSize = 12.sp, textAlign = TextAlign.Center)
                    }
                    else -> {
                        val graph = remember(state.tags, state.usages, filter) { buildGraph(state.tags, state.usages, filter) }
                        if (graph.nodes.isEmpty()) {
                            Text("No tags match.", Modifier.align(Alignment.Center), color = c.inkFaint, fontSize = 14.sp)
                        } else {
                            GraphView(graph, selected, onSelect = { id ->
                                if (onOpenTag != null) onOpenTag(id) else model.selected.value = if (selected == id) null else id
                            })
                        }
                        Text(
                            com.iambishistha.omanote.platform.forDevice("Tap a tag to see where it's used · Pinch to zoom", "Click a tag to see where it's used · Scroll to zoom"),
                            Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = BottomNavClearance + 8.dp).padding(horizontal = 16.dp),
                            color = c.inkFaint,
                            fontSize = 11.sp,
                            textAlign = TextAlign.Center,
                        )
                    }
                }
            }
        }
        if (comboOpen) ComboDropdown(state.tags, filter, onChange = { model.filter.value = it }, onDismiss = { comboOpen = false })
    }

    // A tag asked for from elsewhere (a click on it in a note) goes to the panel when there is one.
    if (onOpenTag != null) LaunchedEffect(selected) { selected?.let { onOpenTag(it); model.selected.value = null } }
    // The sheet glides up as omanote's other drawers do, and back down with its tag still on it, so
    // the tag outlives the choice until it's out of sight. 1 is out of sight, 0 is open.
    val open = selected?.takeIf { onOpenTag == null }
    var leaving by remember { mutableStateOf<String?>(null) }
    val slide = remember { androidx.compose.animation.core.Animatable(1f) }
    val still = com.iambishistha.omanote.ui.scene.reducedMotion()
    LaunchedEffect(open) {
        if (open != null) leaving = open
        val to = if (open != null) 0f else 1f
        if (still) slide.snapTo(to) else slide.animateTo(to, androidx.compose.animation.core.tween(Motion.DRAWER, easing = Motion.Drawer))
        if (open == null) leaving = null
    }
    (open ?: leaving)?.let { tag ->
        if (open != null) BackHandler { model.selected.value = null }
        val sheet: @Composable () -> Unit = { TaggedSheet(tag, model.artifactsFor(tag, state), canvas, toasts, open = open != null, slide = { slide.value }, onClose = { model.selected.value = null }) }
        // On the desktop's frame the sheet belongs to the screen's card: the shell's layer, which is
        // trimmed to it, and in from the same edges. On a phone, over the screen as it was.
        val framed = com.iambishistha.omanote.ui.shell.LocalSideNavMode.current != com.iambishistha.omanote.ui.shell.SideNavMode.NONE
        val inset = com.iambishistha.omanote.ui.shell.FRAME_INSET
        if (!framed || !com.iambishistha.omanote.ui.shell.ShellOverlay(true, { Box(Modifier.fillMaxSize().padding(top = inset, end = inset, bottom = inset)) { sheet() } }, frosted = false)) sheet()
    }
    if (infoOpen) InfoDialog { infoOpen = false }
}

@Composable
private fun GraphView(graph: GraphData, selected: String?, onSelect: (String) -> Unit) {
    val c = Omanote.colors
    val dark = LocalDarkTheme.current
    val density = LocalDensity.current
    // The simulation owns graph.nodes and runs off the main thread; the screen draws from a copy of
    // the positions published after each step, so drawing never reads a half-moved graph.
    var positions by remember(graph) { mutableStateOf(snapshot(graph.nodes)) }
    var running by remember(graph) { mutableStateOf(true) }
    var panX by remember { mutableFloatStateOf(0f) }
    var panY by remember { mutableFloatStateOf(0f) }
    var zoom by remember { mutableFloatStateOf(1f) }
    LaunchedEffect(graph) {
        if (graph.nodes.isEmpty()) return@LaunchedEffect
        // The whole simulation (O(n²) a step) runs once, off the main thread, on a copy of the
        // nodes; the screen then plays its frames back, one per display frame, as the web animates
        // it. No thread hop per frame, so a big graph can't stall touch or drawing.
        val frames = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
            val random = Random(1)
            val sim = graph.nodes.map { SimNode(it.id, it.label, it.count, it.x, it.y, r = it.r) }
            val out = ArrayList<FloatArray>(SIM_FRAMES + 1)
            repeat(SIM_FRAMES) {
                physicsStep(sim, graph.edges, random)
                out += snapshot(sim)
            }
            settle(sim)
            out += snapshot(sim)
            out
        }
        // Back on the main thread for playback: a test's effect dispatcher resumes wherever the work finished.
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main.immediate) {
            for (frame in frames) {
                withFrameNanos { }
                if (!running) return@withContext
                positions = frame
            }
        }
    }
    BoxWithConstraints(
        Modifier
            .fillMaxSize()
            .clipToBounds()
            .pointerInput(Unit) {
                detectTransformGestures { centroid, pan, gestureZoom, _ ->
                    val newZoom = (zoom * gestureZoom).coerceIn(0.2f, 4f)
                    // Zoom about the fingers, as the web's pinch does.
                    panX = centroid.x - (centroid.x - panX) * (newZoom / zoom) + pan.x
                    panY = centroid.y - (centroid.y - panY) * (newZoom / zoom) + pan.y
                    zoom = newZoom
                }
            }
            // A computer has no pinch: scrolling zooms about the pointer.
            .then(if (com.iambishistha.omanote.platform.isDesktop) Modifier.pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val e = awaitPointerEvent()
                        if (e.type != androidx.compose.ui.input.pointer.PointerEventType.Scroll) continue
                        val change = e.changes.firstOrNull() ?: continue
                        val newZoom = (zoom * kotlin.math.exp(-change.scrollDelta.y * WHEEL_ZOOM)).coerceIn(0.2f, 4f)
                        val at = change.position
                        panX = at.x - (at.x - panX) * (newZoom / zoom)
                        panY = at.y - (at.y - panY) * (newZoom / zoom)
                        zoom = newZoom
                        change.consume()
                    }
                }
            } else Modifier),
    ) {
        val cx = constraints.maxWidth / 2f
        val cy = constraints.maxHeight / 2f
        Box(
            Modifier.fillMaxSize().graphicsLayer {
                translationX = panX
                translationY = panY
                scaleX = zoom
                scaleY = zoom
                transformOrigin = TransformOrigin(0f, 0f)
            },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                val p = positions
                val px = density.density
                for (e in graph.edges) {
                    drawLine(c.line, Offset(cx + p[e.a * 2] * px, cy + p[e.a * 2 + 1] * px), Offset(cx + p[e.b * 2] * px, cy + p[e.b * 2 + 1] * px), strokeWidth = px)
                }
            }
            graph.nodes.forEachIndexed { index, node ->
                val color = hashtagColor(node.label)
                val bg = Color(if (dark) color.darkBg else color.lightBg)
                val ink = hex(if (dark) color.darkText else color.lightText)
                val width = chipWidth(node.label, node.count)
                val isSelected = node.id == selected
                Box(
                    Modifier
                        .offset {
                            val p = positions
                            IntOffset(((cx + (p[index * 2] - width / 2) * density.density)).roundToInt(), (cy + (p[index * 2 + 1] - 15) * density.density).roundToInt())
                        }
                        .size(width = width.dp, height = 30.dp)
                        .clip(CircleShape)
                        .background(bg)
                        .border(if (isSelected) 1.5.dp else 2.dp, if (isSelected) ink else if (dark) Color.White.copy(alpha = 0.08f) else Color.White, CircleShape)
                        .pointerInput(node) {
                            detectDragGestures(onDragStart = {
                                // Stop the playback and pick the graph up where it's shown.
                                running = false
                                val p = positions
                                graph.nodes.forEachIndexed { i, n -> n.x = p[i * 2]; n.y = p[i * 2 + 1] }
                            }) { change, drag ->
                                change.consume()
                                // Playback has stopped (running = false), so the nodes are the screen's now.
                                node.x += drag.x / density.density
                                node.y += drag.y / density.density
                                positions = snapshot(graph.nodes)
                            }
                        }
                        .clickable { onSelect(node.id) }
                        .semantics { contentDescription = chipLabel(node.label, node.count); role = Role.Button },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        buildAnnotatedString {
                            withStyle(SpanStyle(color = ink, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)) { append("#${node.label}") }
                            if (node.count > 0) withStyle(SpanStyle(color = ink.copy(alpha = 0.7f), fontSize = 10.sp)) { append(" · ${node.count}") }
                        },
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

@Composable
private fun ComboTrigger(tags: List<HashtagCount>, selected: List<String>, onOpen: () -> Unit, onClear: () -> Unit) {
    val c = Omanote.colors
    val label = when (selected.size) {
        0 -> "All hashtags"
        1 -> "#${selected[0]}"
        else -> "${selected.size} hashtags"
    }
    Row(
        Modifier.clip(CircleShape).background(c.surface).border(1.dp, c.line, CircleShape).clickable(onClick = onOpen).padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Text(label, color = c.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.Medium)
        // Its tap area is as tall as the pill, without making the pill bigger.
        if (selected.isNotEmpty()) Box(Modifier.size(12.dp), contentAlignment = Alignment.Center) {
            Box(Modifier.requiredSize(28.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onClear).semantics { contentDescription = "Clear selection" }, contentAlignment = Alignment.Center) {
                Icon(Phosphor.X, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(12.dp))
            }
        }
        Icon(Phosphor.CaretDown, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(12.dp))
    }
}

@Composable
private fun ComboDropdown(tags: List<HashtagCount>, selected: List<String>, onChange: (List<String>) -> Unit, onDismiss: () -> Unit) = com.iambishistha.omanote.ui.theme.OverlayColors { ComboDropdownContent(tags = tags, selected = selected, onChange = onChange, onDismiss = onDismiss) }

@Composable
private fun ComboDropdownContent(tags: List<HashtagCount>, selected: List<String>, onChange: (List<String>) -> Unit, onDismiss: () -> Unit) {
    val c = Omanote.colors
    var query by remember { mutableStateOf("") }
    val shown = tags.filter { it.nameLower.contains(query.trim().removePrefix("#").lowercase()) }
    BackHandler(onBack = onDismiss)
    Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss)) {
        Column(
            Modifier
                .padding(start = 52.dp, top = 44.dp)
                .width(224.dp)
                .clip(RoundedCornerShape(com.iambishistha.omanote.ui.theme.SurfaceRadius))
                .background(c.surface)
                .border(1.dp, c.line, RoundedCornerShape(com.iambishistha.omanote.ui.theme.SurfaceRadius))
                .clickable(remember { MutableInteractionSource() }, indication = null) {},
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Phosphor.MagnifyingGlass, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(14.dp))
                Box(Modifier.weight(1f)) {
                    BasicTextField(query, { query = it }, singleLine = true, textStyle = TextStyle(color = c.ink, fontSize = 12.sp, fontFamily = androidx.compose.material3.MaterialTheme.typography.bodyLarge.fontFamily), cursorBrush = SolidColor(c.ink), modifier = Modifier.typing().fillMaxWidth().semantics { contentDescription = "Search hashtags" })
                    if (query.isEmpty()) Text("Search tags", color = c.placeholder, fontSize = 12.sp)
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
            Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Show all", Modifier.clickable { onChange(emptyList()) }, color = c.inkFaint, fontSize = 11.sp)
                if (shown.isNotEmpty()) Text("Select visible", Modifier.clickable { onChange(shown.map { it.nameLower }) }, color = c.inkFaint, fontSize = 11.sp)
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
            Column(Modifier.heightIn(max = 208.dp).verticalScroll(rememberScrollState()).padding(4.dp)) {
                if (shown.isEmpty()) Text("No tags match.", Modifier.padding(horizontal = 12.dp, vertical = 8.dp), color = c.inkFaint, fontSize = 12.sp)
                for (t in shown) {
                    val checked = t.nameLower in selected
                    val color = hashtagColor(t.nameLower)
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onChange(if (checked) selected - t.nameLower else selected + t.nameLower) }
                            .semantics(mergeDescendants = true) { contentDescription = "Filter #${t.nameLower}" }
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(Modifier.size(14.dp).clip(RoundedCornerShape(4.dp)).background(if (checked) hex(color.lightText) else c.surfaceMuted).border(1.dp, c.line, RoundedCornerShape(4.dp)), contentAlignment = Alignment.Center) {
                            if (checked) Icon(Phosphor.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(10.dp))
                        }
                        Text("#${t.nameLower}", Modifier.weight(1f), color = c.ink, fontSize = 12.sp)
                        Text("${t.count}", color = c.inkFaint, fontSize = 11.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun TaggedSheet(tag: String, artifacts: List<TaggedArtifact>, canvas: CanvasModel, toasts: ToastQueue, open: Boolean, slide: () -> Float, onClose: () -> Unit) = com.iambishistha.omanote.ui.theme.OverlayColors { TaggedSheetContent(tag = tag, artifacts = artifacts, canvas = canvas, toasts = toasts, open = open, slide = slide, onClose = onClose) }

/** [slide]: how far down it is, 1 out of sight and 0 open. Not [open] (on its way down), a click goes through to the tags behind. */
@Composable
private fun TaggedSheetContent(tag: String, artifacts: List<TaggedArtifact>, canvas: CanvasModel, toasts: ToastQueue, open: Boolean, slide: () -> Float, onClose: () -> Unit) {
    val c = Omanote.colors
    val today = canvas.state.collectAsState().value.todayKey
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = 1f - slide() }.background(Color.Black.copy(alpha = com.iambishistha.omanote.ui.components.SCRIM)).then(if (open) Modifier.clickable(remember { MutableInteractionSource() }, indication = null, onClick = onClose) else Modifier))
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .heightIn(max = 640.dp)
                .graphicsLayer { translationY = slide() * size.height }
                .clip(RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
                .background(c.surface)
                .clickable(remember { MutableInteractionSource() }, indication = null) {}
                .semantics { contentDescription = "Tagged items" }
                .testTag("tagged-sheet")
                .navigationBarsPadding(),
        ) {
            Box(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("#$tag", color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    Text("${artifacts.size} ${if (artifacts.size == 1) "item" else "items"}", color = c.inkFaint, fontSize = 12.sp)
                }
                Box(Modifier.size(36.dp).clip(CircleShape).clickable(onClick = onClose).semantics { contentDescription = "Close"; role = Role.Button }, contentAlignment = Alignment.Center) {
                    Icon(Phosphor.X, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(16.dp))
                }
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(c.line))
            TaggedList(artifacts, canvas, toasts, today, Modifier)
        }
    }
}

/** Every item using a tag, newest first. Each does here what it does on the canvas. */
@Composable
private fun TaggedList(artifacts: List<TaggedArtifact>, canvas: CanvasModel, toasts: ToastQueue, today: String, modifier: Modifier) {
    val c = Omanote.colors
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val folders by canvas.todoFolders.collectAsState(emptyList())
    // Its own, not the canvas's: the canvas may not be on screen to show them.
    var editing by remember { mutableStateOf<com.iambishistha.omanote.domain.Todo?>(null) }
    var deleting by remember { mutableStateOf<com.iambishistha.omanote.ui.canvas.RecurringDeletePrompt?>(null) }
    LazyColumn(modifier, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        if (artifacts.isEmpty()) item { Text("Nothing uses this tag right now.", Modifier.padding(vertical = 40.dp), color = c.inkFaint, fontSize = 14.sp) }
        // Keyed: a row's open editor belongs to its item, not to its place in a list that can grow.
        items(artifacts, key = { it.key }) { a -> when (a) {
            is TaggedArtifact.TodoItem -> TodoRow(
                a.todo, a.todo.dueDateKey ?: a.todo.createdDateKey, today,
                onToggle = canvas::toggle,
                onOpenEditor = { t -> scope.launch { editing = canvas.todoFor(t.id) } },
                onDelete = { t -> canvas.delete(t, onAsk = { deleting = it }) { title, undo -> toasts.showDeleted("todo", title, undo) } },
            )
            is TaggedArtifact.NoteItem -> CanvasNoteBlock(a.note, edits = canvas.noteEdits, onDelete = { n -> canvas.deleteNote(n) { title, undo -> toasts.showDeleted("note", title, undo) } })
            is TaggedArtifact.EventItem -> CanvasEventBlock(a.event, onSave = canvas::saveEvent, onDelete = { e -> canvas.deleteEvent(e) { title, undo -> toasts.showDeleted("event", title, undo) } })
        } }
    }
    deleting?.let { ask ->
        fun delete(choice: String) { deleting = null; canvas.deleteScope(choice, ask) { title, undo -> toasts.showDeleted("todo", title, undo) } }
        com.iambishistha.omanote.ui.todo.RecurringDeleteDialog(ask.title, onThisDay = { delete("day") }, onThisAndFuture = { delete("future") }, onAll = { delete("all") }, onClose = { deleting = null })
    }
    editing?.let { todo ->
        val clock = com.iambishistha.omanote.ui.components.LocalClock.current
        com.iambishistha.omanote.ui.todo.TodoEditorSheet(
            todo = todo, folders = folders, selectedDateKey = todo.dueDateKey ?: todo.createdDateKey, now = clock.now(), zone = clock.zone,
            onSave = { editing = null; canvas.save(todo.id, it) }, onToggle = { editing = null; canvas.toggle(it) }, onClose = { editing = null },
        )
    }
}

/** A tag in the right panel: the items that use it, under a page's header. */
@Composable
fun TagPanel(tag: String, model: ExploreModel, canvas: CanvasModel, toasts: ToastQueue, onClose: () -> Unit) {
    val c = Omanote.colors
    val state by model.state.collectAsState()
    val today = canvas.state.collectAsState().value.todayKey
    // Every use, whatever Explore's filter is.
    val artifacts = model.artifactsFor(tag.lowercase(), state.copy(usages = state.allUsages))
    com.iambishistha.omanote.ui.folders.FolderPanel(
        "#$tag", icon = null, color = null, menu = emptyList(), onClose = onClose, closeLabel = "Close tag",
        glyph = { Icon(Phosphor.Hash, contentDescription = null, tint = c.inkMuted, modifier = Modifier.size(20.dp)) },
        badge = { if (!state.loading) Text("${artifacts.size} ${if (artifacts.size == 1) "item" else "items"}", color = c.inkFaint, fontSize = 12.sp) },
    ) { m -> TaggedList(artifacts, canvas, toasts, today, m) }
}

@Composable
private fun InfoDialog(onClose: () -> Unit) = com.iambishistha.omanote.ui.theme.OverlayColors { InfoDialogContent(onClose = onClose) }

@Composable
private fun InfoDialogContent(onClose: () -> Unit) {
    val c = Omanote.colors
    com.iambishistha.omanote.ui.components.ODialog(onDismissRequest = onClose) {
        val c = com.iambishistha.omanote.ui.theme.Omanote.colors // the overlay surfaces OPopup/ODialog provide, not the scene ones outside
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(com.iambishistha.omanote.ui.theme.SurfaceRadius)).background(c.surface).padding(24.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.Top) {
                Text("Your tags", Modifier.weight(1f), color = c.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Icon(Phosphor.X, contentDescription = "Close", tint = c.inkFaint, modifier = Modifier.size(16.dp).clickable(onClick = onClose))
            }
            Text("How your hashtags connect.", color = c.inkFaint, fontSize = 12.sp)
            Column(Modifier.padding(top = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                InfoRow("#", "Each #hashtag is a dot", "Every #hashtag you use in a note, todo or event shows up here. Tags used in the same item are joined by a line, so related things sit close together.")
                InfoRow("+", com.iambishistha.omanote.platform.forDevice("Tap a tag", "Click a tag"), "See every note, todo and event that uses it.")
                Text(
                    buildAnnotatedString {
                        withStyle(SpanStyle(color = c.inkMuted, fontWeight = FontWeight.Medium)) { append("Moving around: ") }
                        append(com.iambishistha.omanote.platform.forDevice("Drag a tag to move it, drag the empty space to look around, and pinch to zoom.", "Drag a tag to move it, drag the empty space to look around, and scroll to zoom."))
                    },
                    Modifier.fillMaxWidth().clip(RoundedCornerShape(8.dp)).background(c.surfaceMuted).padding(horizontal = 16.dp, vertical = 12.dp),
                    color = c.inkFaint,
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                )
            }
        }
    }
}

@Composable
private fun InfoRow(mark: String, title: String, body: String) {
    val c = Omanote.colors
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(mark, color = c.inkMuted, fontSize = 16.sp)
        Column {
            Text(title, color = c.ink, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(body, Modifier.padding(top = 2.dp), color = c.inkMuted, fontSize = 14.sp, lineHeight = 22.sp)
        }
    }
}

/** How much one scroll step zooms the tag map on a computer (about 10%). */
private const val WHEEL_ZOOM = 0.1f
