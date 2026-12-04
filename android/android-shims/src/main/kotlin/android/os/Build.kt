package android.os

/** Desktop stand-in: no Android version, so every `SDK_INT >= …` check takes its older path. */
object Build {
    @JvmField val MODEL: String? = null

    object VERSION {
        const val SDK_INT: Int = 0
    }

    object VERSION_CODES {
        const val O = 26
        const val P = 28
        const val Q = 29
        const val R = 30
        const val S = 31
        const val TIRAMISU = 33
    }
}
