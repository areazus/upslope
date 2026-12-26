package us.areaz.elliptical.machine

/** What the app has to know about a kind of machine: how far a turn of the pedals goes, what can be set and where a finished ride leaves it.
 * It says what to show and ask for. What may be sent to a controller is up to its protocol, which has a list of its own. */
class Equipment(val metresPerTurn: Double, private val ranges: Map<Setting, IntRange>, val rest: Map<Setting, Int>) {
    fun range(s: Setting) = ranges.getValue(s)

    companion object {
        val ELLIPTICAL = Equipment(
            // From the machine's own speed, which is always the same multiple of its cadence.
            metresPerTurn = 3.395,
            // The fan's settings are off, low, medium, high and auto.
            ranges = mapOf(Setting.INCLINE to -5..15, Setting.RESISTANCE to 1..26, Setting.FAN to 0..4),
            // Level 1 is the lightest: its actual resistance (field 18) reads the same as when the machine reports 0.
            rest = mapOf(Setting.INCLINE to 0, Setting.RESISTANCE to 1),
        )
    }
}
