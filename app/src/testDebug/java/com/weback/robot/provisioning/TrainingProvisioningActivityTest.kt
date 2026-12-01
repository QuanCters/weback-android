package com.weback.robot.provisioning

import android.os.Bundle
import android.os.Parcel
import androidx.activity.compose.setContent
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.weback.robot.MainActivity
import java.io.File
import java.security.MessageDigest
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.shadows.ShadowLog

@RunWith(AndroidJUnit4::class)
class TrainingProvisioningActivityTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun openingMakesNoPermissionRequestAndDenialLeavesTheOriginalTrainingNetwork() {
        ui.onNodeWithText("Simulator provisioning").performScrollTo().performClick()
        ui.onNodeWithText("Client network: network-A").assertIsDisplayed()
        ui.onNodeWithText("Allow training permission").assertDoesNotExist()
        ui.onNodeWithText("Use training BLE").performClick()
        ui.onNodeWithText("Training permission: nearby device").assertIsDisplayed()
        ui.onNodeWithText("Deny").performClick()
        ui.onNodeWithText("Training permission denied").assertIsDisplayed()
        ui.onNodeWithText("Client network: network-A").assertIsDisplayed()
        ui.onNodeWithText("Confirm training setup").assertDoesNotExist()
    }

    @Test fun confirmationIdentifiesTheModelAndSelectedTransport() {
        ui.onNodeWithText("Simulator provisioning").performScrollTo().performClick()
        for (transport in listOf("BLE", "SoftAP")) {
            ui.onNodeWithText("Use training $transport").performClick()
            ui.onNodeWithText("Allow training permission").performClick()
            ui.onNodeWithText("Training robot · $transport").assertIsDisplayed()
            ui.onNodeWithText("Confirm training setup").assertIsNotEnabled()
            ui.onNodeWithText("Close").performClick()
            ui.onNodeWithText("Simulator provisioning").performScrollTo().performClick()
        }
    }

    private class FixtureClient(private val fails: Boolean) : TrainingClient {
        override val secure = true
        override var network = "network-A"
        var restores = 0
        var writes = 0
        lateinit var reply: () -> Unit

        override fun begin(profile: TrainingProfile, frames: List<ByteArray>, confirmed: () -> Unit) {
            assertEquals(TrainingProfile.SoftAp, profile)
            assertArrayEquals("fixture-pass-31".toByteArray(), frames.flatMap { it.drop(2) }.toByteArray())
            writes++
            network = "network-B"
            reply = confirmed
            if (fails) throw Exception("fixture-pass-31", Exception("fixture-pass-31"))
        }

        override fun restore(previous: String) {
            restores++
            network = previous
        }
    }

    private fun enterPassword(client: FixtureClient, dismiss: () -> Unit = {}) {
        ui.runOnUiThread { ui.activity.setContent { TrainingWizard({ client }, dismiss) } }
        ui.onNodeWithText("Use training SoftAP").performClick()
        ui.onNodeWithText("Allow training permission").performClick()
        ui.onNode(hasSetTextAction()).performScrollTo().performTextInput("fixture-pass-31")
    }

    private fun privateFiles(): Map<String, List<Byte>> {
        val data = ui.activity.dataDir
        return listOf("files", "shared_prefs", "databases", "no_backup").flatMap { folder ->
            File(data, folder).walkTopDown().filter { it.isFile }.map {
                it.relativeTo(data).path to MessageDigest.getInstance("SHA-256").digest(it.readBytes()).toList()
            }.toList()
        }.toMap()
    }

    @Test fun activityStateSavedWhilePasswordIsEnteredExcludesTheSecret() {
        enterPassword(FixtureClient(fails = false))
        val saved = ui.runOnIdle {
            val state = Bundle()
            InstrumentationRegistry.getInstrumentation().callActivityOnSaveInstanceState(ui.activity, state)
            state.putString("oracle", "saved-state-positive")
            val parcel = Parcel.obtain()
            try {
                parcel.writeBundle(state)
                parcel.marshall()
            } finally {
                parcel.recycle()
            }
        }
        val encodings = listOf(Charsets.UTF_8, Charsets.UTF_16LE, Charsets.UTF_16BE).map { saved.toString(it) }
        assertTrue(encodings.any { "saved-state-positive" in it })
        assertTrue(encodings.none { "fixture-pass-31" in it })
    }

    @Test fun failureShowsFixedErrorAndPasswordIsAbsentFromStorageAndDiagnostics() {
        val client = FixtureClient(fails = true)
        val initialFiles = privateFiles()
        enterPassword(client)
        ui.onNodeWithText("Confirm training setup").performScrollTo().performClick()
        ui.onNodeWithText("Training setup failed").assertIsDisplayed()
        ui.onNodeWithText("Client phase: Idle").assertIsDisplayed()
        ui.onNodeWithText("Client network: network-A").assertIsDisplayed()
        ui.onAllNodesWithText("fixture-pass-31", substring = true, useUnmergedTree = true).assertCountEquals(0)
        val diagnostics = ShadowLog.getLogs().joinToString { it.msg + it.throwable?.stackTraceToString() }
        assertFalse(diagnostics.contains("fixture-pass-31"))
        assertEquals(initialFiles, privateFiles())
        assertEquals(1, client.writes)
        assertEquals(1, client.restores)
    }

    @Test fun cancelRestoresTheClientBeforeDismissalCanDeliverALateSuccess() {
        val client = FixtureClient(fails = false)
        var networkAtDismiss: String? = null
        enterPassword(client) {
            networkAtDismiss = client.network
            client.reply()
        }
        ui.onNodeWithText("Confirm training setup").performScrollTo().performClick()
        ui.onNodeWithText("Client network: network-B").assertIsDisplayed()
        ui.onNodeWithText("Cancel training setup").performClick()
        assertEquals("network-A", networkAtDismiss)
        ui.onNodeWithText("Client phase: Idle").assertIsDisplayed()
        ui.onNodeWithText("Training setup confirmed").assertDoesNotExist()
        assertEquals(1, client.restores)
        assertEquals(1, client.writes)
    }
}
