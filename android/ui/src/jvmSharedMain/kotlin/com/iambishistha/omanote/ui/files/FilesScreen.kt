package com.iambishistha.omanote.ui.files

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.platform.forDevice
import com.iambishistha.omanote.ui.canvas.SectionLabel
import com.iambishistha.omanote.ui.canvas.sideDayLabel
import com.iambishistha.omanote.ui.components.OButton
import com.iambishistha.omanote.ui.components.pillEdgeFade
import com.iambishistha.omanote.ui.shell.ToastQueue
import com.iambishistha.omanote.ui.theme.Omanote

/** Every send: what's still on its way first, then by day (spec 2026-12-24-file-sending). "Send files" is its pill. */
@Composable
fun FilesScreen(model: FilesModel, toasts: ToastQueue, todayKey: String, paired: Boolean, onPair: () -> Unit) {
    val c = Omanote.colors
    val state by model.state.collectAsState()
    val list = rememberLazyListState()
    com.iambishistha.omanote.platform.ScrollProbe("files", list)
    val actions = rememberFileCardActions(model, toasts)
    LazyColumn(
        Modifier.fillMaxSize().pillEdgeFade(list).testTag("files-list"),
        state = list,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 132.dp),
    ) {
        if (!state.loading && state.isEmpty) item(key = "empty") {
            Column(Modifier.padding(vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    if (!paired) "Pair your ${forDevice("computer", "phone")} to send files between them. They go straight over your Wi-Fi."
                    else forDevice(
                        "No files yet. What you send lands in the omanote folder on your computer. Tap Send files to start.",
                        "No files yet. What you send lands in your phone's Downloads. Click Send files, or drag some here.",
                    ),
                    color = c.inkFaint, fontSize = 14.sp, lineHeight = 20.sp,
                )
                if (!paired) OButton("Pair your ${forDevice("computer", "phone")}", onPair)
            }
        }
        if (state.active.isNotEmpty()) {
            item(key = "active-label", contentType = "label") { SectionLabel("On the way", Modifier.padding(top = 12.dp)) }
            items(state.active, key = { it.sendId }, contentType = { "send" }) { FileCard(it, actions, boxed = false) }
        }
        for ((day, sends) in state.days) {
            item(key = "day-$day", contentType = "label") { SectionLabel(if (day == todayKey) "Today" else sideDayLabel(day, todayKey), Modifier.padding(top = 20.dp)) }
            items(sends, key = { it.sendId }, contentType = { "send" }) { FileCard(it, actions, boxed = false) }
        }
    }
}
