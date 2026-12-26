package us.areaz.elliptical.worlds

import android.content.res.AssetManager
import android.graphics.BitmapFactory
import android.opengl.GLES20.*
import android.opengl.GLES30
import android.opengl.GLSurfaceView
import android.opengl.GLUtils
import android.opengl.Matrix
import android.os.SystemClock
import android.util.Log
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.random.Random
import us.areaz.elliptical.TAG
import us.areaz.elliptical.worlds.Shaders.BLOT_F
import us.areaz.elliptical.worlds.Shaders.BLOT_V
import us.areaz.elliptical.worlds.Shaders.BODY_F
import us.areaz.elliptical.worlds.Shaders.BODY_V
import us.areaz.elliptical.worlds.Shaders.CARD_F
import us.areaz.elliptical.worlds.Shaders.CARD_V
import us.areaz.elliptical.worlds.Shaders.MESH_F
import us.areaz.elliptical.worlds.Shaders.MESH_V
import us.areaz.elliptical.worlds.Shaders.SKY_F
import us.areaz.elliptical.worlds.Shaders.SKY_V
import us.areaz.elliptical.worlds.Shaders.SOLID_F
import us.areaz.elliptical.worlds.Shaders.SOLID_V

/** What every world shares: the models and their flat pictures, the sky, and moving at the rider's speed. */
internal abstract class WorldRenderer(protected val assets: AssetManager, protected val land: World, private val ready: () -> Unit, private val failed: (String) -> Unit) : GLSurfaceView.Renderer {
    @Volatile private var goal = 0.0
    @Volatile private var wantSpeed = 0.0
    @Volatile private var wantRamp = 0.0
    /** False when nothing on screen would change. */
    @Volatile var wanted = true; private set

    fun follow(metres: Double, speed: Double, ramp: Double?) {
        if (speed > 0 || metres != goal || ramp != null && ramp != wantRamp) wake()
        goal = metres; wantSpeed = speed; if (ramp != null) wantRamp = ramp
    }
    fun wake() { stillFrames = 0; wanted = true }
    @Volatile private var stillFrames = 0

    // Only the drawing thread touches the rest.
    protected var at = 0.0
    private var speed = 0.0
    protected var grade = 0.0
    /** Seconds since the last picture. */
    protected var passed = 0.0; private set
    /** True while something moves by itself, so pictures are needed even when the rider stands still. */
    protected var alive = false
    protected val still get() = speed < 0.01
    private var last = 0L
    private var broken = false
    protected var first = true
    private var aspect = 2f
    private var wide = 0; private var high = 0
    /** Pictures drawn since the start. The first ones take a moment to reach the screen. */
    private var shown = 0

    protected class Part(val picture: Int, val cut: Boolean, val r: Float, val g: Float, val b: Float, val count: Int, val vertices: Int, val indices: Int)
    protected class Model(val parts: List<Part>, val low: FloatArray, val high: FloatArray) {
        val wide = 2 * max(max(abs(low[0]), abs(high[0])), max(abs(low[2]), abs(high[2])))
        val tall = high[1]
    }

    /** Throws away and makes again whatever is on the graphics side. */
    protected abstract fun prepare()
    /** Draws one picture. */
    protected abstract fun draw()

    protected val models = HashMap<Kind, Model>()
    protected var solid = 0; protected var mesh = 0; protected var card = 0; private var sky = 0
    protected var noise = 0; protected var atlas = 0; private var white = 0; private var quad = 0
    protected val view = FloatArray(16); private val lens = FloatArray(16); private val both = FloatArray(16)

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        val began = SystemClock.elapsedRealtime()
        try {
            // Anything from before went with the old context.
            models.clear(); first = true; last = 0; shown = 0
            solid = program(SOLID_V, SOLID_F); mesh = program(MESH_V, MESH_F); card = program(CARD_V, CARD_F); sky = program(SKY_V, SKY_F)
            noise = noise()
            white = texture(1, 1, ByteBuffer.wrap(byteArrayOf(-1, -1, -1, -1)), GL_NEAREST)
            quad = buffer(GL_ARRAY_BUFFER, floats(floatArrayOf(-1f, -1f, 3f, -1f, -1f, 3f)))
            for (k in land.kinds) models[k] = load(k.file)
            atlas = pictures()
            prepare()
            check(glGetError() == GL_NO_ERROR) { "drawing error while loading" }
            Log.i(TAG, "${land.id} ready in ${SystemClock.elapsedRealtime() - began} ms on ${glGetString(GL_RENDERER)}")
        } catch (e: Exception) { fail(e.message ?: e.toString()) }
    }

    private fun fail(why: String) { Log.e(TAG, "world: $why"); broken = true; wanted = false; failed(why) }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) { glViewport(0, 0, w, h); wide = w; high = h; aspect = w.toFloat() / h; wake() }

    private var frames = 0; private var work = 0L; private var worst = 0L; private var since = 0L; private var slow = 0

    override fun onDrawFrame(gl: GL10?) {
        if (broken) return
        val now = SystemClock.elapsedRealtime()
        val dt = if (last == 0L) 0.0 else min(now - last, 200L) / 1000.0
        last = now
        passed = dt
        move(dt)
        try { draw() } catch (e: Exception) { return fail(e.message ?: e.toString()) }
        if (first) { first = false; since = now; frames = 0; work = 0 }
        if (shown < 3 && ++shown == 3) ready()
        val took = SystemClock.elapsedRealtime() - now
        frames++; work += took; worst = max(worst, took)
        val moving = speed > 0.01 || abs(goal - at) > 0.05 || abs(wantRamp - grade) > 0.02 || alive
        if (!moving) { if (++stillFrames > 3) wanted = false; since = now; frames = 0; work = 0; worst = 0 }
        else if (now - since >= 10_000) {
            val rate = frames * 1000.0 / (now - since)
            Log.i(TAG, "world %.1f pictures a second, %d ms each, worst %d, up to %dk triangles in %d calls, at %.0f m".format(rate, work / frames, worst, mostDrawn / 1000, mostCalls, at))
            mostDrawn = 0; mostCalls = 0
            slow = if (rate < 10) slow + 1 else 0
            since = now; frames = 0; work = 0; worst = 0
            if (slow >= 3) fail("too slow on this machine")
        }
    }

    private fun move(dt: Double) {
        speed += (wantSpeed - speed) * (1 - exp(-dt * 2))
        if (wantSpeed == 0.0 && speed < 0.02) speed = 0.0
        grade += (wantRamp - grade) * (1 - exp(-dt * 1.5))
        // A new ride starts somewhere else. Otherwise drift gently onto the counted distance, never backwards.
        if (abs(goal - at) > 40) at = goal
        else at += max(0.0, speed * dt + (goal - at) * min(1.0, dt * 0.8))
    }

    /** Points the camera [ahead] metres along ([dx], [dz]), [there] higher than where the rider stands. */
    protected fun look(dx: Double, dz: Double, ahead: Double, there: Double) {
        Matrix.perspectiveM(lens, 0, 58f / max(aspect / 1.94f, 0.8f), aspect, 0.3f, FAR)
        Matrix.setLookAtM(view, 0, 0f, EYE, 0f, (dx * ahead).toFloat(), (EYE - 0.6 + there + grade * TILT * 0.75 * ahead).toFloat(), (dz * ahead).toFloat(), 0f, 1f, 0f)
        Matrix.multiplyMM(both, 0, lens, 0, view, 0)
        aheadX = dx.toFloat(); aheadZ = dz.toFloat()
        glEnable(GL_DEPTH_TEST); glDepthMask(true); glDisable(GL_BLEND); glDisable(GL_CULL_FACE)
        glClear(GL_DEPTH_BUFFER_BIT or GL_COLOR_BUFFER_BIT)
    }
    protected var aheadX = 0f; protected var aheadZ = -1f

    /** Only the part of the picture above the horizon, [slope] being how much the camera looks up. Below it stays as it was cleared. */
    protected fun skyAbove(slope: Double) {
        val line = ((0.5 - slope * lens[5] / 2 - 0.03) * high).toInt().coerceIn(0, high)
        glEnable(GL_SCISSOR_TEST); glScissor(0, line, wide, high - line)
        sky(0.0)
        glDisable(GL_SCISSOR_TEST)
    }

    protected fun sky(drift: Double) {
        // The sky goes last, only where nothing else is.
        glUseProgram(sky)
        glDepthFunc(GL_LEQUAL); glDepthMask(false)
        glUniform2f(loc(sky, "lens"), 1 / lens[0], 1 / lens[5])
        glUniformMatrix4fv(loc(sky, "view"), 1, false, view, 0)
        colour(sky, "air", land.air); colour(sky, "top", land.top); colour(sky, "farHill", land.far); colour(sky, "closeHill", land.close)
        glUniform3f(loc(sky, "kind"), land.cloud, land.peaks, if (land.sea) 1f else 0f)
        glUniform1f(loc(sky, "bare"), if (land.place) 1f else 0f)
        glUniform1f(loc(sky, "drift"), drift.toFloat())
        bind(noise)
        glBindBuffer(GL_ARRAY_BUFFER, quad)
        attribute(0, 2, GL_FLOAT, false, 8, 0)
        glDrawArrays(GL_TRIANGLES, 0, 3)
        glDepthFunc(GL_LESS); glDepthMask(true)
    }

    protected val m = FloatArray(16)
    private var drawn = 0; private var calls = 0; private var mostDrawn = 0; private var mostCalls = 0
    protected fun counted(triangles: Int) { drawn += triangles; calls++ }
    protected fun count() { mostDrawn = max(mostDrawn, drawn); mostCalls = max(mostCalls, calls); drawn = 0; calls = 0 }

    /** Draws a model. [x], [y] and [z] are from the rider, [far] is its share of the distance where the flat picture takes over. */
    protected fun model(kind: Kind, x: Double, y: Double, z: Double, turn: Float, size: Float, view: Int, far: Double) {
        Matrix.setIdentityM(m, 0)
        Matrix.translateM(m, 0, x.toFloat(), y.toFloat(), z.toFloat())
        Matrix.rotateM(m, 0, Math.toDegrees(turn.toDouble()).toFloat(), 0f, 1f, 0f)
        Matrix.scaleM(m, 0, size, size, size)
        glUniformMatrix4fv(loc(mesh, "place"), 1, false, m, 0)
        // Small copies of a leaf picture lose their edges, so let more of them through further off.
        glUniform1f(loc(mesh, "cut"), (0.4 - 0.25 * far).toFloat())
        // Blends in over the last stretch before it is near, while the flat picture blends out.
        glUniform1f(loc(mesh, "show"), ((1 - far) / 0.15).coerceIn(0.0, 1.0).toFloat())
        // Lit from the same side as its flat picture was, so it doesn't change brightness either.
        val b = turn - view * Math.PI / 2
        glUniform3f(loc(mesh, "sun"), (0.48 * cos(b) + 0.53 * sin(b)).toFloat(), 0.70f, (0.53 * cos(b) - 0.48 * sin(b)).toFloat())
        parts(models.getValue(kind))
    }

    private class Shape(val buffer: Int, val count: Int)
    private val shapes = HashMap<Rig, Shape>()
    private var body = 0; private var blot = 0; private var spot = 0
    private val place = FloatArray(3)
    protected fun stand(x: Float, y: Float, z: Float): FloatArray { place[0] = x; place[1] = y; place[2] = z; return place }

    /** Makes the bodies of everybody who can turn up. */
    protected fun cast(all: List<Rig>) {
        shapes.clear()
        for (r in all) { val s = r.shape(); shapes[r] = Shape(buffer(GL_ARRAY_BUFFER, s), s.limit() / 20) }
        if (all.isEmpty()) return
        body = program(BODY_V, BODY_F); blot = program(BLOT_V, BLOT_F)
        spot = buffer(GL_ARRAY_BUFFER, floats(floatArrayOf(-1f, -1f, 1f, -1f, 1f, 1f, -1f, -1f, 1f, 1f, -1f, 1f)))
        Log.i(TAG, "${land.id}: ${all.size} characters, ${shapes.values.sumOf { it.count } / 3} triangles")
    }

    /** Draws them, each [where] it stands from the rider. */
    protected fun <R : Rig> bodies(who: List<R>, tilt: Double, where: (R) -> FloatArray) {
        if (who.isEmpty()) return
        glUseProgram(body); common(body, tilt)
        for (r in who) {
            val shape = shapes.getValue(r); val p = where(r)
            Matrix.setIdentityM(m, 0)
            Matrix.translateM(m, 0, p[0], p[1], p[2])
            Matrix.rotateM(m, 0, Math.toDegrees(r.turn).toFloat(), 0f, 1f, 0f)
            Matrix.scaleM(m, 0, r.size.toFloat(), r.size.toFloat(), r.size.toFloat())
            glUniformMatrix4fv(loc(body, "place"), 1, false, m, 0)
            glUniformMatrix4fv(loc(body, "bones[0]"), r.parts, false, r.bones, 0)
            glBindBuffer(GL_ARRAY_BUFFER, shape.buffer)
            attribute(0, 3, GL_FLOAT, false, 20, 0); attribute(1, 4, GL_BYTE, true, 20, 12); attribute(2, 4, GL_UNSIGNED_BYTE, true, 20, 16)
            glDrawArrays(GL_TRIANGLES, 0, shape.count); counted(shape.count / 3)
        }
        glDisableVertexAttribArray(1); glDisableVertexAttribArray(2)
    }

    /** A soft shadow under each of them, once the ground is there. Leaves blending on. */
    protected fun <R : Rig> shadows(who: List<R>, tilt: Double, where: (R) -> FloatArray) {
        if (who.isEmpty()) return
        glUseProgram(blot); common(blot, tilt)
        glEnable(GL_BLEND); glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA)
        glBindBuffer(GL_ARRAY_BUFFER, spot); attribute(0, 2, GL_FLOAT, false, 8, 0)
        for (r in who) { val p = where(r); glUniform3f(loc(blot, "at"), p[0], p[1] + 0.01f, p[2]); glUniform1f(loc(blot, "wide"), 0.42f * r.size.toFloat()); glDrawArrays(GL_TRIANGLES, 0, 6); counted(2) }
    }

    /** The six corners of a flat picture, standing at x, y, z. */
    protected fun card(c: ByteBuffer, kind: Kind, view: Int, size: Float, x: Double, y: Double, z: Double, near: Float) {
        val model = models.getValue(kind)
        val i = land.kinds.indexOf(kind) * 4 + view
        val u = (i % 8) / 8f; val v = (i / 8) / 8f
        val e = EDGE.toFloat() / SHEET; val w = 0.125f - 2 * e
        for ((a, b) in listOf(0 to 0, 1 to 0, 1 to 1, 0 to 0, 1 to 1, 0 to 1)) {
            c.putFloat(x.toFloat()).putFloat(y.toFloat()).putFloat(z.toFloat())
            c.putFloat((a - 0.5f) * model.wide * size).putFloat(b * model.tall * size)
            c.putFloat(u + e + a * w).putFloat(v + e + b * w).putFloat(near)
        }
    }
    protected fun cards(buffer: Int, count: Int) {
        glBindBuffer(GL_ARRAY_BUFFER, buffer)
        attribute(0, 3, GL_FLOAT, false, 32, 0); attribute(1, 2, GL_FLOAT, false, 32, 12)
        attribute(2, 2, GL_FLOAT, false, 32, 20); attribute(3, 1, GL_FLOAT, false, 32, 28)
        glDrawArrays(GL_TRIANGLES, 0, count)
    }

    private fun parts(model: Model) {
        for (p in model.parts) {
            bind(if (p.picture == 0) white else p.picture)
            glUniform4f(loc(mesh, "tint"), p.r, p.g, p.b, if (p.cut) 1f else 0f)
            glBindBuffer(GL_ARRAY_BUFFER, p.vertices); glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, p.indices)
            attribute(0, 3, GL_FLOAT, false, 24, 0); attribute(1, 4, GL_BYTE, true, 24, 12); attribute(2, 2, GL_FLOAT, false, 24, 16)
            counted(p.count / 3)
            glDrawElements(GL_TRIANGLES, p.count, GL_UNSIGNED_SHORT, 0)
        }
    }

    protected fun colour(p: Int, name: String, c: Int) = glUniform3f(loc(p, name), (c shr 16 and 255) / 255f, (c shr 8 and 255) / 255f, (c and 255) / 255f)

    protected fun common(p: Int, tilt: Double) {
        glUniformMatrix4fv(loc(p, "camera"), 1, false, both, 0)
        glUniform1f(loc(p, "tilt"), tilt.toFloat())
        glUniform2f(loc(p, "ahead"), aheadX, aheadZ)
        fog(p)
        glUniform1f(loc(p, "calm"), if (land.place) 1f else 0f)
        colour(p, "air", land.air)
    }

    /** Where the haze starts and how far on it is complete. The map of a real place ends sooner. */
    private fun fog(p: Int) = if (land.place) glUniform2f(loc(p, "fog"), 30f, 85f) else glUniform2f(loc(p, "fog"), 45f, 105f)

    /** A flat picture of every model, for drawing it far away. Four sides of each, eight by eight on one sheet. */
    private fun pictures(): Int {
        val sheet = texture(SHEET, SHEET, null, GL_LINEAR_MIPMAP_LINEAR)
        val f = IntArray(1); val d = IntArray(1)
        glGenFramebuffers(1, f, 0); glBindFramebuffer(GL_FRAMEBUFFER, f[0])
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, sheet, 0)
        glGenRenderbuffers(1, d, 0); glBindRenderbuffer(GL_RENDERBUFFER, d[0])
        glRenderbufferStorage(GL_RENDERBUFFER, GL_DEPTH_COMPONENT16, SHEET, SHEET)
        glFramebufferRenderbuffer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_RENDERBUFFER, d[0])
        check(glCheckFramebufferStatus(GL_FRAMEBUFFER) == GL_FRAMEBUFFER_COMPLETE) { "no room for the far pictures" }
        // Leaf green behind the gaps, so edges don't go dark when shrunk.
        glViewport(0, 0, SHEET, SHEET); glClearColor(0.36f, 0.5f, 0.24f, 0f); glClear(GL_COLOR_BUFFER_BIT or GL_DEPTH_BUFFER_BIT)
        glEnable(GL_DEPTH_TEST)
        glUseProgram(mesh)
        glUniform1f(loc(mesh, "tilt"), 0f); fog(mesh)
        glUniform1f(loc(mesh, "plain"), 1f); glUniform1f(loc(mesh, "cut"), 0.15f); glUniform1f(loc(mesh, "snow"), if (land.peaks == 1f) 1f else 0f)
        glUniform1f(loc(mesh, "show"), 1f)
        glUniform3f(loc(mesh, "sun"), 0.48f, 0.70f, 0.53f)
        val cell = SHEET / 8
        for (i in 0 until land.kinds.size * 4) {
            val o = models.getValue(land.kinds[i / 4])
            Matrix.setRotateM(m, 0, i % 4 * 90f, 0f, 1f, 0f)
            glUniformMatrix4fv(loc(mesh, "place"), 1, false, m, 0)
            glViewport(i % 8 * cell + EDGE, i / 8 * cell + EDGE, cell - 2 * EDGE, cell - 2 * EDGE)
            Matrix.orthoM(both, 0, -o.wide / 2, o.wide / 2, 0f, o.tall, -o.wide, o.wide)
            glUniformMatrix4fv(loc(mesh, "camera"), 1, false, both, 0)
            parts(o)
        }
        glUniform1f(loc(mesh, "plain"), 0f)
        glDisableVertexAttribArray(2)
        glBindFramebuffer(GL_FRAMEBUFFER, 0)
        glDeleteFramebuffers(1, f, 0); glDeleteRenderbuffers(1, d, 0)
        glClearColor(0.75f, 0.88f, 0.97f, 1f)
        bind(sheet); glGenerateMipmap(GL_TEXTURE_2D)
        return sheet
    }

    private fun load(name: String): Model {
        val b = ByteBuffer.wrap(assets.open("world/$name.mesh").use { it.readBytes() }).order(ByteOrder.LITTLE_ENDIAN)
        check(b.int == 0x314D5055) { "$name isn't a model" }
        val low = FloatArray(3) { b.float }; val high = FloatArray(3) { b.float }
        val pictures = List(b.int) {
            val size = b.int
            val bitmap = checkNotNull(BitmapFactory.decodeByteArray(b.array(), b.position(), size)) { "$name has a bad picture" }
            b.position(b.position() + (size + 3) / 4 * 4)
            val t = newTexture(GL_LINEAR_MIPMAP_LINEAR)
            GLUtils.texImage2D(GL_TEXTURE_2D, 0, bitmap, 0)
            glGenerateMipmap(GL_TEXTURE_2D)
            bitmap.recycle()
            t
        }
        return Model(List(b.int) {
            val picture = b.int; val cut = b.int == 1
            val r = b.float; val g = b.float; val bl = b.float; val vertices = b.int; val indices = b.int
            fun part(size: Int) = ByteBuffer.allocateDirect(size).order(ByteOrder.nativeOrder()).apply { put(b.array(), b.position(), size); flip(); b.position(b.position() + (size + 3) / 4 * 4) }
            Part(if (picture < 0) 0 else pictures[picture], cut, r, g, bl, indices, buffer(GL_ARRAY_BUFFER, part(vertices * 24)), buffer(GL_ELEMENT_ARRAY_BUFFER, part(indices * 2)))
        }, low, high)
    }

    /** Soft blotches that repeat without a seam: grain for the ground, and clouds. */
    private fun noise(): Int {
        val n = 128
        val sum = FloatArray(n * n)
        val r = Random(5)
        for ((cells, weight) in listOf(4 to 0.5f, 8 to 0.27f, 16 to 0.15f, 32 to 0.08f)) {
            val grid = FloatArray(cells * cells) { r.nextFloat() }
            for (y in 0 until n) for (x in 0 until n) {
                val fx = x * cells / n.toFloat(); val fy = y * cells / n.toFloat()
                val ix = fx.toInt(); val iy = fy.toInt()
                fun soft(t: Float) = t * t * (3 - 2 * t)
                val tx = soft(fx - ix); val ty = soft(fy - iy)
                fun q(a: Int, b: Int) = grid[b % cells * cells + a % cells]
                sum[y * n + x] += weight * ((q(ix, iy) * (1 - tx) + q(ix + 1, iy) * tx) * (1 - ty) + (q(ix, iy + 1) * (1 - tx) + q(ix + 1, iy + 1) * tx) * ty)
            }
        }
        val out = ByteBuffer.allocateDirect(n * n * 4)
        for (v in sum) { val c = (v * 255).toInt().coerceIn(0, 255).toByte(); val f = (r.nextFloat() * 255).toInt().toByte(); out.put(c).put(f).put(c).put(-1) }
        out.flip()
        val t = texture(n, n, out, GL_LINEAR_MIPMAP_LINEAR)
        glGenerateMipmap(GL_TEXTURE_2D)
        return t
    }

    private fun newTexture(small: Int): Int {
        val t = IntArray(1)
        glGenTextures(1, t, 0)
        bind(t[0])
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, small); glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR)
        return t[0]
    }
    private fun texture(w: Int, h: Int, data: ByteBuffer?, small: Int): Int {
        val t = newTexture(small)
        // Smaller copies of the sheet would mix neighbouring pictures.
        if (w == SHEET) glTexParameteri(GL_TEXTURE_2D, GLES30.GL_TEXTURE_MAX_LEVEL, 3)
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA, w, h, 0, GL_RGBA, GL_UNSIGNED_BYTE, data)
        return t
    }
    protected fun bind(t: Int) = glBindTexture(GL_TEXTURE_2D, t)
    private fun floats(a: FloatArray): ByteBuffer = ByteBuffer.allocateDirect(a.size * 4).order(ByteOrder.nativeOrder()).apply { a.forEach { putFloat(it) }; flip() }
    protected fun buffer(kind: Int, data: ByteBuffer): Int {
        val b = IntArray(1)
        glGenBuffers(1, b, 0); glBindBuffer(kind, b[0]); glBufferData(kind, data.limit(), data, GL_STATIC_DRAW)
        return b[0]
    }
    protected fun attribute(i: Int, n: Int, type: Int, whole: Boolean, step: Int, from: Int) {
        glEnableVertexAttribArray(i); glVertexAttribPointer(i, n, type, whole, step, from)
    }

    private val places = HashMap<Pair<Int, String>, Int>()
    protected fun loc(p: Int, name: String) = places.getOrPut(p to name) { glGetUniformLocation(p, name) }
    protected fun program(v: String, f: String): Int {
        places.clear()
        val p = glCreateProgram()
        for ((kind, text) in listOf(GL_VERTEX_SHADER to v, GL_FRAGMENT_SHADER to f)) {
            val s = glCreateShader(kind)
            glShaderSource(s, text); glCompileShader(s)
            val ok = IntArray(1)
            glGetShaderiv(s, GL_COMPILE_STATUS, ok, 0)
            check(ok[0] != 0) { "shader: ${glGetShaderInfoLog(s)}" }
            glAttachShader(p, s)
        }
        for ((i, n) in listOf("a", "b", "c", "d").withIndex()) glBindAttribLocation(p, i, n)
        glLinkProgram(p)
        val ok = IntArray(1)
        glGetProgramiv(p, GL_LINK_STATUS, ok, 0)
        check(ok[0] != 0) { "program: ${glGetProgramInfoLog(p)}" }
        return p
    }

    companion object {
        const val FAR = 170f
        const val EYE = 1.75f
        /** Slope on screen for each step of incline. Steeper than life, or it would hardly show. */
        const val TILT = 0.017
        const val SHEET = 2048
        const val EDGE = 6
    }
}
