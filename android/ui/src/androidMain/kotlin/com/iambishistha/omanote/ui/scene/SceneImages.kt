package com.iambishistha.omanote.ui.scene

import com.iambishistha.omanote.ui.R

/** The painting for [id] in a theme and frame (npm run bake:scenes), or null for an unknown or retired scene. */
fun sceneDrawable(id: String, dark: Boolean, frame: SceneFrame): Int? =
    when ("$id:${if (dark) "dark" else "light"}:$frame") {
        "morning:light:Wide" -> R.drawable.scene_morning_light_wide
        "morning:light:Tall" -> R.drawable.scene_morning_light_tall
        "morning:light:Thumb" -> R.drawable.scene_morning_light_thumb
        "morning:dark:Wide" -> R.drawable.scene_morning_dark_wide
        "morning:dark:Tall" -> R.drawable.scene_morning_dark_tall
        "morning:dark:Thumb" -> R.drawable.scene_morning_dark_thumb
        "afternoon:light:Wide" -> R.drawable.scene_afternoon_light_wide
        "afternoon:light:Tall" -> R.drawable.scene_afternoon_light_tall
        "afternoon:light:Thumb" -> R.drawable.scene_afternoon_light_thumb
        "afternoon:dark:Wide" -> R.drawable.scene_afternoon_dark_wide
        "afternoon:dark:Tall" -> R.drawable.scene_afternoon_dark_tall
        "afternoon:dark:Thumb" -> R.drawable.scene_afternoon_dark_thumb
        "aurora:light:Wide" -> R.drawable.scene_aurora_light_wide
        "aurora:light:Tall" -> R.drawable.scene_aurora_light_tall
        "aurora:light:Thumb" -> R.drawable.scene_aurora_light_thumb
        "aurora:dark:Wide" -> R.drawable.scene_aurora_dark_wide
        "aurora:dark:Tall" -> R.drawable.scene_aurora_dark_tall
        "aurora:dark:Thumb" -> R.drawable.scene_aurora_dark_thumb
        "meadow:light:Wide" -> R.drawable.scene_meadow_light_wide
        "meadow:light:Tall" -> R.drawable.scene_meadow_light_tall
        "meadow:light:Thumb" -> R.drawable.scene_meadow_light_thumb
        "meadow:dark:Wide" -> R.drawable.scene_meadow_dark_wide
        "meadow:dark:Tall" -> R.drawable.scene_meadow_dark_tall
        "meadow:dark:Thumb" -> R.drawable.scene_meadow_dark_thumb
        "evening:light:Wide" -> R.drawable.scene_evening_light_wide
        "evening:light:Tall" -> R.drawable.scene_evening_light_tall
        "evening:light:Thumb" -> R.drawable.scene_evening_light_thumb
        "evening:dark:Wide" -> R.drawable.scene_evening_dark_wide
        "evening:dark:Tall" -> R.drawable.scene_evening_dark_tall
        "evening:dark:Thumb" -> R.drawable.scene_evening_dark_thumb
        "night:light:Wide" -> R.drawable.scene_night_light_wide
        "night:light:Tall" -> R.drawable.scene_night_light_tall
        "night:light:Thumb" -> R.drawable.scene_night_light_thumb
        "night:dark:Wide" -> R.drawable.scene_night_dark_wide
        "night:dark:Tall" -> R.drawable.scene_night_dark_tall
        "night:dark:Thumb" -> R.drawable.scene_night_dark_thumb
        else -> null
    }

