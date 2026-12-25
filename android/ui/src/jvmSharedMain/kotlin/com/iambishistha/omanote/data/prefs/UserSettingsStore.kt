package com.iambishistha.omanote.data.prefs

import android.content.SharedPreferences
import com.iambishistha.omanote.domain.BACKGROUND_SCENES
import com.iambishistha.omanote.domain.DEFAULT_SNOOZE_MINUTES
import com.iambishistha.omanote.domain.REMINDER_LEAD_MINUTES
import com.iambishistha.omanote.domain.SCENE_GRAINS
import com.iambishistha.omanote.domain.MAX_NAME_LENGTH
import com.iambishistha.omanote.domain.THEME_MODES
import com.iambishistha.omanote.domain.UserSettings
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The user's settings on this device. A value the app doesn't know (an older or newer build wrote
 * it) reads as the default, as the web's parseUserSettings does.
 */
class UserSettingsStore(private val prefs: SharedPreferences) {
    private val state = MutableStateFlow(read())
    val settings: StateFlow<UserSettings> = state

    fun update(transform: (UserSettings) -> UserSettings) {
        val next = transform(state.value)
        prefs.edit()
            .putString("themeMode", next.themeMode)
            .putString("displayName", next.displayName)
            .putString("fontFamily", next.fontFamily)
            .putString("backgroundScene", next.backgroundScene)
            .remove("sceneDrift")
            .putString("sceneGrain", next.sceneGrain)
            .putString("texture", next.texture)
            .putBoolean("completeTodoOnRowClick", next.completeTodoOnRowClick)
            .putBoolean("openLinksInApp", next.openLinksInApp)
            .putString("linkStyle", next.linkStyle)
            .putBoolean("edgeBlur", next.edgeBlur)
            .putString("sidebarStyle", next.sidebarStyle)
            .putBoolean("showFolderTitles", next.showFolderTitles)
            .let { e -> next.filesFolder?.let { e.putString(FILES_FOLDER, it) } ?: e.remove(FILES_FOLDER) }
            .putInt("reminderLeadMinutes", next.reminderLeadMinutes)
            .putInt("defaultSnoozeMinutes", next.defaultSnoozeMinutes)
            .putBoolean("onboardingCompleted", next.onboardingCompleted)
            .putInt("onboardingStep", next.onboardingStep)
            .apply()
        state.value = next
    }

    private fun read(): UserSettings {
        val d = UserSettings()
        fun str(key: String, allowed: List<String>, default: String) = prefs.getString(key, null)?.takeIf { it in allowed } ?: default
        fun int(key: String, allowed: List<Int>, default: Int) = prefs.getInt(key, default).takeIf { it in allowed } ?: default
        return UserSettings(
            themeMode = str("themeMode", THEME_MODES, d.themeMode),
            displayName = prefs.getString("displayName", null)?.take(MAX_NAME_LENGTH) ?: d.displayName,
            fontFamily = str("fontFamily", com.iambishistha.omanote.domain.FONT_FAMILIES, d.fontFamily),
            // Above the clouds was retired for Blue afternoon, as on the web.
            backgroundScene = str("backgroundScene", BACKGROUND_SCENES + "clouds", d.backgroundScene).let { if (it == "clouds") "afternoon" else it },
            sceneGrain = str("sceneGrain", SCENE_GRAINS, d.sceneGrain),
            texture = str("texture", com.iambishistha.omanote.domain.TEXTURES, d.texture),
            completeTodoOnRowClick = prefs.getBoolean("completeTodoOnRowClick", d.completeTodoOnRowClick),
            openLinksInApp = prefs.getBoolean("openLinksInApp", d.openLinksInApp),
            linkStyle = str("linkStyle", com.iambishistha.omanote.domain.LINK_STYLES, d.linkStyle),
            edgeBlur = prefs.getBoolean("edgeBlur", d.edgeBlur),
            sidebarStyle = str("sidebarStyle", com.iambishistha.omanote.domain.SIDEBAR_STYLES, d.sidebarStyle),
            showFolderTitles = prefs.getBoolean("showFolderTitles", d.showFolderTitles),
            filesFolder = prefs.getString(FILES_FOLDER, null)?.takeIf { it.isNotBlank() },
            reminderLeadMinutes = int("reminderLeadMinutes", REMINDER_LEAD_MINUTES, d.reminderLeadMinutes),
            defaultSnoozeMinutes = int("defaultSnoozeMinutes", DEFAULT_SNOOZE_MINUTES, d.defaultSnoozeMinutes),
            onboardingCompleted = prefs.getBoolean("onboardingCompleted", d.onboardingCompleted),
            onboardingStep = prefs.getInt("onboardingStep", d.onboardingStep).coerceIn(0, 4),
        )
    }

    companion object {
        /** The desktop reads it straight from the store: sync starts before the settings do. */
        const val FILES_FOLDER = "filesFolder"
    }
}
