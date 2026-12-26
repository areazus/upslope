package us.areaz.elliptical.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.view.View
import us.areaz.elliptical.worlds.Trail

/** How far round the current lap the rider is. */
class LapView(context: Context) : View(context) {
    private var share = -1f
    private var shape: Trail? = null
    private val u = resources.displayMetrics.widthPixels / 1920f
    private val track = Path()
    private val part = Path()
    private val measure = PathMeasure()
    private val dot = FloatArray(2)
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE; strokeWidth = 12 * u; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)

    fun show(s: Double) {
        // Steps too small to see aren't worth a redraw.
        val next = (s * 400).toInt() / 400f
        if (next != share) { share = next; invalidate() }
    }

    /** Draws the real loop from above, north up. Null for the plain track. */
    fun follow(t: Trail?) {
        if (t === shape) return
        shape = t
        if (width > 0) trace(width, height)
        invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) = trace(w, h)

    private fun trace(w: Int, h: Int) {
        shape?.let { return around(it, w, h) }
        val e = 16 * u
        val r = (h - 2 * e) / 2
        val right = w - e
        val low = h - e
        track.rewind()
        // From the middle of the near straight, anticlockwise like a running track.
        track.moveTo(w / 2f, low)
        track.lineTo(right - r, low)
        track.arcTo(right - 2 * r, e, right, low, 90f, -180f, false)
        track.lineTo(e + r, e)
        track.arcTo(e, e, e + 2 * r, low, 270f, -180f, false)
        track.close()
        measure.setPath(track, false)
    }

    private fun around(t: Trail, w: Int, h: Int) {
        val places = List(160) { t.at(it * t.lap / 160) }
        val west = places.minOf { it.x }; val east = places.maxOf { it.x }; val south = places.minOf { it.y }; val north = places.maxOf { it.y }
        val e = 16 * u
        val k = minOf((w - 2 * e) / (east - west), (h - 2 * e) / (north - south))
        track.rewind()
        for ((i, p) in places.withIndex()) {
            val x = (w / 2 + (p.x - (west + east) / 2) * k).toFloat(); val y = (h / 2 - (p.y - (south + north) / 2) * k).toFloat()
            if (i == 0) track.moveTo(x, y) else track.lineTo(x, y)
        }
        track.close()
        measure.setPath(track, false)
    }

    override fun onDraw(c: Canvas) {
        line.color = faded(INK, 36)
        c.drawPath(track, line)
        val at = measure.length * share.coerceIn(0f, 1f)
        line.color = VIOLET
        if (at > 0) { part.rewind(); measure.getSegment(0f, at, part, true); c.drawPath(part, line) }
        measure.getPosTan(at, dot, null)
        fill.color = VIOLET; c.drawCircle(dot[0], dot[1], 15 * u, fill)
        fill.color = Color.WHITE; c.drawCircle(dot[0], dot[1], 9 * u, fill)
    }
}
