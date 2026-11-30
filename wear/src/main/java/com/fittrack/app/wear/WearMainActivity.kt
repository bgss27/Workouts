package com.fittrack.app.wear

import android.content.Context
import android.os.Bundle
import android.os.VibrationEffect
import android.os.VibratorManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.MaterialTheme
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import com.fittrack.app.watch.protocol.WatchCommand
import com.fittrack.app.watch.protocol.WatchState
import kotlinx.coroutines.delay

/** The companion's single screen. */
class WearMainActivity : ComponentActivity() {
    private lateinit var session: WatchSession

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        session = WatchSession(this)
        setContent {
            val state by session.state.collectAsState()
            WatchApp(state = state, onCommand = session::send, onRestOver = ::buzz)
        }
    }

    override fun onResume() {
        super.onResume()
        session.start()
    }

    override fun onPause() {
        session.stop()
        super.onPause()
    }

    private fun buzz() {
        runCatching {
            val vibrator = (getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager).defaultVibrator
            vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 250, 120, 250), -1))
        }
    }
}

private val Lime = Color(0xFFC6FF4A)
private val OnLime = Color(0xFF0B1A00)
private val Muted = Color(0xFFA2A6B5)

@Composable
fun WatchApp(state: WatchState, onCommand: (WatchCommand) -> Unit, onRestOver: () -> Unit) {
    // A ticking clock so the rest countdown redraws and can end itself.
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(state.restEndsAt) {
        if (state.restEndsAt <= 0) return@LaunchedEffect
        while (true) {
            now = System.currentTimeMillis()
            if (now >= state.restEndsAt * 1000) {
                onRestOver()
                break
            }
            delay(250)
        }
    }
    val restRemaining = if (state.restEndsAt > 0) ((state.restEndsAt * 1000 - now + 999) / 1000).coerceAtLeast(0) else 0

    MaterialTheme {
        Scaffold(timeText = { TimeText() }) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 14.dp, vertical = 26.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                when {
                    !state.active -> Idle()
                    restRemaining > 0 -> Resting(restRemaining, onCommand)
                    else -> NextSet(state, onCommand)
                }
            }
        }
    }
}

@Composable
private fun Idle() {
    Text("FitTrack", style = MaterialTheme.typography.title2, color = Lime, fontWeight = FontWeight.Bold)
    Spacer(Modifier.height(6.dp))
    Text(
        "Start a workout on your phone",
        style = MaterialTheme.typography.body2,
        color = Muted,
        textAlign = TextAlign.Center,
    )
}

@Composable
private fun NextSet(state: WatchState, onCommand: (WatchCommand) -> Unit) {
    if (state.exerciseCount == 0) {
        Text("Add an exercise on your phone", style = MaterialTheme.typography.body2, color = Muted, textAlign = TextAlign.Center)
        return
    }
    Text(
        state.exerciseName,
        style = MaterialTheme.typography.title3,
        fontWeight = FontWeight.Bold,
        textAlign = TextAlign.Center,
        maxLines = 2,
        overflow = TextOverflow.Ellipsis,
    )
    Text(
        if (state.allSetsTicked) "All ${state.setCount} sets done" else "Set ${state.setNumber} of ${state.setCount}",
        style = MaterialTheme.typography.caption1,
        color = Muted,
    )
    if (!state.allSetsTicked && state.canComplete) {
        Text(state.valuesText(), style = MaterialTheme.typography.title2, fontWeight = FontWeight.Bold)
    }
    Spacer(Modifier.height(6.dp))
    Chip(
        modifier = Modifier.fillMaxWidth(),
        enabled = state.canComplete,
        onClick = { onCommand(WatchCommand.CompleteSet) },
        colors = ChipDefaults.chipColors(backgroundColor = Lime, contentColor = OnLime),
        label = {
            Text(
                when {
                    state.allSetsTicked -> "Next exercise ›"
                    state.canComplete -> "Done"
                    else -> "Enter on phone"
                },
                modifier = Modifier.fillMaxWidth(),
                textAlign = TextAlign.Center,
                fontWeight = FontWeight.Bold,
            )
        },
    )
    Spacer(Modifier.height(4.dp))
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SmallButton("‹", enabled = state.exerciseIndex > 0) { onCommand(WatchCommand.PreviousExercise) }
        Text("${state.doneSets}/${state.totalSets} sets", style = MaterialTheme.typography.caption1, color = Muted)
        SmallButton("›", enabled = state.exerciseIndex < state.exerciseCount - 1) { onCommand(WatchCommand.NextExercise) }
    }
}

@Composable
private fun Resting(seconds: Long, onCommand: (WatchCommand) -> Unit) {
    Text("Rest", style = MaterialTheme.typography.caption1, color = Muted)
    Text(
        "%d:%02d".format(seconds / 60, seconds % 60),
        style = MaterialTheme.typography.display2,
        fontWeight = FontWeight.Bold,
        color = Lime,
    )
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SmallButton("+15") { onCommand(WatchCommand.AdjustRest(15)) }
        Button(
            onClick = { onCommand(WatchCommand.SkipRest) },
            colors = ButtonDefaults.buttonColors(backgroundColor = Lime, contentColor = OnLime),
        ) { Text("Skip", fontWeight = FontWeight.Bold) }
    }
}

@Composable
private fun SmallButton(label: String, enabled: Boolean = true, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = Modifier.height(ButtonDefaults.SmallButtonSize),
        colors = ButtonDefaults.secondaryButtonColors(),
    ) { Text(label, fontWeight = FontWeight.Bold) }
}
