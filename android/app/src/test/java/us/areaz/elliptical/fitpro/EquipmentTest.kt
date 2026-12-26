package us.areaz.elliptical.fitpro

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import us.areaz.elliptical.machine.Equipment
import us.areaz.elliptical.machine.Setting

/** What the app offers on the elliptical has to be what the gate lets through. */
class EquipmentTest {
    private val elliptical = Equipment.ELLIPTICAL

    @Test fun offersExactlyWhatCanBeSent() {
        assertEquals(Protocol.INCLINES, elliptical.range(Setting.INCLINE))
        assertEquals(1..Protocol.LEVELS, elliptical.range(Setting.RESISTANCE))
        assertEquals(Protocol.FANS.indices, elliptical.range(Setting.FAN))
        for (i in elliptical.range(Setting.INCLINE)) assertTrue(Protocol.isSafeToSend(Protocol.inclineFrame(i)))
        for (l in elliptical.range(Setting.RESISTANCE)) assertTrue(Protocol.isSafeToSend(Protocol.resistanceFrame(l)))
        for (f in elliptical.range(Setting.FAN)) assertTrue(Protocol.isSafeToSend(Protocol.fanFrame(f)))
    }

    @Test fun aFinishedRideEndsFlatAndLight() {
        assertEquals(mapOf(Setting.INCLINE to 0, Setting.RESISTANCE to 1), elliptical.rest)
    }
}
