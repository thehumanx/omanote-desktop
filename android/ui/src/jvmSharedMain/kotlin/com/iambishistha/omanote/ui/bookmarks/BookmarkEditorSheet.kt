package com.iambishistha.omanote.ui.bookmarks

import com.iambishistha.omanote.ui.composer.ComposerField
import com.iambishistha.omanote.ui.composer.EditorPanel
import com.iambishistha.omanote.ui.composer.FolderChoice

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.domain.Bookmark
import com.iambishistha.omanote.domain.BookmarkCategory
import com.iambishistha.omanote.ui.components.ButtonVariant
import com.iambishistha.omanote.ui.components.OButton
import com.iambishistha.omanote.ui.theme.Omanote

/** BookmarkEditorModal: the link and its category, Save and Delete. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BookmarkEditorSheet(bookmark: Bookmark, categories: List<BookmarkCategory>, onSave: (url: String, categoryId: String) -> Unit, onDelete: () -> Unit, onClose: () -> Unit) {
    var url by remember { mutableStateOf(bookmark.url) }
    var categoryId by remember { mutableStateOf(bookmark.categoryId) }
    // Categories are kept by id, so the stack's choices carry ids and show names.
    val choices = categories.map { FolderChoice(it.id, it.name, it.icon, it.color, it.pinned == true) }
    val current = choices.firstOrNull { it.value == categoryId } ?: FolderChoice(categoryId, "Saved")
    fun save() { if (url.isNotBlank()) onSave(url, categoryId) }
    EditorPanel(
        title = "Edit bookmark",
        folder = current,
        onDismiss = onClose,
        onSave = ::save,
        canSave = url.isNotBlank(),
        onDelete = onDelete,
        folders = choices,
        allowNewFolder = false,
        onPickFolder = { categoryId = it },
        edits = listOf(url, categoryId),
    ) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
            ComposerField(url, { url = it.replace("\n", "") }, "Paste a link", "Link", onDone = ::save)
        }
    }
}
