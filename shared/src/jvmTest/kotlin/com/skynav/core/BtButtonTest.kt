package com.skynav.core

import com.skynav.core.BtButton.Action.*
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BtButtonTest {
    @Test fun holdButtonTapIsVoice() {
        val b = BtButton(hold = true)
        assertEquals(emptyList<BtButton.Action>(), b.down(0))
        assertEquals(emptyList<BtButton.Action>(), b.tick(200))
        assertEquals(emptyList<BtButton.Action>(), b.up(200))       // waits for a second tap
        assertEquals(emptyList<BtButton.Action>(), b.tick(400))
        assertEquals(listOf(VOICE), b.tick(700))
        assertEquals(emptyList<BtButton.Action>(), b.tick(1200))
    }

    @Test fun holdButtonDoubleTapIsReadout() {
        val b = BtButton(hold = true)
        b.down(0); b.up(120)
        assertEquals(listOf(READOUT), b.down(350))
        assertEquals(emptyList<BtButton.Action>(), b.up(450))
        assertEquals(emptyList<BtButton.Action>(), b.tick(1200))   // no voice command after a double-tap
        assertTrue(!b.talking)
    }

    @Test fun holdButtonHoldTalksUntilRelease() {
        val b = BtButton(hold = true)
        b.down(0)
        assertEquals(listOf(TALK_START), b.tick(360))
        assertTrue(b.talking)
        assertEquals(emptyList<BtButton.Action>(), b.tick(2000))
        assertEquals(listOf(TALK_STOP), b.up(5000))
        // the auto-repeat downs Android sends while held never restart the timer
        b.down(6000); b.down(6100)
        assertEquals(listOf(TALK_START), b.tick(6360))
        assertEquals(listOf(TALK_STOP), b.cancel())
    }

    @Test fun tapButtonSingleVoiceDoubleReadoutTripleTalks() {
        val b = BtButton(hold = false)
        assertEquals(emptyList<BtButton.Action>(), b.down(0))
        assertEquals(listOf(VOICE), b.tick(500))
        b.down(1000)
        assertEquals(emptyList<BtButton.Action>(), b.down(1300))
        assertEquals(listOf(READOUT), b.tick(1800))
        b.down(3000); b.down(3300)
        assertEquals(listOf(TALK_START), b.down(3600))
        assertEquals(emptyList<BtButton.Action>(), b.tick(4500))   // nothing else after a triple-tap
        assertEquals(listOf(TALK_STOP), b.down(8000))
        assertEquals(emptyList<BtButton.Action>(), b.tick(9000))
    }

    @Test fun learnHoldable() {
        val l = BtButton.Learn()
        assertTrue(l.event(24, true, 0, 0)); l.event(24, false, 0, 100)
        assertEquals(BtButton.Learn.Step.HOLD, l.step); assertEquals(24, l.key)
        l.event(24, true, 0, 2000); l.event(24, true, 1, 2500)
        l.event(24, false, 0, 4000)
        assertEquals(BtButton.Learn.Step.DONE, l.step); assertTrue(l.hold)
    }

    @Test fun learnReleaseAtOnceOrNeverIsTapButton() {
        val a = BtButton.Learn()
        a.event(85, true, 0, 0); a.event(85, false, 0, 50)
        a.event(85, true, 0, 3000); a.event(85, false, 0, 3040)   // headset sends both on release
        assertEquals(BtButton.Learn.Step.DONE, a.step); assertEquals(false, a.hold)
        val b = BtButton.Learn()
        b.event(85, true, 0, 0)
        b.event(85, true, 0, 2000)                                 // presses only, no releases
        assertTrue(b.tick(6100)); assertEquals(false, b.hold)
        val c = BtButton.Learn()
        c.event(85, true, 0, 0); c.event(85, false, 0, 50)
        assertEquals(false, c.tick(5000)); assertTrue(c.tick(12_100)); assertEquals(false, c.hold)
    }

    @Test fun learnShortHoldAsksAgain() {
        val l = BtButton.Learn()
        l.event(24, true, 0, 0); l.event(24, false, 0, 80)
        l.event(24, true, 0, 1000); l.event(24, false, 0, 1500)
        assertEquals(BtButton.Learn.Step.HOLD, l.step); assertTrue(l.hint != null)
        l.event(24, true, 0, 3000); l.event(24, false, 0, 5000)
        assertTrue(l.hold)
    }
}
