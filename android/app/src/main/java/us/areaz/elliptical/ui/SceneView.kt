package us.areaz.elliptical.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Shader
import android.view.View

/** Still hills, for behind the ride while there is no 3D world to show. Kept as a picture, so it is drawn only once.
 * As a [banner] it is a rounded strip across the hills, pale on the left for words. */
class SceneView(context: Context, private val banner: Boolean = false) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val path = Path()

    init {
        setLayerType(LAYER_TYPE_HARDWARE, null)
        if (banner) { background = context.plate(Color.WHITE, 36); clipToOutline = true }
    }

    override fun onDraw(c: Canvas) {
        if (banner) { c.scale(width / 1920f, width / 1920f); c.translate(0f, -430f) } else c.scale(width / 1920f, height / 987f)
        paint.shader = LinearGradient(0f, 0f, 0f, 760f,
            intArrayOf(Color.rgb(0x4D, 0xB5, 0xFF), Color.rgb(0xA9, 0xDE, 0xFF), Color.rgb(0xFF, 0xE9, 0xC2)),
            floatArrayOf(0f, 0.6f, 1f), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, 1920f, 987f, paint)
        paint.shader = null

        paint.color = Color.rgb(0x9C, 0xAC, 0xF3)
        path.rewind()
        path.moveTo(0f, 660f)
        for ((x, y) in PEAKS) path.lineTo(x, y)
        close(c)

        paint.color = Color.rgb(0x3C, 0xC4, 0x8D)
        path.rewind()
        path.moveTo(0f, 742f)
        path.cubicTo(300f, 662f, 520f, 762f, 820f, 712f)
        path.cubicTo(1120f, 662f, 1400f, 652f, 1920f, 742f)
        close(c)

        paint.color = Color.rgb(0x1F, 0xA3, 0x74)
        path.rewind()
        path.moveTo(0f, 832f)
        path.cubicTo(420f, 762f, 760f, 852f, 1140f, 802f)
        path.cubicTo(1520f, 752f, 1660f, 772f, 1920f, 822f)
        close(c)
        if (!banner) return
        paint.color = Color.BLACK
        paint.shader = LinearGradient(0f, 0f, 1300f, 0f, Color.argb(240, 255, 255, 255), Color.argb(0, 255, 255, 255), Shader.TileMode.CLAMP)
        c.drawRect(0f, 0f, 1920f, 987f, paint)
        paint.shader = null
    }

    private fun close(c: Canvas) {
        path.lineTo(1920f, 987f); path.lineTo(0f, 987f); path.close()
        c.drawPath(path, paint)
    }

    private companion object {
        val PEAKS = listOf(190f to 532f, 330f to 612f, 520f to 442f, 700f to 592f, 880f to 502f,
            1080f to 632f, 1290f to 472f, 1480f to 602f, 1690f to 492f, 1920f to 622f)
    }
}
