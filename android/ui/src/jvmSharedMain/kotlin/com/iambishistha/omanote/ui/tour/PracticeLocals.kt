package com.iambishistha.omanote.ui.tour

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.iambishistha.omanote.AppGraph
import com.iambishistha.omanote.data.practice.PracticeSession
import com.iambishistha.omanote.ui.components.LocalLinkPreviews

/**
 * What the practice canvas runs under: the tour, how it ends, which seeded todos are targets, and no
 * link previews (they fetch the web and cache into the real database; the spec keeps practice offline).
 */
@Composable
fun ProvidePracticeLocals(graph: AppGraph, practice: PracticeSession, content: @Composable () -> Unit) {
    val targets by practice.targets.collectAsState()
    CompositionLocalProvider(
        LocalTour provides graph.tour,
        LocalTourLeave provides graph::endTour,
        LocalTourItemTargets provides targets,
        LocalLinkPreviews provides null,
        com.iambishistha.omanote.ui.share.LocalShares provides null,
        content = content,
    )
}
