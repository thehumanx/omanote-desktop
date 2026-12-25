package com.iambishistha.omanote.desktop

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toComposeImageBitmap
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Text
import com.iambishistha.omanote.AppGraph
import com.iambishistha.omanote.OmanoteApp
import com.iambishistha.omanote.data.bookmark.NewBookmark
import com.iambishistha.omanote.data.event.NewEvent
import com.iambishistha.omanote.data.note.NewNote
import com.iambishistha.omanote.data.todo.NewTodo
import com.iambishistha.omanote.domain.LinkPreview
import com.iambishistha.omanote.domain.addDaysToDateKey
import com.iambishistha.omanote.platform.RemoteImageCache
import com.iambishistha.omanote.platform.RemoteImages
import com.iambishistha.omanote.ui.composer.ComposerDraft
import com.iambishistha.omanote.ui.composer.ComposerDraftStore
import com.iambishistha.omanote.ui.composer.DraftMode
import com.iambishistha.omanote.ui.hints.HintId
import com.iambishistha.omanote.ui.shell.Route
import com.iambishistha.omanote.ui.theme.Lato
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.draw.clipToBounds
import com.iambishistha.omanote.data.sync.PeerEntity
import com.iambishistha.omanote.data.transfer.FilePlaceEntity
import com.iambishistha.omanote.domain.CalendarLink
import com.iambishistha.omanote.domain.FixedClock
import com.iambishistha.omanote.domain.SentFile
import com.iambishistha.omanote.domain.SentShape
import com.iambishistha.omanote.domain.linkId
import com.iambishistha.omanote.ui.shell.LocalContentMaxWidth
import com.iambishistha.omanote.ui.shell.LocalSideNav
import java.time.LocalDateTime
import org.jetbrains.skia.EncodedImageFormat
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.time.ZoneId

/**
 * The Play Store's pictures, drawn from the app itself: eight phone screenshots (1080×1920), each
 * screen set in a phone or a computer's window on omanote's green with its caption, and the feature
 * graphic (1024×500). To desktop/build/play-store; flattened to RGB (Play takes no alpha) and copied
 * to docs/play-store/assets/.
 */
class PlayStoreShotsTest {
    private val zone: ZoneId = ZoneId.systemDefault()
    private val today = "2027-01-12"
    private fun at(day: String, time: String) = LocalDateTime.parse("${day}T$time").atZone(zone).toInstant().toEpochMilli()
    private val clock = FixedClock(at(today, "09:41"), zone)

    private val out = File("build/play-store")
    private val posterDensity = Density(1080f / 390f)

    @Test fun rendersThePlayStorePictures() {
        // The essay's picture lives in the website's folder, which the public desktop repo doesn't have.
        assumeTrue(File("../../public/landing/design-thumb.webp").exists())
        out.deleteRecursively(); out.mkdirs()
        val dir = Files.createTempDirectory("omanote").toFile()
        val cache = RemoteImageCache(File(dir, "image-cache"))
        RemoteImages.cache = cache
        val scenes = listOf("morning", "meadow", "night", "aurora").associateWith { painted(it) }
        val graph = newGraph(File(dir, "day"))
        runBlocking { seed(graph, cache, scenes) }
        Thread.sleep(600)

        val day = app(graph)
        poster("phone-1-your-day.png", "Get it down\nbefore it's gone", "Todos, notes, links, events and pages,\non one page for each day.") { Phone(day) }

        ComposerDraftStore(graph.platform.preferences("omanote.ui")).write(
            ComposerDraft(DraftMode.TODO, listOf("Pay EMI every last Saturday for the next 5 months"), "", emptyList(), ""),
        )
        graph.composerModel.restoreDraft()
        val composer = app(graph, composer = true)
        ComposerDraftStore(graph.platform.preferences("omanote.ui")).clear()
        poster("phone-2-plain-words.png", "Write it the way\nyou'd say it", "Dates, times and repeats\ncome from what you type.") { Phone(composer) }

        val meetings = newGraph(File(dir, "week"))
        runBlocking { seedWeek(meetings) }
        Thread.sleep(400)
        val calendar = app(meetings, route = Route.Events)
        poster("phone-3-google-calendar.png", "Your meetings,\namong your todos", "Connect Google Calendar if you like.\nChanges go both ways.") { Phone(calendar) }

        val sending = newGraph(File(dir, "files"))
        runBlocking { seedFiles(sending, File(dir, "sent").apply { mkdirs() }, scenes) }
        Thread.sleep(400)
        val files = app(sending, route = Route.Files)
        poster("phone-4-send-files.png", "Send files to\nyour computer", "Photos, videos and documents, straight\nover your own Wi-Fi. No cable, no cloud.") { Phone(files) }

        val week = computer(meetings, Route.Events)
        poster("phone-5-on-your-computer.png", "On your\ncomputer too", "Pair them once. What you write on one\nshows up on the other.") {
            Box(Modifier.fillMaxSize()) {
                Window(week, Modifier.offset(x = 20.dp), 560.dp)
                Box(Modifier.align(Alignment.TopEnd).offset(x = (-22).dp, y = 268.dp)) { Phone(calendar, width = 196.dp) }
            }
        }

        val savedId = runBlocking { graph.repos.bookmarkCategories.observeLive().first().first { it.name == "Saved" }.id }
        val saved = app(graph, route = Route.Bookmarks(savedId))
        poster("phone-6-save-from-any-app.png", "Save from any app", "Share a link from YouTube, Instagram or X.\nThe preview comes with it.") { Phone(saved) }

        runBlocking { graph.userSettings.update { it.copy(backgroundScene = "morning", themeMode = "light") } }
        val light = app(graph)
        runBlocking { graph.userSettings.update { it.copy(backgroundScene = "aurora", themeMode = "dark") } }
        val dark = app(graph)
        runBlocking { graph.userSettings.update { it.copy(backgroundScene = "none", themeMode = "light") } }
        poster("phone-7-backgrounds.png", "Paint your day", "Six scenes, each in light and dark,\nwith a texture if you like.") {
            Row(Modifier.fillMaxWidth().padding(top = 58.dp), horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)) {
                Phone(light, width = 176.dp, cut = false)
                Phone(dark, width = 176.dp, cut = false)
            }
        }

        poster("phone-8-also-in-omanote.png", "Also in omanote", "The small things that add up.") { Features() }

        val desk = computer(graph, Route.Canvas)
        picture("feature-graphic.png", 1024, 500, Density(1f)) { FeatureGraphic(desk, dark) }

        runBlocking { shutdown(graph); shutdown(meetings); shutdown(sending) }
        RemoteImages.cache = null
        assertTrue(out.listFiles()!!.count { it.isFile } == 9)
    }

    /** The day after three saves from the browser extension: scripts/extension-pictures.mjs puts it in a store picture. */
    @Test fun rendersTheDayForTheExtensionsPictures() {
        assumeTrue(File("../../public/landing/design-thumb.webp").exists())
        val folder = File("build/extension-store").apply { mkdirs() }
        val dir = Files.createTempDirectory("omanote").toFile()
        val cache = RemoteImageCache(File(dir, "image-cache"))
        RemoteImages.cache = cache
        val graph = newGraph(File(dir, "day"))
        runBlocking {
            val url = "https://slowwalks.co/why-we-walk"
            graph.todoActions.create(NewTodo(title = "Send the quarterly report", createdDateKey = today, folderName = "Work"))
            graph.todoActions.create(NewTodo(title = "Look up the lake trail for Sunday", createdDateKey = today, folderName = "Weekend"))
            graph.noteActions.create(NewNote(body = "The first mile is for the errands in your head. The second is for you.", createdDateKey = today, folderName = "Reading"))
            val meadow = painted("meadow")
            cache.get("$url#thumb") { meadow }
            val b = graph.bookmarkActions.create(NewBookmark(url = url, createdDateKey = today, categoryName = "Saved"))
            graph.bookmarkActions.applyPreview(b.id, LinkPreview(url = url, title = "Why we walk", siteName = "slowwalks.co", thumbnailUrl = "$url#thumb"))
        }
        Thread.sleep(600)
        val day = computer(graph, Route.Canvas)
        picture("day.png", 2400, 1520, Density(2f), folder) { Image(day, null, Modifier.fillMaxSize()) }
        runBlocking { shutdown(graph) }
        RemoteImages.cache = null
    }

    // --- Content ---------------------------------------------------------------------------------

    private fun newGraph(dir: File): AppGraph = desktopGraph(dir.apply { mkdirs() }, clock = clock).also { graph ->
        runBlocking { graph.userSettings.update { it.copy(onboardingCompleted = true, displayName = "Sam", backgroundScene = "none", themeMode = "light") } }
        graph.getStarted.dismiss()
        HintId.entries.forEach { graph.hints.done(it) }
    }

    private suspend fun seed(graph: AppGraph, cache: RemoteImageCache, scenes: Map<String, ByteArray>) {
        graph.todoActions.create(NewTodo(title = "Send the quarterly report", createdDateKey = today, folderName = "Work"))
        graph.todoActions.create(NewTodo(title = "Pay rent", createdDateKey = today, dueTime = "17:00"))
        graph.todoActions.create(NewTodo(title = "Renew passport", createdDateKey = today, dueDateKey = addDaysToDateKey(today, 2), dueTime = "09:00"))
        graph.noteActions.create(NewNote(body = "Try the lake trail first, then the old town. Pack light. #trip", createdDateKey = today))
        graph.noteActions.create(NewNote(body = "Reading next: The Dark Forest by Cixin Liu #reading", createdDateKey = today))
        graph.eventActions.create(NewEvent(label = "Coffee with Sid", createdDateKey = today))
        graph.eventActions.create(NewEvent(label = "Dentist, all clear", createdDateKey = today))

        // Saved links with their pictures (painted here, and kept in the picture cache under their addresses).
        val links = listOf(
            Triple("https://www.iambishistha.com/thoughts/design", "Design is intentional alteration of reality", "iambishistha.com") to File("../../public/landing/design-thumb.webp").readBytes(),
            Triple("https://www.youtube.com/watch?v=omanote1", "Electus - Just Believe", "YouTube") to scenes.getValue("night"),
            Triple("https://www.instagram.com/p/omanote2", "Morning light over the lake", "Instagram") to scenes.getValue("morning"),
            Triple("https://slowwalks.co/why-we-walk", "Why we walk", "slowwalks.co") to scenes.getValue("meadow"),
        )
        for ((link, bytes) in links) {
            val (url, title, site) = link
            val image = "$url#thumb"
            cache.get(image) { bytes }
            val b = graph.bookmarkActions.create(NewBookmark(url = url, createdDateKey = today, categoryName = "Saved"))
            graph.bookmarkActions.applyPreview(b.id, LinkPreview(url = url, title = title, siteName = site, thumbnailUrl = image))
        }
    }

    /** A week of meetings from Google beside todos of one's own; [today] is its Tuesday. */
    private suspend fun seedWeek(graph: AppGraph) {
        val g = "Synced from GCal"
        graph.folderActions.create(g, color = "sky")
        graph.folderActions.create("Home", color = "emerald")
        graph.folderActions.create("Bills", color = "rose")
        suspend fun put(title: String, day: Int, time: String?, minutes: Int = 0, folder: String = "Others", done: Boolean = false) {
            val key = addDaysToDateKey(today, day)
            val t = graph.todoActions.create(NewTodo(title, today, dueDateKey = key, dueTime = time, folderName = folder))
            if (minutes > 0) graph.repos.calendarLinks.upsert(CalendarLink(linkId(t.id, "a"), "todo", t.id, "a", "primary", t.id, true, sent = SentShape(title, key, time), minutes = minutes))
            if (done) graph.repos.todos.upsert(t.copy(status = "done", completedAt = at(key, "12:00")))
        }
        put("Standup", -1, "10:00", 30, g, done = true)
        for (d in 0..3) put("Standup", d, "10:00", 30, g)
        put("Pick up the parcel", -1, "13:00", done = true)
        put("Pay the rent", -1, "17:00", folder = "Bills", done = true)
        put("Call the bank", 0, "11:30", folder = "Bills")
        put("Planning with Ana", 0, "14:00", 90, g)
        put("Water the plants", 0, "18:00", folder = "Home")
        put("Design review", 1, "14:00", 60, g)
        put("Lunch with Sid", 2, "12:30", 60, g)
        put("Book the train", 2, "16:00")
        put("Demo day", 3, "15:00", 120, g)
        put("Farmers market", 4, "09:00", 120, g)
        put("Call home", -2, "11:00", done = true)
    }

    private suspend fun seedFiles(graph: AppGraph, dir: File, scenes: Map<String, ByteArray>) {
        val db = graph.container.db
        // Two, so a file is said to be on a device by its name: with one, this build would say "your phone", as computers do.
        db.sync().upsertPeer(PeerEntity("computer", "Sam's laptop", "", ByteArray(0), pairedAt = 1L))
        // The avatar's dot is green, as it is while the laptop is in reach.
        @Suppress("UNCHECKED_CAST")
        (graph.sync.javaClass.getDeclaredField("_connected").apply { isAccessible = true }.get(graph.sync) as MutableStateFlow<Set<String>>).value = setOf("computer")
        db.sync().upsertPeer(PeerEntity("office", "Office computer", "", ByteArray(0), pairedAt = 2L))
        val self = graph.repos.sync.deviceId()
        val yesterday = addDaysToDateKey(today, -1)
        var t = at(yesterday, "18:20")
        suspend fun put(send: String, name: String, mime: String, size: Long, mine: Boolean, day: String, scene: String? = null) {
            val id = "$send-$name"; t += 1_000
            val file = File(dir, name).apply { writeBytes(scene?.let { scenes.getValue(it) } ?: byteArrayOf(1)) }
            db.files().upsertPlace(FilePlaceEntity(id, file.path, size, 1))
            graph.repos.files.upsert(SentFile(id, send, name, mime, size, if (mine) self else "computer", if (mine) "computer" else self, SentFile.DELIVERED, t, day))
        }
        put("old", "Interview.m4a", "audio/mp4", 31_000_000, true, yesterday)
        put("doc2", "Itinerary.pdf", "application/pdf", 820_000, false, yesterday)
        t = at(today, "09:12")
        put("doc", "Lease agreement.pdf", "application/pdf", 2_100_000, false, today)
        put("trip", "Lake 1.png", "image/png", 4_200_000, true, today, "morning")
        put("trip", "Lake 2.png", "image/png", 3_900_000, true, today, "meadow")
        put("trip", "Lake 3.png", "image/png", 4_600_000, true, today, "aurora")
        put("trip", "Lake 4.png", "image/png", 4_100_000, true, today, "night")
    }

    /** One of the app's own scenes, painted to a 16:10 picture. */
    private fun painted(scene: String): ByteArray {
        val s = TestScene(640, 400, Density(2f)) {
            com.iambishistha.omanote.ui.theme.OmanoteTheme(dark = scene == "night", scene = true, sceneId = scene) {
                Box(Modifier.fillMaxSize()) {
                    Box(Modifier.align(Alignment.Center).requiredHeight(560.dp).offset(y = (-150).dp)) {
                        com.iambishistha.omanote.ui.scene.SceneBackdrop(scene, scene == "night", grain = "off", texture = "plain")
                    }
                }
            }
        }
        var img = s.render(0)
        repeat(12) { i -> Thread.sleep(100); img = s.render((i + 1) * 200_000_000L) }
        s.close()
        return img.encodeToData(EncodedImageFormat.PNG)!!.bytes
    }

    /** The app at a phone's size (390×844), three pixels to the point. */
    private fun app(graph: AppGraph, route: Route? = null, composer: Boolean = false): ImageBitmap {
        val scene = TestScene(390 * 3, (844 - 30) * 3, Density(3f)) {
            com.iambishistha.omanote.platform.OverlayArea { OmanoteApp(graph, DesktopHost(graph), startRoute = route, startComposerOpen = composer) }
        }
        var image = scene.render(0)
        repeat(14) { i -> Thread.sleep(150); image = scene.render((i + 1) * 100_000_000L) }
        scene.close()
        return image.toComposeImageBitmap()
    }

    /** The computer's app, with its sidebar, two pixels to the point. */
    private fun computer(graph: AppGraph, route: Route): ImageBitmap {
        val scene = TestScene(1200 * 2, 760 * 2, Density(2f)) {
            CompositionLocalProvider(LocalContentMaxWidth provides 720.dp, LocalSideNav provides true) {
                com.iambishistha.omanote.platform.OverlayArea { OmanoteApp(graph, DesktopHost(graph), startRoute = route) }
            }
        }
        var image = scene.render(0)
        repeat(14) { i -> Thread.sleep(150); image = scene.render((i + 1) * 100_000_000L) }
        scene.close()
        return image.toComposeImageBitmap()
    }

    // --- The poster ------------------------------------------------------------------------------

    private fun poster(name: String, title: String, body: String, content: @Composable () -> Unit) = picture(name, 1080, 1920, posterDensity) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color(0xFF2E4D0A), Color(0xFF568B12))))) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                Spacer(Modifier.height(46.dp))
                Text(title, color = Color.White, textAlign = TextAlign.Center, style = TextStyle(fontFamily = Lato, fontWeight = FontWeight.Bold, fontSize = 35.sp, lineHeight = 39.sp, letterSpacing = (-0.4).sp))
                Spacer(Modifier.height(12.dp))
                Text(body, color = Color.White.copy(alpha = 0.82f), textAlign = TextAlign.Center, style = TextStyle(fontFamily = Lato, fontSize = 15.5.sp, lineHeight = 21.sp))
                Spacer(Modifier.height(34.dp))
                content()
            }
        }
    }

    private fun picture(name: String, width: Int, height: Int, density: Density, folder: File = out, content: @Composable () -> Unit) {
        val scene = TestScene(width, height, density) { content() }
        var image = scene.render(0)
        repeat(3) { i -> Thread.sleep(100); image = scene.render((i + 1) * 100_000_000L) }
        File(folder, name).writeBytes(image.encodeToData(EncodedImageFormat.PNG)!!.bytes)
        scene.close()
    }

    /** Play's banner: the name and its promise, with the day on a computer and a phone. */
    @Composable
    private fun FeatureGraphic(desk: ImageBitmap, phone: ImageBitmap) {
        Box(Modifier.fillMaxSize().background(Color(0xFFEDF4E1)).clipToBounds()) {
            Column(Modifier.padding(start = 64.dp, top = 120.dp)) {
                Image(File("../../docs/play-store/assets/icon-512.png").inputStream().use { org.jetbrains.skia.Image.makeFromEncoded(it.readBytes()).toComposeImageBitmap() }, null, Modifier.size(104.dp).clip(RoundedCornerShape(24.dp)))
                Spacer(Modifier.height(22.dp))
                Text("omanote", color = Color(0xFF1B1B1F), style = TextStyle(fontFamily = Lato, fontWeight = FontWeight.Bold, fontSize = 64.sp, letterSpacing = (-1).sp))
                Spacer(Modifier.height(8.dp))
                Text("Get it down before it's gone", color = Color(0xFF4E5548), style = TextStyle(fontFamily = Lato, fontSize = 25.sp))
            }
            Window(desk, Modifier.offset(x = 452.dp, y = 62.dp), 700.dp)
            Box(Modifier.align(Alignment.TopEnd).offset(x = (-44).dp, y = 96.dp)) { Phone(phone, width = 214.dp) }
        }
    }

    /** The computer's app in a plain window. It may run past the picture's edge. */
    @Composable
    private fun Window(screen: ImageBitmap, modifier: Modifier, width: Dp) {
        val shape = RoundedCornerShape(12.dp)
        Box(modifier.wrapContentSize(Alignment.TopStart, unbounded = true).requiredSize(width, width * (760f / 1200f)).shadow(26.dp, shape, ambientColor = Color.Black.copy(alpha = 0.5f), spotColor = Color.Black.copy(alpha = 0.55f)).clip(shape).background(Color.White)) {
            Image(screen, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds, filterQuality = androidx.compose.ui.graphics.FilterQuality.High)
        }
    }

    /**
     * An Android phone, drawn like a Pixel: a polished aluminium rail with antenna bands and
     * side keys (power above the volume rocker), the glass edge, a slim black bezel, a small
     * punch-hole lens, Android's status bar and the gesture bar. [cut]: it runs off the
     * poster's foot, as if held up to the camera.
     */
    @Composable
    private fun Phone(screen: ImageBitmap, width: Dp = 318.dp, cut: Boolean = true) {
        val k = width / 318.dp
        val radius = 46.dp * k
        val rail = 3.4.dp * k
        val glass = 0.9.dp * k
        val bezel = 3.4.dp * k
        val inset = rail + glass + bezel
        val height = (width - inset * 2) * (844f / 390f) + inset * 2
        val metal = listOf(Color(0xFF8C9095), Color(0xFFEDEFF2), Color(0xFFB4B8BD), Color(0xFFF6F7F9), Color(0xFFC9CCD0), Color(0xFF8E9297))
        Box(Modifier.width(width + 5.dp * k).wrapContentHeight(Alignment.Top, unbounded = true).height(height)) {
            // Side keys on the right: power, then the longer volume rocker.
            val key = Modifier.width(3.2.dp * k)
                .background(Brush.horizontalGradient(listOf(Color(0xFFC4C7CB), Color(0xFFF2F3F5), Color(0xFF8F9398))), RoundedCornerShape(topEnd = 1.6.dp * k, bottomEnd = 1.6.dp * k))
            Box(Modifier.align(Alignment.TopEnd).offset(x = (-1.9).dp * k, y = 112.dp * k).then(key).height(40.dp * k))
            Box(Modifier.align(Alignment.TopEnd).offset(x = (-1.9).dp * k, y = 172.dp * k).then(key).height(72.dp * k))
            Box(
                Modifier.width(width).height(height)
                    .shadow(28.dp * k, RoundedCornerShape(radius), ambientColor = Color.Black.copy(alpha = 0.55f), spotColor = Color.Black.copy(alpha = 0.65f))
                    .background(Brush.horizontalGradient(metal), RoundedCornerShape(radius))
                    .background(Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.35f), Color.Transparent, Color.Black.copy(alpha = 0.12f))), RoundedCornerShape(radius))
                    .border(0.6.dp * k, Color(0xFF6B6F74), RoundedCornerShape(radius)),
            ) {
                // Antenna bands: the plastic breaks in the rail, near each corner.
                val band = Modifier.width(rail).height(1.4.dp * k).background(Color(0xFF7A7E83).copy(alpha = 0.8f))
                Box(Modifier.align(Alignment.TopStart).offset(y = 64.dp * k).then(band))
                Box(Modifier.align(Alignment.TopEnd).offset(y = 64.dp * k).then(band))
                Box(Modifier.align(Alignment.BottomStart).offset(y = (-64).dp * k).then(band))
                Box(Modifier.align(Alignment.BottomEnd).offset(y = (-64).dp * k).then(band))
                Box(
                    Modifier.fillMaxSize().padding(rail)
                        .background(Brush.verticalGradient(listOf(Color(0xFF3A3C40), Color(0xFF141517))), RoundedCornerShape(radius - rail))
                        .padding(glass)
                        .background(Color.Black, RoundedCornerShape(radius - rail - glass))
                        .padding(bezel)
                        .clip(RoundedCornerShape(radius - inset)),
                ) {
                    Screen(screen, k)
                }
            }
        }
    }

    /** The app's picture under Android's status bar in the app's own top colour, with the lens and the gesture bar. */
    @Composable
    private fun BoxScope.Screen(screen: ImageBitmap, k: Float) {
        val pixels = screen.toPixelMap(0, 0, 4, 4)
        val top = pixels[2, 2]
        val ink = if (top.luminance() > 0.5f) Color(0xFF1B1B1F) else Color.White
        val bar = 30.dp * k
        Box(Modifier.fillMaxSize().background(top))
        Image(screen, null, Modifier.fillMaxSize().padding(top = bar), contentScale = ContentScale.FillWidth, alignment = Alignment.TopCenter)
        Row(Modifier.fillMaxWidth().height(bar).padding(start = 22.dp * k, end = 20.dp * k, top = 2.dp * k), verticalAlignment = Alignment.CenterVertically) {
            Text("9:41", color = ink, style = TextStyle(fontFamily = Lato, fontWeight = FontWeight.Medium, fontSize = (11f * k).sp))
            Spacer(Modifier.weight(1f))
            StatusIcons(ink, k)
        }
        // The punch-hole lens: black glass with a faint blue coating and a glint.
        Box(Modifier.align(Alignment.TopCenter).offset(y = 10.dp * k).size(9.5.dp * k).background(Color.Black, CircleShape)) {
            Box(Modifier.align(Alignment.Center).size(5.dp * k).background(Brush.radialGradient(listOf(Color(0xFF1D2A44), Color(0xFF07090E))), CircleShape))
            Box(Modifier.align(Alignment.Center).offset(x = (-1).dp * k, y = (-1).dp * k).size(1.3.dp * k).background(Color.White.copy(alpha = 0.55f), CircleShape))
        }
        Box(Modifier.align(Alignment.BottomCenter).offset(y = (-7).dp * k).width(96.dp * k).height(3.6.dp * k).background(ink.copy(alpha = 0.85f), CircleShape))
        // A faint sheen across the glass.
        Box(Modifier.fillMaxSize().background(Brush.linearGradient(0f to Color.White.copy(alpha = 0.07f), 0.35f to Color.Transparent, start = Offset.Zero, end = Offset(900f, 1400f))))
    }

    /** Android's own status icons: Wi-Fi fan, signal triangle, battery pill. */
    @Composable
    private fun StatusIcons(ink: Color, k: Float) {
        Canvas(Modifier.width(46.dp * k).height(11.dp * k)) {
            val u = size.height
            // Wi-Fi: a filled quarter-circle fan pointing down.
            val wifi = Path().apply {
                moveTo(u * 0.7f, u * 0.95f)
                arcTo(androidx.compose.ui.geometry.Rect(Offset(u * 0.7f, u * 0.95f), u * 0.92f), 225f, 90f, false)
                close()
            }
            drawPath(wifi, ink)
            // Signal: a right triangle rising to the right.
            val sx = u * 1.75f
            val signal = Path().apply { moveTo(sx, u * 0.95f); lineTo(sx + u * 0.95f, u * 0.95f); lineTo(sx + u * 0.95f, u * 0.05f); close() }
            drawPath(signal, ink)
            // Battery: a rounded pill, mostly full, with its cap.
            val bx = u * 3.05f
            drawRoundRect(ink.copy(alpha = 0.35f), Offset(bx, u * 0.2f), Size(u * 1.45f, u * 0.62f), CornerRadius(u * 0.2f))
            drawRoundRect(ink, Offset(bx, u * 0.2f), Size(u * 1.1f, u * 0.62f), CornerRadius(u * 0.2f))
            drawRoundRect(ink.copy(alpha = 0.35f), Offset(bx + u * 1.5f, u * 0.38f), Size(u * 0.1f, u * 0.26f), CornerRadius(u * 0.05f))
        }
    }

    @Composable
    private fun Features() {
        val items = listOf(
            "Plain words" to "“Every last Saturday” sets the date and the repeat.",
            "Reminders" to "On time, and you can tick them done from the notification.",
            "Pages" to "Long notes with headings and checklists.",
            "Tags" to "Type #trip, then tap it to see everything with it.",
            "Search" to "Find anything you've saved, on any day.",
            "Insights" to "When you capture things, and what you finish.",
            "Export" to "Everything in one file, whenever you like.",
            "No account" to "Nothing to sign up for. Open it and write.",
        )
        Column(Modifier.padding(horizontal = 22.dp).padding(top = 6.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            items.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(11.dp)) {
                    pair.forEach { (title, body) ->
                        Column(Modifier.weight(1f).height(124.dp).background(Color.White, RoundedCornerShape(20.dp)).padding(horizontal = 15.dp, vertical = 14.dp)) {
                            Box(Modifier.size(7.dp).background(Color(0xFF4F8A10), CircleShape))
                            Spacer(Modifier.height(8.dp))
                            Text(title, color = Color(0xFF111111), style = TextStyle(fontFamily = Lato, fontWeight = FontWeight.Bold, fontSize = 16.5.sp))
                            Spacer(Modifier.height(4.dp))
                            Text(body, color = Color(0xFF5A5A5A), style = TextStyle(fontFamily = Lato, fontSize = 12.sp, lineHeight = 16.sp))
                        }
                    }
                }
            }
        }
    }
}
