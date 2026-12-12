package com.iambishistha.omanote.ui.profile

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.data.profile.DesktopProfilePhoto
import com.iambishistha.omanote.ui.components.DrawerItem
import com.iambishistha.omanote.ui.components.MenuDrawer
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.shell.DefaultAvatar
import com.iambishistha.omanote.ui.theme.Omanote
import kotlinx.coroutines.launch
import java.io.File

/** The desktop's profile photo store; the window provides it. Null in tests. */
val LocalDesktopProfilePhoto = staticCompositionLocalOf<DesktopProfilePhoto?> { null }

@Composable
actual fun UserAvatar(modifier: Modifier) {
    val photo = LocalDesktopProfilePhoto.current?.photo?.collectAsState()?.value
    if (photo != null) Image(photo, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier.clip(CircleShape).border(1.dp, Omanote.colors.line, CircleShape))
    else DefaultAvatar(modifier)
}

/** As on the phone, with the computer's file chooser in place of the gallery and camera. */
@Composable
actual fun ProfilePhotoField(modifier: Modifier, size: Dp) {
    val store = LocalDesktopProfilePhoto.current ?: return
    val c = Omanote.colors
    val scope = rememberCoroutineScope()
    val photo by store.photo.collectAsState()
    var choosing by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    fun choose() {
        val dialog = java.awt.FileDialog(null as java.awt.Frame?, "Choose a photo", java.awt.FileDialog.LOAD).apply {
            setFilenameFilter { _, n -> n.substringAfterLast('.').lowercase() in setOf("png", "jpg", "jpeg", "webp", "gif") }
            isVisible = true
        }
        val file = dialog.file?.let { File(dialog.directory, it) } ?: return
        scope.launch { failed = !store.setFromBytes(file.readBytes()) }
    }
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(com.iambishistha.omanote.ui.theme.SurfaceRadius)).clickable { choosing = true },
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(size)) {
            UserAvatar(Modifier.size(size))
            Box(
                Modifier.align(Alignment.BottomEnd).size(24.dp).clip(CircleShape).background(c.ink).border(2.dp, c.surface, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(Phosphor.Camera, contentDescription = null, tint = c.inkInverted, modifier = Modifier.size(12.dp)) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(if (photo == null) "Add a photo" else "Change photo", color = c.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text(if (failed) "That photo couldn't be opened. Try another." else "It stays on this computer.", color = if (failed) c.dangerInk else c.inkMuted, fontSize = 13.sp)
        }
    }
    if (choosing) {
        MenuDrawer(
            label = "Profile photo",
            items = buildList {
                add(DrawerItem("Choose a photo", Phosphor.Image) { choosing = false; choose() })
                if (photo != null) add(DrawerItem("Remove photo", Phosphor.Trash, destructive = true) { choosing = false; store.remove() })
            },
            onDismiss = { choosing = false },
        )
    }
}
