package com.weback.robot.maintenance

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.res.stringResource
import com.weback.robot.R
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.key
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
    fun dismiss(token: TrainingFilterReset.Review?) {
        if (token == null || review !== token) return
        filter.cancel(token)
        review = null
    }
    DisposableEffect(filter, lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) dismiss(review) }
        lifecycle.addObserver(observer)
        onDispose {
            mounted = false
            dismiss(review)
            lifecycle.removeObserver(observer)
        }
    }

    Text(stringResource(R.string.training_nav_filter_remaining, counter.remaining))
    Text(stringResource(R.string.training_nav_filter_requests, counter.requests))
    when (counter.phase) {
        FilterResetPhase.Pending -> Text(stringResource(R.string.training_nav_filter_wait))
        FilterResetPhase.Uncertain -> Text(stringResource(R.string.training_nav_filter_uncertain))
        FilterResetPhase.Confirmed -> Text(stringResource(R.string.training_nav_filter_confirmed))
        FilterResetPhase.Ready -> Unit
    }
    Button(enabled = available && !counter.closed && transport.simulatorLifetime.isActive, onClick = {
        if (mounted && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) review = filter.review()
    }) { Text(stringResource(R.string.training_nav_filter_reset)) }
    val token = review
    if (token != null && !counter.closed) key(token) {
        AlertDialog(
            onDismissRequest = { dismiss(token) },
            title = { Text(stringResource(R.string.training_nav_filter_question)) },
            confirmButton = {
                TextButton(enabled = available, onClick = {
                    if (mounted && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) filter.confirm(token)
                    dismiss(token)
                }) { Text(stringResource(R.string.training_nav_filter_confirm)) }
            },
            dismissButton = { TextButton(onClick = { dismiss(token) }) { Text(stringResource(R.string.training_nav_filter_cancel)) } }
        )
    }
}
