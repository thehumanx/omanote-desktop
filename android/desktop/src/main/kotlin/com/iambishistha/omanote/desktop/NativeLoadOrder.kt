package com.iambishistha.omanote.desktop

/**
 * Loads Skia's native library, and with it the system's C++ library (libstdc++), before anything
 * opens the database. Call it first in [main].
 *
 * The bundled SQLite driver (androidx sqlite-bundled) ships a JNI library with its own copy of
 * GCC 8's C++ library built in, and it exports that copy's locale ids as GNU unique symbols. On
 * Linux the first copy of a unique symbol loaded in the process wins everywhere. Loaded first, the
 * driver's ids replace the system library's own, and a newer libstdc++ (Arch's, for one) numbers
 * its locale facets differently: the first number Skia parses in a shader fetches the wrong facet
 * and the app dies (docs/incidents.md, desktop 1.0.0 and 1.0.1). Loaded first, the system library
 * keeps its own ids and SQLite's copy uses them too.
 */
fun loadGraphicsBeforeDatabase() {
    org.jetbrains.skiko.Library.load()
}
