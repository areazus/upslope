package us.areaz.elliptical.fitpro

import kotlin.math.roundToInt

/** FitPro 1 framing. Pure functions with no I/O, so all of it can be tested off the machine. */
object Protocol {
    const val MAIN = 2
    const val ELLIPTICAL = 6
    const val READ_WRITE = 2
    const val DEVICE_INFO = 129
    const val DONE = 2
    const val SECURITY_BLOCK = 8

    /** Resistance levels on this machine. Control is refused if the controller reports anything else. */
    const val LEVELS = 26

    /** Incline range on this machine. Same rule. */
    val INCLINES = -5..15

    /** Fan settings, in the order the controller numbers them. */
    val FANS = listOf("Off", "Low", "Medium", "High", "Auto")

    enum class Kind { INT, HUNDREDTHS, SIGNED_HUNDREDTHS }

    /** Fields the app reads. Resistance values are raw; see [level]. */
    enum class Field(val id: Int, val size: Int, val kind: Kind) {
        TARGET_INCLINE(1, 2, Kind.SIGNED_HUNDREDTHS),
        TARGET_RESISTANCE(2, 2, Kind.INT),
        WATTS(3, 2, Kind.INT),
        RPM(5, 2, Kind.INT),
        MODE(12, 1, Kind.INT),
        FAN_SPEED(8, 1, Kind.INT),
        SPEED(16, 2, Kind.HUNDREDTHS),
        INCLINE(17, 2, Kind.SIGNED_HUNDREDTHS),
        RESISTANCE(18, 2, Kind.INT),
        TIME(20, 4, Kind.INT),
        MAX_INCLINE(27, 2, Kind.SIGNED_HUNDREDTHS),
        MIN_INCLINE(28, 2, Kind.SIGNED_HUNDREDTHS),
        MAX_RESISTANCE(42, 1, Kind.INT),
        IDLE_TIMEOUT(34, 2, Kind.INT),
        PAUSE_TIMEOUT(35, 2, Kind.INT),
        IDLE_LOCKOUT(95, 1, Kind.INT),
        START_REQUESTED(96, 1, Kind.INT),
        FAN(98, 1, Kind.INT),
        REQUIRE_START(108, 1, Kind.INT),
    }

    private fun u8(b: ByteArray, i: Int) = b[i].toInt() and 0xFF
    private fun le(b: ByteArray, at: Int, size: Int): Long {
        var v = 0L
        for (i in 0 until size) v = v or (u8(b, at + i).toLong() shl (8 * i))
        return v
    }

    fun frame(device: Int, command: Int, content: ByteArray = ByteArray(0)): ByteArray {
        val length = content.size + 4
        require(length <= 64) { "frame too long" }
        val f = ByteArray(length)
        f[0] = device.toByte(); f[1] = length.toByte(); f[2] = command.toByte()
        content.copyInto(f, 3)
        f[length - 1] = f.sum().toByte()
        return f
    }

    fun readFrame(device: Int, fields: List<Field>) = readIds(device, fields.map { it.id })

    /** Always starts with an empty write section: a zero byte. */
    fun readIds(device: Int, ids: List<Int>): ByteArray {
        require(ids.isNotEmpty())
        val mask = ByteArray(ids.max() / 8 + 1)
        for (i in ids) mask[i / 8] = (mask[i / 8].toInt() or (1 shl (i % 8))).toByte()
        return frame(device, READ_WRITE, byteArrayOf(0, mask.size.toByte()) + mask)
    }

    /** The raw value iFIT would send for a level. */
    fun rawLevel(level: Int): Int {
        require(level in 1..LEVELS) { "level outside 1..$LEVELS" }
        val step = 10000.0 / LEVELS
        return maxOf(0.0, (level * step).toInt() - step * 0.1).toInt()
    }

    fun level(raw: Int, max: Int): Int = (raw * max / 10000.0).roundToInt()

    /** Sets resistance to one level. Writes field 2, reads nothing. */
    fun resistanceFrame(level: Int): ByteArray {
        val raw = rawLevel(level)
        return frame(ELLIPTICAL, READ_WRITE, byteArrayOf(1, 1 shl 2, raw.toByte(), (raw shr 8).toByte(), 0))
    }

    /** Moves the ramp to a whole-number incline. Writes field 1, reads nothing. */
    fun inclineFrame(incline: Int): ByteArray {
        require(incline in INCLINES) { "incline outside $INCLINES" }
        val raw = incline * 100
        return frame(ELLIPTICAL, READ_WRITE, byteArrayOf(1, 1 shl 1, raw.toByte(), (raw shr 8).toByte(), 0))
    }

    /** Sets the fan. Writes field 98, reads nothing. The mask needs 13 bytes to reach that field. */
    fun fanFrame(setting: Int): ByteArray {
        require(setting in FANS.indices) { "no such fan setting" }
        val mask = ByteArray(13).also { it[12] = (1 shl 2).toByte() }
        return frame(ELLIPTICAL, READ_WRITE, byteArrayOf(13) + mask + byteArrayOf(setting.toByte(), 0))
    }

    const val IDLE = 1
    const val RUNNING = 2
    const val PAUSED = 3
    const val RESULTS = 4

    /** The steps into and out of a workout. In idle the controller clears itself 30 seconds after a press on its own buttons,
     * and the lockout keeps it in idle. Each writes one single-byte field and reads nothing. */
    enum class Step(val target: Field, val value: Int) {
        LOCKOUT_OFF(Field.IDLE_LOCKOUT, 0), LOCKOUT_ON(Field.IDLE_LOCKOUT, 1),
        RUN(Field.MODE, RUNNING), RESULTS(Field.MODE, Protocol.RESULTS), IDLE(Field.MODE, Protocol.IDLE);

        val frame: ByteArray get() {
            val mask = ByteArray(target.id / 8 + 1).also { it[target.id / 8] = (1 shl target.id % 8).toByte() }
            return frame(ELLIPTICAL, READ_WRITE, byteArrayOf(mask.size.toByte()) + mask + byteArrayOf(value.toByte(), 0))
        }
    }


    /** Every change this app can make: 26 resistance levels, 21 inclines, 5 fan settings and 5 workout steps, one at a time. */
    private val allowedWrites = (1..LEVELS).map(::resistanceFrame) + INCLINES.map(::inclineFrame) + FANS.indices.map(::fanFrame) +
        Step.values().map { it.frame }

    /** The last gate before USB. Passes the identity question, pure reads and [allowedWrites]; nothing else. */
    fun isSafeToSend(f: ByteArray): Boolean = trim(f)?.size == f.size && when (u8(f, 2)) {
        DEVICE_INFO -> f.size == 4
        READ_WRITE -> (f.size >= 7 && u8(f, 3) == 0 && f.size == 6 + u8(f, 4)) || allowedWrites.any { it.contentEquals(f) }
        else -> false
    }

    /** Cuts a padded USB report to its frame, or null when the length or checksum is wrong. */
    fun trim(report: ByteArray): ByteArray? {
        if (report.size < 4) return null
        val n = u8(report, 1)
        if (n < 4 || n > report.size) return null
        val f = report.copyOf(n)
        return if (f.copyOf(n - 1).sum().toByte() == f[n - 1]) f else null
    }

    fun status(f: ByteArray) = if (f.size >= 5) u8(f, 3) else -1
    fun command(f: ByteArray) = u8(f, 2)
    fun device(f: ByteArray) = u8(f, 0)

    class DeviceInfo(val device: Int, val software: Int, val supported: Set<Int>)

    fun deviceInfo(f: ByteArray): DeviceInfo? {
        if (command(f) != DEVICE_INFO || status(f) != DONE || f.size < 14) return null
        val n = u8(f, 12)
        if (f.size != 14 + n) return null
        val ids = (0 until n * 8).filter { u8(f, 13 + it / 8) shr (it % 8) and 1 == 1 }.toSet()
        return DeviceInfo(device(f), u8(f, 4), ids)
    }

    /** Null unless the reply is exactly what was asked for. 0xFF fill means "no value" and is left out. */
    fun values(f: ByteArray, fields: List<Field>): Map<Field, Double>? {
        if (command(f) != READ_WRITE || status(f) != DONE) return null
        if (f.size != 5 + fields.sumOf { it.size }) return null
        val out = LinkedHashMap<Field, Double>()
        var at = 4
        for (x in fields.sortedBy { it.id }) {
            val start = at
            at += x.size
            if ((start until at).all { u8(f, it) == 0xFF }) continue
            val raw = le(f, start, x.size)
            when (x.kind) {
                Kind.INT -> out[x] = raw.toDouble()
                Kind.HUNDREDTHS -> out[x] = raw / 100.0
                Kind.SIGNED_HUNDREDTHS -> out[x] = raw.toShort() / 100.0
            }
        }
        return out
    }
}
