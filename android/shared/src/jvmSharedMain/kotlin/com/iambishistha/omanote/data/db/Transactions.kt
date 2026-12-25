package com.iambishistha.omanote.data.db

import androidx.room.immediateTransaction
import androidx.room.useWriterConnection

/**
 * All of [block] or none of it. Room's multiplatform transaction, so the same data code runs on
 * Android and the desktop; `withTransaction` is Android-only and isn't used anywhere else.
 *
 * Only database work belongs in [block]. Android ties the transaction to a thread, so anything that
 * moves to another one (`withContext`, reading a file) can leave the database locked for good.
 */
suspend fun <R> OmanoteDb.transaction(block: suspend () -> R): R =
    useWriterConnection { connection -> connection.immediateTransaction { block() } }
