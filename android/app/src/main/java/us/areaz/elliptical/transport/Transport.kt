package us.areaz.elliptical.transport

/** Carries frames to a controller and brings back what it answers. What they mean is up to the protocol. For one background thread. */
interface Transport {
    /** False when the frame could not be handed over. */
    fun send(frame: ByteArray): Boolean
    /** What came in next, padding and all, or null when nothing did in time. */
    fun receive(): ByteArray?
    fun close()
}
