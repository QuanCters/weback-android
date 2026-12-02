package com.weback.robot.app.local.storage

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.util.zip.DataFormatException
import java.util.zip.Deflater
import java.util.zip.Inflater

/**
 * Source provenance tag encoded into `WBMAP v1` byte offset `7`.
 */
enum class WbmapProvenance(val code: Byte) {
    LIVE_LAN_READ_ONLY(1),
    SYNTHETIC_REPLAY(2),
    IMPORTED_OFFLINE_SNAPSHOT(3);

    companion object {
        fun fromCode(code: Byte): WbmapProvenance? = entries.firstOrNull { it.code == code }
    }
}

/**
 * Compression strategy requested on `WBMAP v1` encoding.
 */
enum class WbmapCompressionMode {
    AUTO,
    RAW_ONLY,
    DEFLATE_ONLY
}

/**
 * Bounded offline grayscale raster document represented in `WBMAP v1` (`[1, 2048]`, `<= 4,194,304` px).
 *
 * Distinct from [com.weback.robot.domain.map.RasterSnapshot], which remains frozen at `<= 1024x1024`
 * for live HOSLAM transport and canvas rendering (`OBS001BaselineImmutabilityTest`).
 */
class WbmapSnapshot(
    val width: Int,
    val height: Int,
    pixels: ByteArray,
    val provenance: WbmapProvenance,
    val capturedEpochMs: Long
) {
    private val pixelData: ByteArray = pixels.copyOf()

    val pixelCount: Int
        get() = pixelData.size

    private val decodedSha256Bytes: ByteArray by lazy {
        MessageDigest.getInstance("SHA-256").digest(pixelData)
    }

    fun copyDecodedSha256Bytes(): ByteArray = decodedSha256Bytes.copyOf()

    val decodedSha256Hex: String by lazy {
        decodedSha256Bytes.joinToString("") { "%02x".format(it) }
    }

    init {
        require(width in WbmapCodec.MIN_DIMENSION..WbmapCodec.MAX_DIMENSION) {
            "width must be in ${WbmapCodec.MIN_DIMENSION}..${WbmapCodec.MAX_DIMENSION}, got $width"
        }
        require(height in WbmapCodec.MIN_DIMENSION..WbmapCodec.MAX_DIMENSION) {
            "height must be in ${WbmapCodec.MIN_DIMENSION}..${WbmapCodec.MAX_DIMENSION}, got $height"
        }
        val expected = width.toLong() * height.toLong()
        require(expected <= WbmapCodec.MAX_PIXEL_COUNT) {
            "pixel count $expected exceeds ${WbmapCodec.MAX_PIXEL_COUNT}"
        }
        require(pixelData.size.toLong() == expected) {
            "pixel byte length (${pixelData.size}) must equal $expected"
        }
    }

    fun copyPixels(): ByteArray = pixelData.copyOf()

    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is WbmapSnapshot) return false
        return width == other.width &&
            height == other.height &&
            provenance == other.provenance &&
            capturedEpochMs == other.capturedEpochMs &&
            pixelData.contentEquals(other.pixelData)
    }

    override fun hashCode(): Int {
        var result = width
        result = 31 * result + height
        result = 31 * result + provenance.hashCode()
        result = 31 * result + capturedEpochMs.hashCode()
        result = 31 * result + pixelData.contentHashCode()
        return result
    }

    override fun toString(): String =
        "WbmapSnapshot(width=$width, height=$height, provenance=$provenance, capturedEpochMs=$capturedEpochMs)"
}

sealed interface WbmapEncodeResult {
    data class Encoded(
        val bytes: ByteArray,
        val compressedWithDeflate: Boolean,
        val decodedSha256Hex: String
    ) : WbmapEncodeResult {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is Encoded) return false
            return compressedWithDeflate == other.compressedWithDeflate &&
                decodedSha256Hex == other.decodedSha256Hex &&
                bytes.contentEquals(other.bytes)
        }

        override fun hashCode(): Int {
            var result = bytes.contentHashCode()
            result = 31 * result + compressedWithDeflate.hashCode()
            result = 31 * result + decodedSha256Hex.hashCode()
            return result
        }
    }

    data class LimitExceeded(
        val width: Int,
        val height: Int,
        val encodedBytes: Int
    ) : WbmapEncodeResult
}

sealed interface WbmapDecodeResult {
    data class Decoded(
        val snapshot: WbmapSnapshot,
        val compressedWithDeflate: Boolean
    ) : WbmapDecodeResult

    data class LimitExceeded(val encodedBytes: Int) : WbmapDecodeResult

    data class CorruptOrUnsupportedFormat(val reason: String) : WbmapDecodeResult
}

/**
 * Pure, memory-only `WBMAP v1` little-endian binary codec enforcing `[1, 2048]`, `<= 4,194,304` pixels,
 * raw RFC 1951 DEFLATE compression (`nowrap = true`), `<= 2 MiB` encoded byte limit, zip-bomb output
 * limit, and SHA-256 decoded raster integrity check (integrity only, not source authenticity).
 */
object WbmapCodec {
    val MAGIC: ByteArray = byteArrayOf('W'.code.toByte(), 'B'.code.toByte(), 'M'.code.toByte(), 'A'.code.toByte(), 'P'.code.toByte())
    const val VERSION_V1: Byte = 1
    const val HEADER_BYTES: Int = 60
    const val MIN_DIMENSION: Int = 1
    const val MAX_DIMENSION: Int = 2048
    const val MAX_PIXEL_COUNT: Long = 4_194_304L
    const val MAX_ENCODED_BYTES: Int = 2_097_152
    const val MAX_PAYLOAD_BYTES: Int = MAX_ENCODED_BYTES - HEADER_BYTES

    const val COMPRESSION_RAW: Byte = 0
    const val COMPRESSION_DEFLATE: Byte = 1

    private const val INFLATE_CHUNK_BYTES: Int = 8192

    fun encode(
        snapshot: WbmapSnapshot,
        compressionMode: WbmapCompressionMode = WbmapCompressionMode.AUTO
    ): WbmapEncodeResult {
        val rawPixels = snapshot.copyPixels()
        val chosenRaw: Boolean
        val payload: ByteArray
        when (compressionMode) {
            WbmapCompressionMode.RAW_ONLY -> {
                if (rawPixels.size > MAX_PAYLOAD_BYTES) {
                    return WbmapEncodeResult.LimitExceeded(snapshot.width, snapshot.height, HEADER_BYTES + rawPixels.size)
                }
                chosenRaw = true
                payload = rawPixels
            }
            WbmapCompressionMode.DEFLATE_ONLY -> {
                val compressed = compressRawDeflate(rawPixels)
                    ?: return WbmapEncodeResult.LimitExceeded(snapshot.width, snapshot.height, MAX_ENCODED_BYTES + 1)
                chosenRaw = false
                payload = compressed
            }
            WbmapCompressionMode.AUTO -> {
                val compressed = compressRawDeflate(rawPixels)
                if (compressed != null && compressed.size < rawPixels.size) {
                    chosenRaw = false
                    payload = compressed
                } else if (rawPixels.size <= MAX_PAYLOAD_BYTES) {
                    chosenRaw = true
                    payload = rawPixels
                } else {
                    return WbmapEncodeResult.LimitExceeded(
                        snapshot.width,
                        snapshot.height,
                        HEADER_BYTES + (compressed?.size ?: rawPixels.size)
                    )
                }
            }
        }

        val totalSize = HEADER_BYTES + payload.size
        if (totalSize > MAX_ENCODED_BYTES) {
            return WbmapEncodeResult.LimitExceeded(snapshot.width, snapshot.height, totalSize)
        }

        val buffer = ByteBuffer.allocate(totalSize).order(ByteOrder.LITTLE_ENDIAN)
        buffer.put(MAGIC)
        buffer.put(VERSION_V1)
        buffer.put(if (chosenRaw) COMPRESSION_RAW else COMPRESSION_DEFLATE)
        buffer.put(snapshot.provenance.code)
        buffer.putInt(snapshot.width)
        buffer.putInt(snapshot.height)
        buffer.putLong(snapshot.capturedEpochMs)
        buffer.putInt(payload.size)
        buffer.put(snapshot.copyDecodedSha256Bytes())
        buffer.put(payload)

        return WbmapEncodeResult.Encoded(
            bytes = buffer.array(),
            compressedWithDeflate = !chosenRaw,
            decodedSha256Hex = snapshot.decodedSha256Hex
        )
    }

    fun decode(bytes: ByteArray): WbmapDecodeResult {
        if (bytes.size > MAX_ENCODED_BYTES) {
            return WbmapDecodeResult.LimitExceeded(bytes.size)
        }
        if (bytes.size < HEADER_BYTES) {
            return WbmapDecodeResult.CorruptOrUnsupportedFormat("HEADER_TOO_SHORT")
        }
        for (i in MAGIC.indices) {
            if (bytes[i] != MAGIC[i]) {
                return WbmapDecodeResult.CorruptOrUnsupportedFormat("INVALID_MAGIC")
            }
        }
        val version = bytes[5]
        if (version != VERSION_V1) {
            return WbmapDecodeResult.CorruptOrUnsupportedFormat("UNSUPPORTED_VERSION")
        }
        val compression = bytes[6]
        if (compression != COMPRESSION_RAW && compression != COMPRESSION_DEFLATE) {
            return WbmapDecodeResult.CorruptOrUnsupportedFormat("UNSUPPORTED_COMPRESSION")
        }
        val provenance = WbmapProvenance.fromCode(bytes[7])
            ?: return WbmapDecodeResult.CorruptOrUnsupportedFormat("UNSUPPORTED_PROVENANCE")

        val header = ByteBuffer.wrap(bytes, 8, HEADER_BYTES - 8).order(ByteOrder.LITTLE_ENDIAN)
        val width = header.int
        val height = header.int
        val capturedEpochMs = header.long
        val payloadByteLen = header.int.toLong() and 0xFFFF_FFFFL
        val expectedDigest = ByteArray(32)
        header.get(expectedDigest)

        if (width !in MIN_DIMENSION..MAX_DIMENSION || height !in MIN_DIMENSION..MAX_DIMENSION) {
            return WbmapDecodeResult.CorruptOrUnsupportedFormat("INVALID_DIMENSIONS")
        }
        val expectedPixelsLong = width.toLong() * height.toLong()
        if (expectedPixelsLong > MAX_PIXEL_COUNT) {
            return WbmapDecodeResult.CorruptOrUnsupportedFormat("PIXEL_COUNT_EXCEEDS_MAX")
        }
        if (bytes.size.toLong() != HEADER_BYTES.toLong() + payloadByteLen) {
            return WbmapDecodeResult.CorruptOrUnsupportedFormat("PAYLOAD_LENGTH_MISMATCH")
        }

        val expectedPixels = expectedPixelsLong.toInt()
        val payloadLenInt = payloadByteLen.toInt()
        val decodedPixels: ByteArray = if (compression == COMPRESSION_RAW) {
            if (payloadByteLen != expectedPixelsLong) {
                return WbmapDecodeResult.CorruptOrUnsupportedFormat("RAW_PAYLOAD_SIZE_MISMATCH")
            }
            bytes.copyOfRange(HEADER_BYTES, HEADER_BYTES + payloadLenInt)
        } else {
            inflateBounded(bytes, HEADER_BYTES, payloadLenInt, expectedPixels)
                ?: return WbmapDecodeResult.CorruptOrUnsupportedFormat("INVALID_DEFLATE_OR_ZIP_BOMB")
        }

        val actualDigest = MessageDigest.getInstance("SHA-256").digest(decodedPixels)
        if (!actualDigest.contentEquals(expectedDigest)) {
            return WbmapDecodeResult.CorruptOrUnsupportedFormat("SHA256_MISMATCH")
        }

        return WbmapDecodeResult.Decoded(
            snapshot = WbmapSnapshot(
                width = width,
                height = height,
                pixels = decodedPixels,
                provenance = provenance,
                capturedEpochMs = capturedEpochMs
            ),
            compressedWithDeflate = (compression == COMPRESSION_DEFLATE)
        )
    }

    private fun compressRawDeflate(input: ByteArray): ByteArray? {
        val deflater = Deflater(Deflater.DEFAULT_COMPRESSION, true)
        return try {
            deflater.setInput(input)
            deflater.finish()
            val out = ByteArrayOutputStream(minOf(input.size, MAX_PAYLOAD_BYTES))
            val chunk = ByteArray(INFLATE_CHUNK_BYTES)
            while (!deflater.finished()) {
                val count = deflater.deflate(chunk)
                if (count == 0) {
                    if (deflater.needsInput()) break
                } else {
                    if (out.size() + count > MAX_PAYLOAD_BYTES) {
                        return null
                    }
                    out.write(chunk, 0, count)
                }
            }
            out.toByteArray()
        } finally {
            deflater.end()
        }
    }

    private fun inflateBounded(
        source: ByteArray,
        offset: Int,
        length: Int,
        expectedOutputBytes: Int
    ): ByteArray? {
        val inflater = Inflater(true)
        return try {
            inflater.setInput(source, offset, length)
            val output = ByteArray(expectedOutputBytes)
            var totalWritten = 0
            val probe = ByteArray(1)
            while (!inflater.finished()) {
                val remaining = expectedOutputBytes - totalWritten
                val written = if (remaining > 0) {
                    inflater.inflate(output, totalWritten, remaining)
                } else {
                    // Reject immediately if compressed stream attempts to emit beyond width * height.
                    val overflow = inflater.inflate(probe, 0, 1)
                    if (overflow > 0) return null
                    0
                }
                if (written > 0) {
                    totalWritten += written
                } else if (!inflater.finished()) {
                    if (inflater.needsInput() || inflater.needsDictionary()) {
                        return null
                    }
                }
            }
            if (totalWritten != expectedOutputBytes || inflater.bytesRead != length.toLong()) {
                return null
            }
            output
        } catch (_: DataFormatException) {
            null
        } finally {
            inflater.end()
        }
    }
}
