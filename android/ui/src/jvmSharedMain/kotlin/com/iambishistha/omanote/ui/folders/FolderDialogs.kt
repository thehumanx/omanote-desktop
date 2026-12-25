package com.iambishistha.omanote.ui.folders

import com.iambishistha.omanote.platform.typing
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.iambishistha.omanote.domain.FOLDER_COLORS
import com.iambishistha.omanote.ui.components.ButtonVariant
import com.iambishistha.omanote.ui.components.ConfirmDialog
import com.iambishistha.omanote.ui.components.DialogAction
import com.iambishistha.omanote.ui.components.OButton
import com.iambishistha.omanote.ui.components.folderColorStyle
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.placeholder
import com.iambishistha.omanote.ui.theme.Radius

/**
 * Naming a folder and choosing its icon and colour. The web does this in place on the
 * gallery tab with an emoji popover; on the phone it's one dialog.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun FolderDialog(
    title: String,
    initialName: String,
    initialIcon: String?,
    initialColor: String?,
    error: String?,
    onSave: (name: String, icon: String?, color: String?) -> Unit,
    onDismiss: () -> Unit,
) {
    val c = Omanote.colors
    var name by remember { mutableStateOf(initialName) }
    var icon by remember { mutableStateOf(initialIcon.orEmpty()) }
    var color by remember { mutableStateOf(initialColor) }
    var picking by remember { mutableStateOf(false) }
    com.iambishistha.omanote.ui.components.ODialog(onDismissRequest = onDismiss) {
        val c = com.iambishistha.omanote.ui.theme.Omanote.colors // the overlay surfaces OPopup/ODialog provide, not the scene ones outside
        Column(
            Modifier
                .widthIn(max = 448.dp)
                .fillMaxWidth()
                .shadow(16.dp, RoundedCornerShape(com.iambishistha.omanote.ui.theme.SurfaceRadius))
                .clip(RoundedCornerShape(com.iambishistha.omanote.ui.theme.SurfaceRadius))
                .background(c.surface)
                .border(1.dp, c.line, RoundedCornerShape(com.iambishistha.omanote.ui.theme.SurfaceRadius))
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Text(title, color = c.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            UnderlinedField(name, { name = it }, "Folder name", "New folder")
            // The icon and colour: one button that opens the icon picker.
            Row(
                Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .clickable { picking = true }
                    .semantics(mergeDescendants = true) { contentDescription = "Change icon and colour" }
                    .padding(vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                com.iambishistha.omanote.ui.components.FolderIconView(com.iambishistha.omanote.ui.components.usableIcon(icon), color, size = 40.dp)
                Text("Icon & colour", color = c.inkMuted, fontSize = 15.sp)
            }
            if (!error.isNullOrEmpty()) Text(error, color = c.dangerInk, fontSize = 12.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End)) {
                OButton("Cancel", onDismiss, variant = ButtonVariant.Ghost)
                OButton("Save", { onSave(name, com.iambishistha.omanote.ui.components.usableIcon(icon), color) }, Modifier.semantics { contentDescription = "Save folder" }, enabled = name.isNotBlank())
            }
        }
    }
    if (picking) {
        com.iambishistha.omanote.ui.components.IconPickerSheet(name.trim().ifEmpty { "New folder" }, icon, color, com.iambishistha.omanote.ui.icons.Phosphor.Folder, onSave = { i, col ->
            icon = i.orEmpty()
            color = col
            picking = false
        }, onDismiss = { picking = false })
    }
}


@Composable
private fun UnderlinedField(value: String, onChange: (String) -> Unit, label: String, placeholder: String) {
    val c = Omanote.colors
    var focused by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    // The web's editors: a hairline under the field, stronger while typing.
    val underline = if (focused) c.lineFocus else c.line
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = TextStyle(color = c.ink, fontSize = 15.sp, fontFamily = androidx.compose.material3.MaterialTheme.typography.bodyLarge.fontFamily),
        cursorBrush = SolidColor(c.ink),
        modifier = Modifier.typing()
            .fillMaxWidth()
            .semantics { contentDescription = label }
            .onFocusChanged { focused = it.isFocused }
            .drawBehind { drawLine(underline, Offset(0f, size.height), Offset(size.width, size.height), 1.dp.toPx()) }
            .padding(vertical = 8.dp),
        decorationBox = { inner ->
            Box {
                if (value.isEmpty()) Text(placeholder, color = c.placeholder, fontSize = 15.sp)
                inner()
            }
        },
    )
}

/**
 * The web's delete-folder dialog: keep the items (moved to the fallback folder) or delete them
 * too. Todos say "todos" and "Others"; notes say "notes" and "Uncategorized".
 */
@Composable
fun DeleteFolderDialog(
    name: String,
    count: Int,
    /** Null: there's nowhere to move its items ("Others" itself), so they can only go with it. */
    onDeleteFolderOnly: (() -> Unit)?,
    onDeleteWithItems: () -> Unit,
    onDismiss: () -> Unit,
    noun: String = "todos",
    fallback: String = "Others",
) {
    val message = if (count > 0) {
        // "1 todo", "3 notes": the noun follows the count, and so do "it" and "them".
        val counted = if (count == 1) noun.removeSuffix("s") else noun
        val them = if (count == 1) "it" else "them"
        if (onDeleteFolderOnly == null) "\"$name\" has $count $counted. Deleting the folder deletes $them too. Deleted things stay in Trash for 30 days."
        else "\"$name\" has $count $counted. Move $them to $fallback and delete the folder, or delete $them with the folder. Deleted things stay in Trash for 30 days."
    } else {
        "It's empty, so nothing else is deleted."
    }
    val actions = buildList {
        // The safe choice first, the destructive one last and red; the × closes it.
        if (count > 0) {
            if (onDeleteFolderOnly != null) add(DialogAction("Keep $noun, delete folder", ButtonVariant.Soft, onClick = onDeleteFolderOnly))
            add(DialogAction("Delete folder and $noun", ButtonVariant.Danger, onClick = onDeleteWithItems))
        } else {
            add(DialogAction("Delete folder", ButtonVariant.Danger, onClick = onDeleteFolderOnly ?: onDeleteWithItems))
        }
    }
    ConfirmDialog(title = "Delete \"$name\"?", message = message, actions = actions, onDismiss = onDismiss)
}
