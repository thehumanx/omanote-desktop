package com.iambishistha.omanote.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.domain.isFolderColor
import com.iambishistha.omanote.ui.icons.Lucide
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.OmanoteColors

/** `folderColorStyle`: a colour key's tinted surface and the darker ink for the glyph, or null for no colour. */
data class FolderColorStyle(val surface: Color, val ink: Color)

fun folderColorStyle(colors: OmanoteColors, key: String?): FolderColorStyle? {
    if (!isFolderColor(key)) return null
    return when (key) {
        "rose" -> FolderColorStyle(colors.folderRoseSurface, colors.folderRoseInk)
        "amber" -> FolderColorStyle(colors.folderAmberSurface, colors.folderAmberInk)
        "emerald" -> FolderColorStyle(colors.folderEmeraldSurface, colors.folderEmeraldInk)
        "teal" -> FolderColorStyle(colors.folderTealSurface, colors.folderTealInk)
        "sky" -> FolderColorStyle(colors.folderSkySurface, colors.folderSkyInk)
        "indigo" -> FolderColorStyle(colors.folderIndigoSurface, colors.folderIndigoInk)
        "violet" -> FolderColorStyle(colors.folderVioletSurface, colors.folderVioletInk)
        else -> FolderColorStyle(colors.folderPinkSurface, colors.folderPinkInk)
    }
}

/** LUCIDE_CATEGORY_ICONS (src/lib/bookmark-category-icon.tsx): the named icons a folder can carry instead of an emoji. */
val FOLDER_LUCIDE_ICONS: Map<String, ImageVector> by lazy {
    mapOf(
        "Folder" to Lucide.Folder, "Star" to Lucide.Star, "Heart" to Lucide.Heart, "Bookmark" to Lucide.Bookmark,
        "Tag" to Lucide.Tag, "Globe" to Lucide.Globe, "ShoppingBag" to Lucide.ShoppingBag, "Briefcase" to Lucide.Briefcase,
        "Code2" to Lucide.Code2, "BookOpen" to Lucide.BookOpen, "Music" to Lucide.Music, "Camera" to Lucide.Camera,
        "Film" to Lucide.Film, "Gamepad2" to Lucide.Gamepad2, "Palette" to Lucide.Palette, "Cpu" to Lucide.Cpu,
        "Newspaper" to Lucide.Newspaper, "Rocket" to Lucide.Rocket, "Building2" to Lucide.Building2, "Home" to Lucide.Home,
    )
}

/** isEmojiString: the value holds an emoji (and isn't one of the named icons). */
fun isEmojiIcon(value: String): Boolean =
    value !in FOLDER_LUCIDE_ICONS && value.codePoints().anyMatch { com.iambishistha.omanote.platform.isEmojiCodePoint(it) && it > 0x7F }

/**
 * CategoryIconView: a folder's glyph with no chip behind it. A named icon is drawn in the folder
 * colour's ink, an emoji as itself, and anything else (or nothing) as the folder icon.
 */
@Composable
fun FolderGlyph(icon: String?, color: String?, size: Dp = 16.dp, open: Boolean = false, tint: Color? = null) {
    val c = Omanote.colors
    val ink = folderColorStyle(c, color)?.ink ?: tint ?: c.inkMuted
    val named = icon?.let { FOLDER_LUCIDE_ICONS[it] }
    when {
        named != null && named != Lucide.Folder -> Icon(named, contentDescription = null, tint = ink, modifier = Modifier.size(size))
        icon != null && named == null && isEmojiIcon(icon) -> Text(icon, fontSize = (size.value * 1f).sp, lineHeight = (size.value * 1f).sp)
        // The plain folder opens as its folder does.
        else -> androidx.compose.animation.Crossfade(open, animationSpec = androidx.compose.animation.core.tween(com.iambishistha.omanote.ui.theme.Motion.BASE), label = "folder-glyph") { isOpen ->
            Icon(if (isOpen) Lucide.FolderOpen else Lucide.Folder, contentDescription = null, tint = ink, modifier = Modifier.size(size))
        }
    }
}

/** A folder's icon on its colour's tint (the 32dp chip in folder rows and headers). */
@Composable
fun FolderIconView(icon: String?, color: String?, size: Dp = 32.dp, open: Boolean = false) {
    val c = Omanote.colors
    val style = folderColorStyle(c, color)
    Box(
        Modifier.size(size).clip(RoundedCornerShape(size / 4)).background(style?.surface ?: c.surfaceMuted),
        contentAlignment = Alignment.Center,
    ) {
        FolderGlyph(icon, color, size = size / 2, open = open)
    }
}
