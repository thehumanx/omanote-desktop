package com.iambishistha.omanote.ui.components

import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.setProgress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.ui.theme.LocalBaseColors
import com.iambishistha.omanote.ui.theme.Motion
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.fade
import kotlinx.coroutines.launch

/*
 * omanote's chrome: the web's `.omanote-button-chrome` (the nav-active fill under a white sheen,
 * its own border and shadow) as the raised bead, set into a sunken track. Every toggle and
 * segmented pill is a bead sliding in a track, on a spring that settles with a touch of give.
 */

/** The slide every bead moves on: quick, with a slight overshoot. */
private fun <T> beadSpring() = spring<T>(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)

/** The sunken track a bead slides in: a faint ink wash, darker along its top edge, with a hairline. */
@Composable
fun Modifier.chromeTrack(shape: Shape): Modifier {
    val c = Omanote.colors
    return this
        .clip(shape)
        .background(c.ink.fade(0.08f))
        .background(Brush.verticalGradient(0f to c.ink.fade(0.07f), 0.45f to Color.Transparent))
        .border(1.dp, c.line, shape)
}

/**
 * What a raised, chosen thing is filled with: nav-active in light; in dark a quieter step up from
 * the raised surface (halfway to nav-active), so a selected pill or a ticked circle reads as lifted
 * without turning into a flat mid-grey. Opaque base colours, so it looks the same over a scene.
 */
@Composable
fun raisedFill(): Color = raisedFillOf(com.iambishistha.omanote.ui.theme.LocalBaseColors.current, com.iambishistha.omanote.ui.theme.LocalDarkTheme.current)

/** [raisedFill] from the base colours, for the contrast checks. */
fun raisedFillOf(base: com.iambishistha.omanote.ui.theme.OmanoteColors, dark: Boolean): Color =
    if (dark) androidx.compose.ui.graphics.lerp(base.surfaceRaised, base.navActive, 0.5f) else base.navActive

/** [raisedFill]'s edge: nav-active's border in light, nav-active itself (a fine lighter rim) in dark. */
@Composable
fun raisedEdge(): Color {
    val base = com.iambishistha.omanote.ui.theme.LocalBaseColors.current
    return if (com.iambishistha.omanote.ui.theme.LocalDarkTheme.current) base.navActive else base.navActiveBorder
}

/** The raised chrome bead: [raisedFill] under a sheen on its upper half (faint in dark), with its edge and a soft drop. */
@Composable
fun Modifier.chromeBead(shape: Shape, elevation: Dp = 3.dp): Modifier {
    val sheen = if (com.iambishistha.omanote.ui.theme.LocalDarkTheme.current) 0.06f else 0.22f
    return this
        .shadow(elevation, shape, ambientColor = Color.Black.copy(alpha = 0.18f), spotColor = Color.Black.copy(alpha = 0.28f))
        .clip(shape)
        .background(raisedFill())
        .background(Brush.verticalGradient(0f to Color.White.copy(alpha = sheen), 0.48f to Color.White.copy(alpha = sheen / 11f), 1f to Color.Transparent))
        .border(1.dp, raisedEdge(), shape)
}

/** A toggle's chosen-segment fill: the chrome bead in light; a soft, slightly faded white in dark, like the main button. */
fun segmentFillOf(base: com.iambishistha.omanote.ui.theme.OmanoteColors, dark: Boolean): Color =
    if (dark) Color(0xFFF4F4F5).copy(alpha = 0.86f) else raisedFillOf(base, false)

/** The chosen segment's label on [segmentFillOf]. */
fun segmentInkOf(base: com.iambishistha.omanote.ui.theme.OmanoteColors, dark: Boolean): Color =
    if (dark) base.actionPrimaryInk else base.navActiveInk

/** A toggle's sliding bead: [chromeBead] in light; in dark, [segmentFillOf] lit from above with a pale rim. */
@Composable
fun Modifier.segmentBead(shape: Shape): Modifier {
    if (!com.iambishistha.omanote.ui.theme.LocalDarkTheme.current) return chromeBead(shape)
    return this
        .shadow(3.dp, shape, ambientColor = Color.Black.copy(alpha = 0.25f), spotColor = Color.Black.copy(alpha = 0.35f))
        .clip(shape)
        .background(segmentFillOf(LocalBaseColors.current, true))
        .background(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.5f), 0.5f to Color.White.copy(alpha = 0f), 1f to Color(0x1A64748B)))
        .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.9f), Color.White.copy(alpha = 0.25f))), shape)
}

/** The pearl's light-to-shade, top to bottom: white in light; in dark a pale pearl, so it never reads as a hole in its fill. */
fun pearlColors(base: com.iambishistha.omanote.ui.theme.OmanoteColors, dark: Boolean): Pair<Color, Color> =
    if (dark) base.ink to base.inkMuted else base.surfaceRaised to base.surfaceMuted

/** A switch's thumb: an opaque pearl (it stays solid under a scene) lit from above. */
@Composable
private fun Modifier.pearl(shape: Shape): Modifier {
    val (top, bottom) = pearlColors(LocalBaseColors.current, com.iambishistha.omanote.ui.theme.LocalDarkTheme.current)
    return this
        .shadow(2.dp, shape, ambientColor = Color.Black.copy(alpha = 0.2f), spotColor = Color.Black.copy(alpha = 0.3f))
        .clip(shape)
        .background(Brush.verticalGradient(listOf(top, bottom)))
        .border(1.dp, Color.Black.copy(alpha = 0.06f), shape)
}

/**
 * ui.tsx's Switch in omanote chrome: a sunken track that fills with the chrome when on, and a
 * pearl that springs across (and stretches a little under the finger).
 */
@Composable
fun OSwitch(checked: Boolean, onCheckedChange: (Boolean) -> Unit, label: String, modifier: Modifier = Modifier) {
    val press = remember { MutableInteractionSource() }
    val pressed by press.collectIsPressedAsState()
    val thumbW by animateDpAsState(if (pressed) 30.dp else 24.dp, beadSpring(), label = "switch-stretch")
    val x by animateDpAsState(if (checked) TRACK_W - 3.dp - thumbW else 3.dp, beadSpring(), label = "switch-x")
    val on by animateFloatAsState(if (checked) 1f else 0f, tween(Motion.BASE, easing = Motion.EaseOut), label = "switch-fill")
    Box(
        modifier
            .size(width = TRACK_W, height = 30.dp)
            .chromeTrack(CircleShape)
            .clickable(press, indication = com.iambishistha.omanote.ui.theme.FocusRing) { onCheckedChange(!checked) }
            .semantics { contentDescription = label; role = Role.Switch; stateDescription = if (checked) "On" else "Off" },
        contentAlignment = Alignment.CenterStart,
    ) {
        Box(Modifier.fillMaxWidth().fillMaxHeight().graphicsLayer { alpha = on }.chromeBead(CircleShape, elevation = 0.dp))
        Box(Modifier.offset(x = x).size(width = thumbW, height = 24.dp).pearl(CircleShape))
    }
}

private val TRACK_W = 50.dp

/** One segment: words, an icon, or both. [description] names an icon-only segment for screen readers. */
/** [quiet]: faint ink while not chosen, for a choice that leads nowhere right now (a search kind
 *  with no matches). It keeps its place and still answers a click. */
data class ChromeSegment(val key: String, val label: String? = null, val icon: ImageVector? = null, val description: String? = label, val quiet: Boolean = false)

/**
 * Segments in a sunken track with the chrome bead sliding under the active one. [fill] spreads the
 * segments evenly across the width (the theme toggle); otherwise each is as wide as its content.
 */
@Composable
fun ChromeSegmented(
    items: List<ChromeSegment>,
    activeKey: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    fill: Boolean = false,
    height: Dp = 32.dp,
    /** How TalkBack names each segment: tabs by default; a choice of one setting passes Role.RadioButton. */
    segmentRole: Role = Role.Tab,
) {
    val c = Omanote.colors
    val dark = com.iambishistha.omanote.ui.theme.LocalDarkTheme.current
    val density = LocalDensity.current
    val bounds = remember { mutableStateMapOf<String, Pair<Dp, Dp>>() }
    val x = remember { Animatable(0.dp, Dp.VectorConverter) }
    val w = remember { Animatable(0.dp, Dp.VectorConverter) }
    val target = bounds[activeKey]
    val placed = remember { booleanArrayOf(false) }
    LaunchedEffect(target) {
        val (tx, tw) = target ?: return@LaunchedEffect
        if (!placed[0]) {
            // The first placement lands where it belongs; only changes slide.
            x.snapTo(tx); w.snapTo(tw); placed[0] = true
        } else {
            kotlinx.coroutines.coroutineScope {
                launch { x.animateTo(tx, beadSpring()) }
                launch { w.animateTo(tw, beadSpring()) }
            }
        }
    }
    // Grows with a larger font size (up to double), so the labels inside aren't clipped.
    Box(
        modifier.height(height * fontGrowth()).chromeTrack(CircleShape).padding(3.dp).semantics { contentDescription = label }
            .slideToPick(activeKey, onChange) { px -> with(density) { px.toDp() }.let { at -> bounds.entries.firstOrNull { (_, b) -> at >= b.first && at < b.first + b.second }?.key } },
    ) {
        if (target != null) Box(Modifier.offset(x = x.value).width(w.value).fillMaxHeight().segmentBead(CircleShape))
        Row(if (fill) Modifier.fillMaxWidth().fillMaxHeight() else Modifier.fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
            for (item in items) {
                val active = item.key == activeKey
                val ink by animateColorAsState(if (active) segmentInkOf(c, dark) else if (item.quiet) c.inkFaint else c.inkMuted, tween(Motion.BASE, easing = Motion.EaseOut), label = "seg-ink")
                Row(
                    Modifier
                        .then(if (fill) Modifier.weight(1f) else Modifier)
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .clickable(remember { MutableInteractionSource() }, indication = com.iambishistha.omanote.ui.theme.FocusRing) { onChange(item.key) }
                        .onGloballyPositioned { coords -> with(density) { bounds[item.key] = coords.positionInParent().x.toDp() to coords.size.width.toDp() } }
                        .semantics { role = segmentRole; selected = active; item.description?.let { contentDescription = it } }
                        .padding(horizontal = if (item.label == null) 9.dp else 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    item.icon?.let { Icon(if (active) com.iambishistha.omanote.ui.icons.Phosphor.fill(it) else it, contentDescription = null, tint = ink, modifier = Modifier.size(14.dp)) }
                    item.label?.let { Text(it, color = ink, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 1) }
                }
            }
        }
    }
}

/**
 * A segmented track's slide: press anywhere on it and drag sideways, and the choice follows the
 * finger from segment to segment, the bead gliding after it with a tick of haptics at each one
 * (as iOS's segmented controls do). A plain tap is still the segment's own click.
 */
@Composable
private fun Modifier.slideToPick(activeKey: String, onChange: (String) -> Unit, keyAt: (Float) -> String?): Modifier {
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    // The gesture outlives a composition: it reads the latest choice, callback and layout through these.
    val latestActive by androidx.compose.runtime.rememberUpdatedState(activeKey)
    val latestChange by androidx.compose.runtime.rememberUpdatedState(onChange)
    val latestKeyAt by androidx.compose.runtime.rememberUpdatedState(keyAt)
    val picked = remember { arrayOf<String?>(null) }
    fun follow(x: Float) {
        val key = latestKeyAt(x) ?: return
        if (key == (picked[0] ?: latestActive)) return
        picked[0] = key
        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
        latestChange(key)
    }
    return pointerInput(Unit) {
        detectHorizontalDragGestures(
            onDragStart = { o -> picked[0] = null; follow(o.x) },
            onDragEnd = { picked[0] = null },
            onDragCancel = { picked[0] = null },
        ) { change, _ ->
            change.consume()
            follow(change.position.x)
        }
    }
}

/**
 * A stepped slider in omanote chrome for a short, ordered set of [values] (grain, reminder lead,
 * snooze): the chrome fills the sunken track up to a pearl that the finger drags or taps along. It
 * snaps to the nearest step with a tick of haptics, springing into place on release. Each step's
 * [short] name sits under its notch, the chosen one in ink.
 */
@Composable
fun <T> StepSlider(
    values: List<T>,
    value: T,
    onChange: (T) -> Unit,
    label: String,
    short: (T) -> String,
    modifier: Modifier = Modifier,
    describe: (T) -> String = short,
) {
    val c = Omanote.colors
    val haptics = androidx.compose.ui.platform.LocalHapticFeedback.current
    val index = values.indexOf(value).coerceAtLeast(0)
    val last = (values.size - 1).coerceAtLeast(1)
    // Gestures outlive a composition: they read the latest step and callback through these.
    val shown = remember { intArrayOf(index) }
    shown[0] = index
    val latestChange by androidx.compose.runtime.rememberUpdatedState(onChange)
    fun pick(i: Int) {
        if (i == shown[0]) return
        shown[0] = i
        haptics.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
        latestChange(values[i])
    }
    androidx.compose.foundation.layout.Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        androidx.compose.foundation.layout.BoxWithConstraints(
            Modifier
                .fillMaxWidth()
                .height(32.dp)
                .semantics {
                    contentDescription = label
                    stateDescription = describe(value)
                    progressBarRangeInfo = androidx.compose.ui.semantics.ProgressBarRangeInfo(index.toFloat(), 0f..last.toFloat(), steps = (values.size - 2).coerceAtLeast(0))
                    setProgress { v -> values.getOrNull(kotlin.math.round(v).toInt())?.let(onChange); true }
                },
        ) {
            val density = LocalDensity.current
            val pad = 4.dp
            val bead = 24.dp
            val run = maxWidth - pad * 2 - bead
            val runPx = with(density) { run.toPx() }
            // Where the pearl sits, as a fraction of the run: follows the finger while dragging.
            val at = remember { Animatable(index / last.toFloat()) }
            val scope = androidx.compose.runtime.rememberCoroutineScope()
            val dragging = remember { booleanArrayOf(false) }
            LaunchedEffect(index) { if (!dragging[0]) at.animateTo(index / last.toFloat(), beadSpring()) }
            fun nearest(f: Float) = kotlin.math.round(f.coerceIn(0f, 1f) * last).toInt()
            val startPx = with(density) { (pad + bead / 2).toPx() }
            Box(
                Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .chromeTrack(CircleShape)
                    .pointerInput(values, runPx) {
                        detectTapGestures { o ->
                            val i = nearest((o.x - startPx) / runPx)
                            pick(i)
                            scope.launch { at.animateTo(i / last.toFloat(), beadSpring()) }
                        }
                    }
                    .pointerInput(values, runPx) {
                        detectHorizontalDragGestures(
                            onDragStart = { o -> dragging[0] = true; scope.launch { at.snapTo(((o.x - startPx) / runPx).coerceIn(0f, 1f)) } },
                            onDragEnd = { dragging[0] = false; val i = nearest(at.value); pick(i); scope.launch { at.animateTo(i / last.toFloat(), beadSpring()) } },
                            onDragCancel = { dragging[0] = false; scope.launch { at.animateTo(shown[0] / last.toFloat(), beadSpring()) } },
                        ) { change, dx ->
                            change.consume()
                            val next = (at.value + dx / runPx).coerceIn(0f, 1f)
                            scope.launch { at.snapTo(next) }
                            pick(nearest(next))
                        }
                    },
            ) {
                // The chrome fill, from the start to the pearl's middle.
                Box(Modifier.padding(pad).width(bead + run * at.value).fillMaxHeight().chromeBead(CircleShape, elevation = 0.dp))
                // A notch at every step.
                for (i in 0..last) {
                    val x = pad + bead / 2 + run * (i / last.toFloat()) - 2.dp
                    Box(Modifier.align(Alignment.CenterStart).offset(x = x).size(4.dp).clip(CircleShape).background(if (i / last.toFloat() <= at.value + 0.001f) c.navActiveInk.copy(alpha = 0.55f) else c.inkFaint.copy(alpha = 0.5f)))
                }
                Box(Modifier.align(Alignment.CenterStart).offset(x = pad + run * at.value).size(bead).pearl(CircleShape))
            }
        }
        // Each step's name under its notch; the ends hold to the edges so nothing spills.
        androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
            val run = maxWidth - 8.dp - 24.dp
            values.forEachIndexed { i, v ->
                val chosen = i == index
                val centre = 4.dp + 12.dp + run * (i / last.toFloat())
                Text(
                    short(v),
                    Modifier
                        .then(if (i == last) Modifier else Modifier.align(Alignment.TopStart))
                        .then(
                            when (i) {
                                0 -> Modifier
                                last -> Modifier.align(Alignment.TopEnd)
                                else -> Modifier.offset(x = centre - 30.dp).width(60.dp)
                            },
                        )
                        .clip(CircleShape)
                        .clickable(remember { MutableInteractionSource() }, indication = com.iambishistha.omanote.ui.theme.FocusRing) { pick(i) },
                    color = if (chosen) c.ink else c.inkFaint,
                    fontSize = 12.sp,
                    fontWeight = if (chosen) FontWeight.Bold else FontWeight.Medium,
                    textAlign = when (i) { 0 -> androidx.compose.ui.text.style.TextAlign.Start; last -> androidx.compose.ui.text.style.TextAlign.End; else -> androidx.compose.ui.text.style.TextAlign.Center },
                    // At large font sizes a label wraps onto a second line rather than being cut off.
                    maxLines = 2,
                )
            }
        }
    }
}

/**
 * Icon segments where only the chosen one shows its name too (the composer's kinds). Switching is
 * one short ease that drives everything at once: the old name folds away as the new one opens, and
 * the chrome bead glides from the old pill to the new, all in step. Each name's width is measured
 * up front, so every pill's width and the bead's place are worked out exactly at every moment,
 * with nothing chasing a moving target.
 */
@Composable
fun ChromeIconSwitch(
    items: List<ChromeSegment>,
    activeKey: String,
    onChange: (String) -> Unit,
    label: String,
    modifier: Modifier = Modifier,
    height: Dp = 36.dp,
) {
    val c = Omanote.colors
    val dark = com.iambishistha.omanote.ui.theme.LocalDarkTheme.current
    val density = LocalDensity.current
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val style = androidx.compose.material3.LocalTextStyle.current.merge(androidx.compose.ui.text.TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium))
    val names = remember(items, style, density) {
        items.map { item -> item.label?.let { with(density) { measurer.measure(it, style, softWrap = false).size.width.toDp() } } ?: 0.dp }
    }
    var from by remember { mutableStateOf(activeKey) }
    var to by remember { mutableStateOf(activeKey) }
    val move = remember { Animatable(1f) }
    LaunchedEffect(activeKey) {
        if (activeKey == to) return@LaunchedEffect
        from = to
        to = activeKey
        move.snapTo(0f)
        move.animateTo(1f, tween(SWITCH_MS, easing = Motion.EaseInOut))
    }
    val t = if (from == to) 1f else move.value
    // How far each pill's name is open: the new one opening, the old one folding, the rest shut.
    fun open(key: String) = when {
        key == to -> t
        key == from -> 1f - t
        else -> 0f
    }
    val widths = items.mapIndexed { i, item -> SWITCH_PAD * 2 + SWITCH_ICON + (SWITCH_GAP + names[i]) * open(item.key) }
    val starts = widths.runningFold(0.dp) { x, w -> x + w }
    val fromAt = items.indexOfFirst { it.key == from }.coerceAtLeast(0)
    val toAt = items.indexOfFirst { it.key == to }.coerceAtLeast(0)
    val beadX = androidx.compose.ui.unit.lerp(starts[fromAt], starts[toAt], t)
    val beadW = androidx.compose.ui.unit.lerp(widths[fromAt], widths[toAt], t)
    // Grows with a larger font size (up to double), so the labels inside aren't clipped.
    Box(
        modifier.height(height * fontGrowth()).chromeTrack(CircleShape).padding(3.dp).semantics { contentDescription = label }
            .slideToPick(activeKey, onChange) { px ->
                val at = with(density) { px.toDp() }
                items.indices.firstOrNull { at >= starts[it] && at < starts[it + 1] }?.let { items[it].key }
            },
    ) {
        Box(Modifier.offset(x = beadX).width(beadW).fillMaxHeight().segmentBead(CircleShape))
        Row(Modifier.fillMaxHeight(), verticalAlignment = Alignment.CenterVertically) {
            items.forEachIndexed { i, item ->
                val shown = open(item.key)
                val ink = androidx.compose.ui.graphics.lerp(c.inkMuted, segmentInkOf(c, dark), shown)
                Row(
                    Modifier
                        .width(widths[i])
                        .fillMaxHeight()
                        .clip(CircleShape)
                        .clickable(remember { MutableInteractionSource() }, indication = com.iambishistha.omanote.ui.theme.FocusRing) { onChange(item.key) }
                        .semantics { role = Role.Tab; selected = item.key == activeKey; item.description?.let { contentDescription = it } }
                        .padding(horizontal = SWITCH_PAD),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    item.icon?.let { Icon(if (item.key == activeKey) com.iambishistha.omanote.ui.icons.Phosphor.fill(it) else it, contentDescription = null, tint = ink, modifier = Modifier.size(SWITCH_ICON)) }
                    if (shown > 0f) item.label?.let {
                        Text(it, Modifier.padding(start = SWITCH_GAP).graphicsLayer { alpha = shown }, style = style, color = ink, maxLines = 1, softWrap = false, overflow = androidx.compose.ui.text.style.TextOverflow.Clip)
                    }
                }
            }
        }
    }
}

private const val SWITCH_MS = 260
private val SWITCH_PAD = 10.dp
private val SWITCH_ICON = 14.dp
private val SWITCH_GAP = 6.dp

/** How much fixed-height controls grow with the phone's font size: 1 at normal size, at most 2. */
@Composable
fun fontGrowth(): Float = LocalDensity.current.fontScale.coerceIn(1f, 2f)
