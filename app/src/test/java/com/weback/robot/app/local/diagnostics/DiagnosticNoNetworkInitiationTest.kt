package com.weback.robot.app.local.diagnostics

import org.junit.Test

class DiagnosticNoNetworkInitiationTest {
    @Test fun inspectorCannotInitiateNetworkTraffic() {
        InspectorSources.exclude("Socket", "ServerSocket", "DatagramSocket", "URL(", "openConnection",
            "HttpURLConnection", "okhttp3", "getOutputStream", "InetAddress", "WebSocket", "HttpClient")
    }

    @Test fun inspectorHasNoAutomaticReportingPath() {
        InspectorSources.exclude("Firebase", "Analytics", "Crashlytics", "Sentry", "upload", "POST",
            "telemetry", "report(")
    }
}
