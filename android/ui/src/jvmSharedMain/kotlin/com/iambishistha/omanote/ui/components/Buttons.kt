package com.iambishistha.omanote.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.ui.theme.Omanote
import androidx.compose.foundation.layout.size

/** The web's Button variants (src/components/ui.tsx). */
enum class ButtonVariant { Default, Soft, Ghost, Danger }

/** True on a card as grey as a soft button (light theme): the button goes a shade darker so it shows. */
val LocalOnGreyCard = androidx.compose.runtime.staticCompositionLocalOf { false }

/** A button's fill and label for [variant]. */
fun buttonColors(c: com.iambishistha.omanote.ui.theme.OmanoteColors, variant: ButtonVariant, dark: Boolean = false): Pair<Color, Color> = when (variant) {
    // The main action: near-black in light, white in dark.
    ButtonVariant.Default -> c.actionPrimary to c.actionPrimaryInk
    // In dark, white at 20%: it shows on any painting or tinted surface instead of blending in.
    ButtonVariant.Soft -> (if (dark) Color.White.copy(alpha = 0.2f) else c.surfaceMuted) to c.ink
    ButtonVariant.Ghost -> Color.Transparent to c.inkMuted
    ButtonVariant.Danger -> c.dangerSolid to c.dangerSolidInk
}

/**
 * The one button. A pill: fully round ends. The main one ([ButtonVariant.Default]) is chrome, lit
 * from above: near-black with a soft sheen in light, white with a cool steel falloff in dark. The
 * label sits in the middle, so a stretched button (a weight, full width) still reads as a button.
 * [large] is the tall one for a screen's main step (onboarding, the tour). [dimDisabled] false keeps
 * a disabled button at full strength, for one that fades in on its own (the Welcome's Get started).
 */
@Composable
fun OButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    variant: ButtonVariant = ButtonVariant.Default,
    enabled: Boolean = true,
    icon: androidx.compose.ui.graphics.vector.ImageVector? = null,
    large: Boolean = false,
    dimDisabled: Boolean = true,
) {
    val c = Omanote.colors
    val dark = Omanote.dark
    val shape = CircleShape
    val (usual, ink) = buttonColors(c, variant, dark)
    val bg = if (variant == ButtonVariant.Soft && !dark && LocalOnGreyCard.current) c.ink.copy(alpha = 0.08f) else usual
    var m = modifier.alpha(if (enabled || !dimDisabled) 1f else 0.4f)
    if (variant == ButtonVariant.Default) {
        m = m.shadow(if (large) 6.dp else 3.dp, shape, ambientColor = Color.Black.copy(alpha = 0.25f), spotColor = Color.Black.copy(alpha = 0.3f))
    }
    m = m.clip(shape).background(bg)
    if (variant == ButtonVariant.Default) {
        m = if (dark) {
            // White chrome: bright at the top, a cool steel shade toward the foot, a hairline edge.
            m.background(Brush.verticalGradient(0f to Color.White, 0.5f to Color.White.copy(alpha = 0f), 1f to Color(0x2E64748B)))
                .border(1.dp, Brush.verticalGradient(listOf(Color.White, Color(0x3364748B))), shape)
        } else {
            m.background(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.18f), 0.44f to Color.White.copy(alpha = 0f)))
                .border(1.dp, c.navActiveBorder, shape)
        }
    }
    m = m.clickable(enabled = enabled, role = Role.Button, onClick = onClick)
        .heightIn(min = if (large) 52.dp else 40.dp)
        // An icon brings empty space of its own, so its side takes less.
        .padding(start = if (icon != null) (if (large) 18.dp else 14.dp) else if (large) 24.dp else 18.dp, end = if (large) 24.dp else 18.dp)
    val size = if (large) 16.sp else 14.sp
    Row(m, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)) {
        // A leading icon (the web's `<Plus /> Log your event`): the icon at the text's size, 6dp before it.
        if (icon != null) androidx.compose.material3.Icon(icon, contentDescription = null, tint = ink, modifier = Modifier.size(if (large) 16.dp else 14.dp))
        Text(text, color = ink, fontSize = size, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1)
    }
}
