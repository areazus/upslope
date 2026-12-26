package us.areaz.elliptical.ui

import android.content.Context
import android.graphics.Color
import android.view.Gravity
import us.areaz.elliptical.storage.Rider

private val BADGES = listOf(GREENS, VIOLETS, ORANGES, BLUES, intArrayOf(Color.rgb(0xF4, 0x4E, 0x8C), Color.rgb(0xC4, 0x1E, 0x62)))

internal fun Context.badge(r: Rider, size: Int) = label(size / 2, Color.WHITE, true, r.initial).apply {
    gravity = Gravity.CENTER
    background = tile(BADGES[if (r.id == 0) 0 else 1 + (r.colour - 1).mod(BADGES.size - 1)], size / 2)
}
