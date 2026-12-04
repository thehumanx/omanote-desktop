package com.iambishistha.omanote.ui.onboarding

import androidx.compose.foundation.layout.widthIn
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.ui.scene.SceneMotion
import com.iambishistha.omanote.ui.scene.reducedMotion
import com.iambishistha.omanote.ui.theme.LocalTitleFont
import com.iambishistha.omanote.ui.theme.Omanote

/** The reveal's ease (the lab's cubic-bezier(.22,.61,.36,1)): quick to start, long gentle settle. */
private val Settle = CubicBezierEasing(0.22f, 0.61f, 0.36f, 1f)

/** When each piece starts and how long it takes, in ms (the onboarding lab). */
private const val AT_WELCOME = 250
private const val AT_TO = 520
private const val AT_BRAND = 900
private const val AT_LINE = 2300
private const val AT_BUTTON = 3500
private const val WORD_MS = 1100
private const val BUTTON_MS = 900
private const val END_MS = AT_BUTTON + BUTTON_MS

/**
 * The first-run Welcome (spec 2026-11-15-android-onboarding-design): over the scene's slow movement,
 * "Welcome to", then "omanote", then "A canvas for your thoughts." rise in one after another, each
 * from transparent and soft to sharp; "Get started" follows and only works once it's there.
 * [animate] false (coming back from the next step) or reduced motion: everything at once.
 */
@Composable
fun WelcomeStep(scene: String, dark: Boolean, animate: Boolean, onStart: () -> Unit, ready: Boolean = true) {
    val c = Omanote.colors
    val play = animate && !reducedMotion()
    val clock = remember { Animatable(if (play) 0f else END_MS.toFloat()) }
    // The reveal starts once the painting is on screen ([ready]), so nothing rises over a blank page.
    LaunchedEffect(play, ready) { if (play && ready) clock.animateTo(END_MS.toFloat(), tween(END_MS, easing = LinearEasing)) }
    fun progress(at: Int, ms: Int) = Settle.transform(((clock.value - at) / ms).coerceIn(0f, 1f))
    // Rises 10dp and comes into focus; the blur only where the platform can draw it (Android 12+).
    fun Modifier.rise(p: Float) = graphicsLayer { alpha = p; translationY = (1f - p) * 10.dp.toPx() }
        .then(if (p < 1f) Modifier.blur((8f * (1f - p)).dp, androidx.compose.ui.draw.BlurredEdgeTreatment.Unbounded) else Modifier)

    Box(Modifier.fillMaxSize()) {
        // Full screen, like the painting under it, so the movement lines up with what's painted.
        SceneMotion(scene, dark)
        BoxWithConstraints(Modifier.fillMaxSize().statusBarsPadding()) {
            // In the open sky, clear of the sun and moon: the highest body sits about 38% down a
            // portrait screen, so the three lines end well above it.
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(top = maxHeight * 0.12f)
                    .padding(horizontal = 28.dp)
                    .clearAndSetSemantics { heading(); text = AnnotatedString("Welcome to omanote. A canvas for your thoughts.") },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                    // Full ink, as the lab: lighter greys lose contrast over the paintings' mid-sky.
                    Text("Welcome", Modifier.rise(progress(AT_WELCOME, WORD_MS)), color = c.ink, fontSize = 34.sp, lineHeight = 42.sp)
                    Text("to", Modifier.rise(progress(AT_TO, WORD_MS)), color = c.ink, fontSize = 34.sp, lineHeight = 42.sp)
                }
                Text("omanote", Modifier.rise(progress(AT_BRAND, WORD_MS)), color = c.ink, fontFamily = LocalTitleFont.current, fontSize = 46.sp, lineHeight = 54.sp, fontWeight = FontWeight.Bold)
                Text("A canvas for your thoughts.", Modifier.padding(top = 18.dp).rise(progress(AT_LINE, WORD_MS)), color = c.inkMuted, fontSize = 16.sp)
            }
        }
        val button = progress(AT_BUTTON, BUTTON_MS)
        val ready = button >= 0.99f
        com.iambishistha.omanote.ui.components.OButton(
            "Get started",
            onStart,
            Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(start = 28.dp, end = 28.dp, bottom = 56.dp)
                .widthIn(max = com.iambishistha.omanote.ui.shell.StepMaxWidth)
                .fillMaxWidth()
                .rise(button),
            enabled = ready,
            large = true,
            // It rises in on its own; dimming it too would make it jump at the end.
            dimDisabled = false,
        )
    }
}
