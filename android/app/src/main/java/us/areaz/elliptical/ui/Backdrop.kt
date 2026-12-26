package us.areaz.elliptical.ui

import android.app.Activity
import android.util.Log
import android.view.View
import android.widget.FrameLayout
import android.widget.TextView
import us.areaz.elliptical.Hub
import us.areaz.elliptical.TAG
import us.areaz.elliptical.machine.Live
import us.areaz.elliptical.ride.Ride
import us.areaz.elliptical.storage.Store
import us.areaz.elliptical.worlds.World
import us.areaz.elliptical.worlds.WorldView

private const val TRYING = "trying the world"

/** What's behind the ride: the chosen 3D world while it can be seen, and the still [scene] until it is up or when it can't be shown.
 * The world's view goes at the bottom of [root]. */
class Backdrop(private val activity: Activity, private val root: FrameLayout, private val scene: SceneView,
               private val track: LapView, private val credit: TextView, private val changed: () -> Unit) {
    private var world: WorldView? = null
    private var ready = false
    /** Set when the 3D world couldn't be shown, until someone picks it again. */
    private var trouble = false
    private val settled = Runnable { settle() }

    fun onStart() { world?.onResume() }
    fun onStop() { world?.run(false); world?.onPause() }
    fun onDestroy() { root.removeCallbacks(settled) }

    /** Someone picked a world, so one that failed gets another chance. */
    fun retry() { trouble = false }

    /** The 3D world runs only while it can be seen. */
    fun show(ride: Ride, l: Live?, visible: Boolean) {
        val pick = World.of(Store.world).takeIf { Hub.film == null && !trouble && !loadedBadly() }
        if (world != null && world?.world !== pick) drop()
        val seen = pick != null && visible
        if (seen && world == null) {
            // Cleared after 6 good seconds. If it's still there next time, the app died trying.
            activity.getPreferences(Activity.MODE_PRIVATE).edit().putBoolean(TRYING, true).commit()
            root.postDelayed(settled, 6_000)
            ready = false
            world = WorldView(activity, pick!!, { ready = true; changed() }, { trouble = true; settle(); changed() })
            root.addView(world, 0, FrameLayout.LayoutParams(FILL, FILL))
        }
        world?.let {
            it.visibility = if (seen) View.VISIBLE else View.INVISIBLE
            it.show(ride, l)
            it.run(seen)
        }
        val trail = if (seen && ready) world?.trail else null
        track.follow(trail)
        // The maps ask to be named wherever they are shown.
        if (trail != null && credit.text.isEmpty()) credit.text = trail.credits.joinToString("   ") { it.substringBefore(", ") }
        showIf(credit, trail != null)
        scene.visibility = if (seen && ready) View.INVISIBLE else View.VISIBLE
    }

    private fun drop() {
        world?.let { it.run(false); it.onPause(); root.removeView(it) }
        world = null
        ready = false
    }

    /** The world is fine, or the app is being left in good order, which isn't a crash. */
    fun settle() { activity.getPreferences(Activity.MODE_PRIVATE).edit().putBoolean(TRYING, false).apply() }

    private var checkedBad = false
    private fun loadedBadly(): Boolean {
        if (checkedBad) return false
        checkedBad = true
        if (!activity.getPreferences(Activity.MODE_PRIVATE).getBoolean(TRYING, false)) return false
        Log.w(TAG, "the world didn't settle last time, showing the still hills")
        settle()
        trouble = true
        return true
    }
}
