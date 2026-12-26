package us.areaz.elliptical.worlds

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.sin
import kotlin.random.Random
import us.areaz.elliptical.ride.Ride
import us.areaz.elliptical.storage.Store

/** Every model there is. Closer than [near] metres it is drawn in full, further off as a flat picture. */
enum class Kind(val file: String, val near: Float, val size: Float) {
    OAK("oak-tree", 34f, 1f), APPLE("apple-tree", 26f, 1.1f), BIRCH("birch-tree", 34f, 0.9f),
    BUSH("round-bush", 18f, 1f), SHRUB("flowering-shrub", 18f, 0.9f), HYDRANGEA("hydrangea-bush", 18f, 0.8f),
    FLOWERS("wildflower-patch", 7f, 1.7f), PATCH("meadow-patch", 6f, 1.9f), GRASS("tall-grass", 5f, 0.6f),
    POPPY("poppies", 3f, 1.9f), LAVENDER("lavender", 3f, 2.4f),
    BARN("barn", 400f, 1f), SILO("silo", 400f, 1f), COTTAGE("stone-cottage", 400f, 1f),
    BALE("round-bale", 30f, 1f), ROCK("granite-boulder", 22f, 0.8f),
    COCONUT("coconut-palm", 24f, 1f), FAN_PALM("fan-palm", 24f, 0.8f), BANANA("banana-plant", 14f, 1f), MONSTERA("monstera", 8f, 1f),
    BEACH_HOUSE("beach-house", 400f, 1f), LIGHTHOUSE("red-and-white-lighthouse", 400f, 1f), ROWBOAT("rowboat", 30f, 1f),
    PINE("pine-tree", 17f, 1f), FERN("fern", 6f, 0.8f), SWORD_FERN("sword-fern", 6f, 1f), BRACKEN("bracken-fern", 6f, 0.8f),
    LOG("fallen-log", 14f, 1f), STUMP("tree-stump", 12f, 1f), MOSSY("mossy-boulders", 16f, 1f), LOG_CABIN("log-cabin", 400f, 1f),
    SPRUCE("snowy-spruce", 18f, 1f), SNOW_ROCK("snowy-rocks", 16f, 1f), CABIN("a-frame-cabin", 400f, 1f), DEAD_TREE("dead-tree", 24f, 1f),
    CACTUS("saguaro-cactus", 22f, 0.8f), DRY_GRASS("dry-grass", 5f, 1f), ACACIA("acacia-tree", 26f, 0.9f),
    MESA("desert-mesa", 75f, 2.6f), ARCH("rock-arch", 50f, 2f),
}

/** [view] is which of the four flat pictures stands in for it far away. */
class Thing(val kind: Kind, val s: Double, val off: Double, val turn: Float, val size: Float, val view: Int = 0)

/** One world to ride through: its colours, the lie of its land and what stands where. Pure, so it can be tested off the machine.
 * s is metres along the path; off is metres to the right of it. The same stretch always comes out the same.
 * [cloud] is how much of the sky is cloud, [hills] how hilly the land is, and [peaks] turns the far hills into mountains.
 * With [sea] there is water to the right instead of land. [fence] is the colour of the fence, or null for none.
 * A [place] is a real one: a closed loop from the trail file of the same name, [lap] metres around. */
class World(val id: String, val title: String, val ground: Int, val path: Int, val air: Int, val top: Int, val far: Int, val close: Int,
            val cloud: Float, val hills: Double, val peaks: Float, val sea: Boolean, val fence: Int?, val kinds: List<Kind>,
            val place: Boolean = false, val lap: Double = Ride.LAP_METRES,
            private val recipe: Placing.() -> Unit) {

    /** Puts things on one stretch. */
    class Placing(private val w: World, val stretch: Int) {
        val r = Random(stretch * 7919 + 17)
        val from = stretch * STRETCH.toDouble()
        val out = ArrayList<Thing>()
        /** A stretch with a building on it. */
        val farm = stretch.mod(9) == 4
        val side = if (stretch % 2 == 0) 1 else -1

        /** One of [kinds], more often close to the path than far away. */
        fun put(near: Double, far: Double, vararg kinds: Kind, side: Int = if (r.nextBoolean()) 1 else -1) {
            val kind = kinds[if (kinds.size == 1) 0 else r.nextInt(kinds.size)]
            val q = r.nextDouble()
            val s = from + r.nextDouble() * STRETCH
            val off = side * (near + (far - near) * q * q)
            val view = r.nextInt(4)
            out += Thing(kind, s, off, (view * PI / 2 + w.facing(s, off, kind.near.toDouble())).toFloat(), kind.size * (0.8f + 0.4f * r.nextFloat()), view)
        }

        /** One in a chosen spot, its front to the path. */
        fun stand(kind: Kind, along: Double, off: Double, turn: Double = 0.0) {
            out += Thing(kind, from + along, off, ((if (off > 0) -PI / 2 else PI / 2) + turn).toFloat(), kind.size)
        }
    }

    fun things(stretch: Int): List<Thing> = Placing(this, stretch).apply(recipe).out

    /** How far the path has swung sideways. */
    fun swing(s: Double) = 14 * sin(s / 95) + 6 * sin(s / 41 + 1)

    /** Height of the ground, level near the path and rolling away from it. */
    fun height(s: Double, off: Double): Double {
        if (sea && off > 6) return max(WATER, -(off - 6) * (off - 6) * 0.004)
        val a = abs(off)
        val t = ((a - 3) / 25).coerceIn(0.0, 1.0)
        val away = t * t * (3 - 2 * t)
        return hills * away * (2.2 * sin(s / 33 + off / 21) + 1.6 * sin(s / 57 - off / 15 + 2) + a * 0.035)
    }

    fun fenced(s: Double) = fence != null && sin(s / 70 + 0.5) > 0.1

    /** The turn that shows a model's front to the rider at the moment it takes over from its flat picture,
     * so its shape doesn't jump. */
    fun facing(s: Double, off: Double, near: Double): Double {
        val x = swing(s) + off
        var ahead = near
        while (ahead > 0 && hypot(ahead, x - swing(s - ahead)) > near) ahead -= 0.25
        return atan2(-(x - swing(s - ahead)), max(ahead, 0.0))
    }

    /** Distances of the lap gates within a stretch. */
    fun gates(stretch: Int): List<Double> {
        val from = stretch * STRETCH.toDouble()
        val n = kotlin.math.ceil(from / lap).toInt().coerceAtLeast(1)
        return listOf(n * lap).filter { it >= from && it < from + STRETCH }
    }

    companion object {
        /** Length of one stretch, made and dropped as a whole. */
        const val STRETCH = 20
        /** Where the sea begins, to the right, and how high it stands. */
        const val SHORE = 20.0
        const val WATER = -0.75

        val ALL = listOf(
            World("meadow", "Meadow", 0x7FB54B, 0xD9BE92, 0xCCE8F7, 0x4DA8FA, 0x9EB8ED, 0x99CCB8, 1f, 1.0, 0f, false, 0xF4EFE4,
                listOf(Kind.OAK, Kind.APPLE, Kind.BIRCH, Kind.BUSH, Kind.SHRUB, Kind.HYDRANGEA, Kind.FLOWERS, Kind.PATCH, Kind.GRASS, Kind.POPPY, Kind.LAVENDER,
                    Kind.BARN, Kind.SILO, Kind.COTTAGE, Kind.BALE, Kind.ROCK)) {
                if (farm) {
                    if (stretch.mod(27) == 13) stand(Kind.COTTAGE, 10.0, side * 27.0)
                    else { stand(Kind.BARN, 8.0, side * 32.0, 0.3); stand(Kind.SILO, 17.0, side * 36.0) }
                    repeat(4) { put(9.0, 20.0, Kind.BALE, side = -side) }
                }
                repeat(if (farm) 1 else 4) { put(8.0, 65.0, Kind.OAK, Kind.OAK, Kind.APPLE, Kind.APPLE, Kind.BIRCH) }
                repeat(3) { put(5.5, 26.0, Kind.BUSH, Kind.SHRUB, Kind.HYDRANGEA) }
                if (r.nextInt(3) == 0) put(4.5, 18.0, Kind.ROCK)
                repeat(16) { put(2.6, 18.0, Kind.FLOWERS) }
                repeat(16) { put(2.4, 16.0, Kind.PATCH) }
                repeat(26) { put(2.0, 18.0, Kind.GRASS) }
                // Poppies on one stretch, lavender on another.
                repeat(44) { put(1.9, 12.0, if (stretch / 3 % 2 == 0) Kind.POPPY else Kind.LAVENDER) }
            },
            World("beach", "Beach", 0xEFD9A7, 0xD2B48A, 0xD6F1F7, 0x2FA3F2, 0x8FC7C9, 0x7CC79B, 0.8f, 0.7, 0f, true, null,
                listOf(Kind.COCONUT, Kind.FAN_PALM, Kind.BANANA, Kind.MONSTERA, Kind.BEACH_HOUSE, Kind.LIGHTHOUSE, Kind.ROWBOAT, Kind.ROCK, Kind.DRY_GRASS, Kind.HYDRANGEA)) {
                if (farm) {
                    if (stretch.mod(27) == 13) stand(Kind.LIGHTHOUSE, 10.0, 14.5) else stand(Kind.BEACH_HOUSE, 10.0, -22.0)
                }
                if (stretch.mod(4) == 1) put(9.0, 15.0, Kind.ROWBOAT, side = 1)
                repeat(if (farm) 2 else 5) { put(6.0, 60.0, Kind.COCONUT, Kind.COCONUT, Kind.FAN_PALM, side = -1) }
                if (!farm) put(5.5, 11.0, Kind.COCONUT, side = 1)
                repeat(if (farm) 2 else 5) { put(5.0, 30.0, Kind.BANANA, Kind.HYDRANGEA, side = -1) }
                repeat(6) { put(3.2, 20.0, Kind.MONSTERA, side = -1) }
                if (r.nextInt(2) == 0) put(5.0, 17.0, Kind.ROCK)
                repeat(14) { put(2.2, 22.0, Kind.DRY_GRASS, side = -1) }
                repeat(4) { put(2.2, 10.0, Kind.DRY_GRASS, side = 1) }
            },
            World("forest", "Forest", 0x5F8740, 0xA5835A, 0xCFE3D2, 0x74B6E6, 0x8FB3A8, 0x6F9F7C, 0.6f, 1.0, 0f, false, null,
                listOf(Kind.PINE, Kind.BIRCH, Kind.FERN, Kind.SWORD_FERN, Kind.BRACKEN, Kind.LOG, Kind.STUMP, Kind.MOSSY, Kind.LOG_CABIN, Kind.BUSH, Kind.GRASS)) {
                if (farm) stand(Kind.LOG_CABIN, 10.0, side * 17.0)
                // Across from the cabin is open ground, where there is something going on.
                fun some(near: Double, far: Double, vararg kinds: Kind) = if (farm) put(near, far, *kinds, side = side) else put(near, far, *kinds)
                repeat(if (farm) 5 else 12) { put(if (farm) 26.0 else 6.0, 60.0, Kind.PINE, Kind.PINE, Kind.PINE, Kind.BIRCH) }
                if (r.nextInt(2) == 0) some(4.5, 14.0, Kind.LOG)
                if (r.nextInt(2) == 0) some(3.6, 12.0, Kind.STUMP)
                if (r.nextInt(2) == 0) some(5.0, 18.0, Kind.MOSSY)
                repeat(2) { some(5.0, 20.0, Kind.BUSH) }
                repeat(if (farm) 13 else 26) { some(2.3, 18.0, Kind.FERN, Kind.SWORD_FERN, Kind.BRACKEN) }
                repeat(16) { put(2.0, 14.0, Kind.GRASS) }
            },
            World("jungle", "Jungle", 0x6F9C3E, 0xB48D5E, 0xD6EDD0, 0x56AEE0, 0x86B597, 0x5F9E68, 0.6f, 0.8, 0f, false, null,
                listOf(Kind.COCONUT, Kind.FAN_PALM, Kind.OAK, Kind.BANANA, Kind.MONSTERA, Kind.FERN, Kind.SWORD_FERN, Kind.HYDRANGEA, Kind.LOG, Kind.MOSSY, Kind.GRASS)) {
                // Now and then a clearing on one side, where somebody lives.
                fun some(near: Double, far: Double, vararg kinds: Kind) = if (farm) put(near, far, *kinds, side = -side) else put(near, far, *kinds)
                if (farm) repeat(4) { put(17.0, 40.0, Kind.COCONUT, Kind.BANANA, side = side) }
                repeat(if (farm) 4 else 7) { some(6.0, 60.0, Kind.COCONUT, Kind.FAN_PALM, Kind.OAK) }
                repeat(if (farm) 4 else 7) { some(4.4, 26.0, Kind.BANANA) }
                repeat(if (farm) 5 else 10) { some(2.8, 18.0, Kind.MONSTERA) }
                if (r.nextInt(2) == 0) some(4.6, 14.0, Kind.LOG, Kind.MOSSY)
                if (r.nextInt(2) == 0) some(4.0, 14.0, Kind.HYDRANGEA)
                repeat(if (farm) 9 else 18) { some(2.3, 16.0, Kind.FERN, Kind.SWORD_FERN) }
                repeat(10) { some(2.0, 14.0, Kind.GRASS) }
            },
            World("snow", "Snowy mountains", 0xDCE6F1, 0xB4C3D6, 0xDCE9F5, 0x3F8FE4, 0x7189BE, 0xA9BFDB, 0.35f, 1.3, 1f, false, 0x8C6B4C,
                listOf(Kind.SPRUCE, Kind.SNOW_ROCK, Kind.CABIN, Kind.DEAD_TREE)) {
                if (farm) stand(Kind.CABIN, 10.0, side * 16.0)
                repeat(if (farm) 4 else 9) { put(if (farm) 24.0 else 6.5, 65.0, Kind.SPRUCE) }
                repeat(2) { put(4.6, 24.0, Kind.SNOW_ROCK) }
                if (r.nextInt(3) == 0) put(7.0, 25.0, Kind.DEAD_TREE)
            },
            World("desert", "Desert", 0xDDA468, 0xEBCB9A, 0xF8E3C6, 0x4FA6E8, 0xC98B6B, 0xD9A57C, 0.35f, 0.8, 0.45f, false, null,
                listOf(Kind.CACTUS, Kind.DRY_GRASS, Kind.ACACIA, Kind.MESA, Kind.ARCH, Kind.DEAD_TREE, Kind.ROCK)) {
                if (stretch.mod(5) == 2) stand(Kind.MESA, 10.0, side * 72.0)
                if (stretch.mod(9) == 4) stand(Kind.ARCH, 10.0, side * 17.0)
                repeat(4) { put(4.5, 50.0, Kind.CACTUS) }
                if (r.nextInt(2) == 0) put(9.0, 40.0, Kind.ACACIA)
                if (r.nextInt(3) == 0) put(6.0, 26.0, Kind.DEAD_TREE)
                repeat(2) { put(4.2, 28.0, Kind.ROCK) }
                repeat(22) { put(2.1, 20.0, Kind.DRY_GRASS) }
            },
            // Everything in it comes from the map.
            World("seth-low", "Seth Low Park", 0xBDB9AF, 0xCBC7BC, 0xD6E4EE, 0x4DA8FA, 0xD9EAF5, 0xD9EAF5, 0.9f, 0.0, 0f, false, 0x2A2D31,
                listOf(Kind.OAK, Kind.BIRCH, Kind.APPLE, Kind.PINE), place = true, lap = 624.8309) {},
        )

        /** The world of that name. Null for the still picture, and Meadow for a name nobody knows. */
        fun of(id: String): World? = if (id == Store.STILL) null else ALL.firstOrNull { it.id == id } ?: ALL[0]
    }
}
