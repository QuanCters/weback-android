package com.weback.robot.app.local.storage

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.SecureRandom
import java.util.zip.Deflater
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WbmapFormatTest {

    @Test
    fun roundTripsRawAndDeflateWithExact60ByteLittleEndianHeader() {
        val pixels = ByteArray(128) { i -> (i % 7).toByte() }
        val snap = WbmapSnapshot(
            width = 16,
            height = 8,
            pixels = pixels,
            provenance = WbmapProvenance.LIVE_LAN_READ_ONLY,
            capturedEpochMs = 1_700_000_123_456L
        )

        val encodedDeflate = WbmapCodec.encode(snap, WbmapCompressionMode.DEFLATE_ONLY)
        assertTrue(encodedDeflate is WbmapEncodeResult.Encoded)
        encodedDeflate as WbmapEncodeResult.Encoded
        assertTrue(encodedDeflate.compressedWithDeflate)

        val header = ByteBuffer.wrap(encodedDeflate.bytes, 0, WbmapCodec.HEADER_BYTES).order(ByteOrder.LITTLE_ENDIAN)
        val magic = ByteArray(5)
        header.get(magic)
        assertArrayEquals("WBMAP".encodeToByteArray(), magic)
        assertEquals(1.toByte(), header.get())
        assertEquals(WbmapCodec.COMPRESSION_DEFLATE, header.get())
        assertEquals(WbmapProvenance.LIVE_LAN_READ_ONLY.code, header.get())
        assertEquals(16, header.int)
        assertEquals(8, header.int)
        assertEquals(1_700_000_123_456L, header.long)
        assertEquals(encodedDeflate.bytes.size - WbmapCodec.HEADER_BYTES, header.int)

        val decoded = WbmapCodec.decode(encodedDeflate.bytes)
        assertTrue(decoded is WbmapDecodeResult.Decoded)
        decoded as WbmapDecodeResult.Decoded
        assertEquals(snap, decoded.snapshot)
        assertTrue(decoded.compressedWithDeflate)

        val encodedRaw = WbmapCodec.encode(snap, WbmapCompressionMode.RAW_ONLY)
        assertTrue(encodedRaw is WbmapEncodeResult.Encoded)
        encodedRaw as WbmapEncodeResult.Encoded
        assertFalse(encodedRaw.compressedWithDeflate)
        val decodedRaw = WbmapCodec.decode(encodedRaw.bytes) as WbmapDecodeResult.Decoded
        assertEquals(snap, decodedRaw.snapshot)
        assertFalse(decodedRaw.compressedWithDeflate)
    }

    @Test
    fun acceptsCompressible2048x2048AndRejectsIncompressibleNoiseExceeding2MiB() {
        val compressiblePixels = ByteArray(2048 * 2048) { idx -> ((idx / 64) and 0x0F).toByte() }
        val maxSnap = WbmapSnapshot(
            width = 2048,
            height = 2048,
            pixels = compressiblePixels,
            provenance = WbmapProvenance.SYNTHETIC_REPLAY,
            capturedEpochMs = 42L
        )
        val encoded = WbmapCodec.encode(maxSnap, WbmapCompressionMode.AUTO)
        assertTrue("Compressible 2048x2048 must encode within 2 MiB", encoded is WbmapEncodeResult.Encoded)
        encoded as WbmapEncodeResult.Encoded
        assertTrue(encoded.bytes.size <= WbmapCodec.MAX_ENCODED_BYTES)
        val decoded = WbmapCodec.decode(encoded.bytes)
        assertTrue(decoded is WbmapDecodeResult.Decoded)
        assertEquals(maxSnap, (decoded as WbmapDecodeResult.Decoded).snapshot)

        val random = SecureRandom()
        val noise = ByteArray(2048 * 2048)
        random.nextBytes(noise)
        val noiseSnap = WbmapSnapshot(
            width = 2048,
            height = 2048,
            pixels = noise,
            provenance = WbmapProvenance.IMPORTED_OFFLINE_SNAPSHOT,
            capturedEpochMs = 99L
        )
        val noiseResult = WbmapCodec.encode(noiseSnap, WbmapCompressionMode.AUTO)
        assertTrue("Incompressible 2048x2048 (>2 MiB) must fail cleanly with LimitExceeded", noiseResult is WbmapEncodeResult.LimitExceeded)
    }

    @Test
    fun rejectsInvalidDimensionsCorruptHeadersZipBombAndOverLimitDecode() {
        val badDims = listOf(0 to 10, 10 to 0, 2049 to 1, 1 to 2049)
        for ((w, h) in badDims) {
            var threw = false
            try {
                WbmapSnapshot(w, h, ByteArray(1), WbmapProvenance.LIVE_LAN_READ_ONLY, 1L)
            } catch (_: IllegalArgumentException) {
                threw = true
            }
            assertTrue("Expected dimension rejection for $w x $h", threw)
        }

        val valid = (WbmapCodec.encode(
            WbmapSnapshot(4, 4, ByteArray(16) { it.toByte() }, WbmapProvenance.LIVE_LAN_READ_ONLY, 10L)
        ) as WbmapEncodeResult.Encoded).bytes

        // Trailing extra byte
        val withTrailing = valid + byteArrayOf(0x00)
        assertEquals(
            WbmapDecodeResult.CorruptOrUnsupportedFormat("PAYLOAD_LENGTH_MISMATCH"),
            WbmapCodec.decode(withTrailing)
        )

        // Bad provenance code (9)
        val badProv = valid.copyOf().apply { this[7] = 9 }
        assertEquals(
            WbmapDecodeResult.CorruptOrUnsupportedFormat("UNSUPPORTED_PROVENANCE"),
            WbmapCodec.decode(badProv)
        )

        // SHA-256 mismatch
        val badHash = valid.copyOf().apply { this[30] = (this[30].toInt() xor 0xFF).toByte() }
        assertEquals(
            WbmapDecodeResult.CorruptOrUnsupportedFormat("SHA256_MISMATCH"),
            WbmapCodec.decode(badHash)
        )

        // Over 2 MiB raw buffer decode rejected
        assertTrue(WbmapCodec.decode(ByteArray(WbmapCodec.MAX_ENCODED_BYTES + 1)) is WbmapDecodeResult.LimitExceeded)

        // Zip bomb: header declares 2x2 (4 bytes), compressed RFC 1951 payload inflates to 4096 bytes
        val bombPlain = ByteArray(4096) { 0x55 }
        val deflater = Deflater(Deflater.BEST_COMPRESSION, true)
        deflater.setInput(bombPlain)
        deflater.finish()
        val buf = ByteArray(1024)
        val compLen = deflater.deflate(buf)
        deflater.end()
        val bombPayload = buf.copyOfRange(0, compLen)
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(ByteArray(4))
        val bombFrame = ByteBuffer.allocate(WbmapCodec.HEADER_BYTES + bombPayload.size).order(ByteOrder.LITTLE_ENDIAN)
        bombFrame.put(WbmapCodec.MAGIC)
        bombFrame.put(WbmapCodec.VERSION_V1)
        bombFrame.put(WbmapCodec.COMPRESSION_DEFLATE)
        bombFrame.put(WbmapProvenance.LIVE_LAN_READ_ONLY.code)
        bombFrame.putInt(2)
        bombFrame.putInt(2)
        bombFrame.putLong(1L)
        bombFrame.putInt(bombPayload.size)
        bombFrame.put(digest)
        bombFrame.put(bombPayload)
        assertEquals(
            WbmapDecodeResult.CorruptOrUnsupportedFormat("INVALID_DEFLATE_OR_ZIP_BOMB"),
            WbmapCodec.decode(bombFrame.array())
        )
    }
}
