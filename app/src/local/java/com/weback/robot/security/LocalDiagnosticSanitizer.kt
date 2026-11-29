package com.weback.robot.security

import com.weback.robot.protocol.local.LocalStreamFailureCode
import java.net.SocketTimeoutException

/**
 * Classifies live LAN socket throwables strictly into closed [LocalStreamFailureCode] enums
 * without inspecting or forwarding `Throwable.message`, cause chains, or endpoint details (`AC-508.2`).
 */
class LocalDiagnosticSanitizer {
    fun classifyFailure(error: Throwable): LocalStreamFailureCode = when (error) {
        is SocketTimeoutException -> LocalStreamFailureCode.CONNECT_TIMEOUT
        else -> LocalStreamFailureCode.IO_FAILURE
    }
}
