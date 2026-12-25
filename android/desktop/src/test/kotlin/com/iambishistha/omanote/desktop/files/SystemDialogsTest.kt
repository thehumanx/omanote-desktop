package com.iambishistha.omanote.desktop.files

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.runComposeUiTest
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.platform.DialogAnswer
import com.iambishistha.omanote.platform.askWith
import com.iambishistha.omanote.platform.rememberSystemDialog
import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** Asking the desktop's own dialogs for files or a folder: the first one installed answers. */
class SystemDialogsTest {
    private fun sh(script: String): List<String> { assumeTrue(File("/bin/sh").exists()); return listOf("/bin/sh", "-c", script) }

    @Test fun theFirstInstalledDialogAnswers() {
        assertEquals(DialogAnswer.Picked(listOf(File("/tmp/my folder"))), askWith(listOf(listOf("no-such-dialog-here"), sh("echo warning >&2; echo '/tmp/my folder'"), sh("echo /wrong"))))
    }
    @Test fun severalFilesKeepTheirOrder() =
        assertEquals(DialogAnswer.Picked(listOf(File("/b c.pdf"), File("/a.txt"))), askWith(listOf(sh("printf '/b c.pdf\\n/a.txt\\n'"))))
    @Test fun closingItPicksNothingAndAsksNoOther() = assertEquals(DialogAnswer.Closed, askWith(listOf(sh("exit 1"), sh("echo /wrong"))))
    @Test fun withNoneInstalledItSaysSo() = assertEquals(DialogAnswer.NoDialog, askWith(listOf(listOf("no-such-dialog-here"))))

    /**
     * Pick again once opened Java's dialog on the window's own thread: omanote froze behind it, and for
     * good when the dialog never drew. omanote stays usable, and the answer counts wherever it's gone since.
     */
    @OptIn(ExperimentalTestApi::class)
    @Test(timeout = 30_000) fun omanoteKeepsGoingWhileADialogIsOpen() = runComposeUiTest {
        val answer = CountDownLatch(1); val opened = AtomicInteger()
        var shown by mutableStateOf(true)
        var picked: List<File>? = null
        setContent {
            if (shown) {
                val ask = rememberSystemDialog(ask = { opened.incrementAndGet(); check(answer.await(20, TimeUnit.SECONDS)); listOf(File("/a.txt")) }) { picked = it }
                Box(Modifier.size(40.dp).testTag("pick").clickable(onClick = ask))
            }
        }
        onNodeWithTag("pick").performClick()
        waitUntil(timeoutMillis = 5_000) { opened.get() == 1 }
        onNodeWithTag("pick").performClick() // one dialog at a time
        shown = false
        waitForIdle()
        answer.countDown()
        waitUntil(timeoutMillis = 5_000) { picked != null }
        assertEquals(listOf(File("/a.txt")), picked)
        assertEquals(1, opened.get())
    }
}
