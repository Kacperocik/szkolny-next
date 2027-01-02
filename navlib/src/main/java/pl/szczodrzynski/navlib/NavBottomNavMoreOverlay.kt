package pl.szczodrzynski.navlib

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import androidx.annotation.ColorInt
import androidx.annotation.RequiresApi
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import com.google.android.material.color.MaterialColors
import com.google.android.material.shape.CornerFamily
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel
import com.mikepenz.iconics.IconicsDrawable
import com.mikepenz.iconics.utils.colorInt
import com.mikepenz.iconics.utils.sizeDp
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Floating rounded overflow menu anchored directly above [NavBottomNavBar].
 *
 * Lives in [NavView] above `nv_drawerLayout` and below `nv_bottomSheet`.
 * Supports both Standard Material 3 and Liquid Glass (API 29+) surfaces, active row pill highlight,
 * section divider, unread count pills, outside scrim tap-to-dismiss, and smooth entrance/exit.
 */
class NavBottomNavMoreOverlay @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : FrameLayout(context, attrs, defStyleAttr) {

    companion object {
        private const val CARD_CORNER_RADIUS_DP = 28f
        private const val ROW_CORNER_RADIUS_DP = 24f
    }

    private val density = resources.displayMetrics.density

    private val scrimView = View(context).apply {
        // Match NavBottomSheet's standard scrim dim (#99000000)
        setBackgroundColor(0x99000000.toInt())
        alpha = 0f
        isClickable = true
        isFocusable = true
        setOnClickListener { close() }
    }

    private val cardHost = PopupCardHost(context).apply {
        clipChildren = false
        clipToPadding = false
    }

    // Stored as View? to prevent BlurView class loading on API < 29
    private var cardBlurView: View? = null

    private var scaleXSpring: SpringAnimation? = null
    private var scaleYSpring: SpringAnimation? = null
    private var translationYSpring: SpringAnimation? = null
    private var alphaSpring: SpringAnimation? = null

    var isProfileButtonVisible: Boolean = true

    private val scrollView = object : ScrollView(context) {
        override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
            super.onScrollChanged(l, t, oldl, oldt)
            cardHost.syncEdgeFade()
        }
    }.apply {
        isVerticalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_IF_CONTENT_SCROLLS
        addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            cardHost.invalidate()
        }
    }

    private val itemsContainer = LinearLayout(context).apply {
        orientation = LinearLayout.VERTICAL
        val padV = (8 * density).roundToInt()
        setPadding(0, padV, 0, padV)
    }

    private var useLiquidGlass = false
    private var blurSourceView: View? = null
    private var bottomAnchorOffsetPx = 0

    var isOpen: Boolean = false
        private set

    var onOpenStateChanged: ((Boolean) -> Unit)? = null
    var onItemSelected: ((Int) -> Unit)? = null
    var onItemLongClick: ((Int, View) -> Boolean)? = null

    init {
        isVisible = false
        clipChildren = false
        clipToPadding = false

        addView(scrimView, LayoutParams(MATCH_PARENT, MATCH_PARENT))

        scrollView.addView(itemsContainer, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        cardHost.addView(scrollView, LayoutParams(MATCH_PARENT, WRAP_CONTENT))

        val marginH = (12 * density).roundToInt()
        addView(
            cardHost,
            LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.BOTTOM).apply {
                leftMargin = marginH
                rightMargin = marginH
                bottomMargin = (88 * density).roundToInt()
            }
        )

        applyCardSurface()
    }

    fun configureAppearance(liquidGlass: Boolean, blurSource: View?) {
        val enabled = liquidGlass && LiquidGlassHelper.isSupported && blurSource != null
        if (useLiquidGlass == enabled && blurSourceView === blurSource) return
        useLiquidGlass = enabled
        blurSourceView = blurSource
        applyCardSurface()
    }

    fun setBottomAnchorOffset(offsetPx: Int) {
        if (bottomAnchorOffsetPx == offsetPx) return
        bottomAnchorOffsetPx = offsetPx
        cardHost.updateLayoutParams<LayoutParams> {
            bottomMargin = offsetPx
        }
    }

    fun bindItems(
        items: List<NavBarItem>,
        selectedItemId: Int,
        unreadLookup: (Int) -> Int,
    ) {
        itemsContainer.removeAllViews()
        val primaryOverflow = items.filter { !it.isSecondaryGroup }
        val secondaryOverflow = items.filter { it.isSecondaryGroup }

        primaryOverflow.forEach { item ->
            itemsContainer.addView(createRowView(item, item.id == selectedItemId, unreadLookup(item.id)))
        }

        if (primaryOverflow.isNotEmpty() && secondaryOverflow.isNotEmpty()) {
            val dividerColor = if (useLiquidGlass) {
                val base = MaterialColors.getColor(
                    context,
                    com.google.android.material.R.attr.colorOnSurface,
                    Color.WHITE,
                )
                ColorUtils.setAlphaComponent(base, 0x26)
            } else {
                MaterialColors.getColor(
                    context,
                    com.google.android.material.R.attr.colorOutlineVariant,
                    0x33888888,
                )
            }
            val divider = View(context).apply {
                setBackgroundColor(dividerColor)
            }
            itemsContainer.addView(
                divider,
                LinearLayout.LayoutParams(MATCH_PARENT, (1f * density).roundToInt().coerceAtLeast(1)).apply {
                    val hMargin = (20 * density).roundToInt()
                    val vMargin = (8 * density).roundToInt()
                    leftMargin = hMargin
                    rightMargin = hMargin
                    topMargin = vMargin
                    bottomMargin = vMargin
                }
            )
        }

        secondaryOverflow.forEach { item ->
            itemsContainer.addView(createRowView(item, item.id == selectedItemId, unreadLookup(item.id)))
        }
        cardHost.invalidate()
    }

    private fun cancelCardAnimations() {
        scaleXSpring?.cancel()
        scaleYSpring?.cancel()
        translationYSpring?.cancel()
        alphaSpring?.cancel()
        scaleXSpring = null
        scaleYSpring = null
        translationYSpring = null
        alphaSpring = null
        cardHost.animate().setListener(null).cancel()
    }

    fun open() {
        if (isOpen) return
        isOpen = true
        onOpenStateChanged?.invoke(true)

        // Cap popup height cleanly so it never collides with the status bar in portrait or landscape,
        // while still wrapping tightly around shorter item lists.
        val maxCardHeight = ((resources.displayMetrics.heightPixels - bottomAnchorOffsetPx) * 0.72f)
            .roundToInt()
            .coerceAtLeast((180 * density).roundToInt())
        cardHost.maxHeightPx = maxCardHeight
        cardHost.measure(
            MeasureSpec.makeMeasureSpec(
                (resources.displayMetrics.widthPixels - (24 * density).roundToInt()).coerceAtLeast(0),
                MeasureSpec.EXACTLY,
            ),
            MeasureSpec.makeMeasureSpec(maxCardHeight, MeasureSpec.AT_MOST),
        )
        cardHost.requestLayout()

        scrimView.animate().cancel()
        cancelCardAnimations()

        isVisible = true
        scrimView.alpha = 0f
        cardHost.alpha = 0f
        cardHost.translationY = 36f * density
        cardHost.scaleX = 0.86f
        cardHost.scaleY = 0.86f
        cardHost.pivotX = cardHost.measuredWidth * (if (isProfileButtonVisible) 0.72f else 0.88f)
        cardHost.pivotY = cardHost.measuredHeight.toFloat()

        scrimView.animate()
            .alpha(1f)
            .setDuration(220L)
            .setInterpolator(DecelerateInterpolator())
            .start()

        // Material 3 Expressive spatial spring with lively bounce overshoot
        val scaleForce = SpringForce(1f).apply {
            dampingRatio = 0.62f
            stiffness = 520f
        }
        val translationForce = SpringForce(0f).apply {
            dampingRatio = 0.64f
            stiffness = 500f
        }
        val alphaForce = SpringForce(1f).apply {
            dampingRatio = SpringForce.DAMPING_RATIO_NO_BOUNCY
            stiffness = 800f
        }

        scaleXSpring = SpringAnimation(cardHost, DynamicAnimation.SCALE_X)
            .setSpring(scaleForce)
            .apply { start() }
        scaleYSpring = SpringAnimation(cardHost, DynamicAnimation.SCALE_Y)
            .setSpring(scaleForce)
            .apply { start() }
        translationYSpring = SpringAnimation(cardHost, DynamicAnimation.TRANSLATION_Y)
            .setSpring(translationForce)
            .apply { start() }
        alphaSpring = SpringAnimation(cardHost, DynamicAnimation.ALPHA)
            .setSpring(alphaForce)
            .apply { start() }
    }

    fun close(immediate: Boolean = false) {
        if (!isOpen && !isVisible) return
        isOpen = false
        onOpenStateChanged?.invoke(false)

        scrimView.animate().cancel()
        cancelCardAnimations()

        if (immediate) {
            isVisible = false
            scrimView.alpha = 0f
            cardHost.alpha = 0f
            cardHost.scaleX = 1f
            cardHost.scaleY = 1f
            cardHost.translationY = 0f
            return
        }

        scrimView.animate()
            .alpha(0f)
            .setDuration(160L)
            .start()

        cardHost.animate()
            .alpha(0f)
            .translationY(20f * density)
            .scaleX(0.92f)
            .scaleY(0.92f)
            .setDuration(160L)
            .setInterpolator(FastOutSlowInInterpolator())
            .setListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    if (!isOpen) {
                        isVisible = false
                    }
                }
            })
            .start()
    }

    fun toggle() {
        if (isOpen) close() else open()
    }

    private fun applyCardSurface() {
        cardBlurView?.let { existing ->
            cardHost.removeView(existing)
            cardBlurView = null
        }

        if (useLiquidGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            applyLiquidGlassCardSurfaceQ(blurSourceView!!)
        } else {
            val surfaceColor = MaterialColors.getColor(
                context,
                com.google.android.material.R.attr.colorSurfaceContainerHigh,
                elevateSurface(context, 6),
            )
            val outlineColor = ColorUtils.setAlphaComponent(
                MaterialColors.getColor(
                    context,
                    com.google.android.material.R.attr.colorOutlineVariant,
                    Color.GRAY,
                ),
                0x78,
            )
            val shapeModel = ShapeAppearanceModel.builder()
                .setAllCorners(CornerFamily.ROUNDED, CARD_CORNER_RADIUS_DP * density)
                .build()
            cardHost.background = MaterialShapeDrawable(shapeModel).apply {
                fillColor = ColorStateList.valueOf(surfaceColor)
                setStroke(1f * density, outlineColor)
            }
            cardHost.elevation = 12f * density
            cardHost.translationZ = 0f
            cardHost.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    if (view.width > 0 && view.height > 0) {
                        outline.setRoundRect(0, 0, view.width, view.height, CARD_CORNER_RADIUS_DP * density)
                    }
                }
            }
            cardHost.clipToOutline = true
            cardHost.glassEdgeFadeEnabled = false
            scrollView.translationZ = 0f
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun applyLiquidGlassCardSurfaceQ(source: View) {
        val radiusPx = CARD_CORNER_RADIUS_DP * density
        // Keep blurProgress = 1f permanently and animate cardHost alpha/translationY/scale
        // so blur-engine never renders pixelated low-progress fallback frames.
        val blur = LiquidGlassHelper.createSheetPanelBlurView(context).apply {
            this.sourceView = source
            this.cornerRadius = radiusPx
            this.elevation = 0f
            this.translationZ = 0f
            setBlurProgress(1f)
        }
        cardBlurView = blur

        cardHost.background = null
        cardHost.elevation = 0f
        cardHost.translationZ = 12f * density
        cardHost.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                if (view.width > 0 && view.height > 0) {
                    outline.setRoundRect(0, 0, view.width, view.height, radiusPx)
                }
            }
        }
        cardHost.clipToOutline = true
        // Initial 0x0 size prevents BlurView from inflating WRAP_CONTENT height;
        // PopupCardHost.onMeasure stretches blur to exact final card bounds on every pass.
        cardHost.addView(blur, 0, LayoutParams(0, 0))
        // Keep translationZ = 0f so scrollView stays in drawChild's saveLayer without Z-reordering
        // while still drawing above cardBlurView (child index 0).
        scrollView.translationZ = 0f
        cardHost.glassEdgeFadeEnabled = true
    }

    private inner class PopupCardHost(context: Context) : FrameLayout(context) {
        var maxHeightPx: Int = Int.MAX_VALUE

        private val edgeFade = LiquidGlassScrollEdgeFade(
            context = context,
            rimClearDp = 3f,
            fadeLengthDp = 24f,
            rampDistanceDp = 8f,
        )

        var glassEdgeFadeEnabled: Boolean
            get() = edgeFade.enabled
            set(value) {
                if (edgeFade.enabled != value) {
                    edgeFade.enabled = value
                    invalidate()
                }
            }

        fun syncEdgeFade() {
            edgeFade.syncScrollState(this, edgeFade.computeScrollViewStrengths(scrollView))
        }

        override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
            if (edgeFade.enabled && child === scrollView) {
                val (topStrength, bottomStrength) = edgeFade.computeScrollViewStrengths(scrollView)
                return edgeFade.drawChildWithFade(canvas, child, topStrength, bottomStrength) {
                    super.drawChild(canvas, child, drawingTime)
                }
            }
            return super.drawChild(canvas, child, drawingTime)
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            val clampedHeightSpec = if (maxHeightPx < Int.MAX_VALUE) {
                val incomingMode = MeasureSpec.getMode(heightMeasureSpec)
                val incomingSize = MeasureSpec.getSize(heightMeasureSpec)
                val limit = if (incomingMode == MeasureSpec.UNSPECIFIED) {
                    maxHeightPx
                } else {
                    min(incomingSize, maxHeightPx)
                }
                MeasureSpec.makeMeasureSpec(limit, MeasureSpec.AT_MOST)
            } else {
                heightMeasureSpec
            }
            super.onMeasure(widthMeasureSpec, clampedHeightSpec)
            val blur = cardBlurView
            if (blur != null && measuredWidth > 0 && measuredHeight > 0 &&
                (blur.measuredWidth != measuredWidth || blur.measuredHeight != measuredHeight)
            ) {
                blur.measure(
                    MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(measuredHeight, MeasureSpec.EXACTLY),
                )
            }
        }
    }

    private fun createRowView(
        item: NavBarItem,
        isSelected: Boolean,
        unreadCount: Int,
    ): View {
        val isDark = LiquidGlassHelper.isDarkTheme(context)
        val onSurface = MaterialColors.getColor(
            context,
            com.google.android.material.R.attr.colorOnSurface,
            if (isDark) Color.WHITE else Color.BLACK,
        )
        val contentColor = when {
            isSelected && !useLiquidGlass -> MaterialColors.getColor(
                context,
                com.google.android.material.R.attr.colorOnSecondaryContainer,
                onSurface,
            )
            isSelected && useLiquidGlass -> onSurface
            useLiquidGlass -> ColorUtils.setAlphaComponent(onSurface, 0xDF)
            else -> onSurface
        }

        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            isClickable = true
            isFocusable = true
            val hPad = (16 * density).roundToInt()
            setPadding(hPad, 0, hPad, 0)
            background = createRowBackground(isSelected, isDark, onSurface)
        }

        val iconView = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setImageDrawable(
                IconicsDrawable(context, item.icon).apply {
                    colorInt = contentColor
                    sizeDp = 22
                }
            )
        }
        val iconSize = (24 * density).roundToInt()
        row.addView(iconView, LinearLayout.LayoutParams(iconSize, iconSize))

        val titleView = TextView(context).apply {
            text = item.title
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f)
            setTextColor(contentColor)
            typeface = if (isSelected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        row.addView(
            titleView,
            LinearLayout.LayoutParams(0, WRAP_CONTENT, 1f).apply {
                marginStart = (16 * density).roundToInt()
            }
        )

        if (unreadCount > 0) {
            val badge = TextView(context).apply {
                text = if (unreadCount > 99) "99+" else unreadCount.toString()
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
                setTextColor(Color.WHITE)
                typeface = Typeface.DEFAULT_BOLD
                gravity = Gravity.CENTER
                minWidth = (22 * density).roundToInt()
                minHeight = (20 * density).roundToInt()
                setPadding((7 * density).roundToInt(), 0, (7 * density).roundToInt(), 0)
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 10f * density
                    setColor(0xFFE53935.toInt())
                }
            }
            row.addView(
                badge,
                LinearLayout.LayoutParams(WRAP_CONTENT, (20 * density).roundToInt()).apply {
                    marginStart = (8 * density).roundToInt()
                }
            )
        }

        @SuppressLint("ClickableViewAccessibility")
        row.setOnTouchListener { v, event ->
            v.handleExpressiveTouch(
                event = event,
                restCornerRadiusDp = ROW_CORNER_RADIUS_DP,
                pressedCornerRadiusDp = 12f,
            )
            false
        }
        row.setOnClickListener {
            close()
            onItemSelected?.invoke(item.id)
        }
        row.setOnLongClickListener {
            onItemLongClick?.invoke(item.id, iconView) ?: false
        }

        val rowMarginH = (8 * density).roundToInt()
        val rowMarginV = (2 * density).roundToInt()
        row.layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, (48 * density).roundToInt()).apply {
            leftMargin = rowMarginH
            rightMargin = rowMarginH
            topMargin = rowMarginV
            bottomMargin = rowMarginV
        }
        return row
    }

    private fun createRowBackground(
        isSelected: Boolean,
        isDark: Boolean,
        @ColorInt rippleBase: Int,
    ): Drawable {
        val radiusPx = ROW_CORNER_RADIUS_DP * density
        val shapeModel = ShapeAppearanceModel.builder()
            .setAllCorners(CornerFamily.ROUNDED, radiusPx)
            .build()

        val content: Drawable? = if (isSelected) {
            MaterialShapeDrawable(shapeModel).apply {
                if (useLiquidGlass) {
                    if (isDark) {
                        fillColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(Color.WHITE, 0x26))
                        setStroke(1f * density, ColorUtils.setAlphaComponent(Color.WHITE, 0x28))
                    } else {
                        val primary = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, Color.BLACK)
                        fillColor = ColorStateList.valueOf(ColorUtils.setAlphaComponent(primary, 0x22))
                        setStroke(1f * density, ColorUtils.setAlphaComponent(Color.WHITE, 0x70))
                    }
                } else {
                    val container = MaterialColors.getColor(
                        context,
                        com.google.android.material.R.attr.colorSecondaryContainer,
                        ColorUtils.setAlphaComponent(
                            MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, Color.BLUE),
                            0x2A,
                        ),
                    )
                    fillColor = ColorStateList.valueOf(container)
                }
            }
        } else {
            null
        }
        val mask = MaterialShapeDrawable(shapeModel).apply {
            fillColor = ColorStateList.valueOf(Color.WHITE)
        }
        val rippleColor = if (useLiquidGlass) {
            ColorUtils.setAlphaComponent(
                if (isDark) Color.WHITE else Color.BLACK,
                if (isDark) 52 else 46,
            )
        } else {
            ColorUtils.setAlphaComponent(rippleBase, 0x26)
        }
        return RippleDrawable(
            ColorStateList.valueOf(rippleColor),
            content,
            mask,
        )
    }
}
