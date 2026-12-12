package com.iambishistha.omanote.ui.scene

import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.ui.components.ChromeSegment
import com.iambishistha.omanote.ui.components.ChromeSegmented
import com.iambishistha.omanote.ui.components.OButton
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.LocalBaseColors
import com.iambishistha.omanote.ui.theme.LocalDarkTheme
import com.iambishistha.omanote.ui.theme.Omanote
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.launch

/** What the previewer chooses: the scene, its texture and the theme (spec 2026-11-20-android-background-previewer). */
data class BackgroundChoice(val scene: String, val texture: String, val themeMode: String)

/** Off, then every scene, in picker order. */
val PREVIEW_OPTIONS: List<Pair<String, String>> = listOf("none" to "Off") + SCENES.map { it.id to it.name }

/** "Auto", as everywhere in the app: a newcomer reads "System" as a setting about the phone. */
val PREVIEW_THEMES: List<Pair<String, String>> = listOf("system" to "Auto", "light" to "Light", "dark" to "Dark")

private val THEME_WIDTH = 210.dp

/**
 * Whether every label fits whole when [perRow] segments share [width]: ChromeSegmented insets its
 * track 3dp and pads each label 12dp a side, in 13sp medium.
 */
@Composable
private fun labelsFit(labels: List<String>, width: androidx.compose.ui.unit.Dp, perRow: Int): Boolean {
    val measurer = androidx.compose.ui.text.rememberTextMeasurer()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val style = androidx.compose.material3.LocalTextStyle.current.merge(androidx.compose.ui.text.TextStyle(fontSize = 13.sp, fontWeight = FontWeight.Medium))
    val room = with(density) { ((width - 6.dp) / perRow - 24.dp).toPx() }
    return labels.all { measurer.measure(it, style, maxLines = 1, softWrap = false).size.width <= room }
}

private val THEME_ICONS = mapOf("system" to Phosphor.Monitor, "light" to Phosphor.Sun, "dark" to Phosphor.Moon)

/** The option's page; a retired or unknown scene opens on Off. */
fun previewIndexOf(scene: String): Int = PREVIEW_OPTIONS.indexOfFirst { it.first == scene }.coerceAtLeast(0)

fun previewPageDescription(index: Int): String = "${PREVIEW_OPTIONS[index].second}, background ${index + 1} of ${PREVIEW_OPTIONS.size}"

/**
 * The background, full screen: swipe through Off and the scenes; the theme switch sits at the top,
 * the name, dots, texture and [button] at the bottom. Nothing covers the painting and there's no
 * scrim. Every settled change goes to [onChange] at once, so callers apply it live. [onClose] adds
 * a × at the top left (Settings); [stepLabel] sits over the name (onboarding).
 */
@Composable
fun BackgroundPreviewer(
    choice: BackgroundChoice,
    onChange: (BackgroundChoice) -> Unit,
    button: String,
    onConfirm: () -> Unit,
    modifier: Modifier = Modifier,
    grain: String = "subtle",
    stepLabel: String? = null,
    onClose: (() -> Unit)? = null,
) {
    val c = Omanote.colors
    val dark = LocalDarkTheme.current
    val still = reducedMotion()
    // Whether the words fit is measured, not guessed from the font size: it depends on the screen width too.
    val themeWords = labelsFit(PREVIEW_THEMES.map { it.second }, THEME_WIDTH, PREVIEW_THEMES.size)
    val current by rememberUpdatedState(choice)
    val change by rememberUpdatedState(onChange)
    val pager = rememberPagerState(initialPage = previewIndexOf(choice.scene)) { PREVIEW_OPTIONS.size }
    val scope = rememberCoroutineScope()
    // Only where the pager comes to rest is applied: pages passed on the way never reach the store.
    LaunchedEffect(pager) {
        snapshotFlow { pager.settledPage }.drop(1).collect { page -> change(current.copy(scene = PREVIEW_OPTIONS[page].first)) }
    }
    fun go(page: Int) {
        val target = page.coerceIn(0, PREVIEW_OPTIONS.size - 1)
        scope.launch { if (still) pager.scrollToPage(target) else pager.animateScrollToPage(target) }
    }

    // A computer: a two-finger swipe on the touchpad (or a sideways scroll) steps one background.
    Box(modifier.fillMaxSize().then(if (com.iambishistha.omanote.platform.isDesktop) Modifier.swipeToStep { go(pager.currentPage + it) } else Modifier)) {
        HorizontalPager(
            pager,
            Modifier.fillMaxSize().testTag("background-pager").semantics {
                customActions = listOf(
                    CustomAccessibilityAction("Next background") { go(pager.currentPage + 1); true },
                    CustomAccessibilityAction("Previous background") { go(pager.currentPage - 1); true },
                )
            },
            beyondViewportPageCount = 1,
        ) { page ->
            val id = PREVIEW_OPTIONS[page].first
            Box(Modifier.fillMaxSize().background(LocalBaseColors.current.canvas).semantics { contentDescription = previewPageDescription(page); selected = page == pager.settledPage }) {
                // Off is the plain canvas with the texture, as the app draws it.
                if (id == "none") PlainBackdrop(dark, choice.texture, grain)
                else {
                    SceneBackdrop(id, dark, grain = grain, texture = choice.texture)
                    if (page == pager.settledPage) SceneMotion(id, dark)
                }
            }
        }

        // Top: × (Settings only) and the theme switch, centred.
        Box(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 12.dp, vertical = 14.dp), contentAlignment = Alignment.Center) {
            if (onClose != null) {
                Box(
                    Modifier
                        .align(Alignment.CenterStart)
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(c.surface)
                        .border(1.dp, c.line, CircleShape)
                        .clickable(onClick = onClose)
                        .semantics { contentDescription = "Close"; role = Role.Button },
                    contentAlignment = Alignment.Center,
                ) { Icon(Phosphor.X, contentDescription = null, tint = c.ink, modifier = Modifier.size(18.dp)) }
            }
            // Where the words don't fit (large font sizes), the switch shows its icons, and TalkBack
            // still reads Auto, Light and Dark.
            ChromeSegmented(
                items = PREVIEW_THEMES.map { (mode, name) -> if (!themeWords) ChromeSegment(mode, icon = THEME_ICONS.getValue(mode), description = name) else ChromeSegment(mode, name) },
                activeKey = choice.themeMode,
                onChange = { mode -> change(current.copy(themeMode = mode)) },
                label = "Theme",
                modifier = Modifier.width(THEME_WIDTH),
                fill = true,
                height = 34.dp,
                segmentRole = Role.RadioButton,
            )
        }

        // Bottom: the name, dots, texture and the button.
        // A computer has no swipe: arrows at the sides step through the backgrounds.
        if (com.iambishistha.omanote.platform.isDesktop) {
            for ((step, icon) in listOf(-1 to com.iambishistha.omanote.ui.icons.Phosphor.CaretLeft, 1 to com.iambishistha.omanote.ui.icons.Phosphor.CaretRight)) {
                val target = pager.currentPage + step
                if (target in 0 until PREVIEW_OPTIONS.size) {
                    Box(
                        Modifier.align(if (step < 0) Alignment.CenterStart else Alignment.CenterEnd).padding(horizontal = 20.dp)
                            .size(48.dp).clip(androidx.compose.foundation.shape.CircleShape)
                            .background(com.iambishistha.omanote.ui.theme.Omanote.colors.surface.copy(alpha = 0.7f))
                            .clickable { go(target) },
                        contentAlignment = Alignment.Center,
                    ) {
                        androidx.compose.material3.Icon(icon, contentDescription = if (step < 0) "Previous background" else "Next background", tint = com.iambishistha.omanote.ui.theme.Omanote.colors.ink, modifier = Modifier.size(22.dp))
                    }
                }
            }
        }
        Column(Modifier.align(Alignment.BottomCenter).widthIn(max = com.iambishistha.omanote.ui.shell.StepMaxWidth).fillMaxWidth().navigationBarsPadding().padding(start = 24.dp, end = 24.dp, bottom = 30.dp)) {
            if (stepLabel != null) Text(stepLabel, color = c.inkMuted, fontSize = 13.sp, fontWeight = FontWeight.Bold)
            // A polite live region, so TalkBack says the new scene after a swipe or an action.
            Text(PREVIEW_OPTIONS[pager.currentPage].second, Modifier.padding(top = 4.dp).semantics { liveRegion = LiveRegionMode.Polite }, color = c.ink, fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold)
            Row(Modifier.padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(0.dp), verticalAlignment = Alignment.CenterVertically) {
                PREVIEW_OPTIONS.forEachIndexed { i, (_, name) ->
                    val on = i == pager.currentPage
                    // A 24dp touch target around each 7dp dot.
                    Box(
                        Modifier
                            .size(width = if (on) 34.dp else 19.dp, height = 24.dp)
                            .clickable { go(i) }
                            .semantics { contentDescription = "Show $name"; role = Role.Button; selected = on },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(Modifier.size(width = if (on) 22.dp else 7.dp, height = 7.dp).clip(CircleShape).background(if (on) c.ink else c.inkMuted.copy(alpha = 0.35f)))
                    }
                }
            }
            Text("Texture", Modifier.padding(top = 14.dp, bottom = 8.dp), color = c.inkMuted, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            // Where four words don't fit in one row (large font sizes, narrow phones): two rows of two,
            // one choice across both.
            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth()) {
                val oneRow = labelsFit(TEXTURE_LABELS.map { it.second }, maxWidth, TEXTURE_LABELS.size)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (row in if (oneRow) listOf(TEXTURE_LABELS) else TEXTURE_LABELS.chunked(2)) {
                        ChromeSegmented(
                            items = row.map { ChromeSegment(it.first, it.second) },
                            activeKey = choice.texture,
                            onChange = { t -> change(current.copy(texture = t)) },
                            label = "Texture",
                            modifier = Modifier.fillMaxWidth(),
                            fill = true,
                            height = 36.dp,
                            segmentRole = Role.RadioButton,
                        )
                    }
                }
            }
            Spacer(Modifier.height(22.dp))
            OButton(button, onConfirm, Modifier.fillMaxWidth(), large = true)
        }
    }
}

/**
 * Horizontal scrolling (a touchpad's two-finger swipe, shift + wheel, or Linux's buttons 4 and 5) as one step per gesture:
 * once the swipe has gone [SWIPE_STEP] one way, [onStep] gets +1 (towards the right) or -1, and
 * the rest of that gesture is ignored until the scroll events stop for [SWIPE_GAP_MS].
 */
internal fun Modifier.swipeToStep(onStep: (Int) -> Unit): Modifier = pointerInput(Unit) {
    var sum = 0f
    var stepped = false
    var last = 0L
    awaitPointerEventScope {
        while (true) {
            val e = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
            val d = when {
                e.type == androidx.compose.ui.input.pointer.PointerEventType.Scroll -> e.changes.fold(androidx.compose.ui.geometry.Offset.Zero) { acc, c -> acc + c.scrollDelta }
                // On Linux (X11, XWayland) Java reports a sideways touchpad scroll as presses of
                // mouse buttons 4 and 5 (Back and Forward).
                com.iambishistha.omanote.platform.sidewaysButton(e) != 0 -> androidx.compose.ui.geometry.Offset(SWIPE_STEP * com.iambishistha.omanote.platform.sidewaysButton(e), 0f)
                else -> continue
            }
            if (kotlin.math.abs(d.x) <= kotlin.math.abs(d.y)) continue
            val now = e.changes.first().uptimeMillis
            if (now - last > SWIPE_GAP_MS) { sum = 0f; stepped = false }
            last = now
            e.changes.forEach { it.consume() }
            if (stepped) continue
            sum += d.x
            if (kotlin.math.abs(sum) >= SWIPE_STEP) { stepped = true; onStep(if (sum > 0) 1 else -1) }
        }
    }
}

/** How far (in scroll units) a sideways swipe goes before it steps, and the pause that ends a swipe. */
private const val SWIPE_STEP = 1f
private const val SWIPE_GAP_MS = 250L
