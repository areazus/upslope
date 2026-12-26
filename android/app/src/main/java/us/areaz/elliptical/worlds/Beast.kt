package us.areaz.elliptical.worlds

import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

internal enum class Breed(val leg: Double, val long: Double, val girth: Double, val neck: Double) {
    FOX(0.50, 0.62, 0.150, 0.20), CAT(0.44, 0.60, 0.135, 0.17), PANTHER(0.56, 0.86, 0.180, 0.17), DOG(0.52, 0.66, 0.165, 0.24), SHEEP(0.40, 0.56, 0.290, 0.16),
    HORNED(0.36, 0.60, 0.230, 0.16), LONG_NECK(0.58, 0.72, 0.250, 0.95)
}

/** Anybody on four legs. [scarf] is only for sheep. */
internal class Beast(val breed: Breed, size: Double, private val scarf: Int = 0) : Rig(12, size) {
    var phase = 0.0
    /** From standing (0) through walking to a full gallop (1). */
    var go = 0.0
    var graze = 0.0; var sit = 0.0
    /** Up on the hind legs, and lying stretched out as in a leap. */
    var rear = 0.0; var stretch = 0.0
    var look = 0.0; var nod = 0.0; var wag = 0.0

    /** How far the back tilts for him to sit with all paws down. */
    private val seat = kotlin.math.asin((breed.leg * 0.86 - breed.girth) / breed.long)

    fun pose(time: Double) {
        val run = soft((go - 0.35) / 0.4); val pitch = -1.22 * rear - seat * sit + 0.13 * sin(phase + 0.6) * run * (1 - stretch)
        joint(BODY, -1, 0.0, breed.leg, -breed.long / 2, pitch, 0.0, 0.10 * sin(time * 7) * rear)
        joint(HEAD, BODY, 0.0, breed.girth * 0.45, breed.long + breed.girth * 0.35, -pitch * 0.92 + nod + graze * 1.25 + 0.10 * sin(time * 9) * rear, look, 0.0)
        joint(TAIL, BODY, 0.0, breed.girth * 0.45, -breed.girth * 0.75, (if (breed == Breed.DOG || breed == Breed.CAT) 0.55 else 0.05) - 0.35 * run - pitch * 0.5, wag * 0.5 * sin(time * 11) + 0.12 * sin(time * 1.7))
        joint(TIP, TAIL, 0.0, 0.0, -TAILS, (if (breed == Breed.PANTHER) 0.6 else 0.25) * (1 - run), wag * 0.4 * sin(time * 11 - 0.7) + 0.35 * sin(time * 1.7 - 1))
        // A long neck needs a head that stays level, wherever the neck points.
        if (breed == Breed.LONG_NECK) joint(TIP, HEAD, 0.0, breed.neck, 0.03, -nod + 0.10 * sin(time * 1.4), 0.12 * sin(time * 0.9))
        for (e in listOf(-1, 1)) for (front in listOf(false, true)) {
            val i = (if (front) 4 else 8) + (if (e > 0) 0 else 2)
            val walk = sin(phase + if ((e > 0) == front) 0.0 else PI); val gallop = sin(phase + (if (front) 0.0 else 2.5) + 0.35 * e)
            val swing = mix(walk * 0.45 * min(go * 3, 1.0), gallop * 0.95, run) * (1 - sit) * (1 - stretch)
            val lifted = max(0.0, sin(phase + (if (front) 0.0 else 2.5) + 1.3)) * run
            var top = -pitch + swing; var low = 0.12 + 1.1 * lifted * (1 - stretch)
            if (front) {
                top = mix(top, -0.35 + 0.45 * sin(time * 9 + e), rear); low = mix(low, 1.0, rear); top = mix(top, -1.45, stretch)
            } else { top = mix(top, -pitch - 1.9, sit); low = mix(low, 1.9, sit); top = mix(top, 1.45, stretch); low = -low * 0.6 * (1 - sit) + low * sit }
            joint(i, BODY, breed.girth * 0.58 * e, -breed.girth * 0.25, if (front) breed.long else 0.0, top)
            joint(i + 1, i, 0.0, -breed.leg * 0.42, 0.0, low)
        }
        var ground = min(spot(BODY, 0.0, -breed.girth * 0.95, 0.0)[1], spot(BODY, 0.0, -breed.girth * 0.95, breed.long)[1])
        for (i in listOf(5, 7, 9, 11)) if (i < 8 || sit < 0.5) ground = min(ground, sole(i))
        lift(-ground / size)
    }
    fun sole(shin: Int) = spot(shin, 0.0, -breed.leg * 0.47, 0.03)[1]

    override fun shape(): ByteBuffer = Coat(breed, scarf).done()

    private class Coat(val breed: Breed, scarf: Int) : Body() {
        val g = breed.girth; val l = breed.long
        fun eyes(y: Double, z: Double, apart: Double, white: Int, pupil: Int, r: Double) { for (e in listOf(-1, 1)) { egg(HEAD, white, e * apart, y, z, r, r * 1.15, r * 0.7, 8); egg(HEAD, pupil, e * apart * 0.92, y, z + r * 0.5, r * 0.55, r * 0.75, r * 0.4, 6) } }
        fun ears(c: Int, inside: Int, x: Double, y: Double, z: Double, wide: Double, tall: Double) { for (e in listOf(-1, 1)) {
            tube(HEAD, c, Ring(y, wide, wide * 0.5, e * x, z), Ring(y + tall * 0.5, wide * 0.62, wide * 0.34, e * x * 1.12, z), Ring(y + tall, 0.002, 0.002, e * x * 1.25, z), n = 8)
            tube(HEAD, inside, Ring(y + 0.01, wide * 0.55, wide * 0.3, e * x, z + wide * 0.28), Ring(y + tall * 0.72, 0.002, 0.002, e * x * 1.16, z + wide * 0.18), n = 6)
        } }
        fun legs(c: Int, foot: Int, r: Double) { for (i in listOf(4, 6, 8, 10)) {
            egg(i, c, 0.0, 0.0, 0.0, r * 1.5, r * 2.0, r * 1.9, 8)
            tube(i, c, Ring(-breed.leg * 0.44, r * 0.85, r * 0.9), Ring(0.0, r * 1.25, r * 1.5), n = 8)
            tube(i + 1, foot, Ring(-breed.leg * 0.44, r * 0.7, r * 0.7), Ring(0.01, r * 0.88, r * 0.92), n = 8)
            egg(i + 1, foot, 0.0, -breed.leg * 0.44, r * 0.5, r * 0.95, r * 0.55, r * 1.4, 8)
        } }
        /** Chest forward, slim at the waist. */
        fun trunk(c: Int, belly: Int) {
            tube(BODY, c, Ring(-g * 1.0, 0.004, 0.004), Ring(-g * 0.75, g * 0.6, g * 0.66), Ring(0.0, g * 0.95, g * 0.98), Ring(l * 0.4, g * 0.82, g * 0.84), Ring(l * 0.85, g, g * 1.08), Ring(l + g * 0.55, g * 0.62, g * 0.8, 0.0, g * 0.12), Ring(l + g * 0.95, 0.004, 0.004, 0.0, g * 0.2), n = 12, long = true)
            tube(BODY, belly, Ring(l * 0.35, g * 0.3, g * 0.2, 0.0, -g * 0.68), Ring(l * 0.85, g * 0.72, g * 0.72, 0.0, -g * 0.42), Ring(l + g * 0.75, g * 0.45, g * 0.6, 0.0, -g * 0.08), Ring(l + g * 1.02, 0.004, 0.004, 0.0, 0.0), n = 10, long = true)
        }
        fun tail(c: Int, tip: Int, a: Double, b: Double, z: Double) {
            tube(TAIL, c, Ring(-TAILS * 1.02, b, b), Ring(-TAILS * 0.5, (a + b) / 2, (a + b) / 2), Ring(0.03, a, a), n = 8, long = true)
            tube(TIP, tip, Ring(-z, 0.003, 0.003), Ring(-z * 0.65, b * 0.75, b * 0.75), Ring(0.02, b, b), n = 8, long = true)
        }
        init { when (breed) {
            Breed.FOX -> { val c = 0xE2762B; val white = 0xFBF1E2; val dark = 0x4A2C22
                trunk(c, white); legs(c, dark, 0.045); tail(c, white, 0.05, 0.115, 0.30)
                tube(HEAD, c, Ring(-0.05, 0.10, 0.12), Ring(0.16, 0.085, 0.09, 0.0, 0.07), n = 10); egg(HEAD, c, 0.0, 0.20, 0.10, 0.135, 0.115, 0.13, 12)
                // Long pointed muzzle, white below.
                tube(HEAD, c, Ring(0.12, 0.10, 0.075, 0.0, 0.185), Ring(0.26, 0.050, 0.040, 0.0, 0.170), Ring(0.37, 0.018, 0.018, 0.0, 0.165), n = 10, long = true)
                tube(HEAD, white, Ring(0.08, 0.115, 0.06, 0.0, 0.140), Ring(0.24, 0.050, 0.030, 0.0, 0.142), Ring(0.35, 0.016, 0.012, 0.0, 0.150), n = 10, long = true)
                egg(HEAD, 0x2A1E1C, 0.0, 0.170, 0.375, 0.024, 0.020, 0.020, 8); eyes(0.235, 0.205, 0.056, 0xFFF7DF, 0x2A1E1C, 0.030); ears(c, dark, 0.085, 0.27, 0.08, 0.060, 0.17) }
            Breed.CAT -> { val c = 0xF0A24A; val stripe = 0xC97428; val cream = 0xFFF0D8
                trunk(c, cream); legs(c, cream, 0.040); tail(c, stripe, 0.034, 0.030, 0.30)
                for (z in listOf(0.02, 0.17, 0.32, 0.47)) tube(BODY, stripe, Ring(z, g * 0.50, g * 0.32, 0.0, g * 0.60), Ring(z + 0.03, g * 0.66, g * 0.42, 0.0, g * 0.60), Ring(z + 0.06, g * 0.50, g * 0.32, 0.0, g * 0.60), n = 10, long = true)
                tube(HEAD, c, Ring(-0.05, 0.085, 0.10), Ring(0.13, 0.075, 0.08, 0.0, 0.05), n = 10); egg(HEAD, c, 0.0, 0.19, 0.09, 0.165, 0.135, 0.135, 14)
                egg(HEAD, cream, 0.0, 0.140, 0.19, 0.085, 0.055, 0.055, 10); egg(HEAD, 0xE2788A, 0.0, 0.170, 0.243, 0.020, 0.014, 0.012, 6)
                for (x in listOf(-0.045, 0.0, 0.045)) egg(HEAD, stripe, x, 0.305, 0.12, 0.013, 0.012, 0.055, 6)
                for (e in listOf(-1, 1)) for (y in listOf(0.13, 0.155)) tube(HEAD, 0xFFFFFF, Ring(0.20, 0.004, 0.003, e * 0.05, y), Ring(0.21, 0.004, 0.003, e * 0.20, y + 0.01), n = 4, long = true)
                eyes(0.225, 0.190, 0.065, 0xE8F6B0, 0x20301C, 0.040); ears(c, 0xF3B9A6, 0.105, 0.27, 0.07, 0.060, 0.12) }
            Breed.PANTHER -> { val c = 0x2B2C3A; val sheen = 0x3A3C4F
                trunk(c, sheen); legs(c, c, 0.055); tail(c, c, 0.040, 0.034, 0.40)
                tube(HEAD, c, Ring(-0.05, 0.125, 0.15), Ring(0.15, 0.11, 0.11, 0.0, 0.07), n = 10); egg(HEAD, c, 0.0, 0.19, 0.12, 0.150, 0.130, 0.150, 14)
                egg(HEAD, sheen, 0.0, 0.145, 0.24, 0.085, 0.062, 0.075, 10); egg(HEAD, 0x14141C, 0.0, 0.178, 0.312, 0.027, 0.018, 0.014, 8)
                eyes(0.225, 0.225, 0.062, 0xB9E45A, 0x14141C, 0.031)
                for (e in listOf(-1, 1)) { egg(HEAD, c, e * 0.105, 0.31, 0.07, 0.042, 0.045, 0.022, 8); egg(HEAD, 0x6C5B6E, e * 0.105, 0.31, 0.086, 0.026, 0.028, 0.012, 6) } }
            Breed.DOG -> { val c = 0x3A3F4B; val white = 0xF8F6F0
                trunk(c, white); legs(c, white, 0.045); tail(c, white, 0.05, 0.07, 0.24)
                tube(BODY, 0xD8433B, Ring(l + g * 0.30, g * 0.92, g * 1.02, 0.0, g * 0.06), Ring(l + g * 0.62, g * 0.78, g * 0.92, 0.0, g * 0.10), n = 12, long = true)
                tube(HEAD, c, Ring(-0.05, 0.11, 0.13), Ring(0.17, 0.09, 0.10, 0.0, 0.07), n = 10); egg(HEAD, c, 0.0, 0.225, 0.10, 0.135, 0.125, 0.135, 14)
                egg(HEAD, white, 0.0, 0.255, 0.150, 0.032, 0.105, 0.090, 8)
                tube(HEAD, white, Ring(0.12, 0.085, 0.075, 0.0, 0.185), Ring(0.28, 0.058, 0.052, 0.0, 0.175), Ring(0.34, 0.010, 0.010, 0.0, 0.175), n = 10, long = true)
                egg(HEAD, 0x1C1C22, 0.0, 0.205, 0.338, 0.026, 0.021, 0.020, 8); egg(HEAD, 0xE77F86, 0.0, 0.118, 0.27, 0.024, 0.010, 0.045, 8); eyes(0.262, 0.212, 0.058, 0xFFFFFF, 0x2B1C14, 0.032)
                for (e in listOf(-1, 1)) { egg(HEAD, 0x2A2D37, e * 0.125, 0.29, 0.07, 0.030, 0.050, 0.050, 8); egg(HEAD, 0x2A2D37, e * 0.150, 0.235, 0.09, 0.022, 0.065, 0.045, 8) } }
            Breed.HORNED -> { val c = 0x8F72D6; val belly = 0xE6DAF7; val horn = 0xFFF6DF; val vest = 0xFF8A1F
                trunk(c, belly); legs(c, c, 0.075); tube(TAIL, c, Ring(-0.40, 0.004, 0.004), Ring(-0.20, 0.055, 0.055), Ring(0.06, 0.120, 0.120), n = 10, long = true)
                for (i in listOf(4, 6, 8, 10)) for (x in listOf(-0.04, 0.0, 0.04)) egg(i + 1, horn, x, -breed.leg * 0.46, 0.135, 0.017, 0.017, 0.020, 6)
                // Bright work vest with a pale band.
                tube(BODY, vest, Ring(l * 0.30, g * 0.90, g * 0.92, 0.0, 0.01), Ring(l * 0.80, g * 1.06, g * 1.14, 0.0, 0.01), n = 14, long = true); tube(BODY, 0xF7F3C8, Ring(l * 0.50, g * 1.02, g * 1.05, 0.0, 0.01), Ring(l * 0.60, g * 1.06, g * 1.10, 0.0, 0.01), n = 14, long = true)
                // Frill, face with a beak, and three horns.
                egg(HEAD, 0x6F55BC, 0.0, 0.25, 0.06, 0.265, 0.245, 0.040, 16); egg(HEAD, 0xF3C9E6, 0.0, 0.25, 0.085, 0.220, 0.200, 0.035, 14)
                for (k in 0 until 7) { val a = (k - 3) * 0.52; egg(HEAD, horn, 0.262 * sin(a), 0.25 + 0.243 * kotlin.math.cos(a), 0.065, 0.032, 0.032, 0.024, 6) }
                egg(HEAD, c, 0.0, 0.17, 0.17, 0.150, 0.145, 0.170, 14); egg(HEAD, c, 0.0, 0.11, 0.30, 0.095, 0.085, 0.095, 10); egg(HEAD, horn, 0.0, 0.085, 0.385, 0.045, 0.050, 0.035, 8)
                tube(HEAD, horn, Ring(0.17, 0.030, 0.030, 0.0, 0.345), Ring(0.25, 0.003, 0.003, 0.0, 0.375), n = 8)
                for (e in listOf(-1, 1)) tube(HEAD, horn, Ring(0.25, 0.034, 0.034, e * 0.095, 0.20), Ring(0.35, 0.020, 0.020, e * 0.115, 0.24), Ring(0.43, 0.002, 0.002, e * 0.120, 0.30), n = 8)
                eyes(0.205, 0.300, 0.078, 0xFFFFFF, 0x241A30, 0.036)
                // Hard hat.
                egg(HEAD, 0xFFD02E, 0.0, 0.300, 0.165, 0.092, 0.085, 0.100, 12); egg(HEAD, 0xF2BC10, 0.0, 0.300, 0.190, 0.108, 0.012, 0.130, 12) }
            Breed.LONG_NECK -> { val c = 0x55AEDD; val belly = 0xE4F4FA; val spot = 0x3C8FC4; val vest = 0xE0413A; val n = breed.neck
                trunk(c, belly); legs(c, c, 0.075); tube(TAIL, c, Ring(-0.72, 0.003, 0.003, 0.0, -0.20), Ring(-0.40, 0.045, 0.045, 0.0, -0.13), Ring(0.08, 0.130, 0.130), n = 10, long = true)
                tube(BODY, vest, Ring(l * 0.25, g * 0.90, g * 0.92, 0.0, 0.01), Ring(l * 0.82, g * 1.06, g * 1.14, 0.0, 0.01), n = 14, long = true); tube(BODY, 0xF7F3C8, Ring(l * 0.48, g * 1.02, g * 1.05, 0.0, 0.01), Ring(l * 0.57, g * 1.06, g * 1.10, 0.0, 0.01), n = 14, long = true)
                for ((z, x) in listOf(-0.02 to 0.10, 0.10 to -0.09)) egg(BODY, spot, x, g * 0.86, z, 0.055, 0.030, 0.055, 8)
                tube(HEAD, c, Ring(-0.12, 0.155, 0.160), Ring(0.12, 0.110, 0.115), Ring(n * 0.6, 0.074, 0.078), Ring(n + 0.02, 0.066, 0.070), n = 12)
                for (k in 0..3) egg(HEAD, spot, 0.0, 0.16 + k * 0.2, -0.105 + k * 0.012, 0.040 - k * 0.004, 0.045, 0.022, 8)
                egg(TIP, c, 0.0, 0.04, 0.05, 0.115, 0.105, 0.135, 14); egg(TIP, c, 0.0, 0.0, 0.17, 0.090, 0.068, 0.095, 12); egg(TIP, belly, 0.0, -0.028, 0.165, 0.078, 0.046, 0.085, 10)
                for (e in listOf(-1, 1)) { egg(TIP, 0x2A6C97, e * 0.030, 0.030, 0.258, 0.010, 0.008, 0.008, 6); egg(TIP, 0xFFFFFF, e * 0.070, 0.080, 0.125, 0.036, 0.042, 0.026, 10); egg(TIP, 0x17222B, e * 0.066, 0.080, 0.146, 0.018, 0.025, 0.014, 8) }
                // Red helmet, higher in front.
                egg(TIP, vest, 0.0, 0.125, 0.02, 0.105, 0.085, 0.115, 12); egg(TIP, 0xB92F2A, 0.0, 0.120, 0.01, 0.135, 0.012, 0.165, 12); tube(TIP, 0xFFD02E, Ring(0.130, 0.035, 0.012, 0.0, 0.125), Ring(0.215, 0.022, 0.010, 0.0, 0.098), n = 8) }
            Breed.SHEEP -> { val wool = 0xFBF0D6; val face = 0xC99A72
                // A cloud of wool.
                egg(BODY, wool, 0.0, 0.03, l * 0.5, g * 1.02, g * 0.98, l * 0.5 + g * 0.62, 14)
                for (k in 0 until 3) for (a in 0 until 7) { val t = a * PI * 2 / 7 + k * 0.45; egg(BODY, if ((a + k) % 3 == 0) 0xF2E4C4 else wool, g * 0.74 * sin(t), 0.03 + g * 0.72 * kotlin.math.cos(t), l * (0.02 + 0.48 * k), 0.135, 0.135, 0.150, 8) }
                egg(TAIL, wool, 0.0, 0.05, 0.03, 0.075, 0.075, 0.085, 8)
                for (i in listOf(4, 6, 8, 10)) { tube(i, face, Ring(-breed.leg * 0.44, 0.040, 0.040), Ring(0.0, 0.048, 0.048), n = 8); tube(i + 1, face, Ring(-breed.leg * 0.40, 0.034, 0.034), Ring(0.01, 0.040, 0.040), n = 8); tube(i + 1, 0x6B4A35, Ring(-breed.leg * 0.50, 0.046, 0.050), Ring(-breed.leg * 0.36, 0.036, 0.038), n = 8) }
                egg(HEAD, wool, 0.0, 0.05, 0.00, 0.135, 0.135, 0.12, 10); egg(HEAD, face, 0.0, 0.13, 0.13, 0.105, 0.115, 0.135, 12); egg(HEAD, 0xDDB592, 0.0, 0.085, 0.215, 0.075, 0.062, 0.068, 10)
                for (e in listOf(-1, 1)) egg(HEAD, 0x7A4E3A, e * 0.022, 0.100, 0.277, 0.009, 0.007, 0.006, 6)
                tube(HEAD, 0x7A4E3A, Ring(0.050, 0.012, 0.008, 0.0, 0.262), Ring(0.062, 0.036, 0.008, 0.0, 0.262), n = 6)
                eyes(0.180, 0.215, 0.050, 0xFFFFFF, 0x2B1C14, 0.034)
                for (e in listOf(-1, 1)) egg(HEAD, face, e * 0.155, 0.165, 0.08, 0.075, 0.026, 0.042, 8)
                for ((x, z) in listOf(-0.06 to 0.06, 0.06 to 0.06, 0.0 to 0.10, 0.0 to 0.02)) egg(HEAD, wool, x, 0.24, z, 0.062, 0.055, 0.060, 8)
                egg(BODY, scarf, 0.0, g * 0.42, l + g * 0.42, 0.175, 0.150, 0.075, 12); tube(BODY, scarf, Ring(-0.16, 0.050, 0.014, 0.05, l + g * 0.86), Ring(0.10, 0.034, 0.020, 0.03, l + g * 0.72), n = 6) }
        } }
    }
    companion object { const val BODY = 0; const val HEAD = 1; const val TAIL = 2; const val TIP = 3; const val TAILS = 0.30 }
}

/** A long-legged bird that never flies when it can run. */
internal class Bird(size: Double) : Rig(7, size) {
    var phase = 0.0; var go = 0.0
    fun pose(time: Double) {
        joint(0, -1, 0.0, 0.56, 0.0, 0.10 * go + 0.05 * sin(phase * 2) * go); joint(1, 0, 0.0, 0.08, 0.17, 0.22 * go + 0.08 * sin(phase * 2 + 1) * go); joint(2, 0, 0.0, 0.05, -0.20, 0.30 - 0.25 * go + 0.06 * sin(time * 5))
        for (e in listOf(-1, 1)) { val i = if (e > 0) 3 else 5; val p = phase + if (e > 0) 0.0 else PI
            joint(i, 0, 0.065 * e, -0.06, 0.0, -0.15 + 0.95 * sin(p) * go); joint(i + 1, i, 0.0, -0.26, 0.0, 0.10 + 1.1 * max(0.0, sin(p + 1.4)) * go) }
        lift(-min(sole(4), sole(6)) / size)
    }
    fun sole(i: Int) = spot(i, 0.0, -0.265, 0.04)[1]
    override fun shape(): ByteBuffer = object : Body() { init {
        val c = 0x8A6F52; val pale = 0xF2E6CF; val dark = 0x4B3A2E
        tube(0, c, Ring(-0.28, 0.004, 0.004, 0.0, 0.05), Ring(-0.16, 0.085, 0.085, 0.0, 0.03), Ring(0.02, 0.135, 0.130), Ring(0.16, 0.110, 0.125, 0.0, 0.03), Ring(0.25, 0.004, 0.004, 0.0, 0.07), n = 12, long = true)
        egg(0, pale, 0.0, -0.045, 0.05, 0.105, 0.095, 0.17, 10)
        for (e in listOf(-1, 1)) { egg(0, dark, e * 0.118, 0.025, -0.05, 0.030, 0.075, 0.18, 8); for (z in listOf(-0.12, -0.04, 0.04)) egg(0, pale, e * 0.146, 0.02, z, 0.008, 0.030, 0.014, 6) }
        tube(1, c, Ring(-0.05, 0.078, 0.080), Ring(0.14, 0.050, 0.050, 0.0, 0.05), Ring(0.27, 0.048, 0.050, 0.0, 0.09), n = 10); tube(1, pale, Ring(-0.02, 0.055, 0.045, 0.0, 0.050), Ring(0.18, 0.034, 0.028, 0.0, 0.088), n = 8)
        egg(1, c, 0.0, 0.30, 0.115, 0.075, 0.070, 0.095, 12)
        tube(1, 0x6E7280, Ring(0.18, 0.030, 0.026, 0.0, 0.295), Ring(0.32, 0.016, 0.014, 0.0, 0.285), Ring(0.38, 0.003, 0.003, 0.0, 0.262), n = 8, long = true)
        for (e in listOf(-1, 1)) { egg(1, 0xFF9A3C, e * 0.050, 0.315, 0.120, 0.028, 0.030, 0.042, 8); egg(1, 0xFFFFFF, e * 0.056, 0.325, 0.140, 0.026, 0.030, 0.026, 8); egg(1, 0x1D1714, e * 0.062, 0.325, 0.156, 0.016, 0.020, 0.014, 6) }
        for ((k, z) in listOf(0.10, 0.06, 0.02).withIndex()) tube(1, dark, Ring(0.35 - k * 0.01, 0.026, 0.030, 0.0, z), Ring(0.45 - k * 0.03, 0.002, 0.002, 0.0, z - 0.09), n = 6)
        for (x in listOf(-0.045, 0.0, 0.045)) tube(2, if (x == 0.0) dark else c, Ring(-0.46, 0.012, 0.006, x * 1.9, 0.0), Ring(-0.40, 0.030, 0.010, x * 1.8, 0.0), Ring(0.02, 0.026, 0.020, x * 0.6, 0.0), n = 6, long = true)
        for (i in listOf(3, 5)) { tube(i, c, Ring(-0.27, 0.017, 0.017), Ring(-0.10, 0.030, 0.034), Ring(0.03, 0.055, 0.062), n = 8); tube(i + 1, 0x7A8494, Ring(-0.26, 0.015, 0.015), Ring(0.01, 0.018, 0.018), n = 6)
            for (x in listOf(-0.03, 0.0, 0.03)) egg(i + 1, 0x7A8494, x, -0.262, 0.045, 0.012, 0.010, 0.050, 6) }
    } }.done()
}

/** A snake, winding along. */
internal class Snake(size: Double) : Rig(12, size) {
    var phase = 0.0
    fun pose(time: Double) {
        fun x(i: Double) = 0.15 * sin(phase - i * 0.75) * min(1.0, 0.35 + i * 0.12)
        for (i in 0 until 12) joint(i, -1, x(i.toDouble()), if (i == 0) 0.22 else if (i == 1) 0.12 else 0.055, 0.45 - i * LINK, if (i == 0) 0.05 + 0.06 * sin(time * 6) else if (i == 1) -0.75 else 0.0, kotlin.math.atan2(x(i - 0.5) - x(i + 0.5), LINK))
    }
    override fun shape(): ByteBuffer = object : Body() { init {
        val c = 0xC8453C; val band = 0xF6D27A
        for (i in 1 until 12) { val r = if (i < 8) 0.062 else 0.062 * (12.4 - i) / 4.4; val q = if (i == 11) 0.004 else if (i + 1 < 8) 0.062 else 0.062 * (11.4 - i) / 4.4
            tube(i, if (i % 2 == 0) band else c, Ring(-LINK * 0.72, q, q * 0.9), Ring(0.0, r, r * 0.9), Ring(LINK * 0.60, r, r * 0.9), n = 8, long = true) }
        egg(0, c, 0.0, 0.02, 0.05, 0.090, 0.062, 0.125, 12); egg(0, band, 0.0, 0.0, 0.07, 0.078, 0.045, 0.108, 10)
        for (e in listOf(-1, 1)) { egg(0, 0xFFFFFF, e * 0.050, 0.075, 0.075, 0.032, 0.036, 0.030, 8); egg(0, 0x201512, e * 0.050, 0.078, 0.097, 0.013, 0.026, 0.012, 6) }
        for (e in listOf(-1, 1)) tube(0, 0xE0506A, Ring(0.16, 0.007, 0.004, 0.0, 0.012), Ring(0.25, 0.006, 0.004, 0.0, 0.004), Ring(0.30, 0.002, 0.002, e * 0.025, 0.012), n = 5, long = true)
    } }.done()
    companion object { const val LINK = 0.135 }
}
