package com.weback.robot.app.local.storage

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyPermanentlyInvalidatedException
import android.security.keystore.KeyProperties
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.UnrecoverableKeyException
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

data class StoredSnapshotMetadata(
    val snapshotId: String,
    val width: Int,
    val height: Int,
    val provenance: WbmapProvenance,
    val capturedEpochMs: Long,
    val encodedBytes: Int
)

sealed interface LocalSnapshotSaveResult {
    data class Saved(val snapshotId: String, val bytesWritten: Int) : LocalSnapshotSaveResult
    data object ConsentRequired : LocalSnapshotSaveResult
    data object InvalidSnapshotId : LocalSnapshotSaveResult
    data object NoActiveSnapshot : LocalSnapshotSaveResult
    data class LimitExceeded(val width: Int, val height: Int, val encodedBytes: Int) : LocalSnapshotSaveResult
    data object KeyInvalidatedOrMissing : LocalSnapshotSaveResult
    data class PartialWriteRollbackFailed(val causeCategory: String) : LocalSnapshotSaveResult
    data class IoFailure(val causeCategory: String) : LocalSnapshotSaveResult
}

sealed interface LocalSnapshotLoadResult {
    data class Loaded(val snapshot: WbmapSnapshot) : LocalSnapshotLoadResult
    data object NotFound : LocalSnapshotLoadResult
    data object InvalidSnapshotId : LocalSnapshotLoadResult
    data class LimitExceeded(val fileBytes: Long) : LocalSnapshotLoadResult
    data object KeyInvalidatedOrMissing : LocalSnapshotLoadResult
    data class CorruptOrUnsupportedFormat(val reason: String) : LocalSnapshotLoadResult
    data class ViewerRasterLimitExceeded(
        val width: Int,
        val height: Int,
        val maxDimension: Int,
        val maxPixelCount: Int
    ) : LocalSnapshotLoadResult
    data class IoFailure(val causeCategory: String) : LocalSnapshotLoadResult
}

sealed interface LocalSnapshotListResult {
    data class Loaded(
        val items: List<StoredSnapshotMetadata>,
        val corruptIds: List<String>
    ) : LocalSnapshotListResult

    data class IoFailure(val causeCategory: String) : LocalSnapshotListResult
}

sealed interface LocalSnapshotDeleteResult {
    data class Deleted(val snapshotId: String) : LocalSnapshotDeleteResult
    data object NotFound : LocalSnapshotDeleteResult
    data object InvalidSnapshotId : LocalSnapshotDeleteResult
    data class DeleteFailed(
        val fileDeleted: Boolean,
        val keyCleanupSucceeded: Boolean
    ) : LocalSnapshotDeleteResult
}

data class SafLocalOnlyUnavailable(
    val reason: String = "SAF export/import disabled: external document providers cannot cryptographically guarantee local-only containment."
)

sealed interface AeadEncryptOutcome {
    data class Success(val iv: ByteArray, val ciphertextWithTag: ByteArray) : AeadEncryptOutcome
    data object KeyInvalidatedOrMissing : AeadEncryptOutcome
    data class IoFailure(val causeCategory: String) : AeadEncryptOutcome
}

sealed interface AeadDecryptOutcome {
    data class Success(val plaintext: ByteArray) : AeadDecryptOutcome
    data object KeyInvalidatedOrMissing : AeadDecryptOutcome
    data object AuthenticationFailed : AeadDecryptOutcome
    data class IoFailure(val causeCategory: String) : AeadDecryptOutcome
}

interface SnapshotAeadProvider {
    fun encrypt(alias: String, aad: ByteArray, plaintext: ByteArray, allowCreateKey: Boolean): AeadEncryptOutcome
    fun decrypt(alias: String, aad: ByteArray, iv: ByteArray, ciphertextWithTag: ByteArray): AeadDecryptOutcome
    fun deleteKey(alias: String): Boolean
    fun hasKey(alias: String): Boolean
}

interface LocalSnapshotStore {
    fun save(snapshotId: String, snapshot: WbmapSnapshot, userConsentedSave: Boolean): LocalSnapshotSaveResult
    fun load(snapshotId: String): LocalSnapshotLoadResult
    fun list(): LocalSnapshotListResult
    fun delete(snapshotId: String): LocalSnapshotDeleteResult
    fun safAvailability(): SafLocalOnlyUnavailable = SafLocalOnlyUnavailable()
}

/**
 * Non-exportable AndroidKeyStore AES-256-GCM provider enforcing 12-byte random IV and 128-bit auth tag.
 */
class AndroidKeystoreSnapshotAeadProvider(
    private val keystoreName: String = ANDROID_KEYSTORE
) : SnapshotAeadProvider {

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val AES_GCM_TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val KEY_BITS = 256
    }

    override fun hasKey(alias: String): Boolean = try {
        loadKeyStore().containsAlias(alias)
    } catch (_: GeneralSecurityException) {
        false
    } catch (_: IOException) {
        false
    }

    override fun encrypt(
        alias: String,
        aad: ByteArray,
        plaintext: ByteArray,
        allowCreateKey: Boolean
    ): AeadEncryptOutcome {
        return try {
            val ks = loadKeyStore()
            val secretKey = if (ks.containsAlias(alias)) {
                (ks.getKey(alias, null) as? SecretKey) ?: return AeadEncryptOutcome.KeyInvalidatedOrMissing
            } else {
                if (!allowCreateKey) return AeadEncryptOutcome.KeyInvalidatedOrMissing
                generateAesGcmKey(alias)
            }
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, secretKey)
            cipher.updateAAD(aad)
            val encrypted = cipher.doFinal(plaintext)
            val iv = cipher.iv ?: return AeadEncryptOutcome.IoFailure("MISSING_CIPHER_IV")
            if (iv.size != FileLocalSnapshotStore.GCM_IV_BYTES) {
                return AeadEncryptOutcome.IoFailure("UNEXPECTED_IV_LENGTH")
            }
            AeadEncryptOutcome.Success(iv = iv, ciphertextWithTag = encrypted)
        } catch (_: KeyPermanentlyInvalidatedException) {
            AeadEncryptOutcome.KeyInvalidatedOrMissing
        } catch (_: UnrecoverableKeyException) {
            AeadEncryptOutcome.KeyInvalidatedOrMissing
        } catch (_: GeneralSecurityException) {
            AeadEncryptOutcome.IoFailure("KEYSTORE_CRYPTO_FAILURE")
        } catch (_: IOException) {
            AeadEncryptOutcome.IoFailure("KEYSTORE_IO_FAILURE")
        }
    }

    override fun decrypt(
        alias: String,
        aad: ByteArray,
        iv: ByteArray,
        ciphertextWithTag: ByteArray
    ): AeadDecryptOutcome {
        return try {
            val ks = loadKeyStore()
            if (!ks.containsAlias(alias)) return AeadDecryptOutcome.KeyInvalidatedOrMissing
            val secretKey = (ks.getKey(alias, null) as? SecretKey) ?: return AeadDecryptOutcome.KeyInvalidatedOrMissing
            val cipher = Cipher.getInstance(AES_GCM_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(aad)
            val plain = cipher.doFinal(ciphertextWithTag)
            AeadDecryptOutcome.Success(plain)
        } catch (_: KeyPermanentlyInvalidatedException) {
            AeadDecryptOutcome.KeyInvalidatedOrMissing
        } catch (_: UnrecoverableKeyException) {
            AeadDecryptOutcome.KeyInvalidatedOrMissing
        } catch (_: AEADBadTagException) {
            AeadDecryptOutcome.AuthenticationFailed
        } catch (_: GeneralSecurityException) {
            AeadDecryptOutcome.IoFailure("KEYSTORE_CRYPTO_FAILURE")
        } catch (_: IOException) {
            AeadDecryptOutcome.IoFailure("KEYSTORE_IO_FAILURE")
        }
    }

    override fun deleteKey(alias: String): Boolean = try {
        val ks = loadKeyStore()
        if (ks.containsAlias(alias)) {
            ks.deleteEntry(alias)
        }
        true
    } catch (_: GeneralSecurityException) {
        false
    } catch (_: IOException) {
        false
    }

    private fun loadKeyStore(): KeyStore = KeyStore.getInstance(keystoreName).apply { load(null) }

    private fun generateAesGcmKey(alias: String): SecretKey {
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, keystoreName)
        val spec = KeyGenParameterSpec.Builder(
            alias,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(KEY_BITS)
            .build()
        generator.init(spec)
        return generator.generateKey()
    }
}

/**
 * App-private ciphertext-only `WBMAP v1` snapshot repository using lazy directory creation (`mkdirs()`
 * occurs exclusively on explicitly consented saves so default observation creates zero files).
 */
class FileLocalSnapshotStore(
    private val directoryProvider: () -> File,
    private val aeadProvider: SnapshotAeadProvider,
    private val atomicFileWriter: (tmpFile: File, targetFile: File, bytes: ByteArray) -> Unit = ::writeAndPromoteEncryptedFile
) : LocalSnapshotStore {

    companion object {
        val SNAPSHOT_ID_REGEX: Regex = Regex("^[A-Za-z0-9_-]{1,64}$")
        const val ENVELOPE_VERSION: Byte = 1
        const val GCM_IV_BYTES: Int = 12
        const val GCM_TAG_BYTES: Int = 16
        const val ENVELOPE_OVERHEAD_BYTES: Int = 1 + GCM_IV_BYTES + GCM_TAG_BYTES
        const val MIN_ENVELOPE_BYTES: Int = 1 + GCM_IV_BYTES + WbmapCodec.HEADER_BYTES + GCM_TAG_BYTES
        const val MAX_ENVELOPE_BYTES: Long = 1L + GCM_IV_BYTES + WbmapCodec.MAX_ENCODED_BYTES + GCM_TAG_BYTES
        const val FILE_SUFFIX: String = ".wbmap.enc"
        const val TMP_SUFFIX: String = ".wbmap.enc.tmp"
        const val KEY_ALIAS_PREFIX: String = "weback_wbmap_v1_"

        fun buildKeyAlias(snapshotId: String): String = "$KEY_ALIAS_PREFIX$snapshotId"

        fun buildAad(snapshotId: String, alias: String): ByteArray =
            "WBMAP-ENC-V1|1|$snapshotId|$alias".toByteArray(StandardCharsets.UTF_8)

        internal fun writeAndPromoteEncryptedFile(tmpFile: File, targetFile: File, bytes: ByteArray) {
            FileOutputStream(tmpFile).use { stream ->
                stream.write(bytes)
                stream.flush()
                stream.fd.sync()
            }
            try {
                Files.move(
                    tmpFile.toPath(),
                    targetFile.toPath(),
                    StandardCopyOption.ATOMIC_MOVE,
                    StandardCopyOption.REPLACE_EXISTING
                )
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(
                    tmpFile.toPath(),
                    targetFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            }
        }
    }

    override fun save(snapshotId: String, snapshot: WbmapSnapshot, userConsentedSave: Boolean): LocalSnapshotSaveResult {
        if (!userConsentedSave) {
            return LocalSnapshotSaveResult.ConsentRequired
        }
        if (!SNAPSHOT_ID_REGEX.matches(snapshotId)) {
            return LocalSnapshotSaveResult.InvalidSnapshotId
        }
        val encoded = when (val encodeRes = WbmapCodec.encode(snapshot)) {
            is WbmapEncodeResult.Encoded -> encodeRes.bytes
            is WbmapEncodeResult.LimitExceeded -> {
                return LocalSnapshotSaveResult.LimitExceeded(encodeRes.width, encodeRes.height, encodeRes.encodedBytes)
            }
        }

        val dir = directoryProvider()
        val targetFile = File(dir, "$snapshotId$FILE_SUFFIX")
        val tmpFile = File(dir, "$snapshotId$TMP_SUFFIX")
        val alias = buildKeyAlias(snapshotId)

        // If an encrypted record already exists for snapshotId, missing key must fail honestly.
        val allowCreateKey = !targetFile.exists()
        val encOutcome = aeadProvider.encrypt(
            alias = alias,
            aad = buildAad(snapshotId, alias),
            plaintext = encoded,
            allowCreateKey = allowCreateKey
        )
        val (iv, ciphertext) = when (encOutcome) {
            is AeadEncryptOutcome.Success -> encOutcome.iv to encOutcome.ciphertextWithTag
            is AeadEncryptOutcome.KeyInvalidatedOrMissing -> return LocalSnapshotSaveResult.KeyInvalidatedOrMissing
            is AeadEncryptOutcome.IoFailure -> return LocalSnapshotSaveResult.IoFailure(encOutcome.causeCategory)
        }

        val envelope = ByteArray(1 + iv.size + ciphertext.size)
        envelope[0] = ENVELOPE_VERSION
        System.arraycopy(iv, 0, envelope, 1, iv.size)
        System.arraycopy(ciphertext, 0, envelope, 1 + iv.size, ciphertext.size)

        if (!dir.exists() && !dir.mkdirs() && !dir.exists()) {
            return LocalSnapshotSaveResult.IoFailure("DIRECTORY_CREATE_FAILED")
        }

        return try {
            atomicFileWriter(tmpFile, targetFile, envelope)
            LocalSnapshotSaveResult.Saved(snapshotId = snapshotId, bytesWritten = envelope.size)
        } catch (_: IOException) {
            val rollbackClean = !tmpFile.exists() || tmpFile.delete()
            if (!rollbackClean) {
                LocalSnapshotSaveResult.PartialWriteRollbackFailed("TMP_WRITE_AND_ROLLBACK_FAILED")
            } else {
                LocalSnapshotSaveResult.IoFailure("ENCRYPTED_WRITE_FAILED")
            }
        }
    }

    override fun load(snapshotId: String): LocalSnapshotLoadResult {
        if (!SNAPSHOT_ID_REGEX.matches(snapshotId)) {
            return LocalSnapshotLoadResult.InvalidSnapshotId
        }
        val targetFile = File(directoryProvider(), "$snapshotId$FILE_SUFFIX")
        if (!targetFile.exists()) {
            return LocalSnapshotLoadResult.NotFound
        }
        return readAndDecodeEnvelope(snapshotId, targetFile)
    }

    override fun list(): LocalSnapshotListResult {
        val dir = directoryProvider()
        if (!dir.exists()) {
            return LocalSnapshotListResult.Loaded(emptyList(), emptyList())
        }
        val files = dir.listFiles() ?: return LocalSnapshotListResult.IoFailure("LIST_DIRECTORY_FAILED")
        val items = mutableListOf<StoredSnapshotMetadata>()
        val corruptIds = mutableListOf<String>()
        for (file in files.sortedBy { it.name }) {
            if (!file.isFile || !file.name.endsWith(FILE_SUFFIX)) continue
            val candidateId = file.name.removeSuffix(FILE_SUFFIX)
            if (!SNAPSHOT_ID_REGEX.matches(candidateId)) continue
            when (val decoded = readAndDecodeEnvelope(candidateId, file)) {
                is LocalSnapshotLoadResult.Loaded -> {
                    val snap = decoded.snapshot
                    items.add(
                        StoredSnapshotMetadata(
                            snapshotId = candidateId,
                            width = snap.width,
                            height = snap.height,
                            provenance = snap.provenance,
                            capturedEpochMs = snap.capturedEpochMs,
                            encodedBytes = file.length().toInt()
                        )
                    )
                }
                else -> corruptIds.add(candidateId)
            }
        }
        return LocalSnapshotListResult.Loaded(items = items, corruptIds = corruptIds)
    }

    override fun delete(snapshotId: String): LocalSnapshotDeleteResult {
        if (!SNAPSHOT_ID_REGEX.matches(snapshotId)) {
            return LocalSnapshotDeleteResult.InvalidSnapshotId
        }
        val targetFile = File(directoryProvider(), "$snapshotId$FILE_SUFFIX")
        val alias = buildKeyAlias(snapshotId)
        val fileExisted = targetFile.exists()
        val keyExisted = aeadProvider.hasKey(alias)
        if (!fileExisted && !keyExisted) {
            return LocalSnapshotDeleteResult.NotFound
        }
        val fileDeleted = !fileExisted || targetFile.delete()
        val keyCleanupSucceeded = !keyExisted || aeadProvider.deleteKey(alias)
        return if (fileDeleted && keyCleanupSucceeded) {
            LocalSnapshotDeleteResult.Deleted(snapshotId)
        } else {
            LocalSnapshotDeleteResult.DeleteFailed(
                fileDeleted = fileDeleted,
                keyCleanupSucceeded = keyCleanupSucceeded
            )
        }
    }

    private fun readAndDecodeEnvelope(snapshotId: String, targetFile: File): LocalSnapshotLoadResult {
        val fileLen = targetFile.length()
        if (fileLen > MAX_ENVELOPE_BYTES) {
            return LocalSnapshotLoadResult.LimitExceeded(fileLen)
        }
        if (fileLen < MIN_ENVELOPE_BYTES) {
            return LocalSnapshotLoadResult.CorruptOrUnsupportedFormat("ENVELOPE_TOO_SHORT")
        }
        val rawBytes = try {
            targetFile.readBytes()
        } catch (_: IOException) {
            return LocalSnapshotLoadResult.IoFailure("READ_FAILED")
        }
        if (rawBytes.size < MIN_ENVELOPE_BYTES || rawBytes.size.toLong() > MAX_ENVELOPE_BYTES) {
            return LocalSnapshotLoadResult.CorruptOrUnsupportedFormat("ENVELOPE_SIZE_BOUNDS")
        }
        if (rawBytes[0] != ENVELOPE_VERSION) {
            return LocalSnapshotLoadResult.CorruptOrUnsupportedFormat("UNSUPPORTED_ENVELOPE_VERSION")
        }
        val iv = rawBytes.copyOfRange(1, 1 + GCM_IV_BYTES)
        val ciphertext = rawBytes.copyOfRange(1 + GCM_IV_BYTES, rawBytes.size)
        val alias = buildKeyAlias(snapshotId)
        val plain = when (val dec = aeadProvider.decrypt(alias, buildAad(snapshotId, alias), iv, ciphertext)) {
            is AeadDecryptOutcome.Success -> dec.plaintext
            is AeadDecryptOutcome.KeyInvalidatedOrMissing -> return LocalSnapshotLoadResult.KeyInvalidatedOrMissing
            is AeadDecryptOutcome.AuthenticationFailed -> return LocalSnapshotLoadResult.CorruptOrUnsupportedFormat("AEAD_AUTH_FAILED")
            is AeadDecryptOutcome.IoFailure -> return LocalSnapshotLoadResult.IoFailure(dec.causeCategory)
        }
        return when (val wbRes = WbmapCodec.decode(plain)) {
            is WbmapDecodeResult.Decoded -> LocalSnapshotLoadResult.Loaded(wbRes.snapshot)
            is WbmapDecodeResult.LimitExceeded -> LocalSnapshotLoadResult.LimitExceeded(wbRes.encodedBytes.toLong())
            is WbmapDecodeResult.CorruptOrUnsupportedFormat -> LocalSnapshotLoadResult.CorruptOrUnsupportedFormat(wbRes.reason)
        }
    }
}

fun AndroidLocalSnapshotStore(context: Context): LocalSnapshotStore {
    val rootProvider = {
        val baseDir = context.noBackupFilesDir ?: context.filesDir
        File(baseDir, "wbmap_snapshots")
    }
    return FileLocalSnapshotStore(
        directoryProvider = rootProvider,
        aeadProvider = AndroidKeystoreSnapshotAeadProvider()
    )
}
