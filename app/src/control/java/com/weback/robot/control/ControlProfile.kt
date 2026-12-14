package com.weback.robot.control

import com.weback.robot.protocol.auth.RegionEndpointRouter
import com.weback.robot.protocol.auth.RegionResolution
import com.weback.robot.protocol.pilot.StrictJsonKeyUniquenessValidator
import com.weback.robot.security.UriValidator
import java.security.MessageDigest
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal class ControlProfile(
    val account: String,
    val callingCode: String,
    val apiUrl: String,
    val wssUrl: String,
    val thing: String,
    val subType: String,
    val firmware: String,
    val minStartBattery: Int,
    allowed: Set<R8sAction>,
    val validUntilUtcMs: Long,
    val sessionLimitMs: Long,
    val reportMaxAgeMs: Long,
    val outcomeTimeoutMs: Long
) {
    val allowed = allowed.toSet()

    companion object {
        const val MAX_BYTES = 8192

        fun parse(bytes: ByteArray, pin: String): ControlProfile? {
            if (bytes.size !in 1..MAX_BYTES || !pin.matches(Regex("[a-f0-9]{64}"))) return null
            val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
            if (digest.joinToString("") { "%02x".format(it) } != pin) return null
            return runCatching {
                val text = bytes.decodeToString(throwOnInvalidSequence = true)
                require(StrictJsonKeyUniquenessValidator.hasUniqueObjectKeys(text, countEmptyContainers = true))
                val record = Json.decodeFromString<ProfileRecord>(text)
                with(record) {
                    require(identityEvidence.isNotBlank() && approval.isNotBlank())
                    require(account.isNotBlank() && account == account.trim())
                    require(callingCode == callingCode.trim())
                    require(RegionEndpointRouter().resolve(callingCode) is RegionResolution.Resolved)
                    require(validUrl(apiUrl, "https") && validUrl(wssUrl, "wss"))
                    require(R8sWire.matchesModel(thing, subType))
                    require(firmware.isNotBlank() && firmware == firmware.trim())
                    require(minStartBattery in 1..100)
                    require(allowed.isNotEmpty() && allowed.size == allowed.distinct().size)
                    require(validUntilUtcMs > 0 && sessionLimitMs > 0)
                    require(reportMaxAgeMs in 1..sessionLimitMs && outcomeTimeoutMs in 1..sessionLimitMs)
                    ControlProfile(account, callingCode, apiUrl, wssUrl, thing, subType, firmware,
                        minStartBattery, allowed.toSet(), validUntilUtcMs, sessionLimitMs,
                        reportMaxAgeMs, outcomeTimeoutMs)
                }
            }.getOrNull()
        }

        private fun validUrl(raw: String, scheme: String): Boolean {
            val url = (UriValidator.validateEndpoint(raw) as? UriValidator.UriValidationResult.Valid)
                ?.normalizedUri ?: return false
            return raw == raw.trim() && url.scheme == scheme && url.port in setOf(-1, 443) &&
                url.rawUserInfo == null && url.rawQuery == null && url.rawFragment == null &&
                url.host.any { it.isLetter() } && ':' !in url.host && url.host.contains('.') &&
                url.normalize() == url && '%' !in url.rawPath
        }
    }
}

@Serializable
private class ProfileRecord(
    val account: String,
    val callingCode: String,
    val apiUrl: String,
    val wssUrl: String,
    val thing: String,
    val subType: String,
    val firmware: String,
    val minStartBattery: Int,
    val allowed: List<R8sAction>,
    val validUntilUtcMs: Long,
    val sessionLimitMs: Long,
    val reportMaxAgeMs: Long,
    val outcomeTimeoutMs: Long,
    val identityEvidence: String,
    val approval: String
)
