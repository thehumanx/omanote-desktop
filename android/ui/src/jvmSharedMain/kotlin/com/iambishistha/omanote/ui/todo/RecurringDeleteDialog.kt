package com.iambishistha.omanote.ui.todo

import androidx.compose.runtime.Composable
import com.iambishistha.omanote.ui.components.ButtonVariant
import com.iambishistha.omanote.ui.components.ConfirmDialog
import com.iambishistha.omanote.ui.components.DialogAction

/** RecurringDeleteModal: deleting a repeating todo asks how much of the series goes. */
@Composable
fun RecurringDeleteDialog(title: String, onThisDay: () -> Unit, onThisAndFuture: () -> Unit, onAll: () -> Unit, onClose: () -> Unit) {
    val name = title.trim().ifEmpty { "this todo" }
    ConfirmDialog(
        title = "Delete a repeating todo",
        message = "\"$name\" repeats. Which ones should go?",
        actions = listOf(
            DialogAction("Only this one", ButtonVariant.Soft, onClick = onThisDay),
            DialogAction("This and later ones", ButtonVariant.Soft, onClick = onThisAndFuture),
            DialogAction("All of them", ButtonVariant.Danger, onClick = onAll),
        ),
        onDismiss = onClose,
    )
}
