package us.areaz.elliptical.ride

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import us.areaz.elliptical.machine.Equipment
import us.areaz.elliptical.ride.Ride.Phase

class RideTest {
    private var t = 0L
    private fun Ride.go(ms: Long, rpm: Double, incline: Double? = 0.0, level: Int? = 5) {
        repeat((ms / 250).toInt()) { t += 250; poll(t, rpm, incline, level) }
    }

    /** Riding, with nothing on the clock yet. */
    private fun started() = Ride(Equipment.ELLIPTICAL).also { it.go(5250, 60.0); assertEquals(Phase.RIDING, it.phase); assertEquals(0L, it.elapsedMs) }

    @Test fun startsAfterFiveSecondsOfSteadyPedalling() {
        val r = Ride(Equipment.ELLIPTICAL)
        r.go(5000, 0.0); assertEquals(Phase.READY, r.phase)
        repeat(4) { r.go(4000, 30.0); r.go(250, 0.0) }
        assertEquals("short goes don't add up", Phase.READY, r.phase)
        r.go(5000, 20.0); assertEquals(Phase.READY, r.phase)
        r.go(250, 20.0); assertEquals(Phase.RIDING, r.phase)
        assertEquals(0L, r.elapsedMs)
    }

    @Test fun startsAtOnceWhenTheRiderPressedStart() {
        val r = Ride(Equipment.ELLIPTICAL); r.armed = true
        r.go(5000, 0.0); assertEquals("not without pedalling", Phase.READY, r.phase)
        r.go(250, 20.0); assertEquals(Phase.RIDING, r.phase)
        // Pressed while already pedalling.
        val q = Ride(Equipment.ELLIPTICAL); q.go(1000, 40.0); assertEquals(Phase.READY, q.phase); q.armed = true; q.go(250, 40.0); assertEquals(Phase.RIDING, q.phase)
        // The next ride waits for its own press.
        q.go(2000, 0.0); q.finish(); q.reset(); q.go(1000, 40.0); assertEquals(Phase.READY, q.phase)
    }

    @Test fun pausesAfterOneStillSecondAndDoesNotCountIt() {
        val r = started()
        r.go(10_000, 60.0); assertEquals(10_000L, r.elapsedMs)
        r.go(1000, 0.0); assertEquals(Phase.RIDING, r.phase)
        r.go(250, 0.0); assertEquals(Phase.PAUSED, r.phase)
        r.go(60_000, 0.0); assertEquals(10_000L, r.elapsedMs)
        r.go(1500, 60.0); assertEquals(Phase.RIDING, r.phase)
        assertEquals(11_000L, r.elapsedMs)
    }

    @Test fun aShortStopDoesNotPause() {
        val r = started()
        r.go(5000, 60.0); r.go(750, 0.0); r.go(250, 60.0); r.go(750, 0.0)
        assertEquals(Phase.RIDING, r.phase)
    }

    @Test fun aLongSilenceCountsAsOneSecondAtMost() {
        val r = started()
        r.go(1500, 60.0); val before = r.elapsedMs
        t += 30_000; r.poll(t, 60.0, 0.0, 5)
        assertEquals(before + 1000, r.elapsedMs)
    }

    @Test fun losingContactPausesAndKeepsTheRide() {
        val r = started()
        r.go(10_000, 60.0); r.lost()
        assertEquals(Phase.PAUSED, r.phase)
        t += 600_000
        r.go(500, 60.0); assertEquals(Phase.RIDING, r.phase)
        assertEquals(10_000L, r.elapsedMs)
    }

    @Test fun pedallingOnAfterAFinishedRideStartsAnother() {
        val r = started()
        r.go(5000, 60.0); r.go(3250, 0.0); r.finish()
        repeat(5) { r.go(3000, 30.0); r.go(500, 0.0) }
        assertEquals("nudges don't add up", Phase.DONE, r.phase)
        r.go(5500, 80.0, 1.0, 5)
        assertEquals(Phase.RIDING, r.phase); assertTrue(r.elapsedMs < 1000)
        r.go(10_000, 80.0, 1.0, 5)
        assertTrue(r.elapsedMs in 10_000L..11_000L); assertEquals(80.0, r.averageRpm, 0.5); assertEquals(1, r.segments.size)
        r.go(3250, 0.0); assertEquals(Phase.PAUSED, r.phase)
    }

    @Test fun recordsStretchesAndTotals() {
        val r = started()
        r.go(60_000, 50.0, 0.0, 4); r.go(60_000, 70.0, 8.0, 10); r.go(1000, 60.0, null, null)
        assertEquals(listOf(0.0 to 4, 8.0 to 10), r.segments.map { it.incline to it.level })
        assertEquals(r.elapsedMs, r.segments.sumOf { it.ms })
        assertEquals(60.0, r.averageRpm, 0.1)
        assertEquals(8.0, r.highestIncline, 0.0)
        assertEquals(10, r.hardestLevel)
    }

    @Test fun countsDistanceInQuarterMileLaps() {
        val r = started()
        // 118.5 turns make a lap: at 60 rpm, just under two minutes.
        r.go(118_500, 60.0); assertEquals(0, r.laps); assertTrue(r.lapShare > 0.98)
        r.go(2000, 60.0); assertEquals(1, r.laps); assertTrue(r.lapShare < 0.02)
        r.go(118_500, 60.0); assertEquals(2, r.laps); assertEquals(0.5, r.miles, 0.01)
        assertEquals(4.94, r.mph(39.0), 0.01)
        r.go(3250, 0.0); r.finish(); r.reset()
        assertEquals(0.0, r.miles, 0.0); assertEquals(0, r.laps); assertEquals(0.0, r.lapShare, 0.0)
    }

    @Test fun finishOnlyFromPausedAndNewRideClears() {
        val r = started()
        r.go(5000, 60.0); r.finish(); assertEquals(Phase.RIDING, r.phase)
        r.go(3250, 0.0); r.finish(); assertEquals(Phase.DONE, r.phase)
        val end = r.elapsedMs
        r.go(2000, 60.0); assertEquals(Phase.DONE, r.phase); assertEquals(end, r.elapsedMs)
        r.reset(); assertEquals(Phase.READY, r.phase); assertEquals(0L, r.elapsedMs); assertEquals(0, r.segments.size)
    }

    @Test fun aRepeatedReadingMeansThePedalsAreStill() {
        // As it went on 25 December: a nudge, then 23 rpm, 4.80 and 19 W for 28 seconds.
        val h = Held()
        assertFalse(h.check(0, 32.0, 6.54, 20.0))
        val first = (1..112).first { h.check(it * 250L, 23.0, 4.8, 19.0) } * 250L
        assertTrue("$first", first in 2500..4000)
        // It moves again at the first change.
        assertFalse(h.check(30_000, 20.0, 3.45, 19.0))
    }

    @Test fun pedallingIsNeverTakenForStill() {
        val h = Held()
        // News once a turn at a slow 30 rpm, and whole numbers only outside a workout.
        for (i in 0..400) assertFalse(h.check(i * 250L, 30.0, 6.0 + (i / 8) % 7 / 100.0, 20.0))
        for (i in 0..400) assertFalse(h.check(200_000 + i * 250L, 30.0, 0.0, 20.0))
    }

    @Test fun aRealPlaceHasItsOwnLap() {
        val r = Ride(Equipment.ELLIPTICAL); r.lapOf(624.83)
        r.go(5250, 60.0)
        // 3.395 metres a second.
        r.go(180_000, 60.0); assertEquals(0, r.laps); assertEquals(r.metres / 624.83, r.lapShare, 1e-9)
        r.go(10_000, 60.0); assertEquals(1, r.laps); assertEquals(r.metres - 624.83, r.lapShare * 624.83, 1e-6)
        // Another world keeps the laps done and starts a new one, without touching the miles.
        val miles = r.miles
        r.lapOf(Ride.LAP_METRES); assertEquals(1, r.laps); assertEquals(0.0, r.lapShare, 1e-9); assertEquals(0.0, r.along, 1e-9); assertEquals(miles, r.miles, 0.0)
        r.go(120_000, 60.0); assertEquals(2, r.laps)
        r.lost(); r.finish()
        // A finished ride keeps its count.
        r.lapOf(624.83); assertEquals(2, r.laps)
        r.reset(); assertEquals(0, r.laps); assertEquals(0.0, r.along, 0.0)
    }
}
