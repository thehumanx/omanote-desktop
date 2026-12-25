package com.iambishistha.omanote.desktop.update

import com.iambishistha.omanote.ui.update.ReleaseAsset
import com.iambishistha.omanote.ui.update.UpdateState
import com.iambishistha.omanote.ui.update.UpdatesHost
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import java.io.File

/**
 * The desktop's updates: checks (on launch after a short wait, then every 6 hours while
 * [autoCheck] is on), and on request downloads, verifies and installs, but only once sync is idle,
 * so a transfer is never cut off. [exit] closes omanote when the installer needs it gone.
 */
class DesktopUpdates(
    private val check: suspend () -> UpdateState,
    private val download: suspend (ReleaseAsset, (Float) -> Unit) -> File?,
    private val installer: Installer,
    private val syncBusy: StateFlow<Boolean>,
    private val scope: CoroutineScope,
    /** Closes omanote; once it has shut down, the caller starts the given command (the new version), if any. */
    private val exit: (relaunch: List<String>?) -> Unit,
    /** Checks the file again just before installing. */
    private val verify: (File, ReleaseAsset) -> Boolean = ::fileMatches,
    /** Why omanote can't close yet without losing something typed, or null. */
    private val unsaved: suspend () -> String? = { null },
    override val version: String = "",
    initialAutoCheck: Boolean = true,
    private val saveAutoCheck: (Boolean) -> Unit = {},
    private val menuEntry: (() -> Unit)? = null,
    menuEntryMissing: Boolean = false,
) : UpdatesHost {
    private val _state = MutableStateFlow<UpdateState>(UpdateState.Idle)
    override val state: StateFlow<UpdateState> = _state
    private val _auto = MutableStateFlow(initialAutoCheck)
    override val autoCheck: StateFlow<Boolean> = _auto
    private val _menu = MutableStateFlow(menuEntry != null && menuEntryMissing)
    override val canAddMenuEntry: StateFlow<Boolean> = _menu

    /** Starts the automatic checks. */
    fun start(firstDelayMs: Long = 10_000, everyMs: Long = 6 * 60 * 60 * 1000L) {
        scope.launch {
            delay(firstDelayMs)
            while (true) {
                if (_auto.value && (_state.value is UpdateState.Idle || _state.value is UpdateState.Failed)) checkNow()
                delay(everyMs)
            }
        }
    }

    override fun setAutoCheck(on: Boolean) {
        _auto.value = on
        saveAutoCheck(on)
    }

    override fun checkNow() {
        if (_state.value !is UpdateState.Idle && _state.value !is UpdateState.Failed) return
        _state.value = UpdateState.Checking
        scope.launch { _state.value = check() }
    }

    override fun install() {
        val ready = _state.value
        val available = ready as? UpdateState.Available
        if (available == null && ready !is UpdateState.Ready) return
        val release = available?.release ?: (ready as UpdateState.Ready).release
        val asset = available?.asset ?: release.assets.values.firstOrNull { (ready as UpdateState.Ready).file.name == it.url.substringAfterLast('/') }
        // Set before launching, so a second click finds a download already under way.
        if (available != null) _state.value = UpdateState.Downloading(0f)
        scope.launch {
            val file = (ready as? UpdateState.Ready)?.file ?: download(available!!.asset) { _state.value = UpdateState.Downloading(it) }
            if (file == null) {
                _state.value = UpdateState.Failed("The download didn't finish or didn't match. Try again.")
                return@launch
            }
            _state.value = UpdateState.Ready(file, release)
            syncBusy.first { !it }
            if (asset == null || !verify(file, asset)) {
                file.delete()
                _state.value = UpdateState.Failed("The downloaded update changed before it could install. Try again.")
                return@launch
            }
            unsaved()?.let { _state.value = UpdateState.Failed("$it Then update again."); return@launch }
            val result = runCatching { installer.install(file) }.getOrNull()
            when (result?.outcome) {
                InstallOutcome.Restarting -> exit(result.relaunch)
                InstallOutcome.OpenedInstaller, InstallOutcome.NeedsManualStep -> _state.value = UpdateState.Idle
                null -> _state.value = UpdateState.Failed("omanote couldn't install the update. Download it from omanote.com/download.")
            }
        }
    }

    override fun addMenuEntry() {
        menuEntry?.let { runCatching(it) }
        _menu.value = false
    }
}
