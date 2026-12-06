package com.fittrack.app.ui.routines

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * A one-shot message handed from the screen that saved a routine (the editor)
 * to the screen the user lands on next, which shows it once.
 */
object RoutineNotice {
    const val SAVED = "Saved to My routines"

    private val _pending = MutableStateFlow<String?>(null)
    val pending: StateFlow<String?> = _pending

    fun post(message: String) {
        _pending.value = message
    }

    fun consume() {
        _pending.value = null
    }
}
