package com.iambishistha.omanote.ui.shell

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.vector.ImageVector
import com.iambishistha.omanote.ui.icons.Phosphor

/** Where the app is. Each tab is a root; screens a tab opens (a folder) carry their own data. */
sealed interface Route {
    data object Canvas : Route
    data class Todos(val folderId: String? = null) : Route
    /** The Notes tab; `folder` is the open folder sheet, by name (as the web keys note folders). */
    data class Notes(val folder: String? = null) : Route
    /** The Bookmarks tab; `category` is the open category sheet, by its row key. */
    data class Bookmarks(val category: String? = null) : Route
    data object Events : Route

    /** Every page, pinned first (spec 2026-11-25-android-pages-section). */
    data object Pages : Route

    /** A page, drawn over the shell like the web's full-screen sheet; it belongs to the canvas. */
    data class Page(val id: String) : Route


    /** The hashtag mind map (`/explore`), optionally focused on one tag. */
    data class Explore(val hashtag: String? = null) : Route

    /** `/insights`, opened from the week card. */
    data object Insights : Route

    data object Settings : Route

    /** Deleted things, kept 30 days (spec 2026-11-19-android-trash). */
    data object Trash : Route
    data class Guide(val topic: String? = null) : Route

    /** What's new (`/updates`). */
    data object Updates : Route
}


private const val SEP = '\u001F'

/** A route as one string, for saving across an activity restart (rotation, theme, process death). */
fun encodeRoute(route: Route): String {
    fun with(tag: String, arg: String?) = if (arg == null) tag else "$tag$SEP$arg"
    return when (route) {
        Route.Canvas -> "canvas"
        is Route.Todos -> with("todos", route.folderId)
        is Route.Notes -> with("notes", route.folder)
        is Route.Bookmarks -> with("bookmarks", route.category)
        Route.Events -> "events"
        Route.Pages -> "pages"
        is Route.Page -> with("page", route.id)
        is Route.Explore -> with("explore", route.hashtag)
        Route.Insights -> "insights"
        Route.Settings -> "settings"
        Route.Trash -> "trash"
        is Route.Guide -> with("guide", route.topic)
        Route.Updates -> "updates"
    }
}

/** [encodeRoute] back to a route; null for anything it doesn't know. */
fun decodeRoute(text: String): Route? {
    val parts = text.split(SEP, limit = 2)
    val arg = parts.getOrNull(1)
    return when (parts[0]) {
        "canvas" -> Route.Canvas
        "todos" -> Route.Todos(arg)
        "notes" -> Route.Notes(arg)
        "bookmarks" -> Route.Bookmarks(arg)
        "events" -> Route.Events
        "pages" -> Route.Pages
        "page" -> arg?.let { Route.Page(it) }
        "explore" -> Route.Explore(arg)
        "insights" -> Route.Insights
        "settings" -> Route.Settings
        "trash" -> Route.Trash
        "guide" -> Route.Guide(arg)
        "updates" -> Route.Updates
        else -> null
    }
}

/** A folder is open over its gallery: the folder panel covers the screen and owns sideways swipes. */
val Route.hasOpenFolder: Boolean get() = (this is Route.Todos && folderId != null) || (this is Route.Notes && folder != null) || (this is Route.Bookmarks && category != null)

/** The same section with its folder closed. */
fun Route.withoutFolder(): Route = when (this) {
    is Route.Todos -> Route.Todos()
    is Route.Notes -> Route.Notes()
    is Route.Bookmarks -> Route.Bookmarks()
    else -> this
}

/**
 * A small back stack. The canvas is always the root, so system back from any tab returns
 * to it, and back on the canvas leaves the app (the one deliberate difference from the
 * web: Android's back gesture replaces the web's edge swipe).
 */
/** [allow] says which routes may open; the walkthrough's practice shell allows only the canvas. */
class Navigator(private val allow: (Route) -> Boolean = { true }) {
    val stack = mutableStateListOf<Route>(Route.Canvas)

    /** The "+" composer. Screens open it too ("Add todo" in a folder). */
    var composerOpen by mutableStateOf(false)
    val current: Route get() = stack.last()

    /** The screen the app shows; an open [page] sits beside it (or over it, without the sidebar). */
    val screen: Route get() = stack.lastOrNull { it !is Route.Page } ?: Route.Canvas
    val canGoBack: Boolean get() = stack.size > 1 || page != null

    /**
     * The open page's id (spec 2026-12-11-page-beside-design): its own state, not a step in the
     * back stack, so it stays open as you move between sections.
     */
    var page: String? by mutableStateOf(null)
        private set

    /** Opens a page (or swaps the open one). One thing on the right: an open folder closes. */
    fun openPage(id: String) {
        if (!allow(Route.Page(id))) return
        if (screen.hasOpenFolder) closeFolder()
        page = id
    }

    /** Told the page that was closed (its ✕, Esc or back), not one swapped for another or for a folder. */
    var onPageClosed: ((String) -> Unit)? = null

    fun closePage() { page?.let { onPageClosed?.invoke(it) }; page = null }

    private fun closeFolder() {
        val without = current.withoutFolder()
        if (stack.size > 1 && stack[stack.lastIndex - 1] == without) stack.removeAt(stack.lastIndex) else replace(without)
    }

    /** Opens a tab (or a screen within one), replacing whatever was open above the canvas. */
    fun go(route: Route) {
        if (route.hasOpenFolder) page = null
        if (route == current || !allow(route)) return
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
        if (route != Route.Canvas) stack += route
    }

    /** A screen within the current tab (a folder): back returns to where it was opened from. */
    fun push(route: Route) {
        if (route is Route.Page) return openPage(route.id)
        if (route.hasOpenFolder) page = null
        if (route != current && allow(route)) stack += route
    }

    /** The current screen becomes another one in place (a folder renamed while open). */
    fun replace(route: Route) {
        if (!allow(route)) return
        if (route.hasOpenFolder) page = null
        if (stack.size > 1) stack[stack.lastIndex] = route else go(route)
    }

    fun back(): Boolean {
        if (page != null) { closePage(); return true }
        if (!canGoBack) return false
        stack.removeAt(stack.lastIndex)
        return true
    }

    companion object {
        /** The back stack and the composer, as plain values a saved-state bundle can hold. */
        fun save(nav: Navigator): List<String> = listOf(nav.composerOpen.toString()) + nav.stack.map(::encodeRoute) + listOfNotNull(nav.page?.let { encodeRoute(Route.Page(it)) })

        fun restore(saved: List<*>): Navigator? {
            val nav = Navigator()
            val routes = saved.drop(1).mapNotNull { (it as? String)?.let(::decodeRoute) }
            if (routes.firstOrNull() != Route.Canvas) return nav
            nav.stack.clear()
            // The open page is saved last; an older save had it in the stack. Either way it comes back as the page.
            nav.stack.addAll(routes.filter { it !is Route.Page })
            nav.page = routes.lastOrNull { it is Route.Page }?.let { (it as Route.Page).id }
            nav.composerOpen = saved.firstOrNull() == "true"
            return nav
        }

        /** For `rememberSaveable`: the app comes back where it was after rotation, a theme change or process death. */
        val Saver = androidx.compose.runtime.saveable.Saver<Navigator, List<String>>(save = { save(it) }, restore = { restore(it) })
    }
}
