package com.iambishistha.omanote.ui.components

import androidx.compose.runtime.staticCompositionLocalOf
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.SystemClock

/** The app's clock for screens: MainActivity provides the graph's, tests a fixed one. */
val LocalClock = staticCompositionLocalOf<Clock> { SystemClock }
