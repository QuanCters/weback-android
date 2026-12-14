package com.weback.robot.ui.map

import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.app.local.LocalMapRepository
import com.weback.robot.app.local.LocalMapTerminalReason
import com.weback.robot.core.MonotonicClock
import com.weback.robot.protocol.local.ReceiveOnlyTcpSource
import com.weback.robot.testutils.TestDispatcherProvider
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.net.Socket

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
class LocalTargetConsentTest {
    @get:Rule
    val screen = createComposeRule()

    @Test
    fun changingValidTargetRequiresNewConsentBeforeConnecting() = verifyTargetEdit(returnToOriginal = false)

    @Test
    fun restoringOriginalTargetDoesNotRestoreConsent() = verifyTargetEdit(returnToOriginal = true)

    private fun verifyTargetEdit(returnToOriginal: Boolean) = runTest {
        val dispatcher = StandardTestDispatcher(testScheduler)
        val dispatchers = TestDispatcherProvider(dispatcher)
        val opens = mutableListOf<Pair<String, Int>>()
        val source = ReceiveOnlyTcpSource.VariantStreamSource(
            ioDispatcher = dispatcher,
            socketOpener = { endpoint, _ ->
                opens.add(endpoint.literalIp to endpoint.port)
                object : Socket() {
                    override fun getRemoteSocketAddress() = endpoint.toSocketAddress()
                    override fun getInputStream() = byteArrayOf().inputStream()
                }
            },
            unconnectedSocketFactory = { error("Unexpected network access") }
        )
        LocalMapRepository(source, dispatchers, MonotonicClock { testScheduler.currentTime }).use { repo ->
            val viewer = MapViewModel(repo, dispatchers, backgroundScope)
            screen.setContent { MapScreen(viewModel = viewer, onNavigateBack = {}) }
            runCurrent()
            val target = screen.onNodeWithTag("input_live_target_ip")
            val consent = screen.onNodeWithTag("checkbox_live_confirm")
            val connect = screen.onNodeWithTag("btn_live_connect")
            val reconnect = screen.onNodeWithTag("btn_live_reconnect")
            val original = "10.0.0.42"
            val replacement = "192.168.10.21"
            target.performScrollTo().performTextReplacement(original)
            runCurrent()
            consent.performScrollTo().performClick()
            runCurrent()
            consent.assertIsOn()
            connect.assertIsEnabled()

            target.performScrollTo().performTextReplacement(replacement)
            runCurrent()
            consent.assertIsOff()
            connect.assertIsNotEnabled()
            if (returnToOriginal) {
                target.performScrollTo().performTextReplacement(original)
                runCurrent()
                consent.assertIsOff()
                connect.assertIsNotEnabled()
            }
            reconnect.assertIsNotEnabled()
            viewer.onStartLiveSession()
            runCurrent()
            assertTrue(opens.isEmpty())

            val expected = (if (returnToOriginal) original else replacement) to 9999
            consent.performScrollTo().performClick()
            runCurrent()
            connect.performScrollTo().assertIsEnabled().performClick()
            runCurrent()
            assertEquals(listOf(expected), opens)
            assertEquals(LocalMapTerminalReason.EOF_BEFORE_FIRST_MAP, repo.state.value.terminalReason)
            consent.assertIsOff()
            reconnect.assertIsNotEnabled()
            viewer.onReconnectLiveSession()
            runCurrent()
            assertEquals(listOf(expected), opens)

            consent.performScrollTo().performClick()
            runCurrent()
            reconnect.performScrollTo().assertIsEnabled().performClick()
            runCurrent()
            assertEquals(listOf(expected, expected), opens)
            consent.assertIsOff()
        }
    }
}
