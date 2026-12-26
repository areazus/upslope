package us.areaz.elliptical.workouts

import kotlin.math.roundToInt
import us.areaz.elliptical.machine.Control
import us.areaz.elliptical.machine.Equipment
import us.areaz.elliptical.machine.Setting

/** Follows a workout along with its video. The rider can always change a setting, here or with the machine's own buttons,
 * and what they changed stays: a level more now is a level more for the rest of it. */
class Guide(val plan: Workout, private val equipment: Equipment) {
    private class Follow { var part = -1; var target = 0.0; var offset = 0.0 }
    private val settings = mapOf(Setting.INCLINE to Follow(), Setting.RESISTANCE to Follow())
    private fun wanted(which: Setting, p: Part) = if (which == Setting.INCLINE) p.ramp else p.level

    /** Which part it is [at] seconds in, or the number of parts once the riding is over. */
    fun part(at: Double) = if (at >= plan.end) plan.parts.size else plan.parts.indexOfLast { it.at <= at }.coerceAtLeast(0)
    fun over(at: Double) = at >= plan.end

    /** How far the rider has moved a setting from the plan, in whole steps. */
    fun offset(which: Setting) = settings[which]?.offset?.roundToInt() ?: 0
    /** Where a setting will be in part [i], with what the rider changed. */
    fun goal(which: Setting, i: Int): Int = plan.parts.getOrNull(i)?.let { (wanted(which, it) + settings.getValue(which).offset).roundToInt().coerceIn(equipment.range(which)) } ?: equipment.rest.getValue(which)

    /** What a setting is at or on its way to, or null before the plan has asked for anything. */
    fun aimed(which: Setting) = settings[which]?.takeIf { it.part in plan.parts.indices }?.target?.toInt()

    /** The rider pressed a button here. Counted from where the plan is heading, so a press in the middle of a change isn't lost. False when the plan has no say. */
    fun tap(which: Setting, delta: Int, aim: (Setting, Int) -> Unit): Boolean {
        val now = aimed(which) ?: return false
        val s = settings.getValue(which)
        val next = (now + delta).coerceIn(equipment.range(which))
        s.offset = (next - wanted(which, plan.parts[s.part])).toDouble(); s.target = next.toDouble()
        aim(which, next)
        return true
    }

    /** A new connection has forgotten where it was heading, so the plan asks again. What the rider changed stays. */
    fun renew() { for (s in settings.values) s.part = -1 }

    /** Call with every reading during the ride. [heading] tells whether the machine is still on its way to an earlier aim. */
    fun follow(at: Double, controls: Map<Setting, Control>, heading: (Setting) -> Boolean, aim: (Setting, Int) -> Unit) {
        val now = part(at)
        for ((which, s) in settings) {
            val c = controls[which] ?: continue
            val value = c.value ?: continue
            if (now != s.part) {
                s.part = now
                val goal = goal(which, now)
                s.target = goal.toDouble()
                if (value != s.target) aim(which, goal)
            } else if (c.ready && !heading(which) && value != s.target && now < plan.parts.size && !(which == Setting.RESISTANCE && value < 1)) {
                // Neither us nor the controller's own reset to 0, so it was the rider.
                s.offset = value - wanted(which, plan.parts[now])
                s.target = value
            }
        }
    }
}
