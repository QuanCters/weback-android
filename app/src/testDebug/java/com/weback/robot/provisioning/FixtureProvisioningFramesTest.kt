package com.weback.robot.provisioning

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class FixtureProvisioningFramesTest {
    private val envelope = byteArrayOf(0x31, 0x7e)
    private val frames = FixtureProvisioningFrames(envelope)

    @Test fun asciiUsesOnlyTheFourPayloadBytesInEachSixByteFrame() {
        val result = frames.encode("ABCDE")
        assertEquals(listOf(6, 3), result.map { it.size })
        assertArrayEquals(byteArrayOf(0x31, 0x7e, 65, 66, 67, 68), result[0])
        assertArrayEquals(byteArrayOf(0x31, 0x7e, 69), result[1])
    }

    @Test fun multibyteScalarsStayWholeAcrossEnvelopeBoundaries() {
        val result = frames.encode("Aé🙂B")
        assertEquals(listOf(5, 6, 3), result.map { it.size })
        assertArrayEquals(byteArrayOf(0x31, 0x7e, 65, -61, -87), result[0])
        assertArrayEquals(byteArrayOf(0x31, 0x7e, -16, -97, -103, -126), result[1])
        assertArrayEquals(byteArrayOf(0x31, 0x7e, 66), result[2])
        assertArrayEquals(byteArrayOf(65, -61, -87, -16, -97, -103, -126, 66), frames.reassemble(result))
    }

    @Test fun rejectsOversizedEmptyPayloadWrongEnvelopeAndBrokenUtf8() {
        for (invalid in listOf(
            byteArrayOf(0x31, 0x7e, 65, 66, 67, 68, 69),
            envelope, byteArrayOf(0x31), byteArrayOf(0, 0, 65),
            byteArrayOf(0x31, 0x7e, -16, -97, -103),
            byteArrayOf(0x31, 0x7e, -64, -81)
        )) {
            assertThrows(IllegalArgumentException::class.java) { frames.reassemble(listOf(invalid)) }
        }
        val split = listOf(byteArrayOf(0x31, 0x7e, -61), byteArrayOf(0x31, 0x7e, -87))
        assertThrows(IllegalArgumentException::class.java) { frames.reassemble(split) }
    }

    @Test fun rejectsUnpairedSurrogatesWithoutSubstitution() {
        for (input in listOf("\uD83D", "\uDE42", "A\uD83DB")) {
            assertThrows(IllegalArgumentException::class.java) { frames.encode(input) }
        }
    }
}
