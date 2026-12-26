package us.areaz.elliptical.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.TextStyle
import java.util.Locale
import us.areaz.elliptical.Hub
import us.areaz.elliptical.ride.Ride.Phase
import us.areaz.elliptical.ride.clock
import us.areaz.elliptical.storage.Store
import us.areaz.elliptical.storage.Week
import us.areaz.elliptical.workouts.Workout
import us.areaz.elliptical.worlds.World

/** Minutes on each of the last seven days. */
class WeekView(context: Context) : View(context) {
    private var week: Week? = null
    private val u = resources.displayMetrics.widthPixels / 1920f
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val words = Paint(Paint.ANTI_ALIAS_FLAG).apply { textAlign = Paint.Align.CENTER }

    fun show(w: Week) { week = w; contentDescription = w.days.joinToString { "${it.date.dayOfWeek} ${it.minutes} minutes" }; invalidate() }

    override fun onDraw(c: Canvas) {
        val days = week?.days ?: return
        // A short week isn't blown up to look like a long one.
        val most = maxOf(30, days.maxOf { it.minutes })
        val each = width / 7f
        val ground = height - 50 * u
        for ((i, d) in days.withIndex()) {
            val x = i * each + 15 * u
            val w = each - 30 * u
            val today = i == 6
            if (d.minutes > 0) {
                val h = (ground - 46 * u) * d.minutes / most
                fill.color = if (today) VIOLET else Color.rgb(0xC9, 0xBA, 0xFA)
                c.drawRoundRect(x, ground - h, x + w, ground, minOf(16 * u, h / 2), minOf(16 * u, h / 2), fill)
                words.color = INK; words.textSize = 34 * u; words.typeface = BOLD
                c.drawText(d.minutes.toString(), x + w / 2, ground - h - 12 * u, words)
            } else {
                fill.color = faded(INK, 36)
                c.drawRoundRect(x, ground - 8 * u, x + w, ground, 4 * u, 4 * u, fill)
            }
            words.color = if (today) INK else QUIET; words.textSize = 30 * u; words.typeface = MEDIUM
            c.drawText(if (today) "Today" else d.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.US), x + w / 2, height - 8 * u, words)
        }
    }
}

/** The rider's own page, with the programs behind the second tab. */
@SuppressLint("ViewConstructor")
class HomeView(context: Context, shows: View, private val reconnect: () -> Unit, worlds: () -> Unit, private val go: (Page) -> Unit) : FrameLayout(context) {
    private val who = LinearLayout(context)
    private val name = context.label(42, INK)
    private val switch = context.label(27, VIOLET, true, "Switch rider")
    private val tabs = HashMap<Page, TextView>()
    private val home = FrameLayout(context)
    private val programs = FrameLayout(context)
    private val over = context.label(32, VIOLET)
    private val title = context.label(80, INK)
    private val about = context.label(34, INK, false)
    private val start = context.button("", 32, VIOLET, Color.WHITE, 36) { if (lost()) reconnect() else go(Page.RIDE) }
    private val change = context.button("Change program", 32, CARD, VIOLET, 36) { go(Page.PROGRAMS) }
    private val world = context.button("World", 32, CARD, VIOLET, 36) { worlds() }
    private val chart = WeekView(context)
    private val empty = context.label(32, QUIET, false, "Your rides will show up here.")
    private val totals: List<TextView>
    private val names = ArrayList<TextView>()
    private var shown: Any? = null
    /** The word Selected on each program. */
    private val chosen = HashMap<Int, View>()
    private val locked = context.label(34, QUIET, false, "You can change program after this ride.")

    init {
        with(context) {
            setBackgroundColor(PAPER)
            isClickable = true
            who.gravity = Gravity.CENTER_VERTICAL
            who.setOnClickListener { if (idle()) go(Page.WHO) }
            addView(who, box(110, 32, 560, 92))
            addView(LinearLayout(this).apply {
                for ((p, n) in listOf(Page.HOME to "Home", Page.PROGRAMS to "Programs"))
                    addView(button(n, 36, Color.TRANSPARENT, INK, 38) { go(p) }.also { tabs[p] = it }, LinearLayout.LayoutParams(px(if (p == Page.HOME) 190 else 240), px(78)).apply { rightMargin = px(12) })
            }, box(738, 39, 460, 78))
            addView(shows, box(1460, 40, 420, 76))

            val hero = FrameLayout(this)
            hero.addView(SceneView(this, banner = true), LayoutParams(FILL, FILL))
            hero.addView(LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                gravity = Gravity.CENTER_VERTICAL
                addView(over); addView(title); addView(about)
                addView(LinearLayout(context).apply {
                    addView(start, LinearLayout.LayoutParams(WRAP, px(76)).apply { rightMargin = px(20) })
                    addView(change, LinearLayout.LayoutParams(WRAP, px(76)).apply { rightMargin = px(20) })
                    addView(world, LinearLayout.LayoutParams(WRAP, px(76)))
                }, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = px(22) })
            }, box(50, 0, 1200, 330))
            home.addView(hero, box(110, 150, 1770, 330))

            home.addView(FrameLayout(this).apply {
                background = plate(CARD, 34)
                addView(label(36, INK, true, "Last 7 days"), box(40, 28, 500, 46))
                addView(label(30, QUIET, false, "minutes").apply { gravity = Gravity.END }, box(790, 32, 300, 46))
                addView(chart, box(25, 76, 1080, 344))
                addView(empty.apply { gravity = Gravity.CENTER }, box(25, 150, 1080, 160))
            }, box(110, 504, 1130, 440))
            totals = listOf("rides" to VIOLETS, "laps" to GREENS, "miles" to BLUES, "time" to ORANGES).mapIndexed { i, (n, colours) ->
                val number = label(68, Color.WHITE)
                home.addView(column(number, label(32, Color.WHITE, false, n).also(names::add)).apply {
                    gravity = Gravity.CENTER_VERTICAL or Gravity.START
                    background = tile(colours, 34)
                    setPadding(px(34), 0, 0, 0)
                }, box(1264 + i % 2 * 312, 504 + i / 2 * 224, 304, 216))
                number
            }
            this@HomeView.addView(home, LayoutParams(FILL, FILL))

            fun program(i: Int, front: Int, tapped: () -> Unit, v: FrameLayout, w: Int) = v.apply {
                setOnClickListener { if (idle()) tapped() }
                addView(label(32, front, true, "Selected").apply { gravity = Gravity.END; chosen[i] = this }, box(w - 246, 40, 200, 44))
            }
            programs.addView(program(0, VIOLET, { Hub.choose(null) }, FrameLayout(this).apply {
                background = plate(Color.rgb(0xEC, 0xE6, 0xFF), 34, VIOLET)
                addView(label(48, INK, true, "Manual"), box(46, 36, 900, 60)); addView(label(32, QUIET, false, "You set incline and resistance."), box(46, 102, 1200, 46))
            }, 1770), box(110, 160, 1770, 176))
            programs.addView(program(1, Color.WHITE, { go(Page.VIDEOS) }, FrameLayout(this).apply {
                background = tile(VIOLETS, 34)
                addView(label(54, Color.WHITE, true, "Video guided workouts"), box(46, 40, 780, 70)); addView(label(33, Color.WHITE, false, "Follow a trainer. Resistance and incline change by themselves."), box(46, 114, 1020, 50))
                addView(PlanView(context, onDark = true).apply { show(Workout.ALL.first { it.id == "intervals-20" }) }, box(46, 200, 1008, 126))
                addView(button("Pick a video", 32, Color.WHITE, VIOLET, 38) { if (idle()) go(Page.VIDEOS) }, box(46, 364, 300, 76))
            }, 1100), box(110, 364, 1100, 470))
            programs.addView(program(2, VIOLET, { go(Page.FIND) }, FrameLayout(this).apply {
                background = plate(CARD, 34)
                addView(label(54, INK, true, "YouTube"), box(46, 40, 340, 70)); addView(label(33, QUIET, false, "Ride along to any video.\nYou set incline and resistance."), box(46, 114, 570, 100))
                addView(button("Find a video", 32, VIOLET, Color.WHITE, 38) { if (idle()) go(Page.FIND) }, box(46, 364, 300, 76))
            }, 642), box(1238, 364, 642, 470))
            programs.addView(locked, box(110, 868, 1200, 50))
            programs.addView(button("Credits", 30, Color.TRANSPARENT, VIOLET, 38) { go(Page.CREDITS) }, box(1700, 855, 180, 76))
            this@HomeView.addView(programs, LayoutParams(FILL, FILL))
            // The header stays on top of both.
            who.bringToFront()
        }
    }

    private fun idle() = Hub.ride.phase == Phase.READY || Hub.ride.phase == Phase.DONE

    /** Mid-ride, the ride's own screen has the button. */
    private fun lost() = idle() && Hub.live == null && Hub.canRetry

    fun show(page: Page) {
        val going = !idle()
        val message = Hub.message ?: Hub.live?.note
        val rider = Hub.rider
        over.text = when { Hub.demo != null -> "Demo, not real rides"; going -> "Ride in progress"; else -> "Next ride" }
        title.text = if (going) clock(Hub.ride.elapsedMs) else Hub.film?.title ?: "Manual"
        about.text = if (!going && message != null) message else if (Hub.film?.plan != null) "The workout sets incline and resistance. You can change them." else "You set incline and resistance."
        start.text = if (lost()) "Reconnect" else if (going) "Back to your ride" else "Start ride"
        change.visibility = if (going) GONE else VISIBLE
        world.visibility = if (going || Hub.film != null) GONE else VISIBLE
        for ((k, v) in chosen) v.visibility = if (k == when { Hub.film == null -> 0; Hub.film?.plan != null -> 1; else -> 2 }) VISIBLE else GONE
        locked.visibility = if (going) VISIBLE else GONE
        world.text = "World: ${World.of(Store.world)?.title ?: "Still hills"}"
        switch.visibility = if (going) GONE else VISIBLE
        home.visibility = if (page == Page.HOME) VISIBLE else GONE
        programs.visibility = if (page == Page.PROGRAMS) VISIBLE else GONE

        val rides = Hub.history
        val today = LocalDate.now()
        // Called four times a second, so only do the rest when something changed.
        val now = listOf(page, rider, today, rides.size, rides.lastOrNull()?.ms)
        if (now == shown) return
        shown = now
        for ((p, t) in tabs) {
            t.background = context.plate(if (p == page) VIOLET else Color.TRANSPARENT, 38)
            t.setTextColor(if (p == page) Color.WHITE else INK)
        }
        name.text = rider.name
        who.removeAllViews()
        (name.parent as? ViewGroup)?.removeAllViews()
        who.addView(context.badge(rider, 84), LinearLayout.LayoutParams(context.px(84), context.px(84)))
        who.addView(context.column(name, switch).apply { gravity = Gravity.START }, LinearLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = context.px(20) })
        val w = Week(rides, today, ZoneId.systemDefault())
        chart.show(w)
        empty.visibility = if (w.rides == 0) VISIBLE else GONE
        val m = w.ms / 60000
        val text = listOf(w.rides.toString(), w.laps.toString(), String.format(Locale.US, "%.1f", w.miles), if (m >= 60) "${m / 60}h ${m % 60}m" else "${m}m")
        for ((t, s) in totals.zip(text)) t.text = s
        names[0].text = if (w.rides == 1) "ride" else "rides"
        names[1].text = if (w.laps == 1) "lap" else "laps"
    }
}
