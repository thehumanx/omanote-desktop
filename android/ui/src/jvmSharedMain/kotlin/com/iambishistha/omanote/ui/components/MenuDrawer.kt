package com.iambishistha.omanote.ui.components

import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.runtime.getValue
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.layout.widthIn
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogProperties
import com.iambishistha.omanote.ui.theme.Motion
import com.iambishistha.omanote.ui.theme.Omanote
import kotlin.math.roundToInt

/** One choice in a [MenuDrawer]. */
/** [selected]: the current choice in a pick-one menu (a sort), marked with a check. */
data class DrawerItem(val label: String, val icon: ImageVector? = null, val destructive: Boolean = false, val selected: Boolean = false, val onClick: () -> Unit)

/** How dark the screen goes behind a drawer. */
const val DRAWER_DIM = 0.4f

/**
 * A drawer's panel: full width, flush with the bottom edge, top corners rounded. The profile
 * drawer and every [MenuDrawer] share it. No drag handle: these close by a tap outside or back.
 */
@Composable
fun Modifier.drawerPanel(): Modifier =
    // A wide window (desktop): the drawer keeps the app column's width, centred.
    widthIn(max = com.iambishistha.omanote.ui.shell.LocalContentMaxWidth.current)
        .fillMaxWidth()
        .clip(RoundedCornerShape(topStart = com.iambishistha.omanote.ui.theme.SurfaceRadius, topEnd = com.iambishistha.omanote.ui.theme.SurfaceRadius))
        .background(Omanote.colors.surfaceRaised)
        .clickable(remember { MutableInteractionSource() }, indication = null) {}
        .heightIn(max = 640.dp)
        .verticalScroll(rememberScrollState())
        .navigationBarsPadding()
        .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 12.dp)

/**
 * Every row menu on the phone: a drawer that rises from the bottom edge, in its own window so it
 * sits over everything, its rows the same as the profile drawer's ([DrawerRow]).
 */
@Composable
fun MenuDrawer(label: String, items: List<DrawerItem>, onDismiss: () -> Unit) = SectionedMenuDrawer(label, listOf(DrawerSection(null, items)), onDismiss)

/** A titled group of rows in a [MenuDrawer] (View, Sort). */
data class DrawerSection(val title: String?, val items: List<DrawerItem>)

/** A [MenuDrawer] in groups: each [DrawerSection] under its small title, a hairline between groups. */
@Composable
fun SectionedMenuDrawer(label: String, sections: List<DrawerSection>, onDismiss: () -> Unit) =
    if (com.iambishistha.omanote.platform.isDesktop) DesktopMenu(label, sections, onDismiss) else ODialog(onDismissRequest = onDismiss, properties = com.iambishistha.omanote.platform.edgeToEdgeDialogProperties()) {
        // The window's own dim, the profile drawer's strength (covers the whole screen at once).
        com.iambishistha.omanote.platform.EdgeToEdgeDialogWindow(dimBehind = DRAWER_DIM)
        val enter = remember { Animatable(1f) }
        LaunchedEffect(Unit) { enter.animateTo(0f, tween(Motion.DRAWER, easing = Motion.Drawer)) }
        BoxWithConstraints(Modifier.fillMaxSize()) {
            val height = constraints.maxHeight
            // A tap anywhere outside the panel closes it.
            Box(Modifier.fillMaxSize().clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss))
            Column(
                Modifier
                    .align(Alignment.BottomCenter)
                    .offset { IntOffset(0, (enter.value * height).roundToInt()) }
                    .semantics { paneTitle = label }
                    .drawerPanel(),
            ) {
                sections.forEachIndexed { s, section ->
                    if (s > 0) Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(Omanote.colors.line))
                    section.title?.let {
                        Text(it.uppercase(), Modifier.padding(start = 8.dp, top = 4.dp, bottom = 4.dp), color = Omanote.colors.inkFaint, fontSize = 11.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold)
                    }
                    section.items.forEachIndexed { i, item ->
                        if (i > 0) DottedRule()
                        DrawerRow(item.icon, item.label, destructive = item.destructive, selected = item.selected, onClick = { onDismiss(); item.onClick() }) {
                            if (item.selected) Icon(com.iambishistha.omanote.ui.icons.Phosphor.Check, contentDescription = null, tint = Omanote.colors.ink, modifier = Modifier.size(20.dp))
                        }
                    }
                }
            }
        }
    }

/** The desktop's menus: the same rows in a small menu where you clicked (no drawer from the bottom). */
@Composable
private fun DesktopMenu(label: String, sections: List<DrawerSection>, onDismiss: () -> Unit) =
    com.iambishistha.omanote.platform.AnchoredMenu(label, onDismiss) {
        sections.forEachIndexed { s, section ->
            if (s > 0) Box(Modifier.fillMaxWidth().padding(vertical = 4.dp).height(1.dp).background(Omanote.colors.line))
            section.title?.let {
                Text(it.uppercase(), Modifier.padding(start = 14.dp, top = 6.dp, bottom = 2.dp), color = Omanote.colors.inkFaint, fontSize = 11.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.ExtraBold)
            }
            for (item in section.items) {
                Box(Modifier.padding(horizontal = 6.dp)) {
                    DrawerRow(item.icon, item.label, destructive = item.destructive, selected = item.selected, onClick = { onDismiss(); item.onClick() }) {
                        if (item.selected) Icon(com.iambishistha.omanote.ui.icons.Phosphor.Check, contentDescription = null, tint = Omanote.colors.ink, modifier = Modifier.size(16.dp))
                    }
                }
            }
        }
    }

/** A drawer row: 48dp tall (Android's touch target), a 20dp icon, 16sp label; on desktop a compact menu row with a hover wash. */
@Composable
fun DrawerRow(icon: ImageVector?, label: String, onClick: () -> Unit, destructive: Boolean = false, selected: Boolean = false, trailing: @Composable () -> Unit = {}) {
    val c = Omanote.colors
    val desktop = com.iambishistha.omanote.platform.isDesktop
    val hover = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = if (desktop) 34.dp else 48.dp)
            .then(if (desktop) Modifier.clip(RoundedCornerShape(8.dp)).hoverable(hover).background(if (hovered) c.surfaceHover else androidx.compose.ui.graphics.Color.Transparent) else Modifier)
            .clip(RoundedCornerShape(12.dp))
            .clickable(interactionSource = null, indication = if (destructive) com.iambishistha.omanote.ui.theme.DangerPress else com.iambishistha.omanote.ui.theme.RoundedPress, onClick = onClick)
            .semantics { role = Role.Button; if (selected) this.selected = true }
            // 8dp inside the panel's 12dp: rows sit 20dp from the edge, close to the dividers.
            .padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(if (desktop) 10.dp else 14.dp),
    ) {
        icon?.let { Icon(it, contentDescription = null, tint = if (destructive) c.dangerInk else c.inkMuted, modifier = Modifier.size(if (desktop) 16.dp else 20.dp)) }
        Text(label, color = if (destructive) c.dangerInk else c.ink, fontSize = if (desktop) 14.sp else 16.sp, modifier = Modifier.weight(1f))
        trailing()
    }
}

/** A dotted line between two drawer rows, inset to the rows' padding. */
@Composable
fun DottedRule() {
    val ink = Omanote.colors.lineStrong
    androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().padding(horizontal = 8.dp).height(2.dp)) {
        val dot = 1.5.dp.toPx()
        drawLine(
            ink,
            start = androidx.compose.ui.geometry.Offset(dot / 2, size.height / 2),
            end = androidx.compose.ui.geometry.Offset(size.width, size.height / 2),
            strokeWidth = dot,
            cap = androidx.compose.ui.graphics.StrokeCap.Round,
            // Zero-length dashes with round caps draw as dots, 5dp apart.
            pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(0f, 5.dp.toPx())),
        )
    }
}
