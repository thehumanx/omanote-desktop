package com.iambishistha.omanote.data.db

import androidx.room.Room
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.Dispatchers
import java.io.File

/** The desktop app's database at [file], on the SQLite bundled with the app (no system SQLite needed). */
fun desktopDatabase(file: File): OmanoteDb {
    file.parentFile?.mkdirs()
    return Room.databaseBuilder<OmanoteDb>(name = file.absolutePath)
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .build()
}
