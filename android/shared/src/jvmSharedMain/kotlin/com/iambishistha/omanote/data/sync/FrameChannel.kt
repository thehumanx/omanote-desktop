package com.iambishistha.omanote.data.sync

/** Whole messages both ways between two devices: the encrypted connection, or a pipe in tests. */
interface FrameChannel {
    suspend fun send(frame: ByteArray)

    /** The next whole frame, or null once the other side has closed. */
    suspend fun receive(): ByteArray?

    fun close()
}

/** The largest frame either side sends or accepts (a page's picture is the largest thing sent). */
const val MAX_FRAME_BYTES = 16 * 1024 * 1024
