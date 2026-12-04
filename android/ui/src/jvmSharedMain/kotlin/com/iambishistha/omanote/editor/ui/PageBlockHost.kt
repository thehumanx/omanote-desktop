package com.iambishistha.omanote.editor.ui

import com.iambishistha.omanote.domain.Bookmark
import com.iambishistha.omanote.domain.Todo
import java.io.File

/**
 * What a page's artifact blocks need from the app: the checklist block's todo (its status is
 * the row's), the link block's bookmark, and image files. Notes have none.
 */
interface PageBlockHost {
    fun todoFor(key: String?): Todo?
    fun toggle(todo: Todo)
    fun bookmarkFor(key: String?): Bookmark?
    fun imageFile(objectKey: String): File?
    fun openUrl(url: String)
    /** The slash menu's image item: pick a photo and add it after this block. */
    fun pickImage(afterBlockId: String)
}
