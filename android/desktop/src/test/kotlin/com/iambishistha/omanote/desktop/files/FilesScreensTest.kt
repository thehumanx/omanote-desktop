package com.iambishistha.omanote.desktop.files

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerButton
import androidx.compose.ui.input.pointer.PointerButtons
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.OmanoteApp
import com.iambishistha.omanote.data.todo.NewTodo
import com.iambishistha.omanote.data.transfer.FilePlaceEntity
import com.iambishistha.omanote.data.transfer.FileProblem
import com.iambishistha.omanote.data.transfer.FileTransferEntity
import com.iambishistha.omanote.desktop.DesktopHost
import com.iambishistha.omanote.desktop.desktopGraph
import com.iambishistha.omanote.desktop.shutdown
import com.iambishistha.omanote.domain.SentFile
import com.iambishistha.omanote.domain.toDateKey
import com.iambishistha.omanote.ui.shell.LocalContentMaxWidth
import com.iambishistha.omanote.ui.shell.LocalSideNav
import com.iambishistha.omanote.ui.shell.Route
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Color
import java.awt.GradientPaint
import java.awt.image.BufferedImage
import java.io.File
import java.nio.file.Files
import javax.imageio.ImageIO

/** Files on the day and on the Files page, with real pictures, drawn to desktop/build/screenshots-files (to look at). */
class FilesScreensTest {
    private val dir = Files.createTempDirectory("omanote-files").toFile()
    private val out = File("build/screenshots-files").apply { deleteRecursively(); mkdirs() }

    private fun picture(name: String, i: Int): File = File(dir, name).also {
        val img = BufferedImage(1600, 1200, BufferedImage.TYPE_INT_RGB)
        img.createGraphics().apply { paint = GradientPaint(0f, 0f, Color.getHSBColor(i * 0.13f, 0.5f, 0.9f), 1600f, 1200f, Color.getHSBColor(i * 0.13f + 0.2f, 0.6f, 0.4f)); fillRect(0, 0, 1600, 1200); dispose() }
        ImageIO.write(img, "jpg", it)
    }

    @Test fun rendersFiles() {
        val graph = desktopGraph(File(dir, "data").apply { mkdirs() })
        val db = graph.container.db
        val today = toDateKey(graph.clock.now(), graph.clock.zone)
        val yesterday = toDateKey(graph.clock.now() - 86_400_000, graph.clock.zone)
        runBlocking {
            graph.userSettings.update { it.copy(onboardingCompleted = true, displayName = "Sam") }
            graph.todoActions.create(NewTodo(title = "Send the quarterly report", createdDateKey = today))
            val self = graph.repos.sync.deviceId()
            var t = graph.clock.now() - 500_000
            suspend fun put(send: String, name: String, mime: String, size: Long, received: Boolean, state: String = SentFile.DELIVERED, day: String = today, file: File? = File(dir, name).apply { if (!exists()) writeText("x") }, problem: String? = null) {
                val id = "$send-$name"; t += 1_000
                file?.let { db.files().upsertPlace(FilePlaceEntity(id, it.path, size, 1)) }
                problem?.let { db.files().upsertTransfer(FileTransferEntity(id, "phone", problem = it)) }
                graph.repos.files.upsert(SentFile(id, send, name, mime, size, if (received) "phone" else self, if (received) self else "phone", state, t, day))
            }
            repeat(12) { i -> put("photos", "IMG_$i.jpg", "image/jpeg", 4_000_000, received = true, file = picture("IMG_$i.jpg", i)) }
            put("mixed", "Lease agreement.pdf", "application/pdf", 2_100_000, received = false)
            put("mixed", "IMG_1.jpg", "image/jpeg", 4_200_000, received = false)
            put("mixed", "Floor plan.png", "image/png", 900_000, received = false, state = SentFile.OPEN, problem = FileProblem.MISSING)
            put("wait", "Notes.pdf", "application/pdf", 820_000, received = false, state = SentFile.OPEN)
            put("photo", "IMG_3.jpg", "image/jpeg", 4_200_000, received = true, day = yesterday)
            put("audio", "Interview.m4a", "audio/mp4", 31_000_000, received = true, day = yesterday)
            put("off", "Old draft.docx", "application/msword", 60_000, received = false, state = SentFile.CANCELLED, day = yesterday)
        }
        Thread.sleep(400)
        for (theme in listOf("light", "dark")) {
            runBlocking { graph.userSettings.update { it.copy(themeMode = theme) } }
            shot(graph, "day-$theme", Route.Canvas)
            shot(graph, "files-$theme", Route.Files)
            shot(graph, "files-hover-$theme", Route.Files, hover = Offset(979f, 625f))
        }
        runBlocking { graph.userSettings.update { it.copy(backgroundScene = "aurora") } }
        shot(graph, "files-hover-aurora", Route.Files, hover = Offset(979f, 625f))
        runBlocking { graph.userSettings.update { it.copy(backgroundScene = "none") } }
        shot(graph, "files-narrow", Route.Files, width = 420)
        shot(graph, "settings", Route.Settings, click = Offset(420f, 337f))
        runBlocking { for ((i, name) in listOf("Pixel", "Tablet").withIndex()) db.sync().upsertPeer(com.iambishistha.omanote.data.sync.PeerEntity("p$i", name, "", ByteArray(0), pairedAt = i + 1L)) }
        graph.sendFiles.send(listOf(File(dir, "IMG_0.jpg").path, File(dir, "IMG_1.jpg").path))
        shot(graph, "chooser", Route.Files)
        graph.sendFiles.dismiss()
        for (dark in listOf(false, true)) {
            val scene = ImageComposeScene(700, 420, Density(1f)) { com.iambishistha.omanote.ui.theme.OmanoteTheme(dark = dark) { com.iambishistha.omanote.ui.files.DropHint(3) } }
            File(out, "drop-$dark.png").writeBytes(scene.render(0).encodeToData(EncodedImageFormat.PNG)!!.bytes)
            scene.close()
        }
        assertTrue(File(out, "day-light.png").length() > 0)
        runBlocking { shutdown(graph) }
    }

    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    private fun shot(graph: com.iambishistha.omanote.AppGraph, name: String, route: Route, width: Int = 1200, click: Offset? = null, hover: Offset? = null) {
        val scene = ImageComposeScene(width, 900, Density(1f)) {
            androidx.compose.runtime.CompositionLocalProvider(LocalContentMaxWidth provides 720.dp, LocalSideNav provides (width > 700)) {
                com.iambishistha.omanote.platform.OverlayArea { OmanoteApp(graph, DesktopHost(graph), startRoute = route) }
            }
        }
        var image = scene.render(0)
        repeat(12) { i -> Thread.sleep(80); image = scene.render((i + 1) * 100_000_000L) }
        click?.let { at ->
            scene.sendPointerEvent(PointerEventType.Move, at)
            scene.sendPointerEvent(PointerEventType.Press, at, buttons = PointerButtons(isPrimaryPressed = true), button = PointerButton.Primary)
            scene.sendPointerEvent(PointerEventType.Release, at, buttons = PointerButtons(), button = PointerButton.Primary)
            repeat(6) { i -> Thread.sleep(80); image = scene.render(1_400_000_000L + i * 100_000_000L) }
        }
        hover?.let { at ->
            // Anything that changed since the last frame is laid out first; Compose can throw on a pointer move without it.
            scene.render(1_300_000_000L)
            scene.sendPointerEvent(PointerEventType.Move, at)
            repeat(10) { i -> Thread.sleep(80); image = scene.render(1_400_000_000L + i * 100_000_000L) }
        }
        File(out, "$name.png").writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        scene.close()
    }
}
