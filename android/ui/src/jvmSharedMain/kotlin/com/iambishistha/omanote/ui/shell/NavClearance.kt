package com.iambishistha.omanote.ui.shell

import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** A 16dp gap above the system navigation bar (there is no bottom nav any more). */
val BottomNavClearance = 16.dp

/**
 * Lifts a control pinned to a screen's bottom edge clear of the floating bottom nav, which
 * AppShell draws over the screen (navigationBarsPadding, then 16dp, then 48dp tall).
 */
fun Modifier.aboveBottomNav(): Modifier = navigationBarsPadding().padding(bottom = BottomNavClearance)
