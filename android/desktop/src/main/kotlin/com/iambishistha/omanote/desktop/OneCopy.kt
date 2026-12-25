package com.iambishistha.omanote.desktop

import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.channels.FileLock
import java.nio.channels.OverlappingFileLockException

/**
 * One omanote at a time on one data folder: two would show every reminder twice and save over each
 * other. The first holds a lock the system lets go of however it ends; a second asks the first to
 * come to the front, and leaves.
 */
class OneCopy(private val dir: File) {
    private var lock: FileLock? = null
    private val ask = File(dir, "show-window")

    /**
     * True when this is the only copy. A copy that's still closing (an update starting the next one)
     * is waited for, up to [waitMs]; one that answers is up, and stays.
     */
    fun claim(waitMs: Long = 10_000): Boolean {
        if (tryLock()) { ask.delete(); return true }
        runCatching { ask.createNewFile() }
        val until = System.nanoTime() + waitMs * 1_000_000
        while (System.nanoTime() < until) {
            Thread.sleep(100)
            if (!ask.exists()) return false
            if (tryLock()) { ask.delete(); return true }
        }
        ask.delete()
        return false
    }

    /** Whether another copy has asked this one to come to the front, since last asked. */
    fun asked(): Boolean = ask.exists() && ask.delete()

    fun release() {
        lock?.let { l -> runCatching { l.release(); l.acquiredBy().close() } }
        lock = null
    }

    private fun tryLock(): Boolean = try {
        dir.mkdirs()
        val file = RandomAccessFile(File(dir, "omanote.lock"), "rw")
        lock = file.channel.tryLock()
        if (lock == null) file.close()
        lock != null
    } catch (_: OverlappingFileLockException) {
        false
    } catch (_: IOException) {
        // A disk that can't lock files mustn't stop omanote from opening.
        true
    }
}
