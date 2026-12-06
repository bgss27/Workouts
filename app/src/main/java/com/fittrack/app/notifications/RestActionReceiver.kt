package com.fittrack.app.notifications

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.fittrack.app.watch.WatchCommands
import com.fittrack.app.watch.protocol.WatchCommand

/**
 * Handles the −15 / +15 / Skip buttons on the rest countdown notification.
 *
 * The notification itself is updated here, because the workout screen does not
 * redraw while the app is in the background. The open workout hears about the
 * change through the same channel the watch uses, so its own timer follows.
 */
class RestActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val endsAt = intent.getLongExtra(EXTRA_ENDS_AT, 0L)
        val exercise = intent.getStringExtra(RestTimerNotifier.EXTRA_EXERCISE)
        when (intent.action) {
            ACTION_SKIP -> skip(context)
            ACTION_ADJUST -> {
                val delta = intent.getIntExtra(EXTRA_DELTA_SECONDS, 0)
                if (delta == 0 || endsAt == 0L) return
                val remaining = endsAt - System.currentTimeMillis()
                // Trimming past zero just ends the rest, as in the app.
                if (remaining <= 0L || (delta < 0 && remaining <= -delta * 1000L)) {
                    skip(context)
                } else {
                    RestTimerNotifier.schedule(context, endsAt + delta * 1000L, exercise)
                    WatchCommands.emit(WatchCommand.AdjustRest(delta))
                }
            }
        }
    }

    private fun skip(context: Context) {
        RestTimerNotifier.cancel(context)
        WatchCommands.emit(WatchCommand.SkipRest)
    }

    companion object {
        const val ACTION_ADJUST = "com.fittrack.app.REST_ADJUST"
        const val ACTION_SKIP = "com.fittrack.app.REST_SKIP"
        const val EXTRA_ENDS_AT = "endsAt"
        const val EXTRA_DELTA_SECONDS = "deltaSeconds"
    }
}
