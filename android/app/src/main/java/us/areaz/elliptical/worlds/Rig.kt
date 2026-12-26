package us.areaz.elliptical.worlds

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import us.areaz.elliptical.Hub

/** Somebody who moves: a body of [parts] parts joined together, [size] times as big as it was made. The face looks along z. */
internal abstract class Rig(val parts: Int, val size: Double) {
    init { require(parts <= MOST) }
    /** Turned from facing south, which is towards the rider in the endless worlds. */
    var turn = 0.0
    /** Metres along the path, to the right of it, and above the ground. Only the endless worlds use these. */
    var s = 0.0; var off = 0.0; var up = 0.0
    var shown = true
    /** A matrix for every part of the body, as the graphics side wants them. The ground is at height 0. */
    val bones = FloatArray(16 * parts)

    /** The body: triangles of place, side with the part's number, and colour. 20 bytes a corner. */
    abstract fun shape(): ByteBuffer

    /** Sets part [i] at a place on its [parent], turned about z, then x, then y. */
    protected fun joint(i: Int, parent: Int, x: Double, y: Double, z: Double, rx: Double = 0.0, ry: Double = 0.0, rz: Double = 0.0, tall: Double = 1.0) {
        val cx = cos(rx); val sx = sin(rx); val cy = cos(ry); val sy = sin(ry); val cz = cos(rz); val sz = sin(rz)
        val r = doubleArrayOf(
            cy * cz + sy * sx * sz, cx * sz, -sy * cz + cy * sx * sz,
            (-cy * sz + sy * sx * cz) * tall, cx * cz * tall, (sy * sz + cy * sx * cz) * tall,
            sy * cx, -sx, cy * cx,
            x, y, z)
        for (col in 0..3) for (row in 0..2) {
            var v = 0.0
            if (parent < 0) v = r[col * 3 + row]
            else { for (k in 0..2) v += bones[parent * 16 + k * 4 + row] * r[col * 3 + k]; if (col == 3) v += bones[parent * 16 + 12 + row] }
            bones[i * 16 + col * 4 + row] = v.toFloat()
        }
        bones[i * 16 + 15] = 1f
    }

    /** Makes one part bigger, and whatever hangs on it. Before the parts on it are set. */
    protected fun swell(i: Int, by: Double) { for (k in 0..11) if (k % 4 != 3) bones[i * 16 + k] *= by.toFloat() }

    /** Lifts or lowers everything. */
    protected fun lift(by: Double) { for (i in 0 until parts) bones[i * 16 + 13] += by.toFloat() }

    /** Where a point of a part is, from where the body stands. */
    fun spot(bone: Int, x: Double, y: Double, z: Double) = DoubleArray(3) { r -> size * (bones[bone * 16 + r] * x + bones[bone * 16 + 4 + r] * y + bones[bone * 16 + 8 + r] * z + bones[bone * 16 + 12 + r]) }

    companion object {
        /** As many parts as the graphics side has room for. */
        const val MOST = 12
        fun soft(v: Double): Double { val t = v.coerceIn(0.0, 1.0); return t * t * (3 - 2 * t) }
        fun mix(a: Double, b: Double, k: Double) = a + (b - a) * k
    }
}

/** Rounded parts made of rings, each fixed to one bone. */
internal open class Body {
    private val out = ByteBuffer.allocateDirect(600_000).order(ByteOrder.nativeOrder())
    protected class Ring(val y: Double, val rx: Double, val rz: Double, val cx: Double = 0.0, val cz: Double = 0.0, val gap: Double = 0.0, val jag: Double = 0.0)

    /** Rings from low to high. A gap leaves that much of each side of the front open. */
    protected fun tube(bone: Int, c: Int, vararg rings: Ring, n: Int = 12, long: Boolean = false) {
        fun corner(k: Int, i: Int) {
            val r = rings[k]; val a = r.gap + (2 * PI - 2 * r.gap) * i / n
            val lo = rings[max(0, k - 1)]; val hi = rings[min(rings.size - 1, k + 1)]
            val up = (-(hi.rx + hi.rz - lo.rx - lo.rz) / 2 / max(hi.y - lo.y, 1e-4)).coerceIn(-5.0, 5.0)
            val l = sqrt(1 + up * up)
            fun b(v: Double) = (v / l * 127).toInt().toByte()
            // Every other corner hangs lower, for ragged edges.
            val y = (r.y - if (i % 2 == 1) r.jag else 0.0).toFloat()
            val px = (r.cx + r.rx * sin(a)).toFloat(); val pz = (r.cz + r.rz * cos(a)).toFloat()
            // Lying down, the rings follow each other along z and the open side is on top.
            if (long) out.putFloat(px).putFloat(pz).putFloat(y) else out.putFloat(px).putFloat(y).putFloat(pz)
            if (long) out.put(b(sin(a))).put(b(cos(a))).put(b(up)) else out.put(b(sin(a))).put(b(up)).put(b(cos(a)))
            out.put(bone.toByte())
            out.put((c shr 16).toByte()).put((c shr 8).toByte()).put(c.toByte()).put(-1)
        }
        for (k in 0 until rings.size - 1) for (i in 0 until n) { corner(k, i); corner(k, i + 1); corner(k + 1, i + 1); corner(k, i); corner(k + 1, i + 1); corner(k + 1, i) }
    }
    protected fun egg(bone: Int, c: Int, x: Double, y: Double, z: Double, rx: Double, ry: Double, rz: Double, n: Int = 10, gap: (Double) -> Double = { 0.0 }) =
        tube(bone, c, *Array(9) { val a = (it / 8.0 - 0.5) * PI; val h = y + ry * sin(a); Ring(h, rx * cos(a) + 1e-4, rz * cos(a) + 1e-4, x, z, gap(h)) }, n = n)

    fun done(): ByteBuffer { out.flip(); return out }
}

/** Whether somebody waves at the rider: on about one [ride] in fifteen, and then only the once, even if the world is left and entered again. */
internal class Luck(private val ride: () -> Long) {
    private var now: Long? = null; private var kind = false; private var waved: String? = null
    @Synchronized fun waves(meeting: String): Boolean {
        val r = ride()
        if (r != now) { now = r; kind = Random(r).nextInt(15) == 0; waved = null }
        if (kind && waved == null) waved = meeting
        return kind && waved == meeting
    }
    companion object { val shared = Luck { Hub.began } }
}

/** What goes on in an endless world: who there is, and what they do as the rider comes by. */
internal abstract class Scene(protected val land: World, private val luck: Luck) {
    abstract val cast: List<Rig>
    /** Whether something is under way that should be finished even when the rider stands still. */
    var busy = false; protected set
    /** Moves everybody [dt] seconds on, for a rider [at] metres along. */
    abstract fun step(dt: Double, at: Double)

    protected var time = 0.0
    private var last = 0.0

    /** Starts every step. Going back to the beginning is a new ride, with everybody still to be met. */
    protected fun begin(dt: Double, at: Double) {
        time += dt; if (at < last - 1) again()
        if (dt > 0 && at - last in 0.0..1.0) speed = ease(speed, (at - last) / dt, dt, 3.0)
        last = at
    }
    /** How fast the rider goes, smoothed. */
    protected var speed = 0.0; private set
    protected abstract fun again()
    protected fun waves(n: Int) = luck.waves("${land.id} $n")

    protected fun ease(from: Double, to: Double, dt: Double, rate: Double) = from + (to - from) * (1 - kotlin.math.exp(-dt * rate))
    /** Where somebody is on the flat: to the right, and forward. */
    protected fun x(s: Double, off: Double) = land.swing(s) + off
    /** The turn that looks from one place to another. */
    protected fun towards(s: Double, off: Double, s2: Double, off2: Double) = kotlin.math.atan2(x(s2, off2) - x(s, off), s - s2)

    /** Everything standing between two places that somebody could bump into. */
    protected fun around(from: Double, to: Double) = (floor(from / World.STRETCH).toInt()..floor(to / World.STRETCH).toInt()).flatMap(land::things).filter { wide(it) > 0 }
    /** The room between somebody and the nearest thing. */
    protected fun room(all: List<Thing>, s: Double, off: Double) = all.minOfOrNull { hypot(x(it.s, it.off) - x(s, off), it.s - s) - wide(it) * 0.8 } ?: 99.0

    companion object {
        fun of(land: World, luck: Luck = Luck.shared): Scene? = when (land.id) { "snow" -> Shy(land, luck); "desert", "beach" -> Chase(land, luck); "meadow" -> Flock(land, luck); "jungle" -> Camp(land, luck); "forest" -> Rescue(land, luck); else -> null }
        /** Things tall enough to stand in front of somebody, with how wide they are. */
        fun wide(t: Thing) = t.size * when (t.kind) {
            Kind.SPRUCE, Kind.PINE -> 2.7; Kind.OAK, Kind.APPLE -> 1.0; Kind.BIRCH, Kind.DEAD_TREE, Kind.ACACIA, Kind.CACTUS -> 0.9
            Kind.COCONUT, Kind.FAN_PALM -> 0.6; Kind.BUSH, Kind.SHRUB, Kind.HYDRANGEA, Kind.BANANA -> 1.2
            Kind.BALE -> 0.9; Kind.ROCK, Kind.SNOW_ROCK, Kind.STUMP, Kind.MOSSY, Kind.LOG, Kind.ROWBOAT -> 1.9
            Kind.BARN, Kind.COTTAGE, Kind.CABIN, Kind.LOG_CABIN, Kind.BEACH_HOUSE -> 8.0; Kind.SILO, Kind.LIGHTHOUSE -> 4.0
            Kind.MESA -> 11.0; Kind.ARCH -> 4.6; else -> 0.0
        }
    }
}
