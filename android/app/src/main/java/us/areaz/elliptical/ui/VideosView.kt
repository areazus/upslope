package us.areaz.elliptical.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.Outline
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.net.URL
import kotlin.concurrent.thread
import us.areaz.elliptical.TAG
import us.areaz.elliptical.workouts.Film
import us.areaz.elliptical.workouts.Workout

/** The videos we have picked, each with its plan. */
@SuppressLint("ViewConstructor")
class VideosView(context: Context, back: () -> Unit, private val start: (Film) -> Unit) : FrameLayout(context) {
    private val pictures = LinkedHashMap<Workout, ImageView>()
    private val cards = Workout.ALL.associateWith { context.card(it) }
    private val rows = LinearLayout(context).apply { orientation = LinearLayout.VERTICAL }
    private val scroll = ScrollView(context)
    private val chips = HashMap<String, TextView>()
    private var fetching = false

    init {
        with(context) {
            setBackgroundColor(PAPER); isClickable = true
            addView(button("Back", 30, CARD, INK, 38) { back() }, box(40, 16, 150, 76))
            addView(label(48, INK, true, "Video guided workouts"), box(222, 22, 700, 64))
            addView(LinearLayout(this).apply {
                gravity = Gravity.END
                for (name in LENGTHS.keys) addView(button(name, 28, CARD, INK, 38) { only(name) }.also { chips[name] = it }, LinearLayout.LayoutParams(WRAP, px(76)).apply { leftMargin = px(14) })
            }, box(930, 16, 950, 76))
            addView(scroll.apply { isVerticalScrollBarEnabled = false; addView(rows) }, box(110, 112, 1770, 872))
        }
        only(LENGTHS.keys.first())
    }

    private fun only(name: String) {
        for ((n, c) in chips) { c.background = context.plate(if (n == name) VIOLET else CARD, 38); c.setTextColor(if (n == name) Color.WHITE else INK) }
        for (i in 0 until rows.childCount) (rows.getChildAt(i) as LinearLayout).removeAllViews()
        rows.removeAllViews()
        for (three in cards.filterKeys { it.minutes in LENGTHS.getValue(name) }.values.chunked(3)) rows.addView(LinearLayout(context).apply {
            for (c in three) addView(c, LinearLayout.LayoutParams(context.px(570), context.px(560)).apply { rightMargin = context.px(27) })
        }, LinearLayout.LayoutParams(FILL, WRAP).apply { bottomMargin = context.px(27) })
        scroll.scrollTo(0, 0)
    }

    private fun Context.card(w: Workout) = FrameLayout(this).apply {
        background = plate(CARD, 30)
        contentDescription = "${w.title}, ${w.minutes} minutes, ${w.grade}"
        setOnClickListener { start(Film(w.video, w.title, w)) }
        addView(ImageView(context).apply {
            setBackgroundColor(Color.rgb(0xDD, 0xE6, 0xEE)); scaleType = ImageView.ScaleType.CENTER_CROP; clipToOutline = true; pictures[w] = this
            outlineProvider = object : ViewOutlineProvider() { override fun getOutline(v: View, o: Outline) = o.setRoundRect(0, 0, v.width, v.height, px(20).toFloat()) }
        }, box(20, 20, 530, 298))
        addView(label(34, INK, true, w.title).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, box(26, 332, 520, 46))
        addView(label(24, QUIET, false, "${w.by} on YouTube").apply { maxLines = 1 }, box(26, 378, 520, 34))
        val (front, back) = when (w.grade) { "Beginner" -> Color.rgb(0x0B, 0x7A, 0x55) to Color.rgb(0xDD, 0xF5, 0xEB); "Medium" -> BLUE to Color.rgb(0xDC, 0xEE, 0xFC); else -> Color.rgb(0xB8, 0x4A, 0x00) to Color.rgb(0xFF, 0xE9, 0xD6) }
        addView(label(26, VIOLET, true, "${w.minutes} min").apply { gravity = Gravity.CENTER; background = plate(Color.rgb(0xEC, 0xE6, 0xFF), 24) }, box(26, 424, 122, 48))
        addView(label(26, front, true, w.grade).apply { gravity = Gravity.CENTER; background = plate(back, 24) }, box(162, 424, 150, 48))
        addView(PlanView(context).apply { show(w) }, box(26, 486, 518, 54))
    }

    /** The videos' own pictures, one after another, when the page is first seen. */
    fun show() {
        if (fetching) return
        val missing = pictures.filterValues { it.drawable == null }.toList()
        if (missing.isEmpty()) return
        fetching = true
        thread(name = "pictures") {
            for ((w, v) in missing) try {
                val c = URL("https://i.ytimg.com/vi/${w.video}/hqdefault.jpg").openConnection().apply { connectTimeout = 8000; readTimeout = 8000 }
                val small = BitmapFactory.Options().apply { inPreferredConfig = android.graphics.Bitmap.Config.RGB_565 }
                val b = c.getInputStream().use { BitmapFactory.decodeStream(it, null, small) } ?: continue
                post { v.setImageBitmap(b) }
            } catch (e: Exception) { Log.w(TAG, "no picture for ${w.id}: $e") }
            post { fetching = false }
        }
    }

    private companion object { val LENGTHS = linkedMapOf("All" to 0..999, "Up to 16 min" to 0..16, "About 20 min" to 17..24, "Longer" to 25..999) }
}
