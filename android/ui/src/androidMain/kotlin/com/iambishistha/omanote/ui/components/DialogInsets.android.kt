package com.iambishistha.omanote.ui.components

import android.os.Build
import android.view.Window
import android.view.WindowManager

/**
 * Sets a dialog's window up edge to edge, the way Compose 1.9's DialogWrapper does, so the system
 * bars and keyboard insets reach its content (the link sheet; [com.iambishistha.omanote.platform.EdgeToEdgeDialogWindow]
 * does the same for the shared sheets).
 */
internal fun letInsetsThrough(window: Window) {
    val attrs = window.attributes
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        attrs.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
        attrs.fitInsetsTypes = 0
        attrs.fitInsetsSides = 0
    }
    attrs.softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
    window.attributes = attrs
}
