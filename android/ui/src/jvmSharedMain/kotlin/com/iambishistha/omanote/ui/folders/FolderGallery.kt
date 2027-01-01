package com.iambishistha.omanote.ui.folders

import com.iambishistha.omanote.platform.typing
import com.iambishistha.omanote.ui.hints.hintAnchor

import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.layout.layout
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.heightIn
import com.iambishistha.omanote.ui.theme.Motion
import androidx.compose.animation.core.tween
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.shadow
import androidx.compose.animation.animateContentSize
import com.iambishistha.omanote.ui.components.chromeTrack
import com.iambishistha.omanote.ui.theme.frosted
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.PopupProperties
import com.iambishistha.omanote.ui.components.pillEdgeFade
import com.iambishistha.omanote.ui.components.scrollEdgeFade
import com.iambishistha.omanote.ui.components.folderColorStyle
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.placeholder
import com.iambishistha.omanote.ui.theme.fade
import com.iambishistha.omanote.ui.theme.Radius
import com.iambishistha.omanote.ui.todo.MenuItem
import com.iambishistha.omanote.ui.todo.RowAction

/** One entry in a folder card's "…" menu. */
data class FolderMenuEntry(val icon: ImageVector, val label: String, val destructive: Boolean = false, val onClick: () -> Unit)

/** The gallery's sort control: the current key's label, its direction, and the keys to pick from. */
data class GallerySort(val label: String, val descending: Boolean, val options: List<String>, val icons: List<androidx.compose.ui.graphics.vector.ImageVector?> = emptyList(), val onPick: (Int) -> Unit)

/**
 * A module's folders with none open, shared by Todos, Notes and Bookmarks. The toolbar stays put
 * above the scroller, as the web's top bar does, so switching list / gallery never moves it:
 * search on the left; the list / gallery switch and sort on the right (new folders come from typing a new name in the composer). The list is
 * FolderNavGroups of rows; the gallery is FolderGallery.tsx's cards under a soft scroll edge.
 * Pinned folders come first in both.
 */
@Composable
fun <T> FolderGallery(
    pinned: List<T>,
    unpinned: List<T>,
    sort: GallerySort,
    viewMode: FolderViewMode,
    onViewMode: (FolderViewMode) -> Unit,
    search: String? = null,
    onSearch: ((String) -> Unit)? = null,
    searchPlaceholder: String = "",
    /** The folder open in place (by [keyOf]), or null. */
    openKey: Any? = null,
    keyOf: (T) -> Any = { it as Any },
    /** Folds the open folder (its tab, its row, back). */
    onClose: () -> Unit = {},
    /** An open folder's actions, shown beside its row in list view (cards keep their own "⋯"). */
    menuOf: (T) -> List<FolderMenuEntry> = { emptyList() },
    /** What an open folder shows in its lifted card: a scrolling, lazily drawn list, given its size. */
    expanded: (@Composable (T, Modifier) -> Unit)? = null,
    row: @Composable (T) -> Unit,
    card: @Composable (T) -> Unit,
) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val all = pinned + unpinned
    // On a computer with the sidebar showing, an open folder sits beside the list instead of lifting
    // over it (spec 2026-12-02-desktop-sidebar-design.md, "Folders"); a narrow window keeps the phone's lift.
    // Not beside an open page: the screen's card is too narrow for both, so the folder lifts as on a phone.
    val split = expanded != null && com.iambishistha.omanote.ui.shell.LocalSideNavMode.current != com.iambishistha.omanote.ui.shell.SideNavMode.NONE && !com.iambishistha.omanote.ui.shell.LocalPageBeside.current
    // The open folder lifts out of the list into a layer of its own (spec: folders open in place,
    // revised): its card glides from its slot to just under the heading, its body sized to its
    // contents up to the room above the pill, scrolling inside; the list dims behind it. It stays
    // shown while it settles back into its slot after closing.
    var shown by remember { mutableStateOf(openKey) }
    if (openKey != null && openKey != shown) shown = openKey
    val lift = remember { androidx.compose.animation.core.Animatable(if (openKey != null) 1f else 0f) }
    val anchors = remember { HashMap<Any, androidx.compose.ui.layout.LayoutCoordinates>() }
    var frame by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    var from by remember { mutableStateOf(0f) }
    fun slotY(key: Any?): Float? {
        val root = frame?.takeIf { it.isAttached } ?: return null
        val at = key?.let { anchors[it] }?.takeIf { it.isAttached } ?: return null
        return root.localPositionOf(at, androidx.compose.ui.geometry.Offset.Zero).y
    }
    androidx.compose.runtime.LaunchedEffect(openKey, split) {
        if (split) {
            // Beside the list: the list narrows and the folder slides in; closing, the reverse.
            if (openKey != null) lift.animateTo(1f, tween(SPLIT_MS, easing = Motion.EaseOut))
            else if (shown != null) {
                lift.animateTo(0f, tween(SPLIT_MS, easing = Motion.EaseOut))
                shown = null
            }
        } else if (openKey != null) {
            slotY(openKey)?.let { from = it }
            lift.animateTo(1f, tween(FOLD_MS, easing = Motion.EaseOut))
        } else if (shown != null) {
            slotY(shown)?.let { from = it }
            lift.animateTo(0f, tween(FOLD_MS, easing = Motion.EaseOut))
            shown = null
        }
    }
    // The open-folder tip points at the first folder here, and ends when one opens.
    val hints = com.iambishistha.omanote.ui.hints.LocalHints.current
    val firstKey = all.firstOrNull()?.let(keyOf)
    val tipOwner = remember { Any() }
    androidx.compose.runtime.LaunchedEffect(hints, firstKey != null) {
        if (firstKey != null) hints?.offer(com.iambishistha.omanote.ui.hints.HintId.OPEN_FOLDER, tipOwner) else hints?.withdraw(com.iambishistha.omanote.ui.hints.HintId.OPEN_FOLDER, tipOwner)
    }
    androidx.compose.runtime.LaunchedEffect(openKey) { if (openKey != null) hints?.done(com.iambishistha.omanote.ui.hints.HintId.OPEN_FOLDER) }
    androidx.compose.runtime.DisposableEffect(hints) { onDispose { hints?.withdraw(com.iambishistha.omanote.ui.hints.HintId.OPEN_FOLDER, tipOwner) } }
    /** One folder in the list; while it's lifted, its slot stays empty. */
    @Composable
    fun Item(item: T, body: @Composable () -> Unit) {
        val key = keyOf(item)
        val away = key == shown && !split
        // Its empty slot is invisible to screen readers and touch too: the lifted card is the folder.
        Box(Modifier.onGloballyPositioned { anchors[key] = it }.then(if (key == firstKey) Modifier.hintAnchor(com.iambishistha.omanote.ui.hints.HintId.OPEN_FOLDER) else Modifier).graphicsLayer { alpha = if (away) 0f else 1f }.then(if (away) Modifier.clearAndSetSemantics {} else Modifier)) { body() }
    }
    /**
     * The gallery's cards: two to a row where there's room and folders open beside the list (on a
     * phone, or beside an open page, a folder lifts from its slot, so it keeps one column).
     */
    @Composable
    fun Cards(scroll: androidx.compose.foundation.ScrollState, modifier: Modifier) {
        androidx.compose.foundation.layout.BoxWithConstraints(modifier) {
            val perRow = if (split && maxWidth >= TWO_UP_WIDTH) 2 else 1
            Column(
                Modifier.fillMaxSize().pillEdgeFade(scroll).verticalScroll(scroll).padding(horizontal = 16.dp).padding(top = 16.dp, bottom = 96.dp),
                verticalArrangement = Arrangement.spacedBy(24.dp),
            ) {
                for (group in listOf(pinned, unpinned)) if (group.isNotEmpty()) Column(verticalArrangement = Arrangement.spacedBy(20.dp)) {
                    for (row in group.chunked(perRow)) Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        for (item in row) Box(Modifier.weight(1f)) { Item(item) { card(item) } }
                        repeat(perRow - row.size) { androidx.compose.foundation.layout.Spacer(Modifier.weight(1f)) }
                    }
                }
            }
        }
    }
    Box(Modifier.fillMaxSize().onGloballyPositioned { frame = it }) {
    Column(Modifier.fillMaxSize()) {
        // The view switch and sort sit on the section's heading row when there is one.
        val inHeading = com.iambishistha.omanote.ui.shell.HeadingActions { FolderControls(sort, viewMode, onViewMode) }
        if (!inHeading || onSearch != null) FolderToolbar(sort, viewMode, onViewMode, search, onSearch, searchPlaceholder, controls = !inHeading)
        val scroll = rememberScrollState()
        // The folder showing beside the list: the open one, or the one closing until it has gone.
        val opened = if (split) all.firstOrNull { keyOf(it) == shown } else null
        if (opened != null && expanded != null) Box(Modifier.weight(1f).fillMaxWidth()) {
          val gallery = viewMode == FolderViewMode.Gallery
          // From the gallery, its cards fade out as the list of rows fades in (and back on closing),
          // so neither view swaps for the other at once.
          if (gallery && lift.value < 1f) Cards(scroll, Modifier.fillMaxSize().graphicsLayer { alpha = 1f - lift.value }.clearAndSetSemantics {})
          androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize().padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = SPLIT_BOTTOM)) {
            val t = lift.value
            val listWidth = androidx.compose.ui.unit.lerp(maxWidth, SPLIT_LIST, t)
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(16.dp * t)) {
                Column(Modifier.width(listWidth).fillMaxHeight().graphicsLayer { if (gallery) alpha = t }.pillEdgeFade(scroll).verticalScroll(scroll).semantics { contentDescription = "Folders" }) {
                    @Composable
                    fun Pick(item: T) {
                        val here = keyOf(item) == openKey
                        Box(Modifier.clip(RoundedCornerShape(Radius.md)).background(if (here) com.iambishistha.omanote.ui.theme.selectedRowFill() else Color.Transparent).semantics { selected = here }) { row(item) }
                    }
                    if (pinned.isNotEmpty()) {
                        FolderSectionLabel("Pinned")
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { for (item in pinned) Pick(item) }
                        if (unpinned.isNotEmpty()) FolderGroupRule()
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) { for (item in unpinned) Pick(item) }
                }
                // Switching folders swaps what the card holds in place: the card itself never fades
                // (a crossfade showed the scene through both halves, a flash).
                if (t > 0f) OpenFolderPane(opened, menuOf(opened), onClose, row, expanded, Modifier.weight(1f).fillMaxSize().graphicsLayer { alpha = t; translationX = (1f - t) * 48.dp.toPx() })
            }
          }
        } else if (viewMode == FolderViewMode.List) {
            Column(Modifier.weight(1f).fillMaxWidth().pillEdgeFade(scroll).verticalScroll(scroll).padding(horizontal = 16.dp).padding(top = 16.dp, bottom = 96.dp)) {
                if (pinned.isNotEmpty()) {
                    FolderSectionLabel("Pinned")
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { for (item in pinned) Item(item) { row(item) } }
                    if (unpinned.isNotEmpty()) FolderGroupRule()
                }
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) { for (item in unpinned) Item(item) { row(item) } }
            }
        } else {
            Cards(scroll, Modifier.weight(1f).fillMaxWidth())
        }
    }
    if (expanded != null && !split) {
        val gallery = frame
        // The layer reads `shown` itself, so the frame the folder settles back into its slot is the
        // frame it leaves this layer: never both drawn, never neither.
        val layer: @Composable () -> Unit = layer@{
            val lifted = all.firstOrNull { keyOf(it) == shown } ?: return@layer
            val t = lift.value
            // The whole screen dims a little (bars too); a tap there closes the folder.
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer { alpha = t }
                    // Over the frosted screen a light dim is enough; without blur (before Android 12) a deeper one.
                    .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) 0.2f else 0.35f))
                    .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null, onClick = onClose),
            )
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxSize()) {
                var here by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
                // Where the gallery starts on this layer: the card's positions are the gallery's.
                val shift = run {
                    val me = here?.takeIf { it.isAttached }
                    val g = gallery?.takeIf { it.isAttached }
                    if (me != null && g != null) me.localPositionOf(g, androidx.compose.ui.geometry.Offset.Zero).y else 0f
                }
                // The open folder takes the screen: from just under the status bar (over the section's
                // heading) down to 16dp above the add pill (the same gap as at its sides), or above the
                // keyboard while typing in it.
                val statusTop = androidx.compose.foundation.layout.WindowInsets.statusBars.getTop(density)
                val navBottom = androidx.compose.foundation.layout.WindowInsets.navigationBars.getBottom(density)
                val imeBottom = androidx.compose.foundation.layout.WindowInsets.ime.getBottom(density)
                val gap = liftTop()
                val top = statusTop + with(density) { gap.toPx() } - shift
                val below = maxOf(with(density) { navBottom.toDp() } + PILL_TOP + 16.dp, with(density) { imeBottom.toDp() } + 8.dp)
                val room = (maxHeight - with(density) { statusTop.toDp() } - gap - TAB_HEIGHT - below).coerceAtLeast(120.dp)
                val listEnd = 16.dp
                Box(Modifier.fillMaxSize().onGloballyPositioned { here = it })
                Box(
                    Modifier
                        .offset { IntOffset(0, (shift + from + (top - from) * t).toInt()) }
                        .padding(horizontal = 16.dp)
                        .pointerInput(Unit) { detectTapGestures { } },
                ) {
                    val open = openKey == shown
                    val slot = OpenFolderSlot(open, { m -> expanded(lifted, m) }, onClose, room, t)
                    androidx.compose.runtime.CompositionLocalProvider(LocalOpenFolder provides slot, LocalLiftedListEnd provides listEnd) {
                        if (viewMode == FolderViewMode.List) LiftedRow(slot, menuOf(lifted)) { row(lifted) } else card(lifted)
                    }
                }
            }
        }
        // Drawn by the shell over the whole screen; on its own (tests), right here. The screen behind
        // unfrosts the moment the folder starts folding back, not after it lands.
        if (!com.iambishistha.omanote.ui.shell.ShellOverlay(shown != null, layer, frosted = openKey != null)) layer()
    }
    }
}

/**
 * The open folder beside the list (desktop): its row as the header (a click folds it), its actions
 * and a close button at the header's end, then its contents filling the rest.
 */
@Composable
private fun <T> OpenFolderPane(item: T, menu: List<FolderMenuEntry>, onClose: () -> Unit, row: @Composable (T) -> Unit, expanded: @Composable (T, Modifier) -> Unit, modifier: Modifier) {
    val shape = RoundedCornerShape(com.iambishistha.omanote.ui.theme.SurfaceRadius)
    Column(modifier.clip(shape).background(paneFill()).semantics { contentDescription = "Open folder" }) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 4.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) {
                androidx.compose.runtime.CompositionLocalProvider(LocalOpenFolder provides OpenFolderSlot(true, null, onClose, 0.dp)) { row(item) }
            }
            for (entry in menu) FolderAction(entry)
            FolderAction(FolderMenuEntry(Phosphor.X, "Close folder", onClick = onClose))
        }
        androidx.compose.runtime.CompositionLocalProvider(LocalLiftedListEnd provides 24.dp) { expanded(item, Modifier.fillMaxWidth().weight(1f)) }
    }
}

/** One of an open folder's actions at its header's end: an icon, named in a tip; Delete reddens on hover. */
@Composable
private fun FolderAction(entry: FolderMenuEntry) {
    val c = Omanote.colors
    val hover = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    Box(
        Modifier.size(32.dp).clip(CircleShape).hoverable(hover)
            .clickable(interactionSource = hover, indication = androidx.compose.foundation.LocalIndication.current, role = androidx.compose.ui.semantics.Role.Button, onClick = entry.onClick)
            .semantics { contentDescription = entry.label },
        contentAlignment = Alignment.Center,
    ) {
        Icon(entry.icon, contentDescription = null, tint = if (entry.destructive && hovered) c.dangerInk else c.inkMuted, modifier = Modifier.size(16.dp))
        com.iambishistha.omanote.ui.components.HoverTip(entry.label, hovered)
    }
}

@Composable
private fun FolderToolbar(
    sort: GallerySort,
    viewMode: FolderViewMode,
    onViewMode: (FolderViewMode) -> Unit,
    search: String?,
    onSearch: ((String) -> Unit)?,
    searchPlaceholder: String,
    controls: Boolean = true,
) {
    val c = Omanote.colors
    val field = RoundedCornerShape(Radius.md)
    Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (onSearch != null) {
            Row(
                Modifier.weight(1f).height(32.dp * com.iambishistha.omanote.ui.components.fontGrowth()).clip(field).background(c.surface).border(1.dp, c.line, field).padding(horizontal = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(Phosphor.MagnifyingGlass, contentDescription = null, tint = c.inkFaint, modifier = Modifier.size(14.dp))
                Box(Modifier.weight(1f)) {
                    BasicTextField(
                        value = search.orEmpty(),
                        onValueChange = onSearch,
                        singleLine = true,
                        textStyle = TextStyle(color = c.ink, fontSize = 13.sp, fontFamily = androidx.compose.material3.MaterialTheme.typography.bodyLarge.fontFamily),
                        cursorBrush = SolidColor(c.ink),
                        modifier = Modifier.typing().fillMaxWidth().semantics { contentDescription = searchPlaceholder },
                    )
                    if (search.isNullOrEmpty()) Text(searchPlaceholder, color = c.placeholder, fontSize = 13.sp)
                }
            }
        } else {
            Box(Modifier.weight(1f))
        }
        if (controls) FolderControls(sort, viewMode, onViewMode)
    }
}

/**
 * One button for how the folders show: a drawer with the view (list or gallery) and the sort order,
 * each with its icon and the current choice checked. The button matches search and the avatar
 * beside it (a 40dp disc in a 48dp target).
 */
@Composable
private fun FolderControls(sort: GallerySort, viewMode: FolderViewMode, onViewMode: (FolderViewMode) -> Unit) {
    val c = Omanote.colors
    var open by remember { mutableStateOf(false) }
    Box(
        Modifier.size(48.dp).clip(CircleShape).clickable { open = true }
            .semantics { contentDescription = "View and sort: ${if (viewMode == FolderViewMode.List) "list" else "gallery"}, ${sort.label}" },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.size(40.dp).border(1.dp, c.line, CircleShape), contentAlignment = Alignment.Center) {
            Icon(Phosphor.SlidersHorizontal, contentDescription = null, tint = c.inkMuted, modifier = Modifier.size(18.dp))
        }
    }
    if (open) {
        com.iambishistha.omanote.ui.components.SectionedMenuDrawer(
            "View and sort",
            listOf(
                com.iambishistha.omanote.ui.components.DrawerSection("View", listOf(
                    com.iambishistha.omanote.ui.components.DrawerItem("List", Phosphor.Rows, selected = viewMode == FolderViewMode.List) { onViewMode(FolderViewMode.List) },
                    com.iambishistha.omanote.ui.components.DrawerItem("Gallery", Phosphor.SquaresFour, selected = viewMode == FolderViewMode.Gallery) { onViewMode(FolderViewMode.Gallery) },
                )),
                com.iambishistha.omanote.ui.components.DrawerSection("Sort", sort.options.mapIndexed { i, label ->
                    com.iambishistha.omanote.ui.components.DrawerItem(label, sort.icons.getOrNull(i), selected = label == sort.label) { sort.onPick(i) }
                }),
            ),
            onDismiss = { open = false },
        )
    }
}

/**
 * FolderGalleryCard's frame: the folder tab (icon, name, [badge]) with the "…" menu beside it,
 * over a fixed-height body the module fills (preview rows and the footer line).
 */
@Composable
fun FolderGalleryCard(
    name: String,
    icon: String?,
    color: String?,
    menu: List<FolderMenuEntry>,
    onOpen: () -> Unit,
    /** A todo folder's open count (TodoProgressBadge); notes and bookmark folders have none. */
    badge: @Composable () -> Unit = {},
    body: @Composable ColumnScope.() -> Unit,
) {
    val c = Omanote.colors
    val base = com.iambishistha.omanote.ui.theme.LocalBaseColors.current
    // Solid: the tab and body don't let the scene through (base colours, not the scene's glass).
    val style = folderColorStyle(base, color)
    // Lifted (open, or settling back): everything follows the glide's progress [t], so at 0 the
    // card is exactly the one in its slot and the hand-over can't be seen.
    val slot = LocalOpenFolder.current
    val open = slot?.open == true
    val t = slot?.lift ?: 0f
    val rule = folderRuleFill(base, color)
    val frost = folderCardFrost(base)
    val bodyShape = RoundedCornerShape(topEnd = com.iambishistha.omanote.ui.theme.SurfaceRadius, bottomStart = com.iambishistha.omanote.ui.theme.SurfaceRadius, bottomEnd = com.iambishistha.omanote.ui.theme.SurfaceRadius)
    Column {
        Row(verticalAlignment = Alignment.Bottom) {
            Row(
                Modifier
                    .clip(RoundedCornerShape(topStart = com.iambishistha.omanote.ui.theme.SurfaceRadius, topEnd = com.iambishistha.omanote.ui.theme.SurfaceRadius))
                    // A coloured tab a shade deeper than the raw tint, so it sits as quietly as a plain one.
                    // See-through over a scene at rest; solid once lifted over the dim.
                    .background(androidx.compose.ui.graphics.lerp(folderTabFill(base, color), folderTabColor(base, color), t))
                    .clickable(onClickLabel = if (open) "Fold $name" else "Open $name") { if (open) slot?.close?.invoke() else onOpen() }
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                com.iambishistha.omanote.ui.components.FolderGlyph(icon, color, size = 16.dp, open = open)
                Text(name, color = style?.ink ?: c.inkMuted, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                badge()
            }
            Box(Modifier.weight(1f))
            FolderMenuButton(name, menu, solid = slot != null)
            if (slot != null) Box(Modifier.graphicsLayer { alpha = t }) { CloseFolder(slot.close, solid = true) }
        }
        if (slot == null) {
            // A frosted card under the tab, its top edge a rule in the tab's colour.
            Column(
                Modifier
                    .fillMaxWidth()
                    .height(CARD_BODY)
                    .clip(bodyShape)
                    .background(frost)
                    .folderTopBorder(rule)
                    .clickable(remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = com.iambishistha.omanote.ui.theme.FocusRing, onClick = onOpen)
                    .padding(BODY_PADDING),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) { body() }
        } else {
            // The folder's own list fades in over the preview while the body grows from the
            // preview's height to the list's (as tall as its contents, up to the room there is).
            androidx.compose.ui.layout.Layout(
                content = {
                    Box(Modifier.graphicsLayer { alpha = t }) { slot.content?.invoke(Modifier.fillMaxWidth().height(slot.maxBody)) }
                    if (!open || t < 1f) {
                        Column(
                            Modifier.fillMaxWidth().height(CARD_BODY).padding(BODY_PADDING).graphicsLayer { alpha = 1f - t }.clearAndSetSemantics {},
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) { body() }
                    }
                },
                // Lifting, the frosted card turns solid and gains a shadow over the dimmed page; at
                // rest it's exactly the card in its slot.
                modifier = Modifier
                    .fillMaxWidth()
                    .shadow(10.dp * t, bodyShape, ambientColor = c.ink.copy(alpha = 0.14f), spotColor = c.ink.copy(alpha = 0.18f))
                    .clip(bodyShape)
                    .background(androidx.compose.ui.graphics.lerp(frost, cardBody(base), t))
                    .folderTopBorder(rule, shade = 1f - t),
            ) { parts, cs ->
                val loose = cs.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity)
                val list = parts[0].measure(loose)
                val preview = parts.getOrNull(1)?.measure(loose)
                val closed = CARD_BODY.roundToPx()
                val h = (closed + (list.height - closed) * t).toInt().coerceAtLeast(0)
                layout(cs.maxWidth, h) {
                    list.place(0, 0)
                    preview?.place(0, 0)
                }
            }
        }
    }
}

/**
 * A lifted folder in list view keeps its row exactly as it looks in the list: a solid surface
 * fades in around it, its "⋯" and ✕ appear at its end, and the folder's list unfolds beneath it.
 */
@Composable
private fun LiftedRow(slot: OpenFolderSlot, menu: List<FolderMenuEntry>, row: @Composable () -> Unit) {
    val c = Omanote.colors
    val base = com.iambishistha.omanote.ui.theme.LocalBaseColors.current
    val t = slot.lift
    val shape = RoundedCornerShape(com.iambishistha.omanote.ui.theme.SurfaceRadius)
    Column(
        Modifier
            .fillMaxWidth()
            .shadow(10.dp * t, shape, ambientColor = c.ink.copy(alpha = 0.10f), spotColor = c.ink.copy(alpha = 0.10f))
            .clip(shape)
            .background(cardBody(base).let { it.copy(alpha = it.alpha * t) }),
    ) {
        Box(Modifier.fillMaxWidth()) {
            // The name makes way for the buttons as they fade in.
            Box(Modifier.padding(end = ((if (menu.isEmpty()) 36.dp else 68.dp) * t).coerceAtLeast(0.dp))) { row() }
            if (slot.open) {
                Row(Modifier.align(Alignment.CenterEnd).padding(end = 4.dp).graphicsLayer { alpha = t }) {
                    FolderMenuButton("", menu)
                    CloseFolder(slot.close)
                }
            }
        }
        Box(
            Modifier
                .graphicsLayer { alpha = t }
                .revealHeight(t)
                .clipToBounds(),
        ) { slot.content?.invoke(Modifier.fillMaxWidth().height(slot.maxBody - 8.dp)) }
    }
}

/** Lays its child out at [t] of its full height (the rest clipped). */
private fun Modifier.revealHeight(t: Float): Modifier = this.then(
    Modifier.layout { m, cs ->
        val p = m.measure(cs.copy(minHeight = 0, maxHeight = androidx.compose.ui.unit.Constraints.Infinity))
        layout(p.width, (p.height * t).toInt()) { p.place(0, 0) }
    },
)

/** An open folder's ✕, last in its header as in the side panel. [solid]: over the dim (a gallery card), as its "⋯" is. */
@Composable
private fun CloseFolder(onClose: () -> Unit, solid: Boolean = false) {
    val base = com.iambishistha.omanote.ui.theme.LocalBaseColors.current
    when {
        // A little apart from Delete, so one isn't hit for the other.
        com.iambishistha.omanote.platform.isDesktop -> Box(if (solid) Modifier.padding(start = 8.dp, bottom = 4.dp) else Modifier) { FolderAction(FolderMenuEntry(Phosphor.X, "Close folder", onClick = onClose)) }
        else -> Box((if (solid) Modifier.padding(start = 8.dp, bottom = 4.dp).shadow(2.dp, CircleShape).clip(CircleShape).background(cardBody(base)) else Modifier)) { RowAction(Phosphor.X, "Close folder", onClose) }
    }
}

/** A folder's "⋯" and its menu (rename, icon, pin, delete). */
@Composable
private fun FolderMenuButton(name: String, menu: List<FolderMenuEntry>, solid: Boolean = false) {
    if (menu.isEmpty()) return
    // An open folder on a computer: its actions as buttons in the header, not behind "⋯".
    if (solid && com.iambishistha.omanote.platform.isDesktop) {
        Row(Modifier.padding(bottom = 4.dp)) { for (entry in menu) FolderAction(entry) }
        return
    }
    var menuOpen by remember { mutableStateOf(false) }
    // Over the dim (an open folder), the "⋯" sits on a solid disc so it reads.
    val base = com.iambishistha.omanote.ui.theme.LocalBaseColors.current
    // While its menu is open the button shows pressed: a filled disc behind the dots.
    Box(
        (if (solid) Modifier.padding(bottom = 4.dp).shadow(2.dp, CircleShape) else Modifier)
            .clip(CircleShape)
            .background(if (menuOpen) base.surfaceMuted else if (solid) cardBody(base) else androidx.compose.ui.graphics.Color.Transparent),
    ) {
        RowAction(Phosphor.DotsThree, if (name.isEmpty()) "Folder actions" else "Folder actions for $name") { menuOpen = true }
        if (menuOpen) {
            com.iambishistha.omanote.ui.components.MenuDrawer(
                name.ifEmpty { "Folder actions" },
                menu.map { com.iambishistha.omanote.ui.components.DrawerItem(it.label, it.icon, it.destructive, onClick = it.onClick) },
                onDismiss = { menuOpen = false },
            )
        }
    }
}


/** How long a folder takes to open or fold in place. */
internal const val FOLD_MS = 420

/** A folder card's resting shadow (it has no border: the shadow is its edge). */

/** How far a coloured tab's tint is deepened toward its ink. */
private const val TAB_DEEPEN = 0.12f

/** How far a coloured tab is pulled towards grey: the folder colours read muted, not bright. */
private const val TAB_DESATURATE = 0.4f

/** A plain folder's tab: the muted surface 4% towards ink (darker in light mode, lighter in dark), so it doesn't read faded. */
private const val NEUTRAL_TAB_DIM = 0.04f

/** A folder card's body: the raised surface a shade down, so it doesn't read washed out on the page. */
/** A folder's tab (and the canvas's rule under it): a coloured folder's tint a shade deeper, or the plain muted surface. */
internal fun folderTabColor(colors: com.iambishistha.omanote.ui.theme.OmanoteColors, color: String?): androidx.compose.ui.graphics.Color =
    folderColorStyle(colors, color)?.let { desaturate(androidx.compose.ui.graphics.lerp(it.surface, it.ink, TAB_DEEPEN), TAB_DESATURATE) }
        ?: androidx.compose.ui.graphics.lerp(colors.surfaceMuted, colors.ink, NEUTRAL_TAB_DIM)

/**
 * A folder's rule, quiet: a coloured folder's own deep colour (its name's ink, a little muted) at low
 * opacity, so it keeps the folder's hue; a plain folder a faint ink (dark on light, light on dark). Being see-through, it sits the
 * same on the plain page and over a background scene.
 */
internal fun folderRuleColor(colors: com.iambishistha.omanote.ui.theme.OmanoteColors, color: String?): androidx.compose.ui.graphics.Color =
    folderColorStyle(colors, color)?.let { desaturate(it.ink, TAB_DESATURATE / 2).copy(alpha = 0.22f) }
        ?: colors.ink.copy(alpha = if (colors.ink.luminance() > 0.5f) 0.14f else 0.08f)

@androidx.compose.runtime.Composable
internal fun folderRuleFill(colors: com.iambishistha.omanote.ui.theme.OmanoteColors, color: String?): androidx.compose.ui.graphics.Color = folderRuleColor(colors, color)

/** [c] moved [amount] of the way to its own grey (same luminance). */
private fun desaturate(c: androidx.compose.ui.graphics.Color, amount: Float): androidx.compose.ui.graphics.Color {
    val l = 0.299f * c.red + 0.587f * c.green + 0.114f * c.blue
    return androidx.compose.ui.graphics.Color(c.red + (l - c.red) * amount, c.green + (l - c.green) * amount, c.blue + (l - c.blue) * amount, c.alpha)
}

/** A folder body's top edge: a 1.5dp rule in [tab] ([shade] fades it: an open folder has none). */
internal fun Modifier.folderTopBorder(tab: androidx.compose.ui.graphics.Color, shade: Float = 1f): Modifier = drawBehind {
    if (shade > 0f) drawRect(tab.copy(alpha = tab.alpha * shade), size = androidx.compose.ui.geometry.Size(size.width, 1.5.dp.toPx()))
}

/**
 * A folder's tab and rule as drawn here: on the plain page, [folderTabColor] (solid). Over a
 * background scene, see-through, so the picture shows through the way a multiply blend would: a
 * plain folder is black at 6% (exactly a multiply by a 94% grey), a coloured one its tab colour at
 * 60%. A real blend mode isn't used because lists draw in their own layer (for the edge fade),
 * where it would blend with nothing.
 */
@androidx.compose.runtime.Composable
internal fun folderTabFill(colors: com.iambishistha.omanote.ui.theme.OmanoteColors, color: String?): androidx.compose.ui.graphics.Color {
    val solid = folderTabColor(colors, color)
    if (!com.iambishistha.omanote.ui.theme.LocalSceneOn.current) return solid
    return if (com.iambishistha.omanote.domain.isFolderColor(color)) solid.copy(alpha = 0.6f) else colors.ink.copy(alpha = if (colors.ink.luminance() > 0.5f) 0.10f else 0.06f)
}

/** Rows under a bordered folder: level with its tab, a little below the rule. */
private val BODY_PADDING = androidx.compose.foundation.layout.PaddingValues(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 8.dp)

/**
 * A gallery folder's card: frosted over a scene (white in light, a lift of the ink in dark, the
 * picture showing through), a faint wash of the page's own grey without one.
 */
@Composable
internal fun folderCardFrost(base: com.iambishistha.omanote.ui.theme.OmanoteColors): Color = when {
    !com.iambishistha.omanote.ui.theme.LocalSceneOn.current -> base.surfaceMuted.copy(alpha = 0.6f)
    com.iambishistha.omanote.ui.theme.LocalDarkTheme.current -> base.ink.copy(alpha = 0.07f)
    else -> base.surface.copy(alpha = 0.55f)
}

/**
 * The card beside a list on a computer (an open folder, a Settings group). Only the painting is
 * behind it, so over a scene it's frosted as every other card is; [cardBody]'s grey looked like a
 * hole in the picture. Without a scene it keeps that grey, which sets it off the white page.
 */
@Composable
internal fun paneFill(): Color =
    if (com.iambishistha.omanote.ui.theme.LocalSceneOn.current) Omanote.colors.surfaceRaised else cardBody(com.iambishistha.omanote.ui.theme.LocalBaseColors.current)

/** A folder lifted over the page: solid, as other cards are behind it. */
internal fun cardBody(base: com.iambishistha.omanote.ui.theme.OmanoteColors) =
    androidx.compose.ui.graphics.lerp(base.surfaceRaised, androidx.compose.ui.graphics.Color.Black, CARD_BODY_DIM)

private const val CARD_BODY_DIM = 0.035f

/** A folder card's body height in the gallery. */
private val CARD_BODY = 160.dp

/** A lifted folder: whether it's open, its list (given its size), how to close it, the most its body may grow, and how far it has lifted (0 in its slot, 1 at the top). */
class OpenFolderSlot(val open: Boolean, val content: (@Composable (Modifier) -> Unit)?, val close: () -> Unit, val maxBody: Dp, val lift: Float = 1f)

val LocalOpenFolder = androidx.compose.runtime.compositionLocalOf<OpenFolderSlot?> { null }

/** Desktop split: the folder list's width, and the room kept clear of the add pill below. */
internal val SPLIT_LIST = 280.dp

/** The gallery's width from which its cards sit two to a row. */
private val TWO_UP_WIDTH = 600.dp
private val SPLIT_BOTTOM = 76.dp

/** How long the list takes to make room for an open folder beside it (and give it back). */
private const val SPLIT_MS = 320


/** The folder card's tab, above its body. */
private val TAB_HEIGHT = 40.dp

/** How much room an open folder's list leaves after its last item: clear of the add pill floating over it. */
val LocalLiftedListEnd = androidx.compose.runtime.compositionLocalOf { 16.dp }

/** How far the add pill's top sits above the navigation bar (12dp margin, 48dp pill). */
internal val PILL_TOP = 60.dp

