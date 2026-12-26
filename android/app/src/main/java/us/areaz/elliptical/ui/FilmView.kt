package us.areaz.elliptical.ui

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import us.areaz.elliptical.Hub
import us.areaz.elliptical.machine.Live
import us.areaz.elliptical.machine.Setting
import us.areaz.elliptical.machine.short
import us.areaz.elliptical.ride.Ride
import us.areaz.elliptical.ride.Ride.Phase
import us.areaz.elliptical.ride.clock
import us.areaz.elliptical.workouts.Film

/** A ride along with a video: the player, and beside it, never over it, what to do now and next. */
@SuppressLint("ViewConstructor")
class FilmView(context: Context, private val finish: () -> Unit, private val reconnect: () -> Unit, private val another: () -> Unit) : FrameLayout(context) {
    private var film: Film? = null
    private var player: Player? = null
    private var trouble: String? = null
    private var again = true
    /** Played to its end. Playing it again would start the plan over. */
    private var ended = false
    private val now = context.label(40, Color.WHITE); private val toGo = context.label(112, Color.WHITE); private val pace = context.label(27, Color.WHITE).apply { gravity = Gravity.CENTER }
    private val next = context.label(40, INK); private val nextLevel = context.label(30, BLUE); private val nextRamp = context.label(30, ORANGE); private val nextWord = context.label(30, QUIET, false, "Next")
    private val nowCard: View; private val nextCard: View
    private val title = context.label(44, INK).apply { gravity = Gravity.CENTER }
    private val words = context.label(29, QUIET, false).apply { gravity = Gravity.CENTER }
    private val act = context.button("", 34, VIOLET, Color.WHITE, 46) { doing() }.apply { setPadding(0, 0, 0, 0) }
    private var doing: () -> Unit = {}
    private val message: View
    private val corner = context.label(25, QUIET, false).apply { gravity = Gravity.CENTER; maxLines = 4 }
    private var look = ""

    init {
        with(context) {
            setBackgroundColor(PAPER); isClickable = false
            nowCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; setPadding(px(30), px(26), px(30), px(26))
                addView(label(30, Color.argb(220, 255, 255, 255), false, "Now")); addView(now, LinearLayout.LayoutParams(FILL, px(100)).apply { topMargin = px(8) })
                addView(toGo.apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(FILL, 0, 1f)); addView(label(30, Color.argb(220, 255, 255, 255), false, "to go").apply { gravity = Gravity.CENTER }, LinearLayout.LayoutParams(FILL, px(44)))
                addView(pace.apply { background = plate(Color.argb(50, 255, 255, 255), 33) }, LinearLayout.LayoutParams(FILL, px(66)).apply { topMargin = px(10) })
            }
            nextCard = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_VERTICAL; setPadding(px(30), 0, px(20), 0); background = plate(CARD, 28)
                addView(nextWord); addView(next.apply { maxLines = 1 }, LinearLayout.LayoutParams(FILL, WRAP).apply { topMargin = px(6); bottomMargin = px(8) }); addView(nextLevel); addView(nextRamp)
            }
            message = LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(px(24), 0, px(24), 0)
                addView(title, LinearLayout.LayoutParams(FILL, WRAP)); addView(words, LinearLayout.LayoutParams(FILL, WRAP).apply { topMargin = px(20) })
                addView(act, LinearLayout.LayoutParams(FILL, px(96)).apply { topMargin = px(44) })
            }
            addView(nowCard, box(1382, 146, 338, 424)); addView(nextCard, box(1382, 586, 338, 216)); addView(message, box(1382, 146, 338, 656))
            addView(corner, box(1618, 16, 290, 122))
        }
    }

    /** Builds the player when there is something to see, at the place the video had got to. */
    fun load(f: Film) {
        if (f === film && (player != null || trouble != null)) return
        unload(); film = f
        player = Player(context, f.video, if (Hub.filmAt > 3) Hub.filmAt.toInt() else 0, { at, state -> if (!ended) {
            Hub.filmAt = at
            // Its clock can stop just short of its length.
            if (state == Player.ENDED) { ended = true; Hub.guide?.let { Hub.filmAt = maxOf(at, it.plan.end.toDouble()) } }
        } }, { why, retry -> drop(); trouble = why; again = retry }).also { addView(it, 0, context.box(200, 146, 1166, 656)) }
    }

    private fun drop() { player?.let { removeView(it); it.close() }; player = null }
    fun unload() { drop(); film = null; trouble = null; ended = false }
    fun seek(s: Int) { player?.seek(s) }
    fun onStart(on: Boolean) { player?.let { if (on) it.onResume() else { it.play(false); it.onPause() } } }

    fun show(ride: Ride, l: Live?, showing: Boolean) {
        val f = film ?: return
        val guide = Hub.guide; val at = Hub.filmAt; val over = guide?.over(at) == true
        val riding = ride.phase == Phase.RIDING
        // It waits when the pedals stop, except for the stretches after the riding.
        player?.play(showing && !ended && (riding || over && ride.phase == Phase.PAUSED))
        val why = Hub.message ?: if (l == null) "Getting ready" else null
        when {
            trouble != null -> say("bad", "No video", trouble!!, if (again) "Try again" else "Find another") { if (again) { trouble = null; load(f) } else another() }
            why != null -> say("bad", if (Hub.canRetry) "Not connected" else "One moment", why, if (Hub.canRetry) "Reconnect" else null, reconnect)
            l?.faulted == true -> say("bad", "Needs a reset", l.note ?: "", "Reconnect", reconnect)
            ride.phase == Phase.READY -> say("plain", "Start pedalling", "The video starts with you.", null) {}
            over -> say("good", "Well done", if (riding) "Slow down and stop when you\u2019re ready." else if (ended) "You did the whole workout." else "Step off and stretch with the video.", if (riding) null else "Finish ride", finish)
            ride.phase == Phase.PAUSED -> say("plain", "Paused", "Pedal to carry on. The video waits for you.", "Finish ride", finish)
            ended -> say("plain", "The video is over", "Keep riding, or pick another.", "Find another", another)
            else -> { message.visibility = GONE; look = "" }
        }
        val told = message.visibility == VISIBLE
        val cards = guide != null && !told
        nowCard.visibility = if (cards) VISIBLE else GONE; nextCard.visibility = nowCard.visibility
        // With nothing to say beside it, the video goes in the middle.
        player?.translationX = if (guide == null && !told) context.px(177).toFloat() else 0f
        put(corner, l?.note?.takeIf { !l.faulted } ?: if (Hub.demo != null) "Demo, not a real ride." else "")
        if (cards) {
            val i = guide!!.part(at); val p = guide.plan.parts[i]; val hard = p.level > guide.plan.easy
            val colour = if (p.fast) "fast" else if (hard) "hard" else "easy"
            if (nowCard.tag != colour) { nowCard.tag = colour; nowCard.background = context.tile(if (p.fast) ORANGES else if (hard) BLUES else GREENS, 28) }
            put(now, p.name); put(toGo, clock(((guide.plan.until(i) - at) * 1000).toLong().coerceAtLeast(0))); put(pace, p.pace)
            val n = guide.plan.parts.getOrNull(i + 1)
            put(next, n?.name ?: "Stretch")
            put(nextLevel, if (n == null) "Off the machine" else "Resistance ${guide.goal(Setting.RESISTANCE, i + 1)}"); put(nextRamp, if (n == null) "" else "Incline ${short(guide.goal(Setting.INCLINE, i + 1).toDouble())}")
        }
    }

    private fun say(kind: String, head: String, body: String, button: String?, tapped: () -> Unit) {
        message.visibility = VISIBLE; doing = tapped
        put(title, head); put(words, body); act.visibility = if (button == null) GONE else VISIBLE
        if (button != null) put(act, button)
        val now = "$kind $button"; if (now == look) return
        look = now
        val good = kind == "good"; val end = button == "Finish ride"
        message.background = if (good) context.tile(GREENS, 28) else context.plate(CARD, 28)
        title.setTextColor(if (good) Color.WHITE else INK); words.setTextColor(if (good) Color.WHITE else QUIET)
        act.background = context.plate(if (good) Color.WHITE else if (end) RED else VIOLET, 46); act.setTextColor(if (good) Color.rgb(0x0B, 0x7A, 0x55) else Color.WHITE)
    }

}
