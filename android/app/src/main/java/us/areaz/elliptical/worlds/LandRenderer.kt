package us.areaz.elliptical.worlds

import android.content.res.AssetManager
import android.opengl.GLES20.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.sin

/** An endless path through a made-up world, made a stretch at a time. */
internal class LandRenderer(assets: AssetManager, land: World, ready: () -> Unit, failed: (String) -> Unit) : WorldRenderer(assets, land, ready, failed) {
    private class Stretch(val n: Int, val things: List<Thing>, val solid: Int, val solids: Int, val cards: Int, val cardCount: Int)
    private val stretches = HashMap<Int, Stretch>()

    private val scene = Scene.of(land)
    /** Seconds the rider has stood still. */
    private var rested = 0.0

    override fun prepare() { stretches.clear(); scene?.let { cast(it.cast) } }

    /** Height of the ground as it is drawn: straight between the corners [build] gives it. */
    private fun ground(s: Double, off: Double): Double {
        val i = floor(s / 2) * 2; val u = (s - i) / 2; val j = ACROSS.indexOfLast { it <= off }.coerceIn(0, ACROSS.size - 2)
        val v = ((off - ACROSS[j]) / (ACROSS[j + 1] - ACROSS[j])).coerceIn(0.0, 1.0)
        fun h(s: Double) = land.height(s, ACROSS[j]) * (1 - v) + land.height(s, ACROSS[j + 1]) * v
        return h(i) * (1 - u) + h(i + 2) * u
    }

    override fun draw() {
        val here = floor(at / World.STRETCH).toInt()
        val shown = here - 1..here + AHEAD
        stretches.keys.filter { it !in shown }.forEach { n -> stretches.remove(n)?.let { glDeleteBuffers(2, intArrayOf(it.solid, it.cards), 0) } }
        // At most one new stretch a picture once under way, so making them never stalls.
        var made = 0
        for (n in shown) if (n !in stretches && (first || made++ == 0)) stretches[n] = build(n)

        val tilt = grade * TILT
        val x = land.swing(at)
        val ahead = 14.0
        // Everything is placed around the rider, so numbers stay small however far the ride goes.
        val dx = land.swing(at + ahead) - x; val far = hypot(dx, ahead)
        look(dx / far, -ahead / far, far, 0.0)
        aheadX = 0f; aheadZ = -1f

        models(x, tilt)
        rested = if (still) rested + passed else 0.0
        scene?.step(passed, at); alive = scene != null && scene.busy && rested < 20
        val who = scene?.cast?.filter { it.shown && it.s - at in -3.0..90.0 } ?: emptyList()
        fun where(r: Rig) = stand((land.swing(r.s) + r.off - x).toFloat(), (ground(r.s, r.off) + r.up).toFloat(), (at - r.s).toFloat())
        bodies(who, tilt, ::where)
        glUseProgram(solid)
        common(solid, tilt)
        bind(noise)
        for (t in stretches.values) {
            glUniform3f(loc(solid, "at"), -x.toFloat(), 0f, (at - t.n * World.STRETCH).toFloat())
            glBindBuffer(GL_ARRAY_BUFFER, t.solid)
            attribute(0, 3, GL_FLOAT, false, 16, 0); attribute(1, 4, GL_UNSIGNED_BYTE, true, 16, 12)
            glDrawArrays(GL_TRIANGLES, 0, t.solids)
        }
        glDisableVertexAttribArray(1)
        if (who.isNotEmpty()) {
            glEnable(GL_POLYGON_OFFSET_FILL); glPolygonOffset(-2f, -4f); glDepthMask(false)
            shadows(who, tilt) { r -> where(r).also { it[1] += 0.02f - r.up.toFloat() } }
            glDisable(GL_POLYGON_OFFSET_FILL); glDepthMask(true); glDisable(GL_BLEND)
        }

        glUseProgram(card)
        common(card, tilt)
        bind(atlas)
        glUniform3f(loc(card, "right"), view[0], view[4], view[8])
        for (t in stretches.values) {
            glUniform3f(loc(card, "at"), -x.toFloat(), 0f, (at - t.n * World.STRETCH).toFloat())
            cards(t.cards, t.cardCount)
        }
        glDisableVertexAttribArray(3); glDisableVertexAttribArray(2)
        sky(at / 6000 % 1)
    }

    private fun models(x: Double, tilt: Double) {
        glUseProgram(mesh)
        common(mesh, tilt)
        count()
        for (t in stretches.values) for (o in t.things) {
            val ahead = o.s - at
            val dx = land.swing(o.s) + o.off - x
            // The same distance the flat pictures use, so exactly one of the two shows.
            if (ahead * ahead + dx * dx >= o.kind.near * o.kind.near) continue
            val wide = models.getValue(o.kind).wide
            if (ahead < -wide * o.size) continue
            model(o.kind, dx, land.height(o.s, o.off), -ahead, o.turn, o.size, o.view, hypot(ahead, dx) / o.kind.near)
        }
        glDisableVertexAttribArray(2)
    }

    private fun build(n: Int): Stretch {
        val from = n * World.STRETCH.toDouble()
        val g = ByteBuffer.allocateDirect(200 * 1024).order(ByteOrder.nativeOrder())
        // Positions are kept relative to where the stretch begins; sideways ones are from the middle of the land.
        fun corner(s: Double, off: Double, up: Double, c: Int, grain: Int) {
            g.putFloat((land.swing(s) + off).toFloat()).putFloat((land.height(s, off) + up).toFloat()).putFloat((from - s).toFloat())
            g.put((c shr 16).toByte()).put((c shr 8).toByte()).put(c.toByte()).put(grain.toByte())
        }
        fun ground(s: Double, off: Double): Int {
            if (abs(off) < 1.4) return land.path
            // White where the waves break, then paler to deeper water.
            if (land.sea && off >= World.SHORE) return when { off < 21 -> 0xF7FBFA; off < 40 -> 0x4FC6C9; off < 75 -> 0x2C9FC4; else -> 0x2388B8 }
            val v = sin(s / 23 + off / 9) * 0.5 + sin(s / 9 - off / 14) * 0.3
            val lit = 1 + 0.10 * v + 0.12 * (land.height(s, off + 1) - land.height(s, off - 1))
            fun c(x: Int) = (x * lit).toInt().coerceIn(0, 255)
            return c(land.ground shr 16 and 255) shl 16 or (c(land.ground shr 8 and 255) shl 8) or c(land.ground and 255)
        }
        for (i in 0 until World.STRETCH / 2) for (j in 0 until ACROSS.size - 1) {
            val s0 = from + i * 2; val s1 = s0 + 2; val a = ACROSS[j]; val b = ACROSS[j + 1]
            for ((s, o) in listOf(s0 to a, s0 to b, s1 to b, s0 to a, s1 to b, s1 to a)) corner(s, o, 0.0, ground(s, o), 255)
        }
        /** A straight box from one place to another. */
        fun beam(s0: Double, o0: Double, u0: Double, s1: Double, o1: Double, u1: Double, wide: Double, tall: Double, c: Int) {
            fun shade(k: Double) = ((c shr 16 and 255) * k).toInt() shl 16 or (((c shr 8 and 255) * k).toInt() shl 8) or ((c and 255) * k).toInt()
            val along = abs(s1 - s0) > abs(o1 - o0)
            fun p(end: Int, side: Int, up: Int, col: Int) = corner((if (end == 0) s0 else s1) + if (along) 0.0 else side * wide / 2,
                (if (end == 0) o0 else o1) + if (along) side * wide / 2 else 0.0, (if (end == 0) u0 else u1) + up * tall, col, 0)
            for ((side, k) in listOf(-1 to 0.72, 1 to 0.86)) for ((e, u) in listOf(0 to 0, 1 to 0, 1 to 1, 0 to 0, 1 to 1, 0 to 1)) p(e, side, u, shade(k))
            for ((e, side) in listOf(0 to -1, 1 to -1, 1 to 1, 0 to -1, 1 to 1, 0 to 1)) p(e, side, 1, shade(1.0))
            // The end that faces the rider.
            for ((side, u) in listOf(-1 to 0, 1 to 0, 1 to 1, -1 to 0, 1 to 1, -1 to 1)) p(0, side, u, shade(0.93))
        }
        fun post(s: Double, off: Double, wide: Double, tall: Double, c: Int) = beam(s - wide / 2, off, 0.0, s + wide / 2, off, 0.0, wide, tall, c)
        for (side in listOf(-1, 1)) for (i in 0 until World.STRETCH / 4) {
            val s = from + i * 4 + if (side > 0) 0 else 1
            if (!land.fenced(s + side * 40)) continue
            val off = side * 3.6
            post(s, off, 0.13, 1.15, land.fence!!)
            if (land.fenced(s + 4 + side * 40)) for (u in listOf(0.45, 0.85)) beam(s, off, u, s + 4, off, u, 0.06, 0.12, land.fence)
        }
        for (s in land.gates(n)) {
            for (off in listOf(-2.6, 2.6)) post(s, off, 0.24, 3.6, 0x6B3DF0)
            // Violet and orange blocks across the top.
            for (i in 0 until 8) beam(s, -2.6 + i * 0.65, 3.0, s, -1.95 + i * 0.65, 3.0, 0.16, 0.6, if (i % 2 == 0) 0x6B3DF0 else 0xFF8A34)
        }
        val solids = g.position() / 16
        g.flip()
        val things = land.things(n)

        val c = ByteBuffer.allocateDirect(things.size * 6 * 32).order(ByteOrder.nativeOrder())
        for (o in things) {
            card(c, o.kind, o.view, o.size, land.swing(o.s) + o.off, land.height(o.s, o.off), from - o.s, o.kind.near)
        }
        c.flip()
        return Stretch(n, things, buffer(GL_ARRAY_BUFFER, g), solids, buffer(GL_ARRAY_BUFFER, c), things.size * 6)
    }

    private companion object {
        /** Stretches drawn in front of the rider. */
        const val AHEAD = 7
        val ACROSS = doubleArrayOf(-160.0, -110.0, -70.0, -45.0, -28.0, -16.0, -8.0, -4.0, -1.8, -1.2, 1.2, 1.8, 4.0, 8.0, 16.0, 19.0, 20.0, 22.0, 28.0, 45.0, 75.0, 110.0, 160.0)
    }
}
