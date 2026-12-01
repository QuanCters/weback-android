package com.weback.robot.provisioning

import java.io.ByteArrayOutputStream
import java.nio.charset.CharacterCodingException

/** In-process training format. Each frame has two envelope bytes and up to four UTF-8 bytes. */
internal class FixtureProvisioningFrames(envelope: ByteArray) {
    private val header = envelope.copyOf()

    init {
        require(header.size == 2)
    }

    fun encode(text: String): List<ByteArray> {
        val bytes = try {
            text.encodeToByteArray(throwOnInvalidSequence = true)
        } catch (_: CharacterCodingException) {
            throw IllegalArgumentException("Invalid fixture text")
        }
        return buildList {
            var start = 0
            while (start < bytes.size) {
                var end = start + minOf(4, bytes.size - start)
                // If the next byte continues this scalar, move the entire scalar to the next frame.
                while (end < bytes.size && bytes[end].toInt() and 0xc0 == 0x80) end--
                val frame = header.copyOf(header.size + end - start)
                bytes.copyInto(frame, header.size, start, end)
                add(frame)
                start = end
            }
        }
    }

    fun reassemble(frames: List<ByteArray>): ByteArray {
        val result = ByteArrayOutputStream()
        for (frame in frames) {
            require(frame.size in 3..6 && frame[0] == header[0] && frame[1] == header[1]) {
                "Invalid fixture frame"
            }
            try {
                frame.decodeToString(startIndex = header.size, throwOnInvalidSequence = true)
            } catch (_: CharacterCodingException) {
                throw IllegalArgumentException("Invalid fixture payload")
            }
            result.write(frame, header.size, frame.size - header.size)
        }
        return result.toByteArray()
    }
}
