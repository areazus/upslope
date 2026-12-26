package us.areaz.elliptical.fitpro

import us.areaz.elliptical.fitpro.Protocol.Step
import us.areaz.elliptical.ride.Ride.Phase

/** The next step towards where the controller should be, or null when there. Found by trying it on the machine:
 * the lockout blocks Running, Pause can't go straight to Idle, and it pauses itself after 30 seconds without pedalling.
 * [resume] is true when a ride (re)starts, or when someone keeps pedalling in a pause. */
fun nextStep(p: Phase, mode: Int?, locked: Boolean, resume: Boolean): Step? = when (p) {
    Phase.RIDING -> when {
        mode == Protocol.RESULTS -> Step.IDLE
        mode != Protocol.IDLE && !(mode == Protocol.PAUSED && resume) -> null
        locked -> Step.LOCKOUT_OFF
        else -> Step.RUN
    }
    Phase.PAUSED -> null
    Phase.READY, Phase.DONE -> when (mode) {
        Protocol.RUNNING, Protocol.PAUSED -> Step.RESULTS
        Protocol.RESULTS -> Step.IDLE
        Protocol.IDLE -> if (locked) null else Step.LOCKOUT_ON
        else -> null
    }
}
