package us.areaz.elliptical.machine

import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import us.areaz.elliptical.ride.Ride.Phase

/** A made-up ride for checking the screens without pedalling. Never touches USB. Ten times faster than real unless [realTime]. */
class DemoMachine(private val equipment: Equipment, private val realTime: Boolean, private val fault: Boolean, private val onLive: (Live) -> Unit) : Machine {
    @Volatile private var open = true
    private val set = Setting.values().associateWith { AtomicInteger(when (it) { Setting.INCLINE -> 0; Setting.FAN -> 2; else -> 4 }) }
    // Seconds of ride, incline, resistance.
    private val course = listOf(Triple(50, -5, 4), Triple(60, 4, 7), Triple(35, 9, 11), Triple(45, -3, 5), Triple(45, 1, 6), Triple(65, 3, 8))

    /** A workout sets things itself, so the made-up course stays out of it. */
    @Volatile private var aimed = false
    override fun aim(s: Setting, value: Int) { aimed = true; set.getValue(s).set(value) }
    override fun heading(s: Setting) = false
    override fun tap(s: Setting, delta: Int) { set.getValue(s).addAndGet(delta) }
    override fun pending(s: Setting) = false
    override fun rest() = equipment.rest.forEach { (s, goal) -> set.getValue(s).set(goal) }
    override val resting = false
    override fun phase(p: Phase) = Unit
    override fun close(leave: Boolean) { open = false }

    fun start() = thread(name = "demo") {
        var clock = 0L
        var ramp = 0.0
        val starts = course.runningFold(5) { a, c -> a + c.first }
        while (open) {
            val s = (clock / 1000).toInt()
            starts.indexOf(s).takeIf { it in course.indices && !aimed }?.let {
                set.getValue(Setting.INCLINE).set(course[it].second)
                set.getValue(Setting.RESISTANCE).set(course[it].third)
            }
            val want = set.getValue(Setting.INCLINE).get().toDouble()
            ramp += (want - ramp).coerceIn(-0.5, 0.5)
            val rpm = if (s in 5 until starts.last()) 58.0 + s % 7 else 0.0
            val controls = set.mapValues { (s, x) -> Control(x.get().toDouble(), !fault || s != Setting.RESISTANCE, equipment.range(s)) }
            onLive(Live(clock, rpm, ramp, controls, if (fault) "Resistance control is off. Tap Reconnect." else null, fault))
            clock += if (realTime) 250 else 1000
            Thread.sleep(if (realTime) 250 else 100)
        }
    }
}
