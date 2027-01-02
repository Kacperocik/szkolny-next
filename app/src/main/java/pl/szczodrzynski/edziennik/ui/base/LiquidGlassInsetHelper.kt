package pl.szczodrzynski.edziennik.ui.base

import android.content.res.ColorStateList
import android.graphics.Color
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import androidx.annotation.RequiresApi
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.graphics.ColorUtils
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import androidx.fragment.app.Fragment
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.appbar.AppBarLayout
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.google.android.material.textfield.TextInputLayout
import pl.szczodrzynski.edziennik.R
import pl.szczodrzynski.edziennik.ui.base.fragment.BaseFragment
import pl.szczodrzynski.edziennik.ui.base.fragment.PagerFragment
import pl.szczodrzynski.edziennik.ui.base.views.ConnectedButtonToggleGroup
import pl.szczodrzynski.navlib.LiquidGlassHelper
import pl.szczodrzynski.navlib.getColorFromAttr
import kotlin.math.roundToInt

/**
 * Applies Liquid Glass floating capsules and top/bottom clearances to fragments so scrollable
 * content flows full-bleed behind floating glass toolbars, tab bars, filter bars, and system bars
 * while keeping headers, controls, and first/last items cleanly reachable.
 */
object LiquidGlassInsetHelper {

    private data class PagerGlassState(
        var topClearance: Int,
        var bottomClearance: Int,
        var pagerTopClearance: Int,
    )

    private data class FilterGlassState(
        var pagerTopClearance: Int,
        var bottomClearance: Int,
        var filterBottomClearance: Int,
        var scrollSibling: View?,
        var isToggleGroupFilter: Boolean,
        var scrollHideController: FilterScrollHideController? = null,
    )

    fun applyToFragment(fragment: Fragment, topClearance: Int, bottomClearance: Int) {
        val root = fragment.view ?: return

        val parentPager = fragment.parentFragment as? PagerFragment<*, *>
        if (parentPager != null) {
            if (fragment.id == R.id.detailContainer) {
                applyStandardFragment(fragment, root, topClearance, bottomClearance)
                return
            }
            val pagerState = parentPager.view?.getTag(R.id.liquid_glass_pager_state) as? PagerGlassState
            val pagerTopClearance = pagerState?.pagerTopClearance ?: 0
            applyToPagerChild(
                fragment = fragment,
                root = root,
                topClearance = pagerState?.topClearance ?: topClearance,
                pagerTopClearance = pagerTopClearance,
                bottomClearance = bottomClearance,
            )
            return
        }

        if (fragment.id != R.id.fragment) return

        if (fragment is PagerFragment<*, *>) {
            applyToPagerFragment(fragment, root, topClearance, bottomClearance)
            return
        }

        applyStandardFragment(fragment, root, topClearance, bottomClearance)
    }

    /**
     * Applies only bottom scroll padding (with `clipToPadding = false`) for floating
     * Standard-mode bottom navigation bars without modifying tab bars or adding glass capsules.
     */
    fun applyBottomClearanceOnly(fragment: Fragment, bottomClearance: Int) {
        val root = fragment.view ?: return
        if (fragment is PagerFragment<*, *>) {
            fragment.childFragmentManager.fragments.forEach { child ->
                applyBottomClearanceOnly(child, bottomClearance)
            }
            return
        }
        val isPagerChild = fragment.parentFragment is PagerFragment<*, *>
        if (!isPagerChild && fragment.id != R.id.fragment) return

        val scrollable = (fragment as? BaseFragment<*, *>)?.getScrollingView()
            ?: findTopFullBleedScrollable(root)
            ?: findFirstScrollable(root)
        if (scrollable != null) {
            (scrollable as? ViewGroup)?.clipToPadding = false
            scrollable.setGlassPadding(addBottom = bottomClearance)
        } else {
            root.setGlassPadding(addBottom = bottomClearance)
        }
    }

    private fun applyToPagerFragment(
        fragment: PagerFragment<*, *>,
        root: View,
        topClearance: Int,
        bottomClearance: Int,
    ) {
        val context = root.context
        val density = context.resources.displayMetrics.density
        val gapPx = (8f * density).roundToInt()

        val tabLayout = runCatching { fragment.getTabLayout() }.getOrNull()
        val existingCapsule = root.getTag(R.id.liquid_glass_tab_capsule) as? FrameLayout
        val appBar = (existingCapsule?.parent as? AppBarLayout)
            ?: (tabLayout?.parent as? AppBarLayout)
            ?: findFirstAppBar(root)

        val isDirectTabBar = tabLayout != null && appBar != null &&
            (tabLayout.parent === appBar || (existingCapsule != null && tabLayout.parent === existingCapsule))

        val state = (root.getTag(R.id.liquid_glass_pager_state) as? PagerGlassState)
            ?: PagerGlassState(topClearance, bottomClearance, 0).also {
                root.setTag(R.id.liquid_glass_pager_state, it)
            }
        state.topClearance = topClearance
        state.bottomClearance = bottomClearance

        val pagerTopClearance: Int
        if (isDirectTabBar && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val capsule = ensureFloatingTabCapsule(
                fragment = fragment,
                root = root,
                appBar = appBar,
                tabLayout = tabLayout,
                existingCapsule = existingCapsule,
                state = state,
            )
            appBar.setGlassPadding(addTop = topClearance)

            val tabHeight = capsule?.height?.takeIf { it > 0 }
                ?: tabLayout.layoutParams?.height?.takeIf { it > 0 }
                ?: (48f * density).roundToInt()
            pagerTopClearance = topClearance + tabHeight + gapPx
        } else if (appBar != null) {
            appBar.background = null
            appBar.isLiftOnScroll = false
            appBar.elevation = 0f
            appBar.stateListAnimator = null
            appBar.setGlassPadding(addTop = topClearance)
            tabLayout?.background = null
            pagerTopClearance = 0
        } else {
            root.setGlassPadding(addTop = topClearance)
            tabLayout?.background = null
            pagerTopClearance = 0
        }

        state.pagerTopClearance = pagerTopClearance

        (fragment as? LiquidGlassInsetConsumer)?.onApplyLiquidGlassInsets(
            topClearance = topClearance,
            pagerTopClearance = pagerTopClearance,
            bottomClearance = bottomClearance,
        )

        applyToPagerChildren(fragment, state)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun ensureFloatingTabCapsule(
        fragment: PagerFragment<*, *>,
        root: View,
        appBar: AppBarLayout,
        tabLayout: ViewGroup,
        existingCapsule: FrameLayout?,
        state: PagerGlassState,
    ): FrameLayout? {
        val context = root.context
        val density = context.resources.displayMetrics.density
        val hMarginPx = (12f * density).roundToInt()
        val gapPx = (8f * density).roundToInt()
        val tabInnerPadPx = (2f * density).roundToInt()

        val coordinator = appBar.parent as? CoordinatorLayout
        coordinator?.clipChildren = false
        coordinator?.clipToPadding = false

        appBar.background = null
        appBar.isLiftOnScroll = false
        appBar.elevation = 0f
        appBar.stateListAnimator = null
        appBar.outlineProvider = null
        appBar.translationZ = 1f * density
        appBar.clipChildren = false
        appBar.clipToPadding = false
        (appBar.layoutParams as? CoordinatorLayout.LayoutParams)?.let { lp ->
            if (lp.behavior !is PinnedAppBarBehavior) {
                lp.behavior = PinnedAppBarBehavior()
                appBar.requestLayout()
            }
        }

        if (existingCapsule != null) {
            return existingCapsule
        }

        val contentSibling = findScrollingSibling(coordinator, appBar)
            ?: root.findViewById(R.id.pagerContainer)
            ?: runCatching { fragment.getViewPager() }.getOrNull()
            ?: return null

        (contentSibling.layoutParams as? CoordinatorLayout.LayoutParams)?.let { lp ->
            if (lp.behavior != null) {
                lp.behavior = null
                contentSibling.requestLayout()
            }
        }
        contentSibling.setBackgroundColor(getColorFromAttr(context, android.R.attr.colorBackground))

        val capsule = LiquidGlassHelper.createFloatingGlassCapsule(
            context = context,
            sourceView = contentSibling,
            maxCornerRadiusDp = 24f,
            shadowElevationDp = 5f,
        )

        val tabIndex = appBar.indexOfChild(tabLayout).coerceAtLeast(0)
        val origHeight = tabLayout.layoutParams?.height ?: WRAP_CONTENT
        appBar.removeView(tabLayout)

        tabLayout.background = null
        tabLayout.clipChildren = true
        tabLayout.clipToPadding = true
        tabLayout.isHorizontalFadingEdgeEnabled = true
        tabLayout.setFadingEdgeLength((28f * density).roundToInt())
        tabLayout.overScrollMode = View.OVER_SCROLL_NEVER

        capsule.addView(
            tabLayout,
            FrameLayout.LayoutParams(MATCH_PARENT, origHeight).apply {
                leftMargin = tabInnerPadPx
                rightMargin = tabInnerPadPx
            },
        )
        appBar.addView(
            capsule,
            tabIndex,
            AppBarLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                // AppBarLayout.LayoutParams defaults to SCROLL_FLAG_SCROLL; pin explicitly
                // so the floating tab capsule stays fixed just like without Liquid Glass.
                scrollFlags = 0
                leftMargin = hMarginPx
                rightMargin = hMarginPx
                bottomMargin = gapPx
            },
        )
        root.setTag(R.id.liquid_glass_tab_capsule, capsule)

        capsule.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            val newHeight = bottom - top
            val oldHeight = oldBottom - oldTop
            if (newHeight > 0 && newHeight != oldHeight) {
                val updatedTop = state.topClearance + newHeight + gapPx
                if (updatedTop != state.pagerTopClearance) {
                    state.pagerTopClearance = updatedTop
                    (fragment as? LiquidGlassInsetConsumer)?.onApplyLiquidGlassInsets(
                        topClearance = state.topClearance,
                        pagerTopClearance = updatedTop,
                        bottomClearance = state.bottomClearance,
                    )
                    applyToPagerChildren(fragment, state)
                }
            }
        }

        return capsule
    }

    private fun applyToPagerChildren(fragment: PagerFragment<*, *>, state: PagerGlassState) {
        if (!fragment.isAdded) return
        fragment.childFragmentManager.fragments.forEach { child ->
            val childView = child.view ?: return@forEach
            if (child.id == R.id.detailContainer) {
                applyStandardFragment(child, childView, state.topClearance, state.bottomClearance)
            } else {
                applyToPagerChild(
                    fragment = child,
                    root = childView,
                    topClearance = state.topClearance,
                    pagerTopClearance = state.pagerTopClearance,
                    bottomClearance = state.bottomClearance,
                )
            }
        }
    }

    private fun applyToPagerChild(
        fragment: Fragment,
        root: View,
        topClearance: Int,
        pagerTopClearance: Int,
        bottomClearance: Int,
    ) {
        if ((fragment as? LiquidGlassInsetConsumer)?.onApplyLiquidGlassInsets(
                topClearance = topClearance,
                pagerTopClearance = pagerTopClearance,
                bottomClearance = bottomClearance,
            ) == true
        ) {
            return
        }

        // Nested AppBarLayout filter bars (e.g. AttendanceSummaryFragment, LessonTopicsListFragment)
        val childAppBar = findFirstAppBar(root)
        if (childAppBar != null) {
            applyToPagerChildWithFilterBar(
                fragment = fragment,
                root = root,
                childAppBar = childAppBar,
                pagerTopClearance = pagerTopClearance,
                bottomClearance = bottomClearance,
            )
            return
        }

        val scrollable = (fragment as? BaseFragment<*, *>)?.getScrollingView()
            ?: findFirstScrollable(root)
        if (scrollable != null) {
            (scrollable as? ViewGroup)?.clipToPadding = false
            scrollable.setGlassPadding(addTop = pagerTopClearance, addBottom = bottomClearance)
        } else {
            root.setGlassPadding(addTop = pagerTopClearance, addBottom = bottomClearance)
        }
    }

    private fun applyToPagerChildWithFilterBar(
        fragment: Fragment,
        root: View,
        childAppBar: AppBarLayout,
        pagerTopClearance: Int,
        bottomClearance: Int,
    ) {
        val context = root.context
        val density = context.resources.displayMetrics.density
        val coordinator = childAppBar.parent as? CoordinatorLayout
        coordinator?.clipChildren = false
        coordinator?.clipToPadding = false

        childAppBar.background = null
        childAppBar.isLiftOnScroll = false
        childAppBar.elevation = 0f
        childAppBar.stateListAnimator = null
        childAppBar.outlineProvider = null
        childAppBar.translationZ = 1f * density
        childAppBar.clipChildren = false
        childAppBar.clipToPadding = false
        (childAppBar.layoutParams as? CoordinatorLayout.LayoutParams)?.let { lp ->
            if (lp.behavior !is PinnedAppBarBehavior) {
                lp.behavior = PinnedAppBarBehavior()
                childAppBar.requestLayout()
            }
        }
        childAppBar.setGlassPadding(addTop = pagerTopClearance)

        val existingState = childAppBar.getTag(R.id.liquid_glass_filter_state) as? FilterGlassState
        val scrollSibling = existingState?.scrollSibling
            ?: findScrollingSibling(coordinator, childAppBar)
            ?: (fragment as? BaseFragment<*, *>)?.getScrollingView()

        val initialChild = childAppBar.getChildAt(0)
        val isToggleGroup = existingState?.isToggleGroupFilter
            ?: (initialChild is ConnectedButtonToggleGroup)

        val state = existingState ?: FilterGlassState(
            pagerTopClearance = pagerTopClearance,
            bottomClearance = bottomClearance,
            filterBottomClearance = 0,
            scrollSibling = scrollSibling,
            isToggleGroupFilter = isToggleGroup,
        ).also {
            childAppBar.setTag(R.id.liquid_glass_filter_state, it)
        }
        state.pagerTopClearance = pagerTopClearance
        state.bottomClearance = bottomClearance
        state.scrollSibling = scrollSibling

        if (scrollSibling == null || Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
            applyFilterScrollPadding(fragment, scrollSibling, 0, bottomClearance)
            return
        }

        val bottomGapPx = if (state.isToggleGroupFilter) {
            (12f * density).roundToInt()
        } else {
            (8f * density).roundToInt()
        }

        val capsule = ensureFloatingFilterCapsule(
            fragment = fragment,
            childAppBar = childAppBar,
            scrollSibling = scrollSibling,
            state = state,
            bottomGapPx = bottomGapPx,
        )
        state.scrollHideController?.syncSpaceLimitedState()

        val filterHeight = capsule?.height?.takeIf { it > 0 }
            ?: ((if (state.isToggleGroupFilter) 56f else 68f) * density).roundToInt()
        val filterBottomClearance = pagerTopClearance + filterHeight + bottomGapPx
        state.filterBottomClearance = filterBottomClearance

        applyFilterScrollPadding(
            fragment = fragment,
            scrollSibling = scrollSibling,
            topClearance = filterBottomClearance,
            bottomClearance = bottomClearance,
        )
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun ensureFloatingFilterCapsule(
        fragment: Fragment,
        childAppBar: AppBarLayout,
        scrollSibling: View,
        state: FilterGlassState,
        bottomGapPx: Int,
    ): FrameLayout? {
        val existingCapsule = childAppBar.getTag(R.id.liquid_glass_filter_capsule) as? FrameLayout
        if (existingCapsule != null) return existingCapsule

        val filterChild = childAppBar.getChildAt(0) ?: return null
        val context = childAppBar.context
        val density = context.resources.displayMetrics.density
        val hMarginPx = (12f * density).roundToInt()

        (scrollSibling.layoutParams as? CoordinatorLayout.LayoutParams)?.let { lp ->
            if (lp.behavior != null) {
                lp.behavior = null
                scrollSibling.requestLayout()
            }
        }
        scrollSibling.setBackgroundColor(getColorFromAttr(context, android.R.attr.colorBackground))

        val maxCornerRadiusDp: Float
        val childMargins: IntArray // left, top, right, bottom
        when (filterChild) {
            is ConnectedButtonToggleGroup -> {
                maxCornerRadiusDp = 32f
                val pad = (4f * density).roundToInt()
                childMargins = intArrayOf(pad, pad, pad, pad)
                styleToggleGroupForGlass(filterChild)
            }

            is TextInputLayout -> {
                maxCornerRadiusDp = 20f
                val hPad = (6f * density).roundToInt()
                val topPad = (2f * density).roundToInt()
                val botPad = (6f * density).roundToInt()
                childMargins = intArrayOf(hPad, topPad, hPad, botPad)
                filterChild.boxBackgroundColor = Color.TRANSPARENT
                val boxRadius = 14f * density
                filterChild.setBoxCornerRadii(boxRadius, boxRadius, boxRadius, boxRadius)
            }

            else -> {
                maxCornerRadiusDp = 24f
                val pad = (4f * density).roundToInt()
                childMargins = intArrayOf(pad, pad, pad, pad)
            }
        }

        val capsule: FrameLayout = if (filterChild is ConnectedButtonToggleGroup) {
            val morphableCapsule = LiquidGlassHelper.createMorphableFloatingGlassCapsule(
                context = context,
                sourceView = scrollSibling,
                maxCornerRadiusDp = maxCornerRadiusDp,
                shadowElevationDp = 5f,
            )
            val padPx = childMargins[0].toFloat()
            filterChild.onOuterCornerRadiiChanged = { leftPx, rightPx ->
                morphableCapsule.setOuterCornerRadii(leftPx + padPx, rightPx + padPx)
            }
            morphableCapsule
        } else {
            LiquidGlassHelper.createFloatingGlassCapsule(
                context = context,
                sourceView = scrollSibling,
                maxCornerRadiusDp = maxCornerRadiusDp,
                shadowElevationDp = 5f,
            )
        }

        childAppBar.removeView(filterChild)
        capsule.addView(
            filterChild,
            FrameLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                setMargins(childMargins[0], childMargins[1], childMargins[2], childMargins[3])
            },
        )
        childAppBar.addView(
            capsule,
            0,
            AppBarLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
                // Keep scrollFlags = 0 so AppBarLayout.Behavior never consumes pre-scroll
                // ahead of the content or slides the capsule behind the tab bar above it.
                // Space-limited (< 520dp) hiding is driven simultaneously by FilterScrollHideController.
                scrollFlags = 0
                leftMargin = hMarginPx
                rightMargin = hMarginPx
                bottomMargin = bottomGapPx
            },
        )
        childAppBar.setTag(R.id.liquid_glass_filter_capsule, capsule)

        val hideController = FilterScrollHideController(capsule, scrollSibling).also {
            it.attach()
        }
        state.scrollHideController = hideController

        capsule.addOnLayoutChangeListener { _, _, top, _, bottom, _, oldTop, _, oldBottom ->
            hideController.syncSpaceLimitedState()
            val newHeight = bottom - top
            val oldHeight = oldBottom - oldTop
            if (newHeight > 0 && newHeight != oldHeight) {
                val updatedBottom = state.pagerTopClearance + newHeight + bottomGapPx
                if (updatedBottom != state.filterBottomClearance) {
                    state.filterBottomClearance = updatedBottom
                    applyFilterScrollPadding(
                        fragment = fragment,
                        scrollSibling = state.scrollSibling,
                        topClearance = updatedBottom,
                        bottomClearance = state.bottomClearance,
                    )
                }
            }
        }

        return capsule
    }

    private fun styleToggleGroupForGlass(toggleGroup: ConnectedButtonToggleGroup) {
        val context = toggleGroup.context
        val isDark = LiquidGlassHelper.isDarkTheme(context)
        val colorPrimary = MaterialColors.getColor(
            toggleGroup,
            androidx.appcompat.R.attr.colorPrimary,
            Color.BLUE,
        )
        val colorSecondaryContainer = MaterialColors.getColor(
            toggleGroup,
            com.google.android.material.R.attr.colorSecondaryContainer,
            Color.LTGRAY,
        )
        val colorOnSurface = MaterialColors.getColor(
            toggleGroup,
            com.google.android.material.R.attr.colorOnSurface,
            Color.GRAY,
        )
        val states = arrayOf(
            intArrayOf(-android.R.attr.state_enabled),
            intArrayOf(android.R.attr.state_checked),
            intArrayOf(),
        )
        val colors = intArrayOf(
            ColorUtils.setAlphaComponent(colorOnSurface, (0.12f * 255).roundToInt()),
            ColorUtils.setAlphaComponent(
                colorPrimary,
                ((if (isDark) 0.86f else 0.88f) * 255).roundToInt(),
            ),
            ColorUtils.setAlphaComponent(
                colorSecondaryContainer,
                ((if (isDark) 0.34f else 0.38f) * 255).roundToInt(),
            ),
        )
        val tintList = ColorStateList(states, colors)
        for (i in 0 until toggleGroup.childCount) {
            val button = toggleGroup.getChildAt(i) as? MaterialButton ?: continue
            button.backgroundTintList = tintList
        }
    }

    private fun applyFilterScrollPadding(
        fragment: Fragment,
        scrollSibling: View?,
        topClearance: Int,
        bottomClearance: Int,
    ) {
        scrollSibling ?: return
        if (isVerticalScrollable(scrollSibling)) {
            (scrollSibling as? ViewGroup)?.clipToPadding = false
            scrollSibling.setGlassPadding(addTop = topClearance, addBottom = bottomClearance)
            return
        }

        if (scrollSibling is ViewGroup) {
            var applied = false
            for (i in 0 until scrollSibling.childCount) {
                val child = scrollSibling.getChildAt(i)
                if (isVerticalScrollable(child)) {
                    (child as? ViewGroup)?.clipToPadding = false
                    child.setGlassPadding(addTop = topClearance, addBottom = bottomClearance)
                    applied = true
                }
            }
            if (applied) return
        }

        val scrollable = (fragment as? BaseFragment<*, *>)?.getScrollingView()
            ?: findFirstScrollable(scrollSibling)
        if (scrollable != null) {
            (scrollable as? ViewGroup)?.clipToPadding = false
            scrollable.setGlassPadding(addTop = topClearance, addBottom = bottomClearance)
        } else {
            scrollSibling.setGlassPadding(addTop = topClearance, addBottom = bottomClearance)
        }
    }

    private fun applyStandardFragment(
        fragment: Fragment,
        root: View,
        topClearance: Int,
        bottomClearance: Int,
    ) {
        if ((fragment as? LiquidGlassInsetConsumer)?.onApplyLiquidGlassInsets(
                topClearance = topClearance,
                pagerTopClearance = topClearance,
                bottomClearance = bottomClearance,
            ) == true
        ) {
            return
        }

        val fullBleedScrollable = findTopFullBleedScrollable(root)
        if (fullBleedScrollable != null) {
            (fullBleedScrollable as? ViewGroup)?.clipToPadding = false
            fullBleedScrollable.setGlassPadding(addTop = topClearance, addBottom = bottomClearance)
            return
        }

        // Fixed-header, calendar, or form fragments: keep header below floating bar,
        // and let any inner scrollable view flow cleanly behind the bottom bar.
        val innerScrollable = (fragment as? BaseFragment<*, *>)?.getScrollingView()
            ?: findFirstScrollable(root)
        if (innerScrollable != null && innerScrollable !== root) {
            root.setGlassPadding(addTop = topClearance)
            (innerScrollable as? ViewGroup)?.clipToPadding = false
            innerScrollable.setGlassPadding(addBottom = bottomClearance)
        } else {
            root.setGlassPadding(addTop = topClearance, addBottom = bottomClearance)
        }
    }

    private fun findScrollingSibling(
        coordinator: CoordinatorLayout?,
        appBar: AppBarLayout,
    ): View? {
        coordinator ?: return null
        for (i in 0 until coordinator.childCount) {
            val child = coordinator.getChildAt(i)
            if (child === appBar) continue
            val lp = child.layoutParams as? CoordinatorLayout.LayoutParams
            if (lp?.behavior is AppBarLayout.ScrollingViewBehavior) {
                return child
            }
        }
        return null
    }

    private fun isVerticalScrollable(view: View): Boolean =
        view is RecyclerView || view is NestedScrollView || view is ScrollView

    /**
     * Returns a scrollable view only when it visually starts at the very top edge of [root]
     * with no fixed header sibling above it.
     */
    private fun findTopFullBleedScrollable(root: View): View? {
        if (isVerticalScrollable(root)) return root
        if (root !is ViewGroup) return null

        if (root is FrameLayout || root is CoordinatorLayout) {
            if (findFirstAppBar(root) != null) return null
            for (i in 0 until root.childCount) {
                val child = root.getChildAt(i)
                if (isVerticalScrollable(child) && child.layoutParams?.height == MATCH_PARENT) {
                    return child
                }
            }
            if (root.childCount == 1) {
                return findTopFullBleedScrollable(root.getChildAt(0))
            }
        }

        if (root is LinearLayout && root.orientation == LinearLayout.VERTICAL) {
            for (i in 0 until root.childCount) {
                val child = root.getChildAt(i)
                if (!child.isVisible) continue
                return if (isVerticalScrollable(child)) child else null
            }
        }

        return null
    }

    private fun findFirstScrollable(root: View): View? {
        if (isVerticalScrollable(root)) return root
        if (root !is ViewGroup) return null
        for (i in 0 until root.childCount) {
            val found = findFirstScrollable(root.getChildAt(i))
            if (found != null) return found
        }
        return null
    }

    private fun findFirstAppBar(root: View): AppBarLayout? {
        if (root is AppBarLayout) return root
        if (root !is ViewGroup) return null
        for (i in 0 until root.childCount) {
            val found = findFirstAppBar(root.getChildAt(i))
            if (found != null) return found
        }
        return null
    }
}
