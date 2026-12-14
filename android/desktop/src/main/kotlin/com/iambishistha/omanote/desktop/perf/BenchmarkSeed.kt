package com.iambishistha.omanote.desktop.perf

import com.iambishistha.omanote.AppGraph
import com.iambishistha.omanote.data.event.NewEvent
import com.iambishistha.omanote.data.note.NewNote
import com.iambishistha.omanote.data.todo.NewTodo
import com.iambishistha.omanote.domain.toDateKey
import com.iambishistha.omanote.ui.hints.HintId
import kotlinx.coroutines.runBlocking

/**
 * Debug only: with `OMANOTE_PERF=1` and `OMANOTE_PERF_SEED=<n>`, a fresh data folder gets a heavy
 * made-up day (n todos, n notes on the canvas, n notes in a "Bench" folder, n/4 events) and skips
 * onboarding, so the benchmark measures the same content every run. Never touches a folder that
 * already has content: it only runs while onboarding hasn't been completed.
 */
fun seedForBenchmark(graph: AppGraph) {
    if (!PerfMonitor.enabled) return
    val n = System.getenv("OMANOTE_PERF_SEED")?.toIntOrNull()?.takeIf { it > 0 } ?: return
    if (graph.userSettings.settings.value.onboardingCompleted) return
    val started = System.currentTimeMillis()
    seedDay(graph, n)
    PerfMonitor.log("seed,${System.currentTimeMillis()},$n,${System.currentTimeMillis() - started}")
}

/** A made-up day of [n] todos, n notes, n folder notes and n/4 events, onboarding done. */
fun seedDay(graph: AppGraph, n: Int) {
    runBlocking {
        graph.userSettings.update { it.copy(onboardingCompleted = true, displayName = "Bench") }
        graph.getStarted.dismiss()
        HintId.entries.forEach { graph.hints.done(it) }
        val today = toDateKey(graph.clock.now(), graph.clock.zone)
        val words = "plan write review call buy fix read ship design test sync draft check send book clean".split(' ')
        fun line(i: Int, len: Int) = (0 until len).joinToString(" ") { words[(i * 7 + it * 3) % words.size] }
        repeat(n) { i ->
            graph.todoActions.create(NewTodo(title = "Todo $i: ${line(i, 6)}", createdDateKey = today))
            graph.noteActions.create(NewNote(body = "Note $i ${line(i, 40)} #bench", createdDateKey = today))
            graph.noteActions.create(NewNote(body = "Folder note $i ${line(i + 3, 60)}\n\n- ${line(i, 8)}\n- ${line(i + 1, 8)}", createdDateKey = today, folderName = "Bench"))
            if (i % 4 == 0) graph.eventActions.create(NewEvent(label = "Event $i ${line(i, 4)}", createdDateKey = today))
        }
    }
}
