package com.iambishistha.omanote.data.trash

/** What a Trash entry is. [indexType] names its hashtag and search rows (folders have none). */
enum class TrashKind(val indexType: String?) {
    TODO("todo"), NOTE("note"), BOOKMARK("bookmark"), EVENT("event"), PAGE("page"), FILE("file"),
    TODO_FOLDER(null), NOTE_FOLDER(null), BOOKMARK_CATEGORY(null),
    ;

    /** The table, which is the record's kind for sync. */
    val syncKind: String get() = when (this) {
        TODO -> "todos"; NOTE -> "notes"; BOOKMARK -> "bookmarks"; EVENT -> "events"; PAGE -> "pages"; FILE -> "files"
        TODO_FOLDER -> "todo_folders"; NOTE_FOLDER -> "note_folders"; BOOKMARK_CATEGORY -> "bookmark_categories"
    }
}

/** Items deleted within this long of their folder were deleted with it ("Delete folder and todos"). */
const val DELETED_TOGETHER_MS = 1_000L

fun deletedTogether(item: Long?, folder: Long?): Boolean =
    item != null && folder != null && kotlin.math.abs(item - folder) <= DELETED_TOGETHER_MS
