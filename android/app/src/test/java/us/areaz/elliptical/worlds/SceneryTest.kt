package us.areaz.elliptical.worlds

import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneryTest {
    private val world = World.of("seth-low")!!
    private val trail = trail(world)
    private val made = Scenery(trail, world)
    private fun corner(b: ByteBuffer, i: Int, step: Int) = FloatArray(3) { b.getFloat(i * step + it * 4) }

    @Test fun theGroundFollowsTheLandAndFillsItsBlocks() {
        assertEquals(made.ground.limit() / 16, made.blocks.sumOf { it.count })
        assertTrue("${made.ground.limit() / 48} triangles", made.ground.limit() / 48 < 90_000)
        for (b in made.blocks) {
            assertEquals(0, b.count % 3)
            for (i in b.from until b.from + b.count) {
                val (x, y, z) = corner(made.ground, i, 16)
                assertTrue(hypot(x - b.x, z - b.z) <= Scenery.CELL * Scenery.CELLS * 0.708)
                assertEquals(made.up(x.toDouble(), -z.toDouble()), y.toDouble(), 0.01)
            }
        }
    }

    /** The side that shows is the one that turns the right way round on screen. */
    @Test fun wallsFaceOutwards() {
        val b = trail.buildings.first { b -> b.points.size == 8 && b.height > 5 &&
            trail.buildings.none { it !== b && it.west < b.east && it.east > b.west && it.south < b.north && it.north > b.south } }
        val x = (b.west + b.east) / 2; val z = -(b.south + b.north) / 2
        var seen = 0
        for (i in 0 until made.walls.limit() / 28 step 3) {
            val (p, q, r) = List(3) { corner(made.walls, i + it, 28) }
            if (listOf(p, q, r).any { it[0] < b.west - 0.01 || it[0] > b.east + 0.01 || -it[2] < b.south - 0.01 || -it[2] > b.north + 0.01 }) continue
            // Roofs lean, so only walls count here.
            if (made.walls.getFloat(i * 28 + 24) == 0f) continue
            // Across the triangle, pointing at whoever sees it turn anticlockwise.
            val nx = (q[1] - p[1]) * (r[2] - p[2]) - (q[2] - p[2]) * (r[1] - p[1]); val nz = (q[0] - p[0]) * (r[1] - p[1]) - (q[1] - p[1]) * (r[0] - p[0])
            assertTrue(nx * (p[0] - x) + nz * (p[2] - z) > 0); seen++
        }
        assertEquals(8, seen)
    }

    @Test fun nothingStandsInTheWay() {
        for (i in 0 until made.solids.limit() / 16) {
            val (x, y, z) = corner(made.solids, i, 16)
            // Only the arch goes over it.
            if (y - made.up(x.toDouble(), -z.toDouble()) < 2.5) assertTrue("$x $z", made.off(x.toDouble(), -z.toDouble()) > 0.9)
        }
        for (t in made.trees { 12f }) assertTrue(made.off(t.x, -t.z) > 1.3 && t.size > 0.2 && t.view in 0..3)
        assertEquals(trail.trees.size, made.trees { 12f }.size)
        assertTrue(abs(made.up(trail.at(0.0).x, trail.at(0.0).y)) < 1e-9)
    }

    @Test fun carsKeepClearOfTreesAndOfEachOther() {
        assertTrue("${made.cars.size} cars", made.cars.size in 40..220)
        val trees = made.trees { 12f }
        // Beside the rider no tree stands on a road or in the way, and elsewhere hardly any does.
        val lost = trees.filter { t -> trail.streets.any { it.close(t.x, -t.z, it.width / 2.0) && it.away(t.x, -t.z) < it.width / 2 } }
        assertTrue("${lost.size} on roads, ${lost.count { made.off(it.x, -it.z) < 8 }} by the loop", lost.size <= 6 && lost.none { made.off(it.x, -it.z) < 8 })
        assertTrue("nearest ${trees.minOf { made.off(it.x, -it.z) }}", trees.all { made.off(it.x, -it.z) > 1.2 })
        for (c in made.cars) {
            val (x, y, dx, dy) = c
            for (t in trees) assertTrue(abs((t.x - x) * dx + (-t.z - y) * dy) > 2.9 || abs((t.x - x) * dy - (-t.z - y) * dx) > 1.5)
            assertTrue(made.cars.all { it === c || hypot(it[0] - x, it[1] - y) > 1.9 })
            assertTrue(trail.buildings.none { it.close(x, y, 1.0) && it.away(x, y) < 1.0 })
        }
    }

    @Test fun theArchTheBenchesAndTheTowersAreThere() {
        val b = made.solids; val many = HashMap<Int, Int>()
        for (i in 0 until b.limit() / 16) { val c = (b.get(i * 16 + 12).toInt() and 255 shl 16) or (b.get(i * 16 + 13).toInt() and 255 shl 8) or (b.get(i * 16 + 14).toInt() and 255); many.merge(c, 1, Int::plus) }
        // The top of a box keeps its colour: violet and orange of the arch, wood, red roofs.
        for (c in listOf(0x6B3DF0, 0xFF8A34, 0x8A6A48, 0xD8362F)) assertTrue("%06x".format(c), (many[c] ?: 0) >= 6)
    }
}
