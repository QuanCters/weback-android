package com.weback.robot.core

import android.content.Context
import android.os.SystemClock
import com.weback.robot.protocol.local.ReceiveOnlyTcpSource
import com.weback.robot.protocol.local.SyntheticReplayTelemetrySource

internal object VariantAppContainerFactory {
    fun create(context: Context): AppContainer = OfflineAppContainer(
        context = context,
        clock = MonotonicClock { SystemClock.elapsedRealtime() },
        localStreamSourceProvider = {
            ReceiveOnlyTcpSource.VariantStreamSource(
                syntheticReplayFactory = {
                    SyntheticReplayTelemetrySource.fromAssetManager(assetManager = context.assets)
                }
            )
        }
    )
}
