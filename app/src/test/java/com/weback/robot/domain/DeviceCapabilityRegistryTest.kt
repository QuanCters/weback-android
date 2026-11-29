package com.weback.robot.domain

import com.weback.robot.domain.device.CapabilitySource
import com.weback.robot.domain.device.CapabilitySupport
import com.weback.robot.domain.device.DeviceCapabilityRegistry
import com.weback.robot.domain.device.ProductOperation
import com.weback.robot.domain.device.DeviceCapabilityClassifier
import com.weback.robot.domain.model.DeviceInventoryItem
import org.junit.Assert.*
import org.junit.Test

class DeviceCapabilityRegistryTest {
    @Test fun simulatorControlsDoNotGrantPhysicalControl() {
        val simulator = DeviceCapabilityRegistry.simulator
        assertEquals(CapabilitySupport.SUPPORTED, simulator.describe(ProductOperation.CLEANING_CONTROL).support)
        assertEquals(CapabilitySource.SIMULATOR, simulator.source)
        for (profile in listOf(DeviceCapabilityRegistry.local("rapido-r8s"),
                               DeviceCapabilityRegistry.pilot("rapido-r8s"))) {
            assertFalse(profile.allows(ProductOperation.CLEANING_CONTROL))
        }
    }

    @Test fun modelEvidenceIsScopedToTheSelectedSource() {
        val lan = DeviceCapabilityRegistry.local("rapido-r8s")
        assertTrue(lan.allows(ProductOperation.READ_LOCAL_MAP))
        assertFalse(lan.allows(ProductOperation.OBSERVE_PILOT_TELEMETRY))
        val cloud = DeviceCapabilityRegistry.pilot("rapido-r8s")
        assertTrue(cloud.allows(ProductOperation.OBSERVE_PILOT_TELEMETRY))
        assertFalse(cloud.allows(ProductOperation.READ_LOCAL_MAP))
        assertFalse(DeviceCapabilityRegistry.local("xs-x8").allows(ProductOperation.READ_LOCAL_MAP))
    }

    @Test fun missingUnknownAndExcludedModelsAreNeverEnabled() {
        for (model in listOf(null, "", "unreviewed-model")) {
            for (profile in listOf(DeviceCapabilityRegistry.local(model), DeviceCapabilityRegistry.pilot(model))) {
                assertFalse(ProductOperation.entries.any(profile::allows))
            }
        }
        val excluded = DeviceCapabilityRegistry.pilot("plug01-br")
        assertEquals(CapabilitySupport.UNSUPPORTED, excluded.describe(ProductOperation.OBSERVE_PILOT_TELEMETRY).support)
        assertEquals(CapabilitySupport.UNKNOWN, DeviceCapabilityRegistry.pilot(null)
            .describe(ProductOperation.OBSERVE_PILOT_TELEMETRY).support)
    }

    @Test fun aCopiedInventoryRowCannotInheritObservationFromADifferentModel() {
        val old = DeviceInventoryItem("fixture", "xs-x8", "Robot", false,
            capability = DeviceCapabilityClassifier.classify("xs-x8"))
        assertTrue(old.canObservePilotTelemetry)
        assertFalse(old.copy(subType = "unreviewed-model").canObservePilotTelemetry)
        assertFalse(old.copy(subType = "").canObservePilotTelemetry)
        assertFalse(old.copy(capability = DeviceCapabilityClassifier.classify("plug01-br")).canObservePilotTelemetry)
    }

    @Test fun descriptorsContainOnlySanitizedModelScopeAndEvidence() {
        val profile = DeviceCapabilityRegistry.pilot("xs-x8-PRIVATE-ID")
        val d = profile.describe(ProductOperation.OBSERVE_PILOT_TELEMETRY)
        assertEquals("LASER_SLAM", d.modelScope)
        assertEquals("Unverified", d.firmwareScope)
        assertEquals("FCT-004", d.evidence)
        assertFalse(d.toString().contains("PRIVATE-ID", ignoreCase = true))
    }
}
