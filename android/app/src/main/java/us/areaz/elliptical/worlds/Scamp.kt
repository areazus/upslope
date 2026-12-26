package us.areaz.elliptical.worlds

import java.nio.ByteBuffer
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/** Those who go on two legs: how long the legs, body and arms are, how far apart, and how big the head is. */
internal enum class Who(val leg: Double, val tall: Double, val arm: Double, val hip: Double, val shoulder: Double, val limb: Double) {
    LIZARD(0.34, 0.36, 0.30, 0.075, 0.105, 0.034), MOUSE(0.24, 0.28, 0.24, 0.070, 0.095, 0.030), BEAR(0.42, 0.74, 0.56, 0.150, 0.290, 0.100), BOY(0.50, 0.42, 0.44, 0.070, 0.135, 0.040),
    REX(0.40, 0.42, 0.20, 0.105, 0.125, 0.046), CUB(0.17, 0.24, 0.15, 0.065, 0.085, 0.030)
}

internal class Scamp(val who: Who, size: Double) : Rig(12, size) {
    var phase = 0.0
    /** From standing to running flat out. */
    var go = 0.0
    var wave = 0.0; var dance = 0.0; var look = 0.0

    fun pose(time: Double) {
        val beat = time * 5.2; val lean = 0.42 * go; val sway = 0.13 * sin(beat) * dance
        joint(BODY, -1, 0.05 * sin(beat) * dance, who.leg, 0.0, lean, 0.18 * sin(beat) * dance + 0.10 * sin(phase) * go, sway)
        joint(HEAD, BODY, 0.0, who.tall, 0.0, -lean * 0.9 + 0.07 * sin(beat * 2) * dance, look, -sway * 1.6)
        joint(TAIL, BODY, 0.0, 0.03, -0.08, 0.10 + 0.25 * (1 - go), 0.35 * sin(phase * (if (go > 0.3) 1.0 else 0.0) + time * 2.2)); joint(TIP, TAIL, 0.0, 0.0, -0.30, 0.30 * (1 - go), 0.45 * sin(phase + time * 2.2 - 0.9))
        for (e in listOf(-1, 1)) {
            val p = phase + if (e > 0) 0.0 else PI; val i = if (e > 0) THIGH_L else THIGH_R; val a = if (e > 0) ARM_L else ARM_R
            val step = max(0.0, sin(beat) * e) * dance
            joint(i, BODY, who.hip * e, 0.0, 0.0, -lean - 1.05 * sin(p) * go - 0.75 * step, 0.0, -sway)
            joint(i + 1, i, 0.0, -who.leg * 0.5, 0.0, 0.08 + 1.35 * max(0.0, cos(p + 0.3)) * go + 0.95 * step)
            val w = if (e > 0) 0.0 else wave
            // Pumping as he runs, up and swaying in a dance, or one hand waving.
            val rx = mix(mix(0.05, 0.9 * sin(p), go), 0.0, max(dance, w)); val rz = e * mix(mix(0.16, 0.10, go), if (w > dance) 2.45 else 1.75 + 0.5 * sin(beat + e), max(dance, w))
            joint(a, BODY, who.shoulder * e, who.tall * 0.82, 0.0, rx, 0.0, rz)
            joint(a + 1, a, 0.0, -who.arm * 0.5, 0.0, mix(-0.2 - 1.3 * go, 0.0, max(dance, w)), 0.0, e * mix(0.0, if (w > dance) 0.45 * sin(time * 10) else 0.65, max(dance, w)))
        }
        lift(-min(sole(THIGH_L + 1), sole(THIGH_R + 1)) / size)
    }
    fun sole(shin: Int) = min(spot(shin, 0.0, -who.leg * 0.5 - 0.02, -0.03)[1], spot(shin, 0.0, -who.leg * 0.5 - 0.02, who.limb * 2.6)[1])

    override fun shape(): ByteBuffer = Skin(who).done()

    private class Skin(val who: Who) : Body() {
        val h = who.tall; val r = who.limb
        fun limbs(leg: Int, shin: Int, foot: Int, arm: Int, fore: Int, hand: Int) { for (i in listOf(THIGH_L, THIGH_R)) {
            tube(i, leg, Ring(-who.leg * 0.52, r * 1.0, r * 1.05), Ring(0.0, r * 1.45, r * 1.5), Ring(r * 1.2, r * 0.8, r * 0.8), n = 10); tube(i + 1, shin, Ring(-who.leg * 0.48, r * 0.82, r * 0.82), Ring(0.015, r * 1.02, r * 1.05), n = 10)
            egg(i + 1, foot, 0.0, -who.leg * 0.5, r * 1.1, r * 1.25, r * 0.72, r * 2.3, 10)
        }; for (i in listOf(ARM_L, ARM_R)) {
            egg(i, arm, 0.0, 0.0, 0.0, r * 1.15, r * 1.15, r * 1.15, 8); tube(i, arm, Ring(-who.arm * 0.52, r * 0.85, r * 0.85), Ring(0.0, r * 1.1, r * 1.1), n = 8)
            tube(i + 1, fore, Ring(-who.arm * 0.46, r * 0.75, r * 0.75), Ring(0.01, r * 0.9, r * 0.9), n = 8); egg(i + 1, hand, 0.0, -who.arm * 0.53, 0.0, r * 1.0, r * 1.45, r * 1.15, 8)
        } }
        fun eyes(y: Double, z: Double, apart: Double, r: Double, white: Int = 0xFFFFFF, pupil: Int = 0x241A18) { for (e in listOf(-1, 1)) { egg(HEAD, white, e * apart, y, z, r, r * 1.2, r * 0.7, 10); egg(HEAD, pupil, e * apart * 0.88, y, z + r * 0.48, r * 0.5, r * 0.7, r * 0.4, 8) } }
        /** A cloth round the neck. */
        fun scarf(c: Int, r: Double) { tube(BODY, c, Ring(h * 0.84, r * 1.25, r * 1.2, jag = 0.03), Ring(h * 0.95, r * 1.1, r * 1.05), Ring(h * 1.04, r * 0.8, r * 0.8), n = 12); tube(BODY, c, Ring(h * 0.60, 0.002, 0.002, 0.0, r * 1.45), Ring(h * 0.88, r * 0.9, r * 0.35, 0.0, r * 0.95), n = 8) }
        init { when (who) {
            Who.LIZARD -> { val c = 0x21A79A; val belly = 0xF8E6AE; val spot = 0xF58A3A
                limbs(c, c, spot, c, c, spot)
                tube(BODY, c, Ring(-0.08, 0.02, 0.02), Ring(-0.04, 0.085, 0.085), Ring(0.08, 0.115, 0.110), Ring(h * 0.75, 0.095, 0.085), Ring(h, 0.050, 0.055), n = 14); egg(BODY, belly, 0.0, 0.12, 0.045, 0.088, 0.175, 0.075, 12)
                // Tail as long as himself, banded.
                tube(TAIL, c, Ring(-0.31, 0.048, 0.048), Ring(-0.12, 0.066, 0.068), Ring(0.06, 0.085, 0.085), n = 10, long = true); tube(TIP, spot, Ring(-0.12, 0.034, 0.034), Ring(0.02, 0.049, 0.049), n = 10, long = true); tube(TIP, c, Ring(-0.42, 0.002, 0.002), Ring(-0.25, 0.020, 0.020), Ring(-0.12, 0.034, 0.034), n = 8, long = true)
                egg(HEAD, c, 0.0, 0.10, 0.02, 0.125, 0.115, 0.135, 14); tube(HEAD, c, Ring(0.02, 0.120, 0.080, 0.0, 0.090), Ring(0.16, 0.095, 0.055, 0.0, 0.075), Ring(0.26, 0.055, 0.034, 0.0, 0.070), Ring(0.285, 0.004, 0.004, 0.0, 0.070), n = 12, long = true)
                tube(HEAD, belly, Ring(0.02, 0.105, 0.045, 0.0, 0.030), Ring(0.16, 0.088, 0.034, 0.0, 0.034), Ring(0.25, 0.050, 0.022, 0.0, 0.045), Ring(0.275, 0.004, 0.004, 0.0, 0.050), n = 10, long = true)
                for (e in listOf(-1, 1)) egg(HEAD, 0x12665E, e * 0.022, 0.100, 0.262, 0.008, 0.006, 0.008, 6)
                // Tongue out to one side.
                egg(HEAD, 0xEE6C86, 0.045, 0.040, 0.245, 0.018, 0.009, 0.055, 8)
                for (e in listOf(-1, 1)) egg(HEAD, c, e * 0.070, 0.190, 0.055, 0.058, 0.058, 0.055, 10); eyes(0.200, 0.085, 0.070, 0.046)
                for (k in 0..3) tube(HEAD, spot, Ring(0.17 - k * 0.045, 0.013, 0.030, 0.0, -0.05 - k * 0.020), Ring(0.27 - k * 0.06, 0.002, 0.002, 0.0, -0.12 - k * 0.022), n = 6)
                for (k in 0..3) tube(BODY, spot, Ring(0.02 + k * 0.08, 0.012, 0.028, 0.0, -0.095 + k * 0.006), Ring(0.09 + k * 0.08, 0.002, 0.002, 0.0, -0.165 + k * 0.006), n = 6)
                scarf(0x7A3FD0, 0.070) }
            Who.MOUSE -> { val c = 0x8F96A8; val pale = 0xEDE6E2; val pink = 0xF2A7AE
                limbs(c, c, pink, c, c, pink)
                tube(BODY, c, Ring(-0.06, 0.02, 0.02), Ring(-0.02, 0.090, 0.090), Ring(0.08, 0.112, 0.108), Ring(h * 0.8, 0.080, 0.075), Ring(h, 0.050, 0.050), n = 14); egg(BODY, pale, 0.0, 0.09, 0.045, 0.082, 0.130, 0.072, 12)
                tube(TAIL, pink, Ring(-0.31, 0.013, 0.013), Ring(0.04, 0.020, 0.020), n = 6, long = true); tube(TIP, pink, Ring(-0.30, 0.003, 0.003), Ring(0.01, 0.013, 0.013), n = 6, long = true)
                egg(HEAD, c, 0.0, 0.12, 0.0, 0.140, 0.130, 0.130, 14); tube(HEAD, c, Ring(0.05, 0.110, 0.090, 0.0, 0.100), Ring(0.15, 0.052, 0.045, 0.0, 0.085), Ring(0.20, 0.004, 0.004, 0.0, 0.085), n = 12, long = true)
                egg(HEAD, pale, 0.0, 0.060, 0.090, 0.070, 0.042, 0.062, 10); egg(HEAD, 0x3A2E34, 0.0, 0.098, 0.195, 0.022, 0.018, 0.018, 8)
                for (e in listOf(-1, 1)) egg(HEAD, 0xFFFFFF, e * 0.010, 0.030, 0.142, 0.010, 0.016, 0.006, 6)
                for (e in listOf(-1, 1)) { egg(HEAD, c, e * 0.140, 0.265, -0.020, 0.105, 0.110, 0.022, 14); egg(HEAD, pink, e * 0.140, 0.262, 0.0, 0.078, 0.082, 0.014, 12) }
                eyes(0.160, 0.105, 0.052, 0.038); scarf(0xE23D3D, 0.066) }
            Who.BEAR -> { val c = 0x8C5A38; val dark = 0x74482B; val pale = 0xE9C48F
                limbs(c, c, dark, c, c, dark)
                tube(BODY, c, Ring(-0.14, 0.03, 0.03), Ring(-0.08, 0.235, 0.21), Ring(0.14, 0.335, 0.31), Ring(0.38, 0.315, 0.27), Ring(0.62, 0.250, 0.20), Ring(h + 0.03, 0.120, 0.12), n = 18); egg(BODY, pale, 0.0, 0.20, 0.115, 0.245, 0.270, 0.215, 16)
                egg(TAIL, dark, 0.0, 0.0, -0.20, 0.07, 0.07, 0.07, 8)
                egg(HEAD, c, 0.0, 0.17, 0.02, 0.205, 0.190, 0.185, 16); egg(HEAD, pale, 0.0, 0.115, 0.180, 0.115, 0.085, 0.105, 12); egg(HEAD, 0x2E201A, 0.0, 0.160, 0.275, 0.042, 0.030, 0.025, 10)
                tube(HEAD, 0x5A2B24, Ring(0.050, 0.012, 0.010, 0.0, 0.262), Ring(0.060, 0.050, 0.014, 0.0, 0.258), Ring(0.080, 0.066, 0.012, 0.0, 0.250), n = 10)
                for (e in listOf(-1, 1)) { egg(HEAD, c, e * 0.160, 0.330, 0.0, 0.065, 0.065, 0.035, 10); egg(HEAD, pale, e * 0.160, 0.328, 0.022, 0.040, 0.042, 0.020, 8); egg(HEAD, dark, e * 0.072, 0.292, 0.150, 0.040, 0.012, 0.022, 8) }
                eyes(0.230, 0.160, 0.068, 0.036)
                // A big leaf for a hat.
                egg(HEAD, 0x4FA23C, 0.03, 0.365, 0.02, 0.170, 0.022, 0.120, 10); tube(HEAD, 0x3B7F2E, Ring(0.37, 0.012, 0.012, 0.06, 0.0), Ring(0.45, 0.006, 0.006, 0.10, -0.02), n = 6) }
            Who.REX -> { val c = 0xF07A3E; val belly = 0xFFE9BF; val band = 0xB94E22; val gear = 0x2F9E57
                limbs(c, c, c, c, c, c)
                tube(BODY, c, Ring(-0.10, 0.02, 0.02), Ring(-0.05, 0.130, 0.130), Ring(0.10, 0.165, 0.160), Ring(h * 0.8, 0.125, 0.120), Ring(h + 0.03, 0.085, 0.090), n = 14); egg(BODY, belly, 0.0, 0.12, 0.070, 0.120, 0.190, 0.100, 12)
                tube(TAIL, c, Ring(-0.31, 0.075, 0.075), Ring(-0.10, 0.105, 0.105), Ring(0.08, 0.130, 0.130), n = 12, long = true); tube(TIP, c, Ring(-0.34, 0.002, 0.002), Ring(-0.15, 0.040, 0.040), Ring(0.02, 0.076, 0.076), n = 10, long = true)
                for (z in listOf(-0.10, -0.22)) egg(TAIL, band, 0.0, 0.075, z, 0.075, 0.026, 0.026, 8)
                // A big square jaw with small teeth, and a ranger's hat and pack.
                egg(HEAD, c, 0.0, 0.145, 0.0, 0.150, 0.140, 0.150, 14); tube(HEAD, c, Ring(0.02, 0.140, 0.085, 0.0, 0.130), Ring(0.18, 0.125, 0.070, 0.0, 0.120), Ring(0.27, 0.095, 0.052, 0.0, 0.112), Ring(0.30, 0.004, 0.004, 0.0, 0.110), n = 12, long = true)
                tube(HEAD, belly, Ring(0.0, 0.115, 0.045, 0.0, 0.040), Ring(0.17, 0.108, 0.038, 0.0, 0.042), Ring(0.25, 0.080, 0.028, 0.0, 0.050), Ring(0.275, 0.004, 0.004, 0.0, 0.052), n = 10, long = true)
                for (x in listOf(-0.066, -0.022, 0.022, 0.066)) egg(HEAD, 0xFFFFFF, x, 0.066, 0.262 - x * x * 5, 0.013, 0.018, 0.010, 6)
                for (e in listOf(-1, 1)) egg(HEAD, band, e * 0.036, 0.158, 0.272, 0.012, 0.009, 0.010, 6); eyes(0.220, 0.120, 0.074, 0.042)
                egg(HEAD, gear, 0.0, 0.275, -0.015, 0.110, 0.080, 0.110, 12); egg(HEAD, 0x267F46, 0.0, 0.268, -0.005, 0.195, 0.014, 0.195, 14)
                tube(BODY, gear, Ring(0.06, 0.110, 0.060, 0.0, -0.170), Ring(0.32, 0.105, 0.060, 0.0, -0.150), Ring(0.36, 0.060, 0.030, 0.0, -0.140), n = 10)
                for (e in listOf(-1, 1)) tube(BODY, 0x267F46, Ring(0.10, 0.018, 0.150, e * 0.095, 0.0), Ring(0.36, 0.018, 0.115, e * 0.085, 0.0), n = 8) }
            Who.CUB -> { val c = 0xF7D84A; val belly = 0xFFF7D6; val spot = 0xF09A2E; val shell = 0xF6F1E6
                limbs(c, c, spot, c, c, c)
                tube(BODY, c, Ring(-0.06, 0.02, 0.02), Ring(-0.02, 0.100, 0.100), Ring(0.08, 0.120, 0.115), Ring(h, 0.070, 0.070), n = 12); egg(BODY, belly, 0.0, 0.08, 0.050, 0.085, 0.110, 0.075, 10)
                tube(TAIL, c, Ring(-0.24, 0.003, 0.003), Ring(-0.08, 0.045, 0.045), Ring(0.06, 0.075, 0.075), n = 8, long = true)
                egg(HEAD, c, 0.0, 0.135, 0.0, 0.165, 0.155, 0.150, 14); egg(HEAD, c, 0.0, 0.090, 0.120, 0.090, 0.065, 0.070, 10); for (e in listOf(-1, 1)) egg(HEAD, 0xB87422, e * 0.022, 0.110, 0.185, 0.008, 0.007, 0.006, 6)
                egg(HEAD, 0x8A3B2C, 0.0, 0.062, 0.168, 0.034, 0.014, 0.014, 8); eyes(0.165, 0.118, 0.070, 0.048)
                // Still wears a bit of the egg.
                tube(HEAD, shell, Ring(0.215, 0.152, 0.140, 0.0, -0.01, jag = 0.05), Ring(0.27, 0.120, 0.112, 0.0, -0.01), Ring(0.315, 0.065, 0.060, 0.0, -0.01), Ring(0.330, 0.002, 0.002, 0.0, -0.01), n = 14) }
            Who.BOY -> { val c = 0xA9714A; val cloth = 0xF2A81D; val hair = 0x2A1B18; val shorts = 0x2F8F6B
                limbs(shorts, c, c, cloth, c, c)
                tube(BODY, shorts, Ring(-0.07, 0.03, 0.03), Ring(-0.03, 0.100, 0.085), Ring(0.08, 0.105, 0.085), n = 12); tube(BODY, cloth, Ring(-0.04, 0.145, 0.120, jag = 0.02), Ring(0.12, 0.112, 0.088), Ring(h * 0.75, 0.128, 0.090), Ring(h * 0.93, 0.105, 0.080), Ring(h + 0.01, 0.045, 0.045), n = 14)
                tube(BODY, 0xC4312F, Ring(0.095, 0.120, 0.096), Ring(0.135, 0.120, 0.096), n = 14); tube(HEAD, c, Ring(-0.02, 0.042, 0.042), Ring(0.07, 0.040, 0.040), n = 10)
                egg(HEAD, c, 0.0, 0.160, 0.010, 0.112, 0.128, 0.115, 14); for (e in listOf(-1, 1)) egg(HEAD, c, e * 0.112, 0.150, 0.0, 0.016, 0.028, 0.020, 8)
                egg(HEAD, 0x99633F, 0.0, 0.138, 0.126, 0.015, 0.014, 0.014, 6); tube(HEAD, 0x7A2F2C, Ring(0.080, 0.010, 0.008, 0.0, 0.104), Ring(0.088, 0.034, 0.010, 0.0, 0.106), Ring(0.100, 0.044, 0.008, 0.0, 0.102), n = 8); egg(HEAD, 0xFFFFFF, 0.0, 0.099, 0.110, 0.034, 0.006, 0.006, 8)
                eyes(0.178, 0.104, 0.042, 0.025)
                for (e in listOf(-1, 1)) egg(HEAD, hair, e * 0.044, 0.222, 0.112, 0.026, 0.007, 0.010, 6)
                // Wild curls down to the collar.
                egg(HEAD, hair, 0.0, 0.200, -0.030, 0.128, 0.120, 0.120, 14)
                for (k in 0 until 9) { val a = k * PI * 2 / 9; egg(HEAD, hair, 0.088 * sin(a), 0.262 + 0.012 * cos(k * 2.0), -0.020 + 0.090 * cos(a), 0.040, 0.034, 0.040, 8) }
                for (x in listOf(-0.075, 0.0, 0.075)) egg(HEAD, hair, x, 0.125, -0.080, 0.046, 0.066, 0.042, 8) }
        } }
    }
    companion object { const val BODY = 0; const val HEAD = 1; const val TAIL = 2; const val TIP = 3; const val THIGH_L = 4; const val THIGH_R = 6; const val ARM_L = 8; const val ARM_R = 10 }
}
