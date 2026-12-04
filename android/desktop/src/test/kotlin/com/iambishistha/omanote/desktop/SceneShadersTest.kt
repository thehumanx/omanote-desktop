package com.iambishistha.omanote.desktop

import com.iambishistha.omanote.ui.scene.textureCompiles
import org.junit.Assert.assertTrue
import org.junit.Test

/** The phone's texture shaders build under the desktop's Skia (else a texture would silently draw nothing). */
class SceneShadersTest {
    @Test fun everyTextureBuilds() {
        for (t in listOf("grain", "paper", "halftone")) assertTrue(t, textureCompiles(t))
    }
}
