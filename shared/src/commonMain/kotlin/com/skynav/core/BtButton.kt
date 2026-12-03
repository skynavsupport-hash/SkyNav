package com.skynav.core

/**
 * A Bluetooth button (camera shutter remote, handlebar media remote, headset button) as SkyNav's mic button:
 * a tap starts a voice command, a double-tap reads out the chosen values (🔊), and holding it talks on Zello. SkyNav
 * reads the button itself and tells Zello to talk, so Zello never needs to know the button exists.
 *
 * Two ways a button can work, found when it is learned ([Learn]):
 *  - [hold] = true: it reports both press and release. Tap = voice command; double-tap = spoken readout; hold over
 *    [HOLD_MS] = talk until let go.
 *  - [hold] = false: it can't be held (it sends the press and release together, or the headset keeps a long press for
 *    itself). Tap = voice command; double-tap = spoken readout; triple-tap = start talking; while talking, a tap stops.
 *
 * A single tap waits [DOUBLE_MS] for a second one before it counts. Pure logic, no Android: feed key presses and
 * releases with their time, and call [tick] when the delay asked for by [nextTickMs] has passed.
 */
class BtButton(val hold: Boolean) {
    enum class Action { VOICE, READOUT, TALK_START, TALK_STOP }

    var talking = false
        private set
    private var downAt = -1L
    private var lastTap = -1L
    private var taps = 0
    /** hold mode: the second press of a double-tap (its release is ignored) */
    private var second = false

    /** The button went down (ignore Android's auto-repeat downs: pass only the first). */
    fun down(t: Long): List<Action> {
        if (hold) {
            if (lastTap >= 0 && t - lastTap <= DOUBLE_MS) { lastTap = -1; second = true; return listOf(Action.READOUT) }
            if (downAt < 0) downAt = t
            return emptyList()
        }
        if (talking) { talking = false; lastTap = -1; taps = 0; return listOf(Action.TALK_STOP) }
        taps = if (lastTap >= 0 && t - lastTap <= DOUBLE_MS) taps + 1 else 1
        lastTap = t
        if (taps >= 3) { taps = 0; lastTap = -1; talking = true; return listOf(Action.TALK_START) }
        return emptyList()
    }

    /** The button came up. */
    fun up(t: Long): List<Action> {
        if (!hold) return emptyList()
        if (second) { second = false; return emptyList() }
        val was = downAt
        downAt = -1
        if (talking) { talking = false; return listOf(Action.TALK_STOP) }
        if (was >= 0 && t - was < HOLD_MS) lastTap = t   // a tap: wait for a second one
        return emptyList()
    }

    /** Time passed: a hold turns into talking; taps with no more coming into a voice command or the readout. */
    fun tick(t: Long): List<Action> {
        if (hold && downAt >= 0 && !talking && t - downAt >= HOLD_MS) { talking = true; return listOf(Action.TALK_START) }
        if (lastTap >= 0 && downAt < 0 && t - lastTap > DOUBLE_MS) {
            val n = if (hold) 1 else taps
            lastTap = -1; taps = 0
            return when (n) { 1 -> listOf(Action.VOICE); 2 -> listOf(Action.READOUT); else -> emptyList() }
        }
        return emptyList()
    }

    /** How long after an event to call [tick]: while pressed, until it counts as held; else until no second tap came. */
    val nextTickMs get() = if (hold && downAt >= 0) HOLD_MS + 10 else DOUBLE_MS + 10

    /** The screen went away mid-talk: what to send so Zello stops. */
    fun cancel(): List<Action> {
        downAt = -1; lastTap = -1; taps = 0; second = false
        return if (talking) { talking = false; listOf(Action.TALK_STOP) } else emptyList()
    }

    /**
     * Learning a button: press it once (its key is taken), then hold it for 2 s. If the release comes a second or
     * more after the press, holding works; if it comes at once, or never, or nothing arrives at all, it's a
     * double-tap button.
     */
    class Learn {
        enum class Step { PRESS, HOLD, DONE }
        var step = Step.PRESS
            private set
        var key = 0
            private set
        var hold = false
            private set
        /** A hint after a hold that was too short to judge. */
        var hint: String? = null
            private set
        private var gotAt = -1L
        private var downAt = -1L

        /** A key event. True when it belongs to the learning (consume it). */
        fun event(code: Int, isDown: Boolean, repeat: Int, t: Long): Boolean {
            when (step) {
                Step.PRESS -> {
                    if (!isDown || repeat > 0) return false
                    key = code; step = Step.HOLD; gotAt = t; downAt = -1
                    return true
                }
                Step.HOLD -> {
                    if (code != key) return false
                    if (isDown) { if (repeat == 0 && downAt < 0 && t - gotAt > 300) downAt = t; return true }
                    if (downAt < 0) return true          // the release of the first press
                    val d = t - downAt
                    downAt = -1
                    when {
                        d >= 1000 -> { hold = true; step = Step.DONE }
                        d < 250 -> { hold = false; step = Step.DONE }
                        else -> hint = "Hold it longer: about 2 seconds"
                    }
                    return true
                }
                Step.DONE -> return code == key
            }
        }

        /** Time passed: a press with no release, or nothing at all, means it can't be held. True if it changed. */
        fun tick(t: Long): Boolean {
            if (step != Step.HOLD) return false
            if ((downAt >= 0 && t - downAt > 4000) || (downAt < 0 && t - gotAt > 12_000)) {
                hold = false; step = Step.DONE; return true
            }
            return false
        }
    }

    companion object {
        const val HOLD_MS = 350L
        const val DOUBLE_MS = 450L
    }
}
