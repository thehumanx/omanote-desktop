package com.iambishistha.omanote.ui.pages

import androidx.compose.foundation.layout.Arrangement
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
import com.iambishistha.omanote.domain.Page
import com.iambishistha.omanote.ui.canvas.SectionLabel
import com.iambishistha.omanote.ui.components.pillEdgeFade
import com.iambishistha.omanote.ui.shell.ToastQueue
import com.iambishistha.omanote.ui.theme.Omanote

/**
 * The Pages section (spec 2026-11-25-android-pages-section): every page as the canvas's card,
 * pinned ones first under PINNED, the rest under ALL PAGES, each most recently edited first.
 * The labels only show when something is pinned. "New page" is the section's add pill.
 */
@Composable
fun PagesScreen(model: PagesModel, toasts: ToastQueue, onOpenPage: (String) -> Unit) {
    val c = Omanote.colors
    val state by model.state.collectAsState()
    val list = rememberLazyListState()
    com.iambishistha.omanote.platform.ScrollProbe("pages", list)
    val onDelete = { p: Page -> model.delete(p) { title, undo -> toasts.showDeleted("page", title, undo) } }
    @Composable fun card(p: Page) = PageCard(
        p,
        onOpen = { onOpenPage(p.id) },
        onToggleHidden = { model.toggleHidden(p) },
        onTogglePin = { model.togglePin(p) },
        onDelete = { onDelete(p) },
        tag = "pages-card",
    )
    LazyColumn(
        Modifier.fillMaxSize().pillEdgeFade(list).testTag("pages-list"),
        state = list,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 132.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (!state.loading && state.isEmpty) {
            item(key = "empty") {
                Text(
                    com.iambishistha.omanote.platform.forDevice("No pages yet. A page is for something longer: a plan, a list, a trip. Tap New page to start one.", "No pages yet. A page is for something longer: a plan, a list, a trip. Click New page to start one."),
                    Modifier.padding(vertical = 12.dp),
                    color = c.inkFaint,
                    fontSize = 14.sp,
                )
            }
        }
        val labelled = state.pinned.isNotEmpty()
        if (labelled) item(key = "pinned-label") { SectionLabel("PINNED") }
        items(state.pinned, key = { "p-" + it.id }) { card(it) }
        if (labelled && state.others.isNotEmpty()) item(key = "all-label") { SectionLabel("ALL PAGES", Modifier.padding(top = 12.dp)) }
        items(state.others, key = { "o-" + it.id }) { card(it) }
    }
}
