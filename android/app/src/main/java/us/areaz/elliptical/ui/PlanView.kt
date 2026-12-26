package us.areaz.elliptical.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.View
import us.areaz.elliptical.machine.Live
import us.areaz.elliptical.workouts.Workout

/** A whole workout as bars: the taller, the more resistance. With a [rider], they stand where the ride has got to. */
@SuppressLint("ViewConstructor")
class PlanView(context: Context, private val rider: RiderView? = null, private val onDark: Boolean = false) : View(context) {
    private val u = resources.displayMetrics.widthPixels / 1920f
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private var plan: Workout? = null
    private var at = -1.0
    private val left get() = if (rider == null) 0f else 76 * u
    /** Where the rider is across this view. */
    var riderX = 0f; private set

    init { setLayerType(LAYER_TYPE_HARDWARE, null) }

    fun show(w: Workout) { if (w !== plan) { plan = w; invalidate() } }

    fun show(w: Workout, seconds: Double, live: Live?, turning: Boolean) {
        val moved = w !== plan || seconds.toInt() != at.toInt()
        plan = w; at = seconds
        riderX = x(seconds.coerceIn(0.0, w.end.toDouble()), w)
        rider?.visibility = if (live == null) INVISIBLE else VISIBLE
        val ramp = live?.ramp ?: 0.0
        rider?.place(this.x + riderX, this.y + height - 12 * u, ramp * 0.012, ramp, if (turning) live?.rpm ?: 0.0 else 0.0)
        if (moved) invalidate()
    }

    private fun x(s: Double, w: Workout) = (left + (width - 2 * left) * s / w.end).toFloat()

    override fun onDraw(c: Canvas) {
        val w = plan ?: return
        val ground = height - (if (rider == null) 0f else 14 * u); val room = ground - (if (rider == null) 0f else 40 * u)
        val most = w.parts.maxOf { it.level }
        for ((i, p) in w.parts.withIndex()) {
            val h = room * (0.38f + 0.62f * (p.level - w.easy) / maxOf(1, most - w.easy))
            val colour = if (p.fast) (if (onDark) Color.rgb(0xFF, 0xB3, 0x6B) else ORANGE) else if (p.level > w.easy) (if (onDark) Color.WHITE else BLUE) else if (onDark) Color.rgb(0xBF, 0xA8, 0xFF) else Color.rgb(0x8C, 0xC5, 0xF0)
            fill.color = faded(colour, if (at < 0) 255 else if (w.until(i) <= at) 80 else if (p.at <= at) 255 else 170)
            c.drawRoundRect(x(p.at.toDouble(), w) + 1.5f * u, ground - h, x(w.until(i).toDouble(), w) - 1.5f * u, ground, 8 * u, 8 * u, fill)
        }
        if (rider != null) {
            // A clear spot, so the rider stands out from the bars.
            fill.color = CARD
            c.drawRoundRect(riderX - 66 * u, 4 * u, riderX + 66 * u, height - 4 * u, 22 * u, 22 * u, fill)
        }
    }
}
