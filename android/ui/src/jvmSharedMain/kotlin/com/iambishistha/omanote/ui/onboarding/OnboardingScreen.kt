package com.iambishistha.omanote.ui.onboarding

import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.contentDescription
import com.iambishistha.omanote.ui.components.fadingVerticalScroll

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.draw.blur
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.data.prefs.UserSettingsStore
import com.iambishistha.omanote.ui.components.OButton
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.theme.Omanote

/** Welcome, Name, Make it yours (the web's passphrase and connect steps don't apply here). */
private const val LAST_STEP = 2

/**
 * The first run (spec 2026-11-15-android-onboarding-design): the Welcome over Northern lights,
 * then the name, then theme, background and texture. The step is saved on every move, so a killed
 * app resumes where it was; the Welcome animates only when the run starts there, not after Back.
 */
@Composable
fun OnboardingScreen(store: UserSettingsStore, onFinish: () -> Unit = {}) {
    val settings by store.settings.collectAsState()
    val step = settings.onboardingStep.coerceIn(0, LAST_STEP)
    val animateWelcome = androidx.compose.runtime.remember { step == 0 }
    fun go(next: Int) = store.update { it.copy(onboardingStep = next) }
    // [onFinish] starts the walkthrough as the canvas comes up.
    fun finish() { onFinish(); store.update { it.copy(onboardingCompleted = true, onboardingStep = 0) } }
    // The scene behind every step, and the picker's start: Northern lights, unless one was already chosen.
    androidx.compose.runtime.LaunchedEffect(Unit) {
        com.iambishistha.omanote.domain.seedWelcomeScene(settings)?.let { seeded -> store.update { seeded } }
    }
    // System back steps back through the flow; from the Welcome it leaves, as before.
    androidx.activity.compose.BackHandler(enabled = step > 0) { go(step - 1) }
    // Each step hands to the next the way the Welcome arrives: the old one blurs, fades and lifts
    // away, the new one rises out of a blur a beat later. Back plays it in reverse. Still under
    // reduced motion.
    val still = com.iambishistha.omanote.ui.scene.reducedMotion()
    androidx.compose.animation.AnimatedContent(
        targetState = step,
        transitionSpec = {
            if (still) androidx.compose.animation.EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.None
            else {
                val forward = targetState > initialState
                val enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(700, delayMillis = 260, easing = StepEase)) +
                    androidx.compose.animation.slideInVertically(androidx.compose.animation.core.tween(800, delayMillis = 260, easing = StepEase)) { h -> if (forward) h / 30 else -h / 30 }
                val exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(380, easing = StepEase)) +
                    androidx.compose.animation.slideOutVertically(androidx.compose.animation.core.tween(420, easing = StepEase)) { h -> if (forward) -h / 40 else h / 40 }
                enter togetherWith exit
            }
        },
        label = "onboarding-step",
    ) { s ->
        val blur by transition.animateDp(transitionSpec = { androidx.compose.animation.core.tween(if (targetState == androidx.compose.animation.EnterExitState.Visible) 900 else 400, easing = StepEase) }, label = "step-blur") { state ->
            if (state == androidx.compose.animation.EnterExitState.Visible || still) 0.dp else 14.dp
        }
        Box(Modifier.fillMaxSize().then(if (blur > 0.1.dp) Modifier.blur(blur, androidx.compose.ui.draw.BlurredEdgeTreatment.Unbounded) else Modifier)) {
    if (s == 0) {
            val painted by com.iambishistha.omanote.ui.scene.ScenePainted.painted.collectAsState()
            // A painting that never arrives (a failed decode) mustn't hold the Welcome back: 1.5s at most, as the splash.
            var waited by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
            androidx.compose.runtime.LaunchedEffect(Unit) { kotlinx.coroutines.delay(1_500); waited = true }
            WelcomeStep(
                settings.backgroundScene,
                com.iambishistha.omanote.ui.theme.LocalDarkTheme.current,
                animate = animateWelcome,
                onStart = { go(1) },
                // Without a painting to wait for (Off, or one that failed), start straight away.
                ready = painted || waited || com.iambishistha.omanote.ui.scene.sceneMovement(settings.backgroundScene) == null,
            )
            return@AnimatedContent
        }
        // Make it yours: the full-screen background previewer (spec 2026-11-20-android-background-previewer).
        if (s >= LAST_STEP) {
            com.iambishistha.omanote.ui.scene.BackgroundPreviewer(
                com.iambishistha.omanote.ui.scene.BackgroundChoice(settings.backgroundScene, settings.texture, settings.themeMode),
                onChange = { c -> store.update { it.copy(backgroundScene = c.scene, texture = c.texture, themeMode = c.themeMode) } },
                button = "Done",
                onConfirm = ::finish,
                grain = settings.sceneGrain,
                stepLabel = "Make it yours",
            )
            return@AnimatedContent
        }
        // The name step. imePadding: the button rides above the keyboard while the name is typed.
        val side = Modifier.padding(horizontal = PAGE_SIDE)
        Column(Modifier.align(Alignment.TopCenter).widthIn(max = com.iambishistha.omanote.ui.shell.StepMaxWidth).fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
            Column(Modifier.weight(1f).fadingVerticalScroll(bottom = com.iambishistha.omanote.ui.components.EDGE_FADE).padding(top = 72.dp, bottom = com.iambishistha.omanote.ui.components.EDGE_FADE + 8.dp)) {
                // The bottom padding lets the last row scroll clear of the fade, so nothing looks cut off.
                Column(side) {
                    Title("What's your name?")
                    com.iambishistha.omanote.ui.profile.ProfilePhotoField(Modifier.padding(top = 28.dp), size = 72.dp)
                    NameField(
                        settings.displayName,
                        onChange = { name -> store.update { it.copy(displayName = name.take(com.iambishistha.omanote.domain.MAX_NAME_LENGTH)) } },
                        modifier = Modifier.padding(top = 24.dp),
                        label = "",
                        hint = "Shown in your greeting.",
                    )
                }
            }
            // One full-width button, no Back: nothing here is worth going back for (system Back still steps back).
            OButton("Continue", { go(s + 1) }, Modifier.fillMaxWidth().padding(horizontal = PAGE_SIDE, vertical = 16.dp), large = true)
        }
        }
    }
}

private val PAGE_SIDE = 28.dp
private val StepEase = androidx.compose.animation.core.CubicBezierEasing(0.22f, 0.61f, 0.36f, 1f)

@Composable
private fun Title(text: String) =
    Text(text, color = Omanote.colors.ink, fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold)



/** A first name for the canvas's greeting. Optional, changeable in Settings. */
@Composable
fun NameField(value: String, onChange: (String) -> Unit, modifier: Modifier = Modifier, label: String = "Your name", hint: String = "Shown in your greeting. Optional.") {
    com.iambishistha.omanote.ui.components.OField(
        value,
        { onChange(it.replace("\n", "")) },
        modifier,
        label = label,
        placeholder = "Your first name",
        hint = hint,
        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
            capitalization = androidx.compose.ui.text.input.KeyboardCapitalization.Words,
            imeAction = androidx.compose.ui.text.input.ImeAction.Done,
        ),
        description = "Your first name",
    )
}
