package com.fittrack.app.data

import android.content.Context

/**
 * One place to poke everything that mirrors app data outside the app's own
 * screens (home-screen widget, launcher shortcuts). Call after a workout is
 * finished or discarded, after an import, when the plan changes and on start.
 * Each hook is best-effort and never throws into the caller.
 */
object AppRefresh {
    private val hooks = ArrayList<suspend (Context) -> Unit>()

    fun register(hook: suspend (Context) -> Unit) {
        synchronized(hooks) { hooks.add(hook) }
    }

    suspend fun afterDataChange(context: Context) {
        val snapshot = synchronized(hooks) { hooks.toList() }
        val app = context.applicationContext
        for (hook in snapshot) runCatching { hook(app) }
    }
}
