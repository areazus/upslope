package us.areaz.elliptical.worlds

import org.junit.Assume.assumeTrue
import org.junit.Test

/** Only draws when asked to: SHEETS=/some/folder ./gradlew testDebugUnitTest --tests '*SheetTest*' */
class SheetTest {
    @Test fun shy() {
        assumeTrue(Sheet.on)
        val f = Shy.Fellow(); val sheet = Sheet(4, 2)
        fun pose(t: Double = 0.4) { f.pose(t) }
        pose(); sheet.add(listOf(f), 0.0, 5.9); sheet.add(listOf(f), 0.7, 5.9); f.go = 1.0; f.phase = 0.5; pose(); sheet.add(listOf(f), 1.4, 5.9); f.go = 0.0
        f.cover = 1.0; pose(); sheet.add(listOf(f), 0.0, 5.9); f.cover = 0.0; f.tree = 1.0; pose(); sheet.add(listOf(f), 0.0, 5.9); f.tree = 0.0; f.wave = 1.0; pose(); sheet.add(listOf(f), 0.0, 5.9)
        f.wave = 0.0; pose(); sheet.add(listOf(f), 0.25, 2.3) { doubleArrayOf(0.0, -3.3, 0.0) }; f.cover = 1.0; pose(); sheet.add(listOf(f), 0.25, 2.3) { doubleArrayOf(0.0, -3.3, 0.0) }
        sheet.save("shy")
    }

    @Test fun animals() {
        assumeTrue(Sheet.on)
        val sheet = Sheet(5, Breed.entries.size, 300)
        for (b in Breed.entries) { val a = Beast(b, 1.0, 0xE05A4E)
            a.pose(0.3); sheet.add(listOf(a), 0.7, 1.7); sheet.add(listOf(a), 1.57, 1.7)
            a.go = 1.0; a.phase = 0.8; a.pose(0.3); sheet.add(listOf(a), 1.2, 1.7); a.go = 0.0
            if (b == Breed.SHEEP) { a.graze = 1.0; a.pose(0.3); sheet.add(listOf(a), 1.2, 1.7); a.graze = 0.0; a.rear = 1.0 } else { a.sit = 1.0; a.pose(0.3); sheet.add(listOf(a), 0.6, 1.7); a.sit = 0.0; a.stretch = 1.0 }
            a.pose(0.3); sheet.add(listOf(a), 0.9, 1.7) }
        sheet.save("beasts")
        val two = Sheet(5, Who.entries.size + 1, 300)
        for (w in Who.entries) { val a = Scamp(w, if (w == Who.BEAR) 0.75 else 1.0)
            a.pose(0.3); two.add(listOf(a), 0.0, 1.5); two.add(listOf(a), 0.8, 1.5); a.go = 1.0; a.phase = 0.6; a.pose(0.3); two.add(listOf(a), 1.2, 1.5); a.go = 0.0; a.wave = 1.0; a.pose(0.3); two.add(listOf(a), 0.2, 1.5); a.wave = 0.0; a.dance = 1.0; a.pose(0.25); two.add(listOf(a), 0.3, 1.5) }
        val b = Bird(1.0); b.pose(0.3); two.add(listOf(b), 0.7, 1.3); b.go = 1.0; b.phase = 0.7; b.pose(0.3); two.add(listOf(b), 1.4, 1.3)
        val c = Snake(1.0); c.pose(0.3); two.add(listOf(c), 0.7, 1.7); two.add(listOf(c), 1.4, 1.7)
        two.save("scamps")
    }

    @Test fun scenes() {
        assumeTrue(Sheet.on)
        val sheet = Sheet(4, 4, 380)
        fun show(w: World, c: Scene, s: Double, at: Double, off: Double, tall: Double) = sheet.add(c.cast.filter { it.shown }, 0.0, tall) { r -> doubleArrayOf(w.swing(r.s) + r.off - w.swing(s) - off, r.up + w.height(r.s, r.off), at - r.s + (s - at)) }
        for (id in listOf("desert", "beach")) { val w = World.of(id)!!; val c = Chase(w, never); val way = (0..40).firstNotNullOf { c.find(it) }; var at = way.cross - 60; val t1 = way.stop / Chase.FAST; var last = -1.0
            for (t in listOf(t1 - 2.2, t1 + 0.7, t1 + 1.35, t1 + 1.9)) { while (c.since < t) { at += 3.4 * 0.04; c.step(0.04, at) }; val a = c.cast[0]; show(w, c, a.s, at, a.off, 6.0) } }
        run { val w = World.of("meadow")!!; val c = Flock(w, never); val p = (0..40).firstNotNullOf { c.find(it) }; var t = 0.0
            for (u in listOf(3.0, 4.0, 5.4, 7.0)) { while (t < u) { t += 0.04; c.step(0.04, p[0][0] - 14) }; show(w, c, p[0][0] + 5, p[0][0] - 14, p[0][1] * 1.3, 11.0) } }
        run { val w = World.of("jungle")!!; val c = Camp(w, never); val (m, side) = c.find(0); var t = 0.0
            for ((u, g) in listOf(1.0 to 25.0, 1.6 to 25.0, 2.5 to 25.0, 4.0 to 12.0)) { while (t < u) { t += 0.04; c.step(0.04, m - g) }; show(w, c, m, m - g, side * 5.5, 5.5) } }
        sheet.save("scenes")
    }

    @Test fun rescue() {
        assumeTrue(Sheet.on)
        val w = World.of("forest")!!; val c = Rescue(w, never); val (m, side) = c.find(0); val sheet = Sheet(4, 2, 480); var at = m - 41.0
        for (t in listOf(0.0, 1.2, 3.0, 3.75, 4.6, 5.5, 5.95, 7.5)) { do { at += 3.4 * 0.04; c.step(0.04, at) } while (c.since < t)
            sheet.add(c.cast, 0.0, 9.0) { r -> doubleArrayOf(w.swing(r.s) + r.off - w.swing(m) - side * 8.5, r.up + w.height(r.s, r.off), m - r.s) } }
        sheet.save("rescue")
        // And from the path, straight at the side of the trail.
        val b = Rescue(w, never); val two = Sheet(4, 2, 480); at = m - 41.0
        for (t in listOf(0.0, 1.2, 3.0, 3.75, 4.6, 5.5, 5.95, 7.5)) { do { at += 3.4 * 0.04; b.step(0.04, at) } while (b.since < t)
            two.add(b.cast, side * Math.PI / 2, 9.0) { r -> doubleArrayOf(w.swing(r.s) + r.off - w.swing(m) - side * 8.5, r.up + w.height(r.s, r.off), m - r.s) } }
        two.save("rescue-path")
    }
}
