package com.iambishistha.omanote.ui.composer

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.DangerPress
import com.iambishistha.omanote.ui.theme.Omanote

/**
 * Editing something looks like writing it: the composer's panel ([ComposerPanel]) with the item's
 * folder as the tab, Save (✓) bottom-right, and Delete (a red trash) where the composer's kind
 * switcher sits. [folders] null: the tab is fixed (Events, a note's folder); otherwise tapping it
 * opens the composer's folder stack and [onPickFolder] gets the pick. [onSave] null: read-only.
 * [edits]: everything the panel's fields hold. Closing it saves what changed, as a note's does; what
 * can't be saved keeps it open once, and closing it again lets the change go.
 */
@Composable
fun EditorPanel(
    title: String,
    folder: FolderChoice,
    onDismiss: () -> Unit,
    onSave: (() -> Unit)?,
    canSave: Boolean = true,
    onDelete: (() -> Unit)? = null,
    folders: List<FolderChoice>? = null,
    /** False: the stack only picks existing folders (a bookmark's category is saved by id). */
    allowNewFolder: Boolean = true,
    onPickFolder: (String) -> Unit = {},
    edits: Any? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    var picking by remember { mutableStateOf(false) }
    val opened = remember { edits }
    var refused by remember(edits) { mutableStateOf(false) }
    ComposerPanel(
        onDismiss = {
            if (onSave == null || edits == opened || refused) onDismiss()
            else { refused = true; if (canSave) onSave() }
        },
        onSave = { onSave?.invoke() },
        canSave = onSave != null && canSave,
        header = { if (onDelete != null) DeleteButton(onDelete) },
        tab = { ComposerFolderTab(folder, picking, fixed = folders == null) { picking = !picking } },
        border = if (folders == null) null else folderCardBorder(folder),
        title = title,
        showSave = onSave != null,
    ) {
        if (picking && folders != null) {
            FolderStack(folders, folder, emptyList(), allowCreate = allowNewFolder) { value -> onPickFolder(value); picking = false }
            return@ComposerPanel
        }
        content()
    }
}

/** Delete in the panel's foot: the Save button's size, the trash in the danger colour, a red press. */
@Composable
private fun DeleteButton(onDelete: () -> Unit) {
    val c = Omanote.colors
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(c.dangerSurface)
            .clickable(interactionSource = null, indication = DangerPress, onClick = onDelete)
            .semantics { contentDescription = "Delete"; role = Role.Button },
        contentAlignment = Alignment.Center,
    ) { Icon(Phosphor.Trash, contentDescription = null, tint = c.dangerInk, modifier = Modifier.size(18.dp)) }
}
