package com.weback.robot.security

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.app.local.LocalCodecErrorCode
import com.weback.robot.app.local.LocalDiagnosticCategory
import com.weback.robot.app.local.LocalDiagnosticEvent
import com.weback.robot.app.local.LocalDiagnosticLogger
import com.weback.robot.app.local.LocalMapConnectionState
import com.weback.robot.app.local.LocalMapRepository
import com.weback.robot.app.local.LocalMapTerminalReason
import com.weback.robot.core.MonotonicClock
import com.weback.robot.domain.map.HoslamFrameKind
import com.weback.robot.protocol.local.LocalStreamFailureCode
import com.weback.robot.protocol.local.ReceiveOnlyTcpSource
import com.weback.robot.protocol.local.codec.HoslamTestFixtures
import com.weback.robot.ui.map.MapViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.IOException
import java.net.ConnectException
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.ServerSocket
import java.net.Socket
import java.net.SocketException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class LocalPrivacyRedactionTest {

    private companion object {
        val ALLOWED_EVENT_FIELD_TYPES: Set<Class<*>> = setOf(
            LocalDiagnosticCategory::class.java,
            LocalMapConnectionState::class.java,
            LocalCodecErrorCode::class.java,
            LocalStreamFailureCode::class.java,
            LocalMapTerminalReason::class.java,
            HoslamFrameKind::class.java,
            Int::class.javaPrimitiveType!!,
            java.lang.Integer::class.java,
            Long::class.javaPrimitiveType!!,
            java.lang.Long::class.java
        )
    }

    @Test
    fun diagnosticEventStructurallyRejectsStringsThrowablesAndByteArraysByReflection() {
        val fields = LocalDiagnosticEvent::class.java.declaredFields.filterNot { it.isSynthetic }
        assertTrue("LocalDiagnosticEvent must define allowlisted diagnostic fields", fields.isNotEmpty())
        fields.forEach { field ->
            assertTrue(
                "Prohibited field type ${field.type.name} for '${field.name}' on LocalDiagnosticEvent",
                field.type in ALLOWED_EVENT_FIELD_TYPES
            )
            assertFalse(
                "String/Throwable/ByteArray must never appear on LocalDiagnosticEvent: ${field.name}:${field.type.name}",
                field.type == String::class.java ||
                    Throwable::class.java.isAssignableFrom(field.type) ||
                    field.type == ByteArray::class.java ||
                    InetAddress::class.java.isAssignableFrom(field.type) ||
                    java.net.SocketAddress::class.java.isAssignableFrom(field.type)
            )
        }
    }

    @Test
    fun sanitizerAndDiagnosticLoggerExcludeRawIpsPortsSsidsJwtsAndRawExceptionMessages() = runBlocking {
        val sanitizer = LocalDiagnosticSanitizer()
        val sensitiveTokens = listOf(
            "192.168.88.250",
            "10.0.0.42",
            "172.16.5.9",
            "192.168.77.240",
            "9999",
            "HomeNet_5G",
            "aa:bb:cc:dd:ee:ff",
            "eyJhbGciOiJIUzI1NiJ9.payload.sig",
            "secret_pwd_123",
            "hoslmap"
        )

        val exceptions = listOf(
            SocketTimeoutException("connect timed out: /192.168.88.250:9999 ssid=HomeNet_5G Bearer eyJhbGciOiJIUzI1NiJ9.payload.sig") to
                LocalStreamFailureCode.CONNECT_TIMEOUT,
            ConnectException("Failed to connect to /10.0.0.42:9999 bssid=aa:bb:cc:dd:ee:ff password=secret_pwd_123") to
                LocalStreamFailureCode.IO_FAILURE,
            SocketException("Socket closed /172.16.5.9:9999 payload=hoslmap") to
                LocalStreamFailureCode.IO_FAILURE,
            IOException("unexpected /192.168.77.240:9999 secret_pwd_123") to
                LocalStreamFailureCode.IO_FAILURE,
            IllegalStateException("leak /192.168.88.250:9999 HomeNet_5G") to
                LocalStreamFailureCode.IO_FAILURE
        )

        exceptions.forEach { (error, expectedCode) ->
            assertEquals(expectedCode, sanitizer.classifyFailure(error))
        }

        val logger = LocalDiagnosticLogger()
        val failingSource = ReceiveOnlyTcpSource(
            targetHost = "192.168.88.250",
            targetPort = 9999,
            trustPolicy = LocalLanTrustPolicy(),
            sanitizer = sanitizer,
            ioDispatcher = Dispatchers.IO,
            socketOpener = { _, _ ->
                throw ConnectException(
                    "failed /192.168.88.250:9999 ssid=HomeNet_5G bssid=aa:bb:cc:dd:ee:ff Bearer eyJhbGciOiJIUzI1NiJ9.payload.sig hoslmap"
                )
            }
        )
        val repo = LocalMapRepository(
            streamSource = failingSource,
            clock = MonotonicClock { 1_000L },
            diagnosticLogger = logger
        )
        try {
            repo.startSession()
            val deadline = System.currentTimeMillis() + 2_000L
            while (repo.state.value.connectionState != LocalMapConnectionState.ERROR &&
                System.currentTimeMillis() < deadline
            ) {
                Thread.sleep(10)
            }
            assertEquals(LocalMapConnectionState.ERROR, repo.state.value.connectionState)
            assertEquals(LocalStreamFailureCode.IO_FAILURE, repo.state.value.streamErrorCode)

            val uiState = MapViewModel.mapToUiState(repo.state.value)
            val entries = logger.snapshotEntries()
            assertTrue("Expected STREAM_ERROR diagnostic entry, got $entries", entries.any { it.contains("stream=IO_FAILURE") })

            val allEmittedText = entries.joinToString("\n") + "\n" +
                uiState.errorDetailCode + "\n" +
                uiState.connectionStateLabel + "\n" +
                uiState.acceptanceStatusLabel + "\n" +
                uiState.accessibilitySummary
            sensitiveTokens.forEach { secret ->
                assertFalse("Diagnostic or UI state leaked sensitive token '$secret': $allEmittedText", allEmittedText.contains(secret))
            }
        } finally {
            repo.close()
        }
    }

    @Test
    fun diagnosticLoggerEnforcesStrict200EntryCapAnd512CharLimitWithZeroDiskMapPersistence() = runBlocking {
        val logger = LocalDiagnosticLogger()
        repeat(260) { index ->
            logger.log(
                LocalDiagnosticEvent(
                    category = LocalDiagnosticCategory.MAP_DECODED,
                    connectionState = LocalMapConnectionState.STREAMING,
                    codecErrorCode = LocalCodecErrorCode.INVALID_CHECKSUM,
                    streamErrorCode = LocalStreamFailureCode.CONNECT_TIMEOUT,
                    terminalReason = LocalMapTerminalReason.CONFIG_CHANGE_RECONNECT_REQUIRED,
                    frameKind = HoslamFrameKind.MAP,
                    frameStartOffset = index.toLong() * 1_024L,
                    width = 1024,
                    height = 1024,
                    mapCount = index.toLong() + 1L,
                    auxCount = index.toLong() * 2L,
                    trajCount = index.toLong() * 3L,
                    generationId = 99L,
                    elapsedSessionMs = 179_999L
                )
            )
        }
        val entries = logger.snapshotEntries()
        assertEquals(200, entries.size)
        assertTrue("Expected bounded <= 512 chars per entry", entries.all { it.length <= 512 })
        assertTrue("Expected oldest entries evicted cleanly", entries.first().contains("map=61 "))
        assertTrue(entries.last().contains("map=260 "))

        val app = ApplicationProvider.getApplicationContext<Application>() as Context
        app.filesDir.walkTopDown().forEach { if (it.isFile) it.delete() }
        app.cacheDir.walkTopDown().forEach { if (it.isFile) it.delete() }
        val prefsDir = File(app.applicationInfo.dataDir, "shared_prefs")

        val validBytes = HoslamTestFixtures.loadResourceBytes("valid_mixed.bin")
        ServerSocket(0, 1, InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1))).use { server ->
            val thread = Thread {
                server.accept().use { client ->
                    client.getOutputStream().write(validBytes)
                    client.getOutputStream().flush()
                    client.shutdownOutput()
                }
            }
            thread.start()

            val liveSource = ReceiveOnlyTcpSource(
                targetHost = "192.168.10.20",
                targetPort = 9999,
                ioDispatcher = Dispatchers.IO,
                socketOpener = { endpoint, timeoutMs ->
                    val real = Socket(Proxy.NO_PROXY)
                    real.connect(InetSocketAddress(InetAddress.getByAddress(byteArrayOf(127, 0, 0, 1)), server.localPort), timeoutMs)
                    val cls = Class.forName("com.weback.robot.protocol.local.LoopbackTestSocket")
                    cls.getDeclaredConstructor(Socket::class.java, java.net.SocketAddress::class.java)
                        .newInstance(real, endpoint.toSocketAddress()) as Socket
                }
            )
            val repo = LocalMapRepository(liveSource)
            try {
                repo.startSession()
                val deadline = System.currentTimeMillis() + 3_000L
                while (repo.state.value.connectionState != LocalMapConnectionState.DISCONNECTED &&
                    System.currentTimeMillis() < deadline
                ) {
                    Thread.sleep(10)
                }
                assertEquals(LocalMapConnectionState.DISCONNECTED, repo.state.value.connectionState)
                assertEquals(4L, repo.state.value.mapCount)
                repo.stopSession()
                assertNull(repo.state.value.currentSnapshot)
            } finally {
                repo.close()
            }
            thread.join(TimeUnit.SECONDS.toMillis(2))
        }

        val persistedFiles = listOf(app.filesDir, app.cacheDir, prefsDir)
            .filter { it.exists() }
            .flatMap { dir -> dir.walkTopDown().filter { it.isFile }.toList() }
            .filterNot { it.name.startsWith("robolectric") }
        assertTrue("No map pixels, diagnostics, or target IPs may be persisted on disk: $persistedFiles", persistedFiles.isEmpty())
    }
}
