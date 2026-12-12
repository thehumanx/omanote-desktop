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
 * CanvasDayArtifacts' groups: a folder's artifacts hang off its tab and one rule; a run of
 * pages is a column of cards; everything else stands alone. `row` draws one artifact.
 */
@Composable
fun CanvasGroups(
    groups: List<DayGroup>,
    onOpenFolder: (FolderTarget) -> Unit,
    page: @Composable (FeedItem.PageItem) -> Unit,
    row: @Composable (FeedItem, onEditingChange: (Boolean) -> Unit) -> Unit,
) {
    // Rows of one kind sit close together; a dotted rule marks where the kind changes. A folder
    // needs none: its tab and rule already mark its start.
    val tipFolder = com.iambishistha.omanote.ui.hints.folderHintTarget(groups)
    Column {
        for ((index, group) in groups.withIndex()) key(groupKey(group)) {
            if (index > 0 && group !is DayGroup.Folder && kindOf(group) != kindOf(groups[index - 1])) {
                DottedRule(Modifier.padding(vertical = 6.dp).then(Modifier.testTag("kind-rule")))
            }
            when (group) {
                is DayGroup.Folder -> FolderGroup(group, onOpenFolder, row, tip = group.folderKey == tipFolder)
                is DayGroup.PageRun -> Column(Modifier.padding(vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) { for (item in group.items) key(item.id) { page(item) } }
                is DayGroup.Single -> Box(Modifier.padding(vertical = ROW_GAP)) { row(group.item) {} }
            }
        }
    }
}

@Composable
private fun FolderGroup(group: DayGroup.Folder, onOpenFolder: (FolderTarget) -> Unit, row: @Composable (FeedItem, (Boolean) -> Unit) -> Unit, tip: Boolean = false) {
    val hints = com.iambishistha.omanote.ui.hints.LocalHints.current
    val c = Omanote.colors
    val style = folderColorStyle(c, group.color)
    var editing by remember { mutableStateOf(setOf<String>()) }
    val open = editing.isNotEmpty()
    val rule = com.iambishistha.omanote.ui.folders.folderRuleFill(c, group.color)
    Column(Modifier.padding(top = 12.dp, bottom = 4.dp)) {
        val target = group.target
        // The folder's tab and its rule (the web's canvas folder group), over bare rows.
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
        // The rule in the tab's colour (the shade above it is drawn by the folder's column).
        Column(Modifier.fillMaxWidth().folderTopBorder(rule).padding(top = 1.5.dp)) {
            group.items.forEachIndexed { i, item ->
                // Keyed, so a deleted row's swipe and menu state never pass to the row below.
                key(item.id) {
                    Box(Modifier.padding(vertical = FOLDER_ROW_GAP)) { row(item) { isEditing -> editing = if (isEditing) editing + item.id else editing - item.id } }
                }
            }
        }
    }
}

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
    is DayGroup.Folder -> "folder-" + group.label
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
