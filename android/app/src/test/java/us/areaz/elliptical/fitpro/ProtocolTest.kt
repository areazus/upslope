package us.areaz.elliptical.fitpro

import org.junit.Assert.*
import org.junit.Test
import us.areaz.elliptical.fitpro.Protocol.Field
import us.areaz.elliptical.ride.Ride

class ProtocolTest {
    private fun hex(s: String) = s.split(" ").map { it.toInt(16).toByte() }.toByteArray()
    private fun ByteArray.text() = joinToString(" ") { "%02x".format(it) }

    @Test fun matchesKnownFrames() {
        assertEquals("04 09 02 00 03 00 00 03 15", Protocol.readFrame(4, listOf(Field.SPEED, Field.INCLINE)).text())
        // The identity frame the elliptical itself answered on 2026-12-24.
        assertEquals("02 04 81 87", Protocol.frame(2, 129).text())
    }

    @Test fun onlyReadsCanBeSent() {
        assertTrue(Protocol.isSafeToSend(Protocol.readFrame(6, Field.values().toList())))
        // Every command number, including 9 and 56 (firmware), with an empty body.
        for (c in 0..255) assertEquals("command $c", c == 129, Protocol.isSafeToSend(Protocol.frame(2, c)))
        // Nor with a body, whatever its length, unless it is a read or on the list of writes.
        for (c in 0..255) if (c != 2) for (n in 1..59) assertFalse("command $c, $n bytes", Protocol.isSafeToSend(Protocol.frame(2, c, ByteArray(n))))
        assertFalse(Protocol.isSafeToSend(Protocol.readFrame(6, listOf(Field.RPM)).also { it[5] = 1 }))
    }

    @Test fun readsValues() {
        val fields = listOf(Field.TARGET_RESISTANCE, Field.RPM, Field.INCLINE)
        // rpm 40, incline -5.00, resistance raw 2653 (level 7 of 26), padded like a USB report.
        val body = byteArrayOf(2, 0x5d, 0x0a, 40, 0, 0x0c, 0xfe.toByte())
        val reply = Protocol.trim(Protocol.frame(6, 2, body).copyOf(64))!!
        val v = Protocol.values(reply, fields)!!
        assertEquals(40.0, v[Field.RPM]!!, 0.0)
        assertEquals(-5.0, v[Field.INCLINE]!!, 0.0)
        assertEquals(7, Protocol.level(v[Field.TARGET_RESISTANCE]!!.toInt(), 26))
        assertNull("wrong field count", Protocol.values(reply, listOf(Field.RPM)))
    }

    @Test fun rejectsBadReplies() {
        val good = Protocol.frame(6, 2, byteArrayOf(2, 40, 0))
        assertNotNull(Protocol.trim(good))
        assertNull(Protocol.trim(good.copyOf().also { it[4] = 41 }))
        assertNull(Protocol.values(Protocol.frame(6, 2, byteArrayOf(8)), listOf(Field.RPM)))
        assertTrue(Protocol.values(Protocol.frame(6, 2, byteArrayOf(2, -1, -1)), listOf(Field.RPM))!!.isEmpty())
    }

    @Test fun readsDeviceInfo() {
        val f = Protocol.frame(6, 129, byteArrayOf(2, 84, 1, 0x78, 0x56, 0x34, 0x12, 0, 0, 1, 0x28))
        val d = Protocol.deviceInfo(f)!!
        assertEquals(6, d.device); assertEquals(84, d.software)
        assertEquals(setOf(3, 5), d.supported)
    }

    /** Runs only where the private probe log exists. Failure messages never include identity numbers. */
    @Test fun readsThisMachinesRealAnswers() {
        val log = java.io.File("../../private/probe-2026-12-24.txt")
        org.junit.Assume.assumeTrue(log.exists())
        val got = Regex("(\\w+) sent [0-9A-F ]+ got ([0-9A-F ]+)").findAll(log.readText())
            .associate { it.groupValues[1] to Protocol.trim(hex(it.groupValues[2].trim()))!! }
        val d = Protocol.deviceInfo(got.getValue("DeviceInfo"))!!
        assertEquals(6, d.device); assertEquals(84, d.software)
        assertTrue(d.supported.containsAll(Field.values().map { it.id }))
        assertNull("iFIT's reply is not mistaken for ours", Protocol.deviceInfo(got.getValue("SupportedDevices")))
    }

    @Test fun matchesIfitsOwnPoll() {
        // Logged by iFIT on this machine when our app held the controller.
        val ids = listOf(1, 2, 3, 4, 5, 9, 10, 12, 15, 16, 20, 21, 46, 52, 54, 71, 96, 98)
        assertEquals("06 13 02 00 0d 3e 96 31 00 00 40 50 00 80 00 00 00 05 42", Protocol.readIds(6, ids).text())
    }

    @Test fun resistanceMatchesIndependentTable() {
        assertEquals(26, RAW_LEVELS.size)
        for (l in 1..26) {
            assertEquals(RAW_LEVELS[l - 1], Protocol.rawLevel(l))
            assertEquals(l, Protocol.level(Protocol.rawLevel(l), 26))
        }
        // Level 7 = 2653 = 0x0a5d.
        assertEquals("06 09 02 01 04 5d 0a 00 7d", Protocol.resistanceFrame(7).text())
        for (bad in listOf(-1, 0, 27)) assertThrows(IllegalArgumentException::class.java) { Protocol.resistanceFrame(bad) }
    }

    @Test fun onlyTheTwentySixLevelsCanBeWritten() {
        val allowed = (1..26).map { Protocol.rawLevel(it) }.toSet()
        for (raw in 0..65535) {
            val f = Protocol.frame(6, 2, byteArrayOf(1, 4, raw.toByte(), (raw shr 8).toByte(), 0))
            assertEquals("raw $raw", raw in allowed, Protocol.isSafeToSend(f))
        }
        val lo = 0x5d.toByte(); val hi = 0x0a.toByte()
        fun ok(device: Int, vararg b: Byte) = Protocol.isSafeToSend(Protocol.frame(device, 2, b))
        assertTrue(ok(6, 1, 4, lo, hi, 0))
        assertFalse("another device", ok(4, 1, 4, lo, hi, 0))
        for (bit in 0..7) if (bit !in 1..2) assertFalse("field $bit", ok(6, 1, (1 shl bit).toByte(), lo, hi, 0))
        assertFalse("maintenance mode", ok(6, 2, 0, 0x10, 7, 0))
        assertFalse("incline and resistance", ok(6, 1, 6, 100, 0, lo, hi, 0))
        assertFalse("resistance with a read attached", ok(6, 1, 4, lo, hi, 1, 0x20))
    }

    private fun resistance(max: Double? = 26.0) = StepControl("Resistance", 1..26, 1.0, max)
    private fun incline(min: Double? = -5.0, max: Double? = 15.0) = StepControl("Incline", -5..15, min, max)

    @Test fun inclineFrames() {
        // 0x6 = 4 bytes of payload after the count; -5.00 is fe0c and 15.00 is 05dc.
        assertEquals("06 09 02 01 02 0c fe 00 1e", Protocol.inclineFrame(-5).text())
        assertEquals("06 09 02 01 02 00 00 00 14", Protocol.inclineFrame(0).text())
        assertEquals("06 09 02 01 02 dc 05 00 f5", Protocol.inclineFrame(15).text())
        for (bad in listOf(-6, 16)) assertThrows(IllegalArgumentException::class.java) { Protocol.inclineFrame(bad) }
    }

    @Test fun onlyWholeInclinesInRangeCanBeWritten() {
        for (raw in -32768..32767) {
            val f = Protocol.frame(6, 2, byteArrayOf(1, 2, raw.toByte(), (raw shr 8).toByte(), 0))
            assertEquals("raw $raw", raw % 100 == 0 && raw / 100 in -5..15, Protocol.isSafeToSend(f))
        }
        assertFalse(Protocol.isSafeToSend(Protocol.frame(4, 2, byteArrayOf(1, 2, 100, 0, 0))))
    }

    @Test fun stepsAreSingleAndClamped() {
        val c = resistance()
        assertEquals(6, c.step(1, 5.0)); assertEquals(4, c.step(-1, 5.0)); assertEquals(6, c.step(9, 5.0))
        assertNull(c.step(0, 5.0)); assertNull(c.step(1, 26.0)); assertNull(c.step(-1, 1.0)); assertNull(c.step(-1, 0.0))
        assertEquals(1, c.step(1, 0.0))
        assertNull(c.step(1, null)); assertNull(c.step(1, 200.0))
        for (max in listOf(null, 0.0, 24.0, 100.0)) assertNull(resistance(max).step(1, 5.0))

        val i = incline()
        assertEquals(1, i.step(1, 0.0)); assertEquals(-1, i.step(-1, 0.0))
        assertEquals(3, i.step(1, 2.5)); assertEquals(2, i.step(-1, 2.5))
        assertEquals(-2, i.step(1, -2.5)); assertEquals(-3, i.step(-1, -2.5))
        assertNull(i.step(1, 15.0)); assertNull(i.step(-1, -5.0))
        assertNull(incline(min = -3.0).step(1, 0.0)); assertNull(incline(max = null).step(1, 0.0))
    }

    @Test fun waitsForTheMachineToConfirm() {
        val c = resistance()
        c.sent(6, 1000)
        assertNull("one at a time", c.step(1, 5.0))
        c.observe(5.0, 2000); assertEquals(6, c.waitingFor)
        c.observe(null, 3000); assertEquals(6, c.waitingFor)
        c.observe(6.0, 4000); assertTrue(c.ready)
        c.sent(7, 5000)
        c.observe(6.0, 5000 + StepControl.SETTLE_MS)
        assertNotNull(c.fault); assertNull(c.step(1, 6.0))
    }

    /** Seen on the machine: set 6 settles at an actual of 3900, which is not level 10. "Down" from there must be 5. */
    @Test fun levelComesFromTheSetValue() {
        val fields = listOf(Field.TARGET_RESISTANCE, Field.RESISTANCE)
        val v = Protocol.values(Protocol.frame(6, 2, byteArrayOf(2, 0xdc.toByte(), 0x08, 0x3c, 0x0f)), fields)!!
        assertEquals(3900.0, v[Field.RESISTANCE]!!, 0.0)
        val current = Protocol.level(v[Field.TARGET_RESISTANCE]!!.toInt(), 26)
        assertEquals(6, current)
        assertEquals(5, resistance().step(-1, current.toDouble()))
    }

    @Test fun aFinishedRideWalksBackOneStepAtATime() {
        fun walk(range: IntRange, goal: Int, from: Double): List<Int> {
            val c = StepControl("Test", range, range.first.toDouble(), range.last.toDouble())
            val sent = ArrayList<Int>()
            var at = from
            while (towards(goal, at) != 0) { val n = c.step(towards(goal, at), at)!!; c.sent(n, 0); c.observe(n.toDouble(), 1); sent.add(n); at = n.toDouble() }
            return sent
        }
        assertEquals(listOf(-4, -3, -2, -1, 0), walk(-5..15, 0, -5.0))
        assertEquals((14 downTo 0).toList(), walk(-5..15, 0, 15.0))
        assertEquals(listOf(2, 1, 0), walk(-5..15, 0, 2.5))
        assertEquals((25 downTo 1).toList(), walk(1..26, 1, 26.0))
        assertEquals(emptyList<Int>(), walk(1..26, 1, 1.0))
    }

    @Test fun onlyTheFiveWorkoutStepsCanBeSent() {
        assertEquals("06 09 02 02 00 10 02 00 25", Protocol.Step.RUN.frame.text())
        val expected = mapOf(12 to setOf(1, 2, 4), 95 to setOf(0, 1))
        for (size in listOf(2, 12, 14)) for (at in 0 until size) for (bits in 0..255) for (value in 0..255) {
            val f = Protocol.frame(6, 2, ByteArray(size + 3).also { it[0] = size.toByte(); it[1 + at] = bits.toByte(); it[1 + size] = value.toByte() })
            val id = if (Integer.bitCount(bits) == 1) at * 8 + Integer.numberOfTrailingZeros(bits) else -1
            val ok = value in (expected[id] ?: emptySet<Int>()) && size == id / 8 + 1
            // An empty write section is a different shape, never sent with a value.
            assertEquals("$size $at $bits $value", ok, Protocol.isSafeToSend(f))
        }
    }

    @Test fun theControllerFollowsTheRide() {
        fun path(p: Ride.Phase, mode: Int, locked: Boolean, resume: Boolean): String {
            var m = mode; var l = locked
            val out = ArrayList<String>()
            while (out.size < 9) {
                val s = nextStep(p, m, l, resume) ?: break
                out.add(s.name)
                if (s.target == Protocol.Field.MODE) m = s.value else l = s.value == 1
            }
            return out.joinToString(" ")
        }
        val riding = Ride.Phase.RIDING; val done = Ride.Phase.DONE
        assertEquals("LOCKOUT_OFF RUN", path(riding, 1, true, true))
        assertEquals("RUN", path(riding, 3, false, true))
        assertEquals("the machine's own Stop is left alone", "", path(riding, 3, false, false))
        assertEquals("", path(riding, 2, false, true))
        assertEquals("", path(Ride.Phase.PAUSED, 3, false, false))
        for (p in listOf(done, Ride.Phase.READY)) {
            assertEquals("RESULTS IDLE LOCKOUT_ON", path(p, 2, false, false))
            assertEquals("RESULTS IDLE", path(p, 3, true, false))
            assertEquals("", path(p, 1, true, false))
        }
        for (odd in listOf(5, 7, 14)) assertEquals("", path(riding, odd, true, true) + path(done, odd, false, false))
    }

    @Test fun aLevelTheControllerDropsIsPutBack() {
        val g = ResetGuard()
        assertEquals(5, g.restore(5.0, 0.0, null, 0, 0))
        assertEquals(26, g.restore(26.0, 0.0, null, 1, 30_000))
        assertEquals("a tap still on its way counts", 6, g.restore(5.0, 0.0, 6, 0, 60_000))
        assertEquals("ordinary changes are left alone", null, g.restore(5.0, 4.0, null, 0, 90_000))
        assertEquals("already 0", null, g.restore(0.0, 0.0, null, 0, 90_000))
        assertEquals("1 is as light as 0", null, g.restore(1.0, 0.0, null, 0, 90_000))
        assertEquals("nothing read", null, g.restore(5.0, null, null, 0, 90_000))
        for (t in 0..2) assertEquals(5, g.restore(5.0, 0.0, null, 0, 120_000L + t * 1000))
        assertEquals("gives up when it won't stay", null, g.restore(5.0, 0.0, null, 0, 124_000))
        assertEquals("and works again later", 5, g.restore(5.0, 0.0, null, 0, 150_000))
    }

    @Test fun onlyTheFiveFanSettingsCanBeWritten() {
        assertEquals("06 14 02 0d 00 00 00 00 00 00 00 00 00 00 00 00 04 02 00 2f", Protocol.fanFrame(2).text())
        for (bad in listOf(-1, 5)) assertThrows(IllegalArgumentException::class.java) { Protocol.fanFrame(bad) }
        for (at in 0..12) for (bits in 0..255) for (setting in 0..255) {
            val body = ByteArray(16).also { it[0] = 13; it[1 + at] = bits.toByte(); it[14] = setting.toByte() }
            val expected = at == 12 && bits == 4 && setting < 5
            assertEquals("$at $bits $setting", expected, Protocol.isSafeToSend(Protocol.frame(6, 2, body)))
        }
    }
}
