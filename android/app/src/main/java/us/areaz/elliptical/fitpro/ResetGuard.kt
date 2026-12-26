package us.areaz.elliptical.fitpro

/** The controller clears resistance and fan to 0 by itself, 30 seconds after the last press on the machine's own buttons.
 * Level 1 is the lowest anyone can choose, so a 0 is always that and never a choice. */
class ResetGuard {
    private val times = ArrayDeque<Long>()

    /** The level to put straight back, or null to leave things alone. [asked] is a change still on its way. */
    fun restore(before: Double?, value: Double?, asked: Int?, tapped: Int, now: Long): Int? {
        if (value != 0.0 || before == null || before < 1) return null
        val level = ((asked ?: before.toInt()) + tapped).coerceIn(1, Protocol.LEVELS)
        if (level < 2) return null
        // Normally at least 30 seconds apart. If it won't stay, something else is wrong, so stop pushing.
        while (times.isNotEmpty() && now - times.first() > 20_000) times.removeFirst()
        if (times.size >= 3) return null
        times.addLast(now)
        return level
    }
}
