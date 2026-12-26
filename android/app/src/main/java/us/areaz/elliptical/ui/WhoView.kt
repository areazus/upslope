package us.areaz.elliptical.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import us.areaz.elliptical.Hub
import us.areaz.elliptical.storage.Rider

/** Who's riding. Not a login: just names, kept on this machine. */
@SuppressLint("ViewConstructor")
class WhoView(context: Context, private val picked: (Rider) -> Unit, private val add: () -> Unit, private val edit: (Rider) -> Unit) : FrameLayout(context) {
    private val row = LinearLayout(context)
    private val hint = context.label(36, QUIET, false).apply { gravity = Gravity.CENTER }

    init {
        with(context) {
            setBackgroundColor(PAPER)
            isClickable = true
            addView(label(78, INK, true, "Who\u2019s riding?").apply { gravity = Gravity.CENTER }, box(110, 110, 1700, 110))
            addView(HorizontalScrollView(this).apply {
                isHorizontalScrollBarEnabled = false
                isFillViewport = true
                addView(row.apply { gravity = Gravity.CENTER }, LayoutParams(WRAP, FILL))
            }, box(110, 262, 1700, 470))
            addView(hint, box(110, 790, 1700, 60))
        }
    }

    fun show() = with(context) {
        row.removeAllViews()
        val now = Hub.rider
        fun card(back: android.graphics.drawable.Drawable, tapped: () -> Unit, vararg inside: Pair<View, Int>) {
            val c = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_HORIZONTAL
                background = back
                setOnClickListener { tapped() }
                for ((v, top) in inside) addView(v, LinearLayout.LayoutParams(v.layoutParams ?: LinearLayout.LayoutParams(WRAP, WRAP)).apply { topMargin = px(top) })
            }
            row.addView(c, LinearLayout.LayoutParams(px(330), px(450)).apply { leftMargin = px(24); rightMargin = px(24) })
        }
        for (r in Hub.riders) {
            val on = r.id == now.id
            val face = badge(r, 208).apply { layoutParams = LinearLayout.LayoutParams(px(208), px(208)) }
            val below = if (r.id == 0) label(28, QUIET, false, "Always here")
                else button("Edit", 28, Color.TRANSPARENT, VIOLET, 28) { edit(r) }.apply { layoutParams = LinearLayout.LayoutParams(WRAP, px(64)); contentDescription = "Edit ${r.name}" }
            card(plate(if (on) Color.rgb(0xEC, 0xE6, 0xFF) else CARD, 40, if (on) VIOLET else null), { picked(r) },
                face to 44, label(if (r.name.length > 10) 34 else 44, INK, true, r.name).apply { maxLines = 1 } to 34, below to (if (r.id == 0) 16 else 6))
        }
        card(plate(Color.TRANSPARENT, 40, faded(INK, 80)), add,
            label(150, VIOLET, false, "+").apply { gravity = Gravity.CENTER; layoutParams = LinearLayout.LayoutParams(px(208), px(208)) } to 44, label(44, INK, true, "Add rider") to 34)
        hint.text = "Start pedalling to ride as ${now.name}."
    }
}
