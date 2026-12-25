package com.iambishistha.omanote.desktop.inbox

import com.iambishistha.omanote.data.inbox.Inbox
import com.iambishistha.omanote.data.inbox.InboxFolder
import com.iambishistha.omanote.data.inbox.InboxFolders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class BrowserHelperTest {
    @get:Rule val tmp = TemporaryFolder()
    private val inbox by lazy { Inbox(tmp.root) }
    private fun framed(text: String): ByteArray = text.toByteArray().let { ByteBuffer.allocate(4 + it.size).order(ByteOrder.nativeOrder()).putInt(it.size).put(it).array() }

    private fun ask(text: String, to: Inbox = inbox): String = ask(ByteArrayInputStream(framed(text)), to)
    private fun ask(input: InputStream, to: Inbox = inbox): String {
        val out = ByteArrayOutputStream()
        answer(input, out, to)
        val b = ByteBuffer.wrap(out.toByteArray()).order(ByteOrder.nativeOrder())
        val n = b.getInt()
        assertEquals("one whole message, nothing else", n, b.remaining())
        return String(out.toByteArray(), 4, n)
    }

    private val save = """{"v":1,"kind":"save","save":{"id":"11111111-aaaa","type":"note","text":"Grüße ✨","savedAt":1000,"dateKey":"2026-12-24","later":"unknown"}}"""

    @Test fun chromesAndFirefoxsArgumentsAreKnown() {
        assertTrue(startedByBrowser(arrayOf("chrome-extension://foafmfgfdbdiiggmmfdoalgpfhkejbjn/")))
        assertTrue(startedByBrowser(arrayOf("chrome-extension://foafmfgfdbdiiggmmfdoalgpfhkejbjn/", "--parent-window=0")))
        assertTrue(startedByBrowser(arrayOf("/home/sam/.mozilla/native-messaging-hosts/com.omanote.save.json", "omanote@iambishistha.com")))
        for (args in listOf(arrayOf(), arrayOf("/home/sam/notes.txt"), arrayOf("--help"), arrayOf("https://example.com"))) assertFalse(startedByBrowser(args))
    }

    @Test fun aSaveIsWrittenBeforeItSaysSo() {
        assertEquals("""{"v":1,"ok":true,"folders":null}""", ask(save))
        assertEquals("Grüße ✨", inbox.read(inbox.waiting().single())!!.text)
    }

    @Test fun helloHandsBackTheFolders() {
        inbox.writeFolders(InboxFolders(listOf(InboxFolder("n1", "Ideas", "leaf")), emptyList(), listOf(InboxFolder("t1", "Home"))))
        assertEquals("""{"v":1,"ok":true,"folders":{"notes":[{"id":"n1","name":"Ideas","icon":"leaf"}],"bookmarks":[],"todos":[{"id":"t1","name":"Home"}]}}""", ask("""{"v":1,"kind":"hello"}"""))
        assertTrue(inbox.waiting().isEmpty())
    }

    @Test fun nonsenseGetsAnAnswer() {
        val bad = """{"v":1,"ok":false,"error":"bad-message"}"""
        for (text in listOf("", "nonsense", "{}", "[]", """{"v":1,"kind":"later"}""", """{"v":1,"kind":"save"}""", save.replace("11111111-aaaa", "../../../../x"), save.replace("Grüße ✨", " "))) assertEquals(text, bad, ask(text))
        assertEquals("cut short", bad, ask(ByteArrayInputStream(framed(save).copyOf(40))))
        assertEquals("nothing at all", bad, ask(ByteArrayInputStream(ByteArray(0))))
        assertTrue(inbox.waiting().isEmpty())
    }

    @Test fun aMessageOver8MBIsRefusedWithoutReadingIt() {
        val header = ByteBuffer.allocate(4).order(ByteOrder.nativeOrder()).putInt(8 * 1024 * 1024 + 1).array()
        val endless = object : InputStream() {
            var given = 0
            override fun read(): Int = if (given < 4) header[given++].toInt() and 0xff else { given++; -1 }
        }
        assertEquals("""{"v":1,"ok":false,"error":"bad-message"}""", ask(endless))
        assertEquals("only the length was read", 4, endless.given)
    }

    @Test fun aFolderThatCannotBeWrittenSaysSo() {
        val file = File(tmp.root, "not-a-folder").apply { writeText("") }
        assertEquals("""{"v":1,"ok":false,"error":"cant-write"}""", ask(save, Inbox(file)))
    }
}
