package com.weback.robot.core

import android.content.Context
import com.weback.robot.domain.settings.SimulatorSettingsProfile
import com.weback.robot.protocol.SimulatorRobotTransport

internal object VariantAppContainerFactory {
    fun create(context: Context): AppContainer = DefaultPilotContainer(
        context = context,
        robotTransportProvider = {
            SimulatorRobotTransport(settingsProfile = SimulatorSettingsProfile(supportsWater = true, tankPresent = true))
        }
    )
}
