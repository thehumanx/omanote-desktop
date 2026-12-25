package com.iambishistha.omanote.desktop

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.ImageComposeScene
import androidx.compose.ui.InternalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.platform.FrameRecomposer
import androidx.compose.ui.platform.PlatformContext
import androidx.compose.ui.scene.CanvasLayersComposeScene
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.iambishistha.omanote.domain.Bookmark
import com.iambishistha.omanote.domain.LinkPreview
import com.iambishistha.omanote.domain.Note
import com.iambishistha.omanote.ui.bookmarks.BookmarkCard
import com.iambishistha.omanote.ui.bookmarks.LocalLinkStyle
import com.iambishistha.omanote.ui.canvas.CanvasNoteBlock
import com.iambishistha.omanote.ui.components.LinkPreviewCard
import com.iambishistha.omanote.ui.theme.OmanoteTheme
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Test

/** A card that opens a link shows the hand all over, its words and picture included. */
@OptIn(InternalComposeUiApi::class)
class LinkCursorTest {
    /** The cursor asked for with the pointer at each of [at], in a window 400 wide. */
    private fun cursors(at: List<Offset>, content: @Composable () -> Unit): List<PointerIcon> {
        // Sets up drawing, which a bare scene leaves to its window.
        ImageComposeScene(1, 1) {}.close()
        var icon = PointerIcon.Default
        val recomposer = FrameRecomposer(Dispatchers.Unconfined) {}
        val scene = CanvasLayersComposeScene(
            frameRecomposer = recomposer, density = Density(1f), size = IntSize(400, 600),
            platformContext = object : PlatformContext by PlatformContext.Empty() { override fun setPointerIcon(pointerIcon: PointerIcon) { icon = pointerIcon } },
        )
        val canvas = Canvas(ImageBitmap(400, 600))
        scene.setContent { OmanoteTheme(dark = false) { Box(Modifier.fillMaxSize()) { Box(Modifier.width(360.dp)) { content() } } } }
        var time = 0L
        fun frame() { time += 16; recomposer.performFrame(time * 1_000_000); scene.measureAndLayout(); scene.draw(canvas) }
        repeat(3) { frame() }
        return at.map { scene.sendPointerEvent(PointerEventType.Move, it, timeMillis = time); repeat(2) { frame() }; icon }.also { scene.close(); recomposer.close() }
    }

    private val picture = Offset(40f, 40f)
    private val words = Offset(150f, 45f)
    private val below = Offset(200f, 580f)

    @Test fun theLinkUnderANote() {
        val seen = cursors(listOf(picture, words, below)) { LinkPreviewCard(LinkPreview(url = "https://example.com/a", title = "larger natural watercourse", siteName = "en.wikipedia.org")) }
        assertEquals(listOf(PointerIcon.Hand, PointerIcon.Hand, PointerIcon.Default), seen)
    }

    @Test fun theWordsKeepTheHandWhereTextCanBeSelected() {
        val seen = cursors(listOf(words)) { SelectionContainer { LinkPreviewCard(LinkPreview(url = "https://example.com/a", title = "larger natural watercourse", siteName = "en.wikipedia.org")) } }
        assertEquals(listOf(PointerIcon.Hand), seen)
    }

    @Test fun aBookmarkInEveryStyle() {
        val bookmark = Bookmark(id = "b1", url = "https://example.com/a", title = "Example post")
        for ((style, stacked) in listOf("card" to false, "card" to true, "compact" to false, "link" to false)) {
            val seen = cursors(listOf(Offset(40f, 20f), below)) {
                CompositionLocalProvider(LocalLinkStyle provides style) { BookmarkCard(bookmark, null, onEdit = {}, onDelete = {}, stacked = stacked) }
            }
            assertEquals("$style, stacked $stacked", listOf(PointerIcon.Hand, PointerIcon.Default), seen)
        }
    }

    @Test fun aLinkInANotesWords() {
        val seen = cursors((4..40 step 4).map { Offset(60f, it.toFloat()) }) { CanvasNoteBlock(Note(id = "n1", body = "https://example.com/b"), edits = com.iambishistha.omanote.ui.notes.NoteEdits(null, kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Unconfined)), onDelete = {}) }
        assertEquals(true, PointerIcon.Hand in seen)
    }
}
