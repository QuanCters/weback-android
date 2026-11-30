package com.weback.robot.protocol.pilot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PilotHttpContainerDepthTest {
    @Test fun requestGuardCountsEmptyArraysAndObjectsAtTheDepthBoundary() {
        // The request root, header and empty leaf consume three container levels.
        fun request(level: Int, emptyLeaf: String): String {
            val wraps = level - 3
            val extension = "[".repeat(wraps) + emptyLeaf + "]".repeat(wraps)
            return """{"header":{"api_version":$extension},"payload":{"opt":"login"}}"""
        }

        val leaves = listOf("[]", "{}")
        for (leaf in leaves) assertTrue(PilotHttpOperationGuard.validateOperationPayload("login", request(32, leaf)))
        val admitted = leaves.filter { PilotHttpOperationGuard.validateOperationPayload("login", request(33, it)) }
        assertEquals("Empty containers admitted at level 33", emptyList<String>(), admitted)
    }
}
