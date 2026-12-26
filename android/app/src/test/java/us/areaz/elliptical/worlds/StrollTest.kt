package us.areaz.elliptical.worlds

import kotlin.math.hypot
import kotlin.math.min
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StrollTest {
    private val world = World.of("seth-low")!!
    private val trail = trail(world)

    @Test fun theyWaveInTurnsAndLeaveRoom() {
        val made = Scenery(trail, world); val trees = made.trees { 12f }
        val walk = Stroll(trail, Random(4)); var rider = 0.0; val dt = 0.04
        val waves = ArrayList<Boolean>(); var before: Stroll.Person? = null; var nearest = 9.0; var high = 0.0; var tree = 9.0; var steps = 0
        repeat(60_000) {
            rider += 3.4 * dt; walk.step(dt, rider)
            val w = walk.waver
            if (w != null && before == null) waves += w.lady
            before = w
            val eye = trail.at(rider); val room = walk.room(rider)
            val ex = eye.x - kotlin.math.cos(eye.heading) * room; val ey = eye.y + kotlin.math.sin(eye.heading) * room
            for (p in walk.both) {
                nearest = min(nearest, hypot(p.x - ex, p.y - ey))
                if (steps % 10 == 0) tree = min(tree, trees.minOf { hypot(it.x - p.x, -it.z - p.y) })
                // One foot is always on the ground and neither goes into it.
                val soles = listOf(Stroll.SHIN_L, Stroll.SHIN_R).map { b -> p.spot(b, 0.0, -Stroll.SHIN, 0.05)[1] }
                assertTrue("$soles", soles.min() in -0.03..0.09)
                if (p === w && walk.gap(rider) in 2.0..8.0) high = maxOf(high, p.spot(Stroll.HAND_R, 0.0, -0.29, 0.0)[1] - p.spot(Stroll.HEAD, 0.0, 0.1, 0.0)[1])
            }
            steps++
        }
        assertTrue("${waves.size} meetings", waves.size in 12..25)
        assertTrue(true in waves && false in waves)
        assertTrue(waves.windowed(3).none { it.toSet().size == 1 })
        assertTrue("$nearest m from the rider", nearest > 1.0)
        assertTrue("$tree m from a tree", tree > 0.4)
        assertTrue("hand $high", high > 0.0)
    }

    @Test fun bodiesAreWhole() {
        for (p in Stroll(trail).both) {
            val b = p.shape(); assertEquals(0, b.limit() % 60)
            assertTrue("${b.limit() / 60} triangles", b.limit() / 60 in 1000..6000)
            for (i in 0 until b.limit() / 20) assertTrue(b.get(i * 20 + 15).toInt() in 0 until Stroll.BONES)
        }
    }

    /** Not the same place every lap, nor at the start of every ride. */
    @Test fun theMeetingsAreAllOverThePark() {
        val firsts = (0 until 40).map { Stroll(trail, Random(it)).s }
        assertTrue(firsts.all { it in 80.0..trail.lap - 80 } && firsts.max() - firsts.min() > 300)
        val walk = Stroll(trail, Random(1)); var rider = 0.0; var before = walk.gap(rider); val met = ArrayList<Double>()
        repeat(40_000) { rider += 3.4 * 0.04; walk.step(0.04, rider); val g = walk.gap(rider); if (before > 0 && g <= 0 && g > -5) met += rider.mod(trail.lap); before = g }
        assertTrue("$met", met.size >= 8 && met.zipWithNext().all { (a, b) -> kotlin.math.abs(a - b) > 100 })
    }
}
