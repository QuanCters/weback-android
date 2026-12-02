package com.weback.robot.domain.settings

import com.weback.robot.domain.device.DeviceCapabilityRegistry
import com.weback.robot.domain.device.SimulatorCleaningMode
import com.weback.robot.domain.device.SimulatorModeModel
import com.weback.robot.domain.model.RobotMode
import com.weback.robot.domain.model.RobotState

/** Local fixture identifiers. These values have no hardware or wire representation. */
enum class SimulatorSetting(val title: String) {
    SUCTION("Suction power"),
    WATER("Water flow"),
    MODE("Cleaning mode"),
    SOUND("Sound")
}

data class SettingChoice(val key: Int, val label: String) {
    internal companion object {
        val Off = SettingChoice(0, "Off")
        val On = SettingChoice(1, "On")
        val Quiet = SettingChoice(4, "Quiet")
        val Strong = SettingChoice(19, "Strong")
        val Low = SettingChoice(7, "Low")
        val High = SettingChoice(23, "High")
        val Automatic = SettingChoice(SimulatorCleaningMode.AUTOMATIC.key, "Automatic")
        val Spot = SettingChoice(SimulatorCleaningMode.SPOT.key, "Spot")
    }
}

/** Synthetic device capabilities and initial tank observation for one transport lifetime. */
data class SimulatorSettingsProfile(
    val supportsSuction: Boolean = true,
    val supportsWater: Boolean = false,
    val tankPresent: Boolean? = null,
    val supportsModes: Boolean = true,
    val spotLabel: String = SettingChoice.Spot.label,
    val modeModel: SimulatorModeModel = SimulatorModeModel.STANDARD,
    val initialSoundEnabled: Boolean? = null
) {
    private val modes = if (supportsModes) DeviceCapabilityRegistry.simulator.modeChoices(modeModel) else emptyList()

    internal fun canApply(setting: SimulatorSetting, key: Int, state: RobotState): Boolean {
        if (!state.allowsSettings()) return false
        if (setting != SimulatorSetting.MODE) return choices(setting).any { it.key == key }
        return modes.any { it.key == key && (!it.requiresDock || (state.mode == RobotMode.DOCK && state.isDocked)) }
    }

    internal fun choices(setting: SimulatorSetting): List<SettingChoice> = when (setting) {
        SimulatorSetting.SOUND -> if (initialSoundEnabled != null) {
            listOf(SettingChoice.Off, SettingChoice.On)
        } else emptyList()
        SimulatorSetting.SUCTION -> if (supportsSuction) {
            listOf(SettingChoice.Quiet, SettingChoice.Strong)
        } else emptyList()
        SimulatorSetting.WATER -> if (supportsWater && tankPresent == true) {
            listOf(SettingChoice.Low, SettingChoice.High)
        } else emptyList()
        SimulatorSetting.MODE -> modes.map { mode ->
            when (mode) {
                SimulatorCleaningMode.AUTOMATIC -> SettingChoice.Automatic
                SimulatorCleaningMode.SPOT -> SettingChoice.Spot.copy(label = spotLabel)
            }
        }
    }
}

internal fun RobotState.allowsSettings() = hasCurrentStatus && !isFault &&
    (mode == RobotMode.IDLE || mode == RobotMode.DOCK)

internal enum class SettingStatus { Pending, Applied, Rejected, Uncertain }

internal data class SettingRequest(val id: Long, val setting: SimulatorSetting, val key: Int)

internal data class SettingFeedback(
    val request: SettingRequest? = null,
    val status: SettingStatus? = null,
    val reported: Map<SimulatorSetting, Int> = emptyMap()
)
