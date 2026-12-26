package us.areaz.elliptical.ui

import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale
import kotlin.math.roundToInt
import us.areaz.elliptical.R
import us.areaz.elliptical.machine.Live
import us.areaz.elliptical.ride.Ride
import us.areaz.elliptical.ride.clock

/** The numbers in a row along the top of a ride. */
class ReadingsView(context: Context) : LinearLayout(context) {
    private val time = context.label(56, INK)
    private val miles = context.label(56, INK)
    private val laps = context.label(56, INK)
    private val cadence = context.label(56, INK)
    private val speed = context.label(56, INK)
    /** Only beside a video. Without one the laps have a card of their own. */
    private val lapsPart = reading(R.drawable.ic_lap, "laps", laps)

    init {
        background = context.plate(GLASS, 28)
        setPadding(context.px(30), 0, 0, 0)
        val all = listOf(
            reading(R.drawable.ic_time, "elapsed", time),
            reading(R.drawable.ic_road, "miles", miles),
            lapsPart,
            reading(R.drawable.ic_turn, "rpm", cadence),
            reading(R.drawable.ic_speed, "mph", speed),
        )
        for (r in all) addView(r, LayoutParams(0, FILL, 1f))
    }

    /** One number, with its picture and its name. */
    private fun reading(icon: Int, name: String, value: TextView): View = with(context) {
        LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            addView(ImageView(context).apply { setImageResource(icon) }, LayoutParams(px(42), px(42)))
            addView(column(value, label(27, QUIET, false, name)).apply { gravity = Gravity.START },
                LayoutParams(WRAP, WRAP).apply { leftMargin = px(14) })
        }
    }

    fun withLaps(on: Boolean) = showIf(lapsPart, on)

    fun show(ride: Ride, live: Live?) {
        put(time, clock(ride.elapsedMs))
        put(miles, two(ride.miles))
        put(laps, ride.laps.toString())
        put(cadence, live?.rpm?.roundToInt()?.toString() ?: "\u2013")
        put(speed, live?.rpm?.let { String.format(Locale.US, "%.1f", ride.mph(it)) } ?: "\u2013")
    }
}
