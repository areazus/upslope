package us.areaz.elliptical.ui

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.os.SystemClock
import android.view.View
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Someone riding the machine, striding at the real cadence and tilted to where the ramp actually is.
 * Drawn in a 320 by 290 box, with (0, 0) where the machine meets the ground and up being negative. */
class RiderView(context: Context) : View(context) {
    private var angle = 0.6
    private var rpm = 0.0
    private var tilt = 0.0
    private var ramp = 0.0
    private var lastFrame = 0L
    private var scheduled = false
    private val frame = Runnable { scheduled = false; invalidate() }
    private val line = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE; strokeCap = Paint.Cap.ROUND; strokeJoin = Paint.Join.ROUND
    }
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    /** Stands on the ground at (x, y). [slope] is the machine's angle on screen. A cadence of 0 holds the pose. */
    fun place(x: Float, y: Float, slope: Double, incline: Double, cadence: Double) {
        pivotX = width / 2f; pivotY = height.toFloat()
        translationX = x - width / 2f; translationY = y - height
        rotation = -Math.toDegrees(slope).toFloat()
        val moved = slope != tilt || incline != ramp
        tilt = slope
        ramp = incline
        val wasStill = rpm == 0.0
        rpm = if (ValueAnimator.areAnimatorsEnabled()) cadence else 0.0
        if (wasStill && rpm > 0) lastFrame = 0
        if (moved || wasStill && rpm > 0) invalidate()
    }

    override fun onDraw(c: Canvas) {
        val now = SystemClock.uptimeMillis()
        if (rpm > 0 && lastFrame > 0) angle = (angle + rpm / 60000.0 * 2 * PI * min(now - lastFrame, 200)) % (2 * PI)
        lastFrame = now
        c.save()
        c.translate(width / 2f, height.toFloat())
        c.scale(width / 320f, width / 320f)

        // The rider stays closer to upright than the machine does.
        val lean = if (tilt > 0) tilt * 0.7 else tilt * 0.2
        val hipX = -10 + 110 * sin(lean)
        val hipY = -168 + 3 * sin(2 * angle)
        val neckX = hipX + 14 + 74 * sin(lean)
        val neckY = hipY - 72

        side(c, angle + PI, hipX, hipY, neckX, neckY, FAR_MACHINE, FAR_BODY)
        frame(c)
        // Body and head.
        line.color = VIOLET
        line.strokeWidth = 32f
        segment(c, hipX, hipY - 6, neckX - 2, neckY + 14)
        fill.color = VIOLET
        c.drawCircle((neckX + 8).toFloat(), (neckY - 21).toFloat(), 19f, fill)
        line.strokeWidth = 12f
        segment(c, neckX, neckY, neckX + 5, neckY - 8)
        side(c, angle, hipX, hipY, neckX, neckY, MACHINE, VIOLET)
        c.restore()
        // Extra draws from place() must not start a second chain of frames.
        if (rpm > 0 && !scheduled) { scheduled = true; postDelayed(frame, FRAME_MS) }
    }

    /** The parts that don't move. */
    private fun frame(c: Canvas) {
        line.color = MACHINE
        line.strokeWidth = 9f
        segment(c, -132.0, -6.0, 126.0, -6.0)
        // The ramp the front rollers run on rises with the incline.
        line.strokeWidth = 7f
        segment(c, 24.0, -10.0, 118.0, trackY() + 9)
        // Post and screen.
        line.strokeWidth = 11f
        segment(c, 122.0, -8.0, 102.0, -198.0)
        line.strokeWidth = 14f
        segment(c, 90.0, -200.0, 110.0, -220.0)
        line.strokeWidth = 10f
        c.drawCircle(CRANK_X.toFloat(), CRANK_Y.toFloat(), 38f, line)
        fill.color = MACHINE
        c.drawCircle(CRANK_X.toFloat(), CRANK_Y.toFloat(), 8f, fill)
    }

    private fun trackY() = -30 - 1.6 * ramp

    /** One pedal, handle, leg and arm. The pedal rides on a bar from the crank to the ramp, which is what makes its path an ellipse. */
    private fun side(c: Canvas, at: Double, hipX: Double, hipY: Double, neckX: Double, neckY: Double, metal: Int, body: Int) {
        val pinX = CRANK_X + CRANK * cos(at)
        val pinY = CRANK_Y + CRANK * sin(at)
        val endX = pinX + BAR
        val endY = trackY()
        val pedalX = pinX + BAR * ALONG
        val pedalY = pinY + (endY - pinY) * ALONG
        // The handle is hinged above the bar, so its top swings the other way.
        val gripX = 64 - 19 * cos(at)
        val gripY = -200.0

        line.color = metal
        line.strokeWidth = 7f
        segment(c, CRANK_X, CRANK_Y, pinX, pinY)
        segment(c, pinX, pinY, endX, endY)
        path.rewind()
        path.moveTo(endX.toFloat(), endY.toFloat())
        path.lineTo(100f, -92f)
        path.quadTo(92f, -140f, gripX.toFloat(), (gripY - 10).toFloat())
        c.drawPath(path, line)

        line.color = body
        line.strokeWidth = 9f
        segment(c, pedalX - 17, pedalY - 6, pedalX + 21, pedalY - 6)
        line.strokeWidth = 19f
        limb(c, hipX, hipY, pedalX - 8, pedalY - 18, 65.0, 1)
        line.strokeWidth = 12f
        limb(c, neckX - 2, neckY + 10, gripX, gripY, 44.0, -1)
    }

    /** Two equal lengths from one point to another, bent forwards (1, a knee) or backwards (-1, an elbow). */
    private fun limb(c: Canvas, x: Double, y: Double, toX: Double, toY: Double, half: Double, bend: Int) {
        val dx = toX - x
        val dy = toY - y
        val reach = hypot(dx, dy)
        val out = sqrt((half * half - reach * reach / 4).coerceAtLeast(0.0)) * bend
        path.rewind()
        path.moveTo(x.toFloat(), y.toFloat())
        path.lineTo((x + dx / 2 + dy / reach * out).toFloat(), (y + dy / 2 - dx / reach * out).toFloat())
        path.lineTo(toX.toFloat(), toY.toFloat())
        c.drawPath(path, line)
    }

    private fun segment(c: Canvas, x: Double, y: Double, toX: Double, toY: Double) =
        c.drawLine(x.toFloat(), y.toFloat(), toX.toFloat(), toY.toFloat(), line)

    override fun onDetachedFromWindow() { removeCallbacks(frame); scheduled = false; super.onDetachedFromWindow() }

    private companion object {
        const val FRAME_MS = 50L
        const val CRANK_X = -105.0
        const val CRANK_Y = -52.0
        const val CRANK = 30.0
        const val BAR = 180.0
        /** How far along the bar the pedal sits. */
        const val ALONG = 0.6
        val MACHINE = Color.rgb(0x67, 0x62, 0x7E)
        val FAR_MACHINE = Color.rgb(0xB3, 0xAF, 0xC6)
        val FAR_BODY = Color.rgb(0xB1, 0x9A, 0xF5)
    }
}
