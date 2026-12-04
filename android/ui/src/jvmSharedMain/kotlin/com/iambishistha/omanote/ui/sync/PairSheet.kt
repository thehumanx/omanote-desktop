package com.iambishistha.omanote.ui.sync

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.data.sync.PairResult
import com.iambishistha.omanote.data.sync.Pairing
import com.iambishistha.omanote.data.sync.parsePairOffer
import com.iambishistha.omanote.data.sync.toQrText
import com.iambishistha.omanote.system.sync.SyncHost
import com.iambishistha.omanote.ui.components.Sheet
import com.iambishistha.omanote.ui.theme.Omanote
import kotlinx.coroutines.launch

/** What a pairing attempt comes to, in words. */
fun pairMessage(result: PairResult): String = when (result) {
    is PairResult.Paired -> "Paired with ${result.peerName}"
    PairResult.Refused -> "That code didn't work. Show a new one and try again."
    is PairResult.Failed -> result.reason
}

/**
 * Pair a device (spec §7): shows this phone's code and waits for the other device to scan it, or
 * scans the other device's code. A new pairing restarts sync so it begins at once.
 */
@Composable
fun PairSheet(runner: SyncHost, onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var qrText by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var pairing by remember { mutableStateOf<Pairing?>(null) }
    var open by remember { mutableStateOf<Pairing.Open?>(null) }
    // Closing the sheet closes the listener at once (a blocked wait ends with it), so the code
    // stops working and the port is gone.
    androidx.compose.runtime.DisposableEffect(Unit) { onDispose { open?.close() } }
    fun done(result: PairResult) {
        status = pairMessage(result)
        if (result is PairResult.Paired) runner.restart()
    }
    LaunchedEffect(Unit) {
        val p = runCatching { runner.pairing() }.getOrElse { status = "Pairing isn't available on this device."; return@LaunchedEffect }
        pairing = p
        val host = runner.localAddress()
        if (host == null) { status = "Connect to Wi-Fi to pair."; return@LaunchedEffect }
        val shown = p.offer(host, runner.pairPort).also { open = it }
        try {
            qrText = shown.offer.toQrText()
            val result = shown.awaitPaired()
            // A wait ended by closing the sheet says nothing.
            if (open != null) done(result)
        } finally {
            shown.close()
        }
    }
    val scan = rememberPairScanner { text ->
        if (text == null) return@rememberPairScanner
        val offer = parsePairOffer(text)
        if (offer == null) { status = "That isn't an omanote pairing code."; return@rememberPairScanner }
        status = "Pairing with ${offer.name}…"
        scope.launch { pairing?.let { done(it.accept(offer)) } }
    }
    Sheet("Pair a device", onDismiss = { open?.close(); open = null; onClose() }, onSave = null, handle = true) {
        Column(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 24.dp)) {
            Text("Pair a device", color = Omanote.colors.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            PairPanel(qrText, status, onScan = scan)
        }
    }
}
