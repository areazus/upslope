package us.areaz.elliptical.worlds

import java.nio.ByteBuffer
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/** Walls, and roofs on houses that stand by themselves. Flat roofs are never seen from the street. */
internal class Buildings(private val trail: Trail, private val scenery: Scenery) {
    /** Where front doors are: the place and the way out. */
    val doors = ArrayList<DoubleArray>()

    private val streets = scenery.streets

    /** Every wall and roof, in one piece. */
    fun make(): ByteBuffer {
        val bag = Bag(28)
        for (b in trail.buildings) {
            val p = b.points; val n = p.size / 2
            val seed = abs((p[0] * 31 + p[1] * 17).roundToInt())
            val small = b.kind == "garage" || b.kind == "roof" || b.height < 4
            val c = (if (small) SHEDS else if (b.height > 13) BLOCKS else HOUSES).let { it[seed % it.size] }
            val base = (0 until n).map { scenery.up(p[2 * it].toDouble(), p[2 * it + 1].toDouble()) }.average()
            val floors = if (small) 0 else max(1, (b.height / 3.2).roundToInt())
            // Doors go in walls that look onto a street: the nearest one of a house, every one of a bigger building.
            fun toStreet(i: Int): Double {
                val j = (i + 1) % n; val x = (p[2 * i] + p[2 * j]) / 2.0; val y = (p[2 * i + 1] + p[2 * j + 1]) / 2.0
                val l = hypot(p[2 * j] - p[2 * i], p[2 * j + 1] - p[2 * i + 1]).toDouble(); if (l < 3) return 1e9
                val ox = x + (p[2 * j + 1] - p[2 * i + 1]) / l * 2; val oy = y - (p[2 * j] - p[2 * i]) / l * 2
                val here = streets.minOf { it.away(x, y) - it.width / 2 }
                return if (here < 30 && streets.minOf { it.away(ox, oy) - it.width / 2 } < here - 1) here else 1e9
            }
            val open = if (small) emptyMap() else (0 until n).associateWith(::toStreet).filter { it.value < 1e9 }
            val fronts = if (b.height > 13) open.keys else setOfNotNull(open.minByOrNull { it.value }?.key)
            for (i in 0 until n) {
                val j = (i + 1) % n
                val ax = p[2 * i].toDouble(); val ay = p[2 * i + 1].toDouble(); val bx = p[2 * j].toDouble(); val by = p[2 * j + 1].toDouble()
                val l = hypot(bx - ax, by - ay); if (l < 0.05) continue
                // Away from the building, to the right of the wall.
                val nx = (by - ay) / l; val nz = (bx - ax) / l
                val lit = 0.80 + 0.22 * max(0.0, nx * 0.67 + nz * 0.74) + 0.05 * nx
                fun k(v: Int) = (v * lit).toInt().coerceIn(0, 255)
                val shade = k(c shr 16 and 255) shl 16 or (k(c shr 8 and 255) shl 8) or k(c and 255)
                val across = if (l < 1.8) 0 else max(1, (l / 2.7).roundToInt())
                val front = i in fronts && across > 0
                // Which window's place the door takes. On a long wall there is another one every so often.
                val first = if (!front || across < 3) 0 else (across / 2) % DOORS
                if (front) for (d in first until across step DOORS) doors += doubleArrayOf(ax + (bx - ax) * (d + 0.5) / across, ay + (by - ay) * (d + 0.5) / across, nx, -nz, if (b.height > 13) 1.0 else 0.0)
                fun corner(end: Int, top: Int) {
                    val x = if (end == 0) ax else bx; val y = if (end == 0) ay else by
                    bag.next().putFloat(x.toFloat()).putFloat((if (top == 1) base + b.height else min(base, scenery.up(x, y)) - 0.3).toFloat()).putFloat(-y.toFloat())
                        .also { it.colour(shade, 0) }.putFloat((end * across - first).toFloat()).putFloat((top * floors).toFloat()).putFloat(floors + if (front) 0.25f else 0f)
                }
                corner(0, 0); corner(1, 0); corner(1, 1); corner(0, 0); corner(1, 1); corner(0, 1)
            }
            if (n == 4 && !small && b.height < 12 && trail.buildings.none { o -> o !== b && o.height > 4 && o.close(p[0].toDouble(), p[1].toDouble(), 25.0) && (0 until 4).any { o.edge(p[2 * it].toDouble(), p[2 * it + 1].toDouble()) < 0.5 } }) roof(p, base + b.height, ROOFS[seed % ROOFS.size]) { x, y, z, tone ->
                bag.next().putFloat(x.toFloat()).putFloat(y.toFloat()).putFloat(-z.toFloat()).also { it.colour(tone, 0) }.putFloat(0f).putFloat(0f).putFloat(0f)
            }
        }
        return bag.out()
    }

    /** Four slopes up to a ridge along the longer way, with the eaves a little out. */
    private fun roof(p: FloatArray, high: Double, c: Int, corner: (Double, Double, Double, Int) -> Unit) {
        val mx = (p[0] + p[2] + p[4] + p[6]) / 4.0; val my = (p[1] + p[3] + p[5] + p[7]) / 4.0
        // Starts with a long side.
        val k = if (hypot(p[2] - p[0], p[3] - p[1]) >= hypot(p[4] - p[2], p[5] - p[3])) 0 else 1
        val q = List(4) { val i = (it + k) % 4; doubleArrayOf(mx + (p[2 * i] - mx) * 1.07, my + (p[2 * i + 1] - my) * 1.07) }
        val long = hypot(q[1][0] - q[0][0], q[1][1] - q[0][1]); val short = hypot(q[2][0] - q[1][0], q[2][1] - q[1][1])
        val t = ((long - short) / long * 0.5).coerceIn(0.0, 0.5); val up = high + min(2.4, short * 0.27)
        // The ends of the ridge, by the short sides 3-0 and 1-2.
        val wx = (q[1][0] - q[0][0]) * t; val wy = (q[1][1] - q[0][1]) * t
        val a = doubleArrayOf(mx - wx, my - wy); val b = doubleArrayOf(mx + wx, my + wy)
        fun tint(v: Double): Int { fun s(x: Int) = (x * v).toInt().coerceIn(0, 255)
            return s(c shr 16 and 255) shl 16 or (s(c shr 8 and 255) shl 8) or s(c and 255) }
        fun low(i: Int, c: Int) = corner(q[i][0], high - 0.1, q[i][1], c)
        fun top(e: DoubleArray, c: Int) = corner(e[0], up, e[1], c)
        tint(1.0).let { low(0, it); low(1, it); top(b, it); low(0, it); top(b, it); top(a, it) }
        tint(0.86).let { low(2, it); low(3, it); top(a, it); low(2, it); top(a, it); top(b, it) }
        tint(0.93).let { low(1, it); low(2, it); top(b, it); low(3, it); low(0, it); top(a, it) }
    }

    private companion object {
        /** Windows from one door to the next on a long wall. */
        const val DOORS = 9
        val HOUSES = intArrayOf(0x8A5444, 0x9C6550, 0xC9A873, 0x7B4B3F, 0xD8CBB2, 0xB98D62, 0x945B4A)
        val BLOCKS = intArrayOf(0x9A5C49, 0xCDB591, 0xB88A66, 0xD3C3A4)
        val ROOFS = intArrayOf(0x6E6059, 0x7A7672, 0x6B4F44)
        val SHEDS = intArrayOf(0xDAD5CA, 0xC9C2B4, 0xE6E1D6)
    }
}
