package pl.szczodrzynski.navlib

import android.annotation.SuppressLint
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.content.res.Configuration.ORIENTATION_PORTRAIT
import android.graphics.Color
import android.graphics.Outline
import android.os.Build
import android.util.AttributeSet
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.LinearLayout
import androidx.annotation.RequiresApi
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.children
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import kotlin.math.roundToInt
import pl.szczodrzynski.navlib.databinding.NavViewBinding
import pl.szczodrzynski.navlib.drawer.NavDrawer

class NavView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0,
) : FrameLayout(context, attrs, defStyle) {

    private val b = NavViewBinding.inflate(LayoutInflater.from(context), this)
    private var contentView: LinearLayout? = null
    val drawer: NavDrawer

    // Stored as View? to prevent BlurView class loading on API < 29
    private var topProgressiveBlur: View? = null
    private var bottomProgressiveBlur: View? = null
    private var toolbarBlurView: View? = null
    private var bottomBarBlurView: View? = null
    private var fabBlurView: View? = null
    private var sideRailGlassBackdrop: View? = null
    private var liquidGlassInitialized = false
    private val defaultDrawerContainerBackground = b.nvDrawerContainerLandscape.background

    internal var systemBarTopInset = 0
    internal var systemBarBottomInset = 0

    var liquidGlassTopClearance = 0
        private set
    var liquidGlassBottomClearance = 0
        private set

    private var lastReportedTopClearance = -1
    private var lastReportedBottomClearance = -1

    var onLiquidGlassInsetsChanged: ((top: Int, bottom: Int) -> Unit)? = null

    private var currentScreenWidthDp: Int = resources.configuration.screenWidthDp
    private var lastReportedSideRailMode: Boolean? = null

    val isBottomNavBarSideRail: Boolean
        get() = bottomNavBarEnabled && currentScreenWidthDp >= 480

    var onBottomNavBarModeChanged: ((isSideRail: Boolean) -> Unit)? = null

    val bottomNavBar = NavBottomNavBar(context)
    private val moreOverlay = NavBottomNavMoreOverlay(context)
    private var toolbarProgressVisible = false
    private var toolbarProgressValue = -1f

    var bottomNavBarEnabled: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            drawer.bottomNavBarEnabled = value
            if (!value) {
                moreOverlay.close(immediate = true)
            } else {
                bottomNavBar.setProfileImage(drawer.lastProfileImage)
            }
            updateToolbarPosition()
        }

    val isMoreMenuOpen: Boolean
        get() = moreOverlay.isOpen

    fun closeMoreMenu() = moreOverlay.close()

    var liquidGlass: Boolean = false
        set(value) {
            val enabled = value && LiquidGlassHelper.isSupported
            if (field == enabled) return
            field = enabled
            drawer.liquidGlass = enabled
            bottomSheet.liquidGlass = enabled
            systemBarsUtil?.edgeToEdge = enabled
            if (enabled && LiquidGlassHelper.isSupported) {
                setupLiquidGlass()
            }
            updateToolbarPosition()
        }

    val coordinator
        get() = b.nvCoordinator
    val toolbar
        get() = b.nvToolbar
    val toolbarProgress
        get() = b.nvToolbarProgress
    val bottomBar
        get() = b.nvBottomBar
    val nightlyText
        get() = b.nvNightlyText
    val bottomSheet
        get() = b.nvBottomSheet
    fun hideFab() = bottomBar.hideFab()
    fun showFab() = bottomBar.showFab()

    init {
        contentView = b.nvContent

        drawer = NavDrawer(
            context,
            b.nvDrawerLayout,
            b.nvDrawerContainerLandscape,
            b.nvMiniDrawerContainerPortrait,
            b.nvMiniDrawerElevation,
        )

        drawer.toolbar = b.nvToolbar
        drawer.bottomBar = b.nvBottomBar

        b.nvToolbar.navView = this
        b.nvToolbar.toolbarImage = b.nvToolbarImage
        b.nvToolbarImage.enableExpressiveImageShapeMorph(pressedCornerRadiusDp = 8f)
        b.nvToolbarImage.onProfileSwipe = drawer::switchProfile

        b.nvBottomBar.navView = this
        b.nvBottomBar.fabExtendedView = b.nvExtendedFloatingActionButton

        toolbar.drawerClickListener = drawer::onMenuButtonClick
        toolbar.menuClickListener = bottomSheet::open
        bottomBar.drawerClickListener = drawer::onMenuButtonClick
        bottomBar.menuClickListener = bottomSheet::open

        b.nvBottomBar.setOnTouchListener(bottomSheet::dispatchBottomSheetEvent)
        b.nvBottomSheet.scrimView.setOnTouchListener(bottomSheet::dispatchBottomSheetEvent)

        // Floating Bottom Navigation Bar + Revolut-style "More" popup overlay
        val density = resources.displayMetrics.density
        bottomNavBar.isVisible = false
        bottomNavBar.onProfileClick = { drawer.profileSelectionOpen() }
        bottomNavBar.onProfileSwipe = drawer::switchProfile
        bottomNavBar.onSwipeUpTouch = bottomSheet::dispatchBottomSheetEvent
        bottomNavBar.onMenuClick = bottomSheet::open
        bottomNavBar.isMoreMenuOpenProvider = { moreOverlay.isOpen }
        bottomNavBar.onToggleMoreMenu = {
            if (!moreOverlay.isOpen) {
                syncMoreOverlayItems()
            }
            moreOverlay.toggle()
        }
        bottomNavBar.onSelectionChanged = {
            if (moreOverlay.isOpen) {
                syncMoreOverlayItems()
            }
        }
        bottomNavBar.onOverflowDataChanged = {
            if (moreOverlay.isOpen) {
                syncMoreOverlayItems()
            }
        }
        bottomNavBar.onProfileButtonVisibilityChanged = { visible ->
            moreOverlay.isProfileButtonVisible = visible
        }
        moreOverlay.onOpenStateChanged = { open ->
            bottomNavBar.setMoreMenuOpenState(open)
        }
        moreOverlay.onItemSelected = { id ->
            bottomNavBar.onItemSelected?.invoke(id)
        }
        moreOverlay.onItemLongClick = { id, iconView ->
            bottomNavBar.onItemLongClick?.invoke(id, iconView) ?: false
        }

        drawer.onProfileImageChanged = { drawable, swipeOffset ->
            bottomNavBar.setProfileImage(drawable, swipeOffset)
        }

        val fabIndex = b.nvCoordinator.indexOfChild(b.nvExtendedFloatingActionButton)
            .takeIf { it >= 0 } ?: b.nvCoordinator.childCount
        b.nvCoordinator.addView(
            bottomNavBar,
            fabIndex,
            CoordinatorLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                gravity = Gravity.BOTTOM
                val hMargin = (12 * density).roundToInt()
                leftMargin = hMargin
                rightMargin = hMargin
                bottomMargin = (8 * density).roundToInt()
            }
        )

        val sheetIndex = indexOfChild(b.nvBottomSheet).takeIf { it >= 0 } ?: childCount
        super.addView(moreOverlay, sheetIndex, LayoutParams(MATCH_PARENT, MATCH_PARENT))

        // the drawer consumes the window insets, which - with the default, sequential
        // dispatching - would leave the views placed after it (the bottom sheet) unaware
        // of the navigation bar
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            for (child in children)
                ViewCompat.dispatchApplyWindowInsets(child, insets)
            WindowInsetsCompat.CONSUMED
        }
    }

    private fun syncMoreOverlayItems() {
        moreOverlay.bindItems(
            items = bottomNavBar.getOverflowItems(),
            selectedItemId = bottomNavBar.selectedItemId,
            unreadLookup = bottomNavBar::getUnreadCount,
        )
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun setupLiquidGlass() {
        if (liquidGlassInitialized) return
        liquidGlassInitialized = true

        val density = resources.displayMetrics.density
        val windowBg = getColorFromAttr(context, android.R.attr.colorBackground)
        // Provide an opaque base background on the capture subtrees so BlurViews targeting
        // nvContent / drawerLayout's main content see the true theme background instead of
        // transparent pixels, while never capturing their own overlays (toolbar, FAB, drawer).
        b.nvContent.setBackgroundColor(windowBg)
        b.nvDrawerLayout.getChildAt(0)?.let { root ->
            root.setBackgroundColor(windowBg)
            if (root is FrameLayout && sideRailGlassBackdrop == null) {
                val backdrop = View(context).apply {
                    setBackgroundColor(windowBg)
                    isClickable = false
                    isFocusable = false
                }
                root.addView(backdrop, 0, LayoutParams(MATCH_PARENT, MATCH_PARENT))
                sideRailGlassBackdrop = backdrop
            }
        }

        b.nvCoordinator.clipChildren = false
        b.nvCoordinator.clipToPadding = false
        b.nvBottomSheet.blurSourceView = b.nvDrawerLayout

        // 1. Progressive edge blurs behind the status bar and navigation bar.
        // Keep elevation/translationZ = 0 and outlineProvider = null so no drop shadow line is cast.
        val contentIndex = b.nvCoordinator.indexOfChild(b.nvContent).coerceAtLeast(0)
        val topEdge = LiquidGlassHelper.createProgressiveEdgeBlurView(context, fromTop = true).apply {
            sourceView = b.nvContent
            isVisible = false
        }
        val bottomEdge = LiquidGlassHelper.createProgressiveEdgeBlurView(context, fromTop = false).apply {
            sourceView = b.nvContent
            isVisible = false
        }
        b.nvCoordinator.addView(
            topEdge,
            contentIndex + 1,
            CoordinatorLayout.LayoutParams(MATCH_PARENT, 0).apply {
                gravity = Gravity.TOP
            }
        )
        b.nvCoordinator.addView(
            bottomEdge,
            contentIndex + 2,
            CoordinatorLayout.LayoutParams(MATCH_PARENT, 0).apply {
                gravity = Gravity.BOTTOM
            }
        )
        topProgressiveBlur = topEdge
        bottomProgressiveBlur = bottomEdge

        // 2. Floating Liquid Glass capsule toolbar (captures nvContent only -> zero self-halo)
        val toolbarRadiusPx = 28f * density
        val toolbarBlur = LiquidGlassHelper.createFloatingBarBlurView(context, cornerRadiusDp = 28f).apply {
            sourceView = b.nvContent
            elevation = 0f
            translationZ = 0f
        }
        b.nvToolbarContainer.addView(
            toolbarBlur,
            0,
            LayoutParams(MATCH_PARENT, MATCH_PARENT)
        )
        toolbarBlurView = toolbarBlur

        b.nvToolbarContainer.background = null
        b.nvToolbarContainer.elevation = 0f
        b.nvToolbarContainer.translationZ = 6f * density
        b.nvToolbarContainer.outlineProvider = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, view.height, toolbarRadiusPx)
            }
        }
        b.nvToolbarContainer.clipToOutline = true

        b.nvToolbar.background = null
        b.nvToolbar.updateLayoutParams<LayoutParams> {
            val hInset = (4 * density).toInt()
            leftMargin = hInset
            rightMargin = hInset
        }
        b.nvToolbarProgress.updateLayoutParams<LayoutParams> {
            val hInset = (20 * density).toInt()
            leftMargin = hInset
            rightMargin = hInset
        }
        b.nvToolbarElevation.isVisible = false

        // 3. Liquid Glass lens behind ExtendedFloatingActionButton.
        fabBlurView = LiquidGlassHelper.attachGlassToFab(
            fab = b.nvExtendedFloatingActionButton,
            sourceView = b.nvContent,
        )

        updateBottomBarGlass()
    }

    internal fun updateBottomBarGlass() {
        if (!liquidGlass || !LiquidGlassHelper.isSupported) return
        updateBottomBarGlassQ()
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun updateBottomBarGlassQ() {
        val density = resources.displayMetrics.density
        if (!bottomBar.enable) {
            bottomBarBlurView?.isVisible = false
            return
        }
        var blur = bottomBarBlurView
        if (blur == null) {
            blur = LiquidGlassHelper.createFloatingBarBlurView(context, cornerRadiusDp = 28f).apply {
                sourceView = b.nvContent
                elevation = 6f * density
                translationZ = 0f
            }
            val barIndex = b.nvCoordinator.indexOfChild(b.nvBottomBar).coerceAtLeast(0)
            b.nvCoordinator.addView(
                blur,
                barIndex,
                CoordinatorLayout.LayoutParams(MATCH_PARENT, (56 * density).toInt()).apply {
                    gravity = Gravity.BOTTOM
                }
            )
            bottomBarBlurView = blur
            b.nvBottomBar.backgroundTint = ColorStateList.valueOf(Color.TRANSPARENT)
            b.nvBottomBar.elevation = 0f
            b.nvBottomBar.outlineProvider = null
            b.nvBottomBar.clipToOutline = false
            b.nvBottomBar.translationZ = 7f * density
        }
        val hMargin = (12 * density).toInt()
        val bMargin = systemBarBottomInset + (8 * density).toInt()
        blur.updateLayoutParams<CoordinatorLayout.LayoutParams> {
            leftMargin = hMargin
            rightMargin = hMargin
            bottomMargin = bMargin
        }
        b.nvBottomBar.updateLayoutParams<CoordinatorLayout.LayoutParams> {
            leftMargin = hMargin
            rightMargin = hMargin
            bottomMargin = bMargin
        }
        blur.isVisible = true
    }

    fun configSystemBarsUtil(systemBarsUtil: SystemBarsUtil) {
        this.systemBarsUtil = systemBarsUtil.apply {
            this.statusBarBgView = b.nvStatusBarBackground
            this.navigationBarBgView = b.nvNavigationBarBackground
            this.statusBarDarkView = b.nvStatusBarDarker
            this.navigationBarDarkView = b.nvNavigationBarBackground
            this.insetsListener = b.nvDrawerLayout
            this.marginBySystemBars = b.nvMain
            this.edgeToEdge = liquidGlass
            this.onInsetsChanged = { top, bottom ->
                val changed = systemBarTopInset != top || systemBarBottomInset != bottom
                systemBarTopInset = top
                systemBarBottomInset = bottom
                if (changed || lastReportedTopClearance == -1) {
                    updateToolbarPosition()
                }
            }
            if (liquidGlass) {
                commit()
            }
        }
    }

    /**
     * Set the FAB's on click listener
     */
    fun setFabOnClickListener(onClickListener: OnClickListener?) {
        bottomBar.setFabOnClickListener(onClickListener)
    }

    internal var systemBarsUtil: SystemBarsUtil? = null

    @SuppressLint("ClickableViewAccessibility")
    var toolbarAtBottom = false
        set(value) {
            field = value
            updateToolbarPosition()
            b.nvToolbar.setOnTouchListener(
                if (value) bottomSheet::dispatchBottomSheetEvent else null
            )
        }

    private fun measureToolbarHeight(): Int {
        if (!toolbar.enable) return 0
        if (b.nvToolbar.height > 0) return b.nvToolbar.height
        val widthSpec = MeasureSpec.makeMeasureSpec(
            width.takeIf { it > 0 } ?: resources.displayMetrics.widthPixels,
            MeasureSpec.AT_MOST
        )
        val heightSpec = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED)
        b.nvToolbar.measure(widthSpec, heightSpec)
        return b.nvToolbar.measuredHeight
    }

    private fun attachBottomNavBarToParent(sideRail: Boolean) {
        val targetParent: ViewGroup = if (sideRail) b.nvDrawerContainerLandscape else b.nvCoordinator
        if (bottomNavBar.parent === targetParent) return
        (bottomNavBar.parent as? ViewGroup)?.removeView(bottomNavBar)
        if (sideRail) {
            b.nvDrawerContainerLandscape.addView(
                bottomNavBar,
                LayoutParams(WRAP_CONTENT, MATCH_PARENT).apply {
                    gravity = Gravity.START or Gravity.TOP
                }
            )
        } else {
            val fabIndex = b.nvCoordinator.indexOfChild(b.nvExtendedFloatingActionButton)
                .takeIf { it >= 0 } ?: b.nvCoordinator.childCount
            b.nvCoordinator.addView(
                bottomNavBar,
                fabIndex,
                CoordinatorLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                    gravity = Gravity.BOTTOM
                }
            )
        }
    }

    private fun updateToolbarPosition() {
        val toolbarContainer = b.nvToolbarContainer
        val elevationView = b.nvToolbarElevation
        val density = resources.displayMetrics.density

        if (bottomNavBarEnabled) {
            val sideRail = isBottomNavBarSideRail
            toolbarContainer.isVisible = false
            toolbarBlurView?.isVisible = false
            elevationView.isVisible = false
            b.nvBottomBar.isVisible = false
            bottomBarBlurView?.isVisible = false

            val hMargin = (12 * density).roundToInt()
            val vGap = (8 * density).roundToInt()
            attachBottomNavBarToParent(sideRail)
            bottomNavBar.isVerticalRail = sideRail

            if (sideRail) {
                moreOverlay.close(immediate = true)
                b.nvDrawerContainerLandscape.background = null
                b.nvDrawerContainerLandscape.clipChildren = false
                b.nvDrawerContainerLandscape.clipToPadding = false
                b.nvMain.clipChildren = false
                b.nvMain.clipToPadding = false

                bottomNavBar.configureAppearance(
                    liquidGlass = liquidGlass,
                    blurSource = if (liquidGlass) sideRailGlassBackdrop else null,
                )
                bottomNavBar.updateLayoutParams<LayoutParams> {
                    width = WRAP_CONTENT
                    height = MATCH_PARENT
                    gravity = Gravity.START or Gravity.TOP
                    marginStart = (8 * density).roundToInt()
                    marginEnd = (4 * density).roundToInt()
                    topMargin = (if (liquidGlass) systemBarTopInset else 0) + vGap
                    bottomMargin = (if (liquidGlass) systemBarBottomInset else 0) + vGap
                }
            } else {
                b.nvDrawerContainerLandscape.background = defaultDrawerContainerBackground
                val barBottomMargin = (if (liquidGlass) systemBarBottomInset else 0) + vGap
                bottomNavBar.configureAppearance(
                    liquidGlass = liquidGlass,
                    blurSource = if (liquidGlass) b.nvContent else null,
                )
                bottomNavBar.updateLayoutParams<CoordinatorLayout.LayoutParams> {
                    width = MATCH_PARENT
                    height = WRAP_CONTENT
                    gravity = Gravity.BOTTOM
                    leftMargin = hMargin
                    rightMargin = hMargin
                    topMargin = 0
                    bottomMargin = barBottomMargin
                }
            }
            bottomNavBar.isVisible = true
            syncToolbarProgressView()

            moreOverlay.configureAppearance(
                liquidGlass = liquidGlass,
                blurSource = if (liquidGlass) b.nvDrawerLayout else null,
            )
            val overlayBottomOffset = systemBarBottomInset +
                vGap +
                (NavBottomNavBar.BAR_HEIGHT_DP * density).roundToInt() +
                (10 * density).roundToInt()
            moreOverlay.setBottomAnchorOffset(overlayBottomOffset)

            if (liquidGlass) {
                updateProgressiveEdgeBlurs()
            }
            bottomBar.setFabParams()
            setContentMargins()
            if (lastReportedSideRailMode != sideRail) {
                lastReportedSideRailMode = sideRail
                onBottomNavBarModeChanged?.invoke(sideRail)
            }
            return
        }

        b.nvDrawerContainerLandscape.background = defaultDrawerContainerBackground
        attachBottomNavBarToParent(sideRail = false)
        bottomNavBar.isVerticalRail = false
        bottomNavBar.isVisible = false
        syncToolbarProgressView()
        lastReportedSideRailMode = null

        if (liquidGlass) {
            val hMargin = (12 * density).toInt()
            val vGap = (8 * density).toInt()
            toolbarContainer.updateLayoutParams<CoordinatorLayout.LayoutParams> {
                gravity = if (toolbarAtBottom) Gravity.BOTTOM else Gravity.TOP
                leftMargin = hMargin
                rightMargin = hMargin
                if (toolbarAtBottom) {
                    topMargin = 0
                    bottomMargin = systemBarBottomInset + vGap
                } else {
                    topMargin = systemBarTopInset + vGap
                    bottomMargin = 0
                }
            }
            b.nvToolbarProgress.updateLayoutParams<LayoutParams> {
                gravity = if (toolbarAtBottom) Gravity.TOP else Gravity.BOTTOM
            }
            toolbarContainer.elevation = 0f
            toolbarContainer.translationZ = 6f * density
            elevationView.isVisible = false

            updateProgressiveEdgeBlurs()
            updateBottomBarGlass()
            bottomBar.setFabParams()
            setContentMargins()
            return
        }

        toolbarContainer.isVisible = toolbar.enable
        elevationView.isVisible = toolbar.enable
        toolbarContainer.updateLayoutParams<CoordinatorLayout.LayoutParams> {
            gravity = if (toolbarAtBottom) Gravity.BOTTOM else Gravity.TOP
        }

        b.nvToolbarProgress.updateLayoutParams<LayoutParams> {
            gravity = if (toolbarAtBottom) Gravity.TOP else Gravity.BOTTOM
        }

        val toolbarHeight = if (toolbar.enable) {
            toolbarContainer.measure(MATCH_PARENT, WRAP_CONTENT)
            toolbarContainer.measuredHeight
        } else 0

        elevationView.updateLayoutParams<CoordinatorLayout.LayoutParams> {
            gravity = if (toolbarAtBottom) Gravity.BOTTOM else Gravity.TOP
            if (toolbarAtBottom) {
                topMargin = 0
                bottomMargin = toolbarHeight
            } else {
                bottomMargin = 0
                topMargin = toolbarHeight
            }
        }
        elevationView.setBackgroundResource(if (toolbarAtBottom) R.drawable.shadow_top else R.drawable.shadow_bottom)
        toolbarContainer.translationZ = 8f * density
        elevationView.translationZ = 8f * density

        bottomBar.setFabParams()
        setContentMargins()
    }

    private fun updateProgressiveEdgeBlurs() {
        val density = resources.displayMetrics.density
        val topHeight = when {
            !bottomNavBarEnabled && !toolbarAtBottom && toolbar.enable -> systemBarTopInset + (16 * density).toInt()
            systemBarTopInset > 0 -> systemBarTopInset + (6 * density).toInt()
            else -> 0
        }
        val bottomHeight = when {
            bottomNavBarEnabled -> 0
            systemBarBottomInset > 0 -> systemBarBottomInset + (12 * density).toInt()
            else -> 0
        }

        topProgressiveBlur?.let { view ->
            view.isVisible = topHeight > 0
            if (topHeight > 0 && view.layoutParams.height != topHeight) {
                view.updateLayoutParams<CoordinatorLayout.LayoutParams> {
                    height = topHeight
                }
            }
        }
        bottomProgressiveBlur?.let { view ->
            view.isVisible = bottomHeight > 0
            if (bottomHeight > 0 && view.layoutParams.height != bottomHeight) {
                view.updateLayoutParams<CoordinatorLayout.LayoutParams> {
                    height = bottomHeight
                }
            }
        }
    }

    private fun syncToolbarProgressView() {
        if (bottomNavBarEnabled) {
            b.nvToolbarProgress.isVisible = false
            if (toolbarProgressVisible) {
                bottomNavBar.showProgress(toolbarProgressValue)
            } else {
                bottomNavBar.hideProgress()
            }
            return
        }

        bottomNavBar.hideProgress()
        val active = b.nvToolbarProgress
        if (!toolbarProgressVisible) {
            active.isVisible = false
            return
        }
        val indeterminate = toolbarProgressValue < 0f
        if (active.isIndeterminate != indeterminate) {
            active.isVisible = false
            active.isIndeterminate = indeterminate
        }
        if (!indeterminate) {
            active.setProgressCompat(toolbarProgressValue.roundToInt().coerceIn(0, 100), true)
        }
        active.isVisible = true
    }

    fun showToolbarProgress(progress: Float = -1f) {
        toolbarProgressVisible = true
        toolbarProgressValue = progress
        syncToolbarProgressView()
    }

    fun hideToolbarProgress() {
        toolbarProgressVisible = false
        syncToolbarProgressView()
    }

    internal fun setContentMargins() {
        val density = resources.displayMetrics.density

        if (bottomNavBarEnabled) {
            b.nvToolbarContainer.isVisible = false
            toolbarBlurView?.isVisible = false
            b.nvToolbarElevation.isVisible = false
            b.nvBottomBar.isVisible = false
            bottomBarBlurView?.isVisible = false
            bottomNavBar.isVisible = true

            val vGap = (8 * density).roundToInt()
            val navBarHeight = (NavBottomNavBar.BAR_HEIGHT_DP * density).roundToInt()

            contentView?.updateLayoutParams<CoordinatorLayout.LayoutParams> {
                topMargin = 0
                bottomMargin = 0
            }

            val newTop = if (liquidGlass && systemBarTopInset > 0) {
                systemBarTopInset + (4 * density).roundToInt()
            } else {
                0
            }
            val newBottom = if (isBottomNavBarSideRail) {
                if (liquidGlass) systemBarBottomInset else 0
            } else {
                (if (liquidGlass) systemBarBottomInset else 0) +
                    vGap +
                    navBarHeight +
                    (12 * density).roundToInt()
            }

            liquidGlassTopClearance = newTop
            liquidGlassBottomClearance = newBottom
            if (liquidGlass) {
                updateProgressiveEdgeBlurs()
            }

            if (newTop != lastReportedTopClearance || newBottom != lastReportedBottomClearance) {
                lastReportedTopClearance = newTop
                lastReportedBottomClearance = newBottom
                onLiquidGlassInsetsChanged?.invoke(newTop, newBottom)
            }
            return
        }

        if (liquidGlass) {
            b.nvToolbarContainer.isVisible = toolbar.enable
            toolbarBlurView?.isVisible = toolbar.enable

            contentView?.updateLayoutParams<CoordinatorLayout.LayoutParams> {
                topMargin = 0
                bottomMargin = 0
            }

            val toolbarHeight = measureToolbarHeight()
            val bottomBarHeight = if (bottomBar.enable) {
                bottomBar.measure(MATCH_PARENT, WRAP_CONTENT)
                bottomBar.measuredHeight
            } else 0
            val vGap = (8 * density).toInt()
            val extraBreathing = (8 * density).toInt()

            val newTop = when {
                !toolbarAtBottom && toolbar.enable -> systemBarTopInset + vGap + toolbarHeight + extraBreathing
                systemBarTopInset > 0 -> systemBarTopInset + (4 * density).toInt()
                else -> 0
            }
            val newBottom = when {
                toolbarAtBottom && toolbar.enable -> systemBarBottomInset + vGap + toolbarHeight + extraBreathing
                bottomBar.enable -> systemBarBottomInset + vGap + bottomBarHeight + extraBreathing
                else -> systemBarBottomInset
            }

            liquidGlassTopClearance = newTop
            liquidGlassBottomClearance = newBottom
            updateProgressiveEdgeBlurs()

            if (newTop != lastReportedTopClearance || newBottom != lastReportedBottomClearance) {
                lastReportedTopClearance = newTop
                lastReportedBottomClearance = newBottom
                onLiquidGlassInsetsChanged?.invoke(newTop, newBottom)
            }
            return
        }

        contentView?.updateLayoutParams<CoordinatorLayout.LayoutParams> {
            val toolbarHeight = if (toolbar.enable) {
                toolbar.measure(MATCH_PARENT, WRAP_CONTENT)
                toolbar.measuredHeight
            } else 0

            val bottomBarHeight = if (bottomBar.enable) {
                bottomBar.measure(MATCH_PARENT, WRAP_CONTENT)
                bottomBar.measuredHeight
            } else 0

            if (toolbarAtBottom) {
                topMargin = 0
                bottomMargin = toolbarHeight + bottomBarHeight
            } else {
                topMargin = toolbarHeight
                bottomMargin = bottomBarHeight
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration?) {
        super.onConfigurationChanged(newConfig)
        moreOverlay.close(immediate = true)
        currentScreenWidthDp = newConfig?.screenWidthDp ?: resources.configuration.screenWidthDp

        Log.d(
            "NavLib",
            "CONFIGURATION CHANGED: ${newConfig?.screenWidthDp}x${newConfig?.screenHeightDp} " + if (newConfig?.orientation == ORIENTATION_PORTRAIT) "portrait" else "landscape"
        )

        systemBarsUtil?.commit()

        drawer.decideDrawerMode(
            newConfig?.orientation ?: ORIENTATION_PORTRAIT,
            newConfig?.screenWidthDp ?: 0,
            newConfig?.screenHeightDp ?: 0
        )

        if (bottomNavBarEnabled) {
            updateToolbarPosition()
        }
    }

    fun onBackPressed(): Boolean {
        if (moreOverlay.isOpen) {
            moreOverlay.close()
            return true
        }
        if (drawer.isOpen && !drawer.fixedDrawerEnabled()) {
            if (drawer.profileSelectionIsOpen) {
                drawer.profileSelectionClose()
                return true
            }
            drawer.close()
            return true
        }
        if (bottomSheet.isOpen) {
            bottomSheet.close()
            return true
        }
        return false
    }

    override fun addView(child: View?, index: Int, params: ViewGroup.LayoutParams?) =
        contentView?.addView(child, index, params) ?: super.addView(child, index, params)
}
