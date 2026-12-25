package com.iambishistha.omanote.desktop.update

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.iambishistha.omanote.platform.MenuHost
import com.iambishistha.omanote.ui.update.LocalUpdates
import com.iambishistha.omanote.ui.update.Release
import com.iambishistha.omanote.ui.update.ReleaseAsset
import com.iambishistha.omanote.ui.update.UpdateLine
import com.iambishistha.omanote.ui.update.UpdateState
import com.iambishistha.omanote.ui.update.UpdatesHost
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class UpdateLineTest {
    @get:Rule val rule = createComposeRule()

    private class FakeUpdates(state: UpdateState) : UpdatesHost {
        override val state = MutableStateFlow(state)
        override val autoCheck: StateFlow<Boolean> = MutableStateFlow(true)
        override val version = "1.0.0"
        override val canAddMenuEntry: StateFlow<Boolean> = MutableStateFlow(false)
        var installs = 0
        override fun setAutoCheck(on: Boolean) = Unit
        override fun checkNow() = Unit
        override fun install() { installs++ }
        override fun addMenuEntry() = Unit
    }

    @Test fun anUpdateShowsItsNotesAndInstallsOnRequest() {
        val release = Release("1.0.1", "Faster sync.", mapOf("linux-appimage" to ReleaseAsset("u", 1, "00")))
        val updates = FakeUpdates(UpdateState.Available(release, release.assets.getValue("linux-appimage")))
        rule.setContent {
            CompositionLocalProvider(LocalUpdates provides updates) {
                UpdateLine(full = true)
                MenuHost()
            }
        }
        rule.onNodeWithText("Update ready, v1.0.1").performClick()
        rule.onNodeWithText("Faster sync.").assertExists()
        rule.onNodeWithText("Install and restart").performClick()
        assertEquals(1, updates.installs)
    }

    @Test fun theNotesStayWhileItDownloads() {
        val release = Release("1.0.1", "Faster sync.", mapOf("linux-appimage" to ReleaseAsset("u", 1, "00")))
        val updates = FakeUpdates(UpdateState.Available(release, release.assets.getValue("linux-appimage")))
        rule.setContent {
            CompositionLocalProvider(LocalUpdates provides updates) {
                UpdateLine(full = true)
                MenuHost()
            }
        }
        rule.onNodeWithText("Update ready, v1.0.1").performClick()
        for (state in listOf(UpdateState.Downloading(0.4f), UpdateState.Failed("No connection."))) {
            updates.state.value = state
            rule.onNodeWithText("omanote 1.0.1").assertExists()
            rule.onNodeWithText("Faster sync.").assertExists()
        }
    }

    @Test fun nothingShowsWithoutAnUpdate() {
        rule.setContent {
            CompositionLocalProvider(LocalUpdates provides FakeUpdates(UpdateState.Idle)) { UpdateLine(full = true) }
        }
        rule.onNodeWithText("Update ready", substring = true).assertDoesNotExist()
    }
}
