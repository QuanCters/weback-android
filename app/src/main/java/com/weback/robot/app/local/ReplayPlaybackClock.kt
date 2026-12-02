package com.weback.robot.app.local

import com.weback.robot.core.MonotonicClock

/** One generation, serialized by the repository lock. Ignore backwards samples until catch-up. */
internal class ReplayPlaybackClock(private val substrate: MonotonicClock) : MonotonicClock {
    private var lastSample: Long? = substrate.elapsedMs()
    private var playedMs = 0L

    override fun elapsedMs(): Long {
        val previous = lastSample ?: return playedMs
        val now = substrate.elapsedMs()
        if (now > previous) {
            val delta = now - previous
            playedMs = if (delta < 0 || delta > Long.MAX_VALUE - playedMs) Long.MAX_VALUE else playedMs + delta
            lastSample = now
        }
        return playedMs
    }

    /** Freeze at the instant sampled for the transition's deadline check. */
    fun freeze() {
        lastSample = null
    }

    fun resume() {
        if (lastSample == null) lastSample = substrate.elapsedMs()
    }
}
