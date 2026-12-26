package us.areaz.elliptical.machine

import us.areaz.elliptical.ride.Ride.Phase

/** What the app can change on a machine. [title] is for the screen. The log keeps the names it has always had, which are the controller's. */
enum class Setting(val title: String, private val logged: String) {
    INCLINE("Incline", "TARGET_INCLINE"), RESISTANCE("Resistance", "TARGET_RESISTANCE"), FAN("Fan", "FAN");
    override fun toString() = logged
}

/** What one pair of buttons should show. */
class Control(val value: Double?, val ready: Boolean, val range: IntRange)

/** Everything the screen needs from one reading. */
class Live(val at: Long, val rpm: Double?, val ramp: Double?, val controls: Map<Setting, Control>, val note: String?, val faulted: Boolean,
    val speed: Double? = null, val watts: Double? = null) {
    /** The same reading with the pedals still. */
    fun still() = Live(at, 0.0, ramp, controls, note, faulted, 0.0, 0.0)
    val incline get() = controls[Setting.INCLINE]?.value
    val level get() = controls[Setting.RESISTANCE]?.value?.toInt()
}

/** Where readings come from and taps go to. */
interface Machine {
    fun tap(s: Setting, delta: Int)
    fun pending(s: Setting): Boolean
    /** Walks one setting to a value, step by step, as a workout asks. A tap or the machine's own buttons take over. */
    fun aim(s: Setting, value: Int)
    /** Still on the way there. */
    fun heading(s: Setting): Boolean
    /** Walks incline to 0 and resistance to 1, for the end of a ride. */
    fun rest()
    /** The ride moved on. The controller follows: running during a ride, idle and locked otherwise. */
    fun phase(p: Phase)
    /** True until [rest] has got there or given up. */
    val resting: Boolean
    /** [leave] ends the controller's workout too. Without it a new connection can carry on with the same one. */
    fun close(leave: Boolean = true)
}

/** 3.0 as "3", 2.5 as "2.5". */
fun short(x: Double): String = (if (x == Math.rint(x)) x.toInt().toString() else "%.1f".format(x)).replace('-', '\u2212')
