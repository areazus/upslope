package us.areaz.elliptical.worlds

import java.io.File
import java.nio.ByteBuffer
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Draws characters without the machine, lit like the app does it. For looking at them, in SHEETS=<folder> as .ppm pictures. */
internal class Sheet(private val across: Int, private val down: Int, private val cell: Int = 360) {
    private val w = across * cell; private val h = down * cell
    private val dots = ByteArray(w * h * 3) { if (it % 3 == 2) 0xF0.toByte() else 0xDC.toByte() }; private val deep = FloatArray(w * h) { -1e9f }
    private var n = 0
    private val shapes = HashMap<Rig, ByteBuffer>()

    /** Everybody in the next square, seen from [turn] round the side, [tall] metres from top to bottom. */
    fun add(who: List<Rig>, turn: Double, tall: Double, at: (Rig) -> DoubleArray = { doubleArrayOf(0.0, 0.0, 0.0) }) {
        val ox = n % across * cell; val oy = n / across * cell; n++
        for (r in who) {
            val b = shapes.getOrPut(r) { r.shape() }; val p = at(r); val scale = cell / tall
            for (t in 0 until b.limit() / 60) {
                val q = Array(3) { k ->
                    val i = (t * 3 + k) * 20; val bone = b.get(i + 15).toInt()
                    val v = r.spot(bone, b.getFloat(i).toDouble(), b.getFloat(i + 4).toDouble(), b.getFloat(i + 8).toDouble()); val o = r.spot(bone, 0.0, 0.0, 0.0)
                    val e = r.spot(bone, b.get(i + 12) / 127.0, b.get(i + 13) / 127.0, b.get(i + 14) / 127.0)
                    val a = r.turn + turn; var nx = e[0] - o[0]; var ny = e[1] - o[1]; var nz = e[2] - o[2]; val l = max(1e-9, sqrt(nx * nx + ny * ny + nz * nz)); nx /= l; ny /= l; nz /= l
                    val mx = nx * cos(a) + nz * sin(a); val mz = nz * cos(a) - nx * sin(a)
                    val vx = v[0] * cos(r.turn) + v[2] * sin(r.turn) + p[0]; val vz = v[2] * cos(r.turn) - v[0] * sin(r.turn) + p[2]
                    val lit = 0.74 + 0.16 * ny + 0.30 * max(0.48 * mx + 0.70 * ny + 0.53 * mz, 0.0)
                    val x = vx * cos(turn) + vz * sin(turn); val z = vz * cos(turn) - vx * sin(turn); val y = v[1] + p[1]
                    doubleArrayOf(ox + cell / 2 + x * scale, oy + cell * 0.93 - y * scale + z * scale * 0.12, z, lit)
                }
                val c = IntArray(3) { b.get(t * 60 + 16 + it).toInt() and 255 }
                val area = (q[1][0] - q[0][0]) * (q[2][1] - q[0][1]) - (q[2][0] - q[0][0]) * (q[1][1] - q[0][1]); if (area == 0.0) continue
                for (y in max(oy, q.minOf { it[1] }.toInt())..min(oy + cell - 1, q.maxOf { it[1] }.toInt() + 1)) for (x in max(ox, q.minOf { it[0] }.toInt())..min(ox + cell - 1, q.maxOf { it[0] }.toInt() + 1)) {
                    val u = ((q[1][0] - x) * (q[2][1] - y) - (q[2][0] - x) * (q[1][1] - y)) / area; val v = ((q[2][0] - x) * (q[0][1] - y) - (q[0][0] - x) * (q[2][1] - y)) / area; val k = 1 - u - v
                    if (u < 0 || v < 0 || k < 0) continue
                    val z = (u * q[0][2] + v * q[1][2] + k * q[2][2]).toFloat(); val i = y * w + x; if (z <= deep[i]) continue
                    deep[i] = z; val lit = u * q[0][3] + v * q[1][3] + k * q[2][3]
                    for (j in 0..2) dots[i * 3 + j] = (c[j] * lit).toInt().coerceIn(0, 255).toByte()
                }
            }
        }
    }
    fun save(name: String) { val to = System.getenv("SHEETS") ?: return; File(to, "$name.ppm").outputStream().use { it.write("P6 $w $h 255\n".toByteArray()); it.write(dots) } }
    companion object { val on get() = System.getenv("SHEETS") != null }
}
