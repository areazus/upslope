package us.areaz.elliptical.worlds

import android.content.res.AssetManager
import android.opengl.GLES20.*
import android.os.SystemClock
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.hypot
import us.areaz.elliptical.TAG
import us.areaz.elliptical.worlds.Shaders.AIR
import us.areaz.elliptical.worlds.Shaders.GRAIN
import us.areaz.elliptical.worlds.Shaders.HAZE

/** A loop around a real place. The ground, the buildings and the far trees are made once and stay on the graphics side. */
internal class PlaceRenderer(assets: AssetManager, land: World, ready: () -> Unit, failed: (String) -> Unit) : WorldRenderer(assets, land, ready, failed) {
    @Volatile var trail: Trail? = null; private set

    private var blocks = emptyList<Scenery.Block>(); private var solidBlocks = emptyList<Scenery.Block>()
    private var trees = emptyList<Scenery.Tree>()
    /** How each tree near the rider is turned, NaN for the others. */
    private var turns = FloatArray(0)
    private var ground = 0; private var walls = 0; private var wallCount = 0; private var solids = 0; private var flat = 0
    private var bars = 0; private var barCount = 0; private var shade = 0; private var iron = 0; private var leaves = 0
    private var wall = 0
    private var level = 0.0
    /** Two people out for a walk. They go on from where they were when the picture is made again. */
    private var stroll: Stroll? = null

    override fun prepare() {
        val began = SystemClock.elapsedRealtime()
        val t = trail ?: Trail.read(assets.open("trails/${land.id}.trail").use { it.readBytes().decodeToString() })
        val s = Scenery(t, land)
        level = t.at(0.0).up
        blocks = s.blocks
        ground = buffer(GL_ARRAY_BUFFER, s.ground)
        walls = buffer(GL_ARRAY_BUFFER, s.walls); wallCount = s.walls.limit() / 28
        solids = buffer(GL_ARRAY_BUFFER, s.solids); solidBlocks = s.solidBlocks
        trees = s.trees { models.getValue(it).tall }
        bars = buffer(GL_ARRAY_BUFFER, s.bars); barCount = s.bars.limit() / 20
        shade = buffer(GL_ARRAY_BUFFER, s.shade(trees) { models.getValue(it).wide })
        turns = FloatArray(trees.size) { Float.NaN }
        val c = ByteBuffer.allocateDirect(trees.size * 6 * 32).order(ByteOrder.nativeOrder())
        for (o in trees) card(c, o.kind, o.view, o.size, o.x, o.y, o.z, NEAR)
        c.flip()
        flat = buffer(GL_ARRAY_BUFFER, c)
        wall = program(WALL_V, WALL_F); iron = program(IRON_V, IRON_F); leaves = program(LEAVES_V, LEAVES_F)
        val walk = stroll ?: Stroll(t).also { stroll = it; Log.i(TAG, "walkers start at %.0f m".format(it.s)) }
        cast(walk.both)
        trail = t
        Log.i(TAG, "${land.id}: ${s.ground.limit() / 48} triangles of ground, ${wallCount / 3} of walls, ${s.solids.limit() / 48} of other things, in ${SystemClock.elapsedRealtime() - began} ms")
    }

    override fun draw() {
        val t = trail ?: return
        val tilt = grade * TILT
        val here = t.at(at); val there = t.at(at + AHEAD)
        val walk = stroll ?: return
        walk.step(passed, at); alive = walk.close(at)
        // Moves over a little for the people coming the other way.
        val room = walk.room(at)
        val x = here.x - kotlin.math.cos(here.heading) * room; val y = here.up - level; val z = -(here.y + kotlin.math.sin(here.heading) * room)
        // Looks at a place further along, so corners are taken gently.
        val far = hypot(there.x - x, -there.y - z)
        val dx = (there.x - x) / far; val dz = (-there.y - z) / far
        glClearColor((land.air shr 16 and 255) / 255f, (land.air shr 8 and 255) / 255f, (land.air and 255) / 255f, 1f)
        look(dx, dz, AHEAD, there.up - here.up)
        count()
        fun place(p: Int) = glUniform3f(loc(p, "at"), -x.toFloat(), -y.toFloat(), -z.toFloat())
        fun solid(buffer: Int) {
            glBindBuffer(GL_ARRAY_BUFFER, buffer)
            attribute(0, 3, GL_FLOAT, false, 16, 0); attribute(1, 4, GL_UNSIGNED_BYTE, true, 16, 12)
        }

        fun seen(all: List<Scenery.Block>, far: Double) {
            for (b in all) {
                val bx = b.x - x; val bz = b.z - z
                // Things can stick out of their square a little.
                if (hypot(bx, bz) > far + BLOCK || !facing(bx, bz, dx, dz, BLOCK + 3)) continue
                glDrawArrays(GL_TRIANGLES, b.from, b.count); counted(b.count / 3)
            }
        }
        glUseProgram(solid)
        common(solid, tilt); place(solid); bind(noise)
        solid(solids)
        // Small things are lost in the haze well before the ground is.
        seen(solidBlocks, 65.0)
        glDisableVertexAttribArray(1)

        fun near(p: Stroll.Person) = hypot(p.x - x, -p.y - z).let { it < 80 } && facing(p.x - x, -p.y - z, dx, dz, 1.0)
        fun up(p: Stroll.Person) = (t.height(p.x, p.y) - level - y).toFloat()
        bodies(walk.both.filter(::near), tilt) { p -> stand((p.x - x).toFloat(), up(p), (-p.y - z).toFloat()) }

        glUseProgram(iron)
        common(iron, tilt); place(iron); colour(iron, "paint", land.fence ?: 0)
        glBindBuffer(GL_ARRAY_BUFFER, bars)
        attribute(0, 3, GL_FLOAT, false, 20, 0); attribute(2, 2, GL_FLOAT, false, 20, 12)
        glDrawArrays(GL_TRIANGLES, 0, barCount); counted(barCount / 3)

        glUseProgram(wall)
        common(wall, tilt); place(wall)
        glEnable(GL_CULL_FACE)
        glBindBuffer(GL_ARRAY_BUFFER, walls)
        attribute(0, 3, GL_FLOAT, false, 28, 0); attribute(1, 4, GL_UNSIGNED_BYTE, true, 28, 12); attribute(2, 3, GL_FLOAT, false, 28, 16)
        glDrawArrays(GL_TRIANGLES, 0, wallCount); counted(wallCount / 3)
        glDisable(GL_CULL_FACE)

        glUseProgram(mesh)
        common(mesh, tilt)
        for ((i, o) in trees.withIndex()) {
            val ox = o.x - x; val oz = o.z - z
            if (abs(ox) >= NEAR || abs(oz) >= NEAR || hypot(ox, oz) >= NEAR) { turns[i] = Float.NaN; continue }
            // Turned to match its flat picture at the moment it takes over from it, and then left alone.
            if (turns[i].isNaN()) turns[i] = (atan2(-ox, -oz) + o.view * Math.PI / 2).toFloat()
            if (!facing(ox, oz, dx, dz, models.getValue(o.kind).wide / 2.0 * o.size)) continue
            model(o.kind, ox, o.y - y, oz, turns[i], o.size, o.view, hypot(ox, oz) / NEAR)
        }
        glDisableVertexAttribArray(1)

        glUseProgram(card)
        common(card, tilt); place(card); bind(atlas)
        glUniform3f(loc(card, "right"), view[0], view[4], view[8])
        cards(flat, trees.size * 6); counted(trees.size * 2)
        glDisableVertexAttribArray(3); glDisableVertexAttribArray(2)
        skyAbove((there.up - here.up - 0.6) / AHEAD + tilt * 0.75)

        // The ground goes last, only where nothing stands in front, and in layers, each simply over the one before:
        // they are too close together to sort by depth.
        glDepthMask(false); glDepthFunc(GL_LEQUAL)
        glUseProgram(solid)
        common(solid, tilt); place(solid); bind(noise)
        solid(ground)
        seen(blocks, SEEN)
        glDisableVertexAttribArray(1)
        // Leaf shade over all of it.
        glUseProgram(leaves)
        common(leaves, tilt); place(leaves)
        glEnable(GL_BLEND); glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
        glBindBuffer(GL_ARRAY_BUFFER, shade)
        attribute(0, 3, GL_FLOAT, false, 20, 0); glDisableVertexAttribArray(1); attribute(2, 2, GL_FLOAT, false, 20, 12)
        glDrawArrays(GL_TRIANGLES, 0, trees.size * 6); counted(trees.size * 2)
        glDisableVertexAttribArray(2)
        shadows(walk.both.filter(::near), tilt) { p -> stand((p.x - x).toFloat(), up(p), (-p.y - z).toFloat()) }
        glDisable(GL_BLEND)

        glDepthFunc(GL_LESS); glDepthMask(true)
    }

    /** Whether something [r] metres around x, z can be on screen, looking along dx, dz. */
    private fun facing(x: Double, z: Double, dx: Double, dz: Double, r: Double): Boolean {
        val ahead = x * dx + z * dz; val side = abs(x * dz - z * dx)
        return ahead > -r && side < ahead * 1.12 + r * 1.6
    }

    private companion object {
        /** Closer than this a tree is a model, further off a flat picture. */
        const val NEAR = 20f
        const val AHEAD = 13.0
        /** Where the haze is complete. */
        const val SEEN = 115.0
        /** From the middle of a block of ground to its corner. */
        const val BLOCK = 36.0

        /** Bars 13 cm apart between two rails. Too far off to tell them apart, an even scatter as dense as they are. */
        const val IRON_V = """precision highp float; attribute vec3 a; attribute vec2 c; uniform vec3 at; varying highp vec2 q; varying float far; $HAZE
            void main() { q = c; vec3 p = a + at; far = smoothstep(7.0, 16.0, length(p.xz)); gl_Position = seen(p); }"""
        const val IRON_F = """precision highp float; varying highp vec2 q; varying float far; varying float haze; uniform vec3 paint; $AIR $GRAIN
            void main() { float rail = step(abs(q.y - 0.10), 0.022) + step(abs(q.y - 1.12), 0.022);
                float bar = step(abs(fract(q.x / 0.13) - 0.5), 0.10); float some = step(grain(), 0.26);
                if (rail < 0.5 && mix(bar, some, step(0.5, far + (grain() - 0.5) * 0.9)) < 0.5) discard;
                gl_FragColor = vec4(mix(paint, air, haze), 1.0); }"""
        /** Shade with bright spots where the sun comes through. */
        const val LEAVES_V = """precision highp float; attribute vec3 a; attribute vec2 c; uniform vec3 at; varying vec2 q; varying highp vec2 spot; $HAZE
            void main() { q = c; spot = a.xz * 0.11; gl_Position = seen(a + at); }"""
        const val LEAVES_F = """precision mediump float; varying vec2 q; varying highp vec2 spot; varying float haze; uniform sampler2D noise;
            void main() { float n = texture2D(noise, spot).r * 0.6 + texture2D(noise, spot * 3.1).r * 0.4;
                float k = (1.0 - smoothstep(0.45, 1.0, length(q))) * smoothstep(0.62, 0.46, n);
                gl_FragColor = vec4(0.10, 0.13, 0.20, 0.40 * k * (1.0 - haze)); }"""

        const val WALL_V = """precision highp float; attribute vec3 a; attribute vec4 b; attribute vec3 c; uniform vec3 at; varying vec3 colour; varying highp vec3 pane; $HAZE
            void main() { colour = b.rgb; pane = c; gl_Position = seen(a + at); }"""
        /** Brick, sash windows by the floor with a pale sill, a front door, a darker foot and a cornice. */
        const val WALL_F = """precision highp float; varying vec3 colour; varying highp vec3 pane; varying float haze; $AIR
            float any(vec2 v) { return fract(sin(dot(v, vec2(12.99, 78.23))) * 437.5); }
            void main() { vec2 f = fract(pane.xy); vec2 n = floor(pane.xy); vec3 c = colour; float close = 1.0 - smoothstep(0.0, 0.02, haze);
                float high = floor(pane.z + 0.01);
                if (high > 0.5) {
                    vec2 b = pane.xy * vec2(9.0, 30.0); b.x += 0.5 * mod(floor(b.y), 2.0);
                    c *= 1.0 + close * (any(floor(b)) - 0.5) * 0.22; c *= 0.94 + 0.10 * any(n + 3.0);
                    vec2 d = abs(f - vec2(0.5, 0.54)); float r = any(n);
                    float door = step(0.1, pane.z - high) * step(mod(n.x + 0.5, 9.0), 1.0) * step(pane.y, 1.0);
                    float glass = step(d.x, 0.17) * step(d.y, 0.24); float frame = step(d.x, 0.20) * step(d.y, 0.27);
                    float sill = step(d.x, 0.25) * step(abs(f.y - 0.24), 0.028) + step(d.x, 0.23) * step(abs(f.y - 0.845), 0.03);
                    vec3 pale = vec3(0.86, 0.84, 0.79);
                    vec3 inside = mix(vec3(0.13, 0.16, 0.19), vec3(0.42, 0.50, 0.57), clamp(f.y * 0.7 + r * 0.5 - 0.25, 0.0, 1.0));
                    // A blind half down here and there.
                    inside = mix(inside, vec3(0.78, 0.76, 0.70), step(0.62, r) * step(0.95 - r * 0.4, f.y) * 0.8);
                    inside = mix(inside, pale, step(abs(f.y - 0.54), 0.012));
                    vec3 w = mix(mix(c, pale, clamp(sill, 0.0, 1.0)), mix(pale, inside, glass), frame);
                    float dx = abs(f.x - 0.5);
                    vec3 e = mix(c, pale, step(dx, 0.29) * step(f.y, 0.92)); e = mix(e, vec3(0.27, 0.13, 0.10), step(dx, 0.23) * step(f.y, 0.84));
                    // Glass in the upper half, and a gap between two leaves.
                    e = mix(e, vec3(0.45, 0.53, 0.58), step(abs(dx - 0.115), 0.07) * step(abs(f.y - 0.60), 0.16)); e = mix(e, vec3(0.10), step(dx, 0.012) * step(f.y, 0.84));
                    c = mix(w, e, door);
                    float eaves = step(high - 0.12, pane.y); c = mix(c, pale * 0.95, eaves); c *= 1.0 - 0.25 * step(high - 0.16, pane.y) * (1.0 - eaves);
                    c *= 1.0 - 0.18 * step(pane.y, 0.12);
                }
                gl_FragColor = vec4(mix(c, air, haze), 1.0); }"""
    }
}
