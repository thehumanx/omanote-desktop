package com.iambishistha.omanote.ui.components

import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.iambishistha.omanote.ui.theme.OverlayColors

/** A Dialog with the solid overlay surfaces; the shell's first-use tips wait while it's up. */
@Composable
fun ODialog(onDismissRequest: () -> Unit, properties: DialogProperties = DialogProperties(), content: @Composable () -> Unit) {
    com.iambishistha.omanote.ui.hints.PauseTips()
    // A computer's window has no dialog windows to animate closed: a layer its overlay host animates out.
    if (com.iambishistha.omanote.platform.isDesktop) com.iambishistha.omanote.platform.WindowLayer(onDismissRequest) {
        // A dialog the size of its card (not a sheet or the composer, which place themselves): what
        // the phone's dialog window gives it, a dim behind (a click there closes it) and the card
        // centred at a readable width.
        if (properties.usePlatformDefaultWidth) DesktopDialogFrame(onDismissRequest, properties.dismissOnClickOutside) { OverlayColors(content = content) }
        else OverlayColors(content = content)
    }
    else Dialog(onDismissRequest, properties) { OverlayColors(content = content) }
}


/** How dark the screen goes behind a dialog, the composer or a tag's list. Sheets go darker, menus in between. */
const val SCRIM = 0.32f

/** The widest a dialog card grows on a computer. */
internal val DESKTOP_DIALOG_WIDTH = 520.dp

@Composable
private fun DesktopDialogFrame(onDismissRequest: () -> Unit, closesOutside: Boolean, content: @Composable () -> Unit) {
    androidx.compose.foundation.layout.Box(
        androidx.compose.ui.Modifier.fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = SCRIM))
            .clickable(androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) { if (closesOutside) onDismissRequest() },
        contentAlignment = androidx.compose.ui.Alignment.Center,
    ) {
        androidx.compose.foundation.layout.Box(
            // Centred on the screens beside the sidebar, as sheets are.
            androidx.compose.ui.Modifier.offset(x = com.iambishistha.omanote.ui.shell.LocalSideInset.current / 2).padding(24.dp).widthIn(max = DESKTOP_DIALOG_WIDTH)
                // Clicks on the card stay on the card.
                .clickable(androidx.compose.runtime.remember { androidx.compose.foundation.interaction.MutableInteractionSource() }, indication = null) {}
                .testTag("desktop-dialog"),
        ) { content() }
    }
}
