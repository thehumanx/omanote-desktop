package com.iambishistha.omanote.ui.theme

import androidx.compose.animation.core.CubicBezierEasing

/** `motion` in src/design-system/tokens.ts (TypeScript, not CSS, so copied by hand). */
object Motion {
    const val FAST = 150
    const val BASE = 200
    const val SLOW = 300
    const val DRAWER = 360

    /** easeInCubic: entrances that accelerate away. */
    val EaseIn = CubicBezierEasing(0.55f, 0.055f, 0.675f, 0.19f)

    /** easeOutExpo: exits, collapses. */
    val EaseOut = CubicBezierEasing(0.23f, 1f, 0.32f, 1f)

    /** easeInOutCubic: navigation transitions. */
    val EaseInOut = CubicBezierEasing(0.77f, 0f, 0.175f, 1f)

    /** iOS-style drawer. */
    val Drawer = CubicBezierEasing(0.32f, 0.72f, 0f, 1f)
}
