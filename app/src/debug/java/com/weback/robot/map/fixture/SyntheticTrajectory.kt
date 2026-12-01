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
            val pair = record.removeSuffix("\r").split(',')
            if (pair.size != 2) return false
            val x = parseCoordinate(pair[0]) ?: return false
            val y = parseCoordinate(pair[1]) ?: return false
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

        private fun parseCoordinate(token: String): Double? {
            var index = 0
            fun skipSign() {
                if (token.getOrNull(index) == '+' || token.getOrNull(index) == '-') index++
            }
            fun consumeDigits(): Boolean {
                val start = index
                while (index < token.length && token[index] in '0'..'9') index++
                return index > start
            }

            skipSign()
            val hasInteger = consumeDigits()
            if (token.getOrNull(index) == '.') {
                index++
                if (!consumeDigits()) return null
            } else if (!hasInteger) return null
            if (token.getOrNull(index) == 'e' || token.getOrNull(index) == 'E') {
                index++
                skipSign()
                if (!consumeDigits()) return null
            }
            if (index != token.length) return null
            return token.toDoubleOrNull()?.takeIf { it.isFinite() }
        }
    }
}
