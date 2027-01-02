package pl.szczodrzynski.navlib

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.RectF
import android.graphics.Shader
import android.view.View
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import androidx.annotation.ColorInt
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import com.google.android.material.color.MaterialColors
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Concentric top-rim progress indicator tailored to the stadium capsule of [NavBottomNavBar].
 *
 * Traces the exact rounded top contour of the pill inside its outer bezel so it never cuts
 * across the rounded corners or the active tab bubble. In Liquid Glass mode, renders as a
 * luminous refracted light beam with soft inward glow clipped to the pill outline; in standard
 * mode, renders as a crisp Material primary contour line.
 */
internal class PillContourProgressView(context: Context) : View(context) {
    private val density = resources.displayMetrics.density

    private var liquidGlassEnabled = false
    private var verticalRightEdge = false
    private var maxCornerRadiusPx = 32f * density
    private var isShown = false
    private var indeterminateMode = true
    private var targetFraction = 0f
    private var displayedFraction = 0f
    private var indeterminatePhase = 0f

    private var indeterminateAnimator: ValueAnimator? = null
    private var progressAnimator: ValueAnimator? = null
    private var visibilityAnimator: ValueAnimator? = null

    private val pillClipPath = Path()
    private val contourPath = Path()
    private val activeSegmentPath = Path()
    private val contourMeasure = PathMeasure()
    private var contourLength = 0f

    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val outerGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val midGlowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val corePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }
    private val specularPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeCap = Paint.Cap.ROUND
    }

    private val waveInterpolator = FastOutSlowInInterpolator()

    @ColorInt
    private var primaryColor = Color.WHITE
    private var isDark = false
    private var outerGlowBaseAlpha = 0x28
    private var midGlowBaseAlpha = 0x54
    private var coreBaseAlpha = 0xEE
    private var specularBaseAlpha = 0x62

    init {
        isClickable = false
        isFocusable = false
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        alpha = 0f
        isVisible = false
        refreshAppearance()
    }

    fun configure(
        liquidGlass: Boolean,
        verticalRightEdge: Boolean,
        maxCornerRadiusDp: Float,
    ) {
        val nextRadiusPx = maxCornerRadiusDp * density
        if (liquidGlassEnabled == liquidGlass &&
            this.verticalRightEdge == verticalRightEdge &&
            abs(maxCornerRadiusPx - nextRadiusPx) < 0.25f &&
            trackPaint.strokeWidth > 0f
        ) {
            return
        }
        liquidGlassEnabled = liquidGlass
        this.verticalRightEdge = verticalRightEdge
        maxCornerRadiusPx = nextRadiusPx
        refreshAppearance()
        if (width > 0 && height > 0) {
            rebuildPaths(width, height)
        }
        invalidate()
    }

    fun showProgress(progress: Float) {
        val nextIndeterminate = progress < 0f
        val wasShown = isShown
        isShown = true

        if (indeterminateMode != nextIndeterminate) {
            indeterminateMode = nextIndeterminate
            if (nextIndeterminate) {
                progressAnimator?.cancel()
                progressAnimator = null
                startIndeterminateIfNeeded()
            } else {
                stopIndeterminate()
            }
        }

        if (!nextIndeterminate) {
            val nextFrac = (progress / 100f).coerceIn(0f, 1f)
            if (!wasShown) {
                progressAnimator?.cancel()
                targetFraction = nextFrac
                displayedFraction = nextFrac
            } else if (abs(targetFraction - nextFrac) > 0.001f) {
                targetFraction = nextFrac
                progressAnimator?.cancel()
                progressAnimator = ValueAnimator.ofFloat(displayedFraction, nextFrac).apply {
                    duration = 220L
                    interpolator = DecelerateInterpolator()
                    addUpdateListener { anim ->
                        displayedFraction = anim.animatedValue as Float
                        invalidate()
                    }
                    start()
                }
            }
        } else {
            startIndeterminateIfNeeded()
        }

        if (!wasShown || !isVisible || alpha < 1f) {
            visibilityAnimator?.cancel()
            isVisible = true
            visibilityAnimator = ValueAnimator.ofFloat(alpha, 1f).apply {
                duration = 180L
                interpolator = DecelerateInterpolator()
                addUpdateListener { anim ->
                    alpha = anim.animatedValue as Float
                }
                start()
            }
        }
        invalidate()
    }

    fun hideProgress() {
        if (!isShown && !isVisible) return
        isShown = false
        visibilityAnimator?.cancel()
        if (!isVisible || alpha <= 0.01f) {
            alpha = 0f
            isVisible = false
            stopIndeterminate()
            progressAnimator?.cancel()
            progressAnimator = null
            return
        }
        visibilityAnimator = ValueAnimator.ofFloat(alpha, 0f).apply {
            duration = 200L
            interpolator = DecelerateInterpolator()
            addUpdateListener { anim ->
                alpha = anim.animatedValue as Float
            }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (!isShown) {
                        isVisible = false
                        stopIndeterminate()
                        progressAnimator?.cancel()
                        progressAnimator = null
                    }
                }
            })
            start()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        refreshAppearance()
        if (isShown) {
            isVisible = true
            alpha = 1f
            if (indeterminateMode) {
                startIndeterminateIfNeeded()
            }
        } else {
            alpha = 0f
            isVisible = false
        }
    }

    override fun onDetachedFromWindow() {
        super.onDetachedFromWindow()
        stopIndeterminate()
        progressAnimator?.cancel()
        progressAnimator = null
        visibilityAnimator?.cancel()
        visibilityAnimator = null
        if (!isShown) {
            alpha = 0f
            isVisible = false
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            rebuildPaths(w, h)
        }
    }

    private fun refreshAppearance() {
        isDark = LiquidGlassHelper.isDarkTheme(context)
        primaryColor = MaterialColors.getColor(
            context,
            androidx.appcompat.R.attr.colorPrimary,
            if (isDark) 0xFF4ADE80.toInt() else 0xFF1E88E5.toInt(),
        )

        if (liquidGlassEnabled) {
            val luminousCore = ColorUtils.blendARGB(
                primaryColor,
                Color.WHITE,
                if (isDark) 0.22f else 0.08f,
            )
            trackPaint.strokeWidth = 2.0f * density
            outerGlowPaint.color = primaryColor
            outerGlowPaint.strokeWidth = (if (isDark) 8.0f else 7.0f) * density
            midGlowPaint.color = primaryColor
            midGlowPaint.strokeWidth = (if (isDark) 4.6f else 4.2f) * density
            corePaint.color = luminousCore
            corePaint.strokeWidth = 2.1f * density
            specularPaint.color = Color.WHITE
            specularPaint.strokeWidth = 0.85f * density

            outerGlowBaseAlpha = if (isDark) 0x26 else 0x1C
            midGlowBaseAlpha = if (isDark) 0x52 else 0x3C
            coreBaseAlpha = if (isDark) 0xEE else 0xE6
            specularBaseAlpha = if (isDark) 0x62 else 0x50
        } else {
            trackPaint.strokeWidth = 2.4f * density
            corePaint.color = primaryColor
            corePaint.strokeWidth = 2.4f * density
            coreBaseAlpha = 0xFF
        }
    }

    private fun rebuildPaths(w: Int, h: Int) {
        val wf = w.toFloat()
        val hf = h.toFloat()
        val r = min(maxCornerRadiusPx, min(wf, hf) / 2f)

        pillClipPath.reset()
        pillClipPath.addRoundRect(0f, 0f, wf, hf, r, r, Path.Direction.CW)

        val rimInset = 1.6f * density
        val arcR = (r - rimInset).coerceAtLeast(1f)
        val shoulderSweepDeg = 38f

        val trackBaseColor = if (liquidGlassEnabled) {
            ColorUtils.setAlphaComponent(primaryColor, if (isDark) 0x26 else 0x22)
        } else {
            ColorUtils.setAlphaComponent(primaryColor, 0x28)
        }

        contourPath.reset()
        if (verticalRightEdge) {
            val topRightOval = RectF(wf - r - arcR, r - arcR, wf - r + arcR, r + arcR)
            val bottomRightOval = RectF(wf - r - arcR, hf - r - arcR, wf - r + arcR, hf - r + arcR)
            contourPath.addArc(topRightOval, -shoulderSweepDeg, shoulderSweepDeg)
            contourPath.arcTo(bottomRightOval, 0f, shoulderSweepDeg, false)

            val shoulderDy = arcR * sin(Math.toRadians(shoulderSweepDeg.toDouble())).toFloat()
            val yStart = (r - shoulderDy).coerceAtLeast(0f)
            val yEnd = (hf - r + shoulderDy).coerceAtMost(hf)
            val span = (yEnd - yStart).coerceAtLeast(1f)
            val fadeFrac = (18f * density / span).coerceIn(0.05f, 0.25f)

            trackPaint.shader = LinearGradient(
                0f,
                yStart,
                0f,
                yEnd,
                intArrayOf(Color.TRANSPARENT, trackBaseColor, trackBaseColor, Color.TRANSPARENT),
                floatArrayOf(0f, fadeFrac, 1f - fadeFrac, 1f),
                Shader.TileMode.CLAMP,
            )
        } else {
            val leftOval = RectF(r - arcR, r - arcR, r + arcR, r + arcR)
            val rightOval = RectF(wf - r - arcR, r - arcR, wf - r + arcR, r + arcR)
            contourPath.addArc(leftOval, -90f - shoulderSweepDeg, shoulderSweepDeg)
            contourPath.arcTo(rightOval, -90f, shoulderSweepDeg, false)

            val shoulderDx = arcR * sin(Math.toRadians(shoulderSweepDeg.toDouble())).toFloat()
            val xStart = (r - shoulderDx).coerceAtLeast(0f)
            val xEnd = (wf - r + shoulderDx).coerceAtMost(wf)
            val span = (xEnd - xStart).coerceAtLeast(1f)
            val fadeFrac = (18f * density / span).coerceIn(0.05f, 0.25f)

            trackPaint.shader = LinearGradient(
                xStart,
                0f,
                xEnd,
                0f,
                intArrayOf(Color.TRANSPARENT, trackBaseColor, trackBaseColor, Color.TRANSPARENT),
                floatArrayOf(0f, fadeFrac, 1f - fadeFrac, 1f),
                Shader.TileMode.CLAMP,
            )
        }

        contourMeasure.setPath(contourPath, false)
        contourLength = contourMeasure.length
    }

    private fun startIndeterminateIfNeeded() {
        if (!isAttachedToWindow || !isShown || !indeterminateMode) return
        if (indeterminateAnimator?.isRunning == true) return
        indeterminateAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = 1550L
            repeatCount = ValueAnimator.INFINITE
            interpolator = LinearInterpolator()
            addUpdateListener { anim ->
                indeterminatePhase = anim.animatedValue as Float
                invalidate()
            }
            start()
        }
    }

    private fun stopIndeterminate() {
        indeterminateAnimator?.cancel()
        indeterminateAnimator = null
    }

    override fun onDraw(canvas: Canvas) {
        if (contourLength <= 0f || width <= 0 || height <= 0) return

        val saveCount = canvas.save()
        canvas.clipPath(pillClipPath)

        canvas.drawPath(contourPath, trackPaint)

        val startFrac: Float
        val endFrac: Float
        val edgeFade: Float
        if (indeterminateMode) {
            val p = indeterminatePhase
            endFrac = waveInterpolator.getInterpolation((p / 0.72f).coerceIn(0f, 1f))
            startFrac = waveInterpolator.getInterpolation(((p - 0.20f) / 0.72f).coerceIn(0f, 1f))
            edgeFade = min(
                (endFrac / 0.06f).coerceIn(0f, 1f),
                ((1f - startFrac) / 0.06f).coerceIn(0f, 1f),
            )
        } else {
            startFrac = 0f
            endFrac = displayedFraction.coerceIn(0f, 1f)
            edgeFade = (endFrac / 0.04f).coerceIn(0f, 1f)
        }

        if (endFrac - startFrac > 0.002f && edgeFade > 0.01f) {
            activeSegmentPath.reset()
            if (contourMeasure.getSegment(
                    startFrac * contourLength,
                    endFrac * contourLength,
                    activeSegmentPath,
                    true,
                )
            ) {
                activeSegmentPath.rLineTo(0f, 0f)
                if (liquidGlassEnabled) {
                    outerGlowPaint.alpha = (outerGlowBaseAlpha * edgeFade).roundToInt()
                    midGlowPaint.alpha = (midGlowBaseAlpha * edgeFade).roundToInt()
                    corePaint.alpha = (coreBaseAlpha * edgeFade).roundToInt()
                    specularPaint.alpha = (specularBaseAlpha * edgeFade).roundToInt()
                    canvas.drawPath(activeSegmentPath, outerGlowPaint)
                    canvas.drawPath(activeSegmentPath, midGlowPaint)
                    canvas.drawPath(activeSegmentPath, corePaint)
                    canvas.drawPath(activeSegmentPath, specularPaint)
                } else {
                    corePaint.alpha = (coreBaseAlpha * edgeFade).roundToInt()
                    canvas.drawPath(activeSegmentPath, corePaint)
                }
            }
        }

        canvas.restoreToCount(saveCount)
    }
}
