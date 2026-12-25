package com.iambishistha.omanote.desktop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import com.iambishistha.omanote.ui.scene.SceneBackdrop
import org.junit.Rule
import org.junit.Test

/** Switching the theme or the scene shows the new painting (desktop once kept the first one). */
class ScenePaintingTest {
    @get:Rule val rule = createComposeRule()

    @Test fun themeAndSceneChangesShowTheNewPainting() {
        var scene by mutableStateOf("night")
        var dark by mutableStateOf(true)
        rule.setContent { SceneBackdrop(scene, dark) }
        rule.waitUntil(5_000) { runCatching { rule.onNodeWithTag("scene-painting:night-dark").assertExists() }.isSuccess }
        dark = false
        rule.waitUntil(5_000) { runCatching { rule.onNodeWithTag("scene-painting:night-light").assertExists() }.isSuccess }
        scene = "evening"
        rule.waitUntil(5_000) { runCatching { rule.onNodeWithTag("scene-painting:evening-light").assertExists() }.isSuccess }
        rule.onNodeWithTag("scene-painting:night-light").assertDoesNotExist()
    }
}
