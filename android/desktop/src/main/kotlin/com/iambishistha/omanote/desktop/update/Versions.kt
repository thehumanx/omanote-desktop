package com.iambishistha.omanote.desktop.update

/** Release versions, `MAJOR.MINOR.PATCH` with an optional leading `v`. */
object Versions {
    private fun parse(v: String): List<Int>? =
        v.trim().removePrefix("v").split(".").takeIf { it.size == 3 }?.map { it.toIntOrNull() ?: return null }

    /** Whether [candidate] is a later release than [current]. Anything unreadable is never newer. */
    fun isNewer(candidate: String, current: String): Boolean {
        val a = parse(candidate) ?: return false
        val b = parse(current) ?: return false
        for (i in 0..2) if (a[i] != b[i]) return a[i] > b[i]
        return false
    }
}
