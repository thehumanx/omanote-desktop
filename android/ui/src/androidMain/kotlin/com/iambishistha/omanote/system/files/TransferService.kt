package com.iambishistha.omanote.system.files

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.wifi.WifiManager
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.iambishistha.omanote.AppGraph
import com.iambishistha.omanote.domain.SentFile
import com.iambishistha.omanote.ui.R
import com.iambishistha.omanote.ui.files.MovingFiles
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/** What the transfer notification says. [percent] is null when the size isn't known. */
data class TransferNotice(val title: String, val text: String?, val percent: Int?)

/** [open] are the files on their way to or from the devices connected now; null when there are none. */
fun transferNotice(open: List<SentFile>, self: String, moving: MovingFiles?): TransferNotice? {
    if (moving != null) return TransferNotice(moving.title, moving.line, moving.percent)
    if (open.isEmpty()) return null
    // Between two files, or just before the first.
    val going = open.count { it.fromDevice == self }
    val coming = open.size - going
    fun files(n: Int) = if (n == 1) "1 file" else "$n files"
    return TransferNotice(when {
        coming == 0 -> "Sending ${files(going)}"
        going == 0 -> "Receiving ${files(coming)}"
        else -> "Sending and receiving files"
    }, null, null)
}

/**
 * Sync runs only while omanote is open, except to finish files already on their way (spec
 * 2026-12-24-file-sending): then [TransferService] keeps Android from closing the connection, until the
 * last file is done. It runs while omanote is open too, for its notification: the shade is where people
 * look for a download. A file that's only waiting never starts it. Used from the main thread.
 */
class AwaySync(
    private val start: () -> Unit,
    private val stop: () -> Unit,
    private val moving: StateFlow<Boolean>,
    /** Whether any file still has to move with a device connected lately. */
    private val left: suspend () -> Boolean,
    val notice: suspend () -> TransferNotice?,
    val cancel: suspend () -> Unit,
    /** False when Android won't start the service. */
    private val startService: () -> Boolean,
    private val scope: CoroutineScope,
) {
    private val _keeping = MutableStateFlow(false)
    /** The service runs for as long as this is true. */
    val keeping: StateFlow<Boolean> = _keeping.asStateFlow()
    private var watch: Job? = null

    /** omanote is on screen. */
    fun back() {
        watch?.cancel()
        start()
        watch = scope.launch {
            moving.collectLatest { now ->
                if (!now) { _keeping.value = false; return@collectLatest }
                // One that's over in a moment doesn't flash by.
                if (!_keeping.value) { delay(SHOW_MS); _keeping.value = true; if (!startService()) _keeping.value = false }
            }
        }
    }

    /** omanote is no longer on screen. */
    fun leave() {
        watch?.cancel()
        if (!moving.value) return end()
        if (!_keeping.value) {
            _keeping.value = true
            if (!startService()) return end()
        }
        watch = scope.launch {
            moving.collectLatest { now ->
                if (now) return@collectLatest
                // The Wi-Fi may be back in a moment.
                if (left()) delay(DROP_MS)
                end()
            }
        }
    }

    private fun end() {
        _keeping.value = false
        stop()
        watch?.cancel()
    }

    private companion object {
        const val DROP_MS = 15_000L
        const val SHOW_MS = 1_500L
    }
}

/** [AwaySync] for the app's own sync and files. */
fun awaySync(context: Context, graph: AppGraph): AwaySync {
    val db = graph.container.db
    suspend fun self() = graph.container.repos.sync.deviceId()
    suspend fun open(): List<SentFile> {
        val self = self()
        val connected = graph.sync.connected.value
        return (db.files().openFrom(self).filter { it.row.toDevice in connected } + db.files().openTo(self).filter { it.row.fromDevice in connected }).map { it.row }
    }
    suspend fun anyLeft() = self().let { db.files().openFrom(it).isNotEmpty() || db.files().openTo(it).isNotEmpty() }
    val files = graph.sync.files
    return AwaySync(
        start = graph.sync::start,
        stop = graph.sync::stop,
        moving = files?.moving ?: MutableStateFlow(false),
        left = ::anyLeft,
        notice = { transferNotice(open(), self(), graph.filesModel.moving.value) },
        cancel = { open().forEach { graph.container.files.cancel(it.id) } },
        // Refused, for one, when omanote has been in the background too long.
        startService = { runCatching { ContextCompat.startForegroundService(context, Intent(context, TransferService::class.java)) }.isSuccess },
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
    )
}

/** What [TransferService] needs from the application, which implements this. */
interface TransferHost { val awaySync: AwaySync }

/** Shows files on their way, in omanote or out of it, and keeps the phone awake for them. */
class TransferService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val away get() = (applicationContext as TransferHost).awaySync
    private val power by lazy { getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "omanote:files") }
    @Suppress("DEPRECATION") // The one that replaces it only works with the screen on.
    private val wifi by lazy { (applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager).createWifiLock(WifiManager.WIFI_MODE_FULL_HIGH_PERF, "omanote:files") }
    private var shown: TransferNotice? = null
    private var started = false

    override fun onBind(intent: Intent?) = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == CANCEL) scope.launch { away.cancel() }
        if (!started) { started = true; begin() }
        return START_NOT_STICKY
    }

    @SuppressLint("WakelockTimeout") // Let go in onDestroy, which the last file brings.
    private fun begin() {
        // Always, even if omanote is already back: Android closes an app that starts a service and shows nothing.
        show(TransferNotice("Moving files", null, null))
        power.acquire(); wifi.acquire()
        scope.launch {
            val showing = launch { while (true) { away.notice()?.takeIf { it != shown }?.let(::show); delay(1_000) } }
            away.keeping.first { !it }
            showing.cancel()
            ServiceCompat.stopForeground(this@TransferService, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
        if (power.isHeld) power.release()
        if (wifi.isHeld) wifi.release()
    }

    private fun show(notice: TransferNotice) {
        shown = notice
        runCatching { ServiceCompat.startForeground(this, ID, notification(notice), ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE) }
            .onFailure { stopSelf() }
    }

    private fun notification(notice: TransferNotice): Notification {
        getSystemService(NotificationManager::class.java).createNotificationChannel(NotificationChannel(CHANNEL, "Sending and receiving files", NotificationManager.IMPORTANCE_LOW))
        val open = packageManager.getLaunchIntentForPackage(packageName)?.let { PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE) }
        val cancel = PendingIntent.getService(this, 0, Intent(this, TransferService::class.java).setAction(CANCEL), PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(notice.title)
            .setContentText(notice.text)
            .setProgress(100, notice.percent ?: 0, notice.percent == null)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(open)
            .addAction(0, "Cancel", cancel)
            .build()
    }

    companion object {
        const val CANCEL = "com.iambishistha.omanote.CANCEL_FILES"
        private const val CHANNEL = "files"
        private const val ID = 0x66696c65
    }
}
