package com.iambishistha.omanote.ui.tour

import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Whether "Start walkthrough" was hidden from the profile menu's main list (into Learn more), on this phone. */
class TourPrefs(private val prefs: SharedPreferences) {
    private val _hidden = MutableStateFlow(prefs.getBoolean(KEY, false))
    val hidden: StateFlow<Boolean> = _hidden

    fun hide() {
        prefs.edit().putBoolean(KEY, true).apply()
        _hidden.value = true
    }

    private companion object { const val KEY = "tour.rowHidden" }
}
