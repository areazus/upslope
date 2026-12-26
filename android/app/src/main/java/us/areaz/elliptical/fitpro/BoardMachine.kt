package us.areaz.elliptical.fitpro

import android.os.SystemClock
import android.util.Log
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger
import kotlin.concurrent.thread
import kotlin.math.abs
import us.areaz.elliptical.TAG
import us.areaz.elliptical.fitpro.Protocol.Field
import us.areaz.elliptical.fitpro.Protocol.Step
import us.areaz.elliptical.machine.Control
import us.areaz.elliptical.machine.Equipment
import us.areaz.elliptical.machine.Live
import us.areaz.elliptical.machine.Machine
import us.areaz.elliptical.machine.Setting
import us.areaz.elliptical.machine.short
import us.areaz.elliptical.ride.Ride.Phase
import us.areaz.elliptical.transport.Transport

/** One connection to the controller, on its own thread. [dial] opens the way to it, or gives null when something else holds it. A closed one never writes again; a new one starts with no taps. */
class BoardMachine(
    private val equipment: Equipment,
    private val dial: () -> Transport?,
    previous: BoardMachine?,
    private val onLive: (Live) -> Unit,
    private val onEnded: (String) -> Unit,
) : Machine {
    private val live = listOf(Field.WATTS, Field.RPM, Field.MODE, Field.SPEED, Field.TARGET_INCLINE, Field.INCLINE, Field.TARGET_RESISTANCE, Field.RESISTANCE, Field.TIME)

    /** Holds at most one tapped step per control. */
    private val steps = Setting.values().map { it.field }.associateWith { AtomicInteger(0) }
    /** Settings still being walked back after a ride. A tap or a key on the machine takes over. */
    private val goals = ConcurrentHashMap<Field, Int>()
    /** The goals are a workout's, for during the ride, not the wind-down after it. */
    @Volatile private var planned = false
    @Volatile private var ride = Phase.READY
    @Volatile private var resume = false
    /** Refused steps in a row. After three, the ride goes on without workout mode. */
    @Volatile private var refusals = 0
    @Volatile private var leave = false
    /** From Finish ride until the controller is back in idle. */
    @Volatile private var ending = false
    @Volatile var clear = false
    @Volatile private var open = true
    private val before = previous?.worker
    private val worker: Thread = thread(name = "board", start = false) { work() }

    fun start() = worker.start()
    override fun tap(s: Setting, delta: Int) { goals.remove(s.field); steps.getValue(s.field).set(delta) }
    override fun aim(s: Setting, value: Int) { if (!ending) { planned = true; goals[s.field] = value } }
    override fun heading(s: Setting) = goals.containsKey(s.field)
    override fun rest() { ending = true; planned = false; goals.putAll(equipment.rest.mapKeys { it.key.field }) }
    override val resting get() = open && (ending || goals.isNotEmpty())
    override fun phase(p: Phase) { ride = p; if (p == Phase.RIDING) { resume = true; ending = false }; refusals = 0 }
    override fun pending(s: Setting) = steps.getValue(s.field).get() != 0
    override fun close(leave: Boolean) { if (leave) this.leave = true; open = false }

    private fun work() {
        // Let the last connection finish closing before opening another.
        before?.join(5000)
        var board: Board? = null
        val why = try {
            // Something else may be holding the controller, and lets go only now and then.
            var problem = "Closed"
            var tries = 0
            while (open && tries++ < 8) {
                if (tries > 1) Thread.sleep(1000)
                board = dial()?.let(::Board)
                problem = if (board == null) "Another app is using the machine. Tap Reconnect to try again."
                    else board.identify() ?: break
                Log.w(TAG, "connect try $tries: $problem ${board?.problem ?: ""}")
                board?.close()
                board = null
            }
            board?.let(::run) ?: problem
        } catch (e: Exception) {
            Log.e(TAG, "stopped", e)
            "Stopped: ${e.message}"
        } finally {
            board?.close()
        }
        Log.i(TAG, "session ended: $why")
        onEnded(why)
    }

    private fun run(board: Board): String {
        val limits = board.limits() ?: return "The machine's limits could not be read. Tap Reconnect.".also { Log.w(TAG, board.problem) }
        Log.i(TAG, "limits incline ${limits.minIncline}..${limits.maxIncline} resistance max ${limits.maxResistance}")
        val hasFan = board.has(Field.FAN)
        Log.i(TAG, "fan at first: ${board.read(listOf(Field.FAN_SPEED, Field.FAN))}")
        // Asked one by one, so one that doesn't fit can't spoil the others.
        for (f in listOf(Field.IDLE_TIMEOUT, Field.PAUSE_TIMEOUT, Field.IDLE_LOCKOUT, Field.START_REQUESTED, Field.REQUIRE_START))
            Log.i(TAG, "at first: $f supported=${board.has(f)} ${board.read(listOf(f)) ?: board.problem}")
        val controls = linkedMapOf(
            Field.TARGET_INCLINE to StepControl("Incline", Protocol.INCLINES, limits.minIncline, limits.maxIncline),
            Field.TARGET_RESISTANCE to StepControl("Resistance", 1..Protocol.LEVELS, 1.0, limits.maxResistance?.toDouble()),
        )
        if (hasFan) controls[Field.FAN] = StepControl("Fan", Protocol.FANS.indices, 0.0, Protocol.FANS.lastIndex.toDouble())
        for (c in controls.values) c.fault?.let { Log.w(TAG, it) }
        var fan: Double? = null
        var lastSeen = emptyMap<Field, Double>()
        // A set incline left over from before may not be where the ramp is, and a step from it could be a long move.
        var inclineKnown = false
        var misses = 0
        var polls = 0
        // The readings just before a change we did not make, to find out what causes it.
        val recent = ArrayDeque<String>()
        val guard = ResetGuard()
        var lastMoved = 0L
        // A fan setting to put back after a reset, and until when to look for it.
        var fanBack = 0
        var fanUntil = 0L
        var watchUntil = 0L
        var lastRamp: Double? = null
        var rampSince = 0L
        var pausedMoving = 0L
        // Our own step to idle clears the settings too. That is no reset to repair.
        var clearedUntil = 0L
        var locked = board.read(listOf(Field.IDLE_LOCKOUT))?.get(Field.IDLE_LOCKOUT) != 0.0
        while (open) {
            val v = board.read(live)
            val now = SystemClock.elapsedRealtime()
            val waiting = controls.values.any { it.waitingFor != null }
            if (v == null) {
                Log.w(TAG, "missed read: ${board.problem}")
                if (++misses >= 5) return "Lost contact with the machine."
            } else {
                misses = 0
                recent.addLast("$now rpm=${v[Field.RPM]} w=${v[Field.WATTS]} mode=${v[Field.MODE]} inc=${v[Field.TARGET_INCLINE]}/${v[Field.INCLINE]} res=${v[Field.TARGET_RESISTANCE]}/${v[Field.RESISTANCE]}")
                if (recent.size > 40) recent.removeFirst()
                if (waiting || now < watchUntil || polls % 10 == 0) Log.i(TAG, v.entries.joinToString(" ") { "${it.key}=${it.value}" })
                polls++
            }
            val setIncline = v?.get(Field.TARGET_INCLINE)
            val ramp = v?.get(Field.INCLINE)
            if (setIncline != null && ramp != null && abs(setIncline - ramp) < 0.5) inclineKnown = true

            val mode = v?.get(Field.MODE)?.toInt()
            if (mode == Protocol.RUNNING) resume = false
            // The controller pauses the moment the pedals stop, before the ride does. Three seconds of pedalling again undoes that,
            // which leaves time to coast after the machine's own Stop button.
            if (mode == Protocol.PAUSED && (v[Field.RPM] ?: 0.0) > 0) {
                if (pausedMoving == 0L) pausedMoving = now
                if (now - pausedMoving >= 3000) resume = true
            } else pausedMoving = 0L
            // Ending the workout clears the settings and stops a moving ramp where it is, so the wind-down goes first.
            if (ramp != lastRamp) { lastRamp = ramp; rampSince = now }
            val arrived = ramp == null || setIncline == null || abs(setIncline - ramp) < 0.25 || now - rampSince > 5000
            val over = ride == Phase.DONE || ride == Phase.READY
            if (mode != null && open && refusals < 3 && (goals.isEmpty() || planned) && !waiting && (arrived || !over)) nextStep(ride, mode, locked, resume)?.let {
                if (over && it == Step.IDLE) clearedUntil = now + 3000
                if (take(board, it)) refusals = 0 else refusals++
                locked = board.read(listOf(Field.IDLE_LOCKOUT))?.get(Field.IDLE_LOCKOUT) != 0.0
                watchUntil = now + 3000
            } ?: run { if (over) ending = false }
            else if (refusals >= 3) ending = false

            // The fan has its own, slower question, so the main one stays as it was tested.
            if (hasFan && v != null && (polls % 4 == 1 || now < fanUntil || controls.getValue(Field.FAN).waitingFor != null))
                fan = board.read(listOf(Field.FAN))?.get(Field.FAN)
            if ((v?.get(Field.RPM) ?: 0.0) > 0) lastMoved = now
            val seen = HashMap<Field, Double>()

            val shown = HashMap<Setting, Control>()
            for ((f, c) in controls) {
                val value = when (f) {
                    Field.TARGET_INCLINE -> setIncline
                    Field.FAN -> fan
                    else -> level(v, limits)?.toDouble()
                }
                if (value != null) seen[f] = value
                val wanted = c.waitingFor
                if (value != null && lastSeen[f] != null && lastSeen[f] != value && wanted == null) {
                    Log.i(TAG, "$f changed at the machine: ${lastSeen[f]} -> $value")
                    if (f == Field.TARGET_RESISTANCE) { recent.forEach { Log.i(TAG, "before: $it") }; recent.clear() }
                    // A reset isn't someone choosing, so an end-of-ride wind-down carries on through it.
                    if (f != Field.TARGET_RESISTANCE || value > 0) goals.remove(f)
                }
                c.observe(value, now)
                if (wanted != null && c.waitingFor == null) Log.i(TAG, "$f $wanted: ${c.fault ?: "confirmed"}")
                val allowed = f != Field.TARGET_INCLINE || inclineKnown
                var tapped = steps.getValue(f).getAndSet(0)
                val goal = goals[f]
                // A workout's settings wait until the controller is running, or each would hold that up.
                val held = planned && mode != Protocol.RUNNING && refusals < 3
                if (goal != null && tapped == 0 && value != null && !held) {
                    // A workout waits for the ramp to be known. Giving up would look like the rider chose this.
                    if (c.fault != null || !allowed && !planned || towards(goal, value) == 0) goals.remove(f, goal)
                    else if (allowed) tapped = towards(goal, value)
                }
                var next = if (allowed) c.step(tapped, value) else null
                if (f == Field.TARGET_RESISTANCE && value == 0.0 && (lastSeen[f] ?: 0.0) >= 1 && now > clearedUntil) {
                    Log.i(TAG, "the controller reset itself")
                    if (now - lastMoved < 5000 && !goals.containsKey(f)) { fanBack = lastSeen[Field.FAN]?.toInt() ?: 0; fanUntil = now + 2000 }
                    if (c.fault == null && !goals.containsKey(f)) guard.restore(lastSeen[f], value, wanted, tapped, now)?.let { next = it }
                }
                if (f == Field.FAN && now < fanUntil && fanBack > 0 && value == 0.0 && c.fault == null) { next = fanBack; fanBack = 0 }
                val send = next
                if (send != null && open) {
                    val ok = when (f) {
                        Field.TARGET_INCLINE -> board.setIncline(send)
                        Field.FAN -> board.setFan(send)
                        else -> board.setResistance(send)
                    }
                    Log.i(TAG, "set $f $value -> $send: ${if (ok) "accepted" else board.problem}")
                    if (ok) c.sent(send, SystemClock.elapsedRealtime()) else c.failed(board.problem)
                }
                shown[f.setting] = Control(value, c.ready && allowed, equipment.range(f.setting))
            }
            if (seen.isNotEmpty()) lastSeen = lastSeen + seen
            val faults = controls.filterValues { it.fault != null }.keys.map { it.setting.title }
            val note = when {
                faults.isNotEmpty() -> "${faults.joinToString(" and ")} control is off. Tap Reconnect."
                ramp == null || setIncline == null || inclineKnown -> null
                else -> "Incline buttons are off: the ramp is at ${short(ramp)} but set to ${short(setIncline)}"
            }
            if (v != null) onLive(Live(now, v[Field.RPM], ramp, shown, note, faults.isNotEmpty(), v[Field.SPEED], v[Field.WATTS]))
            Thread.sleep(250)
        }
        if (leave) leaveWorkout(board)
        return "Closed"
    }

    private fun take(board: Board, step: Step): Boolean {
        val ok = board.take(step)
        Log.i(TAG, "$step: ${if (ok) "accepted" else board.problem}, now ${board.read(listOf(step.target))}")
        return ok
    }

    /** Never leave a workout running with nobody watching it. */
    private fun leaveWorkout(board: Board) {
        repeat(6) {
            val v = board.read(listOf(Field.MODE, Field.IDLE_LOCKOUT)) ?: return
            val step = nextStep(Phase.DONE, v[Field.MODE]?.toInt(), v[Field.IDLE_LOCKOUT] != 0.0, false)
            if (step == null) {
                // Asked for by hand: send both once more, even though it already looks right.
                if (clear) { take(board, Step.IDLE); take(board, Step.LOCKOUT_ON) }
                return
            }
            if (!take(board, step)) return
            Thread.sleep(300)
        }
    }

    private fun level(v: Map<Field, Double>?, l: Board.Limits): Int? {
        val raw = v?.get(Field.TARGET_RESISTANCE) ?: return null
        return Protocol.level(raw.toInt(), l.maxResistance ?: return null)
    }
}
