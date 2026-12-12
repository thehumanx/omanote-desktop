package com.iambishistha.omanote.desktop

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.OmanoteApp
import com.iambishistha.omanote.data.event.NewEvent
import com.iambishistha.omanote.data.note.NewNote
import com.iambishistha.omanote.data.todo.NewTodo
import com.iambishistha.omanote.domain.addDaysToDateKey
import com.iambishistha.omanote.domain.toDateKey
import com.iambishistha.omanote.ui.hints.HintId
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/**
 * The website's hero pictures: the same day on a computer and a phone, light and dark, at 2x, to
 * desktop/build/landing. Copied to public/landing/ as webp (see src/screens/LandingScreen.tsx).
 */
class LandingShotsTest {
    @Test fun rendersTheHeroShots() {
        val graph = desktopGraph(Files.createTempDirectory("omanote").toFile())
        runBlocking {
            graph.userSettings.update { it.copy(onboardingCompleted = true, displayName = "Sam", backgroundScene = "none") }
            graph.getStarted.dismiss()
            HintId.entries.forEach { graph.hints.done(it) }
            val today = toDateKey(graph.clock.now(), graph.clock.zone)
            graph.todoActions.create(NewTodo(title = "Send the quarterly report", createdDateKey = today, folderName = "Work"))
            graph.todoActions.create(NewTodo(title = "Pay rent", createdDateKey = today, dueTime = "17:00"))
            graph.todoActions.create(NewTodo(title = "Renew passport", createdDateKey = today, dueDateKey = addDaysToDateKey(today, 2), dueTime = "09:00"))
            graph.noteActions.create(NewNote(body = "Try the lake trail first, then the old town. Pack light. #trip", createdDateKey = today))
            graph.noteActions.create(NewNote(body = "Reading next: The Dark Forest #reading", createdDateKey = today))
            graph.eventActions.create(NewEvent(label = "Coffee with Sid", createdDateKey = today))
            graph.eventActions.create(NewEvent(label = "Dentist, all clear", createdDateKey = today))
        }
        Thread.sleep(500)
        val out = File("build/landing").apply { deleteRecursively(); mkdirs() }
        for (theme in listOf("light", "dark")) {
            runBlocking { graph.userSettings.update { it.copy(themeMode = theme) } }
            shot(graph, File(out, "desktop-$theme.png"), 1280, 800, wide = true)
            shot(graph, File(out, "phone-$theme.png"), 390, 844)
        }
        runBlocking { shutdown(graph) }
    }

    private fun shot(graph: com.iambishistha.omanote.AppGraph, file: File, width: Int, height: Int, wide: Boolean = false) {
        val scale = 2f
        val scene = ImageComposeScene((width * scale).toInt(), (height * scale).toInt(), Density(scale)) {
            if (wide) {
                // As the desktop window does: the sidebar, and the canvas column at its reading width.
                androidx.compose.runtime.CompositionLocalProvider(
                    com.iambishistha.omanote.ui.shell.LocalContentMaxWidth provides 720.dp,
                    com.iambishistha.omanote.ui.shell.LocalSideNav provides true,
                ) { OmanoteApp(graph, DesktopHost(graph)) }
            } else {
                OmanoteApp(graph, DesktopHost(graph))
            }
        }
        var image = scene.render(0)
        repeat(10) { i -> Thread.sleep(150); image = scene.render((i + 1) * 100_000_000L) }
        file.writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        scene.close()
        assertTrue(file.length() > 0)
    }
}
