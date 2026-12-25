package com.iambishistha.omanote.desktop.inbox

import com.iambishistha.omanote.data.inbox.Inbox
import com.iambishistha.omanote.data.inbox.InboxFolder
import com.iambishistha.omanote.data.inbox.InboxFolders
import com.iambishistha.omanote.data.inbox.InboxSave
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.domain.Bookmark
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import java.io.File

/**
 * While omanote is open: adds what the browser left in the [inbox], and keeps the folder list the
 * browser shows up to date (spec 2026-12-24-extension-to-app).
 */
class InboxWatcher(
    private val inbox: Inbox,
    private val repos: Repositories,
    private val scope: CoroutineScope,
    private val add: suspend (InboxSave) -> Bookmark?,
    /** A new bookmark, whose preview is still to be fetched. */
    private val onBookmark: (Bookmark) -> Unit,
    private val onUnread: () -> Unit,
) {
    private var job: Job? = null
    /** Saves the database wouldn't take: how often, and when to try again. */
    private val failed = mutableMapOf<String, Failure>()
    private class Failure(val times: Int, val againAt: Long)

    fun start() {
        job = scope.launch(Dispatchers.IO) {
            launch { folderList() }
            // A look at one small folder: Java's own watching takes up to ten seconds on a Mac.
            while (true) { look(System.nanoTime() / 1_000_000); delay(LOOK_EVERY_MS) }
        }
    }

    /** Before the database closes. */
    suspend fun closeAndWait() { job?.cancelAndJoin() }

    /** One look at the inbox at [now], in milliseconds. A save that failed waits longer each time, up to a minute. */
    suspend fun look(now: Long) {
        val files = inbox.waiting()
        failed.keys.retainAll(files.mapTo(HashSet()) { it.name })
        drain(files.filter { file -> failed[file.name].let { it == null || it.againAt <= now } }, now)
    }

    suspend fun drain(files: List<File> = inbox.waiting(), now: Long = 0) {
        for (file in files) {
            val save = inbox.read(file)
            if (save == null) {
                // Gone meanwhile: another omanote window took it.
                if (file.isFile && runCatching { inbox.setAside(file) }.isSuccess) onUnread()
                continue
            }
            try {
                add(save)?.let(onBookmark)
                inbox.done(file)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                // It stays, for a later look.
                val times = (failed[file.name]?.times ?: 0) + 1
                failed[file.name] = Failure(times, now + minOf(LOOK_EVERY_MS shl minOf(times, 6), LONGEST_WAIT_MS))
            }
        }
    }

    private suspend fun folderList() = combine(repos.noteFolders.observeLive(), repos.bookmarkCategories.observeLive(), repos.todoFolders.observeLive()) { notes, bookmarks, todos ->
        InboxFolders(notes.map { InboxFolder(it.id, it.name, it.icon) }, bookmarks.map { InboxFolder(it.id, it.name, it.icon) }, todos.map { InboxFolder(it.id, it.name, it.icon) })
    }.distinctUntilChanged().collectLatest { runCatching { inbox.writeFolders(it) } }

    private companion object { const val LOOK_EVERY_MS = 1_000L; const val LONGEST_WAIT_MS = 60_000L }
}
