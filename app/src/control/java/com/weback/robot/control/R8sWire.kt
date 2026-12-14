package com.weback.robot.control

import com.weback.robot.domain.device.DeviceCapabilityClassifier
import com.weback.robot.protocol.pilot.StrictJsonKeyUniquenessValidator
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okio.utf8Size

internal enum class R8sAction { START, STANDBY, DOCK }
internal enum class R8sMode { STANDBY, CLEANING, RETURNING, CHARGING }

internal class R8sReport(
    val mode: R8sMode,
    val workingStatus: String,
    val battery: Int,
    val firmware: String,
    val healthy: Boolean
)

internal object R8sWire {
    private const val MODEL = "rapido-r8s-"
    private const val MAX_REPORT_BYTES = 64 * 1024
    private val topicSegment = Regex("[A-Za-z0-9:_-]{1,128}")
    private val shadowFields = setOf("state", "desired", "reported", "topic_payload", "thing_shadow")
    private val statusFields = setOf("working_status", "battery_level", "connected", "error_info", "vendor_firmware_version")

    fun validFirmware(value: String) = value.length in 1..128 && value.all { it in '!'..'~' }

    fun matchesModel(thing: String, subType: String): Boolean =
        thing.length > MODEL.length && topicSegment.matches(thing) && thing.startsWith(MODEL, ignoreCase = true) &&
            topicSegment.matches(subType) && DeviceCapabilityClassifier.classify(subType).normalizedSubType == MODEL

    fun command(thing: String, subType: String, action: R8sAction): String {
        require(matchesModel(thing, subType))
        val token = when (action) {
            R8sAction.START -> "AutoClean"
            R8sAction.STANDBY -> "Standby"
            R8sAction.DOCK -> "BackCharging"
        }
        return buildJsonObject {
            put("opt", "send_to_device")
            put("sub_type", subType)
            put("thing_name", thing)
            put("topic_name", "\$aws/things/$thing/shadow/update")
            put("topic_payload", buildJsonObject {
                put("state", buildJsonObject { put("working_status", token) })
            })
        }.toString()
    }

    // The session checks age and approved firmware. No field carries over between messages.
    fun report(text: String, thing: String, subType: String): R8sReport? {
        val frame = statusFrame(text) ?: return null
        return report(frame, thing, subType)
    }

    fun statusFrame(text: String): JsonObject? {
        if (text.length > MAX_REPORT_BYTES || text.utf8Size() > MAX_REPORT_BYTES) return null
        if (!StrictJsonKeyUniquenessValidator.hasUniqueObjectKeys(text, countEmptyContainers = true)) return null
        val frame = try {
            Json.parseToJsonElement(text) as? JsonObject ?: return null
        } catch (_: IllegalArgumentException) {
            return null
        }
        if (frame.string("notify_info") != "thing_status_update") return null
        val thing = frame.string("thing_name")?.takeIf { topicSegment.matches(it) } ?: return null
        val status = frame["thing_status"] as? JsonObject ?: return null
        if (statusFields.any { it in frame } || shadowFields.any { it in frame || it in status }) return null
        if ("notify_info" in status || "thing_status" in status) return null
        if ("thing_name" in status && status.string("thing_name") != thing) return null
        return frame
    }

    fun selected(frame: JsonObject, thing: String) = frame.string("thing_name") == thing

    fun report(frame: JsonObject, thing: String, subType: String): R8sReport? {
        if (!matchesModel(thing, subType) || !selected(frame, thing)) return null
        val status = frame["thing_status"] as? JsonObject ?: return null
        if ("sub_type" in frame && frame.string("sub_type") != subType) return null
        if ("sub_type" in status && status.string("sub_type") != subType) return null
        if (status["connected"] != JsonPrimitive(true)) return null

        val workingStatus = status.string("working_status") ?: return null
        val mode = when (workingStatus) {
            "Standby" -> R8sMode.STANDBY
            "AutoClean", "Cleaning" -> R8sMode.CLEANING
            "Backcharging" -> R8sMode.RETURNING
            "Charging", "Pilecharging", "DirCharging" -> R8sMode.CHARGING
            else -> return null
        }
        val level = status["battery_level"] as? JsonPrimitive ?: return null
        val battery = level.takeUnless { it.isString }?.content?.toIntOrNull()?.takeIf { it in 0..100 } ?: return null
        val firmware = status.string("vendor_firmware_version") ?: return null
        if (!validFirmware(firmware)) return null
        val error = status.string("error_info")?.takeIf { it.isNotBlank() } ?: return null
        return R8sReport(mode, workingStatus, battery, firmware, error == "NoError")
    }

    private fun JsonObject.string(key: String): String? =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
}
