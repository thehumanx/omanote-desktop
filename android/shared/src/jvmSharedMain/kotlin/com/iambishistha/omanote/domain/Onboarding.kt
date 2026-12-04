package com.iambishistha.omanote.domain

/** The background a first run starts with, behind the Welcome and after it: Northern lights. */
const val FIRST_RUN_SCENE = "aurora"

/**
 * The settings with the first-run scene filled in, for a first run that hasn't chosen a background
 * yet; null when nothing should change. MainActivity applies it before the first frame, so the
 * splash hands straight to the painting instead of a plain page.
 */
fun seedWelcomeScene(settings: UserSettings): UserSettings? =
    if (!settings.onboardingCompleted && settings.onboardingStep == 0 && settings.backgroundScene == "none") settings.copy(backgroundScene = FIRST_RUN_SCENE) else null
