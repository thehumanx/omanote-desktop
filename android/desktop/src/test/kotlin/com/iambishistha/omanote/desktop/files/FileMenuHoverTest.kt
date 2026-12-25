package com.iambishistha.omanote.desktop.files

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.desktop.desktopContainer
import com.iambishistha.omanote.data.transfer.FileActions
import com.iambishistha.omanote.domain.FileSend
import com.iambishistha.omanote.domain.SentFile
import com.iambishistha.omanote.platform.OverlayArea
import com.iambishistha.omanote.ui.files.FileCard
import com.iambishistha.omanote.ui.files.FilesModel
import com.iambishistha.omanote.ui.files.rememberFileCardActions
import com.iambishistha.omanote.ui.shell.ToastQueue
import com.iambishistha.omanote.ui.theme.OmanoteTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import java.nio.file.Files

/** A file row's "⋯" by mouse: there while the row is hovered, and answering when the pointer is on it. */
@OptIn(ExperimentalTestApi::class)
class FileMenuHoverTest {
    @get:Rule val rule = createComposeRule()
    private val c = desktopContainer(Files.createTempDirectory("omanote-hover").toFile())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val model = FilesModel(c.db, c.repos, FileActions(c.db, c.repos, c.clock), null, null, null, scope, say = {})

    @After fun close() { scope.cancel(); c.db.close() }

    private fun show(vararg names: String) = rule.setContent {
        OmanoteTheme(dark = false) {
            OverlayArea {
                Column(Modifier.width(600.dp).background(Color.White)) {
                    FileCard(FileSend("s", names.map { SentFile(it, "s", it, "application/pdf", 10, "phone", "me", SentFile.CANCELLED, 1, "2026-12-24") }), rememberFileCardActions(model, ToastQueue()), boxed = false)
                    Box(Modifier.fillMaxWidth().height(80.dp).testTag("elsewhere"))
                }
            }
        }
    }

    private fun dots(i: Int = 0) = rule.onAllNodesWithContentDescription("More actions")[i]
    /** Beside the dots, inside the button's circle. */
    private fun fill(i: Int = 0): Color = dots(i).captureToImage().toPixelMap().let { it[it.width / 2, it.height / 5] }

    @Test fun theDotsAnswerThePointer() {
        show("a.pdf")
        assertEquals(Color.White, fill())
        rule.onNodeWithText("a.pdf").performMouseInput { moveTo(center) }
        rule.waitForIdle()
        assertEquals("over the row: just the dots", Color.White, fill())
        dots().performMouseInput { moveTo(center) }
        rule.mainClock.advanceTimeBy(800)
        assertNotEquals("over the dots", Color.White, fill())
        rule.onAllNodesWithText("More actions").assertCountEquals(1)
        rule.onNodeWithTag("elsewhere").performMouseInput { moveTo(Offset(10f, 60f)) }
        rule.mainClock.advanceTimeBy(500)
        assertEquals(Color.White, fill())
    }

    @Test fun eachFileOfAGroupThatOffersSomethingHasThem() {
        rule.setContent {
            OmanoteTheme(dark = false) {
                OverlayArea {
                    Column(Modifier.width(600.dp)) {
                        FileCard(FileSend("s", listOf("a.pdf" to SentFile.OPEN, "b.pdf" to SentFile.CANCELLED).map { (n, st) -> SentFile(n, "s", n, "application/pdf", 10, "phone", "me", st, 1, "2026-12-24") }), rememberFileCardActions(model, ToastQueue()), boxed = false)
                    }
                }
            }
        }
        rule.onNodeWithText("2 files").performClick()
        rule.waitForIdle()
        // The group's own, and a.pdf's (Cancel); a cancelled file has nothing to offer.
        rule.onAllNodesWithContentDescription("More actions").assertCountEquals(2)
        rule.onNodeWithText("a.pdf").performMouseInput { moveTo(center) }
        dots(1).performMouseInput { click(center) }
        rule.waitForIdle()
        rule.onAllNodesWithText("Cancel").assertCountEquals(1)
    }
}
