package com.iambishistha.omanote.desktop

/**
 * A `kill` (SIGTERM), Ctrl+C (SIGINT) or a closing terminal (SIGHUP) closes omanote the way its
 * window's close button does.
 *
 * The window, its web view and GTK all run on the main thread. The JVM's own answer to these
 * signals is `System.exit` from another thread while GTK is still dispatching events: libc's exit
 * then tears the libraries down under a live WebKitGTK, which dies in native code (SIGSEGV in
 * libwebkit2gtk under libgtk-3, an hs_err log), most often with a link open. So the first signal
 * asks the window to close on its own thread instead: the web view is let go, sync stops, the
 * database closes, and main exits with the signal's code. A second signal, if that close hangs,
 * ends the process at once.
 */
class StopSignals(private val onStop: () -> Unit, private val onForce: (code: Int) -> Unit) {
    /** 128 + the first signal's number once one arrived (the shell's code for it), else 0. */
    @Volatile var exitCode = 0
        private set
    private val count = java.util.concurrent.atomic.AtomicInteger()

    /** A stop signal numbered [signo] arrived: the first closes the window, a later one ends now. */
    fun received(signo: Int) {
        val code = 128 + signo
        if (count.getAndIncrement() == 0) {
            exitCode = code
            onStop()
        } else {
            onForce(code)
        }
    }

    /** Routes SIGTERM, SIGINT and SIGHUP here instead of the JVM's exit (Linux, where GTK runs). */
    fun install() {
        if (!isLinux) return
        for (name in listOf("TERM", "INT", "HUP")) {
            // Refused when the JVM runs with -Xrs or the signal is taken: the JVM's default stays.
            runCatching { sun.misc.Signal.handle(sun.misc.Signal(name)) { received(it.number) } }
        }
    }
}

private val isLinux = System.getProperty("os.name").orEmpty().startsWith("Linux", ignoreCase = true)

/**
 * Ends the process now with [code], through libc's `_exit`: nothing more runs, so no library is torn
 * down under the window. For a second stop signal while the close hangs; falls back to halt.
 */
fun exitNow(code: Int) {
    System.out.flush()
    System.err.flush()
    runCatching { com.sun.jna.NativeLibrary.getInstance("c").getFunction("_exit").invokeVoid(arrayOf<Any>(code)) }
    Runtime.getRuntime().halt(code)
}
