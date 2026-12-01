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

data class SettingChoice(val key: Int, val label: String)

/** Synthetic device capabilities and initial tank observation for one transport lifetime. */
data class SimulatorSettingsProfile(
    val supportsSuction: Boolean = true,
    val supportsWater: Boolean = false,
    val tankPresent: Boolean? = null,
    val supportsModes: Boolean = true,
    val spotLabel: String = "Spot",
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
            listOf(SettingChoice(0, "Off"), SettingChoice(1, "On"))
        } else emptyList()
        SimulatorSetting.SUCTION -> if (supportsSuction) {
            listOf(SettingChoice(4, "Quiet"), SettingChoice(19, "Strong"))
        } else emptyList()
        SimulatorSetting.WATER -> if (supportsWater && tankPresent == true) {
            listOf(SettingChoice(7, "Low"), SettingChoice(23, "High"))
        } else emptyList()
        SimulatorSetting.MODE -> modes.map { mode ->
            SettingChoice(mode.key, when (mode) {
                SimulatorCleaningMode.AUTOMATIC -> "Automatic"
                SimulatorCleaningMode.SPOT -> spotLabel
            })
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
