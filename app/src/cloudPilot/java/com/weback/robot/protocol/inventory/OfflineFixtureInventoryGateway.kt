package com.weback.robot.protocol.inventory

import com.weback.robot.domain.device.DeviceCapabilityClassifier
import com.weback.robot.domain.model.DeviceInventoryItem
import com.weback.robot.domain.pilot.FilterRemainingPercent
import com.weback.robot.domain.model.RobotMode
import com.weback.robot.domain.model.RobotState
import com.weback.robot.domain.model.SessionCredentials

/**
 * Deterministic offline fixture inventory provider returning sample Laser SLAM and excluded
 * devices for local integration verification without live network access.
 */
class OfflineFixtureInventoryGateway(
    private val fixtureItems: List<DeviceInventoryItem> = defaultFixtures()
) : DeviceInventoryGateway {

    override suspend fun fetchThings(session: SessionCredentials): InventoryFetchResult =
        InventoryFetchResult.Success(fixtureItems)

    companion object {
        private const val LASER_ID = "offline_laser_01"
        private const val LASER_SUBTYPE = "xs-x8-eu"

        // Static sample for this selectable offline fixture only.
        internal fun filterRemaining(device: DeviceInventoryItem?): FilterRemainingPercent? =
            if (device?.thingName == LASER_ID && device.subType == LASER_SUBTYPE) {
                FilterRemainingPercent.fromFixture(64, "percent")
            } else null

        fun defaultFixtures(): List<DeviceInventoryItem> = listOf(
            DeviceInventoryItem(
                thingName = LASER_ID,
                subType = LASER_SUBTYPE,
                nickname = "WeBack Simulator Robot",
                isAdmin = true,
                capability = DeviceCapabilityClassifier.classify(LASER_SUBTYPE),
                initialState = RobotState(
                    name = "WeBack Simulator Robot",
                    batteryPercentage = 100,
                    mode = RobotMode.DOCK,
                    isDustbinClean = true,
                    errorCode = 0
                )
            ),
            DeviceInventoryItem(
                thingName = "offline_plug_01",
                subType = "sock-pw-1",
                nickname = "Offline Unsupported Plug",
                isAdmin = true,
                capability = DeviceCapabilityClassifier.classify("sock-pw-1"),
                initialState = null
            )
        )
    }
}
