package com.iambishistha.omanote.desktop.perf

import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.isCtrlPressed
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.platform.PerfProbe
import java.io.File
import java.util.concurrent.LinkedBlockingQueue
import kotlin.coroutines.ContinuationInterceptor
import kotlin.coroutines.EmptyCoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Debug-only performance overlay and log, on with `OMANOTE_PERF=1` (off, nothing here runs).
 *
 * - Frame pacing: the gap between successive frame-clock ticks (what the eye sees as smoothness).
 * - Frame work: from a frame's tick until the UI thread is free again (composition, layout, draw
 *   recording; GPU time and presentation are not in it).
 * - Key latency: a key press until the end of the first frame's work after it.
 * - Stalls: a watchdog posts to the UI thread every 4 ms; a post that waits more than 8 ms is a
 *   stall, logged with what the UI thread was running.
 *
 * Everything goes to [logFile] as CSV, written off the UI thread. F12 hides the panel, F9 runs the
 * scripted scroll on the list on screen.
 */
object PerfMonitor {
    val enabled: Boolean = System.getenv("OMANOTE_PERF") == "1"
    val processStart: Long = runCatching { java.lang.management.ManagementFactory.getRuntimeMXBean().startTime }.getOrDefault(0L)
    @Volatile var firstFrameAt: Long = 0

    /** Start-up steps, timed before the log exists; written out as `boot` lines once it does. */
    private val bootMarks = java.util.concurrent.ConcurrentLinkedQueue<String>()
    fun boot(step: String) { if (enabled) { val line = "boot,$processStart,${System.currentTimeMillis()},$step"; if (started) log(line) else bootMarks.add(line) } }
    @Volatile private var started = false
    @Volatile private var pendingKeyNs: Long = 0
    @Volatile var uiThread: Thread? = null

    private val out = LinkedBlockingQueue<String>()
    var logFile: File? = null
        private set

    fun start(dir: File) {
        if (!enabled) return
        PerfProbe.enabled = true
        PerfProbe.onMark = { boot(it) }
        val f = System.getenv("OMANOTE_PERF_LOG")?.let(::File) ?: File(dir, "perf.csv")
        f.parentFile?.mkdirs()
        logFile = f
        Thread({
            f.bufferedWriter().use { w ->
                while (true) {
                    val line = out.take()
                    w.write(line); w.newLine()
                    if (out.isEmpty()) w.flush()
                }
            }
        }, "perf-log").apply { isDaemon = true; start() }
        startWriteTracking()
        started = true
        while (true) log(bootMarks.poll() ?: break)
        log("meta,${System.currentTimeMillis()},jvm=${System.getProperty("java.vm.vendor")} ${System.getProperty("java.runtime.version")},gc=${java.lang.management.ManagementFactory.getGarbageCollectorMXBeans().joinToString("+") { it.name }}")
        Thread({
            while (true) {
                Thread.sleep(5_000)
                val rt = Runtime.getRuntime()
                val heap = (rt.totalMemory() - rt.freeMemory()) / 1_048_576
                val rss = runCatching { File("/proc/self/status").readLines().first { it.startsWith("VmRSS") }.filter(Char::isDigit).toLong() / 1024 }.getOrDefault(-1)
                log("mem,${System.currentTimeMillis()},$heap,$rss")
            }
        }, "perf-mem").apply { isDaemon = true; start() }
    }

    fun log(line: String) { if (enabled) out.offer(line) }

    /**
     * With `OMANOTE_PERF_WRITES=1`: every write to Compose state is attributed to the code that
     * made it (the first omanote frame on the stack, else the first Compose one), and every 5 s
     * the top writers are logged as `writes` lines. At idle, whatever shows up is what redraws.
     */
    private val writers = java.util.concurrent.ConcurrentHashMap<String, java.util.concurrent.atomic.AtomicLong>()

    fun startWriteTracking() {
        if (!enabled || System.getenv("OMANOTE_PERF_WRITES") != "1") return
        androidx.compose.runtime.snapshots.Snapshot.registerGlobalWriteObserver { obj ->
            val st = Thread.currentThread().stackTrace
            // The chain under the write: up to 5 frames past the snapshot machinery and this observer.
            val chain = st.dropWhile { !it.className.startsWith("androidx.compose.runtime.snapshots") }
                .dropWhile { it.className.startsWith("androidx.compose.runtime.snapshots") || it.className.startsWith("androidx.compose.runtime.Snapshot") }
                .take(5).joinToString(" < ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" }
            val key = "$chain [${obj.javaClass.simpleName}]"
            writers.getOrPut(key) { java.util.concurrent.atomic.AtomicLong() }.incrementAndGet()
        }
        Thread({
            while (true) {
                Thread.sleep(5_000)
                val top = writers.entries.sortedByDescending { it.value.get() }.take(12)
                log("writes,${System.currentTimeMillis()},\"" + top.joinToString(" | ") { "${it.value.get()} ${it.key}" } + "\"")
                writers.clear()
            }
        }, "perf-writes").apply { isDaemon = true; start() }
    }
    fun mark(label: String) = log("mark,${System.currentTimeMillis()},$label")

    /** Call from the window's key handler: the press whose latency the next frame measures. */
    fun onKey(e: KeyEvent): Boolean {
        if (!enabled || e.type != KeyEventType.KeyDown) return false
        if (System.getenv("OMANOTE_PERF_KEYS") == "1") log("keyname,${System.currentTimeMillis()},${e.key},ctrl=${e.isCtrlPressed}")
        if (e.key == Key.F12) { panelVisible.value = !panelVisible.value; return true }
        if (e.key == Key.F9) { scrollRequests.value++; return true }
        if (e.key == Key.F8) { nudges.value++; return true }
        val action = when (e.key) { Key.F4 -> "crash"; Key.F5 -> "open-page"; Key.F6 -> "open-link"; Key.F7 -> "row-menu"; Key.F10 -> "open-folder"; Key.F11 -> "past-day"; else -> null }
        if (action != null) { PerfProbe.actions[action]?.invoke() ?: log("mark,${System.currentTimeMillis()},missing-$action"); return true }
        if (pendingKeyNs == 0L) pendingKeyNs = System.nanoTime()
        return false
    }

    internal val panelVisible = mutableStateOf(true)
    internal val scrollRequests = mutableStateOf(0)
    /** F8: scroll the list on screen down by 600 px at once (to look at it mid-scroll). */
    internal val nudges = mutableStateOf(0)

    // Rolling window for the panel: the last 240 frame gaps and work times.
    private val gaps = FloatArray(240)
    private val works = FloatArray(240)
    private var n = 0
    internal var dropped = 0
    internal var stalls = 0
    internal var lastKeyMs = 0f

    internal fun record(gapMs: Float, workMs: Float) { gaps[n % gaps.size] = gapMs; works[n % works.size] = workMs; n++ }

    internal fun summary(): String {
        val k = minOf(n, gaps.size)
        if (k < 2) return "waiting for frames"
        val g = gaps.copyOf(k).sorted(); val w = works.copyOf(k).sorted()
        fun p(a: List<Float>, q: Double) = a[((a.size - 1) * q).toInt()]
        val fps = 1000f / (g.sum() / k)
        val recs = PerfProbe.recompositions.entries.sortedByDescending { it.value.get() }.take(6).joinToString("\n") { "  ${it.key} ${it.value.get()}" }
        return "fps %.0f   dropped %d   stalls>8ms %d\ngap  p50 %.1f p95 %.1f p99 %.1f ms\ncpu  p50 %.1f p95 %.1f p99 %.1f ms\nlast key→next frame %.1f ms\nheap %d MB\nrecompositions\n%s".format(
            fps, dropped, stalls, p(g, .5), p(g, .95), p(g, .99), p(w, .5), p(w, .95), p(w, .99), lastKeyMs,
            (Runtime.getRuntime().let { it.totalMemory() - it.freeMemory() }) / 1_048_576, recs,
        )
    }

    private val threads = java.lang.management.ManagementFactory.getThreadMXBean()
    private fun uiCpuNs(): Long = uiThread?.let { threads.getThreadCpuTime(it.id) } ?: 0L
    private var lastCpu = 0L
    private var keyFrames = 0

    /**
     * At each frame tick: the gap since the last one, and the UI thread's CPU time since the last
     * one (the real work of one frame: composition, layout, draw recording, and whatever else ran
     * on it in between). Key latency: the press until the first tick after it ("to frame") and the
     * second ("to next frame", by which the first frame's work and submission are done).
     */
    internal fun frameStarted(gapMs: Float) {
        val cpu = uiCpuNs()
        val workMs = if (lastCpu == 0L) 0f else (cpu - lastCpu) / 1e6f
        lastCpu = cpu
        record(gapMs, workMs)
        val wall = System.currentTimeMillis()
        log("frame,$wall,%.3f,%.3f".format(gapMs, workMs))
        val key = pendingKeyNs
        if (key != 0L) {
            val ms = (System.nanoTime() - key) / 1e6f
            keyFrames++
            if (keyFrames == 1) log("key,$wall,%.3f".format(ms))
            else { lastKeyMs = ms; log("key2,$wall,%.3f".format(ms)); pendingKeyNs = 0; keyFrames = 0 }
        }
    }

    /**
     * Stalls: every millisecond, how much CPU the UI thread used. A run of busy samples (over 80%
     * busy) longer than 8 ms is a stall, logged with the UI thread's stack from the middle of it.
     * Post latency: how long a task posted to the UI thread waits to run (every 50 ms).
     */
    internal fun startWatchdog(dispatcher: CoroutineDispatcher) {
        Thread({
            var busySince = 0L; var lastWall = System.nanoTime(); var lastC = uiCpuNs(); var stack: Array<StackTraceElement>? = null
            var nextPost = 0L
            while (true) {
                Thread.sleep(1)
                val wall = System.nanoTime(); val c = uiCpuNs()
                val busy = (c - lastC) >= 0.8 * (wall - lastWall)
                if (busy) {
                    if (busySince == 0L) busySince = lastWall
                    if (stack == null && wall - busySince > 4_000_000) stack = uiThread?.stackTrace
                } else if (busySince != 0L) {
                    val ms = (lastWall - busySince) / 1e6f
                    if (ms > 8f) {
                        stalls++
                        val where = stack?.filter { it.className.startsWith("com.iambishistha") || it.className.startsWith("androidx.compose") || it.className.startsWith("dev.nucleus") || it.className.startsWith("org.jetbrains.skia") }?.take(8)?.joinToString(" < ") { "${it.className.substringAfterLast('.')}.${it.methodName}:${it.lineNumber}" } ?: "?"
                        log("stall,${System.currentTimeMillis()},%.1f,\"%s\"".format(ms, where))
                    }
                    busySince = 0L; stack = null
                }
                lastWall = wall; lastC = c
                if (wall >= nextPost) {
                    nextPost = wall + 50_000_000
                    val posted = System.nanoTime()
                    dispatcher.dispatch(EmptyCoroutineContext, Runnable { log("post,${System.currentTimeMillis()},%.3f".format((System.nanoTime() - posted) / 1e6f)) })
                }
            }
        }, "perf-watchdog").apply { isDaemon = true; start() }
    }
}

/** The overlay: wrap the window's content with it. Off, it's just [content]. */
@Composable
fun PerfOverlay(content: @Composable () -> Unit) {
    if (!PerfMonitor.enabled) { content(); return }
    Box {
        content()
        PerfPanel()
    }
}

@Composable
private fun BoxScope.PerfPanel() {
    val scope = rememberCoroutineScope()
    val dispatcher = scope.coroutineContext[ContinuationInterceptor] as CoroutineDispatcher
    var text by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        PerfMonitor.uiThread = Thread.currentThread()
        PerfMonitor.log("meta,${System.currentTimeMillis()},uiThread=${Thread.currentThread().name},dispatcher=${dispatcher.javaClass.name}")
        PerfMonitor.startWatchdog(dispatcher)
        var last = 0L
        while (true) {
            withFrameNanos { t ->
                if (last == 0L) {
                    PerfMonitor.firstFrameAt = System.currentTimeMillis()
                    PerfMonitor.log("start,${PerfMonitor.processStart},${PerfMonitor.firstFrameAt}")
                } else {
                    val gap = (t - last) / 1e6f
                    if (gap > 1.5f * 16.67f) PerfMonitor.dropped += ((gap / 16.67f).toInt() - 1).coerceAtLeast(1)
                    PerfMonitor.frameStarted(gap)
                }
                last = t
            }
        }
    }
    LaunchedEffect(Unit) {
        var logged = false
        while (true) {
            delay(500)
            text = PerfMonitor.summary()
            if (!logged && PerfProbe.firstContentAt != 0L) {
                PerfMonitor.log("content,${PerfMonitor.processStart},${PerfProbe.firstContentAt}")
                logged = true
            }
        }
    }
    val runs by PerfMonitor.scrollRequests
    LaunchedEffect(runs) {
        if (runs == 0) return@LaunchedEffect
        val (name, state) = PerfProbe.scrollTarget ?: return@LaunchedEffect PerfMonitor.mark("scroll-none")
        scope.launch {
            PerfMonitor.mark("scroll-start:$name")
            repeat(3) {
                state.animateScrollBy(12_000f, tween(3_000, easing = LinearEasing))
                state.animateScrollBy(-12_000f, tween(3_000, easing = LinearEasing))
            }
            PerfMonitor.mark("scroll-end:$name")
        }
    }
    val nudged by PerfMonitor.nudges
    LaunchedEffect(nudged) {
        if (nudged == 0) return@LaunchedEffect
        PerfProbe.scrollTarget?.second?.scrollBy(600f)
    }
    if (PerfMonitor.panelVisible.value) {
        Text(
            text,
            Modifier.align(Alignment.TopEnd).padding(8.dp).background(Color(0xCC000000), RoundedCornerShape(6.dp)).padding(8.dp),
            color = Color(0xFF9BFF9B), fontSize = 11.sp, lineHeight = 14.sp, fontFamily = FontFamily.Monospace,
        )
    }
}
