package us.areaz.elliptical.worlds

import java.nio.ByteBuffer
import kotlin.math.hypot
import kotlin.math.min

/** Turns a trail into shapes to draw. Pure, so it can be tested off the machine.
 * In what comes out x is east, y is up and z is south, all in metres; up is from the ground at the start of the loop. */
class Scenery(private val trail: Trail, private val land: World) {

    /** A square of ground, [from] and [count] in corners. */
    class Block(val x: Double, val z: Double, val from: Int, val count: Int)
    class Tree(val kind: Kind, val x: Double, val y: Double, val z: Double, val size: Float, val view: Int)

    private val level = trail.at(0.0).up
    fun up(x: Double, y: Double) = trail.height(x, y) - level

    private val way = DoubleArray((trail.lap / 0.5).toInt() * 2).also { for (i in 0 until it.size / 2) { val p = trail.at(i * 0.5); it[2 * i] = p.x; it[2 * i + 1] = p.y } }
    /** Metres from the middle of the rider's way, within a quarter of a metre. */
    fun off(x: Double, y: Double): Double = (0 until way.size / 2).minOf { hypot(way[2 * it] - x, way[2 * it + 1] - y) }

    internal fun kind(t: Trail.Tree) = when (t.species.substringBefore(' ')) {
        "Pinus", "Picea", "Metasequoia", "Taxodium", "Thuja" -> Kind.PINE
        "Prunus", "Pyrus", "Malus", "Cercis", "Lagerstroemia", "Syringa", "Crataegus", "Amelanchier", "Koelreuteria" -> Kind.APPLE
        "Ginkgo", "Gleditsia" -> Kind.BIRCH
        else -> Kind.OAK
    }

    /** Where each tree stands. The city's places can be a metre off, so those out on the road go back behind the kerb. */
    internal val spots: List<Pair<Double, Double>> = trail.trees.map { t ->
        val x = t.x.toDouble(); val y = t.y.toDouble()
        val s = trail.streets.filter { it.close(x, y, it.width / 2.0 + 0.8) }.minByOrNull { it.away(x, y) - it.width / 2 } ?: return@map x to y
        val out = s.away(x, y) - s.width / 2
        // Straight away from the middle of the road.
        val gx = (s.away(x + 0.1, y) - s.away(x - 0.1, y)) / 0.2; val gy = (s.away(x, y + 0.1) - s.away(x, y - 0.1)) / 0.2
        // Well behind the kerb where there is room beside the rider, and just behind it on a narrow sidewalk.
        for (back in doubleArrayOf(0.8, 0.6, 0.4)) {
            if (out >= back) return@map x to y
            val nx = x + gx * (back - out); val ny = y + gy * (back - out)
            if (off(nx, ny) >= 1.6) return@map nx to ny
        }
        if (out >= 0.25) x to y else x + gx * (0.25 - out) to y + gy * (0.25 - out)
    }

    /** The model nearest in shape to each real tree, as tall as its trunk suggests. [tall] gives the height of a model. */
    fun trees(tall: (Kind) -> Float): List<Tree> = trail.trees.mapIndexed { i, t ->
        val kind = kind(t)
        val full = if (t.trunk == 0) 8.0 else if (kind == Kind.APPLE) (3.0 + t.trunk * 0.09).coerceIn(3.5, 7.0) else (4.5 + t.trunk * 0.17).coerceIn(5.5, 17.0)
        val (x, y) = spots[i]
        // The models have thick trunks, so beside the path they stay smaller, or they would hide the view.
        val high = if (off(x, y) < 5) min(full, if (kind == Kind.OAK) 9.0 else 12.0) else min(full, if (kind == Kind.OAK) 13.0 else 17.0)
        Tree(kind, x, up(x, y), -y, (high / tall(kind)).toFloat(), i * 7 % 4)
    }

    /** Leaf shade on the ground: a square under each tree, with its place in the square from -1 to 1. */
    fun shade(trees: List<Tree>, wide: (Kind) -> Float): ByteBuffer {
        val bag = Bag(20)
        for (t in trees) {
            val r = wide(t.kind) * t.size * 0.62
            for ((a, b) in listOf(-1 to -1, 1 to -1, 1 to 1, -1 to -1, 1 to 1, -1 to 1)) {
                // A little away from the sun.
                val x = t.x - r * 0.15 + a * r; val z = t.z - r * 0.15 + b * r
                bag.next().putFloat(x.toFloat()).putFloat(up(x, -z).toFloat()).putFloat(z.toFloat()).putFloat(a.toFloat()).putFloat(b.toFloat())
            }
        }
        return bag.out()
    }

    /** Streets with houses on them. */
    internal val streets = trail.streets.filter { it.kind != "service" }

    val ground: ByteBuffer
    val blocks: List<Block>
    val walls: ByteBuffer
    val solids: ByteBuffer
    val solidBlocks: List<Block>
    /** Middle and direction of every parked car. */
    val cars: List<DoubleArray>
    /** The iron bars of the fence. */
    val bars: ByteBuffer

    init {
        var squares = emptyList<Block>()
        ground = Ground(trail, land, this).make { squares = it }
        blocks = squares
        val buildings = Buildings(trail, this)
        walls = buildings.make()
        val stands = Solids(trail, land, this, buildings)
        solids = stands.make { squares = it }
        solidBlocks = squares
        cars = stands.cars
        bars = stands.bars.out()
    }

    companion object {
        const val CELL = 10.0
        /** Squares to a block, each way. */
        const val CELLS = 5
        /** Width of the rider's way. */
        const val WAY = 2.2
    }
}
