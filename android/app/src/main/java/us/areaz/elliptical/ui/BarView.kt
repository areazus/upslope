package us.areaz.elliptical.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.view.View
import java.util.Locale
import kotlin.math.roundToInt
import us.areaz.elliptical.machine.Live
import us.areaz.elliptical.machine.short
import us.areaz.elliptical.ride.Ride
import us.areaz.elliptical.ride.Ride.Phase
import us.areaz.elliptical.ride.clock

/** The slim bar shown over other apps. Tapping it opens the app; the strip along its edge has a colour for the slope. */
class BarView(context: Context) : View(context) {
    private class Item(val value: String, val name: String)
    private var items = emptyList<Item>()
    private var strip = 0
    private val u = resources.displayMetrics.widthPixels / 1920f
    private val big = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = CARD; textSize = 46 * u; typeface = BOLD; fontFeatureSettings = "tnum"
    }
    private val small = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.rgb(0xD6, 0xCF, 0xF5); textSize = 30 * u; typeface = MEDIUM
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shape = Path()
    private val rule = Path()

    fun show(r: Ride, l: Live?, message: String?) {
        val next = ArrayList<Item>()
        next += when {
            r.phase == Phase.READY && l != null -> Item("Start pedalling", "")
            r.phase == Phase.READY -> Item("Upslope", "")
            r.phase == Phase.PAUSED -> Item(clock(r.elapsedMs), "paused")
            else -> Item(clock(r.elapsedMs), "")
        }
        if (r.phase != Phase.READY) {
            next += Item(r.laps.toString(), if (r.laps == 1) "lap" else "laps")
            next += Item(String.format(Locale.US, "%.2f", r.miles), "miles")
        }
        if (l == null) next += Item("", message ?: "Not connected")
        else {
            if (r.phase == Phase.RIDING) next += Item(l.rpm?.roundToInt()?.toString() ?: "\u2013", "rpm")
            next += Item(l.incline?.let(::short) ?: "\u2013", "incline")
            next += Item(l.level?.toString() ?: "\u2013", "resistance")
        }
        val colour = steepness(l?.ramp ?: 0.0)
        if (colour == strip && next.map { it.value to it.name } == items.map { it.value to it.name }) return
        val before = wide()
        items = next
        strip = colour
        if (wide() != before || width == 0) requestLayout()
        invalidate()
    }

    /** Numbers are measured as zeros, so the bar doesn't twitch as they change. */
    private fun widthOf(i: Item): Float {
        val number = if (i.value.isEmpty()) 0f else big.measureText(i.value.replace(Regex("[0-9]"), "0"))
        val name = if (i.name.isEmpty()) 0f else small.measureText(i.name)
        return number + name + if (number > 0 && name > 0) 10 * u else 0f
    }

    private fun wide() = (items.sumOf { widthOf(it).toDouble() } + (items.size - 1) * GAP * u + 2 * EDGE * u).roundToInt()

    override fun onMeasure(w: Int, h: Int) = setMeasuredDimension(wide(), (76 * u).roundToInt())

    override fun onDraw(c: Canvas) {
        val w = width.toFloat()
        val h = height.toFloat()
        val r = 20 * u
        shape.rewind()
        shape.addRoundRect(0f, 0f, w, h, floatArrayOf(0f, 0f, 0f, 0f, r, r, r, r), Path.Direction.CW)
        fill.color = INK
        fill.alpha = 235
        c.drawPath(shape, fill)
        rule.rewind()
        rule.addRect(0f, h - 8 * u, w, h, Path.Direction.CW)
        rule.op(shape, Path.Op.INTERSECT)
        fill.color = strip
        c.drawPath(rule, fill)
        var x = EDGE * u
        val base = 50 * u
        for (i in items) {
            var at = x
            if (i.value.isNotEmpty()) { c.drawText(i.value, at, base, big); at += big.measureText(i.value) + 10 * u }
            if (i.name.isNotEmpty()) c.drawText(i.name, at, base, small)
            x += widthOf(i) + GAP * u
        }
    }

    private companion object { const val GAP = 44; const val EDGE = 36 }
}
