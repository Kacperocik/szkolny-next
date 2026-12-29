package pl.szczodrzynski.navlib

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import androidx.annotation.ChecksSdkIntAtLeast
import androidx.annotation.ColorInt
import androidx.annotation.RequiresApi
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.withClip
import androidx.core.view.isVisible
import com.google.android.material.color.MaterialColors
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.Shapeable
import dev.blurengine.mrsluffy.core.BlurGradient
import dev.blurengine.mrsluffy.core.GlassStyle
import dev.blurengine.mrsluffy.view.BlurView
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Factory and optical tuning presets for Liquid Glass surfaces powered by MrSluffy/blur-engine.
 *
 * All [BlurView] instantiation is strictly guarded behind Android 10 (API 29) so the app stays
 * 100% compatible with minSdk 21 when running on older devices or when Liquid Glass is disabled.
 */
object LiquidGlassHelper {

    @get:ChecksSdkIntAtLeast(api = Build.VERSION_CODES.Q)
    val isSupported: Boolean
        get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q

    fun isDarkTheme(context: Context): Boolean {
        val bg = getColorFromAttr(context, android.R.attr.colorBackground)
        return ColorUtils.calculateLuminance(bg) < 0.5
    }

    @ColorInt
    internal fun surfaceGlassTint(context: Context, primaryMix: Float): Int {
        val isDark = isDarkTheme(context)
        val base = if (isDark) {
            MaterialColors.getColor(
                context,
                com.google.android.material.R.attr.colorSurfaceContainer,
                0xFF1C1E24.toInt()
            )
        } else {
            MaterialColors.getColor(
                context,
                com.google.android.material.R.attr.colorSurface,
                Color.WHITE
            )
        }
        val primary = MaterialColors.getColor(
            context,
            androidx.appcompat.R.attr.colorPrimary,
            base
        )
        return ColorUtils.blendARGB(base, primary, primaryMix)
    }

    /**
     * Floating Liquid Glass pill for the main toolbar and bottom bar.
     */
    @RequiresApi(Build.VERSION_CODES.Q)
    fun createFloatingBarBlurView(
        context: Context,
        cornerRadiusDp: Float = 28f,
    ): BlurView {
        val density = context.resources.displayMetrics.density
        val isDark = isDarkTheme(context)
        val tint = surfaceGlassTint(context, primaryMix = if (isDark) 0.10f else 0.06f)

        return BlurView(context).apply {
            blurRadius = 26f * density
            cornerRadius = cornerRadiusDp * density
            setTint(tint, if (isDark) 0.44f else 0.54f)
            saturation = if (isDark) 1.55f else 1.45f
            brightness = if (isDark) 1.02f else 1.03f
            glass = GlassStyle(
                refraction = 10f * density,
                edgeWidth = 16f * density,
                dispersion = if (isDark) 0.40f else 0.35f,
                highlight = if (isDark) 0.72f else 0.85f,
                lightAngle = 225f,
                // blur-engine's GlassLighting draws gloss with a non-dithered LinearGradient,
                // causing visible 8-bit diagonal banding on dark/wide surfaces.
                gloss = 0f,
            )
            elevation = 8f * density
            isClickable = false
            isFocusable = false
        }
    }

    /**
     * Creates a floating Liquid Glass capsule [FrameLayout] with an internal [BlurView]
     * capturing [sourceView], rounded outline clipping, dynamic pill/rounded corner syncing,
     * and a floating drop shadow matching the main toolbar.
     *
     * Add bar content (such as a `TabLayout` or filter widget) on top of child 0 ([BlurView])
     * using margins on the content view rather than padding on the capsule so the internal
     * [BlurView] always fills 100% of the capsule bounds even with `WRAP_CONTENT` height.
     */
    @RequiresApi(Build.VERSION_CODES.Q)
    fun createFloatingGlassCapsule(
        context: Context,
        sourceView: View,
        maxCornerRadiusDp: Float = 24f,
        shadowElevationDp: Float = 5f,
    ): FrameLayout {
        val density = context.resources.displayMetrics.density
        val maxRadiusPx = maxCornerRadiusDp * density
        val blurView = createFloatingBarBlurView(context, cornerRadiusDp = maxCornerRadiusDp).apply {
            this.sourceView = sourceView
            elevation = 0f
            translationZ = 0f
        }

        val capsule = object : FrameLayout(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                super.onMeasure(widthMeasureSpec, heightMeasureSpec)
                val w = measuredWidth
                val h = measuredHeight
                if (w > 0 && h > 0 && (blurView.measuredWidth != w || blurView.measuredHeight != h)) {
                    blurView.measure(
                        MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY),
                    )
                }
            }

            override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
                super.onSizeChanged(w, h, oldw, oldh)
                if (w > 0 && h > 0) {
                    val effectiveRadius = min(maxRadiusPx, min(w, h) / 2f)
                    if (abs(blurView.cornerRadius - effectiveRadius) > 0.25f) {
                        blurView.cornerRadius = effectiveRadius
                    }
                    invalidateOutline()
                }
            }
        }

        // Initial 0x0 size avoids inflating WRAP_CONTENT height; onMeasure stretches blurView
        // to the exact final capsule dimensions on every pass.
        capsule.addView(blurView, 0, FrameLayout.LayoutParams(0, 0))
        capsule.background = null
        capsule.elevation = 0f
        capsule.translationZ = shadowElevationDp * density
        capsule.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                if (view.width > 0 && view.height > 0) {
                    val effectiveRadius = min(maxRadiusPx, min(view.width, view.height) / 2f)
                    outline.setRoundRect(0, 0, view.width, view.height, effectiveRadius)
                }
            }
        }
        capsule.clipToOutline = true
        return capsule
    }

    /**
     * Creates a floating Liquid Glass capsule that supports independent left and right outer
     * corner radii, allowing smooth per-frame shape morphing in lockstep with edge buttons
     * (e.g. a `ConnectedButtonToggleGroup`).
     */
    @RequiresApi(Build.VERSION_CODES.Q)
    fun createMorphableFloatingGlassCapsule(
        context: Context,
        sourceView: View,
        maxCornerRadiusDp: Float = 32f,
        shadowElevationDp: Float = 5f,
    ): MorphableGlassCapsule = MorphableGlassCapsule(
        context = context,
        sourceView = sourceView,
        maxCornerRadiusDp = maxCornerRadiusDp,
        shadowElevationDp = shadowElevationDp,
    )

    /**
     * Progressive edge blur fading smoothly from the status bar (fromTop = true)
     * or navigation bar (fromTop = false) into clear content.
     *
     * Explicitly clears `outlineProvider` and elevation so Android never casts a rectangular
     * drop shadow along the fade boundary.
     */
    @RequiresApi(Build.VERSION_CODES.Q)
    fun createProgressiveEdgeBlurView(
        context: Context,
        fromTop: Boolean,
    ): BlurView {
        val density = context.resources.displayMetrics.density
        val isDark = isDarkTheme(context)
        val bgColor = getColorFromAttr(context, android.R.attr.colorBackground)

        return BlurView(context).apply {
            blurRadius = 14f * density
            gradient = if (fromTop) BlurGradient.BottomToTop else BlurGradient.TopToBottom
            setTint(bgColor, if (isDark) 0.22f else 0.26f)
            saturation = 1.15f
            elevation = 0f
            translationZ = 0f
            outlineProvider = null
            clipToOutline = false
            isClickable = false
            isFocusable = false
        }
    }

    /**
     * Liquid Glass lens capsule positioned behind the ExtendedFloatingActionButton.
     */
    @RequiresApi(Build.VERSION_CODES.Q)
    fun createGlassFabBlurView(context: Context): BlurView {
        val density = context.resources.displayMetrics.density
        val isDark = isDarkTheme(context)
        val primaryContainer = MaterialColors.getColor(
            context,
            com.google.android.material.R.attr.colorPrimaryContainer,
            MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, Color.BLUE)
        )

        return BlurView(context).apply {
            blurRadius = 22f * density
            cornerRadius = 20f * density
            setTint(primaryContainer, if (isDark) 0.50f else 0.52f)
            saturation = 1.40f
            brightness = if (isDark) 1.04f else 1.01f
            glass = GlassStyle(
                refraction = 12f * density,
                edgeWidth = 12f * density,
                dispersion = 0.40f,
                highlight = 0.88f,
                lightAngle = 225f,
                gloss = 0f,
            )
            elevation = 6f * density
            translationZ = 0f
            isClickable = false
            isFocusable = false
        }
    }

    /**
     * Attaches a Liquid Glass [BlurView] lens behind a [FloatingActionButton] or
     * [ExtendedFloatingActionButton] inside its parent [ViewGroup], keeping position, size,
     * visibility, scale, alpha, outline shadow, and Material 3 Expressive corner-radius morphing
     * in lockstep on every frame.
     */
    @RequiresApi(Build.VERSION_CODES.Q)
    fun attachGlassToFab(
        fab: View,
        sourceView: View,
    ): BlurView? {
        val parent = fab.parent as? ViewGroup ?: return null
        val context = fab.context
        val density = context.resources.displayMetrics.density

        parent.clipChildren = false
        parent.clipToPadding = false

        val fabGlass = createGlassFabBlurView(context).apply {
            this.sourceView = sourceView
            elevation = 6f * density
            translationZ = 0f
            isVisible = false
        }

        // For FloatingActionButton, Material's internal RippleDrawable uses shapeDrawable as content
        // with mask = null, so a transparent backgroundTintList hides the ripple too. Attach an
        // explicit foreground RippleDrawable masked by a synced MaterialShapeDrawable so touch
        // feedback remains visible and follows expressive corner morphing.
        val fabRippleMask: MaterialShapeDrawable? = if (fab is FloatingActionButton) {
            val mask = MaterialShapeDrawable(fab.shapeAppearanceModel).apply {
                fillColor = ColorStateList.valueOf(Color.WHITE)
            }
            val rippleColor = fab.rippleColorStateList ?: ColorStateList.valueOf(
                ColorUtils.setAlphaComponent(
                    MaterialColors.getColor(
                        fab,
                        com.google.android.material.R.attr.colorOnPrimaryContainer,
                        Color.BLACK,
                    ),
                    0x24,
                ),
            )
            fab.foreground = RippleDrawable(rippleColor, null, mask)
            mask
        } else {
            null
        }

        val fabBounds = RectF()
        var lastCornerRadius = -1f

        fun sync() {
            val visible = fab.isVisible &&
                fab.width > 0 &&
                fab.height > 0 &&
                fab.scaleX > 0.01f &&
                fab.scaleY > 0.01f &&
                fab.alpha > 0.01f

            if (!visible) {
                if (fabGlass.isVisible) fabGlass.isVisible = false
                return
            }

            if (!fabGlass.isVisible) fabGlass.isVisible = true

            val lp = fabGlass.layoutParams
            if (lp.width != fab.width || lp.height != fab.height) {
                lp.width = fab.width
                lp.height = fab.height
                fabGlass.layoutParams = lp
            }

            fabGlass.translationX = fab.x
            fabGlass.translationY = fab.y
            fabGlass.pivotX = fab.pivotX
            fabGlass.pivotY = fab.pivotY
            fabGlass.scaleX = fab.scaleX
            fabGlass.scaleY = fab.scaleY
            fabGlass.alpha = fab.alpha

            val maxRadius = min(fab.width, fab.height) / 2f
            val shapeable = fab as? Shapeable
            val radius = if (shapeable != null) {
                fabBounds.set(0f, 0f, fab.width.toFloat(), fab.height.toFloat())
                shapeable.shapeAppearanceModel.topLeftCornerSize
                    .getCornerSize(fabBounds)
                    .coerceIn(0f, maxRadius)
            } else {
                maxRadius
            }
            if (abs(radius - lastCornerRadius) > 0.05f) {
                lastCornerRadius = radius
                fabGlass.cornerRadius = radius
                if (shapeable != null) {
                    fabRippleMask?.shapeAppearanceModel = shapeable.shapeAppearanceModel
                }
            }
        }

        val preDrawListener = ViewTreeObserver.OnPreDrawListener {
            sync()
            true
        }
        var detached = false

        // Register BEFORE adding fabGlass so sync() runs ahead of BlurSurfaceRenderer.onPreDraw()
        // in the same frame (zero 1-frame lag during shape morphing or hide/show animations).
        parent.viewTreeObserver.addOnPreDrawListener(preDrawListener)
        parent.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                if (detached) {
                    detached = false
                    v.viewTreeObserver.addOnPreDrawListener(preDrawListener)
                }
            }

            override fun onViewDetachedFromWindow(v: View) {
                detached = true
                val vto = v.viewTreeObserver
                if (vto.isAlive) {
                    vto.removeOnPreDrawListener(preDrawListener)
                }
            }
        })

        val fabIndex = parent.indexOfChild(fab).coerceAtLeast(0)
        val glassLp: ViewGroup.LayoutParams = when (parent) {
            is CoordinatorLayout -> CoordinatorLayout.LayoutParams(0, 0).apply {
                gravity = Gravity.TOP or Gravity.START
            }
            is FrameLayout -> FrameLayout.LayoutParams(0, 0).apply {
                gravity = Gravity.TOP or Gravity.START
            }
            else -> ViewGroup.LayoutParams(0, 0)
        }
        parent.addView(fabGlass, fabIndex, glassLp)

        fab.backgroundTintList = ColorStateList.valueOf(Color.TRANSPARENT)
        if (fab is FloatingActionButton) {
            fab.compatElevation = 0f
            fab.compatHoveredFocusedTranslationZ = 0f
            fab.compatPressedTranslationZ = 0f
        }
        fab.elevation = 0f
        fab.stateListAnimator = null
        fab.outlineProvider = null
        fab.clipToOutline = false
        fab.translationZ = 7f * density

        return fabGlass
    }

    /**
     * Interactive gesture-driven backdrop blur scrim for [pl.szczodrzynski.navlib.bottomsheet.NavBottomSheet].
     * Starts at progress 0 so a closed sheet has zero capture overhead.
     */
    @RequiresApi(Build.VERSION_CODES.Q)
    fun createSheetScrimBlurView(context: Context): BlurView {
        val density = context.resources.displayMetrics.density
        val isDark = isDarkTheme(context)

        return BlurView(context).apply {
            blurRadius = 20f * density
            setTint(Color.BLACK, if (isDark) 0.34f else 0.24f)
            saturation = 0.92f
            setBlurProgress(0f)
            isClickable = false
            isFocusable = false
        }
    }

    /**
     * Floating Liquid Glass container for [pl.szczodrzynski.navlib.bottomsheet.NavBottomSheet].
     */
    @RequiresApi(Build.VERSION_CODES.Q)
    fun createSheetPanelBlurView(context: Context): BlurView {
        val density = context.resources.displayMetrics.density
        val isDark = isDarkTheme(context)
        val tint = surfaceGlassTint(context, primaryMix = if (isDark) 0.08f else 0.05f)

        return BlurView(context).apply {
            blurRadius = 28f * density
            cornerRadius = 28f * density
            setTint(tint, if (isDark) 0.52f else 0.60f)
            saturation = if (isDark) 1.45f else 1.40f
            brightness = if (isDark) 1.00f else 1.02f
            glass = GlassStyle(
                refraction = 12f * density,
                edgeWidth = 18f * density,
                dispersion = 0.35f,
                highlight = if (isDark) 0.76f else 0.85f,
                lightAngle = 225f,
                gloss = 0f,
            )
            elevation = 12f * density
        }
    }

    /**
     * Translucent Liquid Glass backdrop for the sliding navigation drawer.
     * Starts at progress 0 and tracks [androidx.drawerlayout.widget.DrawerLayout] slide offset.
     */
    @RequiresApi(Build.VERSION_CODES.Q)
    fun createDrawerBlurView(context: Context): BlurView {
        val density = context.resources.displayMetrics.density
        val isDark = isDarkTheme(context)
        val tint = surfaceGlassTint(context, primaryMix = if (isDark) 0.08f else 0.05f)

        return BlurView(context).apply {
            blurRadius = 28f * density
            cornerRadius = 28f * density
            setTint(tint, if (isDark) 0.54f else 0.64f)
            saturation = if (isDark) 1.40f else 1.35f
            brightness = if (isDark) 1.00f else 1.02f
            glass = GlassStyle(
                refraction = 10f * density,
                edgeWidth = 16f * density,
                dispersion = 0.30f,
                highlight = if (isDark) 0.68f else 0.76f,
                lightAngle = 225f,
                gloss = 0f,
            )
            setBlurProgress(0f)
            isClickable = false
            isFocusable = false
        }
    }

    /**
     * Translucent glass surface for the mini-drawer sidebar when visible.
     */
    @RequiresApi(Build.VERSION_CODES.Q)
    fun createMiniDrawerBlurView(context: Context): BlurView {
        val density = context.resources.displayMetrics.density
        val isDark = isDarkTheme(context)
        val tint = surfaceGlassTint(context, primaryMix = if (isDark) 0.06f else 0.04f)

        return BlurView(context).apply {
            blurRadius = 24f * density
            setTint(tint, if (isDark) 0.48f else 0.56f)
            saturation = 1.35f
            isClickable = false
            isFocusable = false
        }
    }
}

/**
 * Floating Liquid Glass capsule with independently controllable left and right outer corner radii.
 *
 * Uses an internal [BlurView] (without uniform-radius clipping or `GlassStyle`) clipped by an
 * asymmetric rounded-rect [Path], paired with asymmetric Canvas glass lighting (inner edge shading
 * + diagonal lit rim) and a synchronized [ViewOutlineProvider] for accurate drop-shadow morphing
 * without per-frame RenderEffect shader rebuilds.
 */
@SuppressLint("ViewConstructor")
@RequiresApi(Build.VERSION_CODES.Q)
class MorphableGlassCapsule internal constructor(
    context: Context,
    sourceView: View,
    maxCornerRadiusDp: Float = 32f,
    shadowElevationDp: Float = 5f,
) : FrameLayout(context) {

    private val density = context.resources.displayMetrics.density
    private val isDark = LiquidGlassHelper.isDarkTheme(context)
    private val maxRadiusPx = maxCornerRadiusDp * density
    private val edgeWidthPx = 16f * density
    private val highlightStrength = if (isDark) 0.72f else 0.85f
    private val lightAngleDeg = 225f

    private var requestedLeftRadiusPx = Float.NaN
    private var requestedRightRadiusPx = Float.NaN
    private var effectiveLeftRadiusPx = 0f
    private var effectiveRightRadiusPx = 0f

    private val outerRect = RectF()
    private val outerRadii = FloatArray(8)
    private val clipPath = Path()

    private val strokeRect = RectF()
    private val strokeRadii = FloatArray(8)
    private val strokePath = Path()

    private val rimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private val shadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
    private var shadeWidthPx = 1f
    private var shaderW = -1
    private var shaderH = -1

    private val blurView = BlurView(context).apply {
        blurRadius = 26f * density
        cornerRadius = 0f
        setTint(
            LiquidGlassHelper.surfaceGlassTint(context, primaryMix = if (isDark) 0.10f else 0.06f),
            if (isDark) 0.44f else 0.54f,
        )
        saturation = if (isDark) 1.55f else 1.45f
        brightness = if (isDark) 1.02f else 1.03f
        glass = null
        this.sourceView = sourceView
        elevation = 0f
        translationZ = 0f
        isClickable = false
        isFocusable = false
    }

    init {
        // Initial 0x0 size avoids inflating WRAP_CONTENT height; onMeasure stretches blurView
        // to the exact final capsule dimensions on every pass.
        addView(blurView, 0, LayoutParams(0, 0))
        background = null
        elevation = 0f
        translationZ = shadowElevationDp * density
        clipToOutline = false
        outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                val w = view.width
                val h = view.height
                if (w <= 0 || h <= 0) return
                if (clipPath.isEmpty) {
                    updateGeometry(w, h)
                }
                if (abs(effectiveLeftRadiusPx - effectiveRightRadiusPx) < 0.25f) {
                    outline.setRoundRect(0, 0, w, h, effectiveLeftRadiusPx)
                } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    outline.setPath(clipPath)
                } else {
                    @Suppress("DEPRECATION")
                    outline.setConvexPath(clipPath)
                }
            }
        }
    }

    /**
     * Updates the outer-left (`topLeft`/`bottomLeft`) and outer-right (`topRight`/`bottomRight`)
     * corner radii in pixels, clamping each to the capsule's pill ceiling.
     */
    fun setOuterCornerRadii(leftRadiusPx: Float, rightRadiusPx: Float) {
        val clampedLeft = leftRadiusPx.coerceAtLeast(0f)
        val clampedRight = rightRadiusPx.coerceAtLeast(0f)
        if (!requestedLeftRadiusPx.isNaN() &&
            !requestedRightRadiusPx.isNaN() &&
            abs(requestedLeftRadiusPx - clampedLeft) < 0.05f &&
            abs(requestedRightRadiusPx - clampedRight) < 0.05f
        ) {
            return
        }
        requestedLeftRadiusPx = clampedLeft
        requestedRightRadiusPx = clampedRight
        if (width > 0 && height > 0) {
            updateGeometry(width, height)
            invalidateOutline()
            invalidate()
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val w = measuredWidth
        val h = measuredHeight
        if (w > 0 && h > 0 && (blurView.measuredWidth != w || blurView.measuredHeight != h)) {
            blurView.measure(
                MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY),
            )
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        if (w > 0 && h > 0) {
            updateGeometry(w, h)
            invalidateOutline()
        }
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (width <= 0 || height <= 0) {
            super.dispatchDraw(canvas)
            return
        }
        if (clipPath.isEmpty) {
            updateGeometry(width, height)
        }
        canvas.withClip(clipPath) {
            super.dispatchDraw(this)
        }
    }

    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        val result = super.drawChild(canvas, child, drawingTime)
        if (child === blurView && width > 0 && height > 0) {
            drawAsymmetricGlassLighting(canvas, width, height)
        }
        return result
    }

    private fun updateGeometry(w: Int, h: Int) {
        val cap = min(maxRadiusPx, min(w, h) / 2f)
        val rL = if (requestedLeftRadiusPx.isNaN()) cap else requestedLeftRadiusPx.coerceIn(0f, cap)
        val rR = if (requestedRightRadiusPx.isNaN()) cap else requestedRightRadiusPx.coerceIn(0f, cap)
        effectiveLeftRadiusPx = rL
        effectiveRightRadiusPx = rR

        outerRadii[0] = rL; outerRadii[1] = rL
        outerRadii[2] = rR; outerRadii[3] = rR
        outerRadii[4] = rR; outerRadii[5] = rR
        outerRadii[6] = rL; outerRadii[7] = rL

        outerRect.set(0f, 0f, w.toFloat(), h.toFloat())
        clipPath.reset()
        clipPath.addRoundRect(outerRect, outerRadii, Path.Direction.CW)
    }

    private fun ensureLightingShaders(w: Int, h: Int) {
        if (w == shaderW && h == shaderH) return
        shaderW = w
        shaderH = h

        val a = Math.toRadians(lightAngleDeg.toDouble())
        val reach = hypot(w.toDouble(), h.toDouble()) / 2.0
        val cx = w / 2f
        val cy = h / 2f
        val lx = (cx + cos(a) * reach).toFloat()
        val ly = (cy + sin(a) * reach).toFloat()
        val fx = (cx - cos(a) * reach).toFloat()
        val fy = (cy - sin(a) * reach).toFloat()

        val hl = highlightStrength
        rimPaint.strokeWidth = (edgeWidthPx * RIM_FRACTION).coerceIn(1f, MAX_RIM)
        rimPaint.shader = LinearGradient(
            lx, ly, fx, fy,
            intArrayOf(white(0.85f * hl), white(0.25f * hl), white(0f), white(0.35f * hl)),
            floatArrayOf(0f, 0.3f, 0.6f, 1f),
            Shader.TileMode.CLAMP,
        )

        shadeWidthPx = maxOf(edgeWidthPx * SHADE_FRACTION, 1f)
        shadePaint.shader = LinearGradient(
            lx, ly, fx, fy,
            intArrayOf(black(0f), black(0f), black(0.10f + 0.12f * hl)),
            floatArrayOf(0f, 0.55f, 1f),
            Shader.TileMode.CLAMP,
        )
    }

    private fun drawAsymmetricGlassLighting(canvas: Canvas, w: Int, h: Int) {
        ensureLightingShaders(w, h)

        shadePaint.alpha = (255f / SHADE_STEPS).roundToInt().coerceAtLeast(1)
        for (i in 1..SHADE_STEPS) {
            val strokeW = shadeWidthPx * i / SHADE_STEPS
            val inset = strokeW / 2f
            shadePaint.strokeWidth = strokeW
            drawInsetAsymmetricRoundRect(canvas, w, h, inset, shadePaint)
        }

        if (highlightStrength > 0f) {
            val rimInset = rimPaint.strokeWidth / 2f
            rimPaint.alpha = 255
            drawInsetAsymmetricRoundRect(canvas, w, h, rimInset, rimPaint)
        }
    }

    private fun drawInsetAsymmetricRoundRect(
        canvas: Canvas,
        w: Int,
        h: Int,
        inset: Float,
        paint: Paint,
    ) {
        val rL = maxOf(effectiveLeftRadiusPx - inset, 0f)
        val rR = maxOf(effectiveRightRadiusPx - inset, 0f)
        strokeRadii[0] = rL; strokeRadii[1] = rL
        strokeRadii[2] = rR; strokeRadii[3] = rR
        strokeRadii[4] = rR; strokeRadii[5] = rR
        strokeRadii[6] = rL; strokeRadii[7] = rL

        strokeRect.set(inset, inset, w - inset, h - inset)
        strokePath.reset()
        strokePath.addRoundRect(strokeRect, strokeRadii, Path.Direction.CW)
        canvas.drawPath(strokePath, paint)
    }

    private fun white(a: Float) = ((a.coerceIn(0f, 1f) * 255).roundToInt() shl 24) or 0xFFFFFF
    private fun black(a: Float) = (a.coerceIn(0f, 1f) * 255).roundToInt() shl 24

    private companion object {
        const val RIM_FRACTION = 0.12f
        const val MAX_RIM = 6f
        const val SHADE_FRACTION = 0.5f
        const val SHADE_STEPS = 8
    }
}
