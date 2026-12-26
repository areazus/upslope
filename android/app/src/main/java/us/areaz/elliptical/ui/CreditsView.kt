package us.areaz.elliptical.ui

import android.annotation.SuppressLint
import android.content.Context
import android.text.Layout
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView

/** Who made what the app is built with. The words are in assets/credits.txt; a line that starts with # is a heading. Addresses can be read, not tapped. */
@SuppressLint("ViewConstructor")
class CreditsView(context: Context, back: () -> Unit) : FrameLayout(context) {
    private val words = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 0, 0, context.px(60)) }

    init {
        with(context) {
            setBackgroundColor(PAPER); isClickable = true
            addView(button("Back", 30, CARD, INK, 38) { back() }, box(40, 16, 150, 76))
            addView(label(48, INK, true, "Credits"), box(222, 22, 700, 64))
            addView(ScrollView(this).apply { addView(words) }, box(222, 112, 1480, 872))
        }
    }

    fun show() {
        if (words.childCount > 0) return
        for (line in context.assets.open("credits.txt").bufferedReader().use { it.readLines() }.filter { it.isNotBlank() }) {
            val heading = line.startsWith("# ")
            val v = if (heading) context.label(38, INK, true, line.drop(2)) else context.label(30, QUIET, false, line).apply { setLineSpacing(0f, 1.25f); hyphenationFrequency = Layout.HYPHENATION_FREQUENCY_NONE }
            words.addView(v, LinearLayout.LayoutParams(FILL, WRAP).apply { topMargin = context.px(if (heading) 36 else 12) })
        }
    }
}
