package us.areaz.elliptical

import android.content.Context
import android.hardware.usb.UsbManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import us.areaz.elliptical.fitpro.BoardMachine
import us.areaz.elliptical.machine.DemoMachine
import us.areaz.elliptical.machine.Equipment
import us.areaz.elliptical.machine.Live
import us.areaz.elliptical.machine.Machine
import us.areaz.elliptical.machine.Setting
import us.areaz.elliptical.ride.Held
import us.areaz.elliptical.ride.Ride
import us.areaz.elliptical.ride.Ride.Phase
import us.areaz.elliptical.ride.clock
import us.areaz.elliptical.storage.Rider
import us.areaz.elliptical.storage.SavedRide
import us.areaz.elliptical.storage.Store
import us.areaz.elliptical.transport.UsbTransport
import us.areaz.elliptical.workouts.Film
import us.areaz.elliptical.workouts.Guide
import us.areaz.elliptical.worlds.World

/** The one connection and the one ride, shared by the app's screen and the bar over other apps. Main thread only. */
object Hub {
    private val main = Handler(Looper.getMainLooper())
    private val watchers = LinkedHashSet<() -> Unit>()
    private var lastBoard: BoardMachine? = null

    /** What to imitate instead of the machine, or null for the real one. */
    class Demo(val realTime: Boolean, val fault: Boolean, val drop: Boolean)
    var demo: Demo? = null; private set
    /** The kind of machine this app is for. The board refuses any other. */
    private val equipment = Equipment.ELLIPTICAL
    var ride = Ride(equipment); private set

    /** When this ride started, by the clock on the wall, and who is riding. */
    var began = 0L; private set
    private var riding = Store.GUEST
    private var keptAt = 0L

    // A demo has its own riders and rides, and never touches the real ones.
    private val pretend = ArrayList<Rider>()
    private var pretendRides = emptyList<SavedRide>()
    private var pretendId = 1
    val riders get() = if (demo == null) Store.riders else listOf(Store.GUEST) + pretend
    val rider get() = if (demo == null) Store.current else riders.find { it.id == pretendId } ?: Store.GUEST
    val history get() = if (demo == null) Store.ridesOf(rider) else pretendRides.filter { it.rider == rider.id }

    fun pick(r: Rider) { if (demo == null) Store.select(r) else pretendId = r.id }
    fun add(name: String) {
        if (demo == null) Store.add(name)
        else { pretendId = pretend.size + 1; pretend.add(Rider(pretendId, Store.tidy(name), pretendId)) }
    }
    fun rename(r: Rider, name: String) {
        if (demo == null) Store.rename(r, name) else pretend.replaceAll { if (it.id == r.id) r.copy(name = Store.tidy(name)) else it }
    }
    fun remove(r: Rider) { if (demo == null) Store.remove(r) else { pretend.remove(r); pretendId = 0 } }

    /** Kept every minute and at each stop, so a crash or a power cut costs a minute at most. */
    private fun keep() {
        keptAt = ride.elapsedMs
        if (demo == null) Store.keep(SavedRide(began, riding.id, film?.let { it.plan?.id ?: "youtube" } ?: "manual", ride.elapsedMs, ride.metres, ride.averageRpm, ride.segments.toList(), ride.laps))
    }

    /** The connection in use. Anything an older one still sends is ignored. */
    var machine: Machine? = null; private set
    var live: Live? = null; private set
    /** Why there are no live readings, and whether trying again makes sense. */
    var message: String? = null; private set
    var canRetry = false; private set
    var lastMoved = 0L; private set

    /** True while the app's own screen is showing. */
    var screenShowing = false
        set(on) { if (field && !on) leftAt = SystemClock.elapsedRealtime(); field = on; changed() }
    /** When the app's own screen was last left. */
    var leftAt = 0L; private set

    fun watch(w: () -> Unit) { watchers.add(w) }
    fun unwatch(w: () -> Unit) { watchers.remove(w) }
    private fun changed() = watchers.toList().forEach { it() }

    /** The video this ride goes with, or null for a manual ride. */
    var film: Film? = null; private set
    var guide: Guide? = null; private set
    /** How far the video has got, in seconds. */
    var filmAt = 0.0
    fun choose(f: Film?) { if (ride.phase == Phase.DONE) change { ride.reset() }; film = f; guide = f?.plan?.let { Guide(it, equipment) }; filmAt = 0.0; changed() }

    /** For checks from adb in demo mode: shows the world this many metres further on than the ride. */
    var ahead = 0.0

    fun use(d: Demo?) {
        ahead = 0.0
        if (d == null && demo == null) return
        stopped("Not connected")
        demo = d
        if (d != null) {
            pretend.clear(); pretend.add(Rider(1, "Sam", 1)); pretend.add(Rider(2, "Alex", 2)); pretendId = 1
            val day = 86_400_000L
            pretendRides = listOf(5 to 22, 4 to 31, 2 to 28, 1 to 18, 0 to 30).map { (ago, min) ->
                SavedRide(System.currentTimeMillis() - ago * day, 1, "manual", min * 60_000L, min * 40 * equipment.metresPerTurn, 40.0, emptyList())
            }
        }
        ride = Ride(equipment)
    }

    /** [again] is for retries nobody asked for, which don't restart the idle clock. */
    fun connect(c: Context, again: Boolean = false, follow: Boolean = true) {
        machine?.close(leave = false)
        machine = null
        guide?.renew()
        if (!again) lastMoved = SystemClock.elapsedRealtime()
        val d = demo
        if (d != null) {
            waiting("Connecting")
            lateinit var m: DemoMachine
            m = DemoMachine(equipment, d.realTime, d.fault) { l -> main.post {
                if (machine === m) { if (d.drop && l.at > 100_000) stopped("Lost contact with the machine.") else reading(l) }
            } }
            machine = m
            m.start()
            return
        }
        val manager = c.getSystemService(Context.USB_SERVICE) as UsbManager
        val device = UsbTransport.find(manager) ?: return stopped("The machine's controller was not found.")
        if (!manager.hasPermission(device)) return stopped("Open the Elliptical app to allow the USB connection.")
        waiting("Connecting")
        lateinit var m: BoardMachine
        m = BoardMachine(equipment, { UsbTransport.open(manager, device) }, lastBoard,
            { l -> main.post { if (machine === m) reading(l) } },
            { why -> main.post { if (machine === m) stopped(why) } })
        machine = m
        lastBoard = m
        // Mid-ride this carries on; otherwise it tidies up anything a crash left behind.
        if (follow) m.phase(ride.phase)
        m.start()
    }

    private val held = Held()
    private var wasHeld = false
    /** When the ride last started or carried on. */
    private var rolling = 0L
    private var logged = ""

    private fun reading(raw: Live) {
        // Only seen just after a start or a pause. In the middle of a ride the machine says 0 by itself.
        val stuck = held.check(raw.at, raw.rpm, raw.speed, raw.watts) && SystemClock.elapsedRealtime() - rolling < 40_000
        val now = "${raw.rpm} rpm ${raw.speed} ${raw.watts} W"
        if (ride.phase == Phase.RIDING && raw.speed != null && now != logged) { logged = now; Log.i(TAG, "new reading: $now") }
        if (stuck && !wasHeld) Log.i(TAG, "the machine is repeating ${raw.rpm} rpm, taking the pedals as still")
        wasHeld = stuck
        val l = if (stuck) raw.still() else raw
        live = l
        message = null
        if ((l.rpm ?: 0.0) > 0) lastMoved = SystemClock.elapsedRealtime()
        ride.lapOf(World.of(Store.world)?.lap?.takeIf { film == null } ?: Ride.LAP_METRES)
        change { ride.poll(l.at, l.rpm ?: 0.0, l.ramp, l.level) }
        val m = machine
        if (m != null && ride.phase == Phase.RIDING) guide?.follow(filmAt, l.controls, m::heading) { s, v -> Log.i(TAG, "the workout at ${filmAt.toInt()} s: $s to $v"); m.aim(s, v) }
    }

    /** A button on the screen. */
    fun tap(s: Setting, delta: Int) {
        val m = machine ?: return
        if (ride.phase == Phase.RIDING && guide?.tap(s, delta) { g, v -> Log.i(TAG, "the rider at ${filmAt.toInt()} s: $g to $v"); m.aim(g, v) } == true) return
        m.tap(s, delta)
    }

    fun waiting(why: String) { live = null; message = why; canRetry = false; change { ride.lost() } }

    /** Drops the connection. The last reading goes too, so a stale number never looks live. */
    fun stopped(why: String) {
        machine?.close()
        machine = null
        live = null
        message = why
        canRetry = true
        change { ride.lost() }
    }

    /** From the hidden menu: out of workout mode, lockout on, and a fresh connection. */
    fun resetController(c: Context) {
        Log.i(TAG, "controller reset asked for")
        (machine as? BoardMachine)?.clear = true
        machine?.close()
        // Mid-ride it stays in idle until the next start, or the reset would undo itself.
        connect(c, follow = false)
    }

    /** Ends the ride and eases the machine back. */
    fun finish() {
        // The wind-down is asked for first, so the controller isn't sent to idle before it.
        if (ride.phase == Phase.PAUSED) machine?.rest()
        change { ride.finish() }
    }

    fun change(what: () -> Unit) {
        val before = ride.phase
        what()
        // The next ride starts as a manual one.
        if (before == Phase.DONE && ride.phase != Phase.DONE) { film = null; guide = null; filmAt = 0.0 }
        if (ride.phase != before) {
            Log.i(TAG, "ride $before -> ${ride.phase} at ${clock(ride.elapsedMs)}")
            machine?.phase(ride.phase)
            if (ride.phase == Phase.RIDING) rolling = SystemClock.elapsedRealtime()
            if (ride.phase == Phase.RIDING && before != Phase.PAUSED) { began = System.currentTimeMillis(); riding = rider; keptAt = 0 }
            if (ride.phase == Phase.PAUSED || ride.phase == Phase.DONE) keep()
        } else if (ride.phase == Phase.RIDING && ride.elapsedMs - keptAt >= 60_000) keep()
        changed()
    }
}
