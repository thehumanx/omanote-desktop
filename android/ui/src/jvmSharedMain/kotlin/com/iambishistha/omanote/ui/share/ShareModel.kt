package com.iambishistha.omanote.ui.share

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.staticCompositionLocalOf
import com.iambishistha.omanote.data.share.PageSharing
import com.iambishistha.omanote.data.share.ShareStatus
import com.iambishistha.omanote.data.share.ShareTrouble
import com.iambishistha.omanote.domain.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Pages' links, for the panel, the pages and their cards. It lives as long as the app, so closing the panel doesn't stop a link being made. */
class ShareModel(
    private val sharing: PageSharing,
    private val scope: CoroutineScope,
    private val clock: Clock,
    /** How saved links look in the app now: what a new share starts with. */
    private val linkStyle: () -> String,
    /** Saves what's typed in the page and not stored yet. */
    private val save: suspend (pageId: String) -> Unit = {},
) {
    /** By page. */
    val shares: StateFlow<Map<String, ShareStatus>> = sharing.statuses().stateIn(scope, SharingStarted.Eagerly, emptyMap())

    /** The page whose panel is open. */
    val open = MutableStateFlow<String?>(null)

    /** Pages whose link is being made. */
    val making = MutableStateFlow<Set<String>>(emptySet())

    /** Why a page's link couldn't be made. */
    val problems = MutableStateFlow<Map<String, ShareTrouble>>(emptyMap())

    /** A page whose link has just been made: its panel copies the link once. */
    val made = MutableStateFlow<String?>(null)

    fun open(pageId: String) { problems.update { it - pageId }; open.value = pageId; sharing.tryNow() }
    fun close() { open.value = null; made.value = null }

    fun create(pageId: String) {
        if (pageId in making.value) return
        making.update { it + pageId }
        problems.update { it - pageId }
        scope.launch {
            try {
                save(pageId)
                sharing.create(pageId, linkStyle())
                if (open.value == pageId) made.value = pageId
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problems.update { it + (pageId to (e as? ShareTrouble ?: ShareTrouble.Refused(0))) }
            } finally {
                making.update { it - pageId }
            }
        }
    }

    fun setLinkStyle(status: ShareStatus, style: String) { scope.launch { sharing.setLinkStyle(status.share.id, style) } }
    /** [days] from now, or never. */
    fun setEnds(status: ShareStatus, days: Int?) { scope.launch { sharing.setEnds(status.share.id, days?.let { clock.now() + it * 86_400_000L }) } }
    fun stop(pageId: String) { scope.launch { sharing.stop(pageId) } }
    fun keep(pageId: String) { scope.launch { sharing.keep(pageId) } }
}

/** Null where pages can't be shared (the walkthrough's practice canvas). */
val LocalShares = staticCompositionLocalOf<ShareModel?> { null }

/** Whether people with the link can open this page. */
@Composable
fun isShared(pageId: String): Boolean = LocalShares.current?.shares?.collectAsState()?.value?.containsKey(pageId) == true
