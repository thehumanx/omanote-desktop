package com.iambishistha.omanote.platform

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.icu.lang.UCharacter
import android.icu.lang.UProperty
import android.os.Build
import android.os.PowerManager
import android.view.WindowManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import kotlinx.coroutines.launch

@Composable
actual fun rememberAssets(): AssetSource {
    val assets = LocalContext.current.assets
    return remember(assets) { AssetSource { assets.open(it) } }
}

@Composable
actual fun RemoteImage(model: Any?, contentDescription: String?, modifier: Modifier, contentScale: ContentScale, onError: (() -> Unit)?, onLoaded: (() -> Unit)?) =
    AsyncImage(model = model, contentDescription = contentDescription, modifier = modifier, contentScale = contentScale, onError = onError?.let { f -> { _ -> f() } }, onSuccess = onLoaded?.let { f -> { _ -> f() } })

@Composable
actual fun rememberFilesPicker(multiple: Boolean, onPicked: (List<String>) -> Unit): () -> Unit {
    val access = LocalContext.current.applicationContext.let { remember(it) { com.iambishistha.omanote.system.files.AndroidFileAccess(it) } }
    val latest = androidx.compose.runtime.rememberUpdatedState(onPicked)
    // A file may have to wait for the other device, so omanote asks to keep reading it after it closes.
    val picked = { uris: List<android.net.Uri> -> if (uris.isNotEmpty()) { uris.forEach { access.keepAccess(it) }; latest.value(uris.map { it.toString() }) } }
    val one = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { picked(listOfNotNull(it)) }
    val many = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenMultipleDocuments()) { picked(it) }
    return remember(one, many, multiple) { { (if (multiple) many else one).launch(arrayOf("*/*")) } }
}

@Composable
actual fun Modifier.fileDropTarget(onHover: (Int?) -> Unit, onDrop: (List<String>) -> Unit): Modifier = this

@Composable
actual fun rememberFolderPicker(title: String, onPicked: (java.io.File) -> Unit): () -> Unit = remember { {} }

@Composable
actual fun FileThumbnail(location: String, modifier: Modifier, onError: () -> Unit) =
    AsyncImage(model = if (location.startsWith("/")) java.io.File(location) else android.net.Uri.parse(location), contentDescription = null, modifier = modifier, contentScale = ContentScale.Crop, onError = { onError() })

actual fun edgeToEdgeDialogProperties(): DialogProperties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)

@Composable
actual fun EdgeToEdgeDialogWindow(dimBehind: Float?) {
    // Compose's dialog already lays the window out edge to edge with decorFitsSystemWindows =
    // false (bars and keyboard insets reach imePadding/navigationBarsPadding); this only adds the
    // window's own dim. It covers the whole screen at once, where a dim drawn inside this window
    // slid in from under the status bar while the window grew.
    if (dimBehind == null) return
    val window = (LocalView.current.parent as? DialogWindowProvider)?.window
    SideEffect {
        window?.let {
            it.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            it.setDimAmount(dimBehind)
        }
    }
}

@Composable
actual fun rememberPowerSave(): Boolean {
    val context = LocalContext.current
    val power = remember(context) { context.getSystemService(Context.POWER_SERVICE) as? PowerManager }
    var on by remember { mutableStateOf(power?.isPowerSaveMode == true) }
    DisposableEffect(context, power) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, i: Intent?) { on = power?.isPowerSaveMode == true }
        }
        ContextCompat.registerReceiver(context, receiver, IntentFilter(PowerManager.ACTION_POWER_SAVE_MODE_CHANGED), ContextCompat.RECEIVER_NOT_EXPORTED)
        on = power?.isPowerSaveMode == true
        onDispose { runCatching { context.unregisterReceiver(receiver) } }
    }
    return on
}

actual fun isEmojiCodePoint(codePoint: Int): Boolean = UCharacter.hasBinaryProperty(codePoint, UProperty.EMOJI)

@Composable
actual fun currentWindowKey(): Any = LocalView.current

actual val canBlurBehind: Boolean get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S

@Composable
actual fun rememberImagePicker(maxBytes: Long, onPicked: (Pair<ByteArray, String>?) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val latest = androidx.compose.runtime.rememberUpdatedState(onPicked)
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            // A cloud-backed pick can fail to open, and a huge file can't be read into memory.
            val picked = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                try {
                    val resolver = context.contentResolver
                    val size = resolver.query(uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null)?.use { c -> if (c.moveToFirst() && !c.isNull(0)) c.getLong(0) else null }
                    if (size != null && size > maxBytes) null
                    else (resolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)) to (resolver.getType(uri) ?: "")
                } catch (e: kotlinx.coroutines.CancellationException) {
                    throw e
                } catch (e: Exception) {
                    android.util.Log.w("omanote", "Couldn't read a picked image", e)
                    null
                } catch (e: OutOfMemoryError) {
                    null
                }
            }
            latest.value(picked)
        }
    }
    return { launcher.launch(androidx.activity.result.PickVisualMediaRequest(androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}

@Composable
actual fun OnAppBackground(action: () -> Unit) {
    val latest = androidx.compose.runtime.rememberUpdatedState(action)
    val lifecycle = androidx.lifecycle.compose.LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = androidx.lifecycle.LifecycleEventObserver { _, event -> if (event == androidx.lifecycle.Lifecycle.Event.ON_STOP) latest.value() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
}

@Composable
actual fun rememberCreateFile(mime: String, onCreated: (open: () -> java.io.OutputStream?) -> Unit): (suggestedName: String) -> Unit {
    val resolver = LocalContext.current.contentResolver
    val latest = androidx.compose.runtime.rememberUpdatedState(onCreated)
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.CreateDocument(mime)) { uri ->
        if (uri != null) latest.value { resolver.openOutputStream(uri) }
    }
    return { name -> launcher.launch(name) }
}

@Composable
actual fun rememberOpenFile(onOpened: (open: () -> java.io.InputStream?) -> Unit): (mimeTypes: Array<String>) -> Unit {
    val resolver = LocalContext.current.contentResolver
    val latest = androidx.compose.runtime.rememberUpdatedState(onOpened)
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) latest.value { resolver.openInputStream(uri) }
    }
    return { types -> launcher.launch(types) }
}

actual val receivesShares: Boolean = true

@Composable
actual fun rememberSendText(): ((String) -> Unit)? {
    val context = androidx.compose.ui.platform.LocalContext.current
    return { text ->
        val send = android.content.Intent(android.content.Intent.ACTION_SEND).setType("text/plain").putExtra(android.content.Intent.EXTRA_TEXT, text)
        context.startActivity(android.content.Intent.createChooser(send, null))
    }
}

actual val isDesktop: Boolean = false

/** The phone uses its drawers; this is never shown there. */
@Composable
actual fun AnchoredMenu(label: String, onDismiss: () -> Unit, width: androidx.compose.ui.unit.Dp, content: @Composable () -> Unit) = Unit

/** The phone uses real dialog windows (Android animates them); this is never shown there. */
@Composable
actual fun WindowLayer(onDismissRequest: () -> Unit, content: @Composable () -> Unit) = Unit

actual fun sidewaysButton(event: androidx.compose.ui.input.pointer.PointerEvent): Int = 0

actual fun androidx.compose.ui.Modifier.resizeCursor(): androidx.compose.ui.Modifier = this
