package com.iambishistha.omanote.desktop

import com.iambishistha.omanote.ui.shell.ToastQueue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** After a crash the window just vanished; the next start says so, once. */
class LastCrashTest {
    @Test fun theStartAfterACrashSaysSoOnce() {
        val dir = Files.createTempDirectory("omanote").toFile()
        File(dir, "last-crash.txt").writeText("boom")
        val toasts = ToastQueue()
        var opened: String? = null
        tellOfLastCrash(dir, toasts) { opened = it }
        val toast = toasts.toasts.value.single()
        assertEquals("omanote closed after an error.", toast.title)
        toast.action!!()
        assertTrue(opened!!.endsWith("last-crash-seen.txt"))
        assertFalse(File(dir, "last-crash.txt").exists())

        val again = ToastQueue()
        tellOfLastCrash(dir, again) { }
        assertTrue("told once", again.toasts.value.isEmpty())
    }
}
