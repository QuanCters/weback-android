package com.weback.robot.core

import android.net.ConnectivityManager
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import com.weback.robot.WeBackApplication
import com.weback.robot.app.local.LocalMapTerminalReason
import com.weback.robot.domain.model.CommandResult
import com.weback.robot.domain.model.RobotCommand
import com.weback.robot.domain.model.RobotState
import com.weback.robot.protocol.RobotTransport
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import com.weback.robot.protocol.local.ReceiveOnlyTcpSource
import com.weback.robot.protocol.local.codec.HoslamTestFixtures
import kotlinx.coroutines.flow.MutableStateFlow
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.net.Socket
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

@RunWith(AndroidJUnit4::class)
class WanUnavailableManualMapTest {
    @get:Rule
    val compose = createEmptyComposeRule()

    @Test
    fun manualMapWithoutWanShowsExactRasterAndDisablesCommandsWithoutFallback() {
        val app = ApplicationProvider.getApplicationContext<WeBackApplication>()
        val connectivity = requireNotNull(app.getSystemService(ConnectivityManager::class.java))
        shadowOf(connectivity).setActiveNetworkInfo(null)
        shadowOf(connectivity).clearAllNetworks()
        assertNull(connectivity.activeNetwork)

        val pixels = byteArrayOf(0, 17, 34, 51, 68, -1)
        val frame = HoslamTestFixtures.buildMapFrameBytes(3, 2, pixels)
        val opens = AtomicInteger()
        val sends = AtomicInteger()
        val resolutions = CopyOnWriteArrayList<AppContainerDependency>()
        val host = "10.0.0.42"
        val source = ReceiveOnlyTcpSource.VariantStreamSource(
            socketOpener = { endpoint, _ ->
                check(endpoint.literalIp == host && endpoint.port == 9999)
                opens.incrementAndGet()
                // Exercise the manual LAN adapter with synthetic bytes. Never connect a socket.
                object : Socket() {
                    override fun getRemoteSocketAddress() = endpoint.toSocketAddress()
                    override fun getInputStream() = frame.inputStream()
                }
            },
            unconnectedSocketFactory = { error("Unexpected network access") }
        )
        val container = OfflineAppContainer(
            context = app,
            localStreamSourceOverride = source,
            robotTransportOverride = object : RobotTransport {
                override val robotState = MutableStateFlow(RobotState())
                override suspend fun sendCommand(command: RobotCommand): CommandResult {
                    sends.incrementAndGet()
                    error("Unexpected command from read-only viewer")
                }
            },
            dependencyResolutionObserver = { resolutions.add(it) }
        )
        app.replaceContainerForTesting(container)
        container.use {
            val repository = container.localMapRepository
            ActivityScenario.launch(MainActivity::class.java).use {
                compose.onNodeWithTag("btn_open_pilot_readiness").assertDoesNotExist()
                val openMap = compose.onNodeWithTag("btn_open_local_map").performScrollTo()
                val dashboardResolutions = resolutions.count { it == AppContainerDependency.ROBOT_TRANSPORT }
                openMap.performClick()
                compose.onNodeWithText("Cloud features are unavailable in the local viewer.")
                    .performScrollTo().assertIsDisplayed()
                compose.onNodeWithTag("input_live_target_ip").performScrollTo().performTextInput(host)
                val connect = compose.onNodeWithTag("btn_live_connect")
                connect.assertIsNotEnabled()
                assertEquals(0, opens.get())
                compose.onNodeWithTag("checkbox_live_confirm").performScrollTo().performClick()
                connect.performScrollTo().assertIsEnabled().performClick()
                compose.waitUntil(timeoutMillis = 5_000) {
                    repository.state.value.terminalReason == LocalMapTerminalReason.REMOTE_EOF
                }

                val state = repository.state.value
                val raster = requireNotNull(state.currentSnapshot)
                assertTrue(state.mapViewAccepted)
                assertEquals(1L, state.mapCount)
                assertEquals(3, raster.width)
                assertEquals(2, raster.height)
                assertArrayEquals(pixels, raster.copyPixels())
                assertEquals(LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY, state.sourceKind)
                assertFalse(state.isLive)
                compose.onNodeWithTag("local_map_source_badge").assertTextEquals("LOCAL READ-ONLY")
                compose.onNodeWithTag("map_canvas").performScrollTo().assertIsDisplayed()
                for (action in listOf("clean", "pause", "resume", "dock", "locate")) {
                    compose.onNodeWithTag("btn_local_unsupported_$action").assertIsNotEnabled()
                }
                assertEquals(1, opens.get())
                assertNull(connectivity.activeNetwork)
                assertNull(container.pilotCapabilityBridge)
                assertEquals(dashboardResolutions, resolutions.count { it == AppContainerDependency.ROBOT_TRANSPORT })
                assertTrue(resolutions.all {
                    it == AppContainerDependency.ROBOT_TRANSPORT ||
                        it == AppContainerDependency.LOCAL_MAP_REPOSITORY ||
                        it == AppContainerDependency.LOCAL_TELEMETRY_SOURCE
                })
                assertEquals(0, sends.get())
            }
        }
    }
}
