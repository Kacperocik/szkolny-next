package pl.szczodrzynski.navlib.bottomsheet

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.os.Build
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.animation.DecelerateInterpolator
import android.view.inputmethod.InputMethodManager
import android.widget.FrameLayout
import androidx.annotation.RequiresApi
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.content.getSystemService
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isInvisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.bottomsheet.BottomSheetBehavior
import com.google.android.material.card.MaterialCardView
import com.google.android.material.color.MaterialColors
import dev.blurengine.mrsluffy.view.BlurView
import pl.szczodrzynski.navlib.LiquidGlassHelper
import pl.szczodrzynski.navlib.bottomsheet.items.BottomSheetPrimaryItem
import pl.szczodrzynski.navlib.bottomsheet.items.BottomSheetSeparatorItem
import pl.szczodrzynski.navlib.bottomsheet.items.CornerPosition
import pl.szczodrzynski.navlib.bottomsheet.items.IBottomSheetItem
import pl.szczodrzynski.navlib.databinding.NavBottomSheetBinding
import pl.szczodrzynski.navlib.elevateSurface

class NavBottomSheet @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0,
) : CoordinatorLayout(context, attrs, defStyle) {

    private val b = NavBottomSheetBinding.inflate(LayoutInflater.from(context), this, true)

    val scrimView
        get() = b.bsScrim
    private val bottomSheet
        get() = b.bsView
    private val content
        get() = b.bsContent
    private val dragBar
        get() = b.bsDragBar
    private val list
        get() = b.bsList

    private val bottomSheetBehavior = BottomSheetBehavior.from<View>(bottomSheet)
    private val gestureDetector = GestureDetector(context, OnGestureListener())
    private val flingVelocitySlop = ViewConfiguration.get(context).scaledMinimumFlingVelocity
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var sheetDragPointerId = MotionEvent.INVALID_POINTER_ID
    private var sheetDragStartY = 0f
    private var sheetDragBase = 0f
    private var sheetDragDy = 0f
    private var sheetDragGrabbed = false
    private var sheetFingerDelta = 0f
    private var sheetCatchUp = 0f
    private var sheetCatchUpAnimator: ValueAnimator? = null
    private var sheetDragVelocity: VelocityTracker? = null

    private val items = ArrayList<IBottomSheetItem<*>>()
    private val adapter = BottomSheetAdapter(items)

    // Typed as View? to avoid loading BlurView on API < 29.
    private var scrimBlurView: View? = null
    private var sheetBlurView: View? = null
    private var lastBottomInset: Int = 0
    private var lastLeftInset: Int = 0
    private var lastRightInset: Int = 0
    private var contentBasePaddingLeft: Int = 0
    private var contentBasePaddingRight: Int = 0
    private var contentBasePaddingBottom: Int = 0

    var blurSourceView: View? = null
        set(value) {
            field = value
            if (LiquidGlassHelper.isSupported) {
                updateBlurSourcesApi29(value)
            }
        }

    var liquidGlass: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (value && LiquidGlassHelper.isSupported) {
                enableLiquidGlass()
            }
        }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun updateBlurSourcesApi29(source: View?) {
        (scrimBlurView as? BlurView)?.sourceView = source
        (sheetBlurView as? BlurView)?.sourceView = source
    }

    init {
        bottomSheetBehavior.isHideable = true
        bottomSheetBehavior.skipCollapsed = true
        bottomSheetBehavior.peekHeight = 0
        bottomSheetBehavior.state = BottomSheetBehavior.STATE_HIDDEN

        scrimView.setOnClickListener {
            close()
        }

        contentBasePaddingLeft = content.paddingLeft
        contentBasePaddingRight = content.paddingRight
        contentBasePaddingBottom = content.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, windowInsets ->
            val insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            lastLeftInset = insets.left
            lastRightInset = insets.right
            lastBottomInset = insets.bottom
            applyInsetsToSheet()
            bottomSheet.requestLayout()
            WindowInsetsCompat.CONSUMED
        }
        ViewCompat.requestApplyInsets(this)

        bottomSheetBehavior.addBottomSheetCallback(object :
            BottomSheetBehavior.BottomSheetCallback() {
            override fun onSlide(view: View, slideOffset: Float) {
                val alpha = slideOffset.coerceIn(0f, 1f)
                updateScrimProgress(alpha)
            }

            override fun onStateChanged(view: View, newState: Int) {
                when (newState) {
                    BottomSheetBehavior.STATE_HIDDEN -> {
                        bottomSheet.visibility = INVISIBLE
                        updateScrimProgress(0f)
                        hideKeyboard()
                        bottomSheet.scrollTo(0, 0)
                        onCloseListener?.invoke()
                    }
                    BottomSheetBehavior.STATE_COLLAPSED -> {
                        bottomSheet.visibility = INVISIBLE
                        updateScrimProgress(0f)
                        view.post {
                            if (bottomSheetBehavior.state == BottomSheetBehavior.STATE_COLLAPSED) {
                                bottomSheetBehavior.state = BottomSheetBehavior.STATE_HIDDEN
                            }
                        }
                    }
                    BottomSheetBehavior.STATE_EXPANDED,
                    BottomSheetBehavior.STATE_DRAGGING,
                    BottomSheetBehavior.STATE_SETTLING -> {
                        bottomSheet.visibility = VISIBLE
                        if (scrimView.alpha > 0.01f) {
                            updateScrimProgress(scrimView.alpha)
                        }
                    }
                }
            }
        })

        content.background.colorFilter = PorterDuffColorFilter(
            elevateSurface(context, dp = 8),
            PorterDuff.Mode.SRC_ATOP
        )

        // steal the focus from any EditTexts
        dragBar.requestFocus()

        list.apply {
            layoutManager = LinearLayoutManager(context)
            adapter = this@NavBottomSheet.adapter
        }
    }

    private fun applyInsetsToSheet() {
        val blurPanel = sheetBlurView
        if (liquidGlass && blurPanel != null) {
            val density = resources.displayMetrics.density
            val sideMargin = (12f * density).toInt()
            val bottomMargin = (12f * density).toInt() + lastBottomInset
            blurPanel.updateLayoutParams<MarginLayoutParams> {
                leftMargin = sideMargin + lastLeftInset
                rightMargin = sideMargin + lastRightInset
                this.bottomMargin = bottomMargin
            }
            content.updatePadding(
                left = contentBasePaddingLeft,
                right = contentBasePaddingRight,
                bottom = (12f * density).toInt()
            )
        } else {
            content.updatePadding(
                left = contentBasePaddingLeft + lastLeftInset,
                right = contentBasePaddingRight + lastRightInset,
                bottom = contentBasePaddingBottom + lastBottomInset
            )
        }
    }

    private fun updateScrimProgress(progress: Float) {
        val clamped = progress.coerceIn(0f, 1f)
        val visible = clamped > 0.01f
        scrimView.alpha = clamped
        scrimView.visibility = if (visible) VISIBLE else GONE
        if (liquidGlass && LiquidGlassHelper.isSupported) {
            updateBlurScrimProgress(clamped, visible)
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun updateBlurScrimProgress(progress: Float, visible: Boolean) {
        val blur = scrimBlurView as? BlurView ?: return
        if (visible) {
            if (blur.visibility != VISIBLE) {
                blur.visibility = VISIBLE
            }
            // Keep blur radius at full strength and cross-fade via alpha instead of
            // ramping blurProgress down near 0: low blur radii reveal nested BlurViews'
            // unblurred downsampled software capture fallback (e.g. toolbar & edge blurs).
            blur.setBlurProgress(1f)
            blur.alpha = progress
        } else {
            blur.alpha = 0f
            blur.setBlurProgress(0f)
            if (blur.visibility != GONE) {
                blur.visibility = GONE
            }
        }
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun enableLiquidGlass() {
        val rootCoordinator = scrimView.parent as? ViewGroup ?: return

        if (scrimBlurView == null) {
            val blurScrim = LiquidGlassHelper.createSheetScrimBlurView(context).apply {
                sourceView = blurSourceView
                alpha = 0f
                visibility = GONE
            }
            val scrimIndex = rootCoordinator.indexOfChild(scrimView).coerceAtLeast(0)
            rootCoordinator.addView(
                blurScrim,
                scrimIndex,
                CoordinatorLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            )
            scrimBlurView = blurScrim
            scrimView.setBackgroundColor(0x38000000)
        }

        if (sheetBlurView == null) {
            val parent = content.parent as? ViewGroup
            if (parent != null) {
                val index = parent.indexOfChild(content)
                parent.removeView(content)
                content.background = null
                val panelBlur = LiquidGlassHelper.createSheetPanelBlurView(context).apply {
                    sourceView = blurSourceView
                }
                panelBlur.addView(
                    content,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )
                parent.addView(
                    panelBlur,
                    index,
                    FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT
                    )
                )
                sheetBlurView = panelBlur
            }
        }

        val isDark = LiquidGlassHelper.isDarkTheme(context)
        val surfaceCard = MaterialColors.getColor(
            context,
            com.google.android.material.R.attr.colorSurfaceContainerHigh,
            if (isDark) 0xFF282A30.toInt() else Color.WHITE
        )
        val cardFill = ColorUtils.setAlphaComponent(surfaceCard, if (isDark) 138 else 168)
        val cardStroke = ColorUtils.setAlphaComponent(
            if (isDark) Color.WHITE else Color.WHITE,
            if (isDark) 38 else 145
        )
        val styleGlassCard: (View) -> Unit = { child ->
            val card = child as? MaterialCardView
            if (card != null) {
                card.setCardBackgroundColor(ColorStateList.valueOf(cardFill))
                card.strokeColor = cardStroke
            }
        }
        for (i in 0 until list.childCount) {
            styleGlassCard(list.getChildAt(i))
        }
        list.addOnChildAttachStateChangeListener(object : RecyclerView.OnChildAttachStateChangeListener {
            override fun onChildViewAttachedToWindow(view: View) {
                styleGlassCard(view)
            }

            override fun onChildViewDetachedFromWindow(view: View) = Unit
        })

        applyInsetsToSheet()
        bottomSheet.requestLayout()
    }

    fun hideKeyboard() = context.getSystemService<InputMethodManager>()
        ?.hideSoftInputFromWindow(rootView.windowToken, 0)

    var onCloseListener: (() -> Unit)? = null

    /*    _____ _
         |_   _| |
           | | | |_ ___ _ __ ___  ___
           | | | __/ _ \ '_ ` _ \/ __|
          _| |_| ||  __/ | | | | \__ \
         |_____|\__\___|_| |_| |_|__*/
    private fun updateGroupedItems() {
        val primaryItems = items.filterIsInstance<BottomSheetPrimaryItem>()
        val otherItems = items.filter { it !is BottomSheetPrimaryItem && it !is BottomSheetSeparatorItem }
        items.clear()

        val grouped = primaryItems.groupBy { it.group }
        for (groupId in grouped.keys.sorted()) {
            val groupItems = grouped.getValue(groupId)
            val size = groupItems.size
            groupItems.forEachIndexed { index, item ->
                item.cornerPosition = when {
                    size == 1 -> CornerPosition.SINGLE
                    index == 0 -> CornerPosition.FIRST
                    index == size - 1 -> CornerPosition.LAST
                    else -> CornerPosition.MIDDLE
                }
                items.add(item)
            }
        }
        items.addAll(otherItems)

        items.forEachIndexed { index, item ->
            if (item is BottomSheetPrimaryItem) {
                item.isFirstInAdapter = index == 0
            }
        }

        adapter.notifyDataSetChanged()
    }

    operator fun plusAssign(item: IBottomSheetItem<*>) {
        appendItem(item)
    }

    fun appendItem(item: IBottomSheetItem<*>) {
        items.add(item)
        updateGroupedItems()
    }

    fun appendItems(vararg items: IBottomSheetItem<*>) {
        this.items.addAll(items)
        updateGroupedItems()
    }

    fun prependItem(item: IBottomSheetItem<*>) {
        items.add(0, item)
        updateGroupedItems()
    }

    fun prependItems(vararg items: IBottomSheetItem<*>) {
        this.items.addAll(0, items.toList())
        updateGroupedItems()
    }

    fun addItemAt(index: Int, item: IBottomSheetItem<*>) {
        items.add(index, item)
        updateGroupedItems()
    }

    fun removeItemById(id: Int) {
        items.removeAll { it.id == id }
        updateGroupedItems()
    }

    fun removeItemAt(index: Int) {
        if (index in 0 until items.size) {
            items.removeAt(index)
            updateGroupedItems()
        }
    }

    fun removeAllItems() {
        items.clear()
        updateGroupedItems()
    }

    fun removeAllStatic() {
        items.removeAll { !it.isContextual }
        updateGroupedItems()
    }

    fun removeAllContextual() {
        items.removeAll { it.isContextual }
        updateGroupedItems()
    }

    fun getItemById(id: Int, run: (it: IBottomSheetItem<*>?) -> Unit) {
        items.singleOrNull { it.id == id }.also {
            run(it)
            if (it != null)
                adapter.notifyItemChanged(items.indexOf(it))
        }
    }

    fun getItemByIndex(index: Int, run: (it: IBottomSheetItem<*>?) -> Unit) {
        items.getOrNull(index).also {
            run(it)
            if (it != null)
                adapter.notifyItemChanged(index)
        }
    }

    fun dispatchBottomSheetEvent(view: View, event: MotionEvent): Boolean {
        if (view == scrimView)
            gestureDetector.onTouchEvent(event)
        // When the sheet is closed its view is invisible and moved off-screen,
        // so there is nothing to forward to - and the original event must keep
        // its coordinates for the source view and its parents (e.g. the
        // DrawerLayout edge swipe detection in onTouchEvent).
        // Instead, watch for an upward swipe to open the sheet.
        if (!isOpen) {
            handleSwipeUpToOpen(event)
            return false
        }
        // Forward a copy: mutating the original event would corrupt the gesture
        // bookkeeping of every ancestor receiving it afterwards.
        val location = IntArray(2)
        bottomSheet.getLocationOnScreen(location)
        val forwarded = MotionEvent.obtain(event)
        forwarded.setLocation(event.rawX - location[0], event.rawY - location[1])
        bottomSheet.dispatchTouchEvent(forwarded)
        forwarded.recycle()
        return false
    }

    /**
     * Drags the closed sheet with the finger on an upward swipe starting on the
     * toolbar or bottom bar, and settles it open or closed on release.
     * Once the swipe passes the touch slop, the sheet quickly glides up to the
     * finger and then follows it 1:1. Horizontal swipes never reach the slop,
     * so the drawer edge gesture keeps working when the bars sit at the
     * bottom of the screen.
     */
    private fun handleSwipeUpToOpen(event: MotionEvent) {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                // Grab mid-animation without a visual jump.
                bottomSheet.animate().cancel()
                sheetCatchUpAnimator?.cancel()
                sheetCatchUpAnimator = null
                sheetDragPointerId = event.getPointerId(0)
                sheetDragStartY = event.getY(0)
                sheetDragBase = (-bottomSheet.translationY).coerceAtLeast(0f)
                sheetDragDy = sheetDragBase
                sheetFingerDelta = 0f
                sheetCatchUp = 0f
                sheetDragGrabbed = false
                if (sheetDragBase > 0f) {
                    bottomSheet.visibility = View.VISIBLE
                }
                sheetDragVelocity?.recycle()
                sheetDragVelocity = VelocityTracker.obtain().also { it.addMovement(event) }
            }
            MotionEvent.ACTION_MOVE -> {
                val index = event.findPointerIndex(sheetDragPointerId)
                if (index == -1) return
                sheetDragVelocity?.addMovement(event)
                sheetFingerDelta = sheetDragStartY - event.getY(index)
                if (!sheetDragGrabbed) {
                    if (sheetFingerDelta <= touchSlop) return
                    // Glide the sheet's top edge up to the finger, then follow it.
                    val sheetPos = IntArray(2)
                    bottomSheet.getLocationOnScreen(sheetPos)
                    val gap = (sheetPos[1] - event.rawY).coerceAtLeast(0f)
                    sheetDragGrabbed = true
                    if (gap > 0f) {
                        sheetCatchUpAnimator?.cancel()
                        sheetCatchUp = 0f
                        sheetCatchUpAnimator = ValueAnimator.ofFloat(0f, gap).apply {
                            duration = 180L
                            interpolator = DecelerateInterpolator()
                            addUpdateListener {
                                sheetCatchUp = it.animatedValue as Float
                                applySheetDragTranslation()
                            }
                            start()
                        }
                    }
                }
                applySheetDragTranslation()
            }
            MotionEvent.ACTION_UP,
            MotionEvent.ACTION_CANCEL -> {
                val tracker = sheetDragVelocity
                var velocityY = 0f
                if (tracker != null && event.actionMasked == MotionEvent.ACTION_UP) {
                    tracker.addMovement(event)
                    tracker.computeCurrentVelocity(1000)
                    velocityY = tracker.yVelocity
                    tracker.recycle()
                } else {
                    tracker?.recycle()
                }
                sheetDragVelocity = null
                sheetDragPointerId = MotionEvent.INVALID_POINTER_ID
                settleSheetDrag(velocityY)
            }
            MotionEvent.ACTION_POINTER_UP -> {
                if (event.getPointerId(event.actionIndex) == sheetDragPointerId) {
                    sheetDragVelocity?.recycle()
                    sheetDragVelocity = null
                    sheetDragPointerId = MotionEvent.INVALID_POINTER_ID
                    settleSheetDrag(0f)
                }
            }
        }
    }

    private fun applySheetDragTranslation() {
        val maxDy = bottomSheet.height.toFloat()
        if (maxDy <= 0f) return
        val dy = (sheetDragBase + sheetCatchUp + sheetFingerDelta).coerceIn(0f, maxDy)
        sheetDragDy = dy
        if (dy > 0f && bottomSheet.visibility != View.VISIBLE) {
            bottomSheet.visibility = View.VISIBLE
        }
        bottomSheet.translationY = -dy
        val progress = (dy / maxDy).coerceIn(0f, 1f)
        updateScrimProgress(progress)
    }

    private fun settleSheetDrag(velocityY: Float) {
        sheetCatchUpAnimator?.cancel()
        sheetCatchUpAnimator = null
        val height = bottomSheet.height.toFloat()
        val flingUp = velocityY < -flingVelocitySlop
        if (height > 0f && (sheetDragDy > height * 0.4f || flingUp)) {
            // Hand over to the behavior without a visual jump: shift the layout
            // top to the current visual position first, so it only settles the
            // remaining distance (or nothing at all when fully dragged out).
            val offset = -sheetDragDy.toInt()
            bottomSheet.translationY = 0f
            if (offset != 0) ViewCompat.offsetTopAndBottom(bottomSheet, offset)
            open()
        } else {
            bottomSheet.animate()
                .translationY(0f)
                .setDuration(200L)
                .withEndAction {
                    if (!isOpen) {
                        bottomSheet.visibility = View.INVISIBLE
                        updateScrimProgress(0f)
                    }
                }
                .start()
        }
        sheetDragDy = 0f
        sheetDragBase = 0f
        sheetFingerDelta = 0f
        sheetCatchUp = 0f
    }

    var isOpen
        get() = bottomSheetBehavior.state != BottomSheetBehavior.STATE_HIDDEN
                && bottomSheetBehavior.state != BottomSheetBehavior.STATE_COLLAPSED
        set(value) {
            if (value) {
                bottomSheet.visibility = VISIBLE
                scrimView.visibility = VISIBLE
                scrimBlurView?.visibility = VISIBLE
                bottomSheetBehavior.state = BottomSheetBehavior.STATE_EXPANDED
            } else {
                if (bottomSheet.isLaidOut &&
                    bottomSheetBehavior.state != BottomSheetBehavior.STATE_HIDDEN
                ) {
                    // Let the behavior animate down; onStateChanged(STATE_HIDDEN)
                    // hides the views and fires the close listener.
                    bottomSheetBehavior.state = BottomSheetBehavior.STATE_HIDDEN
                } else {
                    // Not laid out yet (or already hidden): hide immediately,
                    // as no settle animation - and no state callback - will run.
                    bottomSheetBehavior.state = BottomSheetBehavior.STATE_HIDDEN
                    bottomSheet.visibility = INVISIBLE
                    updateScrimProgress(0f)
                }
            }
        }

    fun open() {
        isOpen = true
    }

    fun close() {
        isOpen = false
    }

    fun toggle() {
        isOpen = !isOpen
    }


    inner class OnGestureListener : GestureDetector.SimpleOnGestureListener() {
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            isOpen = false
            return super.onSingleTapUp(e)
        }
    }
}
