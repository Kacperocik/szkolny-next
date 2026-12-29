package pl.szczodrzynski.navlib

import android.content.Context
import android.graphics.BlurMaskFilter
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.Build
import android.view.View
import androidx.annotation.ColorInt
import androidx.annotation.RequiresApi
import androidx.core.graphics.ColorUtils
import dev.blurengine.mrsluffy.capture.CaptureGuard
import dev.blurengine.mrsluffy.core.BlurConfig
import dev.blurengine.mrsluffy.core.GlassStyle
import dev.blurengine.mrsluffy.view.BlurSurfaceRenderer
import dev.blurengine.mrsluffy.view.BlurTarget
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Liquid Glass pill renderer backed by [BlurSurfaceRenderer] (`blur-engine`) for sliding
 * tab indicators (`TabLayout` and `RecyclerTabLayout`).
 *
 * Uses a clean theme-background proxy source so the glass lens never blurs or halos the tab
 * label drawn on top of it, while rendering the full `blur-engine` Liquid Glass pipeline
 * (translucent tinted body, specular highlight rim, gloss sheen, inner bevel, and GPU refraction).
 */
@RequiresApi(Build.VERSION_CODES.Q)
class LiquidGlassTabPillSurface(
    private val host: View,
    @ColorInt initialTintColor: Int,
) {
    private val context: Context = host.context
    private val density: Float = context.resources.displayMetrics.density
    private val isDark: Boolean = LiquidGlassHelper.isDarkTheme(context)
    private val bgColor: Int = getColorFromAttr(context, android.R.attr.colorBackground)

    private var tintColor: Int = initialTintColor
    private var alpha: Int = 255

    private var pillLeft: Int = 0
    private var pillTop: Int = 0
    private var pillWidth: Int = 0
    private var pillHeight: Int = 0
    private var lastRenderedWidth: Int = -1
    private var lastRenderedHeight: Int = -1
    private var lastCornerRadius: Float = -1f
    private var configDirty: Boolean = true

    private val hostLocation = IntArray(2)
    private val clipPath = Path()
    private val clipRect = RectF()
    private val shadowRect = RectF()

    private val baseShadowAlpha = if (isDark) 0x52 else 0x22
    private val shadowOffsetY = 1.5f * density
    private val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = ColorUtils.setAlphaComponent(0x000000, baseShadowAlpha)
        maskFilter = BlurMaskFilter(3.5f * density, BlurMaskFilter.Blur.OUTER)
    }

    /**
     * Lightweight opaque backdrop view mirroring [host]'s window coordinates and size so
     * [BlurSurfaceRenderer] captures a clean opaque surface without self-capturing tab labels.
     */
    private val backdropSource = object : View(context) {
        override fun getLocationInWindow(outLocation: IntArray) {
            host.getLocationInWindow(outLocation)
        }

        override fun onDraw(canvas: Canvas) {
            canvas.drawColor(bgColor)
        }
    }

    private val target = object : BlurTarget {
        override val targetWidth: Int get() = pillWidth
        override val targetHeight: Int get() = pillHeight

        override fun getTargetLocationInWindow(out: IntArray) {
            host.getLocationInWindow(hostLocation)
            out[0] = hostLocation[0] - host.scrollX + pillLeft
            out[1] = hostLocation[1] - host.scrollY + pillTop
        }

        override val isTargetShown: Boolean
            get() = host.isAttachedToWindow && host.isShown && pillWidth > 0 && pillHeight > 0

        override fun invalidateTarget() {
            host.invalidate()
        }
    }

    private val renderer = BlurSurfaceRenderer(host, target).apply {
        source = backdropSource
    }

    private val attachListener = object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {
            ensureBackdropLayout()
            renderer.attach()
        }

        override fun onViewDetachedFromWindow(v: View) {
            renderer.detach()
            lastRenderedWidth = -1
            lastRenderedHeight = -1
        }
    }

    init {
        host.addOnAttachStateChangeListener(attachListener)
        if (host.isAttachedToWindow) {
            ensureBackdropLayout()
            renderer.attach()
        }
    }

    fun setTintColor(@ColorInt color: Int) {
        val opaque = color or 0xFF000000.toInt()
        if (tintColor != opaque) {
            tintColor = opaque
            configDirty = true
            host.invalidate()
        }
    }

    fun setAlpha(alpha: Int) {
        val clamped = alpha.coerceIn(0, 255)
        if (this.alpha != clamped) {
            this.alpha = clamped
            val scaledShadow = (baseShadowAlpha * (clamped / 255f)).roundToInt().coerceIn(0, 255)
            shadowPaint.color = ColorUtils.setAlphaComponent(0x000000, scaledShadow)
        }
    }

    fun updateBounds(left: Int, top: Int, width: Int, height: Int): Boolean {
        pillLeft = left
        pillTop = top
        pillWidth = width
        pillHeight = height
        if (width > 0 && height > 0) {
            val radius = min(width, height) / 2f
            if (configDirty || radius != lastCornerRadius) {
                lastCornerRadius = radius
                configDirty = false
                renderer.config = buildConfig(radius)
                return true
            }
        }
        return false
    }

    fun draw(canvas: Canvas, left: Int, top: Int, width: Int, height: Int) {
        if (width <= 0 || height <= 0 || alpha <= 0) return
        if (CaptureGuard.shouldSkip(canvas, target)) return

        val configUpdated = updateBounds(left, top, width, height)
        ensureBackdropLayout()

        if (!renderer.isAttached && host.isAttachedToWindow) {
            renderer.attach()
        }

        val sizeChanged = width != lastRenderedWidth || height != lastRenderedHeight
        if ((sizeChanged || configUpdated) && host.isAttachedToWindow) {
            renderer.update()
            lastRenderedWidth = width
            lastRenderedHeight = height
        }

        val radius = min(width, height) / 2f
        val wf = width.toFloat()
        val hf = height.toFloat()

        val save = canvas.save()
        canvas.translate(left.toFloat(), top.toFloat())

        // Soft floating drop shadow outside the translucent pill
        shadowRect.set(0f, shadowOffsetY, wf, hf + shadowOffsetY)
        canvas.drawRoundRect(shadowRect, radius, radius, shadowPaint)

        // Clipped Liquid Glass surface
        clipPath.reset()
        clipRect.set(0f, 0f, wf, hf)
        clipPath.addRoundRect(clipRect, radius, radius, Path.Direction.CW)
        canvas.clipPath(clipPath)

        if (alpha < 255) {
            val layer = canvas.saveLayerAlpha(0f, 0f, wf, hf, alpha)
            renderer.draw(canvas)
            canvas.restoreToCount(layer)
        } else {
            renderer.draw(canvas)
        }

        canvas.restoreToCount(save)
    }

    private fun ensureBackdropLayout() {
        val w = maxOf(host.width, pillLeft + pillWidth).coerceAtLeast(1)
        val h = maxOf(host.height, pillTop + pillHeight).coerceAtLeast(1)
        if (backdropSource.width != w || backdropSource.height != h) {
            backdropSource.measure(
                View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY),
            )
            backdropSource.layout(0, 0, w, h)
        }
    }

    private fun buildConfig(cornerRadius: Float): BlurConfig = BlurConfig(
        radius = 18f * density,
        tintColor = tintColor,
        tintAlpha = if (isDark) 0.44f else 0.50f,
        saturation = 1.32f,
        brightness = if (isDark) 1.06f else 1.03f,
        cornerRadius = cornerRadius,
        glass = GlassStyle(
            refraction = 8f * density,
            edgeWidth = 10f * density,
            dispersion = 0.35f,
            highlight = if (isDark) 0.78f else 0.92f,
            lightAngle = 225f,
            gloss = 0f,
        ),
    )
}
