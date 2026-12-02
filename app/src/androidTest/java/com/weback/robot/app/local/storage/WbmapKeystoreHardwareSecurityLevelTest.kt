package com.weback.robot.app.local.storage

import android.content.Context
import android.security.keystore.KeyInfo
import android.security.keystore.KeyProperties
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.nio.charset.StandardCharsets
import java.security.KeyStore
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory

/**
 * Physical-device instrumentation witness for WB-023 `FileLocalSnapshotStore` +
 * `AndroidKeystoreSnapshotAeadProvider` (`AES/GCM/NoPadding` 256-bit TEE/StrongBox hardware backing,
 * ciphertext tamper fail-closed `AEAD_AUTH_FAILED`, missing-key `KeyInvalidatedOrMissing`, and cleanup).
 * Strictly uses an isolated test directory and alias so user snapshot data is never touched.
 */
@RunWith(AndroidJUnit4::class)
class WbmapKeystoreHardwareSecurityLevelTest {

    @Test
    fun verifyWbmapAndroidKeystoreHardwareBackingTamperAndMissingKeyRecovery() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val isolatedDir = File(context.noBackupFilesDir, "androidtest_wbmap_snapshots")
        isolatedDir.deleteRecursively()

        val testSnapshotId = "androidtest_hw_wbmap_01"
        val keyAlias = FileLocalSnapshotStore.buildKeyAlias(testSnapshotId)
        val aeadProvider = AndroidKeystoreSnapshotAeadProvider()
        aeadProvider.deleteKey(keyAlias)

        val store = FileLocalSnapshotStore(
            directoryProvider = { isolatedDir },
            aeadProvider = aeadProvider
        )
        val encFile = File(isolatedDir, "$testSnapshotId${FileLocalSnapshotStore.FILE_SUFFIX}")
        val samplePixels = byteArrayOf(0x00, 0x7F.toByte(), 0xFF.toByte(), 0x40)
        val snapshot = WbmapSnapshot(
            width = 2,
            height = 2,
            pixels = samplePixels,
            provenance = WbmapProvenance.SYNTHETIC_REPLAY,
            capturedEpochMs = 1_700_000_000_000L
        )

        try {
            // 1. Lazy empty directory before explicit save
            val emptyList = store.list() as LocalSnapshotListResult.Loaded
            assertTrue(emptyList.items.isEmpty())
            assertFalse("Default listing must not create snapshot directory", isolatedDir.exists())

            // 2. Explicit save & ciphertext inspection
            val saveRes = store.save(testSnapshotId, snapshot, userConsentedSave = true)
            assertTrue(saveRes is LocalSnapshotSaveResult.Saved)
            assertTrue(encFile.exists())
            val rawEnc = encFile.readBytes()
            val rawStr = String(rawEnc, StandardCharsets.ISO_8859_1)
            assertFalse("Ciphertext file must not leak plaintext WBMAP magic", rawStr.contains("WBMAP"))

            // 3. Hardware Keystore verification
            val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
            assertTrue(ks.containsAlias(keyAlias))
            val key = ks.getKey(keyAlias, null) as SecretKey
            assertNull("AndroidKeyStore secret key bytes must be non-exportable", key.encoded)
            val factory = SecretKeyFactory.getInstance(key.algorithm, "AndroidKeyStore")
            val keyInfo = factory.getKeySpec(key, KeyInfo::class.java) as KeyInfo
            val validLevels = setOf(
                KeyProperties.SECURITY_LEVEL_TRUSTED_ENVIRONMENT,
                KeyProperties.SECURITY_LEVEL_STRONGBOX
            )
            assertTrue(
                "Expected TEE or StrongBox Keystore backing, got ${keyInfo.securityLevel}",
                keyInfo.securityLevel in validLevels
            )
            assertEquals(256, keyInfo.keySize)
            assertTrue(keyInfo.blockModes.contains(KeyProperties.BLOCK_MODE_GCM))
            assertTrue(keyInfo.encryptionPaddings.contains(KeyProperties.ENCRYPTION_PADDING_NONE))

            // 4. Roundtrip decrypt
            val loadOk = store.load(testSnapshotId) as LocalSnapshotLoadResult.Loaded
            assertEquals(snapshot, loadOk.snapshot)

            // 5. Ciphertext tamper -> AEAD_AUTH_FAILED
            val savedCiphertext = rawEnc.copyOf()
            rawEnc[rawEnc.lastIndex] = (rawEnc[rawEnc.lastIndex].toInt() xor 0xFF).toByte()
            encFile.writeBytes(rawEnc)
            val tamperRes = store.load(testSnapshotId)
            assertEquals(LocalSnapshotLoadResult.CorruptOrUnsupportedFormat("AEAD_AUTH_FAILED"), tamperRes)

            // 6. Missing Keystore key -> KeyInvalidatedOrMissing
            encFile.writeBytes(savedCiphertext)
            assertTrue(aeadProvider.deleteKey(keyAlias))
            assertEquals(LocalSnapshotLoadResult.KeyInvalidatedOrMissing, store.load(testSnapshotId))

            // 7. Delete & verify full cleanup
            val delRes = store.delete(testSnapshotId)
            assertTrue(delRes is LocalSnapshotDeleteResult.Deleted)
            assertFalse(encFile.exists())
            assertFalse(aeadProvider.hasKey(keyAlias))
        } finally {
            store.delete(testSnapshotId)
            aeadProvider.deleteKey(keyAlias)
            isolatedDir.deleteRecursively()
        }
    }
}
