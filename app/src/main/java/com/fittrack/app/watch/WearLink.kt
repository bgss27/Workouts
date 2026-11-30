package com.fittrack.app.watch

import android.content.Context
import com.fittrack.app.watch.protocol.WatchCommand
import com.fittrack.app.watch.protocol.WatchPaths
import com.fittrack.app.watch.protocol.WatchState
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.wearable.MessageEvent
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import com.google.android.gms.wearable.WearableListenerService
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow

/**
 * Phone side of the Wear OS companion. Publishes the active workout's state
 * as one latest-wins data item over the Wearable Data Layer (local Bluetooth /
 * Wi-Fi sync between the paired devices; nothing leaves them).
 *
 * Everything here is best-effort: with no watch, no Wear OS app or no Google
 * Play services the calls do nothing and never throw into the workout screen.
 */
object WearLink {
    @Volatile private var lastPublished: WatchState? = null
    @Volatile private var unavailable = false

    fun publish(context: Context, state: WatchState) {
        if (unavailable || state == lastPublished) return
        val app = context.applicationContext
        try {
            if (GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(app) != ConnectionResult.SUCCESS) {
                unavailable = true
                return
            }
            lastPublished = state
            val request = PutDataRequest.create(WatchPaths.STATE).setData(state.encode()).setUrgent()
            Wearable.getDataClient(app).putDataItem(request).addOnFailureListener {
                // No Wear OS app / API not available on this phone: stop trying for this process.
                unavailable = true
            }
        } catch (_: Throwable) {
            unavailable = true
        }
    }
}

/** Commands arriving from the watch, for whichever workout screen is open. */
object WatchCommands {
    private val _flow = MutableSharedFlow<WatchCommand>(
        extraBufferCapacity = 8,
        onBufferOverflow = BufferOverflow.DROP_OLDEST,
    )
    val flow: SharedFlow<WatchCommand> = _flow

    fun emit(command: WatchCommand) {
        _flow.tryEmit(command)
    }
}

/** Woken by Play services when the watch sends a message on [WatchPaths.COMMAND]. */
class WatchCommandService : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        if (event.path != WatchPaths.COMMAND) return
        WatchCommand.decode(event.data)?.let(WatchCommands::emit)
    }
}
