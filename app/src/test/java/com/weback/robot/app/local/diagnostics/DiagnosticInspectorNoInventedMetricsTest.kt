package com.weback.robot.app.local.diagnostics

import org.junit.Assert.assertFalse
import org.junit.Test

class DiagnosticInspectorNoInventedMetricsTest {
    @Test fun cannotInventReceivedBytesOrAbsoluteTime() {
        InspectorSources.exclude("bytesReceived", "totalBytesRead", "rxBytes", "offloadedBytes", "TrafficStats",
            "System.currentTimeMillis", "System.nanoTime", "Instant", "LocalDateTime", "ZonedDateTime",
            "Date(", "Clock.system", "TimeZone")
        assertFalse(DiagnosticSummary::class.java.declaredFields.any { "bytes" in it.name.lowercase() })
    }
}
