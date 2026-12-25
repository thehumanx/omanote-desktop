package com.iambishistha.omanote.desktop

import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * "/" opens the composer unless a text field has the keyboard (Typing). A field that isn't marked
 * would open it mid-sentence, as Search did before (2026-12-22): every text field carries typing().
 */
class TypingMarkTest {
    @Test fun everyTextFieldIsMarked() {
        val roots = listOf("../ui/src/jvmSharedMain", "../ui/src/desktopMain", "src/main").map(::File).filter { it.isDirectory }
        val unmarked = roots.flatMap { root -> root.walk().filter { it.extension == "kt" }.toList() }.flatMap { file ->
            val lines = file.readLines()
            lines.indices.filter { "BasicTextField(" in lines[it] && !lines[it].trimStart().startsWith("//") && !lines[it].trimStart().startsWith("*") }
                .filter { at -> lines.subList(at, minOf(lines.size, at + 50)).none { "typing()" in it } }
                .map { "${file.name}:${it + 1}" }
        }
        assertTrue("text fields without Modifier.typing(): $unmarked", unmarked.isEmpty())
    }
}
