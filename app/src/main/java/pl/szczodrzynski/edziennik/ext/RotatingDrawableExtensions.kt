package pl.szczodrzynski.edziennik.ext

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import com.google.android.material.button.MaterialButton

private class RotatingDrawable(val base: Drawable) : Drawable() {
    var rotationDegrees: Float = 0f

    override fun draw(canvas: Canvas) {
        val b = bounds
        val px = b.exactCenterX()
        val py = b.exactCenterY()
        val count = canvas.save()
        canvas.rotate(rotationDegrees, px, py)
        base.bounds = b
        base.draw(canvas)
        canvas.restoreToCount(count)
    }

    override fun setAlpha(alpha: Int) {
        base.alpha = alpha
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        base.colorFilter = colorFilter
    }

    @Suppress("DEPRECATION")
    override fun getOpacity(): Int = base.opacity

    override fun getIntrinsicWidth(): Int = base.intrinsicWidth

    override fun getIntrinsicHeight(): Int = base.intrinsicHeight

    override fun onBoundsChange(bounds: Rect) {
        super.onBoundsChange(bounds)
        base.bounds = bounds
    }
}

/**
 * Smoothly rotates only the drawable inside an [ImageView] 360 degrees.
 */
fun ImageView.spinImageDrawable360(durationMs: Long = 750L) {
    val current = drawable ?: return
    val rotating = if (current is RotatingDrawable) current else RotatingDrawable(current).also { setImageDrawable(it) }
    ValueAnimator.ofFloat(0f, 360f).apply {
        duration = durationMs
        interpolator = FastOutSlowInInterpolator()
        addUpdateListener { anim ->
            rotating.rotationDegrees = anim.animatedValue as Float
            invalidate()
        }
        start()
    }
}

/**
 * Smoothly rotates only the icon inside a [MaterialButton] 360 degrees.
 */
fun MaterialButton.spinIcon360(durationMs: Long = 750L) {
    val current = icon ?: return
    val rotating = if (current is RotatingDrawable) current else RotatingDrawable(current).also { icon = it }
    ValueAnimator.ofFloat(0f, 360f).apply {
        duration = durationMs
        interpolator = FastOutSlowInInterpolator()
        addUpdateListener { anim ->
            rotating.rotationDegrees = anim.animatedValue as Float
            invalidate()
        }
        start()
    }
}

/**
 * Smoothly rotates a view or its icon 360 degrees in place (e.g., on settings icon long-press).
 */
fun View.spinGear360(durationMs: Long = 750L) {
    when (this) {
        is MaterialButton -> spinIcon360(durationMs)
        is ImageView -> spinImageDrawable360(durationMs)
        is ViewGroup -> {
            val iconChild = findViewById<ImageView>(com.mikepenz.materialdrawer.R.id.material_drawer_icon)
                ?: findViewById<ImageView>(pl.szczodrzynski.navlib.R.id.material_drawer_icon)
            if (iconChild != null) {
                iconChild.spinImageDrawable360(durationMs)
            } else {
                pivotX = width / 2f
                pivotY = height / 2f
                animate().cancel()
                animate()
                    .rotationBy(360f)
                    .setDuration(durationMs)
                    .setInterpolator(FastOutSlowInInterpolator())
                    .start()
            }
        }
        else -> {
            pivotX = width / 2f
            pivotY = height / 2f
            animate().cancel()
            animate()
                .rotationBy(360f)
                .setDuration(durationMs)
                .setInterpolator(FastOutSlowInInterpolator())
                .start()
        }
    }
}
