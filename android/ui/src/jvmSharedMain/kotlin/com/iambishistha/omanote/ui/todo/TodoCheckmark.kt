package com.iambishistha.omanote.ui.todo

import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.LocalBaseColors
import com.iambishistha.omanote.ui.theme.LocalSceneOn
import com.iambishistha.omanote.ui.theme.Omanote

/**
 * TodoCheckmark: a 20dp circle in a box as tall as a line of text (24dp), so rows sit close; taps
 * still land in a 48dp area, which Compose gives any small tappable thing. Open, it's a soft
 * raised disc; done, it's the dark nav-active chrome with a check.
 */
@Composable
fun TodoCheckmark(checked: Boolean, onClick: (() -> Unit)?, modifier: Modifier = Modifier, dashed: Boolean = false) {
    val c = Omanote.colors
    val shape = CircleShape
    Box(
        // The circle sits flush with the row's left edge (lined up with headings and labels), in a
        // box as tall as the line and just wide enough to keep the gap to the text.
        modifier
            .width(MARK_BOX_WIDTH)
            .height(24.dp)
            .clip(androidx.compose.foundation.shape.RoundedCornerShape(8.dp))
            .clickable(enabled = onClick != null) { onClick?.invoke() }
            .semantics {
                contentDescription = "Tick todo"
                stateDescription = if (checked) "done" else "open"
                role = Role.Checkbox
            },
        contentAlignment = Alignment.CenterStart,
    ) {
        val chrome = if (!checked && dashed) {
            // Not due yet: a dashed ring, no fill (still tappable to finish it early).
            // Faded, so a later todo's circle sits back rather than standing out.
            val ring = c.inkFaint.copy(alpha = c.inkFaint.alpha * 0.55f)
            Modifier.drawBehind {
                drawCircle(ring, radius = size.minDimension / 2 - 0.75.dp.toPx(), style = androidx.compose.ui.graphics.drawscope.Stroke(1.5.dp.toPx(), pathEffect = androidx.compose.ui.graphics.PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 2.5.dp.toPx()))))
            }
        } else if (checked) {
            // Light: the dark chrome gradient. Dark: the quiet raised fill (the light-mode gradient ends
            // near white there, washing the tick out).
            val fill = if (com.iambishistha.omanote.ui.theme.LocalDarkTheme.current) SolidColor(com.iambishistha.omanote.ui.components.raisedFill())
                else Brush.linearGradient(listOf(c.navActive, c.actionPrimaryHover))
            Modifier.shadow(2.dp, shape).clip(shape).background(fill).border(1.dp, com.iambishistha.omanote.ui.components.raisedEdge(), shape)
        } else if (LocalSceneOn.current) {
            // Under a scene the open box is a pane of glass (index.css): the plain surface at 35%,
            // an ink border at 28%, and no shadow, which would show through as a grey square.
            val base = LocalBaseColors.current
            Modifier.clip(shape).background(base.surface.copy(alpha = 0.35f)).border(1.dp, base.ink.copy(alpha = 0.28f), shape)
        } else {
            Modifier.shadow(1.dp, shape).clip(shape).background(Brush.linearGradient(listOf(c.surfaceRaised, c.surfaceMuted))).border(1.dp, c.lineStrong, shape)
        }
        Box(Modifier.padding(start = MARK_INSET).size(20.dp).then(chrome), contentAlignment = Alignment.Center) {
            if (checked) Icon(Phosphor.Check, contentDescription = null, tint = c.navActiveInk, modifier = Modifier.size(14.dp))
        }
    }
}

/**
 * In a Row, sets a checkmark's middle on the middle of the letters of the first line beside it
 * (pair it with `Modifier.alignBy(FirstBaseline)` on that text). Centring the boxes isn't enough:
 * Lato sits its letters high in a line, so text looked a little above the circle. The letters'
 * middle is taken halfway between the x-height and the cap height, about 0.31em above the
 * baseline; a wrapped todo keeps its circle on the first line. Pass the text's [FirstLine] so the
 * desktop's misreported baseline is allowed for.
 */
@Composable
fun androidx.compose.foundation.layout.RowScope.onFirstLine(fontSize: androidx.compose.ui.unit.TextUnit, line: FirstLine? = null): Modifier {
    val lift = with(androidx.compose.ui.platform.LocalDensity.current) { fontSize.toPx() * LETTER_MIDDLE }
    return Modifier.alignBy { it.measuredHeight / 2 + kotlin.math.round(lift - (line?.top ?: 0f)).toInt() }
}

/**
 * The text beside a checkmark, as it's drawn: give it [onTextLayout] and pass this to [onFirstLine].
 * On desktop a text with a line height leaves room above its first line (2-3dp) and reports its
 * first baseline without it, so its letters sit that much below the baseline the row aligns to and
 * the circle looked high beside them. This measures that room so the circle can follow the letters.
 */
class FirstLine {
    internal var top by androidx.compose.runtime.mutableFloatStateOf(0f)
    val onTextLayout: (androidx.compose.ui.text.TextLayoutResult) -> Unit = { r ->
        if (com.iambishistha.omanote.platform.isDesktop && r.lineCount > 0) top = r.getLineTop(0).coerceAtLeast(0f)
    }
}

@Composable
fun rememberFirstLine(): FirstLine = androidx.compose.runtime.remember { FirstLine() }

/** Halfway between Lato's x-height (0.506em) and cap height (0.723em), halved: the letters' middle above the baseline. */
private const val LETTER_MIDDLE = 0.31f

/**
 * A row's leading icon at the todo checkmark's size and place (flush left, 20dp), on a soft
 * rounded square, so events, Continue and todos line their icons and text up the same way.
 */
@Composable
fun RowGlyph(icon: androidx.compose.ui.graphics.vector.ImageVector, modifier: Modifier = Modifier) {
    val c = Omanote.colors
    Box(modifier.width(MARK_BOX_WIDTH).height(32.dp), contentAlignment = Alignment.CenterStart) {
        // Drawn like an open checkmark (raised fill, a 1dp edge), so it reads the same size as one.
        val shape = androidx.compose.foundation.shape.RoundedCornerShape(6.dp)
        Box(
            Modifier
                .padding(start = MARK_INSET)
                .size(20.dp)
                .shadow(1.dp, shape)
                .clip(shape)
                .background(Brush.linearGradient(listOf(c.surfaceRaised, c.surfaceMuted)))
                .border(1.dp, c.lineStrong, shape),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = c.inkMuted, modifier = Modifier.size(13.dp))
        }
    }
}

/** The checkmark's (and a row icon's) box: the 20dp mark set in a little, then room before the text. */
private val MARK_BOX_WIDTH = 30.dp

/** How far the mark sits in from the row's edge, so a round mark doesn't look further out than the text column. */
private val MARK_INSET = 4.dp
