package us.areaz.elliptical.worlds

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Room for corners, growing as needed. */
internal class Bag(private val step: Int) {
    private var b = ByteBuffer.allocate(step * 4096).order(ByteOrder.nativeOrder())
    val count get() = b.position() / step
    fun next(): ByteBuffer {
        if (b.remaining() < step) b = ByteBuffer.allocate(b.capacity() * 2).order(ByteOrder.nativeOrder()).put(b.apply { flip() } as ByteBuffer)
        return b
    }
    fun pour(into: ByteBuffer) { into.put(b.duplicate().apply { flip() } as ByteBuffer) }
    fun out(): ByteBuffer = ByteBuffer.allocateDirect(b.position()).order(ByteOrder.nativeOrder()).also { pour(it); it.flip() }
}

internal fun ByteBuffer.colour(c: Int, more: Int) { put((c shr 16).toByte()).put((c shr 8).toByte()).put(c.toByte()).put(more.toByte()) }

/** All squares in one piece, and where each one is in it. */
internal fun together(bags: Map<Pair<Int, Int>, Bag>, where: (List<Scenery.Block>) -> Unit): ByteBuffer {
    val out = ByteBuffer.allocateDirect(bags.values.sumOf { it.count } * 16).order(ByteOrder.nativeOrder())
    where(bags.map { (k, b) -> Scenery.Block((k.first + 0.5) * Scenery.CELL * Scenery.CELLS, -(k.second + 0.5) * Scenery.CELL * Scenery.CELLS, out.position() / 16, b.count).also { b.pour(out) } })
    out.flip()
    return out
}
