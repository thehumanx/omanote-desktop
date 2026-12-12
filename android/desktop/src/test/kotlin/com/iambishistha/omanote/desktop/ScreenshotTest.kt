package com.iambishistha.omanote.desktop

import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.OmanoteApp
import com.iambishistha.omanote.data.note.NewNote
import com.iambishistha.omanote.data.todo.NewTodo
import com.iambishistha.omanote.domain.toDateKey
import com.iambishistha.omanote.ui.shell.Route
import kotlinx.coroutines.runBlocking
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlinx.coroutines.flow.first
import java.nio.file.Files

/** The shared app on desktop: each section renders, light and dark, to desktop/build/screenshots (to look at). */
class ScreenshotTest {
    @Test fun rendersEverySection() {
        val dir = Files.createTempDirectory("omanote").toFile()
        val graph = desktopGraph(dir)
        runBlocking {
            graph.userSettings.update { it.copy(onboardingCompleted = true, displayName = "Sam", backgroundScene = "aurora") }
            val today = toDateKey(graph.clock.now(), graph.clock.zone)
            graph.todoActions.create(NewTodo(title = "Send the quarterly report", createdDateKey = today, folderName = "Work"))
            graph.todoActions.create(NewTodo(title = "Pay rent", createdDateKey = today, dueTime = "17:00"))
            graph.noteActions.create(NewNote(body = "Lakeside was lovely today #trip", createdDateKey = today))
            graph.pageActions.create(today)
        }
        Thread.sleep(500)
        val out = File("build/screenshots").apply { deleteRecursively(); mkdirs() }
        val routes = listOf("today" to Route.Canvas, "todos" to Route.Todos(), "notes" to Route.Notes(), "pages" to Route.Pages, "tags" to Route.Explore(), "insights" to Route.Insights, "settings" to Route.Settings)
        for (theme in listOf("light", "dark")) {
            runBlocking { graph.userSettings.update { it.copy(themeMode = theme) } }
            for ((name, route) in routes) {
                val scene = ImageComposeScene(480, 900, Density(1f)) { OmanoteApp(graph, DesktopHost(graph), startRoute = route) }
                var image = scene.render(0)
                repeat(8) { i -> Thread.sleep(150); image = scene.render((i + 1) * 100_000_000L) }
                val file = File(out, "$name-$theme.png")
                file.writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes)
                scene.close()
                assertTrue(file.length() > 0)
            }
        }
        // A wide window: the phone's column, centred.
        for (theme in listOf("light", "dark")) {
            runBlocking { graph.userSettings.update { it.copy(themeMode = theme) } }
            wide(graph, out, "wide-$theme") {
                androidx.compose.runtime.CompositionLocalProvider(com.iambishistha.omanote.ui.shell.LocalSideNavCollapse provides com.iambishistha.omanote.ui.shell.SideNavCollapse(false) {}) { OmanoteApp(graph, DesktopHost(graph)) }
            }
            // The sidebar folded by hand to its icons.
            wide(graph, out, "sidebar-folded-$theme") {
                androidx.compose.runtime.CompositionLocalProvider(com.iambishistha.omanote.ui.shell.LocalSideNavCollapse provides com.iambishistha.omanote.ui.shell.SideNavCollapse(true) {}) { OmanoteApp(graph, DesktopHost(graph)) }
            }
            wide(graph, out, "profile-$theme", clicks = listOf(Triple(110f, 42f, false))) { OmanoteApp(graph, DesktopHost(graph)) }
            // A page beside the canvas.
            val page = runBlocking { graph.repos.pages.observeLive().first { it.isNotEmpty() }.first().id }
            wide(graph, out, "page-beside-$theme") { OmanoteApp(graph, DesktopHost(graph), startPage = page) }
            // A folder opened on the canvas lifts over it.
            wide(graph, out, "canvas-folder-$theme", clicks = listOf(Triple(455f, 466f, false))) { OmanoteApp(graph, DesktopHost(graph)) }
            wide(graph, out, "rowmenu-$theme", clicks = listOf(Triple(560f, 459f, true))) { OmanoteApp(graph, DesktopHost(graph)) }
            wide(graph, out, "rail-$theme", width = 900) { OmanoteApp(graph, DesktopHost(graph), startRoute = com.iambishistha.omanote.ui.shell.Route.Notes()) }
            wide(graph, out, "narrow-$theme", width = 700) { OmanoteApp(graph, DesktopHost(graph)) }
            // Search from the sidebar opens beside it, as the sections do.
            wide(graph, out, "search-$theme", clicks = listOf(Triple(74f, 740f, false))) { OmanoteApp(graph, DesktopHost(graph)) }
            wide(graph, out, "wide-composer-$theme") { OmanoteApp(graph, DesktopHost(graph), startComposerOpen = true) }
            // An open folder beside the folder list; in a narrow window, lifted as on the phone.
            val work = runBlocking { graph.repos.todoFolders.observeLive().first { l -> l.any { it.name == "Work" } }.first { it.name == "Work" }.id }
            wide(graph, out, "folder-split-$theme") { OmanoteApp(graph, DesktopHost(graph), startRoute = Route.Todos(work)) }
            wide(graph, out, "folder-narrow-$theme", width = 700) { OmanoteApp(graph, DesktopHost(graph), startRoute = Route.Todos(work)) }
        }
        // The welcome, in a wide window.
        runBlocking { graph.userSettings.update { it.copy(onboardingCompleted = false) } }
        wide(graph, out, "wide-welcome") { OmanoteApp(graph, DesktopHost(graph)) }
        runBlocking { shutdown(graph) }
    }

    /** [clicks]: (x, y, right-click) pressed and released in order after the first frames, to open menus. */
    @OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
    private fun wide(graph: com.iambishistha.omanote.AppGraph, out: File, name: String, width: Int = 1280, clicks: List<Triple<Float, Float, Boolean>> = emptyList(), content: @androidx.compose.runtime.Composable () -> Unit) {
        val scene = ImageComposeScene(width, 860, Density(1f)) {
            androidx.compose.runtime.CompositionLocalProvider(
                com.iambishistha.omanote.ui.shell.LocalContentMaxWidth provides 720.dp,
                com.iambishistha.omanote.ui.shell.LocalSideNav provides true,
            ) {
                content()
                com.iambishistha.omanote.platform.MenuHost()
            }
        }
        var image = scene.render(0)
        repeat(8) { i -> Thread.sleep(150); image = scene.render((i + 1) * 100_000_000L) }
        var t = 900_000_000L
        for ((x, y, right) in clicks) {
            val at = androidx.compose.ui.geometry.Offset(x, y)
            com.iambishistha.omanote.platform.PointerAnchor.at = at
            val buttons = androidx.compose.ui.input.pointer.PointerButtons(isPrimaryPressed = !right, isSecondaryPressed = right)
            val button = if (right) androidx.compose.ui.input.pointer.PointerButton.Secondary else androidx.compose.ui.input.pointer.PointerButton.Primary
            scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Move, at, type = androidx.compose.ui.input.pointer.PointerType.Mouse)
            scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Press, at, buttons = buttons, button = button, type = androidx.compose.ui.input.pointer.PointerType.Mouse)
            scene.sendPointerEvent(androidx.compose.ui.input.pointer.PointerEventType.Release, at, buttons = androidx.compose.ui.input.pointer.PointerButtons(), button = button, type = androidx.compose.ui.input.pointer.PointerType.Mouse)
            repeat(6) { Thread.sleep(120); t += 100_000_000L; image = scene.render(t) }
        }
        File(out, "$name.png").writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        scene.close()
    }
}
