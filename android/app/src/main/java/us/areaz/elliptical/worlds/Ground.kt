package us.areaz.elliptical.worlds

import java.nio.ByteBuffer
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** The ground: flat layers, each on top of the one before, cut into squares so they follow the lie of the land. */
internal class Ground(private val trail: Trail, private val land: World, private val scenery: Scenery) {
    private val bags = HashMap<Pair<Int, Int>, Bag>()

    /** Lays down a convex piece. */
    private fun lay(p: DoubleArray, c: Int, grain: Int = 200) {
        fun all(k: Int) = (k until p.size step 2).map { p[it] }
        for (i in floor(all(0).min() / Scenery.CELL).toInt()..floor(all(0).max() / Scenery.CELL).toInt())
            for (j in floor(all(1).min() / Scenery.CELL).toInt()..floor(all(1).max() / Scenery.CELL).toInt()) {
                var q = cut(p, 0, i * Scenery.CELL, true); q = cut(q, 0, (i + 1) * Scenery.CELL, false)
                q = cut(q, 1, j * Scenery.CELL, true); q = cut(q, 1, (j + 1) * Scenery.CELL, false)
                if (q.size < 6) continue
                val bag = bags.getOrPut(Math.floorDiv(i, Scenery.CELLS) to Math.floorDiv(j, Scenery.CELLS)) { Bag(16) }
                for (k in 2 until q.size / 2) for (n in intArrayOf(0, k - 1, k)) {
                    val x = q[2 * n]; val y = q[2 * n + 1]
                    bag.next().putFloat(x.toFloat()).putFloat(scenery.up(x, y).toFloat()).putFloat(-y.toFloat()).colour(c, grain)
                }
            }
    }

    /** What is left of a convex piece on one side of a line across the map. */
    private fun cut(p: DoubleArray, axis: Int, at: Double, above: Boolean): DoubleArray {
        val n = p.size / 2
        fun inside(i: Int) = if (above) p[2 * i + axis] >= at else p[2 * i + axis] <= at
        if ((0 until n).all(::inside)) return p
        val out = ArrayList<Double>(p.size + 4)
        for (i in 0 until n) {
            val j = (i + 1) % n
            if (inside(i)) { out += p[2 * i]; out += p[2 * i + 1] }
            if (inside(i) != inside(j)) {
                val t = (at - p[2 * i + axis]) / (p[2 * j + axis] - p[2 * i + axis])
                val o = p[2 * i + 1 - axis] + t * (p[2 * j + 1 - axis] - p[2 * i + 1 - axis])
                if (axis == 0) { out += at; out += o } else { out += o; out += at }
            }
        }
        return out.toDoubleArray()
    }

    /** A strip along a line, with round joints. */
    private fun strip(points: FloatArray, wide: Double, c: Int, closed: Boolean = false, grain: Int = 200) {
        val n = points.size / 2; val h = wide / 2
        for (i in 0 until if (closed) n else n - 1) {
            val j = (i + 1) % n
            val ax = points[2 * i].toDouble(); val ay = points[2 * i + 1].toDouble(); val bx = points[2 * j].toDouble(); val by = points[2 * j + 1].toDouble()
            val l = hypot(bx - ax, by - ay); if (l < 0.01) continue
            val sx = (by - ay) / l * h; val sy = -(bx - ax) / l * h
            lay(doubleArrayOf(ax + sx, ay + sy, bx + sx, by + sy, bx - sx, by - sy, ax - sx, ay - sy), c, grain)
        }
        if (wide > 0.5) for (i in (if (closed) 0 else 1) until if (closed) n else n - 1)
            lay(DoubleArray(20) { k -> val a = k / 2 * Math.PI / 5; points[2 * i + k % 2] + h * if (k % 2 == 0) cos(a) else sin(a) }, c, grain)
    }

    /** Short bars along a line: [long] of every [each] metres, [wide] across. */
    private fun bars(points: FloatArray, long: Double, each: Double, wide: Double, c: Int, ok: (Double, Double) -> Boolean = { _, _ -> true }) {
        for (i in 0 until points.size / 2 - 1) {
            val ax = points[2 * i].toDouble(); val ay = points[2 * i + 1].toDouble()
            val l = hypot(points[2 * i + 2] - ax, points[2 * i + 3] - ay); if (l < long) continue
            val dx = (points[2 * i + 2] - ax) / l; val dy = (points[2 * i + 3] - ay) / l
            for (k in 0 until floor((l + each - long) / each).toInt()) {
                val s = k * each + long / 2; if (s + long / 2 > l + 0.01) continue
                bar(ax + dx * s, ay + dy * s, dx, dy, long, wide, c, ok)
            }
        }
    }

    /** The same line [o] metres to the right. */
    private fun beside(p: FloatArray, o: Double): FloatArray {
        val n = p.size / 2
        return FloatArray(p.size) { k ->
            val i = k / 2; val a = max(0, i - 1); val b = min(n - 1, i + 1)
            val dx = p[2 * b] - p[2 * a]; val dy = p[2 * b + 1] - p[2 * a + 1]; val l = max(hypot(dx, dy), 0.01f)
            (p[k] + o * if (k % 2 == 0) dy / l else -dx / l).toFloat()
        }
    }

    private fun bar(x: Double, y: Double, dx: Double, dy: Double, long: Double, wide: Double, c: Int, ok: (Double, Double) -> Boolean = { _, _ -> true }) {
        if (!ok(x, y)) return
        val a = long / 2; val b = wide / 2
        lay(doubleArrayOf(x - dx * a + dy * b, y - dy * a - dx * b, x + dx * a + dy * b, y + dy * a - dx * b,
            x + dx * a - dy * b, y + dy * a + dx * b, x - dx * a - dy * b, y - dy * a + dx * b), c, 0)
    }

    private fun layers() {
        val everything = trail.buildings + trail.streets
        val west = everything.minOf { it.west }; val east = everything.maxOf { it.east }; val south = everything.minOf { it.south }; val north = everything.maxOf { it.north }
        lay(doubleArrayOf(west, south, east, south, east, north, west, north), land.ground)
        for (a in trail.areas) {
            val c = when (a.kind) {
                "park", "grass", "garden" -> GRASS
                "water" -> 0x5CB8DD
                "playground" -> SAND
                "pitch" -> when (a.name) { "basketball" -> 0x4C9CC4; "american_handball" -> 0x5AA88F; else -> 0x57AE5B }
                else -> 0xBFC4A8
            }
            for (k in a.corners.indices step 3) lay(DoubleArray(6) { a.points[2 * a.corners[k + it / 2] + it % 2].toDouble() }, c)
            if (a.kind == "playground") checks(a)
            if (a.kind == "pitch") strip(a.points, 0.12, 0xF4F6F2, closed = true, grain = 0)
        }
        for (p in trail.paths) if (!p.crossing) strip(p.points, 2.2, if (p.surface == "asphalt") 0xB4B6B4 else PAVING)
        // Mulch around the trees along the street.
        val park = trail.areas.filter { it.kind == "park" }
        for ((x, y) in scenery.spots) if (park.none { it.holds(x, y) })
            lay(DoubleArray(16) { k -> val a = k / 2 * Math.PI / 4 + 0.39; if (k % 2 == 0) x + 1.15 * cos(a) else y + 1.15 * sin(a) }, 0x9A7B57)
        val streets = trail.streets
        for (s in streets) strip(s.points, s.width + 0.4, 0xD2CFC6, grain = 60)
        for (s in streets) strip(s.points, s.width.toDouble(), ROAD)
        // The middle line stops where another street comes in.
        fun clear(s: Trail.Street, x: Double, y: Double) = streets.none { it !== s && it.name != s.name && it.close(x, y, it.width / 2.0 + 3) && it.away(x, y) < it.width / 2 + 3 }
        for (s in streets) if (s.width > 14) {
            // Wide ones have two yellow lines, and white dashes between the lanes. Side streets go one way and have none.
            for (o in listOf(-0.16, 0.16)) bars(beside(s.points, o), 2.0, 2.0, 0.11, 0xD9A93C) { x, y -> clear(s, x, y) }
            for (o in listOf(-1, 1)) bars(beside(s.points, o * (s.width / 4 - 0.6)), 2.8, 8.5, 0.12, 0xE4E3DC) { x, y -> clear(s, x, y) }
        }
        for (p in trail.paths) if (p.crossing) bars(p.points, 0.5, 1.1, 3.0, 0xF2F2EE)
        // The rider's own way, with a joint in the paving now and then to show the speed.
        val steps = ceil(trail.lap / 1.5).toInt()
        val line = FloatArray(steps * 2) { val p = trail.at(it / 2 * trail.lap / steps); (if (it % 2 == 0) p.x else p.y).toFloat() }
        strip(line, Scenery.WAY, land.path, closed = true)
        for (k in 0 until steps) { val p = trail.at(k * trail.lap / steps); bar(p.x, p.y, sin(p.heading), cos(p.heading), 0.05, Scenery.WAY, 0xB4AFA4) }
    }

    /** The black and white squares of the play area, over the southern part of it. */
    private fun checks(a: Trail.Area) {
        val top = a.south + (a.north - a.south) * 0.62; val size = 2.0
        for (k in a.corners.indices step 3) {
            val p = cut(DoubleArray(6) { a.points[2 * a.corners[k + it / 2] + it % 2].toDouble() }, 1, top, false)
            for (i in floor(a.west / size).toInt()..floor(a.east / size).toInt()) for (j in floor(a.south / size).toInt()..floor(top / size).toInt()) {
                var q = cut(p, 0, i * size, true); if (q.size >= 6) q = cut(q, 0, (i + 1) * size, false)
                if (q.size >= 6) q = cut(q, 1, j * size, true); if (q.size >= 6) q = cut(q, 1, (j + 1) * size, false)
                if (q.size >= 6) lay(q, if ((i + j) % 2 == 0) 0xE4E4E0 else 0x70757C, 60)
            }
        }
    }

    /** Everything laid down, square by square, and where each one is in it. */
    fun make(where: (List<Scenery.Block>) -> Unit): ByteBuffer { layers(); return together(bags, where) }

    private companion object {
        const val GRASS = 0x6E9B4B
        const val PAVING = 0xC4C0B5
        const val ROAD = 0x686B70
        const val SAND = 0xDDBE93
    }
}
