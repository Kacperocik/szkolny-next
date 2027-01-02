/*
 * Copyright (c) Kuba Szczodrzyński 2021-3-30.
 */

package pl.szczodrzynski.edziennik.ext

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.ColorStateList
import android.graphics.Rect
import android.graphics.drawable.Drawable
import android.graphics.drawable.InsetDrawable
import android.os.Build
import android.util.TypedValue
import android.transition.ChangeBounds
import android.transition.TransitionManager
import android.window.BackEvent
import android.window.OnBackAnimationCallback
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ListView
import android.widget.ScrollView
import android.widget.TextView
import android.app.Dialog
import androidx.appcompat.app.AlertDialog
import androidx.core.animation.doOnEnd
import androidx.core.graphics.ColorUtils
import androidx.core.view.ScrollingView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsAnimationCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePaddingRelative
import androidx.core.widget.NestedScrollView
import androidx.dynamicanimation.animation.DynamicAnimation
import androidx.dynamicanimation.animation.SpringAnimation
import androidx.dynamicanimation.animation.SpringForce
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.mikepenz.iconics.typeface.IIcon
import com.mikepenz.iconics.typeface.library.community.material.CommunityMaterial
import com.google.android.material.dialog.InsetDialogOnTouchListener
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.dialog.MaterialDialogs
import com.google.android.material.shape.MaterialShapeDrawable
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import pl.szczodrzynski.edziennik.MainActivity
import pl.szczodrzynski.edziennik.R
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

private const val DIALOG_FREE_AREA_MARGIN_DP = 16
private const val DIALOG_LIMITED_AREA_MARGIN_DP = 8
/**
 * Below this height (e.g. a phone in landscape), dialogs may cover the app bars.
 */
private const val DIALOG_MIN_FREE_AREA_HEIGHT_DP = 480
/**
 * Changes of the dialog height smaller than this are ignored, so that it doesn't oscillate.
 */
private const val DIALOG_RESIZE_THRESHOLD_DP = 4

/**
 * @param isLimited whether there's so little space, that the area covers the app bars
 */
private class DialogArea(val rect: Rect, val isLimited: Boolean) {
    val margin
        get() = if (isLimited) DIALOG_LIMITED_AREA_MARGIN_DP.dp else DIALOG_FREE_AREA_MARGIN_DP.dp
}

/**
 * Expands dialogs with overflowing scrollable content only as much as needed,
 * within the screen area available below system and app bars.
 * Rechecks after layout changes to handle delayed content and rotation.
 * [contentOverflow] lets custom views report content they would otherwise shrink to fit.
 */
@SuppressLint("RestrictedApi")
@Suppress("DEPRECATION")
@JvmOverloads
fun AlertDialog.allowTallerHeight(contentOverflow: (() -> Int)? = null) {
    val window = window ?: return
    val decorView = window.decorView
    val activity = context.findActivity()
    // not the current pixel width - it would stay the same after rotating the screen
    val originalWidth = window.attributes.width
    val originalHeight = window.attributes.height
    val parentPanel = findViewById<View>(androidx.appcompat.R.id.parentPanel)
    val originalPanelHeight = parentPanel?.layoutParams?.height ?: ViewGroup.LayoutParams.WRAP_CONTENT
    // the Material dialog background has large transparent vertical insets,
    // which are replaced with exact values when the dialog is grown
    var appliedBackground: InsetDrawable? = null
    var originalInsets = Rect()
    var insets: Rect? = null

    // Disable system window animations to let our Motion Physics system take full control
    window.setWindowAnimations(0)
    window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

    // The dialog may need a few layout passes to settle its size - keep it
    // in expressive initial state until then, so that it doesn't jump right after opening.
    var isRevealed = false
    decorView.alpha = 0f
    decorView.scaleX = 0.88f
    decorView.scaleY = 0.88f
    decorView.translationY = 24.dp.toFloat()

    fun startExpressiveEnterAnimation() {
        if (isRevealed) return
        isRevealed = true

        val currentInsets = insets ?: originalInsets
        val visibleH = (decorView.height - currentInsets.top - currentInsets.bottom).coerceAtLeast(0)
        decorView.pivotX = decorView.width / 2f
        decorView.pivotY = currentInsets.top + (visibleH / 2f)

        val springForce = SpringForce(1f).apply {
            dampingRatio = SpringForce.DAMPING_RATIO_LOW_BOUNCY
            stiffness = 650f
        }
        val transForce = SpringForce(0f).apply {
            dampingRatio = SpringForce.DAMPING_RATIO_LOW_BOUNCY
            stiffness = 650f
        }
        val alphaForce = SpringForce(1f).apply {
            dampingRatio = SpringForce.DAMPING_RATIO_NO_BOUNCY
            stiffness = 800f
        }

        SpringAnimation(decorView, DynamicAnimation.SCALE_X).setSpring(springForce).start()
        SpringAnimation(decorView, DynamicAnimation.SCALE_Y).setSpring(springForce).start()
        SpringAnimation(decorView, DynamicAnimation.TRANSLATION_Y).setSpring(transForce).start()
        SpringAnimation(decorView, DynamicAnimation.ALPHA).setSpring(alphaForce).start()
    }

    var lastImeVisible = false
    var normalTargetHeight: Int? = null
    var lastOrientation = activity?.resources?.configuration?.orientation
    // Safety net against resize loops - e.g. the system moving or resizing
    // the window again after every change. Stop adjusting for a moment then.
    var adjustCount = 0
    var adjustWindowStart = 0L
    var frozenUntil = 0L

    fun applySize(drawable: Drawable?, insets: Rect, visibleHeight: Int) {
        appliedBackground = InsetDrawable(drawable, insets.left, insets.top, insets.right, insets.bottom)
        window.setBackgroundDrawable(appliedBackground)
        decorView.setOnTouchListener(InsetDialogOnTouchListener(this, insets))
        findViewById<View>(androidx.appcompat.R.id.parentPanel)
            ?.layoutParams
            ?.height = ViewGroup.LayoutParams.MATCH_PARENT
        window.setLayout(originalWidth, visibleHeight + insets.top + insets.bottom)
    }

    /**
     * Returns true if the dialog size is changed (or not known yet).
     */
    fun adjustHeight(insetsOverride: WindowInsetsCompat? = null): Boolean {
        if (!decorView.isAttachedToWindow || decorView.height == 0)
            return true
        val now = android.os.SystemClock.uptimeMillis()
        val background = decorView.background as? InsetDrawable ?: return false
        if (background !== appliedBackground) {
            // not grown yet, or the background was replaced (e.g. overlayBackgroundColor())
            originalInsets = Rect().also { background.getPadding(it) }
            insets = null
        }

        val currentOrientation = activity?.resources?.configuration?.orientation
        if (currentOrientation != null && currentOrientation != lastOrientation) {
            lastOrientation = currentOrientation
            normalTargetHeight = null
            frozenUntil = 0L
            adjustCount = 0
            adjustWindowStart = now
            // Explicit window height and MATCH_PARENT panels belong to the old
            // orientation. Let Android measure the natural content height again
            // before considering overflow or growing the dialog in the new one.
            if (parentPanel is ViewGroup)
                TransitionManager.endTransitions(parentPanel)
            appliedBackground = InsetDrawable(
                background.drawable,
                originalInsets.left, originalInsets.top, originalInsets.right, originalInsets.bottom,
            )
            window.setBackgroundDrawable(appliedBackground)
            decorView.setOnTouchListener(InsetDialogOnTouchListener(this, originalInsets))
            insets = null
            parentPanel?.updateLayoutParams { height = originalPanelHeight }
            window.setLayout(originalWidth, originalHeight)
            decorView.requestLayout()
            return true
        }
        if (decorView.isLayoutRequested)
            return true
        if (now < frozenUntil) {
            decorView.postDelayed({
                if (isRevealed && decorView.isAttachedToWindow) adjustHeight()
            }, (frozenUntil - now).coerceAtLeast(10L))
            return false
        }
        // The keyboard shrinks the area the dialog window is centered in.
        val rootInsets = insetsOverride ?: ViewCompat.getRootWindowInsets(decorView)
        val imeInsets = rootInsets?.getInsets(WindowInsetsCompat.Type.ime())
        val imeHeight = imeInsets?.bottom ?: 0
        val imeVisible = (rootInsets?.isVisible(WindowInsetsCompat.Type.ime()) == true) && imeHeight > 0
        val imeChanged = imeVisible != lastImeVisible
        lastImeVisible = imeVisible

        if (imeChanged) {
            frozenUntil = 0L
            adjustCount = 0
            if (!imeVisible) {
                // Post retries to align with keyboard exit animation
                decorView.postDelayed({
                    if (isRevealed && decorView.isAttachedToWindow) adjustHeight()
                }, 150L)
                decorView.postDelayed({
                    if (isRevealed && decorView.isAttachedToWindow) adjustHeight()
                }, 300L)
            }
        }

        var overflow = max(decorView.getScrollableOverflow() ?: 0, contentOverflow?.invoke() ?: 0)
        val currentInsets = insets ?: originalInsets
        val visibleHeight = decorView.height - currentInsets.top - currentInsets.bottom
        if (insets != null && overflow <= 0) {
            // Already grown - check if the content needs less space now (e.g. the
            // buttons were hidden). The extra space is given to the weighted panels,
            // so measure the content height without it.
            findViewById<View>(androidx.appcompat.R.id.parentPanel)?.let { panel ->
                panel.measure(
                    View.MeasureSpec.makeMeasureSpec(panel.width, View.MeasureSpec.EXACTLY),
                    View.MeasureSpec.makeMeasureSpec(panel.height, View.MeasureSpec.AT_MOST),
                )
                val slack = panel.height - panel.measuredHeight
                // a small threshold, so that growing and shrinking can't alternate
                if (slack > DIALOG_RESIZE_THRESHOLD_DP.dp)
                    overflow = -slack
            }
        }
        if (insets != null && overflow in 1..DIALOG_RESIZE_THRESHOLD_DP.dp && !imeChanged)
            overflow = 0

        // The area the window is actually centered in by the system (without the
        // system bars and the keyboard). It doesn't depend on the window height,
        // unlike the window position - so the result doesn't change after resizing.
        val windowFrame = Rect().also { decorView.getWindowVisibleDisplayFrame(it) }
        if (windowFrame.height() <= 0)
            return false

        val dialogArea = activity?.getDialogArea() ?: return false
        val freeArea = Rect(dialogArea.rect)

        val screenHeight = activity.window?.decorView?.height?.takeIf { it > 0 }
            ?: decorView.resources.displayMetrics.heightPixels
        val imeTopOnScreen = screenHeight - imeHeight

        if (imeVisible) {
            freeArea.bottom = min(freeArea.bottom, imeTopOnScreen)
            freeArea.top = max(freeArea.top, windowFrame.top)
        }

        val margin = if (imeVisible) DIALOG_LIMITED_AREA_MARGIN_DP.dp else dialogArea.margin
        val maxHeight = freeArea.height() - 2 * margin
        if (maxHeight <= 0)
            return false

        // not grown yet - only when the content needs it, or doesn't fit the free area, or keyboard is visible
        if (insets == null && overflow <= 0 && visibleHeight <= maxHeight && !imeVisible)
            return false

        val desiredHeight = if (insets != null && !imeVisible && (overflow >= 0 || imeChanged)) {
            max(normalTargetHeight ?: 0, visibleHeight + overflow)
        } else {
            visibleHeight + overflow
        }
        val targetHeight = desiredHeight.coerceAtMost(maxHeight)
        if (!imeVisible && (insets != null || overflow > 0)) {
            normalTargetHeight = targetHeight
        }

        val effectiveWindowBottom = if (imeVisible) min(windowFrame.bottom, imeTopOnScreen) else windowFrame.bottom
        val effectiveWindowCenterY = (windowFrame.top + effectiveWindowBottom) / 2
        val offset = freeArea.centerY() - effectiveWindowCenterY

        val newInsets = Rect(
            originalInsets.left,
            (2 * offset).coerceAtLeast(0),
            originalInsets.right,
            (-2 * offset).coerceAtLeast(0),
        )

        // the window must fit its frame, otherwise the system moves it
        val availableWindowHeight = effectiveWindowBottom - windowFrame.top
        val excess = targetHeight + newInsets.top + newInsets.bottom - availableWindowHeight
        if (excess > 0) {
            newInsets.top = (newInsets.top - excess).coerceAtLeast(0)
            newInsets.bottom = (newInsets.bottom - excess).coerceAtLeast(0)
        }
        val windowHeight = targetHeight + newInsets.top + newInsets.bottom
        if (newInsets == insets && abs(windowHeight - decorView.height) <= 1)
            return false

        if (now - adjustWindowStart > 1000L) {
            adjustWindowStart = now
            adjustCount = 0
        }
        if (++adjustCount > 15) {
            frozenUntil = now + 500L
            adjustCount = 0
            return false
        }

        insets = newInsets
        val drawable = background.drawable
        if (!isRevealed) {
            applySize(drawable, newInsets, targetHeight)
            return true
        }

        findViewById<View>(androidx.appcompat.R.id.parentPanel)?.let { panel ->
            if (panel is ViewGroup) {
                TransitionManager.beginDelayedTransition(panel, ChangeBounds().apply {
                    duration = 200L
                    interpolator = FastOutSlowInInterpolator()
                })
            }
        }
        applySize(drawable, newInsets, targetHeight)
        return false
    }

    var preDrawPasses = 0
    val preDrawListener = object : ViewTreeObserver.OnPreDrawListener {
        override fun onPreDraw(): Boolean {
            if (isRevealed) {
                if (decorView.viewTreeObserver.isAlive) {
                    decorView.viewTreeObserver.removeOnPreDrawListener(this)
                }
                return true
            }
            if (preDrawPasses++ < 3) {
                val sizeChanged = adjustHeight()
                if (sizeChanged) {
                    return false
                }
            }
            if (decorView.viewTreeObserver.isAlive) {
                decorView.viewTreeObserver.removeOnPreDrawListener(this)
            }
            startExpressiveEnterAnimation()
            return true
        }
    }
    decorView.viewTreeObserver.addOnPreDrawListener(preDrawListener)

    decorView.postDelayed({
        startExpressiveEnterAnimation()
    }, 350L)

    val globalLayoutListener = ViewTreeObserver.OnGlobalLayoutListener {
        if (isRevealed) {
            adjustHeight()
        }
    }
    decorView.viewTreeObserver.addOnGlobalLayoutListener(globalLayoutListener)

    ViewCompat.setOnApplyWindowInsetsListener(decorView) { _, insetsCompat ->
        if (isRevealed) {
            decorView.post {
                if (isRevealed && decorView.isAttachedToWindow) {
                    adjustHeight(insetsCompat)
                }
            }
        }
        insetsCompat
    }

    ViewCompat.setWindowInsetsAnimationCallback(decorView, object : WindowInsetsAnimationCompat.Callback(DISPATCH_MODE_STOP) {
        override fun onEnd(animation: WindowInsetsAnimationCompat) {
            super.onEnd(animation)
            if (isRevealed && decorView.isAttachedToWindow) {
                decorView.post {
                    if (isRevealed && decorView.isAttachedToWindow) {
                        adjustHeight()
                    }
                }
            }
        }

        override fun onProgress(
            insets: WindowInsetsCompat,
            runningAnimations: MutableList<WindowInsetsAnimationCompat>
        ): WindowInsetsCompat {
            return insets
        }
    })

    decorView.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
        override fun onViewAttachedToWindow(v: View) {}
        override fun onViewDetachedFromWindow(v: View) {
            if (decorView.viewTreeObserver.isAlive) {
                decorView.viewTreeObserver.removeOnPreDrawListener(preDrawListener)
                decorView.viewTreeObserver.removeOnGlobalLayoutListener(globalLayoutListener)
            }
        }
    })
}

/**
 * Returns how many pixels the scrollable views in this view need to show
 * their whole content, or null if there are no scrollable views.
 */
private fun View.getScrollableOverflow(): Int? {
    if (!isShown)
        return null
    val overflow = when (this) {
        is NestedScrollView -> getChildAt(0)?.let { it.height + paddingTop + paddingBottom - height }
        is ScrollingView -> computeVerticalScrollRange() - computeVerticalScrollExtent()
        is ScrollView -> getChildAt(0)?.let { it.height + paddingTop + paddingBottom - height }
        // the content height is unknown - grow as much as possible if needed
        is ListView -> if (canScrollVertically(1) || canScrollVertically(-1)) Int.MAX_VALUE / 4 else 0
        else -> null
    }
    if (overflow != null)
        return overflow.coerceAtLeast(0)
    if (this !is ViewGroup)
        return null
    return (0 until childCount).mapNotNull { getChildAt(it).getScrollableOverflow() }.maxOrNull()
}

private fun Context.findActivity(): Activity? {
    var context: Context? = this
    while (context is ContextWrapper) {
        if (context is Activity)
            return context
        context = context.baseContext
    }
    return null
}

/**
 * Screen area not covered by the visible system bars, nor by the app bars
 * of [MainActivity] (at the top or the bottom) - unless the remaining
 * space is too small, then the app bars may be covered.
 */
private fun Activity.getDialogArea(): DialogArea? {
    val root = window?.decorView ?: return null
    if (root.height == 0)
        return null
    val location = IntArray(2)
    root.getLocationOnScreen(location)
    val systemArea = Rect(location[0], location[1], location[0] + root.width, location[1] + root.height)
    ViewCompat.getRootWindowInsets(root)
        ?.getInsets(WindowInsetsCompat.Type.systemBars() or WindowInsetsCompat.Type.displayCutout())
        ?.let {
            systemArea.top += it.top
            systemArea.bottom -= it.bottom
        }
    val appArea = Rect(systemArea)
    if (this is MainActivity) {
        for (bar in listOf(navView.toolbar, navView.bottomBar)) {
            if (!bar.isShown || bar.height == 0)
                continue
            bar.getLocationOnScreen(location)
            val barTop = location[1]
            val barBottom = barTop + bar.height
            if ((barTop + barBottom) / 2 < systemArea.centerY())
                appArea.top = max(appArea.top, barBottom)
            else
                appArea.bottom = min(appArea.bottom, barTop)
        }
    }
    if (appArea.height() >= DIALOG_MIN_FREE_AREA_HEIGHT_DP.dp)
        return DialogArea(appArea, isLimited = false)
    return DialogArea(systemArea, isLimited = true)
}

/**
 * Whether the screen space for dialogs is very limited (e.g. a phone in landscape).
 */
fun Context.isDialogSpaceLimited() = findActivity()?.getDialogArea()?.isLimited == true

/** Shows the dialog and enables [AlertDialog.allowTallerHeight]. */
fun MaterialAlertDialogBuilder.showTaller(): AlertDialog {
    return show().also { it.allowTallerHeight() }
}
