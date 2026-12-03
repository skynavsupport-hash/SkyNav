package com.skynav.core

import kotlin.concurrent.Volatile

/**
 * The clock for start gates and the start window: the phone's clock, or in the demo flight the demo's own
 * (which may begin just before the task's start gate, so the countdown and OPEN show as in a real start).
 */
object TaskClock {
    /** Added to the phone's clock (ms); 0 except in the demo. */
    @Volatile var offsetMs: Long = 0
    fun nowMs(): Long = currentTimeMillis() + offsetMs
    fun secOfDay(): Int = ((nowMs() / 1000) % 86_400).toInt()
}
