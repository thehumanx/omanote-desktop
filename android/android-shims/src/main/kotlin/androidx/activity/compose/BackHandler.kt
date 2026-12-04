package androidx.activity.compose

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.remember
import com.iambishistha.omanote.platform.LocalDesktopBack

/**
 * Desktop stand-in for Android's BackHandler: the innermost enabled handler gets Escape (and the
 * mouse's back button), as the innermost one gets the back gesture on the phone.
 */
@Composable
fun BackHandler(enabled: Boolean = true, onBack: () -> Unit) {
    val dispatcher = LocalDesktopBack.current
    val handler = remember { com.iambishistha.omanote.platform.DesktopBackHandler(enabled, onBack) }
    SideEffect {
        handler.enabled = enabled
        handler.onBack = onBack
    }
    DisposableEffect(dispatcher) {
        dispatcher.add(handler)
        onDispose { dispatcher.remove(handler) }
    }
}
