package com.iambishistha.omanote.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.clickable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.Radius

data class DialogAction(val label: String, val variant: ButtonVariant, val tag: String? = null, val onClick: () -> Unit)

/**
 * BaseModal as an alert dialog, like the web's: a title, a line of explanation, an optional [content]
 * (a field), the choices at the bottom right (the safe one first, the destructive one red), and a ×
 * in the corner.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ConfirmDialog(title: String, message: String, actions: List<DialogAction>, onDismiss: () -> Unit, content: (@Composable () -> Unit)? = null) {
    val c = Omanote.colors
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
        ) {
            androidx.compose.foundation.layout.Box(Modifier.fillMaxWidth()) {
                Text(title, Modifier.padding(end = 28.dp), color = c.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                androidx.compose.foundation.layout.Box(
                    Modifier
                        .align(androidx.compose.ui.Alignment.TopEnd)
                        .offset(x = 6.dp, y = (-4).dp)
                        .size(28.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(role = androidx.compose.ui.semantics.Role.Button, onClick = onDismiss)
                        .semantics { contentDescription = "Close" },
                    contentAlignment = androidx.compose.ui.Alignment.Center,
                ) { androidx.compose.material3.Icon(com.iambishistha.omanote.ui.icons.Phosphor.X, null, tint = c.inkFaint, modifier = Modifier.size(16.dp)) }
            }
            if (message.isNotEmpty()) Text(message, Modifier.padding(top = 4.dp), color = c.inkMuted, fontSize = 14.sp)
            content?.let { androidx.compose.foundation.layout.Box(Modifier.padding(top = 16.dp)) { it() } }
            if (actions.isNotEmpty()) androidx.compose.foundation.layout.Spacer(Modifier.height(16.dp))
            if (actions.isNotEmpty()) FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp, androidx.compose.ui.Alignment.End),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (a in actions) OButton(a.label, a.onClick, if (a.tag != null) Modifier.testTag(a.tag) else Modifier, variant = a.variant)
            }
        }
    }
}
