package com.iambishistha.omanote.data.db

import androidx.room.immediateTransaction
import androidx.room.useWriterConnection

/**
 * All of [block] or none of it. Room's multiplatform transaction, so the same data code runs on
 * Android and the desktop; `withTransaction` is Android-only and isn't used anywhere else.
 */
suspend fun <R> OmanoteDb.transaction(block: suspend () -> R): R =
    useWriterConnection { connection -> connection.immediateTransaction { block() } }
