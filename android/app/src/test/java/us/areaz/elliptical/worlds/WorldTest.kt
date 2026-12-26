package us.areaz.elliptical.worlds

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import us.areaz.elliptical.storage.Store

class WorldTest {
    @Test fun aStretchIsAlwaysTheSameAndKeepsOffThePath() {
        for (w in World.ALL.filter { !it.place }) {
            // One sheet of flat pictures holds sixteen kinds.
            assertTrue(w.kinds.size <= 16 && w.kinds.distinct().size == w.kinds.size)
            for (n in -1..60) {
                val a = w.things(n)
                assertEquals(a.map { listOf(it.kind, it.s, it.off) }, w.things(n).map { listOf(it.kind, it.s, it.off) })
                for (t in a) {
                    assertTrue(t.kind in w.kinds); assertTrue(abs(t.off) > 1.8); assertTrue(t.s >= n * 20.0 && t.s <= n * 20.0 + 20)
                    if (w.sea) assertTrue(t.off < World.SHORE)
                }
            }
        }
    }

    @Test fun anUnknownNameGivesTheMeadow() {
        assertEquals("meadow", World.of("gone")?.id); assertEquals("snow", World.of("snow")?.id); assertEquals(null, World.of(Store.STILL))
    }

    @Test fun aGateStandsAtEveryLapAndNowhereElse() {
        val all = (0..100).flatMap(World.ALL[0]::gates)
        assertEquals(5, all.size)
        all.forEachIndexed { i, s -> assertEquals((i + 1) * 402.336, s, 0.001) }
        assertTrue((-3..0).flatMap(World.ALL[0]::gates).isEmpty())
    }

    @Test fun thePathItselfIsLevel() { for (s in 0..500) assertEquals(0.0, World.ALL[0].height(s.toDouble(), 1.8), 0.0) }

    @Test fun aModelFacesTheRiderWhenItTakesOver() {
        // Rider straight behind: no turn. Something to the right turns left, towards the path.
        val a = World.ALL[0].facing(200.0, 10.0, 34.0)
        var at = 200.0 - 34
        while (kotlin.math.hypot(200 - at, World.ALL[0].swing(200.0) + 10 - World.ALL[0].swing(at)) > 34) at += 0.25
        val x = World.ALL[0].swing(200.0) + 10 - World.ALL[0].swing(at)
        assertEquals(-x / (200 - at), kotlin.math.tan(a), 0.02)
        assertTrue(World.ALL[0].facing(200.0, 20.0, 34.0) < World.ALL[0].facing(200.0, -20.0, 34.0))
    }

    @Test fun aRealPlaceKnowsItsLap() {
        for (w in World.ALL.filter { it.place }) assertEquals(trail(w).lap, w.lap, 0.001)
    }
}

internal fun trail(w: World) = Trail.read(java.io.File("src/main/assets/trails/${w.id}.trail").readText())
