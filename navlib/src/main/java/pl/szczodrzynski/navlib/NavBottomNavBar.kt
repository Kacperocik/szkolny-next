package pl.szczodrzynski.navlib

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.LinearGradient
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PathMeasure
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.text.TextUtils
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewOutlineProvider
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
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
import androidx.core.widget.TextViewCompat
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import com.google.android.material.color.MaterialColors
import com.google.android.material.shape.CornerFamily
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel
import com.mikepenz.iconics.IconicsDrawable
import com.mikepenz.iconics.typeface.IIcon
import com.mikepenz.iconics.utils.colorInt
import com.mikepenz.iconics.utils.sizeDp
import com.mikepenz.iconics.typeface.library.navlibfont.NavLibFont
import dev.blurengine.mrsluffy.view.BlurView
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Navigation destination displayed in [NavBottomNavBar] or its floating "More" popup.
 */
data class NavBarItem(
    val id: Int,
    val title: CharSequence,
    val icon: IIcon,
    val badgeCount: Int = 0,
    val isSecondaryGroup: Boolean = false,
    val shortTitle: CharSequence = title,
)

/**
 * Floating pill Bottom Navigation Bar with 3 primary tabs + a dynamic "More" slot (Revolut/Copilot
 * hybrid) and a detached circular profile avatar button on the right.
 *
 * Supports both Standard Material 3 and Liquid Glass (API 29+) styling, smooth sliding concentric
 * active indicator, swipe-up forwarding to [pl.szczodrzynski.navlib.bottomsheet.NavBottomSheet],
 * and tap/swipe profile switching on the detached avatar button.
 */
@SuppressLint("ClickableViewAccessibility")
class NavBottomNavBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : LinearLayout(context, attrs, defStyleAttr) {

    companion object {
        const val BAR_HEIGHT_DP = 64
        const val RAIL_WIDTH_DP = 76
        private const val RAIL_ITEM_HEIGHT_DP = 56
        private const val BAR_CORNER_RADIUS_DP = 32f
        private const val RAIL_CORNER_RADIUS_DP = 32f
        private const val INDICATOR_INSET_DP = 4f
        private const val INDICATOR_RADIUS_DP = 28f
        private const val PROFILE_GAP_DP = 10f
        private const val RAIL_PROFILE_GAP_DP = 8f
        private const val RAIL_COMPACT_HEIGHT_THRESHOLD_DP = 520
        private const val RAIL_MENU_BUTTON_SIZE_DP = 52
        private const val RAIL_MENU_BUTTON_COMPACT_SIZE_DP = 40
        private const val RAIL_MENU_ICON_SIZE_DP = 24
        private const val RAIL_MENU_ICON_COMPACT_SIZE_DP = 20
        private const val RAIL_MENU_PRESSED_RADIUS_DP = 16f
        private const val RAIL_MENU_PRESSED_COMPACT_RADIUS_DP = 12f
        private const val RAIL_MENU_GAP_COMPACT_DP = 6f
        private const val PROFILE_AVATAR_SIZE_DP = 48f
        private const val PROFILE_PRESSED_RADIUS_DP = 12f
        private const val PRIMARY_SLOTS_WITH_PROFILE = 3
        private const val PRIMARY_SLOTS_WITHOUT_PROFILE = 4
    }

    val maxPrimarySlots: Int
        get() = if (showProfileButton) PRIMARY_SLOTS_WITH_PROFILE else PRIMARY_SLOTS_WITHOUT_PROFILE

    var showProfileButton: Boolean = true
        set(value) {
            if (field == value) return
            field = value
            profileContainer?.isVisible = value
            if (!isVerticalRail) {
                ensureSlotViews()
            }
            renderSlots(animateIndicator = false)
            onProfileButtonVisibilityChanged?.invoke(value)
        }

    var isVerticalRail: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            syncProfileSwipeListener()
            buildSurfaces()
            renderSlots(animateIndicator = false)
        }

    private val isCompactRailHeight: Boolean
        get() = resources.configuration.screenHeightDp < RAIL_COMPACT_HEIGHT_THRESHOLD_DP

    private val currentRailMenuButtonSizeDp: Int
        get() = if (isCompactRailHeight) RAIL_MENU_BUTTON_COMPACT_SIZE_DP else RAIL_MENU_BUTTON_SIZE_DP

    private val currentRailMenuButtonSizePx: Int
        get() = (currentRailMenuButtonSizeDp * density).roundToInt()

    private val currentRailMenuIconSizeDp: Int
        get() = if (isCompactRailHeight) RAIL_MENU_ICON_COMPACT_SIZE_DP else RAIL_MENU_ICON_SIZE_DP

    private val currentRailMenuPressedRadiusDp: Float
        get() = if (isCompactRailHeight) RAIL_MENU_PRESSED_COMPACT_RADIUS_DP else RAIL_MENU_PRESSED_RADIUS_DP

    private val density = resources.displayMetrics.density
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val barHeightPx = (BAR_HEIGHT_DP * density).roundToInt()
    private val railWidthPx = (RAIL_WIDTH_DP * density).roundToInt()
    private val railItemHeightPx = (RAIL_ITEM_HEIGHT_DP * density).roundToInt()
    private val avatarSizePx = (PROFILE_AVATAR_SIZE_DP * density).roundToInt()
    private val indicatorInsetPx = (INDICATOR_INSET_DP * density).roundToInt()

    private val primaryItems = ArrayList<NavBarItem>()
    private val overflowItems = ArrayList<NavBarItem>()
    private val unreadCounts = HashMap<Int, Int>()

    private var pillContainer: FrameLayout? = null
    private var profileContainer: FrameLayout? = null
    private var pillSurfaceView: View? = null
    private var profileSurfaceView: View? = null
    private var profileGlassBlurView: View? = null
    private var profileStandardDrawable: MaterialShapeDrawable? = null
    private var profileOuterRadiusPx: Float = BAR_CORNER_RADIUS_DP * density

    private var railMenuContainer: FrameLayout? = null
    private var railMenuSurfaceView: View? = null
    private var railMenuGlassBlurView: View? = null
    private var railMenuStandardDrawable: MaterialShapeDrawable? = null
    private var railMenuCornerRadiusPx: Float = (RAIL_MENU_BUTTON_SIZE_DP / 2f) * density
    private var railMenuMorphAnimator: ValueAnimator? = null
    private var railMenuPressStartTimeMs: Long = 0L
    private var builtWithCompactRailHeight: Boolean = false

    private var railPillHost: RailPillHost? = null
    // Stored as View? to prevent BlurView class loading on API < 29
    private var railBlurView: View? = null
    private val railScrollView = object : ScrollView(context) {
        override fun onScrollChanged(l: Int, t: Int, oldl: Int, oldt: Int) {
            super.onScrollChanged(l, t, oldl, oldt)
            railPillHost?.syncEdgeFade()
        }
    }.apply {
        isVerticalScrollBarEnabled = false
        overScrollMode = OVER_SCROLL_IF_CONTENT_SCROLLS
        addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            railPillHost?.invalidate()
        }
    }
    private val railScrollContent = FrameLayout(context).apply {
        clipChildren = false
        clipToPadding = false
    }
    private val railItemsColumn = LinearLayout(context).apply {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL
        setPadding(indicatorInsetPx, indicatorInsetPx, indicatorInsetPx, indicatorInsetPx)
        clipChildren = false
        clipToPadding = false
    }
    private val railHolders = ArrayList<RailItemHolder>()
    private var railItemKeySignature: List<Pair<Int, Boolean>> = emptyList()

    private val indicatorView = View(context)
    private val slotsRow = LinearLayout(context).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        clipChildren = false
        clipToPadding = false
    }
    private val slotHolders = ArrayList<SlotHolder>(4)
    private var activeSlotIndex = 0
    private var activeRailIndex = -1
    private var indicatorAnimator: ValueAnimator? = null
    private var hasLaidOutIndicator = false

    val profileImageView: ToolbarProfileImageView = LayoutInflater.from(context)
        .inflate(R.layout.nav_bottom_nav_profile, this, false) as ToolbarProfileImageView

    private val pillProgressView = PillContourProgressView(context)

    fun showProgress(progress: Float = -1f) {
        pillProgressView.showProgress(progress)
    }

    fun hideProgress() {
        pillProgressView.hideProgress()
    }

    var moreLabel: CharSequence = "Więcej"
        set(value) {
            if (field == value) return
            field = value
            renderSlots(animateIndicator = false)
        }

    var onItemSelected: ((Int) -> Unit)? = null
    var onItemLongClick: ((Int, View) -> Boolean)? = null
    var onProfileClick: (() -> Unit)? = null
    var onProfileSwipe: ((ToolbarProfileImageView, Int) -> Unit)? = null
        set(value) {
            field = value
            syncProfileSwipeListener()
        }
    var onSwipeUpTouch: ((View, MotionEvent) -> Boolean)? = null
    var onMenuClick: (() -> Unit)? = null
    var onToggleMoreMenu: (() -> Unit)? = null
    var isMoreMenuOpenProvider: (() -> Boolean)? = null

    private var blurSourceView: View? = null
    private var useLiquidGlass = false

    var selectedItemId: Int = -1
        set(value) {
            if (field == value) return
            field = value
            renderSlots(animateIndicator = true)
            onSelectionChanged?.invoke(value)
        }

    internal var onSelectionChanged: ((Int) -> Unit)? = null
    internal var onOverflowDataChanged: (() -> Unit)? = null
    internal var onProfileButtonVisibilityChanged: ((Boolean) -> Unit)? = null

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        clipChildren = false
        clipToPadding = false

        slotsRow.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (!isVerticalRail && slotsRow.width > 0) {
                moveIndicatorToSlot(activeSlotIndex, animate = false)
                hasLaidOutIndicator = true
            }
        }
        railItemsColumn.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (isVerticalRail && railItemsColumn.width > 0) {
                moveIndicatorToRailItem(activeRailIndex, animate = false, scrollIntoView = !hasLaidOutIndicator)
                hasLaidOutIndicator = true
                railPillHost?.invalidate()
            }
        }

        profileImageView.enableExpressiveImageShapeMorph(
            pressedCornerRadiusDp = PROFILE_PRESSED_RADIUS_DP,
            onCornerRadiusChanged = ::applyProfileOuterCornerRadius,
        )
        profileImageView.setOnClickListener { onProfileClick?.invoke() }
        syncProfileSwipeListener()

        buildSurfaces()
    }

    override fun onConfigurationChanged(newConfig: Configuration?) {
        super.onConfigurationChanged(newConfig)
        val compactNow = (newConfig?.screenHeightDp ?: resources.configuration.screenHeightDp) < RAIL_COMPACT_HEIGHT_THRESHOLD_DP
        if (isVerticalRail && builtWithCompactRailHeight != compactNow) {
            buildSurfaces()
            renderSlots(animateIndicator = false)
        }
    }

    private fun syncProfileSwipeListener() {
        profileImageView.onProfileSwipe = if (isVerticalRail) null else onProfileSwipe
    }

    private fun applyProfileOuterCornerRadius(innerRadiusPx: Float) {
        val scale = barHeightPx.toFloat() / avatarSizePx.toFloat()
        val outerR = (innerRadiusPx * scale).coerceIn(0f, barHeightPx / 2f)
        if (abs(profileOuterRadiusPx - outerR) < 0.05f) return
        profileOuterRadiusPx = outerR

        if (useLiquidGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            updateProfileGlassCornerRadiusQ(outerR)
        } else {
            profileStandardDrawable?.setCornerSize(outerR)
            profileContainer?.invalidateOutline()
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun updateProfileGlassCornerRadiusQ(radiusPx: Float) {
        (profileGlassBlurView as? BlurView)?.cornerRadius = radiusPx
        profileSurfaceView?.invalidateOutline()
    }

    fun configureAppearance(liquidGlass: Boolean, blurSource: View?) {
        val enabled = liquidGlass && LiquidGlassHelper.isSupported && blurSource != null
        if (useLiquidGlass == enabled && blurSourceView === blurSource && (pillContainer != null || railPillHost != null)) {
            return
        }
        useLiquidGlass = enabled
        blurSourceView = blurSource
        buildSurfaces()
        renderSlots(animateIndicator = false)
    }

    fun setItems(primary: List<NavBarItem>, overflow: List<NavBarItem>) {
        primaryItems.clear()
        primaryItems.addAll(primary.take(maxPrimarySlots))
        overflowItems.clear()
        overflowItems.addAll(overflow)
        renderSlots(animateIndicator = false)
        onOverflowDataChanged?.invoke()
    }

    fun getPrimaryItems(): List<NavBarItem> = primaryItems
    fun getOverflowItems(): List<NavBarItem> = overflowItems

    fun setUnreadCounts(counts: Map<Int, Int>) {
        unreadCounts.clear()
        unreadCounts.putAll(counts)
        renderSlots(animateIndicator = false)
        onOverflowDataChanged?.invoke()
    }

    fun getUnreadCount(itemId: Int): Int = unreadCounts[itemId] ?: 0

    fun setProfileImage(drawable: Drawable?, swipeOffset: Int = 0) {
        if (swipeOffset != 0 && !isVerticalRail) {
            profileImageView.slideToProfile(drawable, swipeOffset)
        } else {
            profileImageView.setImageDrawable(drawable)
        }
    }

    fun setMoreMenuOpenState(open: Boolean) {
        if (isVerticalRail) return
        // Keep subtle visual emphasis on the "More" slot while popup is open
        slotHolders.getOrNull(maxPrimarySlots)?.chevronIcon?.animate()
            ?.rotation(if (open) 180f else 0f)
            ?.setDuration(180L)
            ?.start()
    }

    private fun buildSurfaces() {
        indicatorAnimator?.cancel()
        indicatorAnimator = null
        railMenuMorphAnimator?.cancel()
        railMenuMorphAnimator = null
        (indicatorView.parent as? FrameLayout)?.removeView(indicatorView)
        (slotsRow.parent as? FrameLayout)?.removeView(slotsRow)
        (pillProgressView.parent as? FrameLayout)?.removeView(pillProgressView)
        (profileImageView.parent as? FrameLayout)?.removeView(profileImageView)
        (railScrollView.parent as? FrameLayout)?.removeView(railScrollView)
        (railScrollContent.parent as? ScrollView)?.removeView(railScrollContent)
        (railItemsColumn.parent as? FrameLayout)?.removeView(railItemsColumn)
        removeAllViews()
        pillContainer = null
        pillSurfaceView = null
        railPillHost = null
        railBlurView = null
        railMenuContainer = null
        railMenuSurfaceView = null
        railMenuGlassBlurView = null
        railMenuStandardDrawable = null
        railMenuCornerRadiusPx = currentRailMenuButtonSizePx / 2f
        railHolders.clear()
        railItemKeySignature = emptyList()
        railItemsColumn.removeAllViews()
        hasLaidOutIndicator = false
        indicatorView.translationX = 0f
        indicatorView.translationY = 0f

        if (isVerticalRail) {
            buildVerticalRailSurfaces()
            return
        }

        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL

        // 1. Left pill container (primary + More)
        val pillHost = SwipeUpPillContainer(context)
        val pillLp = LayoutParams(0, barHeightPx, 1f)

        if (useLiquidGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val source = blurSourceView!!
            val glassCapsule = LiquidGlassHelper.createFloatingGlassCapsule(
                context = context,
                sourceView = source,
                maxCornerRadiusDp = BAR_CORNER_RADIUS_DP,
                shadowElevationDp = 6f,
            )
            pillSurfaceView = glassCapsule
            pillHost.addView(glassCapsule, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            pillHost.clipChildren = false
            pillHost.clipToPadding = false
            pillHost.elevation = 0f
            pillHost.translationZ = 0f
        } else {
            pillSurfaceView = null
            pillHost.background = createStandardCapsuleDrawable(BAR_CORNER_RADIUS_DP)
            pillHost.elevation = 6f * density
            pillHost.translationZ = 0f
            pillHost.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    if (view.width > 0 && view.height > 0) {
                        outline.setRoundRect(0, 0, view.width, view.height, min(view.width, view.height) / 2f)
                    }
                }
            }
            pillHost.clipToOutline = true
        }

        // Concentric top-rim progress indicator sitting cleanly inside the outer glass bezel
        pillProgressView.configure(
            liquidGlass = useLiquidGlass,
            verticalRightEdge = false,
            maxCornerRadiusDp = BAR_CORNER_RADIUS_DP,
        )
        pillProgressView.translationZ = if (useLiquidGlass) 6.5f * density else 0f
        pillHost.addView(
            pillProgressView,
            FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT),
        )

        // Sliding concentric active pill indicator (no drop shadow)
        indicatorView.background = createActiveIndicatorDrawable()
        indicatorView.isVisible = false
        indicatorView.elevation = 0f
        indicatorView.outlineProvider = null
        indicatorView.translationZ = if (useLiquidGlass) 7f * density else 0f

        slotsRow.translationZ = if (useLiquidGlass) 8f * density else 0f

        pillHost.addView(
            indicatorView,
            FrameLayout.LayoutParams(0, barHeightPx - indicatorInsetPx * 2).apply {
                gravity = Gravity.START or Gravity.CENTER_VERTICAL
                topMargin = indicatorInsetPx
                bottomMargin = indicatorInsetPx
            }
        )
        pillHost.addView(
            slotsRow,
            FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT).apply {
                leftMargin = indicatorInsetPx
                rightMargin = indicatorInsetPx
                topMargin = indicatorInsetPx
                bottomMargin = indicatorInsetPx
            }
        )

        pillContainer = pillHost
        addView(pillHost, pillLp)

        // 2. Detached circular profile avatar button on the right
        val profileHost = createProfileHost()
        val profileLp = LayoutParams(barHeightPx, barHeightPx).apply {
            marginStart = (PROFILE_GAP_DP * density).roundToInt()
        }
        profileContainer = profileHost
        addView(profileHost, profileLp)

        ensureSlotViews()
    }

    private fun buildVerticalRailSurfaces() {
        orientation = VERTICAL
        gravity = Gravity.CENTER_HORIZONTAL

        // 1. Profile avatar button first at the top (no swipe-to-switch in side-rail mode)
        val profileHost = createProfileHost()
        val profileLp = LayoutParams(barHeightPx, barHeightPx).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            bottomMargin = (RAIL_PROFILE_GAP_DP * density).roundToInt()
        }
        profileContainer = profileHost
        addView(profileHost, profileLp)

        // 2. Vertical pill container showing all destinations one below another (scrollable)
        val railWrapper = FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
        }
        val railHost = RailPillHost(context).apply {
            clipChildren = false
            clipToPadding = false
        }

        if (useLiquidGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            applyVerticalRailGlassSurfaceQ(railHost, blurSourceView!!)
        } else {
            railBlurView = null
            railHost.background = createStandardCapsuleDrawable(RAIL_CORNER_RADIUS_DP)
            railHost.elevation = 6f * density
            railHost.translationZ = 0f
            railHost.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    if (view.width > 0 && view.height > 0) {
                        val r = min(RAIL_CORNER_RADIUS_DP * density, min(view.width, view.height) / 2f)
                        outline.setRoundRect(0, 0, view.width, view.height, r)
                    }
                }
            }
            railHost.clipToOutline = true
            railHost.glassEdgeFadeEnabled = false
            railScrollView.translationZ = 0f
        }

        indicatorView.background = createActiveIndicatorDrawable()
        indicatorView.isVisible = false
        indicatorView.elevation = 0f
        indicatorView.outlineProvider = null
        indicatorView.translationZ = 0f

        railScrollContent.addView(
            indicatorView,
            FrameLayout.LayoutParams(railWidthPx - indicatorInsetPx * 2, railItemHeightPx).apply {
                gravity = Gravity.TOP or Gravity.START
                leftMargin = indicatorInsetPx
                rightMargin = indicatorInsetPx
            }
        )
        railScrollContent.addView(
            railItemsColumn,
            FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        )
        railScrollView.addView(
            railScrollContent,
            FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        )
        // Concentric right-rim progress indicator between glass backdrop and scroll content
        pillProgressView.configure(
            liquidGlass = useLiquidGlass,
            verticalRightEdge = true,
            maxCornerRadiusDp = RAIL_CORNER_RADIUS_DP,
        )
        pillProgressView.translationZ = 0f
        railHost.addView(
            pillProgressView,
            FrameLayout.LayoutParams(0, 0),
        )

        railHost.addView(
            railScrollView,
            FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT)
        )

        railPillHost = railHost
        railWrapper.addView(
            railHost,
            FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT, Gravity.TOP)
        )
        addView(railWrapper, LayoutParams(railWidthPx, 0, 1f))

        // 3. Detached circular three-dots menu button at the bottom to open NavBottomSheet
        val compact = isCompactRailHeight
        builtWithCompactRailHeight = compact
        val menuSizePx = currentRailMenuButtonSizePx
        val menuGapDp = if (compact) RAIL_MENU_GAP_COMPACT_DP else RAIL_PROFILE_GAP_DP
        val menuHost = createRailMenuButtonHost()
        val menuLp = LayoutParams(menuSizePx, menuSizePx).apply {
            gravity = Gravity.CENTER_HORIZONTAL
            topMargin = (menuGapDp * density).roundToInt()
        }
        railMenuContainer = menuHost
        addView(menuHost, menuLp)
    }

    private fun createRailMenuButtonHost(): FrameLayout {
        val menuSizeDp = currentRailMenuButtonSizeDp
        val menuSizePx = currentRailMenuButtonSizePx
        val restRadiusPx = menuSizePx / 2f
        val pressedRadiusPx = currentRailMenuPressedRadiusDp * density
        railMenuCornerRadiusPx = restRadiusPx

        val menuHost = SwipeUpPillContainer(context).apply {
            isClickable = true
            isFocusable = true
            contentDescription = "Menu"
            setOnClickListener { onMenuClick?.invoke() }
            setOnTouchListener { _, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        railMenuPressStartTimeMs = android.os.SystemClock.uptimeMillis()
                        animateRailMenuCornerRadius(pressedRadiusPx, delayMs = 0L)
                    }
                    MotionEvent.ACTION_UP,
                    MotionEvent.ACTION_CANCEL,
                    MotionEvent.ACTION_OUTSIDE -> {
                        val elapsed = android.os.SystemClock.uptimeMillis() - railMenuPressStartTimeMs
                        val delay = (180L - elapsed).coerceAtLeast(0L)
                        animateRailMenuCornerRadius(restRadiusPx, delayMs = delay)
                    }
                }
                false
            }
        }

        if (useLiquidGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val source = blurSourceView!!
            val glassCircle = createMorphableRailMenuGlassCapsuleQ(source, menuSizeDp / 2f)
            railMenuStandardDrawable = null
            railMenuSurfaceView = glassCircle
            menuHost.addView(glassCircle, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            menuHost.clipChildren = false
            menuHost.clipToPadding = false
            menuHost.elevation = 0f
            menuHost.translationZ = 0f
        } else {
            railMenuGlassBlurView = null
            railMenuSurfaceView = null
            val standardBg = createStandardCapsuleDrawable(menuSizeDp / 2f).apply {
                setCornerSize(railMenuCornerRadiusPx)
            }
            railMenuStandardDrawable = standardBg
            menuHost.background = standardBg
            menuHost.elevation = 6f * density
            menuHost.translationZ = 0f
            menuHost.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    if (view.width > 0 && view.height > 0) {
                        val r = railMenuCornerRadiusPx.coerceIn(0f, min(view.width, view.height) / 2f)
                        outline.setRoundRect(0, 0, view.width, view.height, r)
                    }
                }
            }
            menuHost.clipToOutline = true
        }

        val rippleOverlay = View(context).apply {
            background = createSlotRippleDrawable()
            isClickable = false
            isFocusable = false
            isDuplicateParentStateEnabled = true
            translationZ = if (useLiquidGlass) 7f * density else 0f
        }
        menuHost.addView(rippleOverlay, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))

        val iconColor = MaterialColors.getColor(
            context,
            com.google.android.material.R.attr.colorOnSurface,
            if (LiquidGlassHelper.isDarkTheme(context)) Color.WHITE else Color.BLACK,
        )
        val iconSizeDp = currentRailMenuIconSizeDp
        val iconView = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setImageDrawable(
                IconicsDrawable(context, NavLibFont.Icon.nav_dots_vertical).apply {
                    colorInt = iconColor
                    sizeDp = iconSizeDp
                }
            )
            translationZ = if (useLiquidGlass) 8f * density else 0f
        }
        val iconSizePx = (iconSizeDp * density).roundToInt()
        menuHost.addView(iconView, FrameLayout.LayoutParams(iconSizePx, iconSizePx, Gravity.CENTER))

        return menuHost
    }

    private fun animateRailMenuCornerRadius(targetPx: Float, delayMs: Long) {
        railMenuMorphAnimator?.cancel()
        val startPx = railMenuCornerRadiusPx
        if (abs(startPx - targetPx) < 0.1f) {
            applyRailMenuCornerRadius(targetPx)
            return
        }
        railMenuMorphAnimator = ValueAnimator.ofFloat(startPx, targetPx).apply {
            duration = 220L
            startDelay = delayMs
            interpolator = FastOutSlowInInterpolator()
            addUpdateListener { anim ->
                applyRailMenuCornerRadius(anim.animatedValue as Float)
            }
            start()
        }
    }

    private fun applyRailMenuCornerRadius(radiusPx: Float) {
        val clamped = radiusPx.coerceIn(0f, currentRailMenuButtonSizePx / 2f)
        if (abs(railMenuCornerRadiusPx - clamped) < 0.05f) return
        railMenuCornerRadiusPx = clamped
        if (useLiquidGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            updateRailMenuGlassCornerRadiusQ(clamped)
        } else {
            railMenuStandardDrawable?.setCornerSize(clamped)
            railMenuContainer?.invalidateOutline()
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun updateRailMenuGlassCornerRadiusQ(radiusPx: Float) {
        (railMenuGlassBlurView as? BlurView)?.cornerRadius = radiusPx
        railMenuSurfaceView?.invalidateOutline()
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun createMorphableRailMenuGlassCapsuleQ(source: View, cornerRadiusDp: Float): FrameLayout {
        val blur = LiquidGlassHelper.createFloatingBarBlurView(
            context = context,
            cornerRadiusDp = cornerRadiusDp,
        ).apply {
            sourceView = source
            cornerRadius = railMenuCornerRadiusPx
            elevation = 0f
            translationZ = 0f
        }
        railMenuGlassBlurView = blur

        val capsule = object : FrameLayout(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                super.onMeasure(widthMeasureSpec, heightMeasureSpec)
                val w = measuredWidth
                val h = measuredHeight
                if (w > 0 && h > 0 && (blur.measuredWidth != w || blur.measuredHeight != h)) {
                    blur.measure(
                        MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY),
                    )
                }
            }
        }
        capsule.addView(blur, 0, FrameLayout.LayoutParams(0, 0))
        capsule.background = null
        capsule.elevation = 0f
        capsule.translationZ = 6f * density
        capsule.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                if (view.width > 0 && view.height > 0) {
                    val r = railMenuCornerRadiusPx.coerceIn(0f, min(view.width, view.height) / 2f)
                    outline.setRoundRect(0, 0, view.width, view.height, r)
                }
            }
        }
        capsule.clipToOutline = true
        return capsule
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun applyVerticalRailGlassSurfaceQ(railHost: RailPillHost, source: View) {
        val maxRadiusPx = RAIL_CORNER_RADIUS_DP * density
        val blur = LiquidGlassHelper.createFloatingBarBlurView(
            context = context,
            cornerRadiusDp = RAIL_CORNER_RADIUS_DP,
        ).apply {
            sourceView = source
            elevation = 0f
            translationZ = 0f
        }
        railBlurView = blur

        railHost.background = null
        railHost.elevation = 0f
        railHost.translationZ = 6f * density
        railHost.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                if (view.width > 0 && view.height > 0) {
                    val effectiveRadius = min(maxRadiusPx, min(view.width, view.height) / 2f)
                    outline.setRoundRect(0, 0, view.width, view.height, effectiveRadius)
                }
            }
        }
        railHost.clipToOutline = true
        railHost.addView(blur, 0, FrameLayout.LayoutParams(0, 0))
        // Keep translationZ = 0f so railScrollView participates in RailPillHost.drawChild's
        // LiquidGlassScrollEdgeFade saveLayer while still drawing above railBlurView (child 0).
        railScrollView.translationZ = 0f
        railHost.glassEdgeFadeEnabled = true
    }

    private fun createProfileHost(): FrameLayout {
        val profileHost = FrameLayout(context).apply {
            isClickable = true
            isFocusable = true
            setOnClickListener { onProfileClick?.invoke() }
            setOnTouchListener { _, event ->
                if (profileImageView.isEnabled) {
                    profileImageView.handleExpressiveImageTouch(
                        event,
                        pressedCornerRadiusDp = PROFILE_PRESSED_RADIUS_DP,
                    )
                }
                false
            }
        }

        if (useLiquidGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val source = blurSourceView!!
            val glassCircle = createMorphableProfileGlassCapsuleQ(source)
            profileStandardDrawable = null
            profileSurfaceView = glassCircle
            profileHost.addView(glassCircle, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            profileHost.clipChildren = false
            profileHost.clipToPadding = false
            profileHost.elevation = 0f
            profileHost.translationZ = 0f
            profileImageView.translationZ = 7f * density
        } else {
            profileGlassBlurView = null
            profileSurfaceView = null
            val standardBg = createStandardCapsuleDrawable(BAR_CORNER_RADIUS_DP).apply {
                setCornerSize(profileOuterRadiusPx)
            }
            profileStandardDrawable = standardBg
            profileHost.background = standardBg
            profileHost.elevation = 6f * density
            profileHost.translationZ = 0f
            profileHost.outlineProvider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    if (view.width > 0 && view.height > 0) {
                        val r = profileOuterRadiusPx.coerceIn(0f, min(view.width, view.height) / 2f)
                        outline.setRoundRect(0, 0, view.width, view.height, r)
                    }
                }
            }
            profileHost.clipToOutline = true
            profileImageView.translationZ = 0f
        }

        profileHost.addView(
            profileImageView,
            FrameLayout.LayoutParams(avatarSizePx, avatarSizePx, Gravity.CENTER)
        )
        profileHost.isVisible = showProfileButton
        return profileHost
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun createMorphableProfileGlassCapsuleQ(source: View): FrameLayout {
        val blur = LiquidGlassHelper.createFloatingBarBlurView(
            context = context,
            cornerRadiusDp = BAR_CORNER_RADIUS_DP,
        ).apply {
            sourceView = source
            cornerRadius = profileOuterRadiusPx
            elevation = 0f
            translationZ = 0f
        }
        profileGlassBlurView = blur

        val capsule = object : FrameLayout(context) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                super.onMeasure(widthMeasureSpec, heightMeasureSpec)
                val w = measuredWidth
                val h = measuredHeight
                if (w > 0 && h > 0 && (blur.measuredWidth != w || blur.measuredHeight != h)) {
                    blur.measure(
                        MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                        MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY),
                    )
                }
            }
        }
        capsule.addView(blur, 0, FrameLayout.LayoutParams(0, 0))
        capsule.background = null
        capsule.elevation = 0f
        capsule.translationZ = 6f * density
        capsule.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                if (view.width > 0 && view.height > 0) {
                    val r = profileOuterRadiusPx.coerceIn(0f, min(view.width, view.height) / 2f)
                    outline.setRoundRect(0, 0, view.width, view.height, r)
                }
            }
        }
        capsule.clipToOutline = true
        return capsule
    }

    private fun ensureSlotViews() {
        val totalSlots = maxPrimarySlots + 1
        if (slotHolders.size == totalSlots && slotsRow.childCount == totalSlots) return
        slotsRow.removeAllViews()
        slotHolders.clear()
        hasLaidOutIndicator = false

        repeat(totalSlots) { index ->
            val holder = createSlotView(isMoreSlot = index == maxPrimarySlots)
            slotHolders.add(holder)
            slotsRow.addView(
                holder.root,
                LayoutParams(0, MATCH_PARENT, 1f)
            )
        }
    }

    private fun createSlotView(isMoreSlot: Boolean): SlotHolder {
        val root = FrameLayout(context).apply {
            isClickable = true
            isFocusable = true
            background = createSlotRippleDrawable()
            clipChildren = false
            clipToPadding = false
        }

        val content = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            val hPad = (2 * density).roundToInt()
            val vPad = (4 * density).roundToInt()
            setPadding(hPad, vPad, hPad, vPad)
            clipChildren = false
            clipToPadding = false
        }

        val iconRow = FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
        }

        val iconView = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
        }
        val iconSizePx = (22 * density).roundToInt()
        iconRow.addView(iconView, FrameLayout.LayoutParams(iconSizePx, iconSizePx, Gravity.CENTER))

        val badgeView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            minWidth = (16 * density).roundToInt()
            minHeight = (16 * density).roundToInt()
            setPadding((4 * density).roundToInt(), 0, (4 * density).roundToInt(), 0)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 8f * density
                setColor(0xFFE53935.toInt())
            }
            isVisible = false
        }
        iconRow.addView(
            badgeView,
            FrameLayout.LayoutParams(WRAP_CONTENT, (16 * density).roundToInt(), Gravity.TOP or Gravity.END).apply {
                marginEnd = (-10 * density).roundToInt()
                topMargin = (-4 * density).roundToInt()
            }
        )

        val labelView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            letterSpacing = -0.02f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            includeFontPadding = false
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                this,
                8,
                11,
                1,
                TypedValue.COMPLEX_UNIT_SP,
            )
        }

        content.addView(iconRow, LayoutParams(WRAP_CONTENT, (24 * density).roundToInt()))
        content.addView(
            labelView,
            LayoutParams(MATCH_PARENT, (15 * density).roundToInt()).apply {
                topMargin = (2 * density).roundToInt()
            }
        )

        root.addView(content, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, Gravity.CENTER))

        // Compact up/down chevron positioned below the top-right badge area, above the label
        val chevronIcon = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            isVisible = false
        }
        if (isMoreSlot) {
            val chevronW = (9 * density).roundToInt()
            val chevronH = (12 * density).roundToInt()
            root.addView(
                chevronIcon,
                FrameLayout.LayoutParams(chevronW, chevronH, Gravity.END or Gravity.TOP).apply {
                    marginEnd = (4 * density).roundToInt()
                    topMargin = (21 * density).roundToInt()
                }
            )
        }

        return SlotHolder(
            root = root,
            content = content,
            iconView = iconView,
            labelView = labelView,
            badgeView = badgeView,
            chevronIcon = chevronIcon,
        )
    }

    private fun renderSlots(animateIndicator: Boolean) {
        if (isVerticalRail) {
            renderVerticalRail(animateIndicator)
            return
        }
        ensureSlotViews()
        val activeColor = resolveActiveContentColor()
        val inactiveColor = resolveInactiveContentColor()
        val primaryLimit = maxPrimarySlots
        val moreSlotIndex = primaryLimit

        val primaryMatchIndex = primaryItems.indexOfFirst { it.id == selectedItemId }
        val activeOverflowItem = if (primaryMatchIndex == -1) {
            overflowItems.firstOrNull { it.id == selectedItemId }
        } else {
            null
        }

        val resolvedActiveSlot = when {
            primaryMatchIndex in 0 until primaryLimit -> primaryMatchIndex
            activeOverflowItem != null -> moreSlotIndex
            else -> -1
        }
        activeSlotIndex = resolvedActiveSlot

        // Primary slots (0..primaryLimit-1)
        for (i in 0 until primaryLimit) {
            val holder = slotHolders[i]
            val item = primaryItems.getOrNull(i)
            if (item == null) {
                holder.root.isVisible = false
                continue
            }
            holder.root.isVisible = true
            val isSelected = (resolvedActiveSlot == i)
            val tint = if (isSelected) activeColor else inactiveColor

            holder.iconView.setImageDrawable(
                IconicsDrawable(context, item.icon).apply {
                    colorInt = tint
                    sizeDp = 22
                }
            )
            holder.labelView.text = item.shortTitle
            holder.labelView.setTextColor(tint)
            holder.labelView.typeface = if (isSelected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            holder.root.contentDescription = item.title

            val badge = unreadCounts[item.id] ?: item.badgeCount
            bindBadge(holder.badgeView, badge)

            holder.root.setOnClickListener {
                onItemSelected?.invoke(item.id)
            }
            holder.root.setOnLongClickListener {
                onItemLongClick?.invoke(item.id, holder.iconView) ?: false
            }
        }

        // Last slot: "Więcej" (or active overflow item + subtle ↕ indicator beside the icon)
        val moreHolder = slotHolders[moreSlotIndex]
        moreHolder.root.isVisible = overflowItems.isNotEmpty()
        if (overflowItems.isNotEmpty()) {
            val isMoreSelected = (resolvedActiveSlot == moreSlotIndex)
            val tint = if (isMoreSelected) activeColor else inactiveColor

            if (activeOverflowItem != null) {
                // Revolut-style morphed slot: show active overflow destination + compact icon-level chevron
                moreHolder.iconView.setImageDrawable(
                    IconicsDrawable(context, activeOverflowItem.icon).apply {
                        colorInt = tint
                        sizeDp = 21
                    }
                )
                moreHolder.labelView.text = activeOverflowItem.shortTitle
                moreHolder.labelView.setTextColor(tint)
                moreHolder.labelView.typeface = Typeface.DEFAULT_BOLD
                moreHolder.chevronIcon.setImageDrawable(
                    ChevronUpDownDrawable(
                        color = ColorUtils.setAlphaComponent(tint, 0xCC),
                        strokeWidthPx = 1.5f * density,
                    )
                )
                moreHolder.chevronIcon.isVisible = true
                moreHolder.root.contentDescription = "${activeOverflowItem.title}, $moreLabel"
            } else {
                // Default Copilot/Revolut "Więcej" slot with crisp ↕ chevrons
                moreHolder.iconView.setImageDrawable(
                    ChevronUpDownDrawable(
                        color = tint,
                        strokeWidthPx = 2.0f * density,
                    )
                )
                moreHolder.labelView.text = moreLabel
                moreHolder.labelView.setTextColor(tint)
                moreHolder.labelView.typeface = Typeface.DEFAULT
                moreHolder.chevronIcon.isVisible = false
                moreHolder.root.contentDescription = moreLabel
            }

            // Show total overflow unread count ONLY when slot 4 displays "Więcej";
            // when showing an active overflow destination, show only that destination's own unread count.
            val slot4Badge = if (activeOverflowItem != null) {
                unreadCounts[activeOverflowItem.id] ?: activeOverflowItem.badgeCount
            } else {
                overflowItems.sumOf { unreadCounts[it.id] ?: it.badgeCount }
            }
            bindBadge(moreHolder.badgeView, slot4Badge)

            moreHolder.root.setOnClickListener {
                onToggleMoreMenu?.invoke()
            }
            if (activeOverflowItem != null) {
                moreHolder.root.setOnLongClickListener {
                    onItemLongClick?.invoke(activeOverflowItem.id, moreHolder.iconView) ?: false
                }
            } else {
                moreHolder.root.setOnLongClickListener(null)
            }
        }

        moveIndicatorToSlot(resolvedActiveSlot, animate = animateIndicator && hasLaidOutIndicator)
    }

    private fun bindBadge(badgeView: TextView, count: Int) {
        if (count <= 0) {
            badgeView.isVisible = false
        } else {
            badgeView.text = if (count > 99) "99+" else count.toString()
            badgeView.isVisible = true
        }
    }

    private fun moveIndicatorToSlot(slotIndex: Int, animate: Boolean) {
        if (slotIndex !in slotHolders.indices) {
            indicatorView.isVisible = false
            return
        }
        val targetSlot = slotHolders[slotIndex].root
        if (!targetSlot.isVisible || targetSlot.width <= 0) {
            slotsRow.post {
                if (activeSlotIndex == slotIndex && targetSlot.width > 0) {
                    moveIndicatorToSlot(slotIndex, animate = false)
                }
            }
            return
        }

        val targetLeft = indicatorInsetPx + targetSlot.left.toFloat()
        val targetWidth = targetSlot.width

        if (indicatorView.layoutParams.width != targetWidth) {
            indicatorView.updateLayoutParams<FrameLayout.LayoutParams> {
                width = targetWidth
            }
        }

        if (!indicatorView.isVisible || !animate) {
            indicatorAnimator?.cancel()
            indicatorView.translationX = targetLeft
            indicatorView.isVisible = true
            return
        }

        val startX = indicatorView.translationX
        if (abs(startX - targetLeft) < 0.5f) {
            indicatorView.translationX = targetLeft
            return
        }

        indicatorAnimator?.cancel()
        indicatorAnimator = ValueAnimator.ofFloat(startX, targetLeft).apply {
            duration = 260L
            interpolator = FastOutSlowInInterpolator()
            addUpdateListener { anim ->
                indicatorView.translationX = anim.animatedValue as Float
            }
            start()
        }
    }

    @ColorInt
    private fun resolveActiveContentColor(): Int {
        return if (useLiquidGlass) {
            MaterialColors.getColor(
                context,
                com.google.android.material.R.attr.colorOnSurface,
                if (LiquidGlassHelper.isDarkTheme(context)) Color.WHITE else Color.BLACK,
            )
        } else {
            MaterialColors.getColor(
                context,
                com.google.android.material.R.attr.colorOnSecondaryContainer,
                MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, Color.BLACK),
            )
        }
    }

    @ColorInt
    private fun resolveInactiveContentColor(): Int {
        return if (useLiquidGlass) {
            val onSurface = MaterialColors.getColor(
                context,
                com.google.android.material.R.attr.colorOnSurface,
                if (LiquidGlassHelper.isDarkTheme(context)) Color.WHITE else Color.BLACK,
            )
            ColorUtils.setAlphaComponent(onSurface, 0xB0)
        } else {
            MaterialColors.getColor(
                context,
                com.google.android.material.R.attr.colorOnSurfaceVariant,
                ColorUtils.setAlphaComponent(
                    getColorFromAttr(context, android.R.attr.textColorPrimary),
                    0xB8,
                ),
            )
        }
    }

    private fun createStandardCapsuleDrawable(cornerRadiusDp: Float): MaterialShapeDrawable {
        val surfaceColor = MaterialColors.getColor(
            context,
            com.google.android.material.R.attr.colorSurfaceContainerHigh,
            elevateSurface(context, 4),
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
            .setAllCorners(CornerFamily.ROUNDED, cornerRadiusDp * density)
            .build()
        return MaterialShapeDrawable(shapeModel).apply {
            fillColor = ColorStateList.valueOf(surfaceColor)
            setStroke(1f * density, outlineColor)
        }
    }

    private fun createActiveIndicatorDrawable(): Drawable {
        val isDark = LiquidGlassHelper.isDarkTheme(context)
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = INDICATOR_RADIUS_DP * density
            if (useLiquidGlass) {
                if (isDark) {
                    setColor(ColorUtils.setAlphaComponent(Color.WHITE, 0x2A))
                    setStroke((1f * density).roundToInt().coerceAtLeast(1), ColorUtils.setAlphaComponent(Color.WHITE, 0x26))
                } else {
                    val primary = MaterialColors.getColor(context, androidx.appcompat.R.attr.colorPrimary, Color.BLACK)
                    setColor(ColorUtils.setAlphaComponent(primary, 0x24))
                    setStroke((1f * density).roundToInt().coerceAtLeast(1), ColorUtils.setAlphaComponent(Color.WHITE, 0x70))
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
                setColor(container)
            }
        }
    }

    private fun createSlotRippleDrawable(): Drawable {
        val rippleBase = MaterialColors.getColor(
            context,
            com.google.android.material.R.attr.colorOnSurface,
            Color.GRAY,
        )
        val mask = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = INDICATOR_RADIUS_DP * density
            setColor(Color.WHITE)
        }
        return RippleDrawable(
            ColorStateList.valueOf(ColorUtils.setAlphaComponent(rippleBase, 0x1E)),
            null,
            mask,
        )
    }

    /**
     * Pill container that forwards upward drag gestures to [onSwipeUpTouch] (opening NavBottomSheet)
     * without interfering with normal tab taps or DrawerLayout edge swipes.
     */
    private inner class SwipeUpPillContainer(context: Context) : FrameLayout(context) {
        private var downX = 0f
        private var downY = 0f
        private var draggingSheet = false

        override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
            val swipeListener = onSwipeUpTouch
            val moreOpen = isMoreMenuOpenProvider?.invoke() == true
            if (swipeListener == null || moreOpen) {
                draggingSheet = false
                return super.dispatchTouchEvent(ev)
            }

            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX
                    downY = ev.rawY
                    draggingSheet = false
                    swipeListener.invoke(this, ev)
                    return super.dispatchTouchEvent(ev)
                }
                MotionEvent.ACTION_MOVE -> {
                    swipeListener.invoke(this, ev)
                    if (!draggingSheet) {
                        val dyUp = downY - ev.rawY
                        val dx = abs(ev.rawX - downX)
                        if (dyUp > touchSlop && dyUp > dx) {
                            draggingSheet = true
                            val cancel = MotionEvent.obtain(ev).apply {
                                action = MotionEvent.ACTION_CANCEL
                            }
                            super.dispatchTouchEvent(cancel)
                            cancel.recycle()
                            return true
                        }
                        return super.dispatchTouchEvent(ev)
                    }
                    return true
                }
                MotionEvent.ACTION_UP,
                MotionEvent.ACTION_CANCEL -> {
                    swipeListener.invoke(this, ev)
                    if (draggingSheet) {
                        draggingSheet = false
                        return true
                    }
                    return super.dispatchTouchEvent(ev)
                }
                else -> {
                    swipeListener.invoke(this, ev)
                    return if (draggingSheet) true else super.dispatchTouchEvent(ev)
                }
            }
        }
    }

    private fun renderVerticalRail(animateIndicator: Boolean) {
        val allItems = ArrayList<NavBarItem>(primaryItems.size + overflowItems.size)
        allItems.addAll(primaryItems)
        allItems.addAll(overflowItems)

        val newSignature = allItems.map { it.id to it.isSecondaryGroup }
        if (newSignature != railItemKeySignature || railHolders.size != allItems.size) {
            rebuildVerticalRailItems(allItems, newSignature)
        }

        val activeColor = resolveActiveContentColor()
        val inactiveColor = resolveInactiveContentColor()
        var resolvedActiveIndex = -1

        for (i in allItems.indices) {
            val item = allItems[i]
            val holder = railHolders[i]
            val isSelected = item.id == selectedItemId
            if (isSelected) {
                resolvedActiveIndex = i
            }
            val tint = if (isSelected) activeColor else inactiveColor

            holder.iconView.setImageDrawable(
                IconicsDrawable(context, item.icon).apply {
                    colorInt = tint
                    sizeDp = 22
                }
            )
            holder.labelView.text = item.shortTitle
            holder.labelView.setTextColor(tint)
            holder.labelView.typeface = if (isSelected) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
            holder.root.contentDescription = item.title

            val badge = unreadCounts[item.id] ?: item.badgeCount
            bindBadge(holder.badgeView, badge)

            holder.root.setOnClickListener {
                onItemSelected?.invoke(item.id)
            }
            holder.root.setOnLongClickListener {
                onItemLongClick?.invoke(item.id, holder.iconView) ?: false
            }
        }

        activeRailIndex = resolvedActiveIndex
        moveIndicatorToRailItem(
            railIndex = resolvedActiveIndex,
            animate = animateIndicator && hasLaidOutIndicator,
            scrollIntoView = animateIndicator,
        )
        railPillHost?.invalidate()
    }

    private fun rebuildVerticalRailItems(
        allItems: List<NavBarItem>,
        signature: List<Pair<Int, Boolean>>,
    ) {
        railItemsColumn.removeAllViews()
        railHolders.clear()
        railItemKeySignature = signature
        hasLaidOutIndicator = false

        var insertedDivider = false
        var hasPrimaryItem = false

        for (item in allItems) {
            if (!item.isSecondaryGroup) {
                hasPrimaryItem = true
            } else if (hasPrimaryItem && !insertedDivider) {
                insertedDivider = true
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
                railItemsColumn.addView(
                    divider,
                    LayoutParams(MATCH_PARENT, (1f * density).roundToInt().coerceAtLeast(1)).apply {
                        val hMargin = (14 * density).roundToInt()
                        val vMargin = (6 * density).roundToInt()
                        leftMargin = hMargin
                        rightMargin = hMargin
                        topMargin = vMargin
                        bottomMargin = vMargin
                    }
                )
            }

            val holder = createRailItemView()
            railHolders.add(holder)
            railItemsColumn.addView(
                holder.root,
                LayoutParams(MATCH_PARENT, railItemHeightPx)
            )
        }
    }

    private fun createRailItemView(): RailItemHolder {
        val root = FrameLayout(context).apply {
            isClickable = true
            isFocusable = true
            background = createSlotRippleDrawable()
            clipChildren = false
            clipToPadding = false
        }

        val content = LinearLayout(context).apply {
            orientation = VERTICAL
            gravity = Gravity.CENTER
            val hPad = (4 * density).roundToInt()
            val vPad = (4 * density).roundToInt()
            setPadding(hPad, vPad, hPad, vPad)
            clipChildren = false
            clipToPadding = false
        }

        val iconRow = FrameLayout(context).apply {
            clipChildren = false
            clipToPadding = false
        }

        val iconView = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_INSIDE
        }
        val iconSizePx = (22 * density).roundToInt()
        iconRow.addView(iconView, FrameLayout.LayoutParams(iconSizePx, iconSizePx, Gravity.CENTER))

        val badgeView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 9.5f)
            setTextColor(Color.WHITE)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            minWidth = (16 * density).roundToInt()
            minHeight = (16 * density).roundToInt()
            setPadding((4 * density).roundToInt(), 0, (4 * density).roundToInt(), 0)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 8f * density
                setColor(0xFFE53935.toInt())
            }
            isVisible = false
        }
        iconRow.addView(
            badgeView,
            FrameLayout.LayoutParams(WRAP_CONTENT, (16 * density).roundToInt(), Gravity.TOP or Gravity.END).apply {
                marginEnd = (-10 * density).roundToInt()
                topMargin = (-4 * density).roundToInt()
            }
        )

        val labelView = TextView(context).apply {
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f)
            letterSpacing = -0.02f
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            gravity = Gravity.CENTER
            includeFontPadding = false
            TextViewCompat.setAutoSizeTextTypeUniformWithConfiguration(
                this,
                8,
                11,
                1,
                TypedValue.COMPLEX_UNIT_SP,
            )
        }

        content.addView(iconRow, LayoutParams(WRAP_CONTENT, (24 * density).roundToInt()))
        content.addView(
            labelView,
            LayoutParams(MATCH_PARENT, (15 * density).roundToInt()).apply {
                topMargin = (2 * density).roundToInt()
            }
        )

        root.addView(content, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT, Gravity.CENTER))

        return RailItemHolder(
            root = root,
            iconView = iconView,
            labelView = labelView,
            badgeView = badgeView,
        )
    }

    private fun moveIndicatorToRailItem(
        railIndex: Int,
        animate: Boolean,
        scrollIntoView: Boolean,
    ) {
        if (railIndex !in railHolders.indices) {
            indicatorView.isVisible = false
            return
        }
        val targetItem = railHolders[railIndex].root
        if (!targetItem.isVisible || targetItem.height <= 0 || targetItem.width <= 0) {
            railItemsColumn.post {
                if (isVerticalRail && activeRailIndex == railIndex && targetItem.height > 0) {
                    moveIndicatorToRailItem(railIndex, animate = false, scrollIntoView = scrollIntoView)
                }
            }
            return
        }

        val targetTop = targetItem.top.toFloat()
        val targetWidth = targetItem.width
        val targetHeight = targetItem.height

        if (indicatorView.layoutParams.width != targetWidth || indicatorView.layoutParams.height != targetHeight) {
            indicatorView.updateLayoutParams<FrameLayout.LayoutParams> {
                width = targetWidth
                height = targetHeight
            }
        }
        indicatorView.translationX = 0f

        if (!indicatorView.isVisible || !animate) {
            indicatorAnimator?.cancel()
            indicatorView.translationY = targetTop
            indicatorView.isVisible = true
        } else {
            val startY = indicatorView.translationY
            if (abs(startY - targetTop) < 0.5f) {
                indicatorView.translationY = targetTop
            } else {
                indicatorAnimator?.cancel()
                indicatorAnimator = ValueAnimator.ofFloat(startY, targetTop).apply {
                    duration = 260L
                    interpolator = FastOutSlowInInterpolator()
                    addUpdateListener { anim ->
                        indicatorView.translationY = anim.animatedValue as Float
                    }
                    start()
                }
            }
        }

        if (scrollIntoView && railScrollView.height > 0) {
            val viewTop = targetItem.top - indicatorInsetPx
            val viewBottom = targetItem.bottom + indicatorInsetPx
            val visibleTop = railScrollView.scrollY
            val visibleBottom = visibleTop + railScrollView.height
            when {
                viewTop < visibleTop -> {
                    if (animate) railScrollView.smoothScrollTo(0, viewTop.coerceAtLeast(0))
                    else railScrollView.scrollTo(0, viewTop.coerceAtLeast(0))
                }
                viewBottom > visibleBottom -> {
                    val dest = (viewBottom - railScrollView.height).coerceAtLeast(0)
                    if (animate) railScrollView.smoothScrollTo(0, dest)
                    else railScrollView.scrollTo(0, dest)
                }
            }
        }
    }

    private inner class RailPillHost(context: Context) : FrameLayout(context) {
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
            edgeFade.syncScrollState(this, edgeFade.computeScrollViewStrengths(railScrollView))
        }

        override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
            if (edgeFade.enabled && child === railScrollView) {
                val (topStrength, bottomStrength) = edgeFade.computeScrollViewStrengths(railScrollView)
                return edgeFade.drawChildWithFade(canvas, child, topStrength, bottomStrength) {
                    super.drawChild(canvas, child, drawingTime)
                }
            }
            return super.drawChild(canvas, child, drawingTime)
        }

        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            val w = measuredWidth
            val h = measuredHeight
            if (w <= 0 || h <= 0) return

            val blur = railBlurView
            if (blur != null && (blur.measuredWidth != w || blur.measuredHeight != h)) {
                blur.measure(
                    MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY),
                )
            }
            if (pillProgressView.parent === this &&
                (pillProgressView.measuredWidth != w || pillProgressView.measuredHeight != h)
            ) {
                pillProgressView.measure(
                    MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(h, MeasureSpec.EXACTLY),
                )
            }
        }

        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            super.onSizeChanged(w, h, oldw, oldh)
            if (w > 0 && h > 0) {
                if (useLiquidGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    syncRailBlurCornerRadiusQ(w, h)
                }
                invalidateOutline()
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun syncRailBlurCornerRadiusQ(w: Int, h: Int) {
        val blur = railBlurView as? BlurView ?: return
        val effectiveRadius = min(RAIL_CORNER_RADIUS_DP * density, min(w, h) / 2f)
        if (abs(blur.cornerRadius - effectiveRadius) > 0.25f) {
            blur.cornerRadius = effectiveRadius
        }
    }

    private data class SlotHolder(
        val root: FrameLayout,
        val content: LinearLayout,
        val iconView: ImageView,
        val labelView: TextView,
        val badgeView: TextView,
        val chevronIcon: ImageView,
    )

    private data class RailItemHolder(
        val root: FrameLayout,
        val iconView: ImageView,
        val labelView: TextView,
        val badgeView: TextView,
    )
}

/**
 * Crisp Revolut/Copilot-style vertical up/down chevrons (`↕`) with rounded stroke joins/caps.
 */
private class ChevronUpDownDrawable(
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

/**
 * Revolut-style floating rounded overflow menu anchored directly above [NavBottomNavBar].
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

/**
 * Concentric top-rim progress indicator tailored to the stadium capsule of [NavBottomNavBar].
 *
 * Traces the exact rounded top contour of the pill inside its outer bezel so it never cuts
 * across the rounded corners or the active tab bubble. In Liquid Glass mode, renders as a
 * luminous refracted light beam with soft inward glow clipped to the pill outline; in standard
 * mode, renders as a crisp Material primary contour line.
 */
private class PillContourProgressView(context: Context) : View(context) {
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
