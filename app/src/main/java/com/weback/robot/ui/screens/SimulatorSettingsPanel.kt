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
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.weback.robot.BuildConfig
import com.weback.robot.R
import com.weback.robot.maintenance.TrainingFilterPanel
import com.weback.robot.domain.model.CommandExecutionState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.weback.robot.domain.settings.allowsSettings
import com.weback.robot.domain.settings.SettingStatus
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
                }) { Text(stringResource(R.string.settings_locate)) }
                result?.let { feedback ->
                    Text(stringResource(when (feedback.outcome) {
                        LocateOutcome.Pending -> R.string.settings_locate_pending
                        LocateOutcome.Accepted -> R.string.settings_locate_acknowledged
                        LocateOutcome.Rejected -> R.string.settings_locate_rejected
                        LocateOutcome.UnknownOutcome -> R.string.settings_locate_unknown
                        LocateOutcome.Cancelled -> R.string.settings_locate_cancelled
                    }))
                }
            }
            for (setting in SimulatorSetting.entries) {
                val choices = transport.settingsProfile.choices(setting)
                if (choices.isEmpty()) continue
                val eligible = choices.filter { transport.settingsProfile.canApply(setting, it.key, robot) }
                var draft by remember(eligible) { mutableStateOf<SettingChoice?>(null) }
                val title = stringResource(when (setting) {
                    SimulatorSetting.SUCTION -> R.string.settings_suction
                    SimulatorSetting.WATER -> R.string.settings_water
                    SimulatorSetting.MODE -> R.string.settings_mode
                    SimulatorSetting.SOUND -> R.string.settings_sound
                })
                Text(title)
                val reported = choices.firstOrNull { it.key == feedback.reported[setting] }
                val readback = reported?.displayLabel() ?: stringResource(R.string.settings_unknown)
                Text(stringResource(R.string.settings_reported, title, readback))
                if (feedback.request?.setting == setting) {
                    feedback.status?.let { status ->
                        val statusLabel = stringResource(when (status) {
                            SettingStatus.Pending -> R.string.settings_pending
                            SettingStatus.Applied -> R.string.settings_applied
                            SettingStatus.Rejected -> R.string.settings_rejected
                            SettingStatus.Uncertain -> R.string.settings_uncertain
                        })
                        Text(stringResource(R.string.settings_feedback, title, statusLabel))
                    }
                }
                for (choice in choices) {
                    Button(
                        onClick = { draft = choice },
                        enabled = available && choice in eligible,
                        modifier = Modifier.testTag("settings_${setting.name}_${choice.key}")
                    ) { Text(choice.displayLabel()) }
                }
                draft?.let { Text(stringResource(R.string.settings_selected, it.displayLabel())) }
                Button(
                    enabled = available && draft != null,
                    onClick = {
                        if (mounted && lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                            draft?.let { transport.submitSetting(setting, it.key) }
                            draft = null
                        }
                    },
                    modifier = Modifier.testTag("settings_${setting.name}_apply")
                ) { Text(stringResource(R.string.settings_apply, title)) }
            }
        }
    }
}

@Composable
private fun SettingChoice.displayLabel(): String = when (this) {
    SettingChoice.Off -> stringResource(R.string.settings_off)
    SettingChoice.On -> stringResource(R.string.settings_on)
    SettingChoice.Quiet -> stringResource(R.string.settings_quiet)
    SettingChoice.Strong -> stringResource(R.string.settings_strong)
    SettingChoice.Low -> stringResource(R.string.settings_low)
    SettingChoice.High -> stringResource(R.string.settings_high)
    SettingChoice.Automatic -> stringResource(R.string.settings_automatic)
    SettingChoice.Spot -> stringResource(R.string.settings_spot)
    else -> label
}
