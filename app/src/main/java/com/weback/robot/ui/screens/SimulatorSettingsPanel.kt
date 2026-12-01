package com.weback.robot.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.weback.robot.BuildConfig
import com.weback.robot.maintenance.TrainingFilterPanel
import com.weback.robot.domain.model.CommandExecutionState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.weback.robot.domain.settings.allowsSettings
import com.weback.robot.domain.settings.SettingChoice
import com.weback.robot.domain.settings.SimulatorSetting
import com.weback.robot.protocol.RobotTransport
import com.weback.robot.protocol.LocateOutcome
import com.weback.robot.protocol.SimulatorRobotTransport

/** Render inside the authorized offline dashboard. Draft choices live only in this composition. */
@Composable
fun SimulatorSettingsPanel(transport: RobotTransport) {
    if (BuildConfig.BUILD_TYPE != "debug" || transport !is SimulatorRobotTransport) return
    val robot by transport.robotState.collectAsStateWithLifecycle()
    val session by transport.commandSession.state.collectAsStateWithLifecycle()
    val feedback by transport.settingFeedback.collectAsStateWithLifecycle()
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lifecycleState by lifecycle.currentStateFlow.collectAsState()
    val unknown = session.command as? CommandExecutionState.UnknownOutcome
    val commandAvailable = lifecycleState.isAtLeast(Lifecycle.State.RESUMED) && !session.reserved &&
        session.command !is CommandExecutionState.InFlight && unknown?.statusReconciled != false
    val available = commandAvailable && robot.allowsSettings()
    TrainingFilterPanel(transport, commandAvailable)
    key(transport, available) {
        var mounted by remember { mutableStateOf(true) }
        DisposableEffect(Unit) { onDispose { mounted = false } }
        Column {
            transport.locate?.let { locate ->
                val result by locate.feedback.collectAsStateWithLifecycle()
                Button(enabled = commandAvailable && transport.simulatorLifetime.isActive, onClick = {
                    if (mounted && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) locate.submit()
                }) { Text("Locate simulator") }
                result?.let { feedback ->
                    Text(when (feedback.outcome) {
                        LocateOutcome.Pending -> "Simulator locate pending"
                        LocateOutcome.Accepted -> "Simulator locate acknowledged"
                        LocateOutcome.Rejected -> "Simulator locate rejected"
                        LocateOutcome.UnknownOutcome -> "Simulator locate outcome unknown"
                        LocateOutcome.Cancelled -> "Simulator locate cancelled"
                    })
                }
            }
            for (setting in SimulatorSetting.entries) {
                val choices = transport.settingsProfile.choices(setting)
                if (choices.isEmpty()) continue
                val eligible = choices.filter { transport.settingsProfile.canApply(setting, it.key, robot) }
                var draft by remember(eligible) { mutableStateOf<SettingChoice?>(null) }
                Text(setting.title)
                val reported = choices.firstOrNull { it.key == feedback.reported[setting] }
                Text("${setting.title} reported: ${reported?.label ?: "Unknown"}")
                if (feedback.request?.setting == setting) Text("${setting.title}: ${feedback.status}")
                for (choice in choices) {
                    Button(
                        onClick = { draft = choice },
                        enabled = available && choice in eligible,
                        modifier = Modifier.testTag("settings_${setting.name}_${choice.key}")
                    ) { Text(choice.label) }
                }
                draft?.let { Text("Selected: ${it.label}") }
                Button(
                    enabled = available && draft != null,
                    onClick = {
                        if (mounted && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                            draft?.let { transport.submitSetting(setting, it.key) }
                            draft = null
                        }
                    },
                    modifier = Modifier.testTag("settings_${setting.name}_apply")
                ) { Text("Apply ${setting.title}") }
            }
        }
    }
}
