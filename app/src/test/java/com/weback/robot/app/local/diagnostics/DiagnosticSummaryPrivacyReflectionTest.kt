package com.weback.robot.app.local.diagnostics

import com.weback.robot.app.local.LocalCodecErrorCode
import com.weback.robot.app.local.LocalMapConnectionState
import com.weback.robot.app.local.LocalMapTerminalReason
import com.weback.robot.domain.map.HoslamFrame
import com.weback.robot.domain.map.LocalCodecError
import com.weback.robot.domain.map.RasterSnapshot
import com.weback.robot.domain.map.RawHoslamFrame
import com.weback.robot.protocol.local.LocalStreamFailureCode
import com.weback.robot.protocol.local.LocalTelemetrySourceKind
import java.io.File
import java.lang.reflect.Modifier
import java.net.InetAddress
import java.net.SocketAddress
import java.nio.ByteBuffer
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticSummaryPrivacyReflectionTest {
    @Test fun eachStoredFieldIsAFinalScalarOrAnApprovedEnum() {
        val allowed = setOf(Int::class.java, Int::class.javaObjectType, Long::class.java,
            Long::class.javaObjectType, LocalCodecErrorCode::class.java, LocalMapConnectionState::class.java,
            LocalMapTerminalReason::class.java, LocalTelemetrySourceKind::class.java, LocalStreamFailureCode::class.java)
        val prohibited = listOf(String::class.java, Throwable::class.java, ByteArray::class.java, CharArray::class.java,
            ByteBuffer::class.java, InetAddress::class.java, SocketAddress::class.java, RasterSnapshot::class.java,
            RawHoslamFrame::class.java, HoslamFrame::class.java, LocalCodecError::class.java, File::class.java)
        for (field in DiagnosticSummary::class.java.declaredFields.filterNot { Modifier.isStatic(it.modifiers) }) {
            assertTrue(field.name, Modifier.isFinal(field.modifiers) && field.type in allowed)
            assertFalse(field.name, prohibited.any { it.isAssignableFrom(field.type) })
        }
    }
}
