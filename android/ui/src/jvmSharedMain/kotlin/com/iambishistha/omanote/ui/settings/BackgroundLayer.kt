package com.iambishistha.omanote.ui.settings

import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.semantics.clearAndSetSemantics
import com.iambishistha.omanote.domain.UserSettings
import com.iambishistha.omanote.ui.scene.BackgroundChoice
import com.iambishistha.omanote.ui.scene.BackgroundPreviewer

/**
 * Settings' Background, full screen over the app (spec 2026-11-20-android-background-previewer).
 * Every choice applies live through [apply]; Use this keeps it, × and Back put back what was
 * there when it opened. That first choice is saved with the screen, so a rotation keeps it.
 * Raising [closeRequests] closes it as × does.
 */
@Composable
fun BackgroundLayer(open: Boolean, settings: UserSettings, apply: (BackgroundChoice) -> Unit, onDone: () -> Unit, closeRequests: Int = 0) {
    if (!open) return
    val before = rememberSaveable { listOf(settings.backgroundScene, settings.texture, settings.themeMode) }
    val restore = {
        apply(BackgroundChoice(before[0], before[1], before[2]))
        onDone()
    }
    BackHandler(onBack = restore)
    // [closeRequests] goes up when something else takes over (a reminder opening its todo): close as × does.
    val seen = rememberSaveable { closeRequests }
    androidx.compose.runtime.LaunchedEffect(closeRequests) { if (closeRequests != seen) restore() }
    BackgroundPreviewer(
        BackgroundChoice(settings.backgroundScene, settings.texture, settings.themeMode),
        onChange = apply,
        button = "Use this",
        onConfirm = onDone,
        grain = settings.sceneGrain,
        onClose = restore,
    )
}

/** For the app beneath the layer: while it's open, TalkBack can't reach the hidden screen. */
fun androidx.compose.ui.Modifier.coveredByBackgroundLayer(open: Boolean): androidx.compose.ui.Modifier =
    if (open) this.then(androidx.compose.ui.Modifier.clearAndSetSemantics {}) else this
