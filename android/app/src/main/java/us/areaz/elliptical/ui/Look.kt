package us.areaz.elliptical.ui

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import java.util.Locale
import kotlin.math.roundToInt

val PAPER = Color.rgb(0xF3, 0xF2, 0xFA)
val CARD = Color.WHITE
/** Cards over the scenery let a little of it through. */
val GLASS = Color.argb(0xDB, 0xFF, 0xFF, 0xFF)
val INK = Color.rgb(0x1D, 0x18, 0x38)
val QUIET = Color.rgb(0x67, 0x62, 0x7E)
val VIOLET = Color.rgb(0x6B, 0x3D, 0xF0)
val ORANGE = Color.rgb(0xE8, 0x64, 0x0C)
val BLUE = Color.rgb(0x0A, 0x7F, 0xD6)
val RED = Color.rgb(0xE8, 0x36, 0x4A)

/** Tiles run from the first colour to the second. */
val VIOLETS = intArrayOf(Color.rgb(0x8A, 0x5B, 0xFF), Color.rgb(0x5A, 0x2B, 0xE0))
val GREENS = intArrayOf(Color.rgb(0x19, 0xB8, 0x84), Color.rgb(0x0A, 0x8F, 0x6A))
val BLUES = intArrayOf(Color.rgb(0x35, 0xA2, 0xFF), Color.rgb(0x0B, 0x6B, 0xD0))
val ORANGES = intArrayOf(Color.rgb(0xFF, 0x8A, 0x34), Color.rgb(0xE3, 0x54, 0x0A))

/** For the bar's edge: blue downhill, then warmer as it gets steeper. */
fun steepness(incline: Double) = when {
    incline < 0 -> BLUES[0]
    incline < 3 -> GREENS[0]
    incline < 8 -> ORANGES[0]
    else -> RED
}

fun faded(colour: Int, alpha: Int) = Color.argb(alpha, Color.red(colour), Color.green(colour), Color.blue(colour))

val BOLD: Typeface = Typeface.create("sans-serif", Typeface.BOLD)
val MEDIUM: Typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)

/** Sizes are for the console's 1920-wide screen and scale with the width. */
fun Context.px(n: Number) = (n.toFloat() * resources.displayMetrics.widthPixels / 1920f).roundToInt()

fun Context.plate(colour: Int, corner: Int, edge: Int? = null) = GradientDrawable().apply {
    setColor(colour)
    cornerRadius = px(corner).toFloat()
    if (edge != null) setStroke(px(3), edge)
}

fun Context.tile(colours: IntArray, corner: Int) =
    GradientDrawable(GradientDrawable.Orientation.TL_BR, colours).apply { cornerRadius = px(corner).toFloat() }

const val WRAP = LinearLayout.LayoutParams.WRAP_CONTENT
const val FILL = LinearLayout.LayoutParams.MATCH_PARENT

fun Context.label(size: Int, colour: Int, bold: Boolean = true, words: String = "") = TextView(this).apply {
    text = words
    setTextSize(TypedValue.COMPLEX_UNIT_PX, px(size).toFloat())
    setTextColor(colour)
    typeface = if (bold) BOLD else MEDIUM
    fontFeatureSettings = "tnum"
    includeFontPadding = false
}

fun Context.button(words: String, size: Int, back: Int, front: Int, corner: Int, edge: Int? = null, tapped: () -> Unit) = Button(this).apply {
    text = words
    isAllCaps = false
    setTextSize(TypedValue.COMPLEX_UNIT_PX, px(size).toFloat())
    setTextColor(front)
    typeface = BOLD
    stateListAnimator = null
    includeFontPadding = false
    minWidth = 0; minimumWidth = 0; minHeight = 0; minimumHeight = 0
    setPadding(px(30), 0, px(30), 0)
    background = RippleDrawable(ColorStateList.valueOf(faded(INK, 50)), plate(back, corner, edge), null)
    setOnClickListener { tapped() }
}

fun Context.column(vararg views: View) = LinearLayout(this).apply {
    orientation = LinearLayout.VERTICAL
    gravity = Gravity.CENTER_HORIZONTAL
    views.forEach { addView(it) }
}

fun Context.box(x: Int, y: Int, w: Int, h: Int) = FrameLayout.LayoutParams(px(w), px(h)).apply { leftMargin = px(x); topMargin = px(y) }

/** Setting the same words again would lay the screen out again for nothing. */
fun put(t: TextView, words: String) { if (t.text.toString() != words) t.text = words }

fun showIf(v: View, on: Boolean) { v.visibility = if (on) View.VISIBLE else View.GONE }

fun enable(b: Button, on: Boolean) { b.isEnabled = on; b.alpha = if (on) 1f else 0.4f }

fun two(x: Double): String = String.format(Locale.US, "%.2f", x)
