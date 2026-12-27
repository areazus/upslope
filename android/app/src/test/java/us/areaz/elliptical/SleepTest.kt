package us.areaz.elliptical

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import us.areaz.elliptical.ride.Ride.Phase

class SleepTest {
    @Test fun screenStaysOnForARideAndForAnyPedalling() {
        assertTrue(staysOn(Phase.RIDING, 0.0))
        assertTrue(staysOn(Phase.PAUSED, null))
        assertTrue(staysOn(Phase.READY, 40.0))
        assertFalse(staysOn(Phase.READY, 0.0))
        assertFalse(staysOn(Phase.DONE, null))
    }

    @Test fun pedallingWakesUntilTheScreenIsOn() {
        val w = Waker()
        assertFalse(w.check(false, 0.0, 0.0, 1))
        assertFalse(w.check(true, 0.0, 0.0, 1))
        assertTrue(w.check(true, 30.0, 0.0, 1))
        assertTrue(w.check(true, 31.0, 0.0, 1))
        assertFalse(w.check(false, 32.0, 0.0, 1))
    }

    @Test fun screenTurnedOffWhilePedallingStaysOffUntilTheyStop() {
        val w = Waker()
        assertFalse(w.check(false, 50.0, 0.0, 1))
        assertFalse(w.check(true, 50.0, 0.0, 1))
        assertFalse(w.check(true, null, 0.0, 1))
        assertFalse(w.check(true, 50.0, 0.0, 1))
        assertFalse(w.check(true, 0.0, 0.0, 1))
        assertTrue(w.check(true, 50.0, 0.0, 1))
    }

    @Test fun aButtonOnTheMachineWakesOnceAndAMissingValueDoesNot() {
        val w = Waker()
        assertFalse(w.check(true, 0.0, 0.0, 1))
        assertFalse(w.check(true, 0.0, null, null))
        assertFalse(w.check(true, 0.0, 0.0, 1))
        assertTrue(w.check(true, 0.0, 0.0, 2))
        assertFalse(w.check(true, 0.0, 0.0, 2))
        assertTrue(w.check(true, 0.0, 0.5, 2))
    }
}
