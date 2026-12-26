package us.areaz.elliptical.worlds

import android.annotation.SuppressLint
import android.content.Context
import android.opengl.GLES20.*
import android.opengl.GLSurfaceView
import android.view.Choreographer
import us.areaz.elliptical.Hub
import us.areaz.elliptical.machine.Live
import us.areaz.elliptical.ride.Ride

/** A moving 3D world. It goes at the rider's speed and tilts with the ramp.
 * [ready] is called at the first picture, [failed] when this machine can't show it. Both on the main thread. */
@SuppressLint("ViewConstructor")
class WorldView(context: Context, val world: World, private val ready: () -> Unit, private val failed: (String) -> Unit) : GLSurfaceView(context) {
    private val land = (if (world.place) ::PlaceRenderer else ::LandRenderer)(context.assets, world, { post(ready) }, { why -> post { failed(why) } })
    /** The loop, once a real place is showing. */
    val trail get() = (land as? PlaceRenderer)?.trail
    private var running = false
    private var skip = false
    private val tick = object : Choreographer.FrameCallback {
        override fun doFrame(at: Long) {
            if (!running) return
            // Every other screen refresh: 30 pictures a second is plenty, and leaves the machine time for the ride.
            skip = !skip
            if (!skip && land.wanted) requestRender()
            Choreographer.getInstance().postFrameCallback(this)
        }
    }

    init {
        setEGLContextClientVersion(3)
        setEGLConfigChooser(8, 8, 8, 0, 16, 0)
        // Drawn at half size and stretched by the screen hardware.
        holder.setFixedSize(960, 494)
        // Memory goes back to the show when another app is in front.
        preserveEGLContextOnPause = false
        setRenderer(land)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    fun show(ride: Ride, live: Live?) {
        val riding = ride.phase == Ride.Phase.RIDING
        land.follow(ride.along + Hub.ahead, if (riding) ride.mph(live?.rpm ?: 0.0) * Ride.METRES_PER_MILE / 3600 else 0.0, live?.ramp)
    }

    fun run(on: Boolean) {
        if (on == running) return
        running = on
        if (on) { land.wake(); Choreographer.getInstance().postFrameCallback(tick) }
    }
}
