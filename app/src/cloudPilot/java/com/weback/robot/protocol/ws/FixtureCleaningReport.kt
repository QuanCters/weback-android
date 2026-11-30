package com.weback.robot.protocol.ws

import com.weback.robot.domain.pilot.CleaningMetrics

/** Units, provenance and run numbers belong to the packaged training fixture. */
internal data class FixtureMetric(val value: String, val unit: String?, val source: String?)

internal data class FixtureCleaningReport(
    val run: Long,
    val duration: FixtureMetric?,
    val area: FixtureMetric?,
    val progress: FixtureMetric?
) {
    private fun FixtureMetric?.reading(expectedUnit: String): String? =
        this?.takeIf { it.unit == expectedUnit && it.source == SOURCE }?.value

    fun metrics(): CleaningMetrics {
        val areaValue = area.reading("m²")?.toBigDecimalOrNull()?.takeIf { it.signum() >= 0 && it <= MAX_AREA }
        return CleaningMetrics(
            duration.reading("s")?.toLongOrNull()?.takeIf { it >= 0 },
            areaValue?.toDouble()?.takeIf { it.isFinite() && (it != 0.0 || areaValue.signum() == 0) },
            progress.reading("%")?.toIntOrNull()?.takeIf { it in 0..100 }
        )
    }

    companion object {
        private val MAX_AREA = java.math.BigDecimal(Double.MAX_VALUE)
        const val SOURCE = "training-cleaning-v1"
        val SAMPLE = FixtureCleaningReport(1, FixtureMetric("60", "s", SOURCE),
            FixtureMetric("2.5", "m²", SOURCE), FixtureMetric("25", "%", SOURCE))
    }
}
