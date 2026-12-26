package us.areaz.elliptical.fitpro

import kotlin.math.ceil
import kotlin.math.floor

/** Steps to the next whole number, one change at a time. A step only counts once the machine reports the new value itself.
 * Values come from the set fields (1 and 2), as in iFIT. The actual fields can lag or use a different scale. */
class StepControl(private val name: String, private val range: IntRange, reportedMin: Double?, reportedMax: Double?) {
    /** Set when something didn't add up. This control stays off until the user reconnects. */
    var fault: String? =
        if (reportedMin == range.first.toDouble() && reportedMax == range.last.toDouble()) null
        else "$name control is off: the machine reports limits of $reportedMin to $reportedMax"
        private set
    var waitingFor: Int? = null; private set
    private var deadline = 0L

    val ready get() = fault == null && waitingFor == null

    /** The value to send, or null when nothing should be sent. */
    fun step(delta: Int, current: Double?): Int? {
        // One below the range is allowed because resistance reads 0 until something is set.
        if (!ready || delta == 0 || current == null || current < range.first - 1 || current > range.last) return null
        val next = (if (delta > 0) floor(current).toInt() + 1 else ceil(current).toInt() - 1).coerceIn(range)
        return next.takeIf { if (delta > 0) it > current else it < current }
    }

    fun sent(value: Int, now: Long) { waitingFor = value; deadline = now + SETTLE_MS }

    fun failed(why: String) { waitingFor = null; fault = "$name control is off: $why. Tap Reconnect to try again." }

    /** Call after every poll, with null when the poll failed. */
    fun observe(current: Double?, now: Long) {
        val want = waitingFor ?: return
        if (current == want.toDouble()) waitingFor = null
        else if (now >= deadline) failed("asked for $want, but the machine reports ${current ?: "nothing"}")
    }

    companion object { const val SETTLE_MS = 8000L }
}

/** Which way to step to reach a goal, or 0 when there. */
fun towards(goal: Int, current: Double) = when { current > goal -> -1; current < goal -> 1; else -> 0 }
