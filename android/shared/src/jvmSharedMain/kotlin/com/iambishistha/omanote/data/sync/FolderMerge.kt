package com.iambishistha.omanote.data.sync

import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.repo.Repositories

/**
 * After a sync, folders of one kind with the same name (ignoring case and spaces at the ends)
 * become one: the lowest id stays, its twins' items move into it, and the twins are deleted. Each
 * device picks the same folder, so "Others" made on two devices ends up as one.
 */
internal class FolderMerge(private val db: OmanoteDb, private val repos: Repositories) {
    suspend fun run() {
        mergeTodoFolders()
        mergeNoteFolders()
        mergeBookmarkCategories()
    }

    private fun <T> twins(folders: List<T>, id: (T) -> String, name: (T) -> String): List<Pair<T, List<T>>> =
        folders.groupBy { name(it).trim().lowercase() }.values.filter { it.size > 1 }.map { group ->
            val keep = group.minBy(id)
            keep to group.filter { id(it) != id(keep) }
        }

    private suspend fun mergeTodoFolders() {
        val live = db.todoFolders().all().map { it.row }.filter { it.deletedAt == null }
        for ((keep, others) in twins(live, { it.id }, { it.name })) for (other in others) {
            for (t in db.todos().byFolder(other.id).map { it.row }) repos.todos.upsert(t.copy(folderId = keep.id, folderName = keep.name))
            repos.todoFolders.softDelete(other.id)
        }
    }

    private suspend fun mergeNoteFolders() {
        val live = db.noteFolders().all().map { it.row }.filter { it.deletedAt == null }
        for ((keep, others) in twins(live, { it.id }, { it.name })) for (other in others) {
            for (n in db.notes().byFolder(other.id).map { it.row }) repos.notes.upsert(n.copy(folderId = keep.id, folderName = keep.name))
            repos.noteFolders.softDelete(other.id)
        }
    }

    private suspend fun mergeBookmarkCategories() {
        val live = db.bookmarkCategories().all().map { it.row }.filter { it.deletedAt == null }
        for ((keep, others) in twins(live, { it.id }, { it.name })) for (other in others) {
            for (b in db.bookmarks().byCategory(other.id).map { it.row }) repos.bookmarks.upsert(b.copy(categoryId = keep.id))
            repos.bookmarkCategories.softDelete(other.id)
        }
    }
}
