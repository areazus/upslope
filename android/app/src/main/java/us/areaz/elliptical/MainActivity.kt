package us.areaz.elliptical

import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.hardware.usb.UsbManager
import android.os.Bundle
import android.util.Log
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import us.areaz.elliptical.machine.Setting
import us.areaz.elliptical.ride.Ride
import us.areaz.elliptical.ride.Ride.Phase
import us.areaz.elliptical.storage.Store
import us.areaz.elliptical.transport.UsbTransport
import us.areaz.elliptical.ui.BLUE
import us.areaz.elliptical.ui.Backdrop
import us.areaz.elliptical.ui.CARD
import us.areaz.elliptical.ui.CreditsView
import us.areaz.elliptical.ui.FILL
import us.areaz.elliptical.ui.FilmView
import us.areaz.elliptical.ui.FindView
import us.areaz.elliptical.ui.GLASS
import us.areaz.elliptical.ui.GraphView
import us.areaz.elliptical.ui.HiddenMenu
import us.areaz.elliptical.ui.HomeView
import us.areaz.elliptical.ui.INK
import us.areaz.elliptical.ui.LapView
import us.areaz.elliptical.ui.ORANGE
import us.areaz.elliptical.ui.Page
import us.areaz.elliptical.ui.PlanView
import us.areaz.elliptical.ui.QUIET
import us.areaz.elliptical.ui.RED
import us.areaz.elliptical.ui.ReadingsView
import us.areaz.elliptical.ui.RiderView
import us.areaz.elliptical.ui.SceneView
import us.areaz.elliptical.ui.StepperView
import us.areaz.elliptical.ui.SummaryView
import us.areaz.elliptical.ui.VIOLET
import us.areaz.elliptical.ui.VideosView
import us.areaz.elliptical.ui.WRAP
import us.areaz.elliptical.ui.WhoView
import us.areaz.elliptical.ui.WorldPicker
import us.areaz.elliptical.ui.askRider
import us.areaz.elliptical.ui.box
import us.areaz.elliptical.ui.button
import us.areaz.elliptical.ui.column
import us.areaz.elliptical.ui.label
import us.areaz.elliptical.ui.plate
import us.areaz.elliptical.ui.put
import us.areaz.elliptical.ui.px
import us.areaz.elliptical.ui.showIf
import us.areaz.elliptical.ui.two
import us.areaz.elliptical.workouts.Film
import us.areaz.elliptical.workouts.Workout

/** Apps to open from here. The bar goes with you. */
private val SHOWS = listOf("Netflix" to "com.netflix.mediaclient", "Hulu" to "com.hulu.plus")

class MainActivity : Activity() {
    private var page = Page.HOME
    private var phase = Phase.READY
    private lateinit var home: HomeView
    private lateinit var who: WhoView
    private val action = "us.areaz.elliptical.USB_PERMISSION"
    private lateinit var root: FrameLayout
    private lateinit var backdrop: Backdrop
    private lateinit var menu: HiddenMenu
    private lateinit var worlds: WorldPicker
    private lateinit var worldButton: View
    private var started = false
    private var awake = false
    private lateinit var strip: GraphView
    private lateinit var planStrip: PlanView
    private lateinit var stage: FilmView
    private lateinit var videos: VideosView
    private lateinit var find: FindView
    private lateinit var readings: ReadingsView
    /** What a ride with a video has no room for. */
    private lateinit var plain: List<View>
    private var filmed: Boolean? = null
    private lateinit var incline: StepperView
    private lateinit var resistance: StepperView
    private lateinit var pill: TextView
    private lateinit var lap: TextView
    private lateinit var track: LapView
    private lateinit var lapLength: TextView
    private lateinit var credit: TextView
    private lateinit var credits: CreditsView
    private lateinit var veil: View
    private lateinit var finish: Button
    private lateinit var reconnect: Button
    private lateinit var summary: SummaryView

    private val watcher = { render() }

    private val permission = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            if (!Hub.screenShowing || Hub.demo != null) return
            if (i.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)) connect()
            else Hub.stopped("USB permission was not given.")
        }
    }

    override fun onCreate(b: Bundle?) {
        super.onCreate(b)
        window.statusBarColor = Color.BLACK
        fun extra(name: String) = intent.getBooleanExtra(name, false)
        Hub.use(if (extra("demo")) Hub.Demo(extra("realtime"), extra("fault"), extra("drop")) else null)
        Store.load(this)
        intent.getStringExtra("world")?.let(Store::peek)
        if (Hub.demo != null) intent.getStringExtra("video")?.let { v -> Hub.choose(Workout.ALL.find { it.video == v }?.let { Film(it.video, it.title, it) } ?: Film(v, "YouTube video")) }
        phase = Hub.ride.phase
        if (phase != Phase.READY) page = Page.RIDE
        buildUi()
        registerReceiver(permission, IntentFilter(action))
    }

    /** From adb only, to check things without pedalling: am start --ez rest true, or --es ride RIDING, PAUSED or DONE to tell only the controller */
    override fun onNewIntent(i: Intent) {
        super.onNewIntent(i)
        if (Hub.demo != null) { Hub.ahead = i.getIntExtra("ahead", 0).toDouble(); i.getIntExtra("seek", -1).let { if (it >= 0) stage.seek(it) } }
        if (i.getBooleanExtra("rest", false)) Hub.machine?.rest()
        i.getStringExtra("ride")?.let { s -> Phase.values().find { it.name == s }?.let { Hub.machine?.phase(it) } }
    }

    override fun onStart() {
        super.onStart()
        started = true
        backdrop.onStart()
        stage.onStart(true)
        Hub.watch(watcher)
        // Coming back from a show mid-ride lands on the ride.
        if (Hub.ride.phase != Phase.READY) page = Page.RIDE
        Hub.screenShowing = true
        if (Hub.machine == null) connect()
    }

    /** The service carries on with the ride, and shows the bar instead. */
    override fun onStop() {
        started = false
        backdrop.onStop()
        stage.onStart(false)
        find.close()
        // Leaving in good order isn't a crash.
        backdrop.settle()
        Hub.unwatch(watcher)
        Hub.screenShowing = false
        super.onStop()
    }

    override fun onDestroy() {
        backdrop.onDestroy()
        stage.unload(); find.close()
        unregisterReceiver(permission)
        super.onDestroy()
    }

    private fun connect() {
        startForegroundService(Intent(this, RideService::class.java))
        val manager = getSystemService(Context.USB_SERVICE) as UsbManager
        val d = if (Hub.demo == null) UsbTransport.find(manager) else null
        if (d != null && !manager.hasPermission(d)) {
            Hub.waiting("Tap OK to allow the USB connection.")
            manager.requestPermission(d, PendingIntent.getBroadcast(this, 0, Intent(action).setPackage(packageName), 0))
        } else Hub.connect(this)
    }

    /** Whether a tap is where the rider stands, even while the rider is hidden. */
    private fun onRider(x: Float, y: Float): Boolean {
        val guided = Hub.guide != null
        val from = x - if (guided) planStrip.x + planStrip.riderX else strip.x + strip.riderX
        return !(from < -px(170) || from > px(170) || y < (if (guided) planStrip.y else strip.y - px(90)))
    }

    /** From the hidden menu: another world, or another video. */
    private fun change() {
        if (Hub.film == null) { go(Page.RIDE); showIf(worlds, true) } else go(if (Hub.guide != null) Page.VIDEOS else Page.FIND)
    }

    override fun onRequestPermissionsResult(code: Int, permissions: Array<out String>, results: IntArray) {
        super.onRequestPermissionsResult(code, permissions, results)
        menu.permission(code, results)
    }

    private fun go(p: Page) {
        page = p
        if (p == Page.WHO) who.show()
        if (p == Page.VIDEOS) videos.show()
        if (p == Page.CREDITS) credits.show()
        if (p == Page.FIND) find.open() else find.close()
        render()
    }

    /** From the video pages: back to the ride when one is on. */
    private fun back() = go(if (phase == Phase.RIDING || phase == Phase.PAUSED) Page.RIDE else Page.PROGRAMS)

    private fun ride(f: Film) { Log.i(TAG, "riding along with ${f.video}"); showIf(worlds, false); Hub.choose(f); go(Page.RIDE) }

    /** Moves things aside for a video, or puts them back. */
    private fun arrange(film: Film?) {
        val on = film != null
        if (filmed == on) return
        filmed = on
        showIf(stage, on); readings.withLaps(on)
        for (v in plain) showIf(v, !on)
        readings.layoutParams = if (on) box(320, 14, 1280, 122) else box(440, 16, 1040, 122)
        incline.layoutParams = if (on) box(20, 362, 164, 440) else box(20, 372, 164, 456)
        resistance.layoutParams = if (on) box(1736, 362, 164, 440) else box(1736, 372, 164, 456)
        strip.layoutParams = if (on) box(20, 820, 1880, 148) else box(20, 877, 1880, 102)
    }

    @Deprecated("Still what Android 9 calls")
    override fun onBackPressed() {
        if (page == Page.FIND && find.goBack()) return
        if (page == Page.FIND || page == Page.VIDEOS) return back()
        if (page == Page.CREDITS) return go(Page.PROGRAMS)
        if (page == Page.HOME || page == Page.RIDE && phase != Phase.READY) @Suppress("DEPRECATION") super.onBackPressed() else go(Page.HOME)
    }

    private fun render() {
        val ride = Hub.ride
        val l = Hub.live
        val phase = ride.phase
        // Whatever page is up, pedalling starts the ride and brings it to the front.
        if (phase == Phase.RIDING && this.phase != Phase.RIDING) { page = Page.RIDE; find.close() }
        // On the ride screen the first turn of the pedals starts it. Anywhere else, or while picking a world, it takes steady pedalling.
        ride.armed = phase == Phase.READY && page == Page.RIDE && worlds.visibility != View.VISIBLE
        ride.choosing = page == Page.VIDEOS || page == Page.FIND
        // Once a ride is on, only the hidden menu changes the world.
        val under = phase == Phase.RIDING || phase == Phase.PAUSED
        if (under && this.phase != Phase.RIDING && this.phase != Phase.PAUSED) showIf(worlds, false)
        val film = Hub.film
        arrange(film)
        showIf(worldButton, !under && film == null)
        this.phase = phase
        val on = staysOn(phase, l?.rpm)
        if (on != awake) { awake = on; window.setFlags(if (on) WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON else 0, WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
        backdrop.show(ride, l, started && page == Page.RIDE && phase != Phase.DONE)
        showIf(home, page == Page.HOME || page == Page.PROGRAMS)
        showIf(who, page == Page.WHO)
        showIf(videos, page == Page.VIDEOS)
        showIf(find, page == Page.FIND)
        showIf(credits, page == Page.CREDITS)
        if (page == Page.HOME || page == Page.PROGRAMS) home.show(page)
        readings.show(ride, l)
        put(lap, "Lap ${ride.laps + 1}")
        track.show(ride.lapShare)
        put(lapLength, "${two(ride.lap / Ride.METRES_PER_MILE)} mi each")

        val trouble = Hub.message ?: l?.note
        val about = when {
            phase == Phase.READY && trouble == null -> if (l == null) "Getting ready" else "Start pedalling to begin"
            phase == Phase.PAUSED && l != null -> "Paused. Pedal to carry on."
            phase == Phase.RIDING && trouble == null && Hub.demo == null -> "Manual"
            else -> null
        }
        put(pill, listOfNotNull(if (Hub.demo != null) "Demo, not a real ride." else null, about, trouble).joinToString("\n"))
        pill.setTextSize(TypedValue.COMPLEX_UNIT_PX, px(if (phase == Phase.RIDING && trouble == null) 28 else 42).toFloat())

        val canReconnect = if (l == null) Hub.canRetry else l.faulted
        showIf(veil, phase == Phase.PAUSED && film == null)
        showIf(finish, phase == Phase.PAUSED && film == null)
        showIf(reconnect, canReconnect)
        summary.canReconnect(canReconnect)

        for (s in listOf(incline, resistance)) s.show(l, phase == Phase.RIDING)
        val guide = Hub.guide
        showIf(strip, guide == null); showIf(planStrip, guide != null)
        if (guide == null) strip.show(ride, l) else planStrip.show(guide.plan, Hub.filmAt, l, phase == Phase.RIDING)
        if (film == null || phase == Phase.DONE) stage.unload()
        else {
            if (started && page == Page.RIDE) stage.load(film)
            stage.show(ride, l, started && page == Page.RIDE)
        }
        showIf(summary, phase == Phase.DONE)
        if (phase == Phase.DONE) summary.show(ride, l)
    }

    private fun pick(w: String) {
        if (Hub.demo != null) Store.peek(w) else Store.show(w)
        backdrop.retry()
        showIf(worlds, false)
        render()
    }

    private fun buildUi() {
        val rider = RiderView(this)
        val scene = SceneView(this)
        strip = GraphView(this, rider)
        planStrip = PlanView(this, rider)
        stage = FilmView(this, { Hub.finish() }, ::connect) { go(if (Hub.guide != null) Page.VIDEOS else Page.FIND) }
        videos = VideosView(this, ::back, ::ride)
        find = FindView(this, ::back) { ride(Film(it, "YouTube video")) }
        readings = ReadingsView(this)
        pill = label(28, INK).apply {
            background = plate(GLASS, 20)
            gravity = Gravity.CENTER
            setPadding(px(30), px(12), px(30), px(12))
            maxWidth = px(1040)
        }
        reconnect = button("Reconnect", 42, VIOLET, Color.WHITE, 30) { connect() }
        finish = button("Finish ride", 48, RED, Color.WHITE, 32) { Hub.finish() }
        veil = View(this).apply { setBackgroundColor(Color.argb(115, 255, 255, 255)) }
        fun shows() = LinearLayout(this).apply {
            gravity = Gravity.END
            for ((name, app) in SHOWS) {
                packageManager.getLaunchIntentForPackage(app) ?: continue
                addView(button(name, 30, GLASS, INK, 20) {
                    packageManager.getLaunchIntentForPackage(app)?.let(::startActivity)
                }.apply { contentDescription = "Open $name"; setPadding(px(22), 0, px(22), 0) },
                    LinearLayout.LayoutParams(WRAP, px(76)).apply { leftMargin = px(12) })
            }
        }
        track = LapView(this)
        lapLength = label(25, QUIET, false)
        credit = label(20, INK, false).apply { background = plate(GLASS, 10); setPadding(px(12), px(4), px(12), px(4)); visibility = View.GONE }
        lap = label(42, INK).apply { gravity = Gravity.CENTER }
        val laps = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            background = plate(GLASS, 28)
            addView(track, LinearLayout.LayoutParams(px(194), px(118)).apply { topMargin = px(14) })
            addView(lap, LinearLayout.LayoutParams(FILL, WRAP))
            addView(lapLength, LinearLayout.LayoutParams(WRAP, WRAP).apply { topMargin = px(4) })
        }
        val middle = column().apply {
            addView(pill, LinearLayout.LayoutParams(WRAP, WRAP))
            addView(reconnect, LinearLayout.LayoutParams(WRAP, px(100)).apply { topMargin = px(24) })
        }
        summary = SummaryView(this, { page = Page.HOME; Hub.change { Hub.ride.reset() } }, ::connect)
        worlds = WorldPicker(this, ::pick)
        worldButton = button("World", 30, GLASS, INK, 20) { showIf(worlds, worlds.visibility != View.VISIBLE) }
        home = HomeView(this, shows(), ::connect, { go(Page.RIDE); showIf(worlds, true) }, ::go)
        credits = CreditsView(this) { go(Page.PROGRAMS) }
        who = WhoView(this, { Hub.pick(it); go(Page.HOME) }, { askRider(null, ::go) }, { askRider(it, ::go) })
        incline = StepperView(this, Setting.INCLINE, ORANGE)
        resistance = StepperView(this, Setting.RESISTANCE, BLUE)
        root = FrameLayout(this)
        backdrop = Backdrop(this, root, scene, track, credit, ::render)
        menu = HiddenMenu(this, root, ::change)
        root.setOnTouchListener { _, e -> if (e.actionMasked == MotionEvent.ACTION_DOWN) menu.tapped(onRider(e.x, e.y), e.eventTime); false }
        val shows = shows()
        plain = listOf(middle, shows, laps)
        setContentView(root.apply {
            addView(scene, FrameLayout.LayoutParams(FILL, FILL))
            addView(veil, FrameLayout.LayoutParams(FILL, FILL))
            addView(stage.apply { visibility = View.GONE }, FrameLayout.LayoutParams(FILL, FILL))
            addView(readings, box(440, 16, 1040, 122))
            addView(middle, box(440, 152, 1040, 280))
            addView(button("Home", 30, GLASS, INK, 20) { go(Page.HOME) }, box(40, 16, 150, 76))
            addView(worldButton, box(206, 16, 150, 76))
            addView(shows, box(1480, 16, 420, 76))
            addView(laps, box(1650, 108, 250, 232))
            addView(finish, box(750, 442, 420, 124))
            addView(incline, box(20, 372, 164, 456))
            addView(resistance, box(1736, 372, 164, 456))
            addView(strip.apply { background = plate(GLASS, 24) }, box(20, 877, 1880, 102))
            addView(planStrip.apply { background = plate(CARD, 24); visibility = View.GONE }, box(20, 820, 1880, 148))
            addView(credit, FrameLayout.LayoutParams(WRAP, WRAP).apply { leftMargin = px(28); topMargin = px(836) })
            addView(rider, FrameLayout.LayoutParams(px(128), px(116)))
            addView(worlds, box(470, 150, 980, 710))
            addView(summary, FrameLayout.LayoutParams(FILL, FILL))
            addView(home, FrameLayout.LayoutParams(FILL, FILL))
            addView(who, FrameLayout.LayoutParams(FILL, FILL))
            addView(videos, FrameLayout.LayoutParams(FILL, FILL))
            addView(find, FrameLayout.LayoutParams(FILL, FILL))
            addView(credits, FrameLayout.LayoutParams(FILL, FILL))
        })
        render()
    }
}
