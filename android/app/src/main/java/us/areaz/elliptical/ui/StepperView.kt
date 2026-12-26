package us.areaz.elliptical.ui

import android.annotation.SuppressLint
import android.content.Context
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import us.areaz.elliptical.Hub
import us.areaz.elliptical.machine.Live
import us.areaz.elliptical.machine.Setting
import us.areaz.elliptical.machine.short

/** One of the machine's settings at the side of the screen: up, the value and down. */
@SuppressLint("ViewConstructor")
class StepperView(context: Context, private val setting: Setting, colour: Int) : LinearLayout(context) {
    private val value = context.label(76, INK).apply { gravity = Gravity.CENTER; maxLines = 1 }
    /** During a workout, how far the rider has moved it from the plan. */
    private val auto = context.label(26, QUIET, false).apply { gravity = Gravity.CENTER; visibility = View.GONE }
    private val down = step("\u2212", "down", -1, colour)
    private val up = step("+", "up", 1, colour)

    init {
        with(context) {
            orientation = VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = plate(GLASS, 30)
            addView(label(28, colour, true, setting.title).apply { gravity = Gravity.CENTER }, LayoutParams(FILL, px(66)))
            addView(up, LayoutParams(px(108), px(108)))
            addView(value, LayoutParams(FILL, 0, 1f))
            addView(auto, LayoutParams(FILL, px(38)))
            addView(down, LayoutParams(px(108), px(108)).apply { bottomMargin = px(24) })
        }
    }

    private fun step(sign: String, about: String, delta: Int, colour: Int) =
        context.button(sign, 64, faded(colour, 36), colour, 24, faded(colour, 180)) { tapped(delta) }.apply {
            contentDescription = "${setting.title} $about"
            setPadding(0, 0, 0, 0)
        }

    private fun tapped(delta: Int) {
        // Off until the machine confirms, so quick taps can't pile up.
        enable(down, false); enable(up, false)
        Hub.tap(setting, delta)
    }

    fun show(live: Live?, riding: Boolean) {
        val c = live?.controls?.get(setting)
        val v = c?.value
        put(value, v?.let(::short) ?: "\u2013")
        // While a workout is changing it, a press counts from where it is heading.
        val heading = riding && Hub.machine?.heading(setting) == true
        val on = c != null && (c.ready || heading) && v != null && Hub.machine?.pending(setting) == false
        val from = if (heading) Hub.guide?.aimed(setting)?.toDouble() ?: v else v
        enable(down, on && from!! > c!!.range.first)
        enable(up, on && from!! < c!!.range.last)

        val guide = Hub.guide
        showIf(auto, guide != null)
        if (guide != null) {
            val moved = guide.offset(setting)
            put(auto, if (moved == 0) "auto" else if (moved > 0) "auto +$moved" else "auto \u2212${-moved}")
        }
    }
}
