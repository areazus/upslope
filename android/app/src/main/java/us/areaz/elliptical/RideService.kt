package us.areaz.elliptical

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import us.areaz.elliptical.ride.Ride.Phase
import us.areaz.elliptical.storage.Store
import us.areaz.elliptical.ui.BarView

/** Keeps the ride going while another app is in front, and shows the bar over it. While the screen is dark it keeps listening to the machine, and wakes the screen when someone gets on. */
class RideService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val watcher = { update() }
    private var bar: BarView? = null
    private lateinit var power: PowerManager
    /** The machine can't be heard while the processor sleeps. */
    private lateinit var listening: PowerManager.WakeLock
    private lateinit var wake: PowerManager.WakeLock
    private val waker = Waker()
    private val tick = object : Runnable {
        override fun run() { look(); main.postDelayed(this, 10_000) }
    }

    override fun onBind(i: Intent?) = null

    @SuppressLint("WakelockTimeout") // Held for as long as the service runs.
    @Suppress("DEPRECATION") // Still the way for a service to light the screen on Android 9.
    override fun onCreate() {
        super.onCreate()
        power = getSystemService(PowerManager::class.java)
        listening = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "upslope:listening").apply { acquire() }
        wake = power.newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "upslope:wake").apply { setReferenceCounted(false) }
        Store.load(this)
        val notes = getSystemService(NotificationManager::class.java)
        notes.createNotificationChannel(NotificationChannel("ride", "Ride", NotificationManager.IMPORTANCE_LOW))
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 0, Intent(this, RideService::class.java).setAction(STOP), PendingIntent.FLAG_IMMUTABLE)
        startForeground(1, Notification.Builder(this, "ride")
            .setSmallIcon(R.drawable.ic_ride)
            .setContentTitle("Connected to the elliptical")
            .setContentText("Your ride shows over other apps.")
            .setContentIntent(open)
            .addAction(Notification.Action.Builder(null, "Stop", stop).build())
            .build())
        Hub.watch(watcher)
        main.postDelayed(tick, 10_000)
    }

    override fun onStartCommand(i: Intent?, flags: Int, id: Int): Int {
        if (i?.action == STOP) stopSelf()
        return START_NOT_STICKY
    }

    /** Away from the app: ends a ride left standing, and tries again after a lost connection. */
    private fun look() {
        // Left standing, a ride ends by itself, or the next person would add to it.
        if (Hub.ride.phase == Phase.PAUSED && SystemClock.elapsedRealtime() - Hub.lastMoved > PAUSED_MS) {
            Log.i(TAG, "paused for a while, finishing the ride")
            return Hub.finish()
        }
        if (Hub.screenShowing || Hub.machine?.resting == true) return
        if (Hub.machine == null && Hub.demo == null) Hub.connect(this, again = true)
    }

    private fun update() {
        val dark = !power.isInteractive
        Hub.live?.let { if (waker.check(dark, it.rpm, it.incline, it.level)) { Log.i(TAG, "someone is at the machine, waking the screen"); wake.acquire(3000) } }
        // After a finished ride there is nothing to show, but the next ride may start under a show.
        val over = Hub.ride.phase == Phase.DONE && Hub.machine?.resting != true
        val idle = SystemClock.elapsedRealtime() - maxOf(Hub.lastMoved, Hub.leftAt) > IDLE_MS
        val wanted = !dark && !idle && !Hub.screenShowing && !over && Settings.canDrawOverlays(this)
        val windows = getSystemService(WindowManager::class.java)
        if (wanted && bar == null) {
            val v = BarView(this)
            // Touches beside the bar still reach the app underneath.
            v.contentDescription = "Open Upslope"
            v.setOnClickListener {
                startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            windows.addView(v, WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT,
            ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; title = "Elliptical bar" })
            bar = v
        } else if (!wanted) removeBar()
        bar?.show(Hub.ride, Hub.live, Hub.message)
        bar?.let {
            // Set on the window itself: keepScreenOn on the view never reached it.
            val p = it.layoutParams as WindowManager.LayoutParams
            val keep = WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
            val flags = if (staysOn(Hub.ride.phase, Hub.live?.rpm)) p.flags or keep else p.flags and keep.inv()
            if (flags != p.flags) { p.flags = flags; windows.updateViewLayout(it, p) }
        }
    }

    private fun removeBar() {
        bar?.let { getSystemService(WindowManager::class.java).removeView(it) }
        bar = null
    }

    override fun onDestroy() {
        main.removeCallbacks(tick)
        Hub.unwatch(watcher)
        removeBar()
        Hub.stopped("Not connected")
        if (wake.isHeld) wake.release()
        listening.release()
        super.onDestroy()
    }

    companion object {
        const val STOP = "us.areaz.elliptical.STOP"
        /** Without pedalling for this long, away from the app, the bar goes away. The machine is still listened to, so pedalling can wake the screen. */
        const val IDLE_MS = 10 * 60_000L
        /** A ride paused this long ends. Sooner than the controller's own 10 minutes, so it is still in Pause and can be wound down. */
        const val PAUSED_MS = 8 * 60_000L
    }
}
