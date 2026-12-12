package com.iambishistha.omanote.ui.profile

import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.iambishistha.omanote.data.profile.ProfilePhoto
import com.iambishistha.omanote.ui.components.DrawerItem
import com.iambishistha.omanote.ui.components.MenuDrawer
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.shell.DefaultAvatar
import com.iambishistha.omanote.ui.theme.Omanote
import kotlinx.coroutines.launch
import java.io.File

/** The profile photo, for the avatar on the canvas and the pickers. Null outside the app (tests). */
val LocalProfilePhoto = staticCompositionLocalOf<ProfilePhoto?> { null }

/** The user's avatar: their photo in a circle, or omanote's mark when there isn't one. */
@Composable
actual fun UserAvatar(modifier: Modifier) {
    val photo = LocalProfilePhoto.current?.photo?.collectAsState()?.value
    if (photo != null) PhotoCircle(photo, modifier) else DefaultAvatar(modifier)
}

@Composable
private fun PhotoCircle(photo: Bitmap, modifier: Modifier) {
    val image = remember(photo) { photo.asImageBitmap() }
    Image(image, contentDescription = null, contentScale = ContentScale.Crop, modifier = modifier.clip(CircleShape).border(1.dp, Omanote.colors.line, CircleShape))
}

/**
 * The avatar with a small camera badge and a line beside it; tapping either offers Choose from
 * library, Take a photo and (once there is one) Remove. Used in onboarding and Settings.
 */
@Composable
actual fun ProfilePhotoField(modifier: Modifier, size: Dp) {
    val store = LocalProfilePhoto.current ?: return
    val c = Omanote.colors
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val photo by store.photo.collectAsState()
    var choosing by remember { mutableStateOf(false) }
    fun use(uri: Uri, cleanup: () -> Unit = {}) = scope.launch {
        val ok = store.setFrom(context.contentResolver, uri)
        cleanup()
        if (!ok) Toast.makeText(context, "That photo couldn't be opened. Try another.", Toast.LENGTH_SHORT).show()
    }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) use(uri) }
    // The camera writes into a file in the cache, shared through the FileProvider; it's gone once read.
    val capture = remember { File(context.cacheDir, "camera/profile.jpg") }
    val captureUri = remember { capture.parentFile?.mkdirs(); FileProvider.getUriForFile(context, "${context.packageName}.files", capture) }
    val take = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { saved ->
        if (saved) use(captureUri) { capture.delete() } else capture.delete()
    }
    Row(
        modifier
            .fillMaxWidth()
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(com.iambishistha.omanote.ui.theme.SurfaceRadius))
            .clickable { choosing = true }
            .semantics { contentDescription = if (photo == null) "Add a profile photo" else "Change your profile photo"; role = Role.Button },
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(size)) {
            UserAvatar(Modifier.size(size))
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(c.ink)
                    .border(2.dp, c.surface, CircleShape),
                contentAlignment = Alignment.Center,
            ) { Icon(Phosphor.Camera, contentDescription = null, tint = c.inkInverted, modifier = Modifier.size(12.dp)) }
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(if (photo == null) "Add a photo" else "Change photo", color = c.ink, fontSize = 15.sp, fontWeight = FontWeight.Bold)
            Text("It stays on this phone.", color = c.inkMuted, fontSize = 13.sp)
        }
    }
    if (choosing) {
        MenuDrawer(
            label = "Profile photo",
            items = buildList {
                add(DrawerItem("Choose from library", Phosphor.Image) { choosing = false; pick.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) })
                add(DrawerItem("Take a photo", Phosphor.Camera) { choosing = false; runCatching { take.launch(captureUri) } })
                if (photo != null) add(DrawerItem("Remove photo", Phosphor.Trash, destructive = true) { choosing = false; store.remove() })
            },
            onDismiss = { choosing = false },
        )
    }
}
