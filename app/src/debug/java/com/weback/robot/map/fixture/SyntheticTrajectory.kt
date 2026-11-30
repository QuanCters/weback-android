package com.weback.robot.map.fixture

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Debug fixture records are ASCII x,y offsets in pixels, with positive Y pointing up. */
internal class SyntheticTrajectory {
    private val visible = MutableStateFlow<List<RasterPoint>>(emptyList())
    val points = visible.asStateFlow()

    private var activeBinding: Any? = null

    /** Bind one simulator delivery source. Rebinding the same map also retires its previous callback. */
    @Synchronized fun bind(scope: SyntheticMapScope): (ByteArray) -> Boolean {
        val binding = Any()
        activeBinding = binding
        visible.value = emptyList()
        return { bytes -> receive(binding, scope, bytes) }
    }

    @Synchronized fun clear() {
        activeBinding = null
        visible.value = emptyList()
    }

    @Synchronized private fun receive(binding: Any, scope: SyntheticMapScope, bytes: ByteArray): Boolean {
        if (activeBinding !== binding || bytes.isEmpty() || bytes.size > MAX_FRAME_BYTES) return false
        val records = bytes.toString(Charsets.US_ASCII).removeSuffix("\n").split('\n')
        if (records.size > MAX_FRAME_POINTS) return false
        val frame = records.map { record ->
            val match = pointRecord.matchEntire(record.removeSuffix("\r")) ?: return false
            val x = match.groupValues[1].toDoubleOrNull() ?: return false
            val y = match.groupValues[2].toDoubleOrNull() ?: return false
            val point = RasterPoint(scope.origin.x + x, scope.origin.y - y)
            if (!scope.contains(point)) return false
            point
        }
        val previous = visible.value
        visible.value = buildList {
            addAll(previous.takeLast(MAX_RETAINED_POINTS - frame.size))
            addAll(frame)
        }
        return true
    }

    private companion object {
        const val MAX_FRAME_BYTES = 128
        const val MAX_FRAME_POINTS = 2
        const val MAX_RETAINED_POINTS = 3
        const val NUMBER = """[+-]?(?:[0-9]+(?:\.[0-9]+)?|\.[0-9]+)(?:[eE][+-]?[0-9]+)?"""
        val pointRecord = Regex("($NUMBER),($NUMBER)")
    }
}
