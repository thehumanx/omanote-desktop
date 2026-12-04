package android.util

/** Desktop stand-in for Android's Log: warnings to stderr, debug lines dropped. */
object Log {
    fun d(tag: String, msg: String): Int = 0
    fun w(tag: String, msg: String): Int { System.err.println("$tag: $msg"); return 0 }
    fun w(tag: String, msg: String, tr: Throwable?): Int { System.err.println("$tag: $msg ${tr ?: ""}"); return 0 }
    fun e(tag: String, msg: String, tr: Throwable? = null): Int { System.err.println("$tag: $msg ${tr ?: ""}"); return 0 }
}
