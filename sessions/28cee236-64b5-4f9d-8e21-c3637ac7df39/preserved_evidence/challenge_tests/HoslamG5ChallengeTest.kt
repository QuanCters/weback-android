package com.weback.robot.review

import com.weback.robot.domain.map.HoslamFrameKind
import com.weback.robot.domain.map.LocalCodecError
import com.weback.robot.domain.map.RawHoslamFrame
import com.weback.robot.protocol.local.codec.HoslamFeedResult
import com.weback.robot.protocol.local.codec.HoslamFinishResult
import com.weback.robot.protocol.local.codec.HoslamStreamFramer
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * Independent G5 adversarial challenge suite authored outside the candidate tree.
 * Never references production byte utilities or candidate test fixture helpers.
 */
class HoslamG5ChallengeTest {

    private companion object {
        val MAGIC_MAP = byteArrayOf(0x68, 0x6F, 0x73, 0x6C, 0x6D, 0x61, 0x70, 0x00)
        val MAGIC_AUX = byteArrayOf(0x68, 0x6F, 0x73, 0x6C, 0x63, 0x61, 0x63, 0x00)
        val MAGIC_TRAJ = byteArrayOf(0x68, 0x6F, 0x73, 0x6C, 0x74, 0x72, 0x61, 0x6A)
        val BAD_MAGIC = byteArrayOf(0x62, 0x61, 0x64, 0x6D, 0x61, 0x67, 0x69, 0x01)
    }

    private fun encodeU32Le(value: Long): ByteArray = byteArrayOf(
        (value and 0xFFL).toByte(),
        ((value ushr 8) and 0xFFL).toByte(),
        ((value ushr 16) and 0xFFL).toByte(),
        ((value ushr 24) and 0xFFL).toByte()
    )

    private fun oracleChecksum(bytes: ByteArray, lengthWithoutChecksum: Int): Long {
        var acc = 0L
        for (i in 0 until lengthWithoutChecksum) {
            acc += (bytes[i].toInt() and 0xFF).toLong()
        }
        return acc and 0xFFFF_FFFFL
    }

    private fun makeOracleFrame(magic: ByteArray, body: ByteArray): ByteArray {
        val total = 12 + body.size + 4
        val out = ByteArray(total)
        System.arraycopy(magic, 0, out, 0, 8)
        System.arraycopy(encodeU32Le(total.toLong()), 0, out, 8, 4)
        System.arraycopy(body, 0, out, 12, body.size)
        val csum = oracleChecksum(out, total - 4)
        System.arraycopy(encodeU32Le(csum), 0, out, total - 4, 4)
        return out
    }

    private fun makeOracleHeader(magic: ByteArray, declaredLength: Long): ByteArray {
        val out = ByteArray(12)
        System.arraycopy(magic, 0, out, 0, 8)
        System.arraycopy(encodeU32Le(declaredLength), 0, out, 8, 4)
        return out
    }

    private fun loadFixture(name: String): ByteArray {
        val stream = HoslamG5ChallengeTest::class.java.classLoader
            ?.getResourceAsStream("hoslam/$name")
            ?: error("Missing fixture hoslam/$name")
        return stream.use { it.readBytes() }
    }

    @Test
    fun challenge01_validMinimumLengthEnvelopeAcrossAllThreeMagics() {
        // Hand-computed: "hoslmap\0"=756+16=772; "hoslcac\0"=733+16=749; "hosltraj"=871+16=887
        val minMap = byteArrayOf(
            0x68, 0x6F, 0x73, 0x6C, 0x6D, 0x61, 0x70, 0x00,
            0x10, 0x00, 0x00, 0x00,
            0x04, 0x03, 0x00, 0x00
        )
        val minAux = byteArrayOf(
            0x68, 0x6F, 0x73, 0x6C, 0x63, 0x61, 0x63, 0x00,
            0x10, 0x00, 0x00, 0x00,
            0xED.toByte(), 0x02, 0x00, 0x00
        )
        val minTraj = byteArrayOf(
            0x68, 0x6F, 0x73, 0x6C, 0x74, 0x72, 0x61, 0x6A,
            0x10, 0x00, 0x00, 0x00,
            0x77, 0x03, 0x00, 0x00
        )

        val framer = HoslamStreamFramer()
        val res = framer.feed(minMap + minAux + minTraj) as HoslamFeedResult.Frames
        assertEquals(3, res.frames.size)

        assertEquals(HoslamFrameKind.MAP, res.frames[0].kind)
        assertEquals(0L, res.frames[0].frameStartOffset)
        assertEquals(16, res.frames[0].totalLength)
        assertEquals(0, res.frames[0].bodyLength)
        assertEquals(772L, res.frames[0].checksum)
        assertEquals(0, res.frames[0].copyBodyBytes().size)

        assertEquals(HoslamFrameKind.AUX, res.frames[1].kind)
        assertEquals(16L, res.frames[1].frameStartOffset)
        assertEquals(749L, res.frames[1].checksum)

        assertEquals(HoslamFrameKind.TRAJECTORY, res.frames[2].kind)
        assertEquals(32L, res.frames[2].frameStartOffset)
        assertEquals(887L, res.frames[2].checksum)

        assertEquals(HoslamFinishResult.EndOfStream(3L, 48L), framer.finish())
    }

    @Test
    fun challenge02_maximumLengthEnvelopeAndMaxLengthPlusOne() {
        val maxLen = 2_097_152
        val body = ByteArray(maxLen - 16) { idx ->
            when (idx and 3) {
                0 -> 0xFE.toByte()
                1 -> 0x80.toByte()
                2 -> 0xFF.toByte()
                else -> 0x01
            }
        }
        val frame = makeOracleFrame(MAGIC_MAP, body)
        val expectedSum = 756L + 0x20L + ((maxLen - 16) / 4L) * (254L + 128L + 255L + 1L)

        val framer = HoslamStreamFramer()
        val r1 = framer.feed(frame, offset = 0, length = 7)
        val r2 = framer.feed(frame, offset = 7, length = 1_048_576)
        val r3 = framer.feed(frame, offset = 1_048_583, length = maxLen - 1_048_583)

        assertEquals(HoslamFeedResult.Frames(emptyList()), r1)
        assertEquals(HoslamFeedResult.Frames(emptyList()), r2)
        val emitted = (r3 as HoslamFeedResult.Frames).frames.single()
        assertEquals(maxLen, emitted.totalLength)
        assertEquals(0L, emitted.frameStartOffset)
        assertEquals(expectedSum, emitted.checksum)
        assertEquals(254, emitted.bodyByteAt(0))
        assertEquals(128, emitted.bodyByteAt(1))
        assertEquals(255, emitted.bodyByteAt(2))
        assertEquals(1, emitted.bodyByteAt(3))
        assertArrayEquals(frame, emitted.copyBytes())
        assertEquals(HoslamFinishResult.EndOfStream(1L, maxLen.toLong()), framer.finish())

        // Maximum length + 1 must fail at header without needing body bytes
        val maxPlusOneHeader = makeOracleHeader(MAGIC_MAP, 2_097_153L)
        val failFramer = HoslamStreamFramer()
        assertEquals(
            HoslamFeedResult.Failed(emptyList(), LocalCodecError.FrameTooLarge(0L, 2_097_153L)),
            failFramer.feed(maxPlusOneHeader)
        )
        assertEquals(
            HoslamFeedResult.Failed(emptyList(), LocalCodecError.FrameTooLarge(0L, 2_097_153L)),
            failFramer.feed(loadFixture("oversized_header.bin"))
        )
    }

    @Test
    fun challenge03_unsignedHighBitAndBelowMinLengths() {
        for (tooSmall in listOf(0L, 1L, 7L, 12L, 15L)) {
            val framer = HoslamStreamFramer()
            assertEquals(
                "Length $tooSmall must fail with InvalidLength",
                HoslamFeedResult.Failed(emptyList(), LocalCodecError.InvalidLength(0L, tooSmall)),
                framer.feed(makeOracleHeader(MAGIC_TRAJ, tooSmall))
            )
        }
        for (tooLarge in listOf(2_097_153L, 0x7FFF_FFFFL, 0x8000_0000L, 0x8000_0010L, 0xFFFF_FFFFL)) {
            val framer = HoslamStreamFramer()
            assertEquals(
                "Unsigned length $tooLarge must fail strictly with FrameTooLarge",
                HoslamFeedResult.Failed(emptyList(), LocalCodecError.FrameTooLarge(0L, tooLarge)),
                framer.feed(makeOracleHeader(MAGIC_AUX, tooLarge))
            )
        }
    }

    @Test
    fun challenge04_highBitPayloadBytesAndHighBitStoredChecksums() {
        val highBitBody = byteArrayOf(
            0x80.toByte(), 0x81.toByte(), 0xFE.toByte(), 0xFF.toByte(), 0x7F, 0x00
        )
        val valid = makeOracleFrame(MAGIC_TRAJ, highBitBody)
        val expectedChecksum = 871L + 22L + 128L + 129L + 254L + 255L + 127L + 0L
        val framer = HoslamStreamFramer()
        val f = (framer.feed(valid) as HoslamFeedResult.Frames).frames.single()
        assertEquals(expectedChecksum, f.checksum)
        assertEquals(128, f.bodyByteAt(0))
        assertEquals(129, f.bodyByteAt(1))
        assertEquals(254, f.bodyByteAt(2))
        assertEquals(255, f.bodyByteAt(3))
        assertEquals(127, f.bodyByteAt(4))
        assertEquals(0, f.bodyByteAt(5))
        assertEquals(128, f.frameByteAt(12))

        // Stored checksum with high bit set must fail InvalidChecksum cleanly
        val badHighCsum = valid.copyOf()
        badHighCsum[badHighCsum.size - 1] = 0x80.toByte()
        assertEquals(
            HoslamFeedResult.Failed(emptyList(), LocalCodecError.InvalidChecksum(0L)),
            HoslamStreamFramer().feed(badHighCsum)
        )

        // Direct RawHoslamFrame unsigned checksum property across 0x80..0xFF bytes
        val directRaw = valid.copyOf()
        directRaw[directRaw.size - 4] = 0x80.toByte()
        directRaw[directRaw.size - 3] = 0x90.toByte()
        directRaw[directRaw.size - 2] = 0xA0.toByte()
        directRaw[directRaw.size - 1] = 0xFF.toByte()
        val directFrame = RawHoslamFrame(HoslamFrameKind.TRAJECTORY, 0L, directRaw)
        assertEquals(0xFFA09080L, directFrame.checksum)
    }

    @Test
    fun challenge05_headerSplitAtEveryByte1Through11ForValidAndFailingHeaders() {
        val valid20 = makeOracleFrame(MAGIC_AUX, byteArrayOf(10, 20, 30, 40))
        for (split in 1..11) {
            val framer = HoslamStreamFramer()
            assertEquals(HoslamFeedResult.Frames(emptyList()), framer.feed(valid20.copyOfRange(0, split)))
            val r2 = framer.feed(valid20.copyOfRange(split, valid20.size)) as HoslamFeedResult.Frames
            assertEquals(1, r2.frames.size)
            assertArrayEquals(valid20, r2.frames[0].copyBytes())
            assertEquals(HoslamFinishResult.EndOfStream(1L, 20L), framer.finish())
        }

        val badHeaders = listOf(
            makeOracleHeader(BAD_MAGIC, 20L) to LocalCodecError.InvalidMagic(20L),
            makeOracleHeader(MAGIC_MAP, 15L) to LocalCodecError.InvalidLength(20L, 15L),
            makeOracleHeader(MAGIC_MAP, 2_097_153L) to LocalCodecError.FrameTooLarge(20L, 2_097_153L),
            makeOracleHeader(MAGIC_TRAJ, 0x8000_0010L) to LocalCodecError.FrameTooLarge(20L, 0x8000_0010L)
        )
        for ((badHeader, expectedErr) in badHeaders) {
            for (split in 1..11) {
                val framer = HoslamStreamFramer()
                val r1 = framer.feed(valid20 + badHeader.copyOfRange(0, split)) as HoslamFeedResult.Frames
                assertEquals(1, r1.frames.size)
                val r2 = framer.feed(badHeader.copyOfRange(split, 12)) as HoslamFeedResult.Failed
                assertEquals(emptyList<RawHoslamFrame>(), r2.validFramesBeforeFailure)
                assertEquals(expectedErr, r2.error)
                assertEquals(HoslamFinishResult.Failed(expectedErr), framer.finish())
            }
        }
    }

    @Test
    fun challenge06_everySplitPositionAndSeededRandomSplitsOnRepresentativeStream() {
        val f0 = makeOracleFrame(MAGIC_MAP, byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)) // 24 B
        val f1 = makeOracleFrame(MAGIC_AUX, byteArrayOf(9, 10, 11, 12)) // 20 B
        val f2 = makeOracleFrame(MAGIC_TRAJ, ByteArray(16) { (it + 0x80).toByte() }) // 32 B
        val f3 = makeOracleFrame(MAGIC_MAP, ByteArray(0)) // 16 B
        val stream = f0 + f1 + f2 + f3 // 92 B
        val expectedRaw = listOf(f0, f1, f2, f3)
        val expectedKinds = listOf(HoslamFrameKind.MAP, HoslamFrameKind.AUX, HoslamFrameKind.TRAJECTORY, HoslamFrameKind.MAP)
        val expectedOffsets = listOf(0L, 24L, 44L, 76L)

        fun verifySequence(actual: List<RawHoslamFrame>) {
            assertEquals(4, actual.size)
            for (i in 0 until 4) {
                assertEquals(expectedKinds[i], actual[i].kind)
                assertEquals(expectedOffsets[i], actual[i].frameStartOffset)
                assertArrayEquals(expectedRaw[i], actual[i].copyBytes())
            }
        }

        // Every 2-way split 1..91
        for (split in 1 until stream.size) {
            val framer = HoslamStreamFramer()
            val out = mutableListOf<RawHoslamFrame>()
            out.addAll((framer.feed(stream.copyOfRange(0, split)) as HoslamFeedResult.Frames).frames)
            out.addAll((framer.feed(stream.copyOfRange(split, stream.size)) as HoslamFeedResult.Frames).frames)
            verifySequence(out)
            assertEquals(HoslamFinishResult.EndOfStream(4L, 92L), framer.finish())
        }

        // 50 seeded random multi-chunk splits (seed 0x65C4A11EL) with 0-byte slices
        val rng = Random(0x65C4A11EL)
        repeat(50) {
            val framer = HoslamStreamFramer()
            val out = mutableListOf<RawHoslamFrame>()
            var pos = 0
            while (pos < stream.size) {
                val len = rng.nextInt(0, 21)
                val end = minOf(pos + len, stream.size)
                val res = framer.feed(stream.copyOfRange(pos, end)) as HoslamFeedResult.Frames
                out.addAll(res.frames)
                pos = end
            }
            verifySequence(out)
            assertEquals(HoslamFinishResult.EndOfStream(4L, 92L), framer.finish())
        }
    }

    @Test
    fun challenge07_validInvalidValidSequencesSuppressTrailingFrames() {
        val valid1 = makeOracleFrame(MAGIC_AUX, byteArrayOf(1, 2, 3, 4)) // 20 B
        val valid2 = makeOracleFrame(MAGIC_MAP, byteArrayOf(5, 6, 7, 8)) // 20 B
        val badChecksum = valid2.copyOf().also { it[14] = (it[14].toInt() xor 0xFF).toByte() }

        val invalidMiddleCases = listOf(
            makeOracleFrame(BAD_MAGIC, byteArrayOf(1, 2, 3, 4)) to LocalCodecError.InvalidMagic(20L),
            makeOracleHeader(MAGIC_MAP, 15L) to LocalCodecError.InvalidLength(20L, 15L),
            makeOracleHeader(MAGIC_TRAJ, 0x8000_0010L) to LocalCodecError.FrameTooLarge(20L, 0x8000_0010L),
            badChecksum to LocalCodecError.InvalidChecksum(20L)
        )

        for ((badMid, expectedErr) in invalidMiddleCases) {
            // Single coalesced chunk
            val coalescedFramer = HoslamStreamFramer()
            val res = coalescedFramer.feed(valid1 + badMid + valid2) as HoslamFeedResult.Failed
            assertEquals(1, res.validFramesBeforeFailure.size)
            assertArrayEquals(valid1, res.validFramesBeforeFailure[0].copyBytes())
            assertEquals(expectedErr, res.error)
            assertEquals(HoslamFeedResult.Failed(emptyList(), expectedErr), coalescedFramer.feed(valid2))
            assertEquals(HoslamFinishResult.Failed(expectedErr), coalescedFramer.finish())

            // Split mid-failure across feed() calls
            val splitFramer = HoslamStreamFramer()
            val s1 = splitFramer.feed(valid1 + badMid.copyOfRange(0, 6)) as HoslamFeedResult.Frames
            assertEquals(1, s1.frames.size)
            val s2 = splitFramer.feed(badMid.copyOfRange(6, badMid.size) + valid2) as HoslamFeedResult.Failed
            assertEquals(emptyList<RawHoslamFrame>(), s2.validFramesBeforeFailure)
            assertEquals(expectedErr, s2.error)
            assertEquals(HoslamFeedResult.Failed(emptyList(), expectedErr), splitFramer.feed(valid2))
        }
    }

    @Test
    fun challenge08_validFrameFollowedByTruncatedHeaderAndTruncatedBody() {
        val valid1 = makeOracleFrame(MAGIC_AUX, byteArrayOf(1, 2, 3, 4)) // 20 B
        val next40 = makeOracleFrame(MAGIC_MAP, ByteArray(24) { 0x33 })

        // Truncated header for every 1..11
        for (hdrBytes in 1..11) {
            val framer = HoslamStreamFramer()
            val res = framer.feed(valid1 + next40.copyOfRange(0, hdrBytes)) as HoslamFeedResult.Frames
            assertEquals(1, res.frames.size)
            assertEquals(
                HoslamFinishResult.Failed(LocalCodecError.TruncatedFrame(20L, hdrBytes)),
                framer.finish()
            )
            assertEquals(
                HoslamFeedResult.Failed(emptyList(), LocalCodecError.TruncatedFrame(20L, hdrBytes)),
                framer.feed(valid1)
            )
        }

        // Truncated body at boundary 12 and mid/end body 13, 25, 39
        for (bodyBytes in listOf(12, 13, 25, 39)) {
            val framer = HoslamStreamFramer()
            val res = framer.feed(valid1 + next40.copyOfRange(0, bodyBytes)) as HoslamFeedResult.Frames
            assertEquals(1, res.frames.size)
            assertEquals(
                HoslamFinishResult.Failed(LocalCodecError.TruncatedFrame(20L, bodyBytes)),
                framer.finish()
            )
            assertEquals(
                HoslamFinishResult.Failed(LocalCodecError.TruncatedFrame(20L, bodyBytes)),
                framer.finish()
            )
            assertEquals(
                HoslamFeedResult.Failed(emptyList(), LocalCodecError.TruncatedFrame(20L, bodyBytes)),
                framer.feed(valid1)
            )
        }
    }

    @Test
    fun challenge09_combinedMagicLengthAndChecksumDefectPrecedence() {
        // Bad magic + length 0 + bad checksum -> InvalidMagic
        val case1 = makeOracleHeader(BAD_MAGIC, 0L) + encodeU32Le(0xCAFEBABEL)
        assertEquals(HoslamFeedResult.Failed(emptyList(), LocalCodecError.InvalidMagic(0L)), HoslamStreamFramer().feed(case1))

        // Bad magic + length 0xFFFFFFFF + bad checksum -> InvalidMagic
        val case2 = makeOracleHeader(BAD_MAGIC, 0xFFFF_FFFFL) + encodeU32Le(0xDEADBEEFL)
        assertEquals(HoslamFeedResult.Failed(emptyList(), LocalCodecError.InvalidMagic(0L)), HoslamStreamFramer().feed(case2))

        // Valid magic + length 15 + bad checksum -> InvalidLength
        val case3 = makeOracleHeader(MAGIC_MAP, 15L) + encodeU32Le(0x11223344L)
        assertEquals(HoslamFeedResult.Failed(emptyList(), LocalCodecError.InvalidLength(0L, 15L)), HoslamStreamFramer().feed(case3))

        // Valid magic + length 0x80000010 + bad checksum -> FrameTooLarge
        val case4 = makeOracleHeader(MAGIC_TRAJ, 0x8000_0010L) + encodeU32Le(0x11223344L)
        assertEquals(
            HoslamFeedResult.Failed(emptyList(), LocalCodecError.FrameTooLarge(0L, 0x8000_0010L)),
            HoslamStreamFramer().feed(case4)
        )

        // Valid magic + length 40 + 39 bytes + bad partial checksum bytes -> TruncatedFrame
        val case5 = (makeOracleHeader(MAGIC_MAP, 40L) + ByteArray(27) { 0xFF.toByte() })
        val f5 = HoslamStreamFramer()
        assertEquals(HoslamFeedResult.Frames(emptyList()), f5.feed(case5))
        assertEquals(HoslamFinishResult.Failed(LocalCodecError.TruncatedFrame(0L, 39)), f5.finish())
    }

    @Test
    fun challenge10_repeatedEmptyFeedsAcrossAllLifecycleStates() {
        val frame = makeOracleFrame(MAGIC_AUX, byteArrayOf(1, 2, 3, 4))
        val scratch = ByteArray(32) { 0x77 }
        val framer = HoslamStreamFramer()

        repeat(4) {
            assertEquals(HoslamFeedResult.Frames(emptyList()), framer.feed(ByteArray(0)))
            assertEquals(HoslamFeedResult.Frames(emptyList()), framer.feed(scratch, offset = 7, length = 0))
        }
        assertEquals(HoslamFeedResult.Frames(emptyList()), framer.feed(frame.copyOfRange(0, 5)))
        repeat(4) {
            assertEquals(HoslamFeedResult.Frames(emptyList()), framer.feed(ByteArray(0)))
            assertEquals(HoslamFeedResult.Frames(emptyList()), framer.feed(scratch, offset = 15, length = 0))
        }
        assertEquals(HoslamFeedResult.Frames(emptyList()), framer.feed(frame.copyOfRange(5, 15)))
        repeat(4) {
            assertEquals(HoslamFeedResult.Frames(emptyList()), framer.feed(ByteArray(0)))
        }
        val done = framer.feed(frame.copyOfRange(15, 20)) as HoslamFeedResult.Frames
        assertEquals(1, done.frames.size)
        repeat(4) {
            assertEquals(HoslamFeedResult.Frames(emptyList()), framer.feed(ByteArray(0)))
        }
        assertEquals(HoslamFinishResult.EndOfStream(1L, 20L), framer.finish())

        // After terminal failure, empty feeds still return Failed
        val errFramer = HoslamStreamFramer()
        val expectedErr = LocalCodecError.InvalidMagic(0L)
        errFramer.feed(makeOracleHeader(BAD_MAGIC, 16L))
        repeat(3) {
            assertEquals(HoslamFeedResult.Failed(emptyList(), expectedErr), errFramer.feed(ByteArray(0)))
            assertEquals(HoslamFeedResult.Failed(emptyList(), expectedErr), errFramer.feed(scratch, offset = 3, length = 0))
        }
    }

    @Test
    fun challenge11_callerAndReturnedArrayMutationAndRawFrameContract() {
        val rawBytes = makeOracleFrame(MAGIC_MAP, byteArrayOf(0x01, 0x80.toByte(), 0xFF.toByte(), 0x42))
        val expectedBytes = rawBytes.copyOf()

        val framer = HoslamStreamFramer()
        val chunk = rawBytes.copyOf()
        val emitted = (framer.feed(chunk) as HoslamFeedResult.Frames).frames.single()
        chunk.fill(0xAA.toByte())
        assertArrayEquals(expectedBytes, emitted.copyBytes())

        val copyA = emitted.copyBytes()
        copyA.fill(0x00)
        val copyB = emitted.copyBodyBytes()
        copyB.fill(0x00)
        assertArrayEquals(expectedBytes, emitted.copyBytes())
        assertArrayEquals(byteArrayOf(0x01, 0x80.toByte(), 0xFF.toByte(), 0x42), emitted.copyBodyBytes())

        // frameByteAt / bodyByteAt bounds
        assertEquals(0x68, emitted.frameByteAt(0))
        assertEquals(0xFF, emitted.frameByteAt(14))
        assertEquals(0x42, emitted.bodyByteAt(3))

        for (bad in listOf(-1, emitted.totalLength)) {
            var threw = false
            try {
                emitted.frameByteAt(bad)
            } catch (_: IndexOutOfBoundsException) {
                threw = true
            }
            assertTrue("Expected IndexOutOfBoundsException for frameByteAt($bad)", threw)
        }

        val minFrame = RawHoslamFrame(HoslamFrameKind.AUX, 0L, makeOracleFrame(MAGIC_AUX, ByteArray(0)))
        for (badBodyIdx in listOf(-1, 0)) {
            var threw = false
            try {
                minFrame.bodyByteAt(badBodyIdx)
            } catch (_: IndexOutOfBoundsException) {
                threw = true
            }
            assertTrue("Expected IndexOutOfBoundsException for empty bodyByteAt($badBodyIdx)", threw)
        }

        // Direct construction mutation isolation, equality/hashCode, and redacted toString
        val secretRaw = makeOracleFrame(MAGIC_MAP, "PRIVATE_ROOM_BYTES_999".encodeToByteArray())
        val secretSnapshot = secretRaw.copyOf()
        val f1 = RawHoslamFrame(HoslamFrameKind.MAP, 100L, secretRaw)
        secretRaw.fill(0x11)
        val f2 = RawHoslamFrame(HoslamFrameKind.MAP, 100L, secretSnapshot)
        val fDiff = RawHoslamFrame(HoslamFrameKind.MAP, 104L, secretSnapshot)
        assertEquals(f1, f2)
        assertEquals(f1.hashCode(), f2.hashCode())
        assertNotEquals(f1, fDiff)
        assertFalse(f1.toString().contains("PRIVATE_ROOM"))
    }

    @Test
    fun challenge12_resetAfterAllFailureTypesAndCompletedSessions() {
        val validMixed = loadFixture("valid_mixed.bin")
        val framer = HoslamStreamFramer()

        // Completed session -> reset -> completed session
        val first = framer.feed(validMixed) as HoslamFeedResult.Frames
        assertEquals(6, first.frames.size)
        assertEquals(HoslamFinishResult.EndOfStream(6L, 220L), framer.finish())
        framer.reset()
        val second = framer.feed(validMixed) as HoslamFeedResult.Frames
        assertEquals(6, second.frames.size)
        assertEquals(0L, second.frames.first().frameStartOffset)
        assertEquals(HoslamFinishResult.EndOfStream(6L, 220L), framer.finish())

        // All 5 error types -> terminal isolation (valid input blocked) -> reset -> clean recovery
        val failures: List<Pair<() -> LocalCodecError, LocalCodecError>> = listOf(
            { (framer.feed(loadFixture("unknown_magic.bin")) as HoslamFeedResult.Failed).error } to LocalCodecError.InvalidMagic(0L),
            { (framer.feed(makeOracleHeader(MAGIC_MAP, 10L)) as HoslamFeedResult.Failed).error } to LocalCodecError.InvalidLength(0L, 10L),
            { (framer.feed(loadFixture("oversized_header.bin")) as HoslamFeedResult.Failed).error } to LocalCodecError.FrameTooLarge(0L, 2_097_153L),
            { (framer.feed(loadFixture("bad_checksum.bin")) as HoslamFeedResult.Failed).error } to LocalCodecError.InvalidChecksum(0L),
            {
                framer.feed(loadFixture("truncated.bin"))
                (framer.finish() as HoslamFinishResult.Failed).error
            } to LocalCodecError.TruncatedFrame(0L, 43)
        )

        for ((trigger, expectedErr) in failures) {
            framer.reset()
            assertEquals(expectedErr, trigger())
            // Feeding valid_mixed.bin (starts with valid magic) MUST NOT resync
            assertEquals(HoslamFeedResult.Failed(emptyList(), expectedErr), framer.feed(validMixed))
            assertEquals(HoslamFinishResult.Failed(expectedErr), framer.finish())

            framer.reset()
            val recovered = framer.feed(validMixed) as HoslamFeedResult.Frames
            assertEquals(6, recovered.frames.size)
            assertEquals(0L, recovered.frames.first().frameStartOffset)
            assertEquals(HoslamFinishResult.EndOfStream(6L, 220L), framer.finish())
        }
    }

    @Test
    fun challenge13_layoutInvalidButEnvelopeValidFixturesAndSyntheticFrames() {
        // Imported fixtures: bad_padding.bin and zero_width.bin are valid envelopes for L02A
        val badPadding = loadFixture("bad_padding.bin")
        val fPad = HoslamStreamFramer()
        val padFrame = (fPad.feed(badPadding) as HoslamFeedResult.Frames).frames.single()
        assertEquals(HoslamFrameKind.MAP, padFrame.kind)
        assertEquals(44, padFrame.totalLength)
        assertEquals(1298L, padFrame.checksum)
        assertEquals(HoslamFinishResult.EndOfStream(1L, 44L), fPad.finish())

        val zeroWidth = loadFixture("zero_width.bin")
        val fZero = HoslamStreamFramer()
        val zeroFrame = (fZero.feed(zeroWidth) as HoslamFeedResult.Frames).frames.single()
        assertEquals(HoslamFrameKind.MAP, zeroFrame.kind)
        assertEquals(40, zeroFrame.totalLength)
        assertEquals(907L, zeroFrame.checksum)
        assertEquals(HoslamFinishResult.EndOfStream(1L, 40L), fZero.finish())

        // Synthetic L02B-invalid but L02A-envelope-valid frames
        val shortMap16 = makeOracleFrame(MAGIC_MAP, ByteArray(0)) // L < 40
        val aux24 = makeOracleFrame(MAGIC_AUX, ByteArray(8) { 0x11 }) // L != 20
        val unalignedTraj17 = makeOracleFrame(MAGIC_TRAJ, byteArrayOf(0x7F)) // (17 - 16) % 8 != 0
        val hugeDimMap40 = ByteArray(24).apply {
            System.arraycopy(encodeU32Le(2000L), 0, this, 16, 4) // offset 28 in frame
            System.arraycopy(encodeU32Le(2000L), 0, this, 20, 4) // offset 32 in frame
        }.let { makeOracleFrame(MAGIC_MAP, it) }

        val framer = HoslamStreamFramer()
        val emitted = (framer.feed(shortMap16 + aux24 + unalignedTraj17 + hugeDimMap40) as HoslamFeedResult.Frames).frames
        assertEquals(4, emitted.size)
        assertEquals(16, emitted[0].totalLength)
        assertEquals(24, emitted[1].totalLength)
        assertEquals(17, emitted[2].totalLength)
        assertEquals(40, emitted[3].totalLength)
        assertEquals(HoslamFinishResult.EndOfStream(4L, 97L), framer.finish())
    }

    @Test
    fun challenge14_multiMegabyteWindowedSliceStreamingTracksExactLongOffsets() {
        val frameSize = 2_097_152
        val bigFrame = makeOracleFrame(MAGIC_TRAJ, ByteArray(frameSize - 16) { 0x5A })
        val window = ByteArray(300_000 + 32) { 0xCC.toByte() }
        val framer = HoslamStreamFramer()
        val emittedOffsets = mutableListOf<Long>()

        repeat(4) {
            var pos = 0
            while (pos < frameSize) {
                val sliceLen = minOf(300_000, frameSize - pos)
                System.arraycopy(bigFrame, pos, window, 17, sliceLen)
                val res = framer.feed(window, offset = 17, length = sliceLen) as HoslamFeedResult.Frames
                window.fill(0xCC.toByte(), 17, 17 + sliceLen)
                res.frames.forEach { emittedOffsets.add(it.frameStartOffset) }
                pos += sliceLen
            }
        }

        assertEquals(listOf(0L, 2_097_152L, 4_194_304L, 6_291_456L), emittedOffsets)
        assertEquals(HoslamFinishResult.EndOfStream(4L, 8_388_608L), framer.finish())
    }
}
