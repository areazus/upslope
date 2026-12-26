package us.areaz.elliptical.worlds

import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertTrue
import org.junit.Test

class SceneTest {
    private fun whole(r: Rig) {
        val b = r.shape()
        assertTrue("${b.limit() / 60} triangles", b.limit() % 60 == 0 && b.limit() / 60 in 200..6000)
        for (i in 0 until b.limit() / 20) assertTrue(b.get(i * 20 + 15).toInt() in 0 until r.parts)
    }

    @Test fun theShyOneHidesAndLooksOut() {
        val w = World.of("snow")!!; val scene = Shy(w, never); spots("bigfoot") { scene.hiding(it)?.s }; whole(scene.fellow)
        // A tree for him nearly every time.
        assertTrue((0..40).count { scene.hiding(it) != null } > 32)
        val things = HashMap<Int, List<Thing>>(); var at = 0.0; val tricks = HashSet<Shy.Trick>(); var seen = 0; var hidden = 0
        repeat(40_000) {
            at += 3.4 * 0.04; scene.step(0.04, at)
            val f = scene.fellow; val t = scene.tree
            if (!f.shown || t == null) return@repeat
            val g = t.s - at
            // Beyond the fence, and never in the way.
            assertTrue("${f.off}", abs(f.off) > 4.6)
            if (g in 11.0..30.0) {
                tricks += scene.trick; assertTrue("out ${scene.out}", scene.out > 0.9)
                assertTrue(!scene.blocks(t, at, f.s, f.off, Scene.wide(t) * 0.9)); seen++
            }
            if (g > 50 || g < 5) { assertTrue("hidden $g ${scene.out}", scene.blocks(t, at, f.s, f.off, Scene.wide(t) * 0.5)); hidden++ }
            assertTrue(f.sole(Shy.THIGH_L + 1) > -0.01 && f.sole(Shy.THIGH_R + 1) > -0.01)
        }
        assertTrue("$seen $hidden $tricks", seen > 1000 && hidden > 1000 && tricks == setOf(Shy.Trick.COVER, Shy.Trick.TREE))
    }

    @Test fun somebodyWavesOnAboutOneRideInFifteenAndOnlyOnce() {
        val makes = listOf<(Luck) -> Scene>({ Shy(World.of("snow")!!, it) }, { Chase(World.of("desert")!!, it) }, { Chase(World.of("beach")!!, it) }, { Camp(World.of("jungle")!!, it) })
        for (make in makes) {
            var ride = 1_790_000_000_000; val luck = Luck { ride }; var scene = make(luck); var rides = 0; val each = ArrayList<Int>()
            fun hand() = scene.cast.any { it.shown && (it is Scamp && it.wave > 0.5 || it is Shy.Fellow && it.wave > 0.5) }
            // Sometimes the rider leaves for a show and comes back, and the world is made anew.
            repeat(150) { ride += 1_234_567; var at = 0.0; var up = false; var times = 0
                while (at < 700) { at += 0.17; if (rides % 2 == 0 && at in 350.0..350.17) scene = make(luck); scene.step(0.05, at); val h = hand(); if (h && !up) times++; up = h }
                rides++; each += times }
            assertTrue("$each", each.all { it <= 1 }); assertTrue("${each.sum()} of $rides", each.sum() in 3..20)
        }
    }

    /** Lists where to look for them on the machine. */
    private fun spots(name: String, at: (Int) -> Double?) { System.getenv("SHEETS")?.let { java.io.File(it, "$name.txt").writeText((0..12).map(at).joinToString(" ") { s -> s?.toInt().toString() }) } }

    /** Rides through [metres] at a steady speed and looks at everybody all the time. */
    private fun ride(w: World, scene: Scene, speed: Double, metres: Double, look: (Double) -> Unit = {}) {
        var at = 0.0; val dt = 0.04
        while (at < metres) {
            at += speed * dt; scene.step(dt, at); look(at)
            for (r in scene.cast) if (r.shown) {
                assertTrue(r.bones.all { it.isFinite() } && r.turn.isFinite())
                val g = r.s - at
                // Nobody is ever where the rider is, or about to be.
                if (g in -2.0..4.5) assertTrue("${w.id} at $at, $speed m/s: ${r.off}", abs(r.off) > 2.3)
                if (w.sea) assertTrue(r.off < World.SHORE - 4)
                if (r is Beast) for (i in listOf(5, 7)) assertTrue(r.sole(i) > -0.02)
            }
        }
    }

    @Test fun theChaseCrossesWellAheadAndTheRunnerGetsAway() {
        for (id in listOf("desert", "beach")) {
            val w = World.of(id)!!; val scene = Chase(w, never); scene.cast.forEach(::whole)
            spots(id) { scene.find(it)?.cross }
            val found = (0..40).count { scene.find(it) != null }; assertTrue("$id $found", found > 28)
            for (speed in listOf(1.0, 2.5, 3.4, 5.0, 6.5)) { var seen = 0
                val c = Chase(w, never)
                ride(w, c, speed, 1500.0) { val a = c.cast[0]; for (b in c.cast.drop(1)) if (a.shown && b.shown) { seen++; assertTrue("caught ${hypot(a.s - b.s, a.off - b.off)} at ${c.since}", hypot(a.s - b.s, a.off - b.off) > 0.9) }
                    // Nor do those behind him run through each other.
                    val h = c.cast.drop(1).filter { it.shown }; for (i in h.indices) for (j in 0 until i) assertTrue("${hypot(h[i].s - h[j].s, h[i].off - h[j].off)}", hypot(h[i].s - h[j].s, h[i].off - h[j].off) > 1.0) }
                assertTrue("$id $speed $seen", seen > 200)
            }
            // The rider stops dead just as they set off: they still run on, and then it is quiet.
            val c = Chase(w, never); val cross = (0..40).firstNotNullOf { c.find(it) }.cross; var at = cross - 60
            while (c.since < 0) { at += 0.1; c.step(0.04, at) }
            repeat(450) { c.step(0.04, at) }; assertTrue(!c.busy)
        }
    }

    @Test fun theFlockBehavesOnlyWhileTheDogLooks() {
        val w = World.of("meadow")!!; val scene = Flock(w, never); scene.cast.forEach(::whole); spots("flock") { scene.find(it)?.get(0)?.get(0) }
        assertTrue("${(0..40).count { scene.find(it) != null }}", (0..40).count { scene.find(it) != null } > 32)
        var good = 0; var party = 0
        ride(w, scene, 3.4, 2000.0) { val p = scene.sheep[0]; if (p.shown) { if (p.graze > 0.8) good++; if (p.rear > 0.9) party++
            // Beyond the fence, all of them.
            scene.cast.forEach { assertTrue(abs(it.off) > 4.4) } } }
        assertTrue("$good $party", good > 1000 && party > 1000)
    }

    @Test fun theJungleHasRoomToDance() {
        val w = World.of("jungle")!!; val scene = Camp(w, never); scene.cast.forEach(::whole); spots("jungle") { scene.find(it).first }
        for (n in 0..20) { val (c, side) = scene.find(n)
            val near = (n * 9 + 3..n * 9 + 5).flatMap(w::things).filter { Scene.wide(it) > 0 && it.off * side > 0 }
            for ((s, off) in listOf(c + 0.4 to 7.6, c - 0.4 to 4.7, c + 4.6 to 5.9)) assertTrue(near.all { hypot(it.s - s, abs(it.off) - off) > Scene.wide(it) + 0.5 }) }
        for (speed in listOf(1.0, 3.4, 6.5)) ride(w, Camp(w, never), speed, 800.0)
    }

    @Test fun theHatchlingIsLiftedDownWhileTheRiderWatches() {
        val w = World.of("forest")!!; val scene = Rescue(w, never); scene.cast.filter { it !is Trunk }.forEach(::whole); spots("forest") { scene.find(it).first }
        for (n in 0..20) { val (c, side) = scene.find(n)
            val near = (n * 9 + 3..n * 9 + 5).flatMap(w::things).filter { Scene.wide(it) > 0 && it.off * side > 0 }
            val stands = listOf(c to 6.4, c - 1.5 to 6.2, c + 0.5 to 9.7, c + 3.0 to 7.6, c + 1.3 to 4.6)
            // Where they end up, where they wait, and the ground they run over.
            for ((s, off) in stands + stands.drop(2).flatMap { p -> (1..8).map { p.first + 2.5 * it / 8 to p.second + 8.5 * it / 8 } }) assertTrue(near.all { hypot(it.s - s, abs(it.off) - off) > Scene.wide(it) + 0.6 }) }
        for (speed in listOf(1.0, 3.4, 5.0, 6.5)) {
            val c = Rescue(w, never); var before: DoubleArray? = null; var down = 0; var last = -1.0
            ride(w, c, speed, 900.0) { at -> val b = c.cub; val now = doubleArrayOf(b.s, b.off, b.up + w.height(b.s, b.off))
                // Never jumps from one place to another.
                before?.let { if (c.since > last && last >= 0) assertTrue("${c.since}", hypot(hypot(now[0] - it[0], now[1] - it[1]), now[2] - it[2]) < 0.75) }
                before = now; last = c.since
                if (c.since > Rescue.DOWN + 0.5) { assertTrue("${b.up}", b.up in -0.05..0.4); if (c.find(((at + 12) / Rescue.EVERY).toInt()).first - at > 4) down++ } }
            // Safely down before the rider has gone by, unless they are sprinting.
            if (speed < 5.0) assertTrue("$speed $down", down > 20)
        }
    }

    /** From the ground to the highest point. */
    private fun tall(r: Rig): Double { val b = r.shape(); return (0 until b.limit() / 20).maxOf { r.spot(b.get(it * 20 + 15).toInt(), b.getFloat(it * 20).toDouble(), b.getFloat(it * 20 + 4).toDouble(), b.getFloat(it * 20 + 8).toDouble())[1] } }

    @Test fun everybodyIsTheRightSizeNextToTheOthers() {
        fun met(scene: Scene, at: Double): List<Rig> { scene.step(0.04, at - 0.1); repeat(200) { scene.step(0.04, at) }; return scene.cast }
        for ((id, most) in listOf("desert" to 0.62, "beach" to 0.45)) { val c = Chase(World.of(id)!!, never); val x = c.find(0)!!.cross; c.step(0.04, x - 60); repeat(100) { c.step(0.04, x - 35) }
            val k = tall(c.cast[0]) / tall(c.cast[1]); assertTrue("$id $k", k in 0.25..most) }
        val f = Flock(World.of("meadow")!!, never); met(f, 60.0); f.sheep[0].graze = 0.0; f.sheep[0].rear = 0.0; f.sheep[0].pose(0.0); f.dog.sit = 0.0; f.dog.pose(0.0); assertTrue("${tall(f.dog)} ${tall(f.sheep[0])}", tall(f.dog) < tall(f.sheep[0]))
        val j = Camp(World.of("jungle")!!, never); met(j, 70.0); assertTrue(tall(j.bear) > tall(j.boy) * 1.3)
        val r = Rescue(World.of("forest")!!, never); val c = r.find(0).first; r.step(0.04, c - 10); repeat(300) { r.step(0.04, c - 10) }
        val sizes = listOf(r.cub, r.horned, r.rex, r.tall).map(::tall); assertTrue("$sizes", sizes[0] < sizes[1] * 0.75 && sizes[0] < sizes[2] * 0.75 && sizes[3] > sizes[1] * 1.5 && sizes[3] > sizes[2] * 1.4)
    }
}

/** A ride on which nobody waves. */
internal val never = Luck { (1L..99L).first { kotlin.random.Random(it).nextInt(15) != 0 } }
