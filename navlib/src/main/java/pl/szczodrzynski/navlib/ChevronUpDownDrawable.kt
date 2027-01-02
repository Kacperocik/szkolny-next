package pl.szczodrzynski.navlib

import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.drawable.Drawable
import androidx.annotation.ColorInt
import kotlin.math.min

/**
 * Vertical up/down chevrons (`↕`) with rounded stroke joins/caps.
 */
internal class ChevronUpDownDrawable(
    @ColorInt color: Int,
    strokeWidthPx: Float,
) : Drawable() {

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeWidth = strokeWidthPx
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()

    override fun draw(canvas: Canvas) {
        val b = bounds
        if (b.isEmpty) return
        val w = b.width().toFloat()
        val h = b.height().toFloat()
        val cx = b.exactCenterX()
        val cy = b.exactCenterY()

        val halfW = min(w, h) * 0.28f
        val chevronH = halfW * 0.62f
        val gapFromCenter = h * 0.11f

        path.reset()
        // Upper chevron (^)
        val topBaseY = cy - gapFromCenter
        path.moveTo(cx - halfW, topBaseY)
        path.lineTo(cx, topBaseY - chevronH)
        path.lineTo(cx + halfW, topBaseY)

        // Lower chevron (v)
        val bottomBaseY = cy + gapFromCenter
        path.moveTo(cx - halfW, bottomBaseY)
        path.lineTo(cx, bottomBaseY + chevronH)
        path.lineTo(cx + halfW, bottomBaseY)

        canvas.drawPath(path, paint)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}
