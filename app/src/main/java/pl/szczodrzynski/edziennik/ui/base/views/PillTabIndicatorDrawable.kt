package pl.szczodrzynski.edziennik.ui.base.views

import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.PorterDuff
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.annotation.RequiresApi
import com.google.android.material.color.MaterialColors
import com.google.android.material.tabs.TabLayout
import pl.szczodrzynski.edziennik.R
import pl.szczodrzynski.navlib.LiquidGlassTabPillSurface
import kotlin.math.roundToInt

internal fun TabLayout.applyPillTabIndicator(liquidGlass: Boolean = false) {
    if (tabSelectedIndicator is PillTabIndicatorDrawable) return
    val strip = getChildAt(0) as? ViewGroup ?: return
    setSelectedTabIndicator(PillTabIndicatorDrawable(strip, tabSelectedIndicator, liquidGlass))
}

/** Draws both decorations from Material's animated indicator bounds. */
internal class PillTabIndicatorDrawable(
    private val tabStrip: ViewGroup,
    private val pill: Drawable,
    liquidGlass: Boolean = false,
) : Drawable() {
    private val density = tabStrip.resources.displayMetrics.density
    private val insetHorizontal = (4f * density).roundToInt()
    private val insetVertical = (6f * density).roundToInt()
    private val labelBounds = Rect()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = MaterialColors.getColor(tabStrip, R.attr.colorPrimary)
    }

    // Typed as Any? so API 29+ LiquidGlassTabPillSurface is never verified on minSdk 21.
    private val glassSurface: Any? =
        if (liquidGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            createGlassSurface()
        } else {
            null
        }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun createGlassSurface(): LiquidGlassTabPillSurface {
        val defaultTint = MaterialColors.getColor(
            tabStrip,
            R.attr.colorTabIndicator,
            MaterialColors.getColor(
                tabStrip,
                com.google.android.material.R.attr.colorPrimaryContainer,
                Color.GRAY,
            ),
        )
        return LiquidGlassTabPillSurface(tabStrip, defaultTint)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun updateGlassBounds(left: Int, top: Int, width: Int, height: Int) {
        (glassSurface as? LiquidGlassTabPillSurface)?.updateBounds(left, top, width, height)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun drawGlassPill(canvas: Canvas, left: Int, top: Int, width: Int, height: Int) {
        (glassSurface as? LiquidGlassTabPillSurface)?.draw(canvas, left, top, width, height)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun setGlassTint(color: Int) {
        if (Color.alpha(color) > 0) {
            (glassSurface as? LiquidGlassTabPillSurface)?.setTintColor(color)
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun setGlassAlpha(alpha: Int) {
        (glassSurface as? LiquidGlassTabPillSurface)?.setAlpha(alpha)
    }

    override fun onBoundsChange(bounds: Rect) {
        pill.bounds = bounds
        if (glassSurface != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val left = bounds.left + insetHorizontal
            val top = bounds.top + insetVertical
            val width = (bounds.width() - insetHorizontal * 2).coerceAtLeast(0)
            val height = (bounds.height() - insetVertical * 2).coerceAtLeast(0)
            updateGlassBounds(left, top, width, height)
        }
    }

    override fun draw(canvas: Canvas) {
        if (bounds.width() <= 0) return
        val isGlass = if (glassSurface != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val left = bounds.left + insetHorizontal
            val top = bounds.top + insetVertical
            val width = bounds.width() - insetHorizontal * 2
            val height = bounds.height() - insetVertical * 2
            if (width > 0 && height > 0) {
                drawGlassPill(canvas, left, top, width, height)
            }
            true
        } else {
            pill.draw(canvas)
            false
        }
        val left = textEdge(bounds.left.toFloat(), leftEdge = true) ?: return
        val right = textEdge(bounds.right.toFloat(), leftEdge = false) ?: return
        if (right <= left) return

        // In Liquid Glass mode, lift the underline slightly (2dp from bottom) so it sits
        // centered between the pill bottom (6dp) and the capsule's curved glass rim.
        // Without Liquid Glass, keep it immediately above the 1dp bottom divider.
        val bottom = bounds.bottom - if (isGlass) 2f * density else density
        canvas.drawRoundRect(left, bottom - 2f * density, right, bottom, density, density, paint)
    }

    private fun textEdge(position: Float, leftEdge: Boolean): Float? {
        var before: View? = null
        var after: View? = null
        var beforePosition = Float.NEGATIVE_INFINITY
        var afterPosition = Float.POSITIVE_INFINITY
        for (index in 0 until tabStrip.childCount) {
            val tab = tabStrip.getChildAt(index)
            if (tab.visibility != View.VISIBLE || tab.width == 0) continue
            val edge = (if (leftEdge) tab.left else tab.right).toFloat()
            if (edge <= position && edge > beforePosition) {
                before = tab
                beforePosition = edge
            }
            if (edge >= position && edge < afterPosition) {
                after = tab
                afterPosition = edge
            }
        }
        // Only interpolate between attached tab edges. Clamping to the nearest
        // label would draw a stray underline when the pill is outside the strip.
        val start = before ?: return null
        val end = after ?: return null
        val startText = labelEdge(start, leftEdge) ?: return null
        val endText = labelEdge(end, leftEdge) ?: return null
        if (start === end) return startText

        // Recover each edge's progress separately, preserving the pill's elastic
        // animation in either direction, including RTL and horizontal scrolling.
        val fraction = ((position - beforePosition) / (afterPosition - beforePosition)).coerceIn(0f, 1f)
        return startText + (endText - startText) * fraction
    }

    private fun labelEdge(tab: View, leftEdge: Boolean): Float? {
        val label = (tab as? ViewGroup)?.findTabLabel() ?: return null
        val layout = label.layout ?: return null
        if (layout.lineCount == 0) return null
        var edge = if (leftEdge) Float.POSITIVE_INFINITY else Float.NEGATIVE_INFINITY
        for (line in 0 until layout.lineCount) {
            edge = if (leftEdge) minOf(edge, layout.getLineLeft(line))
            else maxOf(edge, layout.getLineRight(line))
        }
        labelBounds.set(0, 0, label.width, label.height)
        tabStrip.offsetDescendantRectToMyCoords(label, labelBounds)
        return labelBounds.left + label.compoundPaddingLeft - label.scrollX + edge
    }

    private fun ViewGroup.findTabLabel(): TextView? {
        for (index in 0 until childCount) {
            val child = getChildAt(index)
            if (child.visibility != View.VISIBLE) continue
            if (child is TextView && child.text.isNotEmpty()) return child
            if (child is ViewGroup) child.findTabLabel()?.let { return it }
        }
        return null
    }

    override fun setTint(tintColor: Int) {
        pill.setTint(tintColor)
        if (glassSurface != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            setGlassTint(tintColor)
        }
    }

    override fun setTintList(tint: ColorStateList?) {
        pill.setTintList(tint)
        if (tint != null && glassSurface != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            setGlassTint(tint.getColorForState(state, tint.defaultColor))
        }
    }

    override fun setTintMode(tintMode: PorterDuff.Mode?) = pill.setTintMode(tintMode)
    override fun setColorFilter(colorFilter: ColorFilter?) = pill.setColorFilter(colorFilter)
    override fun getIntrinsicHeight() = pill.intrinsicHeight
    override fun getIntrinsicWidth() = pill.intrinsicWidth
    override fun isStateful() = pill.isStateful
    override fun onStateChange(state: IntArray) = pill.setState(state)

    override fun setAlpha(alpha: Int) {
        pill.alpha = alpha
        paint.alpha = alpha
        if (glassSurface != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            setGlassAlpha(alpha)
        }
        invalidateSelf()
    }

    @Deprecated("Deprecated in Java")
    override fun getOpacity() = PixelFormat.TRANSLUCENT
}
