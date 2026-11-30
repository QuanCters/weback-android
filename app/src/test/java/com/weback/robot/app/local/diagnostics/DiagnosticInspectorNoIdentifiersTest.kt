package com.weback.robot.app.local.diagnostics

import com.weback.robot.app.local.LocalMapRepository
import com.weback.robot.protocol.local.SyntheticReplayTelemetrySource
import org.junit.Assert.assertEquals
import org.junit.Test

class DiagnosticInspectorNoIdentifiersTest {
    @Test fun rejectsCorrelatingIdentifiers() {
        InspectorSources.exclude("UUID", "randomUUID", "SecureRandom", "DevicePolicyManager",
            "Settings.Secure", "ANDROID_ID", "BuildConfig", "Build.", "android.os.Build", "getSerial")
    }

    @Test fun independentRepositoriesStartAtGenerationZero() {
        repeat(2) {
            LocalMapRepository(SyntheticReplayTelemetrySource(fixtureBytesProvider = { byteArrayOf() })).use {
                assertEquals(0L, it.state.value.sessionGeneration)
            }
        }
    }
}
