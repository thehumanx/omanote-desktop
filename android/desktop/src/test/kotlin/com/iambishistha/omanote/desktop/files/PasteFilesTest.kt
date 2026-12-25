package com.iambishistha.omanote.desktop.files

import com.iambishistha.omanote.platform.filesIn
import org.junit.Assert.assertEquals
import org.junit.Test
import java.awt.datatransfer.StringSelection
import java.io.File

class PasteFilesTest {
    @Test fun pastedFilesSendAndPastedTextStaysText() {
        assertEquals(listOf("/tmp/a b.txt", "/tmp/c.txt"), filesIn(FileList(listOf(File("/tmp/a b.txt"), File("/tmp/c.txt")))))
        assertEquals(emptyList<String>(), filesIn(StringSelection("/tmp/a.txt")))
        assertEquals("a copied link lists no files", emptyList<String>(), filesIn(FileList(emptyList())))
        assertEquals(emptyList<String>(), filesIn(null))
    }
}
