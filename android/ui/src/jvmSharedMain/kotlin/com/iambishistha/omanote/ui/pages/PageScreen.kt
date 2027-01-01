package com.iambishistha.omanote.ui.pages

import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.key.key
import com.iambishistha.omanote.platform.typing
import androidx.compose.foundation.layout.height
import com.iambishistha.omanote.ui.components.scrollEdgeFade
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.iambishistha.omanote.domain.Page
import com.iambishistha.omanote.domain.PageDocStats
import com.iambishistha.omanote.editor.ui.BlockEditor
import com.iambishistha.omanote.editor.ui.PageBlockHost
import com.iambishistha.omanote.ui.components.ButtonVariant
import com.iambishistha.omanote.ui.components.LocalClock
import com.iambishistha.omanote.ui.components.OButton
import com.iambishistha.omanote.ui.components.folderColorStyle
import com.iambishistha.omanote.ui.icons.Phosphor
import com.iambishistha.omanote.ui.shell.ToastQueue
import com.iambishistha.omanote.ui.theme.Omanote
import com.iambishistha.omanote.ui.theme.titlePlaceholder
import com.iambishistha.omanote.ui.theme.Radius
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val META_DATE = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.US)

/** PageMetadataRow: dates, words, and the artifact counts that aren't zero. */
fun pageMetadataLine(page: Page, stats: PageDocStats, zone: ZoneId): String {
    fun date(at: Long) = META_DATE.format(Instant.ofEpochMilli(at).atZone(zone))
    return listOfNotNull(
        "Created ${date(page.createdAt)}",
        "Updated ${date(page.updatedAt)}",
        "${stats.words} ${if (stats.words == 1) "word" else "words"}",
        stats.todos.takeIf { it > 0 }?.let { "$it ${if (it == 1) "todo" else "todos"}" },
        stats.links.takeIf { it > 0 }?.let { "$it ${if (it == 1) "link" else "links"}" },
        stats.images.takeIf { it > 0 }?.let { "$it ${if (it == 1) "image" else "images"}" },
    ).joinToString(" · ")
}

/**
 * One page (PageScreen.tsx at 375px): an inset sheet over the backdrop with the icon on the
 * left and Pin and Delete on the right (back closes it), then the title, the metadata line, a rule and
 * the document. Closing, Back and the app going to the background all save first.
 */
@Composable
fun PageScreen(
    model: PageModel,
    toasts: ToastQueue,
    onClose: () -> Unit,
    host: PageBlockHost? = null,
    /** Beside the app (desktop, spec 2026-12-11-page-beside-design): a card on the window's frame (spec 2026-12-11-zen-shell-design), which paints its fill; no fill or margin of its own. */
    beside: Boolean = false,
) {
    com.iambishistha.omanote.platform.RecomposeProbe("PageScreen")
    val c = Omanote.colors
    val scope = rememberCoroutineScope()
    val loaded by model.loaded.collectAsState()
    val page by model.page.collectAsState()
    val editor by model.editor.collectAsState()
    val title by model.title.collectAsState()
    val icon by model.icon.collectAsState()
    val color by model.color.collectAsState()
    var picker by remember { mutableStateOf(false) }
    val blockHost = host ?: rememberPageBlockHost(model, toasts)
    val close = { scope.launch { model.flush(); onClose() }; Unit }

    BackHandler(onBack = close)
    // Leaving the app (Android's onStop) saves what's waiting.
    com.iambishistha.omanote.platform.OnAppBackground { model.flushDetached() }

    // The keyboard bar (spec 2026-11-19-android-page-keyboard-bar): which line has the cursor, and
    // this page's undo history while it's open.
    var focus by remember { mutableStateOf<com.iambishistha.omanote.editor.ui.EditorFocus?>(null) }
    val history = remember(model) { com.iambishistha.omanote.editor.model.EditHistory() }
    var historyTick by remember { androidx.compose.runtime.mutableIntStateOf(0) }
    val edit: (com.iambishistha.omanote.editor.model.EditorState) -> Unit = { next ->
        history.record(model.editor.value, next, System.currentTimeMillis())
        historyTick++
        model.onEdit(next)
    }
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val focusManager = androidx.compose.ui.platform.LocalFocusManager.current
    val barFocus = focus?.takeIf { f -> loaded && page != null && editor.blocks.any { it.id == f.blockId } }

    val card = if (beside) Color.Transparent else c.surfaceRaised
    Box(if (beside) Modifier.fillMaxSize() else Modifier.fillMaxSize().background(c.canvas).safeDrawingPadding()) {
        Column(Modifier.fillMaxSize().then(if (beside) Modifier.padding(bottom = if (barFocus != null) 49.dp else 0.dp) else Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = if (barFocus != null) 16.dp + 49.dp else 16.dp)).clip(RoundedCornerShape(com.iambishistha.omanote.ui.theme.SurfaceRadius)).background(card)) {
            if (!loaded) return@Column
            val current = page
            if (current == null) {
                Column(Modifier.fillMaxSize().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)) {
                    Text(com.iambishistha.omanote.platform.forDevice("This page isn't on this phone.", "This page isn't on this computer."), color = c.inkMuted, fontSize = 14.sp)
                    OButton("Close", onClose, variant = ButtonVariant.Ghost)
                }
                return@Column
            }
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = HEADER_ACTION_END, top = 16.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                val style = folderColorStyle(c, color)
                // With no colour its box can't be seen: the icon itself lines up with the title, and the box hangs out.
                Box(
                    Modifier.offset(x = if (style == null) (-10).dp else 0.dp).size(40.dp).clip(RoundedCornerShape(12.dp)).background(style?.surface ?: Color.Transparent)
                        .semantics { contentDescription = "Change page icon" }.clickable { picker = true },
                    contentAlignment = Alignment.Center,
                ) {
                    com.iambishistha.omanote.ui.components.IconValue(icon, Phosphor.FileText, 20.dp, style?.ink ?: c.inkMuted)
                }
                Box(Modifier.weight(1f))
                com.iambishistha.omanote.ui.share.LocalShares.current?.let { shares ->
                    val shared = com.iambishistha.omanote.ui.share.isShared(current.id)
                    HeaderAction(Phosphor.LinkSimple, if (shared) "Shared" else "Share", tint = if (shared) c.ink else c.inkMuted, on = shared, filled = false) { shares.open(current.id) }
                }
                val pinned = current.pinned == true
                HeaderAction(Phosphor.PushPin, if (pinned) "Unpin" else "Pin", tint = if (pinned) c.ink else c.inkMuted, on = pinned) { model.togglePin() }
                // Quiet until reached: neutral like its neighbours, red only under the pointer or focus.
                HeaderAction(Phosphor.Trash, "Delete", tint = c.inkMuted, activeTint = c.dangerInk) {
                    model.delete { t, undo -> toasts.showDeleted("page", t, undo) }
                    onClose()
                }
                HeaderAction(Phosphor.X, "Close page", tint = c.inkMuted) { close() }
            }
            val pageScroll = rememberScrollState()
            // A click anywhere on the page writes: on the nearest line, or at the end from the empty space below.
            val tapEditor = remember { arrayOfNulls<(androidx.compose.ui.geometry.Offset) -> Unit>(1) }
            val area = remember { arrayOfNulls<androidx.compose.ui.layout.LayoutCoordinates>(1) }
            val tapToWrite = Modifier.onGloballyPositioned { area[0] = it }.pointerInput(Unit) {
                detectTapGestures { at -> area[0]?.takeIf { it.isAttached }?.let { tapEditor[0]?.invoke(it.localToWindow(at)) } }
            }
            Column(Modifier.weight(1f).then(tapToWrite).testTag("page-area").imePadding().scrollEdgeFade(pageScroll, top = 32.dp).verticalScroll(pageScroll).padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 128.dp)) {
                BasicTextField(
                    value = title,
                    onValueChange = { model.onTitle(it.replace("\n", "")) },
                    singleLine = true,
                    textStyle = TextStyle(color = c.ink, fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold, fontFamily = com.iambishistha.omanote.ui.theme.LocalTitleFont.current),
                    cursorBrush = SolidColor(c.ink),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    keyboardActions = KeyboardActions(onNext = { model.focusBodyStart() }),
                    modifier = Modifier.typing().fillMaxWidth().padding(bottom = 8.dp).semantics { contentDescription = "Page title" },
                    decorationBox = { inner ->
                        Box {
                            if (title.isEmpty()) Text("Untitled page", color = c.titlePlaceholder, fontSize = 30.sp, lineHeight = 36.sp, fontWeight = FontWeight.Bold)
                            inner()
                        }
                    },
                )
                val stats by model.stats.collectAsState()
                Text((if (com.iambishistha.omanote.ui.share.isShared(current.id)) "Shared · " else "") + pageMetadataLine(current, stats, LocalClock.current.zone), color = c.inkFaint, fontSize = 11.sp)
                androidx.compose.foundation.layout.Box(Modifier.padding(top = 16.dp, bottom = 24.dp).fillMaxWidth().height(1.dp).background(c.line))
                BlockEditor(
                    editor, { historyTick++; model.onEdit(it) }, scrollable = false, contentPadding = 0.dp, host = blockHost, onFocus = { focus = it }, tapHandle = { tapEditor[0] = it },
                    history = history,
                )
            }
        }
        // Full width on top of the keyboard while a line has the cursor. Not on a computer: there,
        // selected words get the floating mark buttons, / adds blocks and Ctrl+Z undoes.
        barFocus?.takeUnless { com.iambishistha.omanote.platform.isDesktop }?.let { f ->
            // Read through the counter, so undo and redo light up as the history changes.
            val (canUndo, canRedo) = historyTick.let { history.canUndo to history.canRedo }
            com.iambishistha.omanote.editor.ui.KeyboardBar(
                state = editor,
                focus = f,
                onChange = edit,
                canUndo = canUndo,
                canRedo = canRedo,
                onUndo = { history.undo(model.editor.value)?.let { historyTick++; model.onEdit(it) } },
                onRedo = { history.redo(model.editor.value)?.let { historyTick++; model.onEdit(it) } },
                onPickImage = { blockHost.pickImage(it) },
                onOpenLink = { blockHost.openUrl(com.iambishistha.omanote.domain.normalizeLinkUrl(it) ?: return@KeyboardBar) },
                onHideKeyboard = { keyboard?.hide(); focusManager.clearFocus(); focus = null },
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
    if (picker) {
        com.iambishistha.omanote.ui.components.IconPickerSheet(title.trim().ifEmpty { "Untitled page" }, icon, color, Phosphor.FileText, onSave = { i, col ->
            model.setIcon(i)
            model.setColor(col)
            picker = false
        }, onDismiss = { picker = false })
    }
}

/** A panel header's room after its last [HeaderAction]: the ✕ as drawn (10 dp in a 36 dp button) ends on the text's 20 dp margin. */
internal val HEADER_ACTION_END = 7.dp

@Composable
internal fun HeaderAction(icon: ImageVector, label: String, tint: Color, on: Boolean = false, filled: Boolean = on, activeTint: Color? = null, onClick: () -> Unit) {
    val interaction = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val hovered by interaction.collectIsHoveredAsState()
    val focused by interaction.collectIsFocusedAsState()
    val iconTint = if (activeTint != null && (hovered || focused)) activeTint else tint
    // A pinned page's Pin sits in a filled circle, so it reads as on at a glance.
    Box(
        Modifier.size(36.dp).clip(CircleShape).background(if (on) Omanote.colors.surfaceMuted else Color.Transparent)
            .semantics { contentDescription = label }
            .hoverable(interaction)
            .clickable(interactionSource = interaction, indication = androidx.compose.foundation.LocalIndication.current, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(if (filled) com.iambishistha.omanote.ui.icons.Phosphor.fill(icon) else icon, contentDescription = null, tint = iconTint, modifier = Modifier.size(16.dp))
    }
}

/** The app's PageBlockHost: rows from the page model, files from the image store, the system photo picker. */
@Composable
private fun rememberPageBlockHost(model: PageModel, toasts: ToastQueue): PageBlockHost {
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    val scope = rememberCoroutineScope()
    val todos by model.todosByClientKey.collectAsState()
    val bookmarks by model.bookmarksByClientKey.collectAsState()
    val files by model.imageFiles.collectAsState()
    // Saveable: the activity can be recreated while the photo picker is open.
    var pickAfter by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
    val launchPicker = com.iambishistha.omanote.platform.rememberImagePicker(MAX_PICKED_IMAGE_BYTES) { picked ->
        val after = pickAfter ?: return@rememberImagePicker
        pickAfter = null
        scope.launch {
            if (picked == null) {
                toasts.show("Couldn't add that image", "Try another image.")
                return@launch
            }
            val (bytes, type) = picked
            when (val result = model.importImage(after, bytes, type)) {
                is com.iambishistha.omanote.data.files.ImportResult.Refused -> toasts.show("Couldn't add that image", result.message)
                is com.iambishistha.omanote.data.files.ImportResult.Stored ->
                    if (result.optimized) toasts.show("Image made smaller", "It was over 800 KB, so it was made smaller to save space.")
            }
        }
    }
    return remember(todos, bookmarks, files) {
        object : PageBlockHost {
            override fun todoFor(key: String?) = key?.let { todos[it] }
            override fun toggle(todo: com.iambishistha.omanote.domain.Todo) = model.toggleTodo(todo).let { }
            override fun bookmarkFor(key: String?) = key?.let { bookmarks[it] }
            override fun imageFile(objectKey: String) = files[objectKey]
            override fun openUrl(url: String) = runCatching { uriHandler.openUri(url) }.let { }
            override fun pickImage(afterBlockId: String) {
                pickAfter = afterBlockId
                launchPicker()
            }
        }
    }
}

/** A picked file larger than this isn't read into memory (a page image ends up 800 KB at most). */
private const val MAX_PICKED_IMAGE_BYTES = 64L * 1024 * 1024
