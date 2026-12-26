package us.areaz.elliptical.worlds

import java.io.File
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class TrailTest {
    private val files = File("src/main/assets/trails").listFiles { f -> f.name.endsWith(".trail") }!!.sortedBy { it.name }
    private val all = files.map { Trail.read(it.readText()) }
    private val seth = all.single { it.id == "seth-low" }
    private fun far(a: Trail.Spot, b: Trail.Spot) = hypot(a.x - b.x, a.y - b.y)
    private fun bend(a: Trail.Spot, b: Trail.Spot) = (b.heading - a.heading).mod(2 * PI).let { if (it > PI) it - 2 * PI else it }

    @Test fun theLoopCloses() {
        for (t in all) for (s in listOf(0.0, 1.0, t.lap / 3, t.lap - 0.001)) for (k in listOf(-2, 1, 50)) {
            assertEquals(0.0, far(t.at(s), t.at(s + k * t.lap)), 1e-6); assertEquals(0.0, bend(t.at(s), t.at(s + k * t.lap)), 1e-6)
        }
        // Tiny amounts below 0 must not fall off the end.
        for (t in all) assertEquals(0.0, far(t.at(0.0), t.at(-1e-300)), 1e-6)
    }

    @Test fun theSeamIsAsSmoothAsTheRest() {
        for (t in all) {
            val step = 0.05
            // From before the seam to after it, and then all the way round.
            for (i in -200..(t.lap / step).toInt() + 200) {
                val a = t.at(i * step); val b = t.at((i + 1) * step)
                assertEquals("at ${i * step}", step, far(a, b), 0.0001)
                // It also faces the way it goes, and no turn is tighter than 1.5 m.
                assertTrue(abs(bend(a, b)) <= step / 1.5 + 1e-9)
                val h = a.heading + bend(a, b) / 2
                assertEquals(step * sin(h), b.x - a.x, 0.001); assertEquals(step * cos(h), b.y - a.y, 0.001)
                assertTrue(abs(b.up - a.up) < 0.02)
            }
            // The seam is on a straight.
            assertEquals(0.0, bend(t.at(t.lap - 1), t.at(1.0)), 1e-6)
        }
    }

    @Test fun aLapIsTheRealDistance() {
        for (t in all) {
            var walked = 0.0
            val n = 20000
            for (i in 0 until n) walked += far(t.at(t.lap * i / n), t.at(t.lap * (i + 1) / n))
            assertEquals(t.lap, walked, 0.01)
            assertEquals(1.0, t.lap / t.real, 0.01)
        }
        assertEquals(624.8, seth.lap, 0.1)
    }

    @Test fun lapsAreCountedByTheLoop() {
        val l = seth.lap
        assertEquals(0, seth.laps(0.0)); assertEquals(0.0, seth.lapShare(0.0), 0.0)
        assertEquals(0, seth.laps(402.336)); assertEquals(402.336 / l, seth.lapShare(402.336), 1e-9)
        assertEquals(0, seth.laps(l - 0.01)); assertEquals(1, seth.laps(l)); assertEquals(0.0, seth.lapShare(l), 0.0)
        assertEquals(3, seth.laps(3.25 * l)); assertEquals(0.25, seth.lapShare(3.25 * l), 1e-9)
        for (i in 0..5000) { val m = i * 1.7; val s = seth.lapShare(m); assertTrue(s >= 0 && s < 1); assertEquals(m, (seth.laps(m) + s) * l, 1e-6) }
    }

    @Test fun theLoopKeepsOffBuildingsStreetsWaterAndTrunks() {
        for (t in all) for (i in 0..(t.lap * 4).toInt()) {
            val p = t.at(i / 4.0)
            for (b in t.buildings) assertTrue("building at ${i / 4}", !b.close(p.x, p.y, 1.5) || b.away(p.x, p.y) >= 1.5)
            for (s in t.streets) assertTrue("${s.name} at ${i / 4}", s.away(p.x, p.y) >= s.width / 2)
            for (a in t.areas) assertFalse(a.kind == "water" && a.holds(p.x, p.y))
            for (o in t.trees) assertTrue(hypot(o.x - p.x, o.y - p.y) > 1.4)
        }
    }

    @Test fun theLoopGoesOnceAroundThePark() {
        for (t in all) {
            val park = t.areas.single { it.main }
            for (k in park.points.indices step 2) {
                var turned = 0.0; var last = 0.0
                for (i in 0..2000) {
                    val p = t.at(t.lap * i / 2000); val a = kotlin.math.atan2(p.y - park.points[k + 1], p.x - park.points[k])
                    if (i > 0) turned += (a - last + 3 * PI).mod(2 * PI) - PI
                    last = a
                }
                assertEquals(2 * PI, abs(turned), 1e-6)
            }
        }
    }

    @Test fun distancesToShapesAreRight() {
        val b = Trail.Building("yes", 7f, true, floatArrayOf(0f, 0f, 10f, 0f, 10f, 10f, 0f, 10f))
        assertEquals(0.0, b.away(5.0, 5.0), 0.0); assertEquals(3.0, b.away(13.0, 5.0), 1e-9); assertEquals(5.0, b.away(-3.0, -4.0), 1e-9)
        assertTrue(b.holds(9.9, 0.1)); assertFalse(b.holds(10.1, 5.0)); assertFalse(b.close(13.0, 5.0, 2.9)); assertTrue(b.close(13.0, 5.0, 3.1))
        // A street is a line: it isn't closed from its end back to its beginning.
        val s = Trail.Street("", "residential", 9f, true, floatArrayOf(0f, 0f, 10f, 0f, 10f, 10f))
        assertEquals(5.0, s.away(5.0, 5.0), 1e-9); assertEquals(4.0, s.away(2.0, 4.0), 1e-9)
    }

    @Test fun itKnowsWhatIsNear() {
        val p = seth.at(0.0); val n = seth.near(p.x, p.y, 40.0)
        // A lap starts on Bay Parkway.
        assertTrue(n.streets.any { it.name == "Bay Parkway" }); assertFalse(n.streets.any { it.name == "West 12th Street" })
        assertTrue(n.areas.any { it.main }); assertTrue(n.buildings.isNotEmpty() && n.trees.isNotEmpty())
        // Exactly those within reach, none left out.
        assertEquals(seth.buildings.filter { it.away(p.x, p.y) <= 40 }, n.buildings); assertTrue(n.trees.all { hypot(it.x - p.x, it.y - p.y) <= 40 })
        assertEquals(setOf("Avenue P", "West 12th Street", "Bay Parkway", "Stillwell Avenue"),
            (0..624).flatMap { s -> seth.at(s.toDouble()).let { seth.near(it.x, it.y, 6.0) }.streets.map(Trail.Street::name) }.toSet())
    }

    @Test fun theSameFileIsAlwaysTheSameTrail() {
        for ((f, t) in files.zip(all)) {
            val u = Trail.read(f.readText())
            assertEquals(t.lap, u.lap, 0.0); assertEquals(t.buildings.size, u.buildings.size)
            for (i in 0..1000) { val a = t.at(i * 0.7); val b = u.at(i * 0.7); assertEquals(listOf(a.x, a.y, a.heading, a.up), listOf(b.x, b.y, b.heading, b.up)) }
        }
    }

    @Test fun aBrokenFileIsRefused() {
        val text = files[0].readText()
        assertThrows(IllegalArgumentException::class.java) { Trail.read("hello") }
        val lines = text.lines(); val k = lines.indexOfFirst { it.startsWith("loop") } + 2
        assertThrows(IllegalArgumentException::class.java) { Trail.read(lines.filterIndexed { i, _ -> i != k }.joinToString("\n")) }
    }
}
