package us.areaz.elliptical.worlds

import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/** A big shaggy fellow in the snow who would love to see the rider, but not to be seen. He looks out from behind a real spruce
 * and, once noticed, covers his eyes or stands there like a tree. Once in a blue moon he gives a small wave. Then he is gone behind it again. */
internal class Shy(land: World, luck: Luck) : Scene(land, luck) {
    enum class Trick { COVER, TREE, WAVE }
    val fellow = Fellow()
    override val cast = listOf(fellow)
    /** The tree he is behind. */
    var tree: Thing? = null; private set
    var trick = Trick.COVER; private set
    private var n = Int.MIN_VALUE
    override fun again() { n = Int.MIN_VALUE }
    /** How far he has come out, from 0 to 1. */
    var out = 0.0; private set

    /** A good spruce for the [n]th time: one that can be seen, with nothing else in front of where he looks out. */
    fun hiding(n: Int): Thing? {
        val r = Random(n * 613 + 5); val from = n * EVERY + 38; val to = (n + 1) * EVERY - 32
        val all = (floor(from / World.STRETCH).toInt() - 2..floor(to / World.STRETCH).toInt() + 1).flatMap(land::things).filter { wide(it) > 0 }
        val good = all.filter { t -> t.kind == Kind.SPRUCE && t.s in from..to && abs(t.off) in 7.5..16.0 && listOf(28.0, 22.0, 16.0, 11.0).all { g ->
            val (ps, po) = place(t, t.s - g, 1.0)
            abs(po) > 5.2 && all.none { it !== t && blocks(it, t.s - g, ps, po, wide(it) + 0.5) }
        } }
        return if (good.isEmpty()) null else good[r.nextInt(good.size)]
    }

    /** Whether something stands within [r] metres of the line from the rider to a place, or on the place. */
    fun blocks(t: Thing, at: Double, s: Double, off: Double, r: Double): Boolean {
        val ax = land.swing(at); val bx = x(s, off); val tx = x(t.s, t.off)
        val dx = bx - ax; val ds = s - at
        val k = (((tx - ax) * dx + (t.s - at) * ds) / (dx * dx + ds * ds)).coerceIn(0.0, 1.0)
        return hypot(ax + dx * k - tx, at + ds * k - t.s) < r
    }

    /** Where he is when he has come [out] that far, for a rider [at] metres along: always just behind the tree, or beside it towards the path. */
    fun place(t: Thing, at: Double, out: Double): Pair<Double, Double> {
        val tx = x(t.s, t.off); val ax = land.swing(at); val far = max(hypot(tx - ax, t.s - at), 0.1)
        val ux = (tx - ax) / far; val us = (t.s - at) / far; val r = wide(t); val side = if (t.off > 0) -1 else 1
        val back = r * 0.75 + 0.8; val by = side * out * (r + 1.35)
        val s = t.s + us * back - ux * by; val px = tx + ux * back + us * by
        return s to px - land.swing(s)
    }

    override fun step(dt: Double, at: Double) {
        begin(dt, at)
        val k = floor((at + 25) / EVERY).toInt()
        if (k != n) { n = k; tree = hiding(k); trick = if (k.mod(2) == 0) Trick.COVER else Trick.TREE; out = 0.0; fellow.rest() }
        val t = tree
        val g = if (t == null) -99.0 else t.s - at
        fellow.shown = t != null && g in -4.0..62.0
        if (t == null || !fellow.shown) { busy = false; return }
        val want = if (g in 9.5..42.0) 1.0 else 0.0
        out = ease(out, want, dt, 3.0)
        val (s, off) = place(t, at, soft(out))
        val moved = hypot(s - fellow.s, x(s, off) - x(fellow.s, fellow.off))
        fellow.s = s; fellow.off = off
        fellow.turn = towards(s, off, at, 0.0)
        val seen = g in 9.5..25.0
        if (seen && waves(k)) trick = Trick.WAVE
        fun go(from: Double, on: Boolean) = ease(from, if (on) 1.0 else 0.0, dt, 6.0)
        fellow.cover = go(fellow.cover, seen && trick == Trick.COVER); fellow.tree = go(fellow.tree, seen && trick == Trick.TREE); fellow.wave = go(fellow.wave, seen && trick == Trick.WAVE)
        fellow.go = ease(fellow.go, if (dt > 0) (moved / dt / 1.5).coerceIn(0.0, 1.0) else 0.0, dt, 6.0)
        fellow.phase += moved * 2.0
        fellow.pose(time)
        busy = abs(want - out) > 0.03 || g > 0
    }

    class Fellow : Rig(11, 2.8) {
        var phase = 0.0; var go = 0.0; var cover = 0.0; var tree = 0.0; var wave = 0.0
        fun rest() { cover = 0.0; tree = 0.0; wave = 0.0; go = 0.0 }

        fun pose(time: Double) {
            val a = sin(phase) * 0.42 * go
            fun knee(c: Double) = 0.16 + 0.7 * max(0.0, c) * go
            val kl = knee(cos(phase + 0.4)); val kr = knee(-cos(phase + 0.4)); val still = 1 - tree
            joint(HIPS, -1, 0.0, 0.0, 0.0, 0.10 * still, 0.0, 0.05 * sin(time * 1.6) * still)
            // Peers past the tree with his head to one side.
            joint(HEAD, HIPS, 0.0, 0.50, 0.05, -0.08 + 0.18 * cover, 0.12 * sin(time * 1.1) * still, 0.16 * sin(time * 0.8) * still)
            swell(HEAD, 1.32)
            joint(BROW, HEAD, 0.0, 0.172 + 0.018 * max(wave, 0.5 + 0.5 * sin(time * 2.1)) * still, 0.105)
            for (e in listOf(-1, 1)) {
                val l = if (e > 0) THIGH_L else THIGH_R
                joint(l, HIPS, 0.105 * e, 0.0, 0.0, -a * e - 0.10 * still - 0.08); joint(l + 1, l, 0.0, -0.36, 0.0, if (e > 0) kl else kr)
                val arm = if (e > 0) ARM_L else ARM_R; val w = if (e > 0) 0.0 else wave
                // Hanging and swinging, then up in front of the eyes, out like branches, or waving.
                val rx = mix(mix(a * e * 0.9, -0.95, cover), 0.0, max(tree, w)); val ry = mix(0.0, -0.62 * e, cover)
                val rz = mix(mix(0.12 * e, 0.0, cover), e * mix(1.95 + 0.03 * sin(time * 14), 2.2, w), max(tree, w))
                joint(arm, HIPS, 0.29 * e, 0.43, 0.0, rx, ry, rz)
                joint(arm + 1, arm, 0.0, -0.36, 0.0, mix(mix(-0.25, -2.12, cover), 0.0, max(tree, w)), 0.0, mix(0.0, e * mix(0.35, 0.55 + 0.45 * sin(time * 9), w), max(tree, w)))
            }
            // Stands on whichever foot is lower.
            lift(-minOf(sole(THIGH_L + 1), sole(THIGH_R + 1)))
        }
        fun sole(shin: Int) = minOf(spot(shin, 0.0, -0.41, -0.06)[1], spot(shin, 0.0, -0.41, 0.18)[1]) / size

        override fun shape(): ByteBuffer = Fur().done()
    }

    private class Fur : Body() {
        /** Hair in layers, each hanging a little over the next. */
        private fun shag(bone: Int, from: Double, to: Double, layers: Int, n: Int, wide: (Double) -> Pair<Double, Double>) {
            val h = (from - to) / layers
            for (i in 0 until layers) {
                val top = from - i * h; val (ax, az) = wide(top); val (bx, bz) = wide(top - h)
                tube(bone, if (i % 2 == 0) COAT else DARK, Ring(top - h * 1.1, bx * 1.10, bz * 1.10, jag = h * 0.55), Ring(top - h * 0.5, (ax + bx) / 2 * 1.04, (az + bz) / 2 * 1.04), Ring(top + h * 0.15, ax * 0.94, az * 0.94), n = n)
            }
        }
        init {
            shag(HIPS, 0.46, -0.17, 5, 20) { y -> val k = sin(((y + 0.35) / 0.95).coerceIn(0.0, 1.0) * PI); 0.15 + 0.145 * k to 0.13 + 0.11 * k }
            tube(HIPS, COAT, Ring(0.30, 0.300, 0.225, jag = 0.06), Ring(0.42, 0.300, 0.21), Ring(0.52, 0.235, 0.175), Ring(0.62, 0.11, 0.11), n = 20)
            egg(HEAD, COAT, 0.0, 0.13, -0.015, 0.135, 0.185, 0.128, 16)
            // Long hair down the sides and a beard, all ragged.
            tube(HEAD, DARK, Ring(-0.13, 0.115, 0.105, 0.0, 0.0, 0.0, 0.07), Ring(0.0, 0.150, 0.130, 0.0, -0.015, 0.75), Ring(0.13, 0.142, 0.132, 0.0, -0.02, 0.75), Ring(0.24, 0.100, 0.10, 0.0, -0.02, 0.6), n = 18)
            tube(HEAD, COAT, Ring(-0.12, 0.030, 0.012, 0.0, 0.125, jag = 0.04), Ring(-0.03, 0.075, 0.040, 0.0, 0.10), Ring(0.025, 0.070, 0.040, 0.0, 0.085), n = 12)
            // Windblown on top.
            for ((x, l) in listOf(-0.07 to 0.05, -0.025 to 0.08, 0.025 to 0.07, 0.07 to 0.04)) tube(HEAD, COAT, Ring(0.25, 0.040, 0.040, x, -0.01), Ring(0.30 + l * 0.4, 0.022, 0.022, x + 0.03, -0.01), Ring(0.30 + l, 0.001, 0.001, x + 0.08, -0.02), n = 6)
            // Flat bare face, broad flat nose and a shy smile.
            egg(HEAD, FACE, 0.0, 0.105, 0.045, 0.098, 0.105, 0.078, 14)
            egg(HEAD, 0x6C7E97, 0.0, 0.092, 0.118, 0.034, 0.018, 0.016, 10)
            tube(HEAD, 0x3C4657, Ring(0.030, 0.010, 0.010, 0.0, 0.112), Ring(0.036, 0.030, 0.014, 0.0, 0.110), Ring(0.050, 0.050, 0.013, 0.0, 0.104), Ring(0.054, 0.050, 0.010, 0.0, 0.100), n = 10)
            egg(HEAD, 0xE79C9C, 0.0, 0.037, 0.120, 0.015, 0.007, 0.007, 8)
            for (e in listOf(-1, 1)) { egg(HEAD, 0xFAFAF6, e * 0.040, 0.128, 0.112, 0.030, 0.033, 0.018, 10); egg(HEAD, 0x241A18, e * 0.036, 0.125, 0.127, 0.014, 0.016, 0.008, 8) }
            for (e in listOf(-1, 1)) egg(BROW, DARK, e * 0.044, 0.0, 0.010, 0.042, 0.015, 0.020, 8)
            for (e in listOf(-1, 1)) {
                val l = if (e > 0) THIGH_L else THIGH_R; val arm = if (e > 0) ARM_L else ARM_R
                shag(l, 0.05, -0.36, 3, 12) { y -> 0.105 + y * 0.05 to 0.115 + y * 0.05 }; shag(l + 1, 0.02, -0.33, 3, 12) { y -> 0.082 - y * 0.05 to 0.088 - y * 0.05 }
                egg(l + 1, FACE, 0.0, -0.375, 0.065, 0.100, 0.040, 0.175, 10)
                egg(arm, COAT, 0.0, 0.0, 0.0, 0.112, 0.112, 0.112, 10); shag(arm, 0.0, -0.36, 3, 12) { 0.100 to 0.102 }
                egg(arm + 1, COAT, 0.0, 0.0, 0.0, 0.092, 0.092, 0.094, 8); shag(arm + 1, 0.0, -0.34, 3, 12) { y -> 0.086 - y * 0.07 to 0.088 - y * 0.07 }
                egg(arm + 1, FACE, 0.0, -0.42, 0.0, 0.055, 0.095, 0.072, 8)
            }
        }
    }

    companion object {
        /** Metres from one time to the next. */
        const val EVERY = 180.0
        const val HIPS = 0; const val HEAD = 1; const val THIGH_L = 2; const val THIGH_R = 4; const val ARM_L = 6; const val ARM_R = 8; const val BROW = 10
        private const val COAT = 0xF7F8FA; private const val DARK = 0xE8EDF4; private const val FACE = 0x8597AE
        private fun soft(v: Double) = Rig.soft(v)
    }
}
