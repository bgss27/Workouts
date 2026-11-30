package com.fittrack.app.shortcuts

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.fittrack.app.MainActivity
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * Where a launcher shortcut, the home-screen widget, Assistant or a
 * `fittrack://` link wants the app to open. One handler in [MainActivity]
 * routes all of them.
 */
sealed interface DeepLink {
    /** New workout, optionally from a routine (by id, or by name for links typed by hand / Assistant). */
    data class Start(val routineId: Long? = null, val routineName: String? = null) : DeepLink

    /** The in-progress workout if there is one, otherwise Home. */
    data object Resume : DeepLink

    /** The Log Past Workout form. */
    data object Log : DeepLink

    companion object {
        const val ACTION_START = "com.fittrack.app.action.START_WORKOUT"
        const val ACTION_RESUME = "com.fittrack.app.action.RESUME_WORKOUT"
        const val ACTION_LOG = "com.fittrack.app.action.LOG_WORKOUT"
        const val EXTRA_ROUTINE_ID = "routineId"
        const val EXTRA_ROUTINE_NAME = "routineName"
        const val SCHEME = "fittrack"

        /** Parse an incoming intent; null when it is an ordinary launch. */
        fun from(intent: Intent?): DeepLink? {
            intent ?: return null
            return when (intent.action) {
                ACTION_START -> Start(
                    routineId = intent.getLongExtra(EXTRA_ROUTINE_ID, -1L).takeIf { it > 0 },
                    routineName = intent.getStringExtra(EXTRA_ROUTINE_NAME)?.takeIf { it.isNotBlank() },
                )
                ACTION_RESUME -> Resume
                ACTION_LOG -> Log
                Intent.ACTION_VIEW -> fromUri(intent.data)
                else -> null
            }
        }

        /** `fittrack://start`, `fittrack://start?routine=<id or name>`, `fittrack://resume`, `fittrack://log`. */
        fun fromUri(uri: Uri?): DeepLink? {
            if (uri == null || uri.scheme != SCHEME) return null
            return when (uri.host) {
                "start" -> {
                    val routine = uri.getQueryParameter("routine")?.takeIf { it.isNotBlank() }
                    Start(routineId = routine?.toLongOrNull(), routineName = routine?.takeIf { it.toLongOrNull() == null })
                }
                "resume" -> Resume
                "log" -> Log
                else -> null
            }
        }

        /** Explicit intent for [link], for shortcuts and the widget. */
        fun intent(context: Context, link: DeepLink): Intent =
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                when (link) {
                    is Start -> {
                        action = ACTION_START
                        link.routineId?.let { putExtra(EXTRA_ROUTINE_ID, it) }
                        link.routineName?.let { putExtra(EXTRA_ROUTINE_NAME, it) }
                    }
                    Resume -> action = ACTION_RESUME
                    Log -> action = ACTION_LOG
                }
            }
    }
}

/** The link waiting to be navigated to; cleared by the nav host once handled. */
object DeepLinks {
    private val _pending = MutableStateFlow<DeepLink?>(null)
    val pending: StateFlow<DeepLink?> = _pending

    fun post(link: DeepLink?) {
        if (link != null) _pending.value = link
    }

    fun consume() {
        _pending.value = null
    }
}
