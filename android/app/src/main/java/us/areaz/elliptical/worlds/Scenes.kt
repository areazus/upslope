package us.areaz.elliptical.worlds

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random

/** Somebody small and cheeky dashes over the path with everybody after them, stops for a breather, and gets away at the last moment.
 * In the desert a lizard with a fox, a long-legged bird and a snake behind him; on the beach a mouse and a cat. */
internal class Chase(land: World, luck: Luck) : Scene(land, luck) {
    private val runner = Scamp(if (land.sea) Who.MOUSE else Who.LIZARD, if (land.sea) 0.75 else 0.95)
    private val hunter = Beast(if (land.sea) Breed.CAT else Breed.FOX, 1.9)
    private val bird = if (land.sea) null else Bird(1.05)
    private val snake = if (land.sea) null else Snake(1.5)
    override val cast = listOfNotNull(runner, hunter, bird, snake)

    /** The way they run: places along the path and to the right of it, a quarter of a metre apart. */
    class Way(val cross: Double, val spots: List<DoubleArray>, val stop: Double) { val long = (spots.size - 1) * STEP }
    private var n = Int.MIN_VALUE
    override fun again() { n = Int.MIN_VALUE }
    var way: Way? = null; private set
    /** Seconds since they set off, or less than 0 before that. */
    var since = -1.0; private set

    /** The [n]th time: somewhere nothing stands in the way. */
    fun find(n: Int): Way? {
        val r = Random(n * 421 + 11); val from = n * EVERY + 48; val all = around(n * EVERY - 20, (n + 1) * EVERY + 20)
        for (i in 0 until 300) {
            val c = from + r.nextDouble() * (EVERY - 108); val side = if (land.sea || r.nextBoolean()) -1 else 1; val wide = (if (land.sea) 0.6 else 0.8) + 0.5 * r.nextDouble()
            val w = route(c, side, wide)
            if (land.sea && w.spots.any { it[1] > 13 }) continue
            // Bushes and rocks they must not run through, at least where the rider can see it.
            if (w.spots.filterIndexed { k, _ -> k % 3 == 0 }.all { room(all, it[0], it[1]) > if (land.sea) 0.75 else 1.0 }) return w
        }
        return null
    }

    private fun route(c: Double, side: Int, wide: Double): Way {
        val p = (if (land.sea) SANDS else SHAPE).map { doubleArrayOf(c + it[0], side * (if (abs(it[1]) > 6) it[1] * wide else it[1])) }
        val fine = ArrayList<DoubleArray>()
        for (i in 0 until p.size - 1) for (k in 0 until 40) { val t = k / 40.0
            fine += DoubleArray(2) { j -> val a = p[maxOf(i - 1, 0)][j]; val b = p[i][j]; val d = p[i + 1][j]; val e = p[min(i + 2, p.size - 1)][j]
                0.5 * (2 * b + (d - a) * t + (2 * a - 5 * b + 4 * d - e) * t * t + (3 * b - a - 3 * d + e) * t * t * t) } }
        val even = arrayListOf(fine[0]); var left = STEP; var stop = 0.0
        for (i in 1 until fine.size) { val a = fine[i - 1]; val b = fine[i]; val l = hypot(x(b[0], b[1]) - x(a[0], a[1]), b[0] - a[0]); var q = left
            while (q <= l) { even += doubleArrayOf(a[0] + (b[0] - a[0]) * q / l, a[1] + (b[1] - a[1]) * q / l); q += STEP }
            left = q - l; if (stop == 0.0 && b[0] < c - 11) stop = even.size * STEP }
        return Way(c, even, stop)
    }

    override fun step(dt: Double, at: Double) {
        begin(dt, at)
        val k = floor((at + 20) / EVERY).toInt()
        if (k != n) { n = k; way = find(k); since = -1.0 }
        val w = way
        // The faster the rider, the sooner they set off, so the last one is over the path in good time.
        val start = (30 + 4.8 * speed).coerceIn(38.0, 64.0)
        if (w != null && since < 0 && w.cross - at in start - 8..start) since = 0.0
        if (w == null || since < 0) { cast.forEach { it.shown = false }; busy = false; return }
        since += dt
        val t = since; val t1 = w.stop / FAST; val away = t1 + REST
        // He stops where the rider can see him, looks about, and is off again. Very rarely he waves.
        val d = if (t < t1) FAST * t else if (t < away) w.stop else w.stop + QUICK * (t - away)
        val rests = soft((t - t1) / 0.25) * (1 - soft((t - away + 0.12) / 0.15))
        val hello = rests > 0 && waves(k)
        runner.wave = if (hello) rests else 0.0; runner.look = if (hello) 0.0 else rests * 0.9 * sin((t - t1) * 5.5)
        runner.go = 1 - soft((t - t1 + 0.15) / 0.2) * (1 - soft((t - away + 0.05) / 0.12)); runner.phase += dt * 24 * runner.go
        put(runner, w, d, 0.0)
        if (hello) runner.turn += turned(towards(runner.s, runner.off, at, 0.0) - runner.turn) * rests
        // The first one creeps up, leaps, and lands flat on his face where the other one was.
        val leap = away - 0.12; val land1 = leap + 0.42; val rise = land1 + 1.0
        val near = w.stop - 2.6
        val h = if (t < leap) min(FAST * t - 5.5, near) else if (t < land1) near + 2.6 * (t - leap) / 0.42 else if (t < rise) w.stop else w.stop + QUICK * (t - rise)
        val waits = t < leap && FAST * t - 5.5 >= near
        hunter.go = if (waits || t in leap..rise) 0.0 else 1.0; hunter.phase += dt * 15 * hunter.go
        hunter.stretch = soft((t - leap) / 0.12) * (1 - soft((t - rise + 0.25) / 0.25)); hunter.nod = if (t in land1..rise) 0.45 else 0.0; hunter.wag = if (waits) 1.0 else 0.0
        put(hunter, w, h, 0.0); hunter.up = if (t in leap..land1) 2.6 * (t - leap) * (land1 - t) / 0.0441 * 0.33 else 0.0
        bird?.let { it.go = 1.0; it.phase += dt * 19; put(it, w, FAST * t - 12.0, 1.2) }
        snake?.let { it.phase += dt * 13; put(it, w, FAST * t - 15.0, -1.35) }
        runner.pose(time); hunter.pose(time); bird?.pose(time); snake?.pose(time)
        busy = cast.any { it.shown }
    }

    /** Puts one of them [d] metres along the way, [aside] metres from the middle of it. */
    private fun put(r: Rig, w: Way, d: Double, aside: Double) {
        r.shown = d > 0 && d < w.long - 1; r.up = 0.0; if (!r.shown) return
        val i = (d / STEP).toInt(); val u = d / STEP - i; val a = w.spots[i]; val b = w.spots[i + 1]; val c = w.spots[min(i + 4, w.spots.size - 1)]
        r.turn = towards(a[0], a[1], c[0], c[1])
        val s = a[0] + (b[0] - a[0]) * u; val px = x(s, a[1] + (b[1] - a[1]) * u) + kotlin.math.cos(r.turn) * aside
        r.s = s + sin(r.turn) * aside; r.off = px - land.swing(r.s)
    }
    private fun turned(a: Double) = atan2(sin(a), kotlin.math.cos(a))
    private fun soft(v: Double) = Rig.soft(v)

    companion object {
        const val EVERY = 170.0; const val STEP = 0.25
        const val FAST = 7.0; const val QUICK = 8.5; const val REST = 1.25
        /** From far off on one side, over the path, past the rider on the other side and away. */
        private val SHAPE = listOf(doubleArrayOf(20.0, 13.0), doubleArrayOf(9.0, 6.5), doubleArrayOf(1.0, 0.6), doubleArrayOf(-5.0, -3.6), doubleArrayOf(-13.0, -4.4), doubleArrayOf(-24.0, -7.0), doubleArrayOf(-38.0, -12.0), doubleArrayOf(-52.0, -19.0))
        /** On the beach out of the bushes, over the path and off along the sand. */
        private val SANDS = listOf(doubleArrayOf(22.0, 8.0), doubleArrayOf(9.0, 5.0), doubleArrayOf(1.0, 0.6), doubleArrayOf(-5.0, -3.6), doubleArrayOf(-13.0, -4.4), doubleArrayOf(-24.0, -6.5), doubleArrayOf(-38.0, -9.0), doubleArrayOf(-54.0, -11.0))
    }
}

/** A flock that grazes as good as gold while the sheepdog looks, and has a party the moment he looks away. */
internal class Flock(land: World, luck: Luck) : Scene(land, luck) {
    val dog = Beast(Breed.DOG, 1.15)
    val sheep = listOf(0xE0503F, 0x3C7FD6, 0xF2B632, 0x8A52C8, 0x3FA66B).mapIndexed { i, c -> Beast(Breed.SHEEP, if (i == 4) 1.1 else 1.6, c) }
    override val cast = sheep + dog
    private var n = Int.MIN_VALUE
    override fun again() { n = Int.MIN_VALUE }
    /** Where they stand: the dog first. */
    var spots: List<DoubleArray>? = null; private set
    private var watch = 1.0; private var out = 0.0

    fun find(n: Int): List<DoubleArray>? {
        val r = Random(n * 307 + 3); val from = n * EVERY + 48; val all = around(n * EVERY, (n + 1) * EVERY)
        for (i in 0 until 60) {
            val c = from + r.nextDouble() * (EVERY - 90); val side = if (r.nextBoolean()) 1 else -1
            // The dog nearer to the rider and by the fence, the flock beyond him.
            val got = ArrayList<DoubleArray>()
            fun free(s: Double, off: Double, need: Double) = room(all, s, off) > need && got.all { hypot(it[0] - s, it[1] - off) > 2.6 }
            for (q in 0 until 12) { val s = c - 5 + r.nextDouble() * 2; val o = side * (5.6 + r.nextDouble()); if (free(s, o, 0.9)) { got += doubleArrayOf(s, o); break } }
            if (got.isEmpty()) continue
            for (q in 0 until 60) { if (got.size == 6) break; val s = c - 1.5 + r.nextDouble() * 9; val o = side * (5.6 + r.nextDouble() * 5.5); if (free(s, o, 1.1)) got += doubleArrayOf(s, o) }
            if (got.size == 6) return got
        }
        return null
    }

    override fun step(dt: Double, at: Double) {
        begin(dt, at)
        val k = floor((at + 20) / EVERY).toInt()
        if (k != n) { n = k; spots = find(k); out = 0.0 }
        val p = spots
        cast.forEach { it.shown = p != null }
        if (p == null) { busy = false; return }
        // Looks at the flock for a moment, then at whoever is riding by.
        val looks = time % 8.0 > 5.2
        watch = ease(watch, if (looks) 1.0 else 0.0, dt, 5.0); out = ease(out, if (looks) 0.0 else 1.0, dt, if (looks) 9.0 else 4.0)
        val side = if (p[0][1] > 0) 1 else -1
        dog.s = p[0][0]; dog.off = p[0][1]; dog.sit = 1.0; dog.wag = 1 - watch
        val rider = towards(dog.s, dog.off, at, 0.0).coerceIn(-1.5, 1.5); val flock = side * 2.5
        dog.turn = rider + (flock - rider) * soft(watch); dog.look = 0.15 * sin(time * 1.3); dog.pose(time)
        sheep.forEachIndexed { i, b ->
            val q = p[i + 1]; b.s = q[0]; b.off = q[1]; val still = -side * (0.5 + 0.5 * i)
            val party = soft(out * 1.2 - 0.04 * i)
            when (i % 3) {
                // Dancing on the hind legs, bouncing on the spot, and running rings after its own tail.
                0 -> { b.rear = party; b.up = 0.0; b.turn = still + party * (0.7 * sin(time * 2.6 + i) - still - side * 0.5) }
                1 -> { b.up = party * 0.62 * abs(sin(time * 4.6 + i)); b.stretch = 0.35 * party * abs(sin(time * 4.6 + i)); b.turn = still }
                else -> { val a = time * 3.0; b.go = 0.9 * party; b.phase += dt * 13 * party; b.s += 0.55 * party * sin(a); b.off += 0.55 * party * kotlin.math.cos(a); b.turn = still + party * (((a - PI / 2 + PI) % (2 * PI)) - PI - still) }
            }
            b.graze = (1 - party) * (0.85 + 0.15 * sin(time * 3 + i)); b.look = (1 - party) * 0.2 * sin(time * 0.9 + i * 2)
            b.pose(time)
        }
        busy = p[0][0] - at in -6.0..60.0
    }
    private fun soft(v: Double) = Rig.soft(v)
    companion object { const val EVERY = 170.0 }
}

/** A clearing where a boy and a big easygoing bear dance, while a black panther sits by and pretends not to know them. */
internal class Camp(land: World, luck: Luck) : Scene(land, luck) {
    val bear = Scamp(Who.BEAR, 1.9); val boy = Scamp(Who.BOY, 1.45); val panther = Beast(Breed.PANTHER, 1.7)
    override val cast = listOf(bear, boy, panther)
    private var hello = 0.0
    override fun again() {}

    /** Middle of the [n]th clearing, and which side it is on. */
    fun find(n: Int): Pair<Double, Int> { val stretch = n * 9 + 4; return stretch * World.STRETCH + 10.0 to (if (stretch % 2 == 0) 1 else -1) }

    override fun step(dt: Double, at: Double) {
        begin(dt, at)
        val k = floor((at + 8) / EVERY).toInt(); val (c, side) = find(k)
        fun face(r: Rig, s: Double, off: Double, side2: Double) { r.s = s; r.off = off + side2; r.turn = towards(r.s, r.off, at, 0.0).coerceIn(-1.7, 1.7); r.shown = true }
        val g = c - at; val beat = time * 2.6
        hello = ease(hello, if (g in 3.0..20.0 && waves(k)) 1.0 else 0.0, dt, 5.0)
        // Side to side together, in time.
        face(bear, c + 0.4, side * 7.6, 0.30 * sin(beat)); face(boy, c - 0.4, side * 4.7, 0.30 * sin(beat)); face(panther, c + 4.6, side * 5.9, 0.0)
        // With each other, not for the rider.
        bear.turn = towards(bear.s, bear.off, boy.s, boy.off) * 0.75; boy.turn = Rig.mix(towards(boy.s, boy.off, bear.s, bear.off) * 0.75, boy.turn, hello)
        panther.turn = towards(panther.s, panther.off, c, side * 6.0)
        bear.dance = 1.0; boy.dance = 1 - hello; boy.wave = hello
        bear.turn += 0.35 * sin(beat); boy.turn += 0.35 * sin(beat) * (1 - hello)
        // He watches the two of them, and every so often shakes his head.
        val tut = Rig.soft(3 * sin(time * 0.7) - 2); panther.sit = 1.0; panther.look = 0.22 * tut * sin(time * 9); panther.nod = 0.12 * tut
        cast.forEach { if (it is Scamp) it.pose(time) else panther.pose(time) }
        busy = g in -6.0..60.0
    }
    companion object { const val EVERY = 9.0 * World.STRETCH }
}

/** A tall broken trunk with moss on top. */
internal class Trunk(size: Double) : Rig(1, size) {
    init { joint(0, -1, 0.0, 0.0, 0.0) }
    override fun shape(): java.nio.ByteBuffer = object : Body() { init {
        val bark = 0x7A5A40
        tube(0, bark, Ring(-0.3, 0.62, 0.62), Ring(0.10, 0.44, 0.44), Ring(0.5, 0.34, 0.35), Ring(1.4, 0.31, 0.30), Ring(TALL, 0.33, 0.33), n = 12)
        tube(0, 0x6CA043, Ring(TALL - 0.22, 0.36, 0.36, jag = 0.12), Ring(TALL - 0.02, 0.36, 0.36), Ring(TALL, 0.002, 0.002), n = 12)
        for ((a, y) in listOf(0.7 to 0.9, 3.4 to 1.5)) tube(0, bark, Ring(y, 0.10, 0.10, 0.28 * sin(a), 0.28 * kotlin.math.cos(a)), Ring(y + 0.22, 0.05, 0.05, 0.52 * sin(a), 0.52 * kotlin.math.cos(a)), Ring(y + 0.30, 0.002, 0.002, 0.60 * sin(a), 0.60 * kotlin.math.cos(a)), n = 7)
        for (k in 0..4) egg(0, 0x5E4430, 0.42 * sin(k * 1.257), 0.06, 0.42 * kotlin.math.cos(k * 1.257), 0.16, 0.14, 0.22, 8)
    } }.done()
    companion object { const val TALL = 2.3 }
}

/** A crew of young dinosaurs in work gear. A hatchling has climbed a broken trunk and can't get down;
 * they come running, the long neck lifts the little one off, and everybody is pleased. */
internal class Rescue(land: World, luck: Luck) : Scene(land, luck) {
    val cub = Scamp(Who.CUB, 1.5); val rex = Scamp(Who.REX, 1.55); val horned = Beast(Breed.HORNED, 1.75); val tall = Beast(Breed.LONG_NECK, 2.2)
    private val trunk = Trunk(1.0)
    override val cast = listOf(cub, rex, horned, tall, trunk)
    private var n = Int.MIN_VALUE
    /** Seconds since they were called, or less than 0 before that. */
    var since = -1.0; private set
    override fun again() { n = Int.MIN_VALUE }

    /** Middle of the [n]th open spot, and which side it is on: across from the cabin. */
    fun find(n: Int): Pair<Double, Int> { val stretch = n * 9 + 4; return stretch * World.STRETCH + 10.0 to (if (stretch % 2 == 0) -1 else 1) }

    override fun step(dt: Double, at: Double) {
        begin(dt, at)
        val k = floor((at + 12) / EVERY).toInt()
        if (k != n) { n = k; since = -1.0 }
        val (c, side) = find(k); val g = c - at
        // Timed so the little one is down while the rider is still a little way off.
        if (since < 0 && g in 0.0..(16 + 6 * speed).coerceIn(24.0, 58.0)) since = 0.0
        if (since >= 0) since += dt
        val t = since; cast.forEach { it.shown = true }
        trunk.s = c; trunk.off = side * 6.4
        val joy = Rig.soft((t - DOWN - 0.4) / 0.5)
        // They wait further off, and come at a run when the little one calls.
        fun come(r: Rig, s: Double, off: Double, lag: Double, faceS: Double, faceOff: Double): Double {
            val u = Rig.soft((t - lag) / RUN); r.s = s + 2.5 * (1 - u); r.off = side * (off + 8.5 * (1 - u))
            val going = if (t > lag && t < lag + RUN) sin(PI * (t - lag) / RUN) else 0.0
            val there = towards(r.s, r.off, faceS, side * faceOff)
            r.turn = there; return Math.sqrt(going)
        }
        tall.go = come(tall, c + 0.5, 9.7, 0.3, c, 6.4); horned.go = come(horned, c + 3.0, 7.6, 0.0, c - 1.0, 6.2); rex.go = come(rex, c + 1.3, 4.6, 0.15, c - 1.5, 6.0)
        tall.phase += dt * 11 * tall.go; horned.phase += dt * 14 * horned.go; rex.phase += dt * 13 * rex.go; tall.go *= 0.75
        horned.up = 0.30 * joy * abs(sin(time * 5.5)); horned.wag = joy; horned.nod = 0.10 * sin(time * 2.1); rex.dance = joy
        tall.wag = joy
        // Neck up to the top of the trunk, then slowly down to the ground on the near side.
        val reach = Rig.soft((t - RUN - 0.3) / 1.1); val low = Rig.soft((t - ON) / (DOWN - ON)); val back = Rig.soft((t - DOWN - 0.6) / 1.2)
        tall.nod = Rig.mix(Rig.mix(Rig.mix(0.30, 0.98, reach), 1.95, low), 0.35, back); tall.turn += side * 0.62 * low * (1 - 0.6 * back)
        tall.pose(time); horned.pose(time); rex.pose(time)
        // The hatchling: on the trunk, over to the helmet, down with it, and off.
        val top = tall.spot(Beast.TIP, 0.0, 0.205, 0.0)
        val hx = top[0] * kotlin.math.cos(tall.turn) + top[2] * sin(tall.turn); val hz = top[2] * kotlin.math.cos(tall.turn) - top[0] * sin(tall.turn)
        val lift = land.height(tall.s, tall.off) - land.height(trunk.s, trunk.off)
        val perch = doubleArrayOf(c, trunk.off, Trunk.TALL); val head = doubleArrayOf(tall.s - hz, x(tall.s, tall.off) + hx - land.swing(tall.s - hz), top[1] + lift); val ground = doubleArrayOf(c - 1.5, side * 6.2, 0.0)
        val a = ((t - ON + 0.4) / 0.4).coerceIn(0.0, 1.0); val b = ((t - DOWN) / 0.4).coerceIn(0.0, 1.0)
        val p = DoubleArray(3) { i -> if (b > 0) Rig.mix(head[i], ground[i], b) else Rig.mix(perch[i], head[i], a) }
        val hop = 0.35 * (4 * a * (1 - a) + 4 * b * (1 - b)) + (if (t < ON - 0.4) 0.10 * abs(sin(time * 6)) else 0.0) + 0.28 * joy * abs(sin(time * 6.5))
        cub.s = p[0]; cub.off = p[1]; cub.up = p[2] + hop + land.height(trunk.s, trunk.off) * (1 - b) - land.height(cub.s, cub.off) * (1 - b)
        cub.turn = if (joy > 0) towards(cub.s, cub.off, tall.s, tall.off) + 0.8 * sin(time * 3) else towards(cub.s, cub.off, tall.s, tall.off) * 0.6
        cub.look = if (t < 0) 0.7 * sin(time * 1.9) else 0.0; cub.dance = 0.0
        cub.pose(time)
        busy = g in -6.0..60.0
    }
    companion object {
        const val EVERY = 9.0 * World.STRETCH
        /** Seconds the run takes, and when the hatchling is on the helmet and on the ground. */
        const val RUN = 1.9; const val ON = 3.9; const val DOWN = 5.7
    }
}
