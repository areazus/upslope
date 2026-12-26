package us.areaz.elliptical.worlds

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** A closed loop around a real place, at its true size, with what stands around it. Pure, so it can be tested off the machine.
 * x is metres east and y metres north of the middle of the place. A heading is radians clockwise from north, from -PI to PI.
 * tools/make_trail.py makes the files; docs/trails.md describes them. */
class Trail private constructor(val id: String, val title: String, val credits: List<String>, private val pieces: List<Piece>, val real: Double,
                                val buildings: List<Building>, val streets: List<Street>, val paths: List<Path>, val areas: List<Area>, val trees: List<Tree>,
                                private val ground: Ground?) {

    /** A place on the loop. [up] is the height of the ground there, in metres above the sea. */
    class Spot(val x: Double, val y: Double, val heading: Double, val up: Double)

    /** Corners as x, y, x, y... */
    abstract class Shape(val points: FloatArray, val closed: Boolean) {
        val west = every(0).min(); val east = every(0).max(); val south = every(1).min(); val north = every(1).max()
        private fun every(k: Int) = (k until points.size step 2).map { points[it].toDouble() }

        /** Metres from a point to the nearest edge, and 0 inside a closed shape. */
        fun away(x: Double, y: Double): Double {
            if (closed && holds(x, y)) return 0.0
            return edge(x, y)
        }

        /** Metres to the nearest edge, also from inside. */
        fun edge(x: Double, y: Double): Double {
            var best = Double.MAX_VALUE
            for (i in 0 until points.size - (if (closed) 0 else 2) step 2) {
                val ax = points[i].toDouble(); val ay = points[i + 1].toDouble(); val j = (i + 2) % points.size
                val dx = points[j] - ax; val dy = points[j + 1] - ay; val n = dx * dx + dy * dy
                val t = if (n == 0.0) 0.0 else (((x - ax) * dx + (y - ay) * dy) / n).coerceIn(0.0, 1.0)
                best = min(best, hypot(ax + t * dx - x, ay + t * dy - y))
            }
            return best
        }

        fun holds(x: Double, y: Double): Boolean {
            var odd = false
            var j = points.size - 2
            for (i in points.indices step 2) {
                val ay = points[i + 1]; val by = points[j + 1]
                if ((ay > y) != (by > y) && x < (points[j] - points[i]) * (y - ay) / (by - ay) + points[i]) odd = !odd
                j = i
            }
            return odd
        }

        /** Whether any of it may be within [r], from its box alone. */
        internal fun close(x: Double, y: Double, r: Double) = x > west - r && x < east + r && y > south - r && y < north + r
    }

    /** Counter-clockwise from above, so outside is to the right of every wall. [measured] is false where the height is a guess. */
    class Building(val kind: String, val height: Float, val measured: Boolean, points: FloatArray) : Shape(points, true)
    /** [measured] is false where the width is a guess from the kind of street. */
    class Street(val name: String, val kind: String, val width: Float, val measured: Boolean, points: FloatArray) : Shape(points, false)
    class Path(val crossing: Boolean, val surface: String, points: FloatArray) : Shape(points, false)
    /** A flat piece of ground, in the order to draw them. [kind] is park, grass, water, pitch, playground and so on, [name] the sport or the name.
     * [corners] cuts it into triangles: three places in the list of corners for each. [main] is the one the loop goes around. */
    class Area(val kind: String, val name: String, val surface: String, val main: Boolean, points: FloatArray, val corners: IntArray) : Shape(points, true)
    /** [trunk] is centimetres across, 0 when unknown. [moved] when it stood on the loop and was put beside it. */
    class Tree(val species: String, val trunk: Int, val moved: Boolean, val x: Float, val y: Float)

    class Near(val buildings: List<Building>, val streets: List<Street>, val paths: List<Path>, val areas: List<Area>, val trees: List<Tree>)

    /** A straight, or an arc that turns [turn] radians a metre, to the right when more than 0. */
    private class Piece(val x: Double, val y: Double, val heading: Double, val turn: Double, val length: Double, val from: Double)
    private class Ground(val x: Double, val y: Double, val step: Double, val nx: Int, val ny: Int, val up: FloatArray)

    /** Metres once around, which is one lap here. [real] is the same for the mapped path before its corners were rounded. */
    val lap = pieces.last().let { it.from + it.length }

    /** Where the rider is after [s] metres. Goes on for ever, and works backwards too. */
    fun at(s: Double): Spot {
        val d = s.mod(lap)
        var low = 0; var high = pieces.size - 1
        while (low < high) { val k = (low + high + 1) / 2; if (pieces[k].from <= d) low = k else high = k - 1 }
        val p = pieces[low]; val l = d - p.from; val h = p.heading + p.turn * l
        val x: Double; val y: Double
        if (p.turn == 0.0) { x = p.x + sin(p.heading) * l; y = p.y + cos(p.heading) * l }
        else { x = p.x + (cos(p.heading) - cos(h)) / p.turn; y = p.y + (sin(h) - sin(p.heading)) / p.turn }
        return Spot(x, y, atan2(sin(h), cos(h)), height(x, y))
    }

    /** Whole laps in a distance ridden. */
    fun laps(metres: Double) = floor(metres / lap).toInt()
    /** How far round the current lap, from 0 up to 1. */
    fun lapShare(metres: Double) = metres / lap - laps(metres)

    /** Height of the ground above the sea, between the measured places. 0 everywhere on a trail without heights. */
    fun height(x: Double, y: Double): Double {
        val g = ground ?: return 0.0
        val a = ((x - g.x) / g.step).coerceIn(0.0, g.nx - 1.0); val b = ((y - g.y) / g.step).coerceIn(0.0, g.ny - 1.0)
        val i = min(a.toInt(), g.nx - 2); val j = min(b.toInt(), g.ny - 2); val u = a - i; val v = b - j
        fun up(i: Int, j: Int) = g.up[j * g.nx + i].toDouble()
        return (up(i, j) * (1 - u) + up(i + 1, j) * u) * (1 - v) + (up(i, j + 1) * (1 - u) + up(i + 1, j + 1) * u) * v
    }

    /** Everything with some part of it within [r] metres. Looks at the whole list, so ask when the scenery changes, not for every picture. */
    fun near(x: Double, y: Double, r: Double): Near {
        fun <T : Shape> List<T>.pick(more: (T) -> Double = { 0.0 }) = filter { val far = r + more(it); it.close(x, y, far) && it.away(x, y) <= far }
        return Near(buildings.pick(), streets.pick { it.width / 2.0 }, paths.pick(), areas.pick(), trees.filter { hypot(it.x - x, it.y - y) <= r })
    }

    companion object {
        /** Reads a trail file. Throws IllegalArgumentException when it isn't a sound one. */
        fun read(text: String): Trail {
            val lines = text.lineSequence().filter { it.isNotEmpty() }.map { it.split('\t') }.toList()
            require(lines.firstOrNull()?.get(0) == "UPSLOPE TRAIL 1") { "not a trail file" }
            val rows = lines.drop(1).groupBy({ it[0] }, { it.drop(1) })
            fun all(key: String) = rows[key] ?: emptyList()
            fun one(key: String) = requireNotNull(rows[key]?.singleOrNull()) { "no single $key" }
            fun points(s: String) = s.split(' ').map { it.toInt() / 100f }.toFloatArray().also { require(it.size >= 4 && it.size % 2 == 0) { "half a point" } }
            var from = 0.0
            val pieces = all("loop").map { r ->
                val (x, y, h, t, l) = r.map { it.toDouble() }
                require(l > 0) { "an empty piece" }
                Piece(x, y, h, t, l, from).also { from += l }
            }
            require(pieces.isNotEmpty()) { "no loop" }
            val trail = Trail(one("id")[0], one("title")[0], all("credit").map { it[0] }, pieces, one("way")[1].toDouble(),
                all("building").map { Building(it[0], it[1].toInt() / 100f, it[2] == "r", points(it[3])) },
                all("street").map { Street(it[0], it[1], it[2].toInt() / 100f, it[3] != "a", points(it[4])) },
                all("path").map { Path(it[0] == "1", it[1], points(it[2])) },
                all("area").map { Area(it[0], it[1], it[2], it[3] == "1", points(it[4]), it[5].split(' ').map(String::toInt).toIntArray()) },
                all("tree").map { val p = it[3].split(' '); Tree(it[0], it[1].toInt(), it[2] == "1", p[0].toInt() / 100f, p[1].toInt() / 100f) },
                rows["ground"]?.single()?.let { r ->
                    Ground(r[0].toDouble(), r[1].toDouble(), r[2].toDouble(), r[3].toInt(), r[4].toInt(), r[5].split(' ').map { it.toInt() / 100f }.toFloatArray())
                        .also { require(it.nx > 1 && it.ny > 1 && it.up.size == it.nx * it.ny) { "heights are missing" } }
                })
            // Every piece must take over exactly where the one before it ends, the first one after the last.
            for ((i, p) in pieces.withIndex()) {
                val end = trail.at(p.from + p.length - 1e-7); val next = pieces[(i + 1) % pieces.size]
                val bend = (end.heading - next.heading).mod(2 * PI)
                require(max(abs(end.x - next.x), abs(end.y - next.y)) < 0.001 && min(bend, 2 * PI - bend) < 0.0001) { "the loop has a gap after piece $i" }
            }
            return trail
        }
    }
}
