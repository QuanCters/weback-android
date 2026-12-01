package com.weback.robot.maintenance

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.weback.robot.protocol.SimulatorRobotTransport
import java.util.WeakHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val counters = WeakHashMap<SimulatorRobotTransport, TrainingFilterReset>()

@Composable
internal fun TrainingFilterPanel(transport: SimulatorRobotTransport, available: Boolean) {
    val filter = remember(transport) {
        synchronized(counters) {
            counters.getOrPut(transport) {
                val scope = CoroutineScope(transport.simulatorLifetime + Dispatchers.Main.immediate)
                TrainingFilterReset(scope, transport.commandSession, true) { id, report ->
                    scope.launch {
                        delay(250)
                        report(id, 100)
                    }
                }
            }
        }
    }
    val counter by filter.state.collectAsStateWithLifecycle()
    var review by remember(filter) { mutableStateOf<TrainingFilterReset.Review?>(null) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var mounted by remember(filter, lifecycle) { mutableStateOf(true) }
    fun dismiss() {
        review?.let(filter::cancel)
        review = null
    }
    DisposableEffect(filter, lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) dismiss() }
        lifecycle.addObserver(observer)
        onDispose {
            mounted = false
            dismiss()
            lifecycle.removeObserver(observer)
        }
    }

    Text("Training filter remaining: ${counter.remaining}%")
    Text("Fixture reset requests: ${counter.requests}")
    when (counter.phase) {
        FilterResetPhase.Pending -> Text("Waiting for filter readback")
        FilterResetPhase.Uncertain -> Text("Filter reset outcome uncertain")
        FilterResetPhase.Confirmed -> Text("Filter reset confirmed by simulator readback")
        FilterResetPhase.Ready -> Unit
    }
    Button(enabled = available && transport.simulatorLifetime.isActive, onClick = {
        if (mounted && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) review = filter.review()
    }) { Text("Reset training filter") }
    review?.let { token ->
        AlertDialog(onDismissRequest = ::dismiss, title = { Text("Reset the training filter counter?") },
            confirmButton = {
                TextButton(enabled = available, onClick = {
                    if (mounted && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) filter.confirm(token)
                    dismiss()
                }) { Text("Confirm reset") }
            }, dismissButton = { TextButton(onClick = ::dismiss) { Text("Cancel") } })
    }
}
