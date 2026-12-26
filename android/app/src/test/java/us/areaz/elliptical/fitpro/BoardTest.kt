package us.areaz.elliptical.fitpro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import us.areaz.elliptical.fitpro.Protocol.Field
import us.areaz.elliptical.transport.Transport

class BoardTest {
    /** Gives the answers it was handed, in order, and keeps what it was sent. */
    private class Pretend(vararg answers: ByteArray?) : Transport {
        val answers = ArrayDeque(answers.toList()); val sent = ArrayList<ByteArray>()
        var works = true; var closed = false
        override fun send(frame: ByteArray) = works.also { sent.add(frame) }
        override fun receive() = answers.removeFirstOrNull()
        override fun close() { closed = true }
    }

    /** An identity reply, padded like a USB report. The fields are 1, 2, 5 and 98. */
    private fun identity(type: Int = 6) = Protocol.frame(type, 129, byteArrayOf(2, 84, 1, 1, 0, 0, 0, 0, 0, 13, 0x26) + ByteArray(11) + byteArrayOf(4)).copyOf(64)
    private fun reply(vararg body: Byte) = Protocol.frame(6, 2, body)
    private val done = reply(2)

    @Test fun onlyWhatTheGatePassesIsSent() {
        val t = Pretend(identity(), done, done, done, done); val b = Board(t)
        assertNull(b.identify())
        assertTrue(b.setResistance(7)); assertTrue(b.setIncline(-5)); assertTrue(b.setFan(2))
        assertFalse("not in this machine's list", b.take(Protocol.Step.RUN))
        assertEquals(4, t.sent.size); assertTrue(t.sent.all(Protocol::isSafeToSend))
        for (bad in listOf({ b.setResistance(27) }, { b.setIncline(16) }, { b.setFan(5) })) assertTrue(runCatching(bad).isFailure)
        assertEquals("nothing more", 4, t.sent.size)
    }

    @Test fun nothingIsWrittenToAnotherKindOfMachine() {
        val t = Pretend(identity(type = 4)); val b = Board(t)
        assertEquals("This is machine type 4, not an elliptical", b.identify())
        assertFalse(b.setIncline(1)); assertNull(b.read(listOf(Field.RPM))); assertEquals(1, t.sent.size)
    }

    @Test fun skipsAnswersToOtherQuestions() {
        val b = Board(Pretend(done, identity(), identity(), reply(2, 40, 0).copyOf(64)))
        assertNull(b.identify())
        assertEquals(mapOf(Field.RPM to 40.0), b.read(listOf(Field.RPM, Field.WATTS)))
    }

    @Test fun silenceAndRefusalsAreNotRetried() {
        val t = Pretend(identity(), null, reply(4)); val b = Board(t); b.identify()
        assertFalse(b.setIncline(1)); assertEquals("no answer to command 2", b.problem)
        assertFalse(b.setIncline(1)); assertEquals("the controller refused it, status 4", b.problem)
        t.works = false
        assertFalse(b.setIncline(1)); assertEquals("could not send command 2", b.problem)
        assertEquals(4, t.sent.size)
        b.close(); assertTrue(t.closed)
    }

    @Test fun aLockedControllerIsReportedAndLeftAlone() {
        val t = Pretend(identity(), reply(8), reply(8)); val b = Board(t); b.identify()
        val locked = "the controller is locked, which this app doesn't support"
        assertFalse(b.setIncline(1)); assertEquals(locked, b.problem); assertEquals("one try", 2, t.sent.size)
        assertNull(b.read(listOf(Field.RPM))); assertEquals(locked, b.problem); assertEquals("one try", 3, t.sent.size)
    }

    @Test fun aBadReadIsTriedOnceMore() {
        val t = Pretend(identity(), reply(4), reply(2, 40, 0)); val b = Board(t); b.identify()
        assertEquals(mapOf(Field.RPM to 40.0), b.read(listOf(Field.RPM))); assertEquals(3, t.sent.size)
    }
}
