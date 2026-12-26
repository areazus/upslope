package us.areaz.elliptical.workouts

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import us.areaz.elliptical.machine.Control
import us.areaz.elliptical.machine.Equipment
import us.areaz.elliptical.machine.Setting
import us.areaz.elliptical.ride.Ride
import us.areaz.elliptical.ui.FindView

class GuideTest {
    private val plan = Workout.ALL.first { it.id == "intervals-20" }
    private val level = Setting.RESISTANCE; private val ramp = Setting.INCLINE

    /** A machine that takes one step with every reading, like the real one but quicker. */
    private inner class Pretend(val guide: Guide = Guide(plan, Equipment.ELLIPTICAL)) {
        val at = hashMapOf(level to 1.0, ramp to 0.0); val goals = HashMap<Setting, Int>(); var aims = 0
        fun go(from: Double, seconds: Double) { var t = from; while (t < from + seconds) { read(t); t += 0.25 } }
        fun read(t: Double) {
            for ((f, g) in goals.toMap()) { val v = at.getValue(f); if (v == g.toDouble()) goals.remove(f) else at[f] = v + if (g > v) 1 else -1 }
            guide.follow(t, at.mapValues { (f, v) -> Control(v, true, Equipment.ELLIPTICAL.range(f)) }, goals::containsKey) { f, v -> goals[f] = v; aims++ }
        }
        /** A press takes over from the plan, as on the machine. */
        fun press(f: Setting, by: Int) { goals.remove(f); at[f] = at.getValue(f) + by }
    }

    @Test fun theWorkoutsMakeSense() {
        assertEquals(17, Workout.ALL.map { it.id }.toSet().size); assertEquals(17, Workout.ALL.map { it.video }.toSet().size)
        for (w in Workout.ALL) {
            assertEquals(0, w.parts.first().at)
            assertTrue(w.parts.zipWithNext().all { (a, b) -> b.at - a.at >= 10 } && w.end > w.parts.last().at && w.end <= w.minutes * 60 + 30)
            assertTrue(w.parts.all { it.level in 1..13 && it.ramp in 0..5 && it.name.length <= 15 })
            assertTrue(w.id, w.video.length == 11 && '|' !in w.id)
        }
    }

    @Test fun setsEachPartInTime() {
        val m = Pretend(); m.go(0.0, 199.0); assertEquals(3.0, m.at[level]); assertEquals(1.0, m.at[ramp])
        m.go(200.0, 5.0); assertEquals(6.0, m.at[level]); assertEquals(3.0, m.at[ramp])
        val n = m.aims; m.go(205.0, 100.0); assertEquals("asks once for each part", n, m.aims)
        m.go(321.0, 5.0); assertEquals(3.0, m.at[level])
        m.go(1233.0, 8.0); assertEquals(1.0, m.at[level]); assertEquals(0.0, m.at[ramp]); assertTrue(m.guide.over(1233.0))
    }

    @Test fun whatTheRiderChangesStays() {
        val m = Pretend(); m.go(200.0, 10.0); m.press(level, 1); m.go(210.0, 5.0)
        assertEquals(7.0, m.at[level]); assertEquals(1, m.guide.offset(level)); assertEquals(0, m.guide.offset(ramp)); assertEquals(4, m.guide.goal(level, 3))
        m.go(321.0, 5.0); assertEquals(4.0, m.at[level]); m.go(377.0, 5.0); assertEquals(7.0, m.at[level])
        // Pressed while it was still on its way.
        m.go(497.0, 0.5); m.press(level, -1); m.go(498.0, 5.0); val now = m.at.getValue(level); assertEquals((now - 3).toInt(), m.guide.offset(level))
        m.go(570.0, 5.0); assertEquals(now + 3, m.at[level])
    }

    @Test fun neverLeavesTheRange() {
        val m = Pretend(); m.go(200.0, 10.0); repeat(5) { m.press(level, -1) }; m.press(ramp, -8); m.go(210.0, 2.0)
        assertEquals(1.0, m.at[level]); m.go(321.0, 6.0); assertEquals(1.0, m.at[level]); assertEquals(-5.0, m.at[ramp])
        m.go(377.0, 6.0); assertEquals(1.0, m.at[level]); assertEquals(-5.0, m.at.getValue(ramp), 0.01)
    }

    @Test fun theControllersOwnResetIsNotTheRider() {
        val m = Pretend(); m.go(200.0, 10.0); m.at[level] = 0.0; m.read(211.0); assertEquals(0, m.guide.offset(level))
        m.at[level] = 6.0; m.go(212.0, 5.0); assertEquals(0, m.guide.offset(level))
    }

    @Test fun goingBackInTheVideoGoesBackInThePlan() {
        val m = Pretend(); m.go(200.0, 10.0); m.go(100.0, 5.0); assertEquals(3.0, m.at[level])
    }

    @Test fun aPressDuringAChangeCounts() {
        val m = Pretend(); m.go(0.0, 199.0); m.read(200.0); m.read(200.25)
        assertTrue(m.at.getValue(level) < 6); assertTrue(m.guide.tap(level, 1) { f, v -> m.goals[f] = v })
        m.go(200.5, 6.0); assertEquals(7.0, m.at[level]); assertEquals(1, m.guide.offset(level))
        m.go(321.0, 5.0); assertEquals(4.0, m.at[level])
    }

    @Test fun aNewConnectionKeepsWhatTheRiderChanged() {
        val m = Pretend(); m.go(200.0, 10.0); m.press(level, 2); m.go(210.0, 2.0)
        m.goals.clear(); m.at[level] = 1.0; m.guide.renew(); m.go(212.0, 9.0)
        assertEquals(8.0, m.at[level]); assertEquals(2, m.guide.offset(level))
    }

    @Test fun thePlanHasNoSayBeforeOrAfter() {
        val m = Pretend(); assertTrue(!m.guide.tap(level, 1) { _, _ -> }); m.go(1233.0, 8.0); assertTrue(!m.guide.tap(level, 1) { _, _ -> })
    }

    @Test fun choosingAVideoHoldsTheRideOff() {
        val r = Ride(Equipment.ELLIPTICAL); r.choosing = true
        for (t in 0L..8000L step 250) r.poll(t, 60.0, 0.0, 3)
        assertEquals(Ride.Phase.READY, r.phase); r.choosing = false; r.armed = true; r.poll(8250, 60.0, 0.0, 3); assertEquals(Ride.Phase.RIDING, r.phase)
    }

    @Test fun knowsAVideoFromItsAddress() {
        assertEquals("d2LyH1DupIA", FindView.video("https://m.youtube.com/watch?v=d2LyH1DupIA"))
        assertEquals("d2LyH1DupIA", FindView.video("https://m.youtube.com/watch?app=x&v=d2LyH1DupIA&t=3s"))
        assertEquals("d2LyH1DupIA", FindView.video("https://m.youtube.com/shorts/d2LyH1DupIA"))
        assertNull(FindView.video("https://m.youtube.com/results?search_query=v=d2LyH1DupIA")); assertNull(FindView.video("https://m.youtube.com/watch?v=short"))
    }
}
