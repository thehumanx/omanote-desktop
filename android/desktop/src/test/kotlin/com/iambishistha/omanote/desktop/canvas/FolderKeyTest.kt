package com.iambishistha.omanote.desktop.canvas

import com.iambishistha.omanote.domain.DayGroup
import com.iambishistha.omanote.ui.canvas.feedRows
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The owner's crash (2026-12-22): a todo folder and a bookmark folder both named "Others" on one
 * day gave the canvas list two rows keyed "folder-Others", which Compose refuses.
 */
class FolderKeyTest {
    @Test fun twoFoldersWithOneNameGetTheirOwnRows() {
        val groups = listOf(
            DayGroup.Folder("todo:others", "Others", null, null, null, emptyList(), 2),
            DayGroup.Folder("bookmark:others", "Others", null, null, null, emptyList(), 1),
        )
        val keys = feedRows(groups).map { it.key }
        assertEquals(keys.toSet().size, keys.size)
    }
}
