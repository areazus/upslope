package us.areaz.elliptical

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.WindowManager
import us.areaz.elliptical.ride.Ride.Phase
import us.areaz.elliptical.storage.Store
import us.areaz.elliptical.ui.BarView

/** Keeps the ride going while another app is in front, and shows the bar over it. */
class RideService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val watcher = { update() }
    private var bar: BarView? = null
    private val tick = object : Runnable {
        override fun run() { look(); main.postDelayed(this, 10_000) }
    }

    override fun onBind(i: Intent?) = null

    override fun onCreate() {
        super.onCreate()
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

    /** Away from the app: let go when nobody has pedalled for a while, and try again after a lost connection. */
    private fun look() {
        // Left standing, a ride ends by itself, or the next person would add to it.
        if (Hub.ride.phase == Phase.PAUSED && SystemClock.elapsedRealtime() - Hub.lastMoved > PAUSED_MS) {
            Log.i(TAG, "paused for a while, finishing the ride")
            return Hub.finish()
        }
        if (Hub.screenShowing || Hub.machine?.resting == true) return
        val still = SystemClock.elapsedRealtime() - maxOf(Hub.lastMoved, Hub.leftAt)
        if (still > IDLE_MS) { Log.i(TAG, "no pedalling for a while, letting go"); stopSelf() }
        else if (Hub.machine == null && Hub.demo == null) Hub.connect(this, again = true)
    }

    private fun update() {
        // After a finished ride there is nothing to show, but the next ride may start under a show.
        val over = Hub.ride.phase == Phase.DONE && Hub.machine?.resting != true
        val wanted = !Hub.screenShowing && !over && Settings.canDrawOverlays(this)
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
        super.onDestroy()
    }

    companion object {
        const val STOP = "us.areaz.elliptical.STOP"
        /** Without pedalling for this long, away from the app, the machine is let go. */
        const val IDLE_MS = 10 * 60_000L
        /** A ride paused this long ends. Sooner than the controller's own 10 minutes, so it is still in Pause and can be wound down. */
        const val PAUSED_MS = 8 * 60_000L
    }
}
