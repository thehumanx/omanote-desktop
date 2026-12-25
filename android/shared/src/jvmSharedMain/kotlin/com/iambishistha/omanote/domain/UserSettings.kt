package com.iambishistha.omanote.domain

/** The phone's slice of src/lib/user-settings.ts: same field names, values and defaults. */
data class UserSettings(
    val themeMode: String = "system",
    /** What omanote calls you (a first name, asked during onboarding); blank for no name. */
    val displayName: String = "",
    /** "sans" (Lato), "serif" (Solway) or "both" (Solway headings, Lato body), as on the web. */
    val fontFamily: String = "sans",
    val backgroundScene: String = "none",
    /** How strongly the texture shows ("off", "faint", "subtle"); named for grain, the first texture. */
    val sceneGrain: String = "subtle",
    /** The backdrop's texture: "plain" (none), "grain", "paper" or "halftone" (phone only). */
    val texture: String = "plain",
    val completeTodoOnRowClick: Boolean = false,
    /** Web links open in omanote's own sheet (on), or in the phone's default browser (off). */
    val openLinksInApp: Boolean = true,
    /** How a saved link shows everywhere: "link" (icon and underlined title), "compact" (small thumbnail) or "card". Phone only. */
    val linkStyle: String = "card",
    /** Scrolling content blurs as it fades at the top and bottom edges (on), or only fades (off). Phone only. */
    val edgeBlur: Boolean = true,
    /** The desktop sidebar's sections: "list" (rows) or "tiles" (a grid at the top). Desktop only. */
    val sidebarStyle: String = "list",
    /** The canvas shows each folder's tab (its name) over its items (on), or just a gap between them (off). */
    val showFolderTitles: Boolean = true,
    /** Where received files go on this computer; null for ~/omanote. Desktop only, and never exported: it's this computer's path. */
    val filesFolder: String? = null,
    val reminderLeadMinutes: Int = 0,
    val defaultSnoozeMinutes: Int = 10,
    val onboardingCompleted: Boolean = false,
    val onboardingStep: Int = 0,
)

val THEME_MODES = listOf("system", "light", "dark")
val LINK_STYLES = listOf("link", "compact", "card")
val SIDEBAR_STYLES = listOf("list", "tiles")

/** The longest name kept: a first name, not a paragraph. */
const val MAX_NAME_LENGTH = 40
val FONT_FAMILIES = listOf("sans", "serif", "both")
val TEXTURES = listOf("plain", "grain", "paper", "halftone")
val BACKGROUND_SCENES = listOf("none", "morning", "afternoon", "meadow", "evening", "night", "aurora")
/** Grain strengths. The web also has "medium"; on the phone it read as too much, so a stored "medium" reads as "subtle". */
val SCENE_GRAINS = listOf("off", "faint", "subtle")
val REMINDER_LEAD_MINUTES = listOf(0, 5, 10, 15)
val DEFAULT_SNOOZE_MINUTES = listOf(5, 10, 15, 30)

/** What reminders read: the lead and snooze from the settings. */
fun UserSettings.reminderPrefs() = ReminderPrefs(leadMinutes = reminderLeadMinutes, snoozeMinutes = defaultSnoozeMinutes)
