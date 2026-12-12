package com.iambishistha.omanote.ui.scene

import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.ui.theme.Omanote

/** scenes.ts: the background scenes in picker order — still paintings (SceneImages.kt). */
data class Scene(val id: String, val name: String)

val SCENES = listOf(
    Scene("morning", "Calm morning"),
    Scene("afternoon", "Blue afternoon"),
    Scene("meadow", "Evergreen meadow"),
    Scene("evening", "Iridescent evening"),
    Scene("night", "Silent night"),
    // Stored as "aurora": the id predates the name.
    Scene("aurora", "Northern lights"),
)

/**
 * FooterScenePicker (the site's footer), for the profile drawer: Off and every scene as small round
 * thumbnails in one pill, the chosen one ringed and checked. Each is a 44dp touch target.
 */
@Composable
fun SceneSwatches(value: String, texture: String = "grain", onSelect: (String) -> Unit, modifier: Modifier = Modifier, framed: Boolean = true) {
    val c = Omanote.colors
    val dark = com.iambishistha.omanote.ui.theme.LocalDarkTheme.current
    val tiles = listOf("none" to "Off") + SCENES.map { it.id to it.name }
    // [framed] false: the caller draws the pill (around a scrolling window onto the swatches).
    Row(
        modifier
            .then(if (framed) Modifier.sceneSwatchFrame() else Modifier)
            .semantics { contentDescription = "Background" },
        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
    ) {
        for ((id, name) in tiles) {
            val selected = value == id
            Box(
                Modifier
                    .size(44.dp)
                    .clip(androidx.compose.foundation.shape.CircleShape)
                    .clickable { onSelect(id) }
                    .semantics { contentDescription = name; role = Role.RadioButton; this.selected = selected },
                contentAlignment = androidx.compose.ui.Alignment.Center,
            ) {
                Box(
                    Modifier
                        .size(32.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(com.iambishistha.omanote.ui.theme.LocalBaseColors.current.surface)
                        .border(if (selected) 2.dp else 1.dp, if (selected) c.ink else c.line, androidx.compose.foundation.shape.CircleShape),
                    contentAlignment = androidx.compose.ui.Alignment.Center,
                ) {
                    if (id != "none") SceneBackdrop(id, dark, thumb = true, texture = texture)
                    if (selected) androidx.compose.material3.Icon(com.iambishistha.omanote.ui.icons.Phosphor.Check, contentDescription = null, tint = com.iambishistha.omanote.ui.theme.BrandCta, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

/** The pill around [SceneSwatches]. */
@Composable
fun Modifier.sceneSwatchFrame(): Modifier = this
    .clip(androidx.compose.foundation.shape.CircleShape)
    .border(1.dp, Omanote.colors.line, androidx.compose.foundation.shape.CircleShape)
    .padding(2.dp)
