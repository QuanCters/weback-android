package com.weback.robot.core

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.MainActivity
import com.weback.robot.WeBackApplication
import com.weback.robot.app.local.LocalMapConnectionState
import com.weback.robot.app.local.LocalMapTerminalReason
import com.weback.robot.protocol.local.LocalTelemetryEvent
import com.weback.robot.protocol.local.LocalTelemetryStreamSource
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import com.weback.robot.protocol.local.codec.HoslamTestFixtures
import java.security.MessageDigest
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MapSnapshotRetentionTest {
    @get:Rule val compose = createEmptyComposeRule()

    private fun fileDigests(context: Context): Map<String, String> {
        val roots = listOf(context.dataDir, context.createDeviceProtectedStorageContext().dataDir) +
            context.getExternalFilesDirs(null).filterNotNull() + context.externalCacheDirs.filterNotNull()
        return roots.flatMap { root ->
            root.walkTopDown().onFail { _, error -> throw error }.filter { it.isFile }.toList()
        }
            .associate { file ->
                val digest = MessageDigest.getInstance("SHA-256").digest(file.readBytes())
                file.absolutePath to digest.joinToString("") { "%02x".format(it) }
            }
    }

    @Test fun localViewerKeepsRasterOnlyUntilStopAndFreshLaunchStartsEmpty() {
        val app = ApplicationProvider.getApplicationContext<WeBackApplication>()
        val pixels = byteArrayOf(127, -128, 36, -21, 0, 7)
        val frame = HoslamTestFixtures.buildMapFrameBytes(2, 3, pixels)
        val opens = AtomicInteger()
        val source = object : LocalTelemetryStreamSource {
            override val sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY
            override fun openStream() = flow {
                opens.incrementAndGet()
                emit(LocalTelemetryEvent.Connected())
                emit(LocalTelemetryEvent.BytesChunk(frame))
                awaitCancellation()
            }
            override fun close() = Unit
        }
        app.replaceContainerForTesting(OfflineAppContainer(context = app, localStreamSourceOverride = source))
        val repo = app.container.localMapRepository
        val before = ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithTag("btn_open_local_map").performScrollTo().performClick()
            val baseline = fileDigests(app)
            compose.onNodeWithTag("input_live_target_ip").performScrollTo().performTextInput("10.0.0.42")
            compose.onNodeWithTag("checkbox_live_confirm").performScrollTo().performClick()
            compose.onNodeWithTag("btn_live_connect").performScrollTo().performClick()
            compose.waitUntil(5000) { repo.state.value.mapCount == 1L }
            assertArrayEquals(pixels, requireNotNull(repo.state.value.currentSnapshot).copyPixels())
            assertEquals(baseline, fileDigests(app))
            compose.onNodeWithTag("btn_live_stop").assertIsDisplayed().assertIsEnabled().performClick()
            assertEquals(LocalMapTerminalReason.USER_STOPPED, repo.state.value.terminalReason)
            assertNull(repo.state.value.currentSnapshot)
            assertEquals(baseline, fileDigests(app))
            baseline
        }
        // Use the production local factory over the same sandbox. Activity recreation alone
        // retains the process-owned container and cannot exercise a fresh repository.
        app.replaceContainerForTesting(VariantAppContainerFactory.create(app))
        ActivityScenario.launch(MainActivity::class.java).use {
            compose.onNodeWithTag("btn_open_local_map").performScrollTo().performClick()
            val fresh = app.container.localMapRepository.state.value
            assertEquals(LocalMapConnectionState.IDLE, fresh.connectionState)
            assertEquals(0L, fresh.mapCount)
            assertNull(fresh.currentSnapshot)
            assertEquals(before, fileDigests(app))
        }
        assertEquals(1, opens.get())
    }
}
