package com.iambishistha.omanote.domain

import java.time.ZoneId

/** "Now" and the local zone, injected so nothing reads the system clock directly. */
interface Clock {
    fun now(): Long
    val zone: ZoneId
}

object SystemClock : Clock {
    override fun now(): Long = System.currentTimeMillis()
    override val zone: ZoneId get() = ZoneId.systemDefault()
}

/** For tests: a clock that only moves when told to. */
class FixedClock(var millis: Long, override val zone: ZoneId) : Clock {
    override fun now(): Long = millis
}
