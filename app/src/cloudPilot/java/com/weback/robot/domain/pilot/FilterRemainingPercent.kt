package com.weback.robot.domain.pilot

/** Whole percent remaining in a synthetic filter reading. */
@JvmInline
value class FilterRemainingPercent private constructor(val value: Int) {
    companion object {
        internal fun fromFixture(value: Int?, unit: String?): FilterRemainingPercent? {
            if (unit != "percent" || value == null || value !in 0..100) return null
            return FilterRemainingPercent(value)
        }
    }
}
