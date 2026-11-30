package com.fittrack.app.wear

import android.content.Context
import android.net.Uri
import com.fittrack.app.watch.protocol.WatchCommand
import com.fittrack.app.watch.protocol.WatchPaths
import com.fittrack.app.watch.protocol.WatchState
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.DataEvent
import com.google.android.gms.wearable.DataEventBuffer
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * The watch's view of the phone's workout: listens for the state data item
 * and sends commands back as messages. Holds nothing durable.
 */
class WatchSession(context: Context) : DataClient.OnDataChangedListener {
    private val app = context.applicationContext
    private val _state = MutableStateFlow(WatchState.INACTIVE)
    val state: StateFlow<WatchState> = _state

    /** Start listening and pick up whatever the phone last published. */
    fun start() {
        runCatching {
            val client = Wearable.getDataClient(app)
            client.addListener(this)
            val uri = Uri.Builder().scheme("wear").authority("*").path(WatchPaths.STATE).build()
            client.getDataItems(uri).addOnSuccessListener { items ->
                // Latest-wins; with one phone there is one item.
                items.forEach { item -> _state.value = WatchState.decode(item.data) }
                items.release()
            }
        }
    }

    fun stop() {
        runCatching { Wearable.getDataClient(app).removeListener(this) }
    }

    override fun onDataChanged(events: DataEventBuffer) {
        for (event in events) {
            if (event.dataItem.uri.path != WatchPaths.STATE) continue
            _state.value = when (event.type) {
                DataEvent.TYPE_CHANGED -> WatchState.decode(event.dataItem.data)
                else -> WatchState.INACTIVE
            }
        }
    }

    /** Fire-and-forget to every connected node (the phone). */
    fun send(command: WatchCommand) {
        runCatching {
            Wearable.getNodeClient(app).connectedNodes.addOnSuccessListener { nodes ->
                val messages = Wearable.getMessageClient(app)
                nodes.forEach { node -> messages.sendMessage(node.id, WatchPaths.COMMAND, command.encode()) }
            }
        }
    }
}
