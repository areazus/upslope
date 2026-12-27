package us.areaz.elliptical

import us.areaz.elliptical.ride.Ride.Phase

/** Whether the screen must stay on. Android turns it off by itself otherwise, and pedalling doesn't count as using it. */
fun staysOn(phase: Phase, rpm: Double?) = phase == Phase.RIDING || phase == Phase.PAUSED || (rpm ?: 0.0) > 0

/** Notices someone at the machine while the screen is dark: the pedals start to turn, or a button on the machine changes a setting. */
class Waker {
    private var still = false
    private var incline: Double? = null
    private var level: Int? = null

    /** Call with every reading. True when the screen should come on. */
    fun check(dark: Boolean, rpm: Double?, incline: Double?, level: Int?): Boolean {
        // Someone who turned the screen off while pedalling wants it off, so the pedals have to stop first.
        if (!dark) still = false else if (rpm == 0.0) still = true
        // A reading can miss a value. That is no change.
        val changed = incline != null && this.incline != null && incline != this.incline || level != null && this.level != null && level != this.level
        if (incline != null) this.incline = incline
        if (level != null) this.level = level
        return dark && (changed || still && (rpm ?: 0.0) > 0)
    }
}
