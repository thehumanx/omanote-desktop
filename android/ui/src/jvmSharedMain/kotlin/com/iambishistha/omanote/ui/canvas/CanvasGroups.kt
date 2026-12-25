package com.iambishistha.omanote.ui.canvas

import com.iambishistha.omanote.ui.hints.hintAnchor

import com.iambishistha.omanote.ui.folders.folderTopBorder

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.domain.DayGroup
import com.iambishistha.omanote.domain.FeedItem
import com.iambishistha.omanote.domain.FolderTarget
import com.iambishistha.omanote.ui.folders.LocalFolderAnchors
import com.iambishistha.omanote.ui.folders.folderAnchor
import com.iambishistha.omanote.ui.components.folderColorStyle
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.Radius

/**
 * One entry of the canvas's lazy day feed. CanvasDayArtifacts' groups, flattened so the list draws
 * only what's on screen: a folder's artifacts hang off its tab and one rule ([FolderTab], then a
 * [FolderRow] each); a run of pages is a column of cards; everything else stands alone; a dotted
 * [KindRule] marks where the kind changes (a folder needs none: its tab and rule mark its start).
 */
sealed interface FeedRow {
    val key: Any
    /** The artifact this row draws, for bringing a search result into view. */
    val itemId: String? get() = null
    val contentType: Any

    data class KindRule(override val key: Any) : FeedRow { override val contentType: Any get() = "kind-rule" }
    data class FolderTab(val group: DayGroup.Folder, val tip: Boolean) : FeedRow {
        // Its folderKey, not its name: a todo folder and a bookmark folder can both be "Others".
        override val key: Any get() = "folder-" + group.folderKey
        override val contentType: Any get() = "folder-tab"
    }
    data class FolderRow(val group: DayGroup.Folder, val item: FeedItem, val last: Boolean) : FeedRow {
        override val key: Any get() = item.id
        override val itemId: String get() = item.id
        override val contentType: Any get() = item::class
    }
    data class PageInRun(val item: FeedItem.PageItem, val first: Boolean, val last: Boolean) : FeedRow {
        override val key: Any get() = item.id
        override val itemId: String get() = item.id
        override val contentType: Any get() = "page-card"
    }
    data class Single(val item: FeedItem) : FeedRow {
        override val key: Any get() = item.id
        override val itemId: String get() = item.id
        override val contentType: Any get() = item::class
    }
}

/** The day's [groups] as the lazy feed's rows, in order. */
fun feedRows(groups: List<DayGroup>): List<FeedRow> {
    val tipFolder = com.iambishistha.omanote.ui.hints.folderHintTarget(groups)
    val rows = ArrayList<FeedRow>(groups.size + 8)
    for ((index, group) in groups.withIndex()) {
        if (index > 0 && group !is DayGroup.Folder && kindOf(group) != kindOf(groups[index - 1])) rows += FeedRow.KindRule("rule-" + groupKey(group))
        when (group) {
            is DayGroup.Folder -> {
                rows += FeedRow.FolderTab(group, tip = group.folderKey == tipFolder)
                group.items.forEachIndexed { i, item -> rows += FeedRow.FolderRow(group, item, last = i == group.items.lastIndex) }
            }
            is DayGroup.PageRun -> group.items.forEachIndexed { i, item -> rows += FeedRow.PageInRun(item, first = i == 0, last = i == group.items.lastIndex) }
            is DayGroup.Single -> rows += FeedRow.Single(group.item)
        }
    }
    return rows
}

/**
 * Draws one [FeedRow]. `row` draws one artifact; [editing] holds, per folder, the artifacts being
 * edited in it (its glyph shows open while any is).
 */
@Composable
fun FeedRowContent(
    row: FeedRow,
    editing: androidx.compose.runtime.snapshots.SnapshotStateMap<String, Set<String>>,
    onOpenFolder: (FolderTarget) -> Unit,
    page: @Composable (FeedItem.PageItem) -> Unit,
    artifact: @Composable (FeedItem, onEditingChange: (Boolean) -> Unit) -> Unit,
) {
    when (row) {
        is FeedRow.KindRule -> DottedRule(Modifier.padding(vertical = 6.dp).then(Modifier.testTag("kind-rule")))
        is FeedRow.FolderTab -> FolderTab(row.group, onOpenFolder, open = editing[row.group.folderKey].orEmpty().isNotEmpty(), tip = row.tip)
        is FeedRow.FolderRow -> {
            val label = row.group.folderKey
            Box(Modifier.padding(top = FOLDER_ROW_GAP, bottom = FOLDER_ROW_GAP + if (row.last) FOLDER_END else 0.dp)) {
                artifact(row.item) { isEditing ->
                    val now = editing[label].orEmpty()
                    editing[label] = if (isEditing) now + row.item.id else now - row.item.id
                }
            }
        }
        is FeedRow.PageInRun -> Box(Modifier.padding(top = if (row.first) PAGE_RUN_PAD else PAGE_GAP, bottom = if (row.last) PAGE_RUN_PAD else 0.dp)) { page(row.item) }
        // Cards, as far apart as a run of page cards.
        is FeedRow.Single -> Box(Modifier.padding(vertical = if (row.item is FeedItem.FileSendItem) PAGE_GAP / 2 else ROW_GAP)) { artifact(row.item) {} }
    }
}

/** Settings → Canvas → Folder names: off, a folder's tab and rule give way to a gap. */
val LocalShowFolderTitles = androidx.compose.runtime.staticCompositionLocalOf { true }

/** A folder's tab and the rule under it, in its colour (the web's canvas folder group); its rows follow. */
@Composable
private fun FolderTab(group: DayGroup.Folder, onOpenFolder: (FolderTarget) -> Unit, open: Boolean, tip: Boolean) {
    if (!LocalShowFolderTitles.current) {
        Box(Modifier.fillMaxWidth().height(12.dp).testTag("folder-gap"))
        return
    }
    val hints = com.iambishistha.omanote.ui.hints.LocalHints.current
    val c = Omanote.colors
    val style = folderColorStyle(c, group.color)
    val rule = com.iambishistha.omanote.ui.folders.folderRuleFill(c, group.color)
    Column(Modifier.padding(top = 12.dp)) {
        val target = group.target
        Row(
            Modifier
                .then(if (target != null) Modifier.folderAnchor(target, LocalFolderAnchors.current) else Modifier)
                .then(if (tip) Modifier.hintAnchor(com.iambishistha.omanote.ui.hints.HintId.OPEN_FOLDER) else Modifier)
                .clip(RoundedCornerShape(topStart = com.iambishistha.omanote.ui.theme.SurfaceRadius, topEnd = com.iambishistha.omanote.ui.theme.SurfaceRadius))
                .background(com.iambishistha.omanote.ui.folders.folderTabFill(c, group.color))
                .then(if (target != null) Modifier.semantics { contentDescription = "Open ${group.label}" }.clickable { hints?.done(com.iambishistha.omanote.ui.hints.HintId.OPEN_FOLDER); onOpenFolder(target) } else Modifier)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            com.iambishistha.omanote.ui.components.FolderGlyph(group.icon, group.color, size = 16.dp, open = open, tint = c.inkFaint)
            Text(group.label, color = style?.ink ?: c.inkFaint, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        // The rule in the tab's colour, then the space the rows started below it.
        Box(Modifier.fillMaxWidth().height(1.5.dp).folderTopBorder(rule))
    }
}

/** The space above a run of page cards and below it, and between two of its cards. */
private val PAGE_RUN_PAD = 8.dp
private val PAGE_GAP = 12.dp

/** The space under a folder's last row. */
private val FOLDER_END = 4.dp

/** Half the space between two canvas rows of one kind. */
private val ROW_GAP = 3.dp

/** Half the space between two rows in one folder: closer still, the folder's tab and rule hold them together. */
private val FOLDER_ROW_GAP = 1.dp

/** What a group holds, for the rule between kinds: todos, notes, bookmarks, events or pages. */
private fun kindOf(group: DayGroup): kotlin.reflect.KClass<out FeedItem>? = when (group) {
    is DayGroup.Folder -> group.items.firstOrNull()?.let { it::class }
    is DayGroup.PageRun -> FeedItem.PageItem::class
    is DayGroup.Single -> group.item::class
}

private fun groupKey(group: DayGroup): Any = when (group) {
    is DayGroup.Folder -> "folder-" + group.folderKey
    is DayGroup.PageRun -> "pages-" + group.items.first().id
    is DayGroup.Single -> group.item.id
}

/** The dotted hairline between todo rows (the canvas's overdues, a todo folder's card and its open list). */
@Composable
fun DottedRule(modifier: Modifier = Modifier) {
    // Between the hairline and the strong line: there, but quiet.
    val color = androidx.compose.ui.graphics.lerp(Omanote.colors.line, Omanote.colors.lineStrong, 0.15f)
    androidx.compose.foundation.Canvas(modifier.fillMaxWidth().height(1.dp)) {
        drawLine(
            color,
            androidx.compose.ui.geometry.Offset(0f, size.height / 2),
            androidx.compose.ui.geometry.Offset(size.width, size.height / 2),
            strokeWidth = 1.dp.toPx(),
            pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(2.dp.toPx(), 3.dp.toPx())),
        )
    }
}

/** A day-feed page card (PageCard): hide, pin and delete, tap to open. */
@Composable
fun DayPageCard(item: FeedItem.PageItem, onOpen: () -> Unit, onToggleHidden: () -> Unit, onTogglePin: () -> Unit, onDelete: () -> Unit) =
    com.iambishistha.omanote.ui.pages.PageCard(item.page, onOpen, onToggleHidden, onTogglePin, onDelete, tag = "page-card")
