package us.areaz.elliptical.worlds

import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sin

/** What stands up by itself: the park fence, parked cars, benches, signals, the playground and the arch at the start.
 * Of these the maps give only where the fence line, the crossings and the playground are. */
internal class Solids(private val trail: Trail, private val land: World, private val scenery: Scenery, private val buildings: Buildings) {
    /** Middle and direction of every parked car. */
    val cars = ArrayList<DoubleArray>()
    /** The iron bars between the fence posts: flat sheets, with metres along and up. The renderer cuts the gaps. */
    val bars = Bag(20)
    private val piles = HashMap<Pair<Int, Int>, Bag>()
    private val inner = trail.paths.filter { !it.crossing }
    private val crossings = trail.paths.filter { it.crossing }

    /** All of them, square by square, and where each one is in it. */
    fun make(where: (List<Scenery.Block>) -> Unit): ByteBuffer {
        fence(); park(); signals(); lamps(); benches(); towers(); arch(); doorsteps()
        return together(piles, where)
    }

    /** The fence around the park, open where a path goes in. */
    private fun fence() {
        if (land.fence != null) for (a in trail.areas) if (a.main) { val gates = gates(a, inner); for (i in 0 until a.points.size / 2) {
            val j = (i + 1) % (a.points.size / 2)
            val ax = a.points[2 * i].toDouble(); val ay = a.points[2 * i + 1].toDouble()
            val l = hypot(a.points[2 * j] - ax, a.points[2 * j + 1] - ay); if (l < 1) continue
            val dx = (a.points[2 * j] - ax) / l; val dy = (a.points[2 * j + 1] - ay) / l
            val n = max(1, (l / 2.5).roundToInt()); val each = l / n
            for (k in 0 until n) {
                val s = (k + 0.5) * each; val x = ax + dx * s; val y = ay + dy * s
                // Open where a path goes in, and never on the rider's way.
                val gate = gates.any { (gx, gy) -> hypot(gx - x, gy - y) < 2.2 } || scenery.off(x, y) < Scenery.WAY / 2 + 0.3
                if (gate) continue
                box(ax + dx * k * each, ay + dy * k * each, dx, dy, 0.07, 0.07, -0.1, FENCE + 0.08, land.fence)
                box(x, y, dx, dy, each, 0.26, -0.15, 0.14, 0xB9B4A8)
                for ((m, h) in listOf(0 to 0, 1 to 0, 1 to 1, 0 to 0, 1 to 1, 0 to 1)) {
                    val px = ax + dx * (k + m) * each; val py = ay + dy * (k + m) * each
                    bars.next().putFloat(px.toFloat()).putFloat((scenery.up(px, py) + 0.14 + h * (FENCE - 0.14)).toFloat()).putFloat(-py.toFloat())
                        .putFloat((m * each).toFloat()).putFloat((h * (FENCE - 0.14)).toFloat())
                }
            }
        } }
    }

    /** Where paths go through the edge of a place. */
    private fun gates(a: Trail.Area, paths: List<Trail.Path>): List<Pair<Double, Double>> {
        val out = ArrayList<Pair<Double, Double>>(); val q = a.points; val n = q.size / 2
        for (p in paths) for (k in 0 until p.points.size / 2 - 1) for (i in 0 until n) {
            val j = (i + 1) % n; val o = p.points
            val rx = (o[2 * k + 2] - o[2 * k]).toDouble(); val ry = (o[2 * k + 3] - o[2 * k + 1]).toDouble(); val sx = (q[2 * j] - q[2 * i]).toDouble(); val sy = (q[2 * j + 1] - q[2 * i + 1]).toDouble()
            val d = rx * sy - ry * sx; if (abs(d) < 1e-6) continue
            val wx = (q[2 * i] - o[2 * k]).toDouble(); val wy = (q[2 * i + 1] - o[2 * k + 1]).toDouble()
            val t = (wx * sy - wy * sx) / d; val u = (wx * ry - wy * rx) / d
            if (t in 0.0..1.0 && u in 0.0..1.0) out += o[2 * k] + t * rx to o[2 * k + 1] + t * ry
        }
        return out
    }

    /** Cars at the kerb, clear of corners and crossings. */
    private fun park() {
        for (s in trail.streets) if (s.width > 8) for (i in 0 until s.points.size / 2 - 1) {
            val ax = s.points[2 * i].toDouble(); val ay = s.points[2 * i + 1].toDouble()
            val l = hypot(s.points[2 * i + 2] - ax, s.points[2 * i + 3] - ay); if (l < 6) continue
            val dx = (s.points[2 * i + 2] - ax) / l; val dy = (s.points[2 * i + 3] - ay) / l
            for (side in listOf(-1, 1)) for (k in 0 until (l / 5.5).toInt()) {
                val o = side * (s.width / 2 - 1.15); val m = (k + 0.5) * 5.5
                val x = ax + dx * m + dy * o; val y = ay + dy * m - dx * o
                // Wide streets go both ways, keeping right. The others go the way they are drawn on the map.
                val way = if (s.width > 14) side else 1
                val seed = abs((x * 13 + y * 7).roundToInt())
                if (seed % 20 >= 8 || scenery.off(x, y) > 75) continue
                if (trail.streets.any { it !== s && it.name != s.name && it.close(x, y, it.width / 2.0 + 5) && it.away(x, y) < it.width / 2 + 5 }) continue
                if (crossings.any { it.close(x, y, 5.0) && it.away(x, y) < 5 } || trail.buildings.any { it.close(x, y, 1.5) && it.away(x, y) < 1.5 }) continue
                // Never where a tree stands. Firs have branches down to the ground.
                if (scenery.spots.indices.any { i ->
                        val (tx, ty) = scenery.spots[i]; val a = abs((tx - x) * dx + (ty - y) * dy); val w = abs((tx - x) * dy - (ty - y) * dx); val r = if (scenery.kind(trail.trees[i]) == Kind.PINE) 3.0 else 0.8
                        a < 2.4 + r && w < 0.95 + r
                    }) continue
                cars += doubleArrayOf(x, y, dx, dy)
                car(x, y, dx * way, dy * way, CARS[seed % CARS.size], seed % 3 == 0)
            }
        }
    }

    /** Walk signals where a crossing meets the rider's way. */
    private fun signals() {
        val poles = ArrayList<Pair<Double, Double>>()
        for (c in crossings) for (e in listOf(0, c.points.size - 2)) {
            val far = if (e == 0) 2 else e - 2
            val l = hypot(c.points[far] - c.points[e], c.points[far + 1] - c.points[e + 1]).toDouble(); if (l < 0.1) continue
            val dx = (c.points[far] - c.points[e]) / l; val dy = (c.points[far + 1] - c.points[e + 1]) / l
            val x = c.points[e] + dy * 2.1; val y = c.points[e + 1] - dx * 2.1
            if (scenery.off(x, y) !in 1.5..14.0 || poles.any { hypot(it.first - x, it.second - y) < 5 } || trail.streets.any { it.close(x, y, it.width / 2.0) && it.away(x, y) < it.width / 2 }) continue
            poles += x to y
            box(x, y, dx, dy, 0.13, 0.13, -0.1, 3.3, 0xA9AEB2)
            box(x, y, dx, dy, 0.42, 0.42, -0.1, 0.35, 0xA9AEB2)
            box(x + dx * 0.25, y + dy * 0.25, dx, dy, 0.26, 0.46, 2.45, 2.95, 0xE79A2B)
            // Every other one carries the traffic light on an arm over the street.
            if (poles.size % 2 == 1) {
                box(x, y, dx, dy, 0.16, 0.16, 3.2, 6.0, 0xA9AEB2)
                box(x + dx * 2.2, y + dy * 2.2, dx, dy, 4.4, 0.09, 5.75, 5.86, 0xA9AEB2)
                val lx = x + dx * 4.1; val ly = y + dy * 4.1
                box(lx, ly, dx, dy, 0.34, 0.34, 4.75, 5.75, 0xD9A02C)
                for ((n, c1) in listOf(0x2E9E58, 0x6B5A2A, 0x6B2A26).withIndex()) for (e in listOf(-1, 1)) box(lx + dy * 0.18 * e, ly - dx * 0.18 * e, dx, dy, 0.2, 0.03, 4.83 + n * 0.32, 5.03 + n * 0.32, c1)
            }
        }
    }

    /** Street lamps, on one side. */
    private fun lamps() {
        for (s in scenery.streets) for (i in 0 until s.points.size / 2 - 1) {
            val ax = s.points[2 * i].toDouble(); val ay = s.points[2 * i + 1].toDouble()
            val l = hypot(s.points[2 * i + 2] - ax, s.points[2 * i + 3] - ay); if (l < 20) continue
            val dx = (s.points[2 * i + 2] - ax) / l; val dy = (s.points[2 * i + 3] - ay) / l
            for (k in 0 until (l / 36).toInt()) {
                val m = (k + 0.5) * 36; val o = s.width / 2 + 0.6; val x = ax + dx * m + dy * o; val y = ay + dy * m - dx * o
                if (scenery.off(x, y) !in 1.6..90.0 || trail.streets.any { it.close(x, y, it.width / 2.0) && it.away(x, y) < it.width / 2 } || trail.buildings.any { it.close(x, y, 0.5) && it.away(x, y) < 0.5 }) continue
                box(x, y, dx, dy, 0.17, 0.17, -0.1, 8.6, 0x9BA1A6)
                box(x - dy * 1.1, y + dx * 1.1, dy, -dx, 2.3, 0.08, 8.5, 8.6, 0x9BA1A6)
                box(x - dy * 2.3, y + dx * 2.3, dy, -dx, 0.7, 0.3, 8.42, 8.58, 0x7E858B)
            }
        }
    }

    /** Benches along the paths in the park. */
    private fun benches() {
        val main = trail.areas.first { it.main }
        for (p in inner) for (i in 0 until p.points.size / 2 - 1) {
            val ax = p.points[2 * i].toDouble(); val ay = p.points[2 * i + 1].toDouble()
            val l = hypot(p.points[2 * i + 2] - ax, p.points[2 * i + 3] - ay); if (l < 12) continue
            val dx = (p.points[2 * i + 2] - ax) / l; val dy = (p.points[2 * i + 3] - ay) / l
            for (k in 0 until (l / 12).toInt()) {
                val m = (k + 0.5) * 12; val x = ax + dx * m + dy * 1.7; val y = ay + dy * m - dx * 1.7
                if (!main.holds(x, y) || main.edge(x, y) < 2 || trail.areas.any { !it.main && it.holds(x, y) } || trail.buildings.any { it.close(x, y, 1.0) && it.away(x, y) < 1 } ||
                    inner.any { it !== p && it.close(x, y, 1.8) && it.away(x, y) < 1.8 }) continue
                box(x, y, dx, dy, 2.2, 0.5, 0.40, 0.47, 0x8A6A48)
                box(x + dy * 0.24, y - dx * 0.24, dx, dy, 2.2, 0.06, 0.55, 0.92, 0x8A6A48)
                for (e in listOf(-0.9, 0.9)) box(x + dx * e, y + dy * e, dx, dy, 0.08, 0.46, 0.0, 0.42, 0x3A3F45)
            }
        }
    }

    /** Climbing towers with red roofs and a slide. */
    private fun towers() {
        for (a in trail.areas) if (a.kind == "playground") {
            val y = a.south + (a.north - a.south) * 0.76
            for (n in 0 until ((a.east - a.west) / 7).toInt()) {
                val x = a.west + (n + 0.5) * 7
                if (!a.holds(x, y) || a.edge(x, y) < 3) continue
                for ((p, q) in listOf(-0.8 to -0.8, 0.8 to -0.8, 0.8 to 0.8, -0.8 to 0.8)) box(x + p, y + q, 1.0, 0.0, 0.12, 0.12, 0.0, 2.9, 0xA3ABB3)
                box(x, y, 1.0, 0.0, 1.8, 1.8, 1.2, 1.32, 0x8C949C)
                box(x, y, 1.0, 0.0, 2.0, 2.0, 2.9, 3.15, 0xD8362F)
                for (e in 0 until 6) box(x + 1.1 + e * 0.42, y, 1.0, 0.0, 0.44, 0.6, 1.1 - e * 0.2, 1.22 - e * 0.2, if (n % 2 == 0) 0xD8362F else 0x2F7FD0)
                if (n % 2 == 1) box(x - 3, y, 1.0, 0.0, 4.2, 0.1, 2.3, 2.4, 0xD8362F)
            }
        }
    }

    /** The arch over the way at the start, in violet and orange. */
    private fun arch() {
        val start = trail.at(0.0); val dx = sin(start.heading); val dy = cos(start.heading)
        for (o in listOf(-1.75, 1.75)) box(start.x + dy * o, start.y - dx * o, dx, dy, 0.24, 0.24, -0.1, 3.6, 0x6B3DF0)
        for (i in 0 until 6) { val o = -1.75 + (i + 0.5) * 3.5 / 6
            box(start.x + dy * o, start.y - dx * o, dx, dy, 0.16, 3.5 / 6, 3.0, 3.6, if (i % 2 == 0) 0x6B3DF0 else 0xFF8A34) }
    }

    /** Front steps for houses, an awning over the way in for bigger buildings. */
    private fun doorsteps() {
        for ((x, y, nx, ny, big) in buildings.doors) if (scenery.off(x, y) in 3.0..90.0) {
            if (big == 0.0) for (k in 0 until 4) box(x + nx * (0.2 + 0.32 * k), y + ny * (0.2 + 0.32 * k), nx, ny, 0.34, 1.5, -0.2, 0.68 - 0.17 * k, 0xA9705A)
            else {
                box(x + nx * 0.9, y + ny * 0.9, nx, ny, 1.8, 2.3, 2.75, 3.05, 0x2F4A3C)
                box(x + nx * 0.5, y + ny * 0.5, nx, ny, 1.0, 2.2, -0.2, 0.14, 0xB5B0A5)
            }
        }
    }

    private fun pile(x: Double, y: Double) = piles.getOrPut(floor(x / Scenery.CELL / Scenery.CELLS).toInt() to floor(y / Scenery.CELL / Scenery.CELLS).toInt()) { Bag(16) }

    /** A box around x, y, turned so [dx], [dy] is its length. Its foot and top are above the ground there. */
    private fun box(x: Double, y: Double, dx: Double, dy: Double, long: Double, wide: Double, foot: Double, top: Double, c: Int) {
        val e = scenery.up(x, y); val bag = pile(x, y)
        fun p(a: Int, b: Int, u: Int, k: Double) {
            val px = x + dx * a * long / 2 + dy * b * wide / 2; val py = y + dy * a * long / 2 - dx * b * wide / 2
            fun s(v: Int) = (v * k).toInt().coerceIn(0, 255)
            bag.next().putFloat(px.toFloat()).putFloat((e + if (u == 0) foot else top).toFloat()).putFloat(-py.toFloat())
                .colour(s(c shr 16 and 255) shl 16 or (s(c shr 8 and 255) shl 8) or s(c and 255), 0)
        }
        val round = listOf(-1 to -1, 1 to -1, 1 to 1, -1 to 1)
        for (i in 0..3) { val (a, b) = round[i]; val (g, h) = round[(i + 1) % 4]; val k = if (i % 2 == 0) 0.82 else 0.94
            p(a, b, 0, k); p(g, h, 0, k); p(g, h, 1, k); p(a, b, 0, k); p(g, h, 1, k); p(a, b, 1, k) }
        for (i in listOf(0, 1, 2, 0, 2, 3)) p(round[i].first, round[i].second, 1, 1.0)
    }

    /** A slab with sloping ends: [low] and [top] give its back and front, [out] and [inn] half its width, at the foot and the top. */
    private fun slab(x: Double, y: Double, dx: Double, dy: Double, u0: Double, low: Pair<Double, Double>, out: Double, u1: Double, top: Pair<Double, Double>, inn: Double, c: Int) {
        val e = scenery.up(x, y); val bag = pile(x, y)
        val at = listOf(low.first to -out, low.second to -out, low.second to out, low.first to out, top.first to -inn, top.second to -inn, top.second to inn, top.first to inn)
        fun p(i: Int, k: Double) {
            val (f, w) = at[i]; val px = x + dx * f + dy * w; val py = y + dy * f - dx * w
            fun s(v: Int) = (v * k).toInt().coerceIn(0, 255)
            bag.next().putFloat(px.toFloat()).putFloat((e + if (i < 4) u0 else u1).toFloat()).putFloat(-py.toFloat())
                .colour(s(c shr 16 and 255) shl 16 or (s(c shr 8 and 255) shl 8) or s(c and 255), 0)
        }
        for ((n, f) in listOf(listOf(0, 1, 5, 4), listOf(1, 2, 6, 5), listOf(2, 3, 7, 6), listOf(3, 0, 4, 7), listOf(4, 5, 6, 7)).withIndex()) {
            val k = when (n) { 0, 2 -> 0.84; 4 -> 1.0; else -> 0.94 }
            for (i in listOf(0, 1, 2, 0, 2, 3)) p(f[i], k)
        }
    }

    private fun car(x: Double, y: Double, dx: Double, dy: Double, c: Int, big: Boolean) {
        val h = if (big) 0.22 else 0.0
        slab(x, y, dx, dy, 0.24, -2.2 to 2.25, 0.86, 0.62 + h, -2.28 to 2.3, 0.92, c)
        slab(x, y, dx, dy, 0.62 + h, -2.28 to 2.3, 0.92, 0.92 + h, -2.15 to 1.95, 0.84, c)
        // Windows, and the roof over them.
        slab(x, y, dx, dy, 0.92 + h, (if (big) -2.1 else -1.75) to 1.15, 0.81, 1.38 + h, (if (big) -1.85 else -1.1) to 0.3, 0.66, 0x2B333C)
        slab(x, y, dx, dy, 1.38 + h, (if (big) -1.9 else -1.15) to 0.36, 0.68, 1.45 + h, (if (big) -1.75 else -0.95) to 0.15, 0.58, c)
        for (w in listOf(-1.38, 1.42)) for (q in listOf(-0.86, 0.86)) {
            val wx = x + dx * w + dy * q; val wy = y + dy * w - dx * q
            slab(wx, wy, dx, dy, 0.0, -0.17 to 0.17, 0.09, 0.32, -0.33 to 0.33, 0.09, 0x1E2022)
            slab(wx, wy, dx, dy, 0.32, -0.33 to 0.33, 0.09, 0.64, -0.17 to 0.17, 0.09, 0x1E2022)
            box(wx, wy, dx, dy, 0.26, 0.20, 0.2, 0.44, 0xA9ADB2)
        }
        for (q in listOf(-0.62, 0.62)) {
            box(x + dx * 2.28 + dy * q, y + dy * 2.28 - dx * q, dx, dy, 0.08, 0.36, 0.56 + h, 0.70 + h, 0xF3F0E2)
            box(x - dx * 2.26 + dy * q, y - dy * 2.26 - dx * q, dx, dy, 0.08, 0.34, 0.60 + h, 0.78 + h, 0xA8221F)
        }
    }

    private companion object {
        /** Height of the park fence. */
        const val FENCE = 1.45
        val CARS = intArrayOf(0xE9EBEC, 0x3A3E44, 0x9FA6AD, 0xF4F4F2, 0x5F6A78, 0xA8302C, 0x2F5C94, 0xC7CBCE)
    }
}
