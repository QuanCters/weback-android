package com.weback.robot.ui.pilot

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.assertTextContains
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.core.AuthMonotonicClock
import com.weback.robot.domain.model.ConnectionState
import com.weback.robot.domain.model.ConnectivityError
import com.weback.robot.domain.model.DeviceInventoryItem
import com.weback.robot.domain.model.InventoryState
import com.weback.robot.domain.model.SessionCredentials
import com.weback.robot.domain.pilot.PilotModeState
import com.weback.robot.domain.pilot.TargetInventorySummary
import com.weback.robot.protocol.inventory.InventoryFetchResult
import com.weback.robot.protocol.inventory.OkHttpDeviceInventoryGateway
import com.weback.robot.security.TestLoopbackTrustPolicy
import com.weback.robot.security.UriValidator
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.DeserializationStrategy
import kotlinx.serialization.json.Json
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.net.InetAddress

@RunWith(AndroidJUnit4::class)
class ReportedInventoryRoleTest {
    @get:Rule val ui = createComposeRule()

    private fun fetch(rows: String): InventoryFetchResult = MockWebServer().use { server ->
        server.start(InetAddress.getByName("127.0.0.1"), 0)
        val port = server.port
        val origin = UriValidator.NormalizedOrigin("http", "127.0.0.1", port)
        val gateway = OkHttpDeviceInventoryGateway(TestLoopbackTrustPolicy(setOf(origin)), AuthMonotonicClock { 1_000L })
        val session = SessionCredentials("fixture", "http://127.0.0.1:$port/api", "ws://127.0.0.1:$port/ws", "fixture", 3600L, 0L)
        server.enqueue(MockResponse().setBody("""{"code":1,"data":{"thing_list":[$rows]}}"""))
        runBlocking { gateway.fetchThings(session) }.also { assertEquals(1, server.requestCount) }
    }

    private fun inventory(): List<DeviceInventoryItem> {
        val rows = """
            {"thing_name":"a","thing_nickname":"First fixture","sub_type":"xs-x8-eu"},
            {"thing_name":"b","thing_nickname":"Second fixture","sub_type":"xs-x8-eu","is_admin":false},
            {"thing_name":"c","thing_nickname":"Third fixture","sub_type":"xs-x8-eu","is_admin":true}
        """.trimIndent()
        return (fetch(rows) as InventoryFetchResult.Success).items
    }

    private fun showSheet(state: () -> PilotSheetUiState) {
        ui.setContent {
            PilotReadinessSheet(state = state(), onSubmitCredentials = { error("unexpected sign-in") },
                onCancelCredentialEntry = { error("unexpected cancel") }, onRefreshInventory = { error("unexpected refresh") },
                onSelectDevice = { error("unexpected selection") }, onEmergencyDisconnect = { error("unexpected disconnect") },
                onDismissSheet = { error("unexpected dismissal") })
        }
    }

    private fun state(mode: PilotModeState, list: InventoryState, strict: Boolean) = PilotSheetUiState(
        modeState = mode, authorizationId = "fixture", modeLabel = "Mock", approvedAuthOrigin = "",
        pinnedApiOrigin = null, pinnedWssOrigin = null, remainingObservationMs = 90_000L,
        connectionState = ConnectionState.Disconnected(), inventoryState = list, selectedDevice = null,
        lastAbortReason = null, lastDisconnectResult = null, isLiveWorkflowActive = strict
    )

    @Test fun listShowsOnlyTheRoleReportedForEachRow() {
        val items = inventory()
        showSheet { state(PilotModeState.Observing("fixture", 90_000L, null), InventoryState.Loaded(items, 1L), false) }
        val rows = ui.onAllNodes(hasAnyAncestor(hasTestTag("pilot_device_list")) and
            (hasText("fixture [", substring = true) or hasText(" | admin=", substring = true)), useUnmergedTree = true)
        val displayed = rows.fetchSemanticsNodes().map { node ->
            val text = node.config[SemanticsProperties.Text].single().text
            if (" | admin=" in text) text.substringAfter(" | admin=").substringBefore(" |") else text.substringBefore(" [")
        }
        assertEquals(listOf("First fixture", "Unknown", "Second fixture", "false", "Third fixture", "true"), displayed)
        for (role in listOf("Unknown", "false", "true")) {
            ui.onNodeWithText("admin=$role |", substring = true, useUnmergedTree = true)
                .performScrollTo().assertIsDisplayed()
        }
    }

    @Test fun targetCardDistinguishesAnOmittedRoleFromReportedFalse() {
        val items = inventory()
        val current = mutableStateOf(1)
        showSheet {
            val row = items[current.value]
            val target = TargetInventorySummary("TARGET", row.nickname, row.capability.normalizedSubType,
                row.isAdmin, row.capability.compatibility)
            state(PilotModeState.InventoryVerified("fixture", 90_000L, target), InventoryState.Idle, true)
        }
        val card = ui.onNodeWithTag("target_inventory_summary").performScrollTo()
        for ((idx, role) in listOf(1 to "false", 2 to "true", 0 to "Unknown")) {
            ui.runOnIdle { current.value = idx }
            card.assertTextContains("admin=$role |", substring = true)
        }
    }

    @Test fun malformedPresentRolesStillRejectInventory() {
        for (literal in listOf("null", "123", "{}", "[]", "\"invalid\"")) {
            val result = fetch("""{"thing_name":"a","sub_type":"xs-x8-eu","is_admin":$literal}""")
            assertEquals(InventoryFetchResult.Failure(ConnectivityError.MalformedPayload), result)
        }
    }

    @Test fun invalidFaultCodeDoesNotBecomeAReportedNumber() {
        val result = fetch("""{"thing_name":"a","thing_status":{"error_info":"7 8"}}""")
        assertEquals(InventoryFetchResult.Failure(ConnectivityError.MalformedPayload), result)
    }

    @Test fun escapedRoleSpellingKeepsTheOriginalBooleanDecoderContract() {
        val result = fetch("""{"thing_name":"a","is_admin":"tr\u0075e"}""")
        assertEquals(InventoryFetchResult.Failure(ConnectivityError.MalformedPayload), result)
    }

    @Test fun reportedScalarsKeepTheirValuesBesideAnIgnoredExtension() {
        val result = fetch("""{"thing_name":"a","extension":{"is_admin":false},"is_admin":"TRUE","thing_status":{"error_info":7}}""")
        val item = (result as InventoryFetchResult.Success).items.single()
        assertEquals(true, item.isAdmin)
        assertEquals(7, item.observation?.errorCode)
    }

    @Test fun unknownExtensionsAreDiscardedWhenTheEnvelopeIsDecoded() {
        // Inspect the wire envelope before projection. A public item can look identical
        // even when every ignored tree was held in memory throughout row processing.
        val envelope = OkHttpDeviceInventoryGateway::class.java.declaredClasses.single {
            it.simpleName == "InventoryResponseEnvelope"
        }
        val companion = envelope.getDeclaredField("Companion").apply { isAccessible = true }.get(null)
        val codec = companion.javaClass.getDeclaredMethod("serializer").apply { isAccessible = true }
            .invoke(companion) as DeserializationStrategy<*>
        val format = Json { ignoreUnknownKeys = true }
        fun decode(row: String) = format.decodeFromString(codec, """{"code":1,"data":{"thing_list":[$row]}}""")
        val plain = decode("""{"thing_name":"a","is_admin":false}""")
        val extended = decode("""{"thing_name":"a","is_admin":false,"ignored":{"samples":[0,1,2]}}""")
        assertEquals(plain, extended)
        org.junit.Assert.assertNotEquals(plain, decode("""{"thing_name":"a","is_admin":true}"""))
    }
}
