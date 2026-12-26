package us.areaz.elliptical.ui

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.pm.PackageManager
import android.graphics.BitmapFactory
import android.view.View
import android.widget.ImageView
import us.areaz.elliptical.Hub

private const val CAMERA = 1

/** The menu behind five quick taps on the rider. */
class HiddenMenu(private val activity: Activity, private val root: View, private val change: () -> Unit) {
    private val taps = ArrayDeque<Long>()

    /** A tap anywhere on the screen, [onRider] or not. */
    fun tapped(onRider: Boolean, at: Long) {
        if (!onRider) return taps.clear()
        taps.addLast(at)
        while (at - taps.first() > 4000) taps.removeFirst()
        if (taps.size < 5) return
        taps.clear()
        open()
    }

    private fun open() {
        AlertDialog.Builder(activity)
            .setTitle("Hidden menu")
            .setItems(arrayOf(if (Hub.film == null) "Change world" else "Change video", "Reset controller", "Test camera")) { _, i ->
                when (i) {
                    0 -> change()
                    1 -> resetController()
                    else -> if (activity.checkSelfPermission(Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED) photo()
                        else activity.requestPermissions(arrayOf(Manifest.permission.CAMERA), CAMERA)
                }
            }
            .setNegativeButton("Close", null)
            .show()
    }

    private fun resetController() {
        AlertDialog.Builder(activity)
            .setTitle("Reset controller?")
            .setMessage("This puts the machine's controller back in idle and reconnects. Resistance and the fan may go to 0. The ramp stays where it is.")
            .setPositiveButton("Reset controller") { _, _ -> Hub.resetController(activity) }
            .setNegativeButton("Cancel", null)
            .show()
    }

    fun permission(code: Int, results: IntArray) {
        if (code == CAMERA && results.firstOrNull() == PackageManager.PERMISSION_GRANTED) photo()
    }

    /** One photo, shown here so it's clear what the camera sees. */
    private fun photo() {
        val wait = AlertDialog.Builder(activity).setTitle("Look at the screen").setMessage("Taking one photo in a few seconds.").setCancelable(false).show()
        root.postDelayed({
            Shot(activity) { file, problem ->
                if (activity.isDestroyed) return@Shot
                wait.dismiss()
                val b = AlertDialog.Builder(activity).setPositiveButton("Close", null)
                if (file == null) b.setTitle("No photo").setMessage(problem)
                else b.setTitle("What the camera sees").setView(ImageView(activity).apply {
                    setImageBitmap(BitmapFactory.decodeFile(file.path)); adjustViewBounds = true; maxHeight = activity.px(600)
                }).setNegativeButton("Delete photo") { _, _ -> file.delete() }
                b.show()
            }.take()
        }, 1500)
    }
}
