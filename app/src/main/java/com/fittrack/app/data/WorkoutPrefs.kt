package com.fittrack.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Workout-time preferences: the default rest length and whether rest alerts
 * fire while the app is in the background. Lives in the same prefs file as
 * the profile so Settings and the active workout read one source.
 */
object WorkoutPrefs {
    private const val PREFS = "fittrack_profile"
    const val KEY_REST_DEFAULT = "rest_default_seconds"
    const val KEY_REST_ALERTS = "rest_alerts_enabled"
    const val KEY_PROGRESSION = "progression_targets_enabled"
    const val KEY_KEEP_AWAKE = "keep_screen_awake"
    const val KEY_WHATS_NEW_SEEN = "whats_new_seen_release"
    const val DEFAULT_REST_SECONDS = 90

    /** Choices offered everywhere a rest length is picked. */
    val REST_CHOICES = listOf(30, 45, 60, 90, 120, 150, 180, 240, 300)

    private val _defaultRestSeconds = MutableStateFlow(DEFAULT_REST_SECONDS)
    val defaultRestSeconds: StateFlow<Int> = _defaultRestSeconds

    private val _restAlertsEnabled = MutableStateFlow(true)
    val restAlertsEnabled: StateFlow<Boolean> = _restAlertsEnabled

    private val _progressionTargets = MutableStateFlow(true)
    /** Show the "Target 62.5 kg × 8" chip in the active workout. */
    val progressionTargets: StateFlow<Boolean> = _progressionTargets

    private val _keepScreenAwake = MutableStateFlow(true)
    /** Hold the screen on while a workout is open, so sets don't start with an unlock. */
    val keepScreenAwake: StateFlow<Boolean> = _keepScreenAwake

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(context: Context) {
        val p = prefs(context)
        _defaultRestSeconds.value = p.getInt(KEY_REST_DEFAULT, DEFAULT_REST_SECONDS)
        _restAlertsEnabled.value = p.getBoolean(KEY_REST_ALERTS, true)
        _progressionTargets.value = p.getBoolean(KEY_PROGRESSION, true)
        _keepScreenAwake.value = p.getBoolean(KEY_KEEP_AWAKE, true)
    }

    fun defaultRest(context: Context): Int {
        load(context)
        return _defaultRestSeconds.value
    }

    fun restAlerts(context: Context): Boolean {
        load(context)
        return _restAlertsEnabled.value
    }

    fun setDefaultRest(context: Context, seconds: Int) {
        prefs(context).edit().putInt(KEY_REST_DEFAULT, seconds).apply()
        _defaultRestSeconds.value = seconds
    }

    fun setProgressionTargets(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_PROGRESSION, enabled).apply()
        _progressionTargets.value = enabled
    }

    fun setKeepScreenAwake(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_KEEP_AWAKE, enabled).apply()
        _keepScreenAwake.value = enabled
    }

    fun setRestAlerts(context: Context, enabled: Boolean) {
        prefs(context).edit().putBoolean(KEY_REST_ALERTS, enabled).apply()
        _restAlertsEnabled.value = enabled
    }

    /** The "What's new" release the user has already been shown (0 = none). */
    fun whatsNewSeenRelease(context: Context): Int = prefs(context).getInt(KEY_WHATS_NEW_SEEN, 0)

    fun setWhatsNewSeenRelease(context: Context, release: Int) {
        prefs(context).edit().putInt(KEY_WHATS_NEW_SEEN, release).apply()
    }

    /** "45s" under a minute, otherwise "1:30". */
    fun formatRest(seconds: Int): String =
        if (seconds < 60) "${seconds}s" else "%d:%02d".format(seconds / 60, seconds % 60)
}
