package us.areaz.elliptical.ride

import kotlin.math.min
import us.areaz.elliptical.machine.Equipment

/** One ride: its clock, its phase and the hill it has covered. Pure, so it can be tested off the machine.
 * The machine's own clock reads 0 outside an iFIT workout, so time is kept here, and only while the pedals turn. */
class Ride(val equipment: Equipment) {
    enum class Phase { READY, RIDING, PAUSED, DONE }

    /** A stretch ridden at one ramp position and one resistance level. */
    class Segment(var ms: Long, val incline: Double, val level: Int)

    var phase = Phase.READY; private set
    var elapsedMs = 0L; private set
    val segments = ArrayList<Segment>()
    /** The rider pressed start: the first turn of the pedals begins the ride. */
    var armed = false
    /** The rider is choosing a video, so pedalling doesn't start a ride yet. */
    var choosing = false
    private var turns = 0.0
    private var lastPoll: Long? = null
    private var movingPolls = 0
    private var stillSince: Long? = null
    private var movingSince: Long? = null

    val averageRpm get() = if (elapsedMs == 0L) 0.0 else turns / (elapsedMs / 60000.0)
    val metres get() = turns * equipment.metresPerTurn
    val miles get() = metres / METRES_PER_MILE
    fun mph(rpm: Double) = rpm * equipment.metresPerTurn * 60 / METRES_PER_MILE
    /** Metres in one lap. A real place has its own. */
    var lap = LAP_METRES; private set
    private var lapsBefore = 0
    private var lapsFrom = 0.0
    /** Metres since the first lap of this length began: where the rider is in the world. */
    val along get() = metres - lapsFrom
    /** Whole laps ridden. */
    val laps get() = lapsBefore + (along / lap).toInt()
    /** How far round the current lap, from 0 up to 1. */
    val lapShare get() = along / lap - (along / lap).toInt()

    /** Sets the length of a lap. In the middle of a ride the finished laps stay, and a new one starts here. */
    fun lapOf(length: Double) {
        if (length == lap || phase == Phase.DONE) return
        lapsBefore = laps; lapsFrom = metres; lap = length
    }
    val highestIncline get() = segments.maxOfOrNull { it.incline } ?: 0.0
    val hardestLevel get() = segments.maxOfOrNull { it.level } ?: 0

    /** Call once per reading. Missing values carry on from the last stretch. */
    fun poll(now: Long, rpm: Double, incline: Double?, level: Int?) {
        val gap = lastPoll?.let { min(now - it, MAX_GAP_MS).coerceAtLeast(0) } ?: 0
        lastPoll = now
        val moving = rpm > 0
        movingPolls = if (moving) movingPolls + 1 else 0
        val since = if (moving) movingSince ?: now else null
        movingSince = since
        when (phase) {
            // Unless someone pressed start, only steady pedalling starts a ride, so a nudge or stepping on doesn't.
            Phase.READY -> if (since != null && !choosing && (armed || now - since >= START_AFTER_MS)) { armed = false; phase = Phase.RIDING; stillSince = null }
            Phase.PAUSED -> if (movingPolls >= RESUME_POLLS) { phase = Phase.RIDING; stillSince = null }
            Phase.RIDING ->
                if (moving) {
                    stillSince = null
                    add(gap, rpm, incline, level)
                } else {
                    val stopped = stillSince ?: now.also { stillSince = it }
                    if (now - stopped >= PAUSE_AFTER_MS) phase = Phase.PAUSED
                }
            // Someone got on without tapping New ride. A nudge of the pedals keeps the summary.
            Phase.DONE -> if (since != null && now - since >= START_AFTER_MS) { reset(); lastPoll = now; phase = Phase.RIDING }
        }
    }

    private fun add(ms: Long, rpm: Double, incline: Double?, level: Int?) {
        if (ms == 0L) return
        elapsedMs += ms
        turns += rpm * ms / 60000.0
        val last = segments.lastOrNull()
        val i = incline ?: last?.incline ?: 0.0
        val l = level ?: last?.level ?: 0
        if (last != null && last.incline == i && last.level == l) last.ms += ms else segments.add(Segment(ms, i, l))
    }

    /** Contact with the machine ended. The ride waits rather than ending. */
    fun lost() {
        if (phase == Phase.RIDING) phase = Phase.PAUSED
        lastPoll = null; movingPolls = 0; stillSince = null; movingSince = null
    }

    fun finish() { if (phase == Phase.PAUSED) phase = Phase.DONE }

    fun reset() {
        phase = Phase.READY; armed = false; elapsedMs = 0; turns = 0.0; segments.clear(); lapsBefore = 0; lapsFrom = 0.0
        lastPoll = null; movingPolls = 0; stillSince = null; movingSince = null
    }

    companion object {
        const val METRES_PER_MILE = 1609.344
        const val LAP_MILES = 0.25
        const val LAP_METRES = LAP_MILES * METRES_PER_MILE

        /** Pedalling this long without a stop starts a ride nobody pressed start for, also after a finished one. */
        const val START_AFTER_MS = 5000L
        /** Readings in a row with the pedals turning before a paused ride carries on. */
        const val RESUME_POLLS = 2
        /** How long the pedals must be still before the ride pauses. Short, because the machine never says 0 in the middle of pedalling. */
        const val PAUSE_AFTER_MS = 1000L
        /** A longer silence than this isn't counted as riding. */
        const val MAX_GAP_MS = 1000L
    }
}

/** Notices a reading that is only being repeated. After a nudge of the pedals the machine can go on giving the last cadence
 * for 30 seconds. Its speed has two decimals and changes about every second while someone pedals, so when nothing at all
 * changes for longer than that, the pedals are still. */
class Held {
    private var last: List<Double?> = emptyList()
    private var since = 0L

    fun check(now: Long, rpm: Double?, speed: Double?, watts: Double?): Boolean {
        val r = listOf(rpm, speed, watts)
        if (r != last) { last = r; since = now }
        // Outside a workout the machine gives no speed, and whole numbers alone can stay the same.
        if (rpm == null || rpm <= 0 || speed == null || speed <= 0) return false
        // Slow pedalling brings news less often.
        return now - since >= maxOf(2500.0, 75_000 / rpm)
    }
}

fun clock(ms: Long): String {
    val s = ms / 1000
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}
