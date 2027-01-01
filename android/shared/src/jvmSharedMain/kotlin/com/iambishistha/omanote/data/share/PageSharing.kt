package com.iambishistha.omanote.data.share

import com.iambishistha.omanote.data.db.OmanoteDb
import com.iambishistha.omanote.data.db.transaction
import com.iambishistha.omanote.data.repo.Repositories
import com.iambishistha.omanote.domain.Bookmark
import com.iambishistha.omanote.domain.Clock
import com.iambishistha.omanote.domain.LinkPreview
import com.iambishistha.omanote.domain.Page
import com.iambishistha.omanote.domain.knownFavicon
import com.iambishistha.omanote.domain.prettyHostname
import com.iambishistha.omanote.domain.xStandInTitle
import com.iambishistha.omanote.domain.Todo
import com.iambishistha.omanote.domain.share.CleanPicture
import com.iambishistha.omanote.domain.share.PageShare
import com.iambishistha.omanote.domain.share.PictureRef
import com.iambishistha.omanote.domain.share.PictureSource
import com.iambishistha.omanote.domain.share.ShareCrypto
import com.iambishistha.omanote.domain.share.publicIcon
import com.iambishistha.omanote.domain.share.shareSnapshot
import com.iambishistha.omanote.domain.share.typedAddresses
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Pictures for a shared copy, cleaned of what a camera or an editor wrote beside them. */
interface SharePictures {
    /** One of a page's own; null when it isn't on this device or can't be read. */
    suspend fun own(objectKey: String): CleanPicture?
    /** A saved link's picture or icon, made small; null when it can't be fetched. */
    suspend fun remote(address: String): CleanPicture?
    /** The title and pictures of an address typed on a page; null when they can't be fetched. */
    suspend fun preview(address: String): LinkPreview?
}

/** A page's link, for the share panel and the "Shared" mark. */
data class ShareStatus(
    val share: PageShare,
    /** Stop was pressed; people can still open it until that reaches the server. */
    val stopping: Boolean,
    /** When this device last knew the link to have the page as it is here. */
    val sentAt: Long?,
    /** Why the last update didn't go through; it's tried again by itself. */
    val trouble: ShareTrouble?,
)

/**
 * Makes, updates and stops the links that open a page in a browser (spec 2026-12-30-share-a-page-design). [run] keeps
 * them up to date while omanote is open: an edit goes out once it's been still for [STILL_MS], or when its page is closed.
 */
class PageSharing(private val db: OmanoteDb, private val repos: Repositories, http: ShareHttp, private val pictures: SharePictures, private val clock: Clock) {
    private val server = ShareServer(http)
    private val turn = Mutex()
    private val nudge = Channel<Unit>(Channel.CONFLATED)
    private val troubles = MutableStateFlow<Map<String, ShareTrouble>>(emptyMap())
    private val making = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val closed = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    /** When to try again after a failure, and how many there have been in a row. */
    @Volatile private var notBefore = 0L
    @Volatile private var failures = 0
    /** Links that went out without some titles or pictures: how often they've been tried since, and when next. */
    private val unfinished = java.util.concurrent.ConcurrentHashMap<String, Pair<Int, Long>>()

    /** The page's link, or null when it isn't shared. */
    fun status(pageId: String): Flow<ShareStatus?> = statuses().map { it[pageId] }.distinctUntilChanged()

    /** Every shared page's link, by page. Two devices may each have made one: the older shows, and Stop stops both. */
    fun statuses(): Flow<Map<String, ShareStatus>> = combine(repos.shares.observeLive(), db.shares().observeLocals(), troubles) { shares, locals, troubles ->
        val here = locals.associateBy { it.id }
        shares.asReversed().associate { s -> s.pageId to ShareStatus(s, s.stopping || here[s.id]?.stopping == true, here[s.id]?.sentAt, troubles[s.id]) }
    }.distinctUntilChanged()

    /** Makes a link and puts the page behind it. Throws a [ShareTrouble], leaving nothing behind that people could open. */
    suspend fun create(pageId: String, linkStyle: String): PageShare = turn.withLock {
        db.shares().live().firstOrNull { it.row.pageId == pageId }?.let { return@withLock it.row }
        val share = PageShare(ShareCrypto.newId(), pageId, ShareCrypto.newLinkKey(), ShareCrypto.newSecret(), linkStyle, chosenAt = clock.now())
        making += share.id
        try {
            // Written down first: if the app is closed now, the next start knows what to take back.
            db.shares().setLocal(ShareLocalEntity(share.id, share.secret, making = true))
            server.make(share)
            val content = content(share) ?: throw ShareTrouble.Gone()
            // Someone is waiting for the link: titles and pictures that take longer follow.
            val sealed = seal(share, content, wait = false, linksMs = 2_000)!!
            server.put(share, sealed)
            if (sealed.print != content.print) unfinished[share.id] = 0 to clock.now() + PREVIEWS_AGAIN_MS[0]
            db.transaction {
                db.shares().setLocal(ShareLocalEntity(share.id, share.secret, sentPrint = sealed.print, sentAt = clock.now(), seenAt = clock.now()))
                repos.shares.upsert(share)
            }
        } catch (e: Throwable) {
            withContext(NonCancellable) { takeBack(share) }
            throw e
        } finally {
            making -= share.id
            nudge.trySend(Unit)
        }
    }

    private suspend fun takeBack(share: PageShare) {
        db.shares().setLocal(ShareLocalEntity(share.id, share.secret, stopping = true))
        nudge.trySend(Unit)
    }

    /** The settings go out at once, without waiting for the page to be still. */
    suspend fun setLinkStyle(id: String, style: String) = choose(id) { it.copy(linkStyle = style, chosenAt = clock.now()) }

    suspend fun setEnds(id: String, at: Long?) = choose(id) { it.copy(endsAt = at, chosenAt = clock.now()) }

    /** Stops the page's link. It's closed once [status] has no share; until then it's [ShareStatus.stopping]. */
    suspend fun stop(pageId: String) {
        db.transaction { for (s in db.shares().live()) if (s.row.pageId == pageId) markStopping(s.row) }
        tryNow()
    }

    /** Someone is looking: a wait after a failure ends here. */
    fun tryNow() { failures = 0; notBefore = 0; nudge.trySend(Unit) }

    private suspend fun markStopping(share: PageShare) {
        db.shares().setLocal((db.shares().local(share.id) ?: ShareLocalEntity(share.id, share.secret)).copy(stopping = true))
        if (!share.stopping) repos.shares.upsert(share.copy(stopping = true))
    }

    /** Takes back a stop that hasn't reached the server. */
    suspend fun keep(pageId: String) = turn.withLock {
        db.transaction {
            for (s in db.shares().live()) if (s.row.pageId == pageId) {
                db.shares().local(s.row.id)?.let { db.shares().setLocal(it.copy(stopping = false)) }
                if (s.row.stopping) repos.shares.upsert(s.row.copy(stopping = false, chosenAt = clock.now()))
            }
        }
        nudge.trySend(Unit)
    }

    /** Its last edit goes out now. */
    fun pageClosed(pageId: String) { closed += pageId; nudge.trySend(Unit) }

    /** omanote is being closed or left: every shared page's last edit goes out now. */
    suspend fun leave() { closed += db.shares().live().map { it.row.pageId }; pass(linksMs = 2_000) }

    private suspend fun choose(id: String, change: (PageShare) -> PageShare) {
        db.transaction { db.shares().get(id)?.row?.takeIf { it.deletedAt == null }?.let { repos.shares.upsert(change(it)) } }
        nudge.trySend(Unit)
    }

    /** Keeps links up to date until cancelled. */
    @OptIn(ExperimentalCoroutinesApi::class)
    suspend fun run() = coroutineScope {
        // Opened again: what couldn't go out before may now.
        notBefore = 0; failures = 0
        launch {
            // Pages are only watched while one is shared.
            repos.shares.observeLive().flatMapLatest { shares ->
                if (shares.isEmpty()) flowOf(Unit)
                else combine(repos.pages.observeLive(), repos.todos.observeLive(), repos.bookmarks.observeLive()) { p, t, b ->
                    val ids = shares.map { it.pageId }.toSet()
                    listOf(shares, p.filter { it.id in ids }, t.filter { it.pageId in ids }, b.filter { it.pageId in ids })
                }.distinctUntilChanged().map { }
            }.collect { nudge.trySend(Unit) }
        }
        while (true) {
            val next = try { pass() } catch (e: CancellationException) { throw e } catch (_: Exception) { RETRY_MS }
            if (next == null) nudge.receive() else withTimeoutOrNull(next.coerceAtLeast(1)) { nudge.receive() }
        }
    }

    /** One round: stops first, then what has changed. The ms until there's something to do again, or null. */
    suspend fun pass(linksMs: Long = 15_000): Long? = turn.withLock {
        val now = clock.now()
        if (now < notBefore) return@withLock notBefore - now
        var next: Long? = null
        fun again(ms: Long) { next = minOf(next ?: ms, ms) }
        var failed = false
        suspend fun attempt(id: String, block: suspend () -> Unit) {
            try {
                block()
                troubles.update { it - id }
            } catch (e: ShareTrouble) {
                if (e is ShareTrouble.Gone) ended(id) else {
                    troubles.update { it + (id to e) }
                    // Too big stays too big until the page changes; the rest may pass.
                    if (e !is ShareTrouble.PictureTooBig && e !is ShareTrouble.PageTooBig) failed = true
                }
            }
        }

        val closing = closed.toSet()
        // A deleted page's link stops. One that just isn't here may still be on its way from another device.
        db.transaction {
            for (s in db.shares().live().map { it.row }) {
                val page = db.pages().get(s.pageId)?.row
                if (if (page != null) page.deletedAt != null else db.sync().tombstone("pages", s.pageId) != null) markStopping(s)
            }
        }
        val stops = db.shares().live().map { it.row }.filter { it.stopping }.associate { it.id to it.secret } +
            db.shares().locals().filter { it.stopping || (it.making && it.id !in making) }.associate { it.id to it.secret }
        for ((id, secret) in stops) attempt(id) { server.stop(id, secret); ended(id) }

        for (share in db.shares().live().map { it.row }) {
            if (share.id in stops) continue
            if (share.endsAt != null && share.endsAt <= now) { ended(share.id); continue }
            share.endsAt?.let { again(it - now) }
            val content = content(share) ?: continue
            val local = db.shares().local(share.id) ?: ShareLocalEntity(share.id, share.secret)
            val lacking = local.sentPrint == content.unfinishedPrint
            val (tries, tryAt) = unfinished[share.id]?.takeIf { lacking } ?: (0 to 0L)
            if (lacking && now < tryAt) { again(tryAt - now); continue }
            val changed = content.print != local.sentPrint
            if (!changed && now - local.seenAt < CHECK_IN_MS) continue
            if (changed && !lacking && share.pageId !in closing && content.asOf != share.chosenAt) {
                val still = (now - content.editedAt).coerceAtLeast(0)
                if (still < STILL_MS) { again(STILL_MS - still); continue }
            }
            attempt(share.id) {
                val there = server.seen(share)
                val mine = local.copy(seenAt = now)
                // Sent by another device already, or newer there than here.
                if (there.print == content.print || there.asOf > content.asOf) return@attempt db.shares().setLocal(mine.copy(sentPrint = content.print, sentAt = if (changed) now else local.sentAt))
                val sealed = seal(share, content, wait = now - content.asOf < PICTURES_MS, linksMs)
                if (sealed == null) { again(STILL_MS); return@attempt }
                server.put(share, sealed)
                val wait = if (sealed.print == content.print) null else PREVIEWS_AGAIN_MS.getOrNull(if (lacking) tries + 1 else 0)
                if (wait != null) { unfinished[share.id] = (if (lacking) tries + 1 else 0) to now + wait; again(wait) } else unfinished -= share.id
                // The last try is over: what it has is what it gets, until the page changes.
                val sentPrint = if (wait != null) sealed.print else content.print
                // Read again: Stop may have been pressed meanwhile.
                db.transaction { db.shares().setLocal((db.shares().local(share.id) ?: mine).copy(seenAt = now, sentPrint = sentPrint, sentAt = clock.now())) }
            }
        }
        closed -= closing
        if (failed) {
            val wait = RETRY_MS shl minOf(failures++, 3)
            notBefore = now + wait
            again(wait)
        } else failures = 0
        next
    }

    /** Nobody can open it any more. */
    private suspend fun ended(id: String) {
        db.transaction {
            db.shares().forgetLocal(id)
            if (db.shares().get(id)?.row?.deletedAt == null) repos.shares.softDelete(id)
        }
        troubles.update { it - id }
    }

    /** A page and what's on it, when the newest of that changed, and a print of it to tell whether anything has. */
    private class Content(val page: Page, val todos: List<Todo>, val bookmarks: List<Bookmark>, val editedAt: Long, val asOf: Long, val print: String, val unfinishedPrint: String)

    private suspend fun content(share: PageShare): Content? {
        val page = db.pages().get(share.pageId)?.row?.takeIf { it.deletedAt == null } ?: return null
        val todos = db.todos().byPage(page.id).map { it.row }.filter { it.deletedAt == null }
        val bookmarks = db.bookmarks().byPage(page.id).map { it.row }.filter { it.deletedAt == null }
        val edited = (todos.map { it.updatedAt } + bookmarks.map { it.updatedAt ?: 0 } + (page.editedAt ?: page.updatedAt)).max()
        val shown = listOf(page.title, page.icon, page.docJson, share.linkStyle, share.endsAt) +
            todos.sortedBy { it.id }.map { listOf(it.clientKey, it.title, it.status) } +
            bookmarks.sortedBy { it.id }.map { listOf(it.clientKey, it.url, it.title, it.siteName, it.description, it.thumbnailUrl, it.faviconUrl) } +
            // So a page shared before 1.3.1 goes out again with its typed links' previews.
            typedAddresses(page, share.linkStyle)
        val crypto = ShareCrypto(share.id, share.key)
        return Content(page, todos, bookmarks, edited, maxOf(edited, share.chosenAt), crypto.print(shown.toString()), crypto.print("$shown, previews missing"))
    }

    /** Null, with [wait], when one of the page's pictures isn't on this device yet. The links' titles and pictures get [linksMs] together. */
    private suspend fun seal(share: PageShare, content: Content, wait: Boolean, linksMs: Long): SealedPage? {
        val crypto = ShareCrypto(share.id, share.key)
        val sealed = linkedMapOf<String, () -> ByteArray>()
        var total = 0L
        var missing = false
        fun add(picture: CleanPicture): PictureRef {
            val name = crypto.pictureName(picture.bytes)
            if (name !in sealed) {
                total += picture.bytes.size
                sealed[name] = { crypto.seal(name, picture.bytes) }
            }
            return PictureRef(name, picture.type, picture.width, picture.height)
        }
        val addresses = typedAddresses(content.page, share.linkStyle)
        val started = System.nanoTime()
        val (found, _) = together(addresses, linksMs, pictures::preview)
        // X answers only so often: its people go by their @handle until it does, as their saved links do.
        val previews = found + (addresses - found.keys).mapNotNull { url -> xStandInTitle(url)?.let { url to LinkPreview(url, it, prettyHostname(url), faviconUrl = knownFavicon(url)) } }
        // Pictures fetched before come at once, however little time is left.
        val (fetched, all) = fetchTogether(content, share.linkStyle, previews, (linksMs - (System.nanoTime() - started) / 1_000_000).coerceAtLeast(500))
        val finished = all && found.size == addresses.size
        val snapshot = shareSnapshot(content.page, content.todos, content.bookmarks, share.linkStyle, content.editedAt, object : PictureSource {
            override suspend fun own(objectKey: String, under: String?): PictureRef? {
                val picture = pictures.own(objectKey)
                if (picture == null) { missing = true; return null }
                if (picture.bytes.size > MAX_SHARED_PICTURE) throw ShareTrouble.PictureTooBig(under, picture.bytes.size.toLong())
                return add(picture)
            }
            override suspend fun remote(address: String): PictureRef? = fetched[address]?.let(::add)
        }, previews)
        if (missing && wait) return null
        val data = snapshot.toString().toByteArray()
        if (total + data.size > MAX_SHARED_PAGE) throw ShareTrouble.PageTooBig()
        return SealedPage(content.page.title?.trim().orEmpty(), publicIcon(content.page.icon), content.asOf, if (finished) content.print else content.unfinishedPrint, share.endsAt, crypto.seal("data", data), sealed)
    }

    /** Asks for saved links' pictures side by side, or a page with many slow links would take minutes. */
    private suspend fun fetchTogether(content: Content, linkStyle: String, previews: Map<String, LinkPreview>, ms: Long): Pair<Map<String, CleanPicture>, Boolean> {
        val wanted = linkedSetOf<String>()
        shareSnapshot(content.page, content.todos, content.bookmarks, linkStyle, 0, object : PictureSource {
            override suspend fun own(objectKey: String, under: String?): PictureRef? = null
            override suspend fun remote(address: String): PictureRef? { wanted += address; return null }
        }, previews)
        return together(wanted, ms, pictures::remote)
    }

    /** What [fetch] finds for each, six at a time, by [ms]; and whether all of them were answered by then. */
    private suspend fun <T : Any> together(addresses: Collection<String>, ms: Long, fetch: suspend (String) -> T?): Pair<Map<String, T>, Boolean> {
        val found = java.util.concurrent.ConcurrentHashMap<String, T>()
        val slots = Semaphore(6)
        val all = withTimeoutOrNull(ms) { coroutineScope { for (address in addresses) launch { slots.withPermit { fetch(address)?.let { found[address] = it } } } } } != null
        return found.toMap() to all
    }

    companion object {
        /** An edit goes out once nothing has changed for this long. */
        const val STILL_MS = 30_000L
        /** A picture may still be on its way from a paired device for this long. */
        const val PICTURES_MS = 10 * 60_000L
        /** The server removes a link that no device has asked about for a year. */
        const val CHECK_IN_MS = 30 * 86_400_000L
        private const val RETRY_MS = 30_000L
        /** Titles and pictures that didn't come are asked for again after these, then left. X opens up again after 15 minutes. */
        private val PREVIEWS_AGAIN_MS = listOf(5_000L, 60_000L, 16 * 60_000L)
    }
}
