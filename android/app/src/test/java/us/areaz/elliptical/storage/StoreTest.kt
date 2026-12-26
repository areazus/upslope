package us.areaz.elliptical.storage

import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import us.areaz.elliptical.ride.Ride

class StoreTest {
    private val zone = ZoneId.of("America/New_York")
    private fun ride(at: String, minutes: Int, laps: Double = 1.0) = SavedRide(LocalDateTime.parse(at).atZone(zone).toInstant().toEpochMilli(),
        1, "manual", minutes * 60_000L, laps * 0.25 * Ride.METRES_PER_MILE, 40.0, listOf(Ride.Segment(5000, -2.5, 4), Ride.Segment(700, 3.0, 11)))

    @Test fun aRideSurvivesBeingWrittenDown() {
        val r = ride("2026-12-25T11:37:00", 10, 3.77)
        val back = SavedRide.parse(r.line())!!
        assertEquals(r.line(), back.line())
        assertEquals(3, back.laps)
        assertEquals(listOf(-2.5 to 4, 3.0 to 11), back.segments.map { it.incline to it.level })
        assertEquals(0, SavedRide.parse("1|0|manual|60000|100.0|40.0|")!!.segments.size)
    }

    @Test fun badLinesAreSkipped() {
        for (l in listOf("", "x", "1|2|manual", "1|2|manual|3|4|5|6:7")) assertNull(l, SavedRide.parse(l))
    }

    @Test fun theWeekIsTodayAndSixDaysBefore() {
        val today = LocalDate.parse("2026-12-25")
        val w = Week(listOf(ride("2026-12-18T23:59:00", 50), ride("2026-12-19T00:01:00", 20), ride("2026-12-25T07:25:00", 45, 14.9),
            ride("2026-12-25T23:50:00", 10, 3.7), ride("2026-12-26T00:01:00", 5)), today, zone)
        assertEquals(listOf(20, 0, 0, 0, 0, 0, 55), w.days.map { it.minutes })
        assertEquals(LocalDate.parse("2026-12-19"), w.days.first().date)
        assertEquals(3, w.rides); assertEquals(1 + 14 + 3, w.laps); assertEquals(75 * 60_000L, w.ms)
        assertEquals(0, Week(emptyList(), today, zone).rides)
    }

    @Test fun namesAreTidied() {
        assertEquals("Mary Ann", Store.tidy("  Mary \n Ann ")); assertEquals("", Store.tidy("  ")); assertEquals(16, Store.tidy("a".repeat(40)).length)
    }

    @Test fun lapsOfARealPlaceAreKept() {
        val far = SavedRide(5, 1, "manual", 600_000, 1300.0, 40.0, emptyList(), 2)
        assertEquals(2, SavedRide.parse(far.line())!!.laps)
        // Rides from before that had quarter-mile laps.
        assertEquals(3, SavedRide.parse("5|1|manual|600000|1300.0|40.0|")!!.laps)
    }
}
