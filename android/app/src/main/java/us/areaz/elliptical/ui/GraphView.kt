package us.areaz.elliptical.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import kotlin.math.max
import kotlin.math.min
import us.areaz.elliptical.machine.Live
import us.areaz.elliptical.machine.Setting
import us.areaz.elliptical.ride.Ride

/** The ride so far: incline filled in orange, resistance as a blue line.
 * With a [rider], they ride along its end and the rest of the width is what's to come. Without one, the whole ride fills the width. */
class GraphView(context: Context, private val rider: RiderView? = null) : View(context) {
    private var ride: Ride? = null
    private var live: Live? = null
    private val u = resources.displayMetrics.widthPixels / 1920f
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = faded(ORANGE, 56) }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeJoin = Paint.Join.ROUND; strokeCap = Paint.Cap.ROUND; strokeWidth = 5 * u
    }
    private val dots = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeWidth = 4 * u; color = faded(QUIET, 150)
        pathEffect = DashPathEffect(floatArrayOf(2 * u, 14 * u), 0f)
    }
    private val words = Paint(Paint.ANTI_ALIAS_FLAG).apply { textSize = 26 * u; typeface = MEDIUM }
    private val hill = Path()
    private val under = Path()
    private val level = Path()
    private var end = 0f
    private var endY = 0f

    /** Where the rider is, or would be, across this view. */
    var riderX = 0f; private set

    // The rider moves many times a second; the graph shouldn't be redrawn with them.
    init { setLayerType(LAYER_TYPE_HARDWARE, null) }

    fun show(r: Ride, l: Live?) { ride = r; live = l; arrange() }
    override fun onSizeChanged(w: Int, h: Int, oldW: Int, oldH: Int) = arrange()

    private fun y(share: Double): Float {
        val low = height - 14 * u
        val high = (if (rider == null) 10 else 34) * u
        return (low - (low - high) * share.coerceIn(0.0, 1.0)).toFloat()
    }
    private fun share(value: Double, range: IntRange) = y((value - range.first) / (range.last - range.first))

    private fun arrange() {
        val r = ride ?: return
        if (width == 0) return
        fun inclineY(i: Double) = share(i, r.equipment.range(Setting.INCLINE))
        fun levelY(l: Int) = share(l.toDouble(), r.equipment.range(Setting.RESISTANCE))
        val left = if (rider == null) 4 * u else LEFT * u
        val span = (if (rider == null) width - 4 * u else width * 0.68f) - left
        val total = if (rider == null) max(r.elapsedMs, 1L) else max(r.elapsedMs, FILLS_AT_MS)
        val incline = live?.ramp ?: r.segments.lastOrNull()?.incline ?: 0.0
        val hard = live?.level ?: r.segments.lastOrNull()?.level ?: 1

        hill.rewind(); level.rewind(); under.rewind()
        var x = left
        var ms = 0L
        val first = r.segments.firstOrNull()
        hill.moveTo(x, inclineY(first?.incline ?: incline))
        level.moveTo(x, levelY(first?.level ?: hard))
        for (s in r.segments) {
            hill.lineTo(x, inclineY(s.incline)); level.lineTo(x, levelY(s.level))
            ms += s.ms
            x = left + span * min(1f, ms.toFloat() / total)
            hill.lineTo(x, inclineY(s.incline)); level.lineTo(x, levelY(s.level))
        }
        end = x
        endY = inclineY(if (rider == null) r.segments.lastOrNull()?.incline ?: 0.0 else incline)
        if (rider != null) {
            // Ground to stand on, where the ramp and resistance are now.
            end = x + 2 * STAND * u
            hill.lineTo(x, endY); hill.lineTo(end, endY)
            level.lineTo(x, levelY(hard)); level.lineTo(end, levelY(hard))
            riderX = x + STAND * u
            val turning = r.phase == Ride.Phase.RIDING && (live?.rpm ?: 0.0) > 0
            rider.visibility = if (live == null) INVISIBLE else VISIBLE
            rider.place(this.x + riderX, this.y + endY, incline * 0.012, incline, if (turning) live!!.rpm!! else 0.0)
        }
        under.addPath(hill)
        under.lineTo(end, height - 6 * u); under.lineTo(left, height - 6 * u); under.close()
        invalidate()
    }

    override fun onDraw(c: Canvas) {
        c.drawPath(under, fill)
        line.color = BLUE; c.drawPath(level, line)
        line.color = ORANGE; c.drawPath(hill, line)
        if (rider == null) return
        val stop = width - LEFT * u
        if (end + 24 * u < stop) c.drawLine(end + 24 * u, endY, stop, endY, dots)
        words.color = ORANGE; words.textAlign = Paint.Align.LEFT
        c.drawText("Incline", 26 * u, height / 2f + 9 * u, words)
        words.color = BLUE; words.textAlign = Paint.Align.RIGHT
        c.drawText("Resistance", width - 26 * u, height / 2f + 9 * u, words)
    }

    private companion object {
        /** The rider crosses the strip in this time. After that the ride so far is squeezed to fit behind them. */
        const val FILLS_AT_MS = 10 * 60_000L
        /** Room for the words at either end. */
        const val LEFT = 190
        /** Half the ground under the rider. */
        const val STAND = 62
    }
}
