package com.weback.robot.protocol.ws

import com.weback.robot.protocol.pilot.StrictJsonKeyUniquenessValidator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.ByteArrayOutputStream
import java.nio.charset.CharacterCodingException
import java.util.Base64
import java.util.zip.DataFormatException
import java.util.zip.Inflater

/** Memory-only synthetic cloud descriptor. Geometry and target support are unknown. */
internal class OfflineCloudMapFixture private constructor(
    val descriptorJson: String,
    val epoch: Long,
    val generation: Long
) {
    companion object {
        private const val MAX_ENVELOPE_CHARS = 68 * 1024
        private const val MAX_BASE64_CHARS = 64 * 1024
        private const val MAX_DESCRIPTOR_BYTES = 256 * 1024

        // Independent Python zlib fixture for the inventory simulator's laser row.
        const val SAMPLE = """{"notify_info":"map_data","thing_name":"offline_laser_01","map_data":"eJyrVvJNLAjPTCnJULIy0QFxPDLTgWwjMNslsSRRyUrJXTvQVqkWACXTDMk="}"""

        fun decode(frame: String, selectedThing: String, epoch: Long, generation: Long): OfflineCloudMapFixture? {
            if (frame.length > MAX_ENVELOPE_CHARS || !StrictJsonKeyUniquenessValidator.hasUniqueObjectKeys(frame)) return null
            val envelope = try {
                Json.parseToJsonElement(frame) as? JsonObject ?: return null
            } catch (_: IllegalArgumentException) {
                return null
            }
            if (envelope.size != 3) return null
            fun field(name: String) = (envelope[name] as? JsonPrimitive)?.takeIf { it.isString }?.content
            if (field("notify_info") != "map_data" || selectedThing.isBlank() || field("thing_name") != selectedThing) return null
            val encoded = field("map_data") ?: return null
            if (encoded.length > MAX_BASE64_CHARS) return null
            val compressed = try {
                Base64.getDecoder().decode(encoded)
            } catch (_: IllegalArgumentException) {
                return null
            }
            val descriptor = inflateDescriptor(compressed) ?: return null
            if (descriptor.firstOrNull { !it.isWhitespace() } != '{' ||
                !StrictJsonKeyUniquenessValidator.hasUniqueObjectKeys(descriptor)
            ) return null
            return OfflineCloudMapFixture(descriptor, epoch, generation)
        }

        private fun inflateDescriptor(compressed: ByteArray): String? {
            val inflater = Inflater()
            try {
                inflater.setInput(compressed)
                val output = ByteArrayOutputStream()
                val chunk = ByteArray(4096)
                while (!inflater.finished()) {
                    val count = inflater.inflate(chunk)
                    if (count == 0 && !inflater.finished()) return null
                    if (count > MAX_DESCRIPTOR_BYTES - output.size()) return null
                    output.write(chunk, 0, count)
                }
                if (inflater.remaining != 0) return null
                return output.toByteArray().decodeToString(throwOnInvalidSequence = true)
            } catch (_: DataFormatException) {
                return null
            } catch (_: CharacterCodingException) {
                return null
            } finally {
                inflater.end()
            }
        }
    }
}
