package com.weback.robot.protocol.fixture

import com.weback.robot.protocol.ws.OfflineFixtureRealtimeTransport
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put

internal enum class ShadowFixtureForm { REALTIME, TIMER }

internal sealed interface ShadowFixtureResult {
    data object Unsupported : ShadowFixtureResult
    data object TransportRejected : ShadowFixtureResult
    data class Queued(val id: Long) : ShadowFixtureResult
    data class UpdateRejected(val id: Long) : ShadowFixtureResult
}

/** In-memory REG-01 examples. Only the named training profile defines the colour field. */
internal class ShadowContractFixture {
    var result: ShadowFixtureResult? = null
        private set
    private var sequence = 0L

    fun preview(model: String, field: String, value: String, form: ShadowFixtureForm): String? {
        if (model != "shadow-training-v1" || field != "fixture_colour" || value !in setOf("amber", "blue")) return null
        val fields = buildJsonObject { put(field, value) }
        return when (form) {
            ShadowFixtureForm.REALTIME -> buildJsonObject {
                put("topic_payload", buildJsonObject { put("state", fields) })
            }
            ShadowFixtureForm.TIMER -> buildJsonObject {
                put("thing_shadow", buildJsonObject { put("state", buildJsonObject { put("desired", fields) }) })
            }
        }.toString()
    }

    @Synchronized fun queue(peer: OfflineFixtureRealtimeTransport, epoch: Long, model: String, field: String, value: String): ShadowFixtureResult {
        val text = preview(model, field, value, ShadowFixtureForm.REALTIME) ?: return ShadowFixtureResult.Unsupported
        if (!peer.sendOutbound(text, epoch)) return ShadowFixtureResult.TransportRejected
        return ShadowFixtureResult.Queued(++sequence).also { result = it }
    }

    @Synchronized fun reject(id: Long): Boolean {
        if (result != ShadowFixtureResult.Queued(id)) return false
        result = ShadowFixtureResult.UpdateRejected(id)
        return true
    }
}
