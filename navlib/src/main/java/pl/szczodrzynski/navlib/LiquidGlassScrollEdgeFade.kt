package pl.szczodrzynski.navlib

import android.content.Context
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Shader
import android.view.View
import android.view.ViewGroup
import android.widget.ScrollView
import androidx.core.view.isEmpty
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Draws smooth top and bottom DST_OUT alpha-fade masks over a scrolling child inside a Liquid Glass
 * container so scrolled content dissolves organically into the translucent glass surface and
 * never paints over the outer specular glass rim border.
 */
internal class LiquidGlassScrollEdgeFade(
    context: Context,
    rimClearDp: Float = 3f,
    fadeLengthDp: Float = 28f,
    rampDistanceDp: Float = 12f,
) {
    private val density = context.resources.displayMetrics.density
    private val rimClearPx = rimClearDp * density
    private val fadeLengthPx = fadeLengthDp * density
    private val rampDistancePx = rampDistanceDp * density
    private val restRimHeightPx = (rimClearDp + 1.5f) * density

    private val topMaskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isDither = true
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
    }
    private val bottomMaskPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isDither = true
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
    }
    private val restTopRimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        isDither = true
        xfermode = PorterDuffXfermode(PorterDuff.Mode.DST_OUT)
    }

    private var cachedTopY = Float.NaN
    private var cachedTopBand = Float.NaN
    private var cachedBottomY = Float.NaN
    private var cachedBottomBand = Float.NaN
    private var cachedRestTopY = Float.NaN

    private var lastTopStrength = -1f
    private var lastBottomStrength = -1f

    var enabled: Boolean = false
        set(value) {
            if (field != value) {
                field = value
                lastTopStrength = -1f
                lastBottomStrength = -1f
            }
        }

    /**
     * Keeps the outer top specular glass rim protected even at scroll offset 0 (e.g. when an
     * edge-to-edge drawer header background touches y = 0).
     */
    var protectTopRimAtRest: Boolean = false

    fun computeRecyclerViewStrengths(rv: RecyclerView): Pair<Float, Float> {
        if (rv.isEmpty() || rv.height <= 0) return 0f to 0f

        val firstChild = rv.getChildAt(0)
        val firstPos = rv.getChildAdapterPosition(firstChild)
        val topStrength = when {
            firstPos == RecyclerView.NO_POSITION -> if (rv.canScrollVertically(-1)) 1f else 0f
            firstPos > 0 -> 1f
            else -> {
                val topMargin = (firstChild.layoutParams as? ViewGroup.MarginLayoutParams)?.topMargin ?: 0
                val scrolledPx = (rv.paddingTop - (firstChild.top - topMargin)).coerceAtLeast(0)
                smoothStep((scrolledPx / rampDistancePx).coerceIn(0f, 1f))
            }
        }

        val itemCount = rv.adapter?.itemCount ?: 0
        val lastChild = rv.getChildAt(rv.childCount - 1)
        val lastPos = rv.getChildAdapterPosition(lastChild)
        val bottomStrength = when {
            itemCount <= 0 -> 0f
            lastPos == RecyclerView.NO_POSITION -> if (rv.canScrollVertically(1)) 1f else 0f
            lastPos < itemCount - 1 -> 1f
            else -> {
                val bottomMargin = (lastChild.layoutParams as? ViewGroup.MarginLayoutParams)?.bottomMargin ?: 0
                val contentBottom = lastChild.bottom + bottomMargin
                val restBottom = rv.height - rv.paddingBottom
                val remainingPx = (contentBottom - restBottom).coerceAtLeast(0)
                smoothStep((remainingPx / rampDistancePx).coerceIn(0f, 1f))
            }
        }

        return topStrength to bottomStrength
    }

    fun computeScrollViewStrengths(scrollView: ScrollView): Pair<Float, Float> {
        val content = scrollView.getChildAt(0) ?: return 0f to 0f
        if (scrollView.height <= 0) return 0f to 0f
        val maxScroll = (content.height - scrollView.height).coerceAtLeast(0)
        if (maxScroll <= 0) return 0f to 0f

        val scrollY = scrollView.scrollY.coerceIn(0, maxScroll)
        val topStrength = smoothStep((scrollY / rampDistancePx).coerceIn(0f, 1f))
        val bottomStrength = smoothStep(((maxScroll - scrollY) / rampDistancePx).coerceIn(0f, 1f))
        return topStrength to bottomStrength
    }

    /**
     * Invalidates [host] whenever the fade strength changes so the parent DisplayList re-records
     * the updated edge mask on the same frame.
     */
    fun syncScrollState(host: View, strengths: Pair<Float, Float>) {
        if (!enabled) return
        val (top, bottom) = strengths
        if (abs(top - lastTopStrength) > 0.005f || abs(bottom - lastBottomStrength) > 0.005f) {
            host.invalidate()
        }
    }

    fun drawChildWithFade(
        canvas: Canvas,
        child: View,
        topStrength: Float,
        bottomStrength: Float,
        drawChild: () -> Boolean,
    ): Boolean {
        if (!enabled) return drawChild()

        lastTopStrength = topStrength
        lastBottomStrength = bottomStrength

        val left = child.left.toFloat()
        val top = child.top.toFloat()
        val right = child.right.toFloat()
        val bottom = child.bottom.toFloat()
        val height = bottom - top

        val applyTopFade = topStrength > 0.005f
        val applyBottomFade = bottomStrength > 0.005f
        val applyRestTopRim = protectTopRimAtRest && topStrength < 0.995f

        if (height <= 0f || right <= left || (!applyTopFade && !applyBottomFade && !applyRestTopRim)) {
            return drawChild()
        }

        val bandHeight = min(rimClearPx + fadeLengthPx, height * 0.45f)
        val saveCount = canvas.saveLayer(left, top, right, bottom, null)
        val more = drawChild()

        if (applyTopFade) {
            ensureTopShader(top, bandHeight)
            topMaskPaint.alpha = (topStrength * 255f).roundToInt().coerceIn(0, 255)
            canvas.drawRect(left, top, right, top + bandHeight, topMaskPaint)
        }
        if (applyRestTopRim) {
            ensureRestTopRimShader(top)
            canvas.drawRect(left, top, right, top + restRimHeightPx, restTopRimPaint)
        }
        if (applyBottomFade) {
            ensureBottomShader(bottom, bandHeight)
            bottomMaskPaint.alpha = (bottomStrength * 255f).roundToInt().coerceIn(0, 255)
            canvas.drawRect(left, bottom - bandHeight, right, bottom, bottomMaskPaint)
        }

        canvas.restoreToCount(saveCount)
        return more
    }

    private fun ensureTopShader(top: Float, bandHeight: Float) {
        if (cachedTopY == top && cachedTopBand == bandHeight) return
        cachedTopY = top
        cachedTopBand = bandHeight
        topMaskPaint.shader = LinearGradient(
            0f,
            top,
            0f,
            top + bandHeight,
            FADE_MASK_COLORS,
            buildMaskStops(bandHeight),
            Shader.TileMode.CLAMP,
        )
    }

    private fun ensureBottomShader(bottom: Float, bandHeight: Float) {
        if (cachedBottomY == bottom && cachedBottomBand == bandHeight) return
        cachedBottomY = bottom
        cachedBottomBand = bandHeight
        bottomMaskPaint.shader = LinearGradient(
            0f,
            bottom,
            0f,
            bottom - bandHeight,
            FADE_MASK_COLORS,
            buildMaskStops(bandHeight),
            Shader.TileMode.CLAMP,
        )
    }

    private fun ensureRestTopRimShader(top: Float) {
        if (cachedRestTopY == top) return
        cachedRestTopY = top
        val solidFrac = (rimClearPx * 0.72f / restRimHeightPx).coerceIn(0.1f, 0.8f)
        restTopRimPaint.shader = LinearGradient(
            0f,
            top,
            0f,
            top + restRimHeightPx,
            intArrayOf(0xFF000000.toInt(), 0xFF000000.toInt(), 0x00000000),
            floatArrayOf(0f, solidFrac, 1f),
            Shader.TileMode.CLAMP,
        )
    }

    private fun buildMaskStops(bandHeight: Float): FloatArray {
        val rimFrac = (rimClearPx / bandHeight).coerceIn(0.05f, 0.45f)
        val fadeFrac = 1f - rimFrac
        return floatArrayOf(
            0f,
            rimFrac,
            rimFrac + 0.18f * fadeFrac,
            rimFrac + 0.38f * fadeFrac,
            rimFrac + 0.58f * fadeFrac,
            rimFrac + 0.78f * fadeFrac,
            1f,
        )
    }

    companion object {
        private val FADE_MASK_COLORS = intArrayOf(
            0xFF000000.toInt(),
            0xFF000000.toInt(),
            0xD9000000.toInt(),
            0x94000000.toInt(),
            0x52000000.toInt(),
            0x1C000000,
            0x00000000,
        )

        private fun smoothStep(t: Float): Float = t * t * (3f - 2f * t)
    }
}
