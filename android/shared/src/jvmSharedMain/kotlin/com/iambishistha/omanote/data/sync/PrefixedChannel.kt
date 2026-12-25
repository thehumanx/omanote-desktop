package com.iambishistha.omanote.data.sync

/** [rest] with its [first] frame put back: read once to tell what the line is for, then handed on whole. */
class PrefixedChannel(first: ByteArray, private val rest: FrameChannel) : FrameChannel {
    private val pending = java.util.concurrent.atomic.AtomicReference<ByteArray?>(first)
    override suspend fun send(frame: ByteArray) = rest.send(frame)
    override suspend fun receive(): ByteArray? = pending.getAndSet(null) ?: rest.receive()
    override fun close() = rest.close()
}
