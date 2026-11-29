package com.weback.robot.app.local

import com.weback.robot.protocol.local.LocalTelemetryStreamSource

/**
 * Pure capability abstraction connecting shared [LocalMapRepository] with an optional variant-local
 * live LAN stream source injected by `VariantAppContainerFactory`, keeping `src/main` free of
 * `java.net.*` and concrete `src/local` types.
 */
interface LocalLiveLanCapability {
    fun setTargetHost(host: String)
    fun validateTargetHost(host: String): String?
    fun currentTargetPort(): Int
    fun createSyntheticFallbackReplaySource(): LocalTelemetryStreamSource
}
