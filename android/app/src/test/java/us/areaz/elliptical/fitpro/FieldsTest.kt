package us.areaz.elliptical.fitpro

import org.junit.Assert.assertEquals
import org.junit.Test
import us.areaz.elliptical.machine.Setting

class FieldsTest {
    @Test fun everySettingHasItsField() {
        assertEquals(listOf(1, 2, 98), Setting.values().map { it.field.id })
        for (s in Setting.values()) assertEquals(s, s.field.setting)
    }

    /** The log is how problems on a real machine are found, so its names stay the same. */
    @Test fun theLogKeepsTheControllersNames() {
        for (s in Setting.values()) assertEquals(s.field.name, "$s")
    }
}
