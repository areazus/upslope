package us.areaz.elliptical.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.text.format.DateFormat
import android.view.Gravity
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Date
import kotlin.math.roundToInt
import us.areaz.elliptical.Hub
import us.areaz.elliptical.machine.Live
import us.areaz.elliptical.ride.Ride
import us.areaz.elliptical.ride.clock
import us.areaz.elliptical.storage.Store

/** The finished ride. Covers the rest, and starts over when tapped away or pedalled away. */
@SuppressLint("ViewConstructor")
class SummaryView(context: Context, done: () -> Unit, reconnect: () -> Unit) : FrameLayout(context) {
    private val goodRide = context.label(62, INK)
    private val startedAt = context.label(32, QUIET, false)
    private val time = context.label(92, Color.WHITE)
    private val laps = context.label(92, Color.WHITE)
    private val lapsName = context.label(34, Color.WHITE, false, "laps")
    private val miles = context.label(92, Color.WHITE)
    private val cadence = context.label(92, Color.WHITE)
    private val whole = GraphView(context)
    private val again = context.button("Reconnect", 38, CARD, INK, 46, tapped = reconnect)

    init {
        with(context) {
            setBackgroundColor(PAPER)
            isClickable = true
            addView(column(goodRide, startedAt).apply { gravity = Gravity.START }, box(130, 42, 1600, 120))
            total(0, VIOLETS, time, label(34, Color.WHITE, false, "time"))
            total(1, GREENS, laps, lapsName)
            total(2, BLUES, miles, label(34, Color.WHITE, false, "miles"))
            total(3, ORANGES, cadence, label(34, Color.WHITE, false, "average rpm"))
            addView(FrameLayout(this).apply {
                background = plate(CARD, 34)
                addView(label(36, INK, true, "Your ride"), box(40, 30, 500, 50))
                addView(LinearLayout(context).apply {
                    gravity = Gravity.END
                    addView(label(30, ORANGE, true, "Incline"))
                    addView(label(30, BLUE, true, "Resistance"), LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = px(36) })
                }, box(1016, 34, 600, 50))
                addView(whole, box(40, 96, 1576, 240))
            }, box(130, 436, 1656, 366))
            addView(LinearLayout(this).apply {
                gravity = Gravity.CENTER_VERTICAL
                addView(button("Done", 40, VIOLET, Color.WHITE, 46, tapped = done), LinearLayout.LayoutParams(px(260), px(92)))
                addView(again, LinearLayout.LayoutParams(WRAP, px(92)).apply { leftMargin = px(24) })
                addView(label(34, QUIET, false, "Or start pedalling for a new ride."), LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = px(40) })
            }, box(130, 836, 1656, 92))
        }
    }

    private fun total(place: Int, colours: IntArray, number: TextView, name: TextView) = with(context) {
        addView(column(number, name).apply {
            gravity = Gravity.CENTER_VERTICAL or Gravity.START
            background = tile(colours, 34)
            setPadding(px(36), 0, px(20), 0)
        }, box(130 + place * 420, 176, 396, 230))
    }

    fun canReconnect(on: Boolean) = showIf(again, on)

    fun show(ride: Ride, live: Live?) {
        put(time, clock(ride.elapsedMs))
        put(laps, ride.laps.toString())
        put(lapsName, if (ride.laps == 1) "lap" else "laps")
        put(miles, two(ride.miles))
        put(cadence, ride.averageRpm.roundToInt().toString())
        whole.show(ride, live)
        put(goodRide, if (Hub.rider.id == 0) "Good ride" else "Good ride, ${Hub.rider.name}")
        put(startedAt, if (ride.elapsedMs < Store.WORTH_KEEPING_MS) "Too short to save. Rides of a minute or more are kept."
            else "${Hub.film?.title ?: "Manual"}, started at " + DateFormat.getTimeFormat(context).format(Date(Hub.began)))
    }
}
