package us.areaz.elliptical.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.LinearLayout
import us.areaz.elliptical.storage.Store
import us.areaz.elliptical.worlds.World

/** Picks what's behind the ride. */
@SuppressLint("ViewConstructor")
class WorldPicker(context: Context, picked: (String) -> Unit) : LinearLayout(context) {
    init {
        with(context) {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            background = plate(CARD, 36)
            isClickable = true
            visibility = View.GONE
            addView(label(44, INK, true, "Pick a world"), LayoutParams(WRAP, WRAP))
            for (pair in (World.ALL.map { it.title to it.id } + ("Still hills" to Store.STILL)).chunked(2))
                addView(LinearLayout(this).apply {
                    for ((name, w) in pair) addView(button(name, 38, VIOLET, Color.WHITE, 30) { picked(w) },
                        LayoutParams(px(430), px(104)).apply { leftMargin = px(14); rightMargin = px(14) })
                }, LayoutParams(WRAP, WRAP).apply { topMargin = px(20) })
            addView(button("Close", 34, CARD, QUIET, 30) { showIf(this@WorldPicker, false) }, LayoutParams(px(260), px(80)).apply { topMargin = px(16) })
        }
    }
}
