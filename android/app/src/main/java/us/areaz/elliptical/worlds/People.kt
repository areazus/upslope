package us.areaz.elliptical.worlds

import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random

/** Two walkers, a man and an older woman, out for a walk around the park, the other way round than the rider. They talk, step aside when the rider
 * comes, and one of them waves. Nothing here draws: it says where they are and how every limb is held. */
internal class Stroll(private val trail: Trail, private val random: Random = Random.Default) {
    val man = Person(false, 1.0); val woman = Person(true, 0.9)
    val both = listOf(man, woman)
    /** How far around they are. They walk towards 0. */
    var s = FIRST + random.nextDouble() * (trail.lap - 2 * FIRST); private set
    private var time = 0.0
    private var talker = man; private var until = 0.0
    var waver: Person? = null; private set
    private var last: Person? = null; private var row = 0

    /** Metres from the rider at [rider] forward to them, less than 0 once they are behind. */
    fun gap(rider: Double): Double { val g = (s - rider).mod(trail.lap); return if (g > trail.lap / 2) g - trail.lap else g }
    /** How far the rider moves over to the left for them. */
    fun room(rider: Double): Double { val g = gap(rider); return 0.3 * if (g > 0) soft((14 - g) / 9) else soft((5 + g) / 4) }
    /** Whether they are close enough in front to keep moving for, even when the rider stands still. */
    fun close(rider: Double) = gap(rider) in -4.0..60.0

    fun step(dt: Double, rider: Double) {
        s -= SPEED * dt; time += dt
        val g = gap(rider)
        if (time > until) { talker = if (talker === man) woman else man; until = time + 2.5 + random.nextDouble() * 3 }
        if (g !in 0.5..17.0) waver = null
        else if (waver == null) {
            // Either one, but never the same one more than twice running.
            var w = if (random.nextBoolean()) man else woman
            if (w === last && row >= 2) w = if (w === man) woman else man
            row = if (w === last) row + 1 else 1
            last = w; waver = w
        }
        val aside = if (g > 0) soft((22 - g) / 11) else soft((9 + g) / 5)
        man.side = 0.15 + 0.7 * aside; man.behind = 0.95 * aside
        woman.side = 0.9; woman.behind = 0.0
        val eye = trail.at(rider)
        for (p in both) {
            val spot = trail.at(s + p.behind)
            p.x = spot.x + cos(spot.heading) * p.side; p.y = spot.y - sin(spot.heading) * p.side
            p.turn = atan2(-sin(spot.heading), cos(spot.heading))
            val waves = p === waver
            var look = atan2(eye.x - p.x, -(eye.y - p.y)) - p.turn
            look = atan2(sin(look), cos(look)).coerceIn(-1.1, 1.1)
            // Towards each other, the listener more than the one talking.
            val partner = (if (p === man) 0.75 else -0.75) * (if (p === talker) 0.55 + 0.45 * sin(time * 0.9) else 1.0) * (1 - 0.6 * aside)
            fun ease(from: Double, to: Double, rate: Double) = from + (to - from) * (1 - exp(-dt * rate))
            p.look = ease(p.look, if (waves) look else partner, 5.0)
            p.wave = ease(p.wave, if (waves) 1.0 else 0.0, 5.0)
            p.talk = ease(p.talk, if (p === talker) 1.0 else 0.0, 4.0)
            p.phase += dt * SPEED * PI / (2 * p.swing * LEG * p.size)
            p.pose(time)
        }
    }

    class Person(val lady: Boolean, size: Double) : Rig(BONES, size) {
        var x = 0.0; var y = 0.0
        var side = 0.0; var behind = 0.0
        var phase = if (lady) 1.3 else 0.0
        var look = 0.0; var wave = 0.0; var talk = 0.0
        val swing = if (lady) 0.30 else 0.36
        fun pose(time: Double) {
            val a = sin(phase); val c = cos(phase)
            fun knee(c: Double) = 0.10 + (if (lady) 0.55 else 0.75) * max(0.0, c).let { it * it }
            val left = swing * a; val right = -swing * a
            val kl = knee(cos(phase + 0.4)); val kr = knee(-cos(phase + 0.4))
            fun reach(leg: Double, knee: Double) = THIGH * cos(leg) + SHIN * cos(knee - leg) + 0.10 * abs(sin(knee - leg))
            val lean = if (lady) 0.10 else 0.03
            // As high as the lower foot needs.
            joint(HIPS, -1, 0.0, max(reach(left, kl), reach(right, kr)), 0.0, lean, 0.05 * a, 0.0)
            joint(HEAD, HIPS, 0.0, 0.58, 0.0, -lean + 0.05 * sin(time * 5) * talk + 0.04 * sin(time * 2.3) * (1 - talk), look, 0.0)
            joint(MOUTH, HEAD, 0.0, 0.052, 0.098, 0.0, 0.0, 0.0, 1 + 2.2 * talk * abs(sin(time * 8.5) * sin(time * 3.1)))
            joint(THIGH_L, HIPS, 0.085, 0.0, 0.0, -left - lean, 0.0, 0.0); joint(SHIN_L, THIGH_L, 0.0, -THIGH, 0.0, kl, 0.0, 0.0)
            joint(THIGH_R, HIPS, -0.085, 0.0, 0.0, -right - lean, 0.0, 0.0); joint(SHIN_R, THIGH_R, 0.0, -THIGH, 0.0, kr, 0.0, 0.0)
            // The left hand helps with the talking, the right one waves.
            fun mix(a: Double, b: Double, k: Double) = a + (b - a) * k
            val t = talk * 0.9; val swinging = (if (lady) 0.22 else 0.34) * a
            joint(ARM_L, HIPS, 0.205, 0.46, 0.0, mix(swinging, -0.45, t), 0.0, 0.09)
            joint(HAND_L, ARM_L, 0.0, -0.29, 0.0, mix(-0.25, -1.35 + 0.28 * sin(time * 4.6), t), 0.0, mix(0.0, -0.25 + 0.25 * sin(time * 3.3), t))
            joint(ARM_R, HIPS, -0.205, 0.46, 0.0, mix(-swinging, -0.25, wave), 0.0, mix(-0.09, -2.05, wave))
            joint(HAND_R, ARM_R, 0.0, -0.29, 0.0, mix(-0.25, 0.0, wave), 0.0, mix(0.0, -0.75 + 0.42 * sin(time * 9), wave))
        }

        /** The body: triangles of place, side with the part's number, and colour. 20 bytes a corner. */
        override fun shape(): ByteBuffer = Look().run { if (lady) dressWoman() else dressMan(); done() }
    }

    /** The clothes and faces of the two. */
    private class Look : Body() {
        private fun face(brow: Int) {
            egg(HEAD, SKIN, 0.0, 0.11, 0.01, 0.078, 0.120, 0.096, 14)
            egg(HEAD, SKIN, 0.0, 0.098, 0.106, 0.014, 0.024, 0.020, 6)
            for (e in listOf(-1, 1)) {
                egg(HEAD, 0xF2ECE4, e * 0.031, 0.128, 0.091, 0.015, 0.009, 0.010, 6); egg(HEAD, 0x2A1C16, e * 0.031, 0.128, 0.098, 0.007, 0.008, 0.006, 6)
                egg(HEAD, brow, e * 0.032, 0.150, 0.092, 0.019, 0.004, 0.010, 6)
            }
            egg(MOUTH, 0x7E3B37, 0.0, 0.0, 0.0, 0.024, 0.006, 0.008, 8)
            tube(HIPS, SKIN, Ring(0.48, 0.055, 0.055), Ring(0.62, 0.050, 0.055))
        }
        private fun limbs(sleeve: Int, leg: Int, shoe: Int, loose: Double, upper: Int = leg) {
            for ((arm, hand) in listOf(ARM_L to HAND_L, ARM_R to HAND_R)) {
                tube(arm, sleeve, Ring(-0.31, 0.044 * loose, 0.044 * loose), Ring(-0.12, 0.050 * loose, 0.050 * loose), Ring(0.0, 0.058, 0.060), Ring(0.045, 0.038, 0.040), Ring(0.055, 0.001, 0.001))
                tube(hand, sleeve, Ring(-0.225, 0.034 * loose, 0.034 * loose), Ring(0.0, 0.043 * loose, 0.043 * loose), Ring(0.03, 0.02, 0.02))
                egg(hand, SKIN, 0.0, -0.285, 0.0, 0.026, 0.068, 0.038, 8)
                egg(hand, SKIN, 0.0, -0.262, 0.036, 0.012, 0.034, 0.013, 6)
            }
            for ((thigh, shin) in listOf(THIGH_L to SHIN_L, THIGH_R to SHIN_R)) {
                // What is under a long dress has its colour, so a knee that pushes against it looks like cloth.
                tube(thigh, upper, Ring(-0.46, 0.060 * loose, 0.062 * loose), Ring(-0.2, 0.074 * loose, 0.078 * loose), Ring(0.0, 0.086, 0.095), Ring(0.06, 0.06, 0.06))
                tube(shin, leg, Ring(-0.405, 0.050 * loose, 0.054 * loose), Ring(-0.10, 0.057 * loose, 0.060 * loose))
                tube(shin, upper, Ring(-0.10, 0.057 * loose, 0.060 * loose), Ring(0.03, 0.058 * loose, 0.060 * loose))
                egg(shin, shoe, 0.0, -0.428, 0.05, 0.046, 0.042, 0.125, 10)
            }
        }

        fun dressMan() {
            face(0x211A17)
            // Short dark hair, open at the face below the hairline.
            egg(HEAD, 0x211A17, 0.0, 0.140, -0.010, 0.087, 0.108, 0.104, 14) { if (it > 0.19) 0.0 else if (it > 0.12) 1.15 else 1.75 }
            for (e in listOf(-1, 1)) egg(HEAD, SKIN, e * 0.083, 0.108, 0.0, 0.012, 0.028, 0.018, 6)
            limbs(0x2F5B8C, 0x39404D, 0xE6E6E2, 1.0)
            tube(HIPS, 0x39404D, Ring(-0.13, 0.13, 0.10), Ring(-0.05, 0.165, 0.118), Ring(0.03, 0.160, 0.112), n = 14)
            tube(HIPS, 0x2F5B8C, Ring(-0.07, 0.176, 0.128), Ring(0.10, 0.172, 0.124), Ring(0.30, 0.190, 0.128), Ring(0.42, 0.200, 0.120), Ring(0.49, 0.140, 0.092), Ring(0.53, 0.068, 0.070), n = 14)
        }

        fun dressWoman() {
            face(0x6E6763)
            // Grey hair shows a little at the front, the rest is under the dupatta.
            egg(HEAD, 0xA8A29C, 0.0, 0.134, -0.006, 0.085, 0.108, 0.103, 14) { if (it > 0.195) 0.0 else 1.0 }
            limbs(DRESS, 0xEDE3D0, 0x6B4632, 1.15, DRESS)
            // A long loose kameez.
            tube(HIPS, DRESS, Ring(-0.47, 0.245, 0.270), Ring(-0.28, 0.218, 0.222), Ring(-0.05, 0.190, 0.152), Ring(0.12, 0.170, 0.135), Ring(0.32, 0.190, 0.135), Ring(0.43, 0.192, 0.118), Ring(0.50, 0.10, 0.08), n = 16)
            tube(HIPS, 0xD9B36A, Ring(-0.485, 0.249, 0.275), Ring(-0.450, 0.246, 0.270), n = 16)
            // The dupatta: over the head, around the shoulders, with one end down the front and the other down the back.
            egg(HEAD, SCARF, 0.0, 0.122, -0.018, 0.104, 0.140, 0.120, 16) { if (it > 0.215) 0.0 else 0.95 }
            tube(HIPS, SCARF, Ring(0.27, 0.250, 0.172, 0.0, -0.005), Ring(0.40, 0.246, 0.160, 0.0, -0.005), Ring(0.49, 0.180, 0.135, 0.0, -0.01), Ring(0.56, 0.112, 0.112, 0.0, -0.015), Ring(0.64, 0.104, 0.108, 0.0, -0.022, 0.7), n = 16)
            tube(HIPS, SCARF, Ring(-0.22, 0.070, 0.010, 0.10, 0.205), Ring(0.05, 0.066, 0.012, 0.10, 0.165), Ring(0.42, 0.055, 0.014, 0.09, 0.142), n = 8)
            tube(HIPS, SCARF, Ring(-0.18, 0.150, 0.014, 0.0, -0.212), Ring(0.10, 0.160, 0.016, 0.0, -0.172), Ring(0.44, 0.170, 0.018, 0.0, -0.140), n = 10)
        }
    }


    companion object {
        /** Metres a second. */
        const val SPEED = 1.15
        /** At least this far from the rider when a ride sets off, and somewhere else every time. */
        const val FIRST = 80.0
        const val THIGH = 0.43
        const val SHIN = 0.47
        const val LEG = THIGH + SHIN
        const val HIPS = 0; const val HEAD = 1; const val THIGH_L = 2; const val SHIN_L = 3; const val THIGH_R = 4; const val SHIN_R = 5
        const val ARM_L = 6; const val HAND_L = 7; const val ARM_R = 8; const val HAND_R = 9; const val MOUTH = 10
        const val BONES = 11
        private const val SKIN = 0xB98560
        private const val DRESS = 0x1F7A78
        private const val SCARF = 0xE9B7B4
        private fun soft(v: Double): Double { val t = v.coerceIn(0.0, 1.0); return t * t * (3 - 2 * t) }
    }
}
