package us.areaz.elliptical.fitpro

import us.areaz.elliptical.fitpro.Protocol.Field
import us.areaz.elliptical.transport.Transport

/** Talks to the controller from one background thread. Reads, plus resistance, incline and fan: see [Protocol.isSafeToSend]. */
class Board(private val link: Transport) {
    class Limits(val minIncline: Double?, val maxIncline: Double?, val maxResistance: Int?)

    private var info: Protocol.DeviceInfo? = null

    /** Why the last exchange failed. Never contains identity numbers. */
    var problem = "none"; private set

    /** [doneSize] is how long a successful reply must be, when that is known. */
    private fun exchange(frame: ByteArray, doneSize: Int? = null): ByteArray? {
        check(Protocol.isSafeToSend(frame)) { "refused to send a frame that is not allowed" }
        if (!link.send(frame)) {
            problem = "could not send command ${Protocol.command(frame)}"
            return null
        }
        // A reply meant for iFIT can still be queued, so skip answers to other questions.
        repeat(4) {
            val got = link.receive()
            if (got == null) {
                problem = "no answer to command ${Protocol.command(frame)}"
                return null
            }
            val reply = Protocol.trim(got)
            if (reply != null && Protocol.command(reply) == Protocol.command(frame) &&
                (doneSize == null || Protocol.status(reply) != Protocol.DONE || reply.size == doneSize)
            ) return reply
        }
        problem = "only got answers to other questions"
        return null
    }

    /** Returns null when ready, or the reason it is not. */
    fun identify(): String? {
        val reply = exchange(Protocol.frame(Protocol.MAIN, Protocol.DEVICE_INFO))
            ?: return "The machine isn't answering. Pedal for a few seconds, then tap Reconnect."
        val found = Protocol.deviceInfo(reply) ?: return "The controller's identity could not be read"
        if (found.device != Protocol.ELLIPTICAL) return "This is machine type ${found.device}, not an elliptical"
        info = found
        return null
    }

    fun read(wanted: List<Field>): Map<Field, Double>? {
        val id = info ?: return null
        val fields = wanted.filter { it.id in id.supported }
        if (fields.isEmpty()) return emptyMap()
        val frame = Protocol.readFrame(id.device, fields)
        val size = 5 + fields.sumOf { it.size }
        repeat(2) {
            val reply = exchange(frame, size) ?: return null
            if (Protocol.status(reply) == Protocol.SECURITY_BLOCK) {
                problem = LOCKED
                return null
            } else {
                Protocol.values(reply, fields)?.let { return it }
                problem = "read refused, status ${Protocol.status(reply)}, length ${reply.size} expected $size"
            }
        }
        return null
    }

    fun setResistance(level: Int) = write(Field.TARGET_RESISTANCE, Protocol.resistanceFrame(level))
    fun setIncline(incline: Int) = write(Field.TARGET_INCLINE, Protocol.inclineFrame(incline))
    fun setFan(setting: Int) = write(Field.FAN, Protocol.fanFrame(setting))
    fun take(step: Protocol.Step) = write(step.target, step.frame)
    fun has(f: Field) = info?.supported?.contains(f.id) == true

    /** True once the controller accepts the change. Whether it took effect is for the caller to read back. */
    private fun write(field: Field, frame: ByteArray): Boolean {
        val id = info ?: return false
        if (id.device != Protocol.ELLIPTICAL || field.id !in id.supported) {
            problem = "this machine doesn't have that setting"
            return false
        }
        // One try only. A refusal or silence is never retried.
        val reply = exchange(frame, 5) ?: return false
        val status = Protocol.status(reply)
        if (status == Protocol.DONE) return true
        problem = if (status == Protocol.SECURITY_BLOCK) LOCKED else "the controller refused it, status $status"
        return false
    }

    fun limits(): Limits? {
        val v = read(listOf(Field.MIN_INCLINE, Field.MAX_INCLINE, Field.MAX_RESISTANCE)) ?: return null
        return Limits(v[Field.MIN_INCLINE], v[Field.MAX_INCLINE], v[Field.MAX_RESISTANCE]?.toInt())
    }

    fun close() = link.close()

    private companion object { const val LOCKED = "the controller is locked, which this app doesn't support" }
}
