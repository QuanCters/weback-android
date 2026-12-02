package com.weback.robot.app.local.storage

import android.content.Context
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.weback.robot.app.local.LocalLiveLanCapability
import com.weback.robot.app.local.LocalMapConnectionState
import com.weback.robot.app.local.LocalMapProvenance
import com.weback.robot.app.local.LocalMapRepository
import com.weback.robot.core.DispatcherProvider
import com.weback.robot.core.MonotonicClock
import com.weback.robot.core.OfflineAppContainer
import com.weback.robot.domain.map.RasterSnapshot
import com.weback.robot.protocol.local.LocalTelemetryEvent
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import com.weback.robot.protocol.local.LocalTelemetryStreamSource
import com.weback.robot.protocol.local.SyntheticReplayTelemetrySource
import com.weback.robot.protocol.local.codec.HoslamTestFixtures
import com.weback.robot.ui.map.MapScreen
import com.weback.robot.ui.map.MapViewModel
import java.io.File
import java.io.IOException
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicInteger
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestCoroutineScheduler
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LocalSnapshotStoreAndRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @get:Rule
    val composeRule = createComposeRule()

    private class DiskBackedTestAeadProvider(private val keyDir: File) : SnapshotAeadProvider {
        var deleteKeyShouldFail = false
        private val rng = SecureRandom()

        override fun hasKey(alias: String): Boolean = File(keyDir, "$alias.key").exists()

        override fun encrypt(
            alias: String,
            aad: ByteArray,
            plaintext: ByteArray,
            allowCreateKey: Boolean
        ): AeadEncryptOutcome {
            val keyFile = File(keyDir, "$alias.key")
            val secretKey: SecretKey = if (keyFile.exists()) {
                SecretKeySpec(keyFile.readBytes(), "AES")
            } else {
                if (!allowCreateKey) return AeadEncryptOutcome.KeyInvalidatedOrMissing
                keyDir.mkdirs()
                val gen = KeyGenerator.getInstance("AES").apply { init(256) }
                val key = gen.generateKey()
                keyFile.writeBytes(key.encoded)
                key
            }
            val iv = ByteArray(12).also { rng.nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, secretKey, GCMParameterSpec(128, iv))
            cipher.updateAAD(aad)
            return AeadEncryptOutcome.Success(iv = iv, ciphertextWithTag = cipher.doFinal(plaintext))
        }

        override fun decrypt(
            alias: String,
            aad: ByteArray,
            iv: ByteArray,
            ciphertextWithTag: ByteArray
        ): AeadDecryptOutcome {
            val keyFile = File(keyDir, "$alias.key")
            if (!keyFile.exists()) return AeadDecryptOutcome.KeyInvalidatedOrMissing
            return try {
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(keyFile.readBytes(), "AES"), GCMParameterSpec(128, iv))
                cipher.updateAAD(aad)
                AeadDecryptOutcome.Success(cipher.doFinal(ciphertextWithTag))
            } catch (_: AEADBadTagException) {
                AeadDecryptOutcome.AuthenticationFailed
            }
        }

        override fun deleteKey(alias: String): Boolean {
            if (deleteKeyShouldFail) return false
            val f = File(keyDir, "$alias.key")
            return !f.exists() || f.delete()
        }
    }

    private fun fakeLiveSource(
        pixels: ByteArray,
        openCounter: AtomicInteger = AtomicInteger()
    ): LocalTelemetryStreamSource {
        val frame = HoslamTestFixtures.buildMapFrameBytes(4L, (pixels.size / 4).toLong(), pixels)
        return object : LocalTelemetryStreamSource, LocalLiveLanCapability {
            override val sourceKind = LocalTelemetrySourceKind.LIVE_LAN_READ_ONLY
            override fun validateTargetHost(host: String): String? = null
            override fun setTargetHost(host: String) = Unit
            override fun currentTargetPort(): Int = 9999
            override fun createSyntheticFallbackReplaySource(): LocalTelemetryStreamSource =
                SyntheticReplayTelemetrySource(fixtureBytesProvider = { byteArrayOf() }, expectedSha256Hex = null)
            override fun openStream() = flow {
                openCounter.incrementAndGet()
                emit(LocalTelemetryEvent.Connected())
                emit(LocalTelemetryEvent.BytesChunk(frame))
                awaitCancellation()
            }
            override fun close() = Unit
        }
    }

    @Test
    fun defaultObservationCreatesZeroSnapshotDirectoriesOrFilesEvenWithStoreWired() {
        val app = ApplicationProvider.getApplicationContext<Context>()
        val snapshotsDir = File(app.noBackupFilesDir ?: app.filesDir, "wbmap_snapshots")
        snapshotsDir.deleteRecursively()

        val container = OfflineAppContainer(context = app)
        assertFalse("Store instantiation must be lazy and create no directory", snapshotsDir.exists())
        val listed = container.localMapRepository.listSavedSnapshots()
        assertEquals(LocalSnapshotListResult.Loaded(emptyList(), emptyList()), listed)
        assertFalse("Listing absent storage dir must create no directory", snapshotsDir.exists())
        container.close()
    }

    @Test
    fun storeEnforcesConsentSanitizationCiphertextIntegrityAndHonestFailures() {
        val snapRoot = File(tempFolder.root, "wbmap_snapshots")
        val keyRoot = File(tempFolder.root, "keys")
        val aead = DiskBackedTestAeadProvider(keyRoot)
        val store = FileLocalSnapshotStore({ snapRoot }, aead)

        val pixels = byteArrayOf(11, 22, 33, 44, 55, 66, 77, 88, 99, 100, 101, 102)
        val doc = WbmapSnapshot(4, 3, pixels, WbmapProvenance.LIVE_LAN_READ_ONLY, 5000L)

        // Missing consent writes nothing
        assertEquals(LocalSnapshotSaveResult.ConsentRequired, store.save("home_1", doc, userConsentedSave = false))
        assertFalse(snapRoot.exists())

        // Path traversal / AAD delimiter injection rejected
        for (badId in listOf("", "../escape", "a/b", "bad|id", "x".repeat(65))) {
            assertEquals(LocalSnapshotSaveResult.InvalidSnapshotId, store.save(badId, doc, userConsentedSave = true))
            assertEquals(LocalSnapshotLoadResult.InvalidSnapshotId, store.load(badId))
            assertEquals(LocalSnapshotDeleteResult.InvalidSnapshotId, store.delete(badId))
        }

        // Consented save produces ciphertext file with no plaintext magic/pixels and no .tmp files
        val saveRes = store.save("home_1", doc, userConsentedSave = true)
        assertTrue(saveRes is LocalSnapshotSaveResult.Saved)
        val encFile = File(snapRoot, "home_1.wbmap.enc")
        assertTrue(encFile.isFile)
        assertFalse(File(snapRoot, "home_1.wbmap.enc.tmp").exists())
        val onDisk = encFile.readBytes()
        assertEquals(FileLocalSnapshotStore.ENVELOPE_VERSION, onDisk[0])
        assertFalse("Plaintext WBMAP header must not appear on disk", String(onDisk).contains("WBMAP"))

        // Second record isolation + key invalidation detection
        assertTrue(store.save("home_2", doc, userConsentedSave = true) is LocalSnapshotSaveResult.Saved)
        assertEquals(LocalSnapshotDeleteResult.Deleted("home_1"), store.delete("home_1"))
        assertEquals(LocalSnapshotLoadResult.NotFound, store.load("home_1"))

        // Invalidate home_2 key -> load, overwrite save, and list corruptIds report honestly
        File(keyRoot, "${FileLocalSnapshotStore.buildKeyAlias("home_2")}.key").delete()
        assertEquals(LocalSnapshotLoadResult.KeyInvalidatedOrMissing, store.load("home_2"))
        assertEquals(LocalSnapshotSaveResult.KeyInvalidatedOrMissing, store.save("home_2", doc, userConsentedSave = true))

        assertTrue(store.save("home_3", doc, userConsentedSave = true) is LocalSnapshotSaveResult.Saved)
        val listRes = store.list() as LocalSnapshotListResult.Loaded
        assertEquals(listOf("home_3"), listRes.items.map { it.snapshotId })
        assertEquals(listOf("home_2"), listRes.corruptIds)

        // Tampered ciphertext fails AEAD authentication
        val enc3 = File(snapRoot, "home_3.wbmap.enc")
        val tampered = enc3.readBytes().apply { this[lastIndex] = (this[lastIndex].toInt() xor 0x01).toByte() }
        enc3.writeBytes(tampered)
        assertEquals(
            LocalSnapshotLoadResult.CorruptOrUnsupportedFormat("AEAD_AUTH_FAILED"),
            store.load("home_3")
        )

        // Simulated key cleanup failure during delete does not lie about atomicity
        aead.deleteKeyShouldFail = true
        assertEquals(
            LocalSnapshotDeleteResult.DeleteFailed(fileDeleted = true, keyCleanupSucceeded = false),
            store.delete("home_3")
        )

        // Partial write rollback failure & valid record preservation
        val failingStore = FileLocalSnapshotStore({ snapRoot }, aead) { tmp, _, _ ->
            tmp.mkdirs() // Cannot delete non-empty dir or simulate rollback failure cleanly below
            File(tmp, "hold").writeText("x")
            throw IOException("disk full")
        }
        aead.deleteKeyShouldFail = false
        assertTrue(store.save("stable_1", doc, userConsentedSave = true) is LocalSnapshotSaveResult.Saved)
        val stableBefore = File(snapRoot, "stable_1.wbmap.enc").readBytes()
        val rollbackRes = failingStore.save("stable_1", doc, userConsentedSave = true)
        assertTrue(rollbackRes is LocalSnapshotSaveResult.PartialWriteRollbackFailed)
        assertArrayEquals(stableBefore, File(snapRoot, "stable_1.wbmap.enc").readBytes())
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun simulatedProcessDeathRestoresReadOnlyImportedProvenanceZeroNetworkAndEnforcesViewerCap() {
        val snapRoot = File(tempFolder.root, "wbmap_snapshots")
        val keyRoot = File(tempFolder.root, "keys")
        val scheduler = TestCoroutineScheduler()
        val testDispatcher = StandardTestDispatcher(scheduler)
        val dispatchers = object : DispatcherProvider {
            override val main = testDispatcher
            override val io = testDispatcher
            override val default = testDispatcher
        }
        val clock = MonotonicClock { scheduler.currentTime }

        val openCount1 = AtomicInteger()
        val livePixels = ByteArray(16) { (it * 5).toByte() }
        val store1 = FileLocalSnapshotStore({ snapRoot }, DiskBackedTestAeadProvider(keyRoot))
        val repo1 = LocalMapRepository(
            streamSource = fakeLiveSource(livePixels, openCount1),
            dispatcherProvider = dispatchers,
            clock = clock,
            snapshotStore = store1
        )
        repo1.startLiveSession("192.168.1.50")
        scheduler.runCurrent()
        assertEquals(LocalMapConnectionState.STREAMING, repo1.state.value.connectionState)
        assertEquals(1, openCount1.get())

        val saveRes = repo1.saveCurrentSnapshot("floor_a", userConsentedSave = true)
        assertTrue(saveRes is LocalSnapshotSaveResult.Saved)

        // Also save a larger 8x8 snapshot to verify back-to-back import without clearing advances frameGeneration
        val pixelsB = ByteArray(64) { ((it * 3) + 1).toByte() }
        val docB = WbmapSnapshot(8, 8, pixelsB, WbmapProvenance.LIVE_LAN_READ_ONLY, 12_999L)
        assertTrue(store1.save("floor_b", docB, userConsentedSave = true) is LocalSnapshotSaveResult.Saved)

        // Also store a 1536x1536 WBMAP document (>1024 viewer raster limit, <=2048 codec limit)
        val bigDoc = WbmapSnapshot(1536, 1536, ByteArray(1536 * 1536) { 7 }, WbmapProvenance.LIVE_LAN_READ_ONLY, 999L)
        assertTrue(store1.save("large_1536", bigDoc, userConsentedSave = true) is LocalSnapshotSaveResult.Saved)
        repo1.close()

        // Simulate process death: brand new store + brand new repository + brand new MapViewModel
        val openCount2 = AtomicInteger()
        val store2 = FileLocalSnapshotStore({ snapRoot }, DiskBackedTestAeadProvider(keyRoot))
        val repo2 = LocalMapRepository(
            streamSource = fakeLiveSource(livePixels, openCount2),
            dispatcherProvider = dispatchers,
            clock = clock,
            snapshotStore = store2
        )
        assertEquals(LocalMapConnectionState.IDLE, repo2.state.value.connectionState)
        assertNull(repo2.state.value.currentSnapshot)
        assertEquals(0, openCount2.get())

        // >1024x1024 fails cleanly in viewer without crashing or changing state
        val tooBigForViewer = repo2.loadImportedSnapshot("large_1536")
        assertEquals(
            LocalSnapshotLoadResult.ViewerRasterLimitExceeded(
                width = 1536,
                height = 1536,
                maxDimension = RasterSnapshot.MAX_DIMENSION,
                maxPixelCount = RasterSnapshot.MAX_PIXEL_COUNT
            ),
            tooBigForViewer
        )
        assertNull(repo2.state.value.currentSnapshot)

        val vm = MapViewModel(repo2, dispatchers, kotlinx.coroutines.CoroutineScope(dispatchers.main))
        scheduler.runCurrent()
        vm.onLoadSavedSnapshot("floor_a")
        scheduler.runCurrent()

        val ui = vm.uiState.value
        assertEquals(LocalMapProvenance.IMPORTED_OFFLINE_SNAPSHOT, ui.mapProvenance)
        assertTrue(ui.isImportedOfflineSnapshot)
        assertEquals("IMPORTED OFFLINE SNAPSHOT", ui.sourceBadgeLabel)
        assertEquals("IMPORTED OFFLINE SNAPSHOT (READ-ONLY)", ui.connectionStateLabel)
        assertFalse(ui.canConnectLive)
        assertFalse(ui.canPlayOrResume)
        assertFalse(ui.canStopLive)
        assertArrayEquals(livePixels, ui.currentSnapshot!!.copyPixels())
        assertEquals(0, openCount2.get())

        // Fail-closed guard against live or replay actions while viewing imported snapshot
        repo2.startLiveSession("192.168.1.50")
        repo2.playOrResumeReplay()
        scheduler.runCurrent()
        assertEquals(LocalMapProvenance.IMPORTED_OFFLINE_SNAPSHOT, repo2.state.value.mapProvenance)
        assertEquals(0, openCount2.get())

        // Rotation / background while viewing imported snapshot performs zero writes and preserves imported frame
        val beforeBytes = File(snapRoot, "floor_a.wbmap.enc").readBytes()
        repo2.onConfigurationChanged()
        repo2.onLifecycleBackground()
        assertArrayEquals(beforeBytes, File(snapRoot, "floor_a.wbmap.enc").readBytes())
        assertEquals(LocalMapProvenance.IMPORTED_OFFLINE_SNAPSHOT, repo2.state.value.mapProvenance)

        // SAF gate remains explicitly unavailable
        assertTrue(repo2.safExportStatus().reason.contains("SAF", ignoreCase = true))

        // Render UI controls and verify consent + clear imported interaction
        composeRule.setContent {
            MapScreen(
                viewModel = vm,
                onNavigateBack = {}
            )
        }
        composeRule.onNodeWithTag("local_saved_snapshots_card").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("local_saf_unavailable_notice").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("btn_save_snapshot").assertIsNotEnabled()

        // Direct sequential load of larger snapshot ("floor_b", 8x8) after "floor_a" (4x4) without clearing
        val genBefore = ui.currentSnapshot!!.frameGeneration
        vm.onLoadSavedSnapshot("floor_b")
        scheduler.runCurrent()
        composeRule.waitForIdle()
        val uiAfterB = vm.uiState.value
        assertEquals("floor_b", uiAfterB.importedSnapshotId)
        assertEquals(8, uiAfterB.currentSnapshot!!.width)
        assertEquals(8, uiAfterB.currentSnapshot!!.height)
        assertTrue(
            "Sequential imported snapshot load must advance frameGeneration ($genBefore -> ${uiAfterB.currentSnapshot!!.frameGeneration})",
            uiAfterB.currentSnapshot!!.frameGeneration > genBefore
        )
        assertArrayEquals(pixelsB, uiAfterB.currentSnapshot!!.copyPixels())
        composeRule.onNodeWithTag("map_canvas").performScrollTo().assertIsDisplayed()

        composeRule.onNodeWithTag("btn_clear_imported_snapshot").performScrollTo().performClick()
        scheduler.runCurrent()
        composeRule.waitForIdle()
        assertEquals(LocalMapProvenance.STREAM_SOURCE, repo2.state.value.mapProvenance)
        assertNull(repo2.state.value.currentSnapshot)

        composeRule.onNodeWithTag("input_saved_snapshot_id").performScrollTo().performTextInput("after_clear")
        composeRule.onNodeWithTag("checkbox_save_snapshot_consent").performScrollTo().performClick()
        scheduler.runCurrent()
        composeRule.waitForIdle()
        // Without an active raster, save button stays disabled even with consent
        composeRule.onNodeWithTag("btn_save_snapshot").assertIsNotEnabled()
        repo2.close()
    }
}
