package pl.szczodrzynski.edziennik.ui.base

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.res.ColorStateList
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.view.View
import androidx.core.view.doOnPreDraw
import androidx.core.widget.NestedScrollView
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import androidx.recyclerview.widget.StaggeredGridLayoutManager
import com.google.android.material.card.MaterialCardView
import com.google.android.material.shape.MaterialShapeDrawable
import pl.szczodrzynski.edziennik.R
import pl.szczodrzynski.edziennik.ext.dp
import pl.szczodrzynski.edziennik.ext.resolveAttr

/**
 * Coordinates one-shot scroll-into-view and pulsing overlay highlight animations
 * (matching TimetableDayFragment's highlight feel) for RecyclerView items and cards.
 */
class ItemHighlighter {

    private var activeAnimator: ValueAnimator? = null
    private var activeCleanup: (() -> Unit)? = null
    private var requestToken = 0

    fun clear() {
        requestToken++
        activeAnimator?.cancel()
        activeAnimator = null
        activeCleanup?.invoke()
        activeCleanup = null
    }

    fun highlight(
        view: View,
        highlightColor: Int = R.attr.colorPrimary.resolveAttr(view.context),
    ) {
        clear()
        if (!view.isAttachedToWindow || view.width <= 0 || view.height <= 0)
            return

        val highlight = if (view is MaterialCardView) {
            MaterialShapeDrawable(view.shapeAppearanceModel).apply {
                fillColor = ColorStateList.valueOf(highlightColor)
                setBounds(0, 0, view.width, view.height)
                alpha = 0
            }
        } else {
            ColorDrawable(highlightColor).apply {
                setBounds(0, 0, view.width, view.height)
                alpha = 0
            }
        }

        view.overlay.add(highlight)
        val detachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) = Unit
            override fun onViewDetachedFromWindow(v: View) {
                clear()
            }
        }
        view.addOnAttachStateChangeListener(detachListener)

        val cleanup = {
            view.removeOnAttachStateChangeListener(detachListener)
            view.overlay.remove(highlight)
        }
        activeCleanup = cleanup

        val animator = ValueAnimator.ofInt(0, 105, 0).apply {
            duration = 450L
            repeatCount = 1
            addUpdateListener { highlight.alpha = it.animatedValue as Int }
            addListener(object : AnimatorListenerAdapter() {
                override fun onAnimationEnd(animation: Animator) {
                    cleanup()
                    if (activeAnimator === animation) {
                        activeAnimator = null
                        activeCleanup = null
                    }
                }

                override fun onAnimationCancel(animation: Animator) {
                    cleanup()
                    if (activeAnimator === animation) {
                        activeAnimator = null
                        activeCleanup = null
                    }
                }
            })
        }
        activeAnimator = animator
        animator.start()
    }

    fun scrollAndHighlight(
        recyclerView: RecyclerView,
        position: Int,
        topOffsetPx: Int = 48.dp,
        scrollImmediately: Boolean = true,
        scrollContainer: NestedScrollView? = null,
        targetViewExtractor: (RecyclerView.ViewHolder) -> View? = { it.itemView },
        colorProvider: (View) -> Int = { R.attr.colorPrimary.resolveAttr(it.context) },
        onCompleted: (() -> Unit)? = null,
    ) {
        if (position < 0) {
            onCompleted?.invoke()
            return
        }
        clear()
        val token = requestToken
        if (scrollImmediately && scrollContainer == null) {
            scrollRecyclerViewTo(recyclerView, position, topOffsetPx)
        }
        schedulePreDrawHighlight(
            token = token,
            recyclerView = recyclerView,
            position = position,
            topOffsetPx = topOffsetPx,
            allowRescroll = true,
            scrollContainer = scrollContainer,
            targetViewExtractor = targetViewExtractor,
            colorProvider = colorProvider,
            onCompleted = onCompleted,
        )
    }

    private fun scrollRecyclerViewTo(recyclerView: RecyclerView, position: Int, topOffsetPx: Int) {
        when (val lm = recyclerView.layoutManager) {
            is LinearLayoutManager -> lm.scrollToPositionWithOffset(position, topOffsetPx)
            is StaggeredGridLayoutManager -> lm.scrollToPositionWithOffset(position, topOffsetPx)
            else -> recyclerView.scrollToPosition(position)
        }
    }

    private fun schedulePreDrawHighlight(
        token: Int,
        recyclerView: RecyclerView,
        position: Int,
        topOffsetPx: Int,
        allowRescroll: Boolean,
        scrollContainer: NestedScrollView?,
        targetViewExtractor: (RecyclerView.ViewHolder) -> View?,
        colorProvider: (View) -> Int,
        onCompleted: (() -> Unit)?,
    ) {
        recyclerView.doOnPreDraw {
            if (token != requestToken || !recyclerView.isAttachedToWindow)
                return@doOnPreDraw

            val holder = recyclerView.findViewHolderForAdapterPosition(position)
            val targetView = holder?.let(targetViewExtractor)

            val lm = recyclerView.layoutManager as? LinearLayoutManager
            val needsLinearRescroll = scrollContainer == null && lm != null && run {
                val first = lm.findFirstCompletelyVisibleItemPosition()
                val last = lm.findLastCompletelyVisibleItemPosition()
                first == RecyclerView.NO_POSITION || position !in first..last
            }

            if (allowRescroll && (needsLinearRescroll || targetView == null || !targetView.isAttachedToWindow || targetView.width <= 0 || targetView.height <= 0)) {
                if (scrollContainer == null) {
                    scrollRecyclerViewTo(recyclerView, position, topOffsetPx)
                }
                recyclerView.post {
                    if (token == requestToken && recyclerView.isAttachedToWindow) {
                        schedulePreDrawHighlight(
                            token = token,
                            recyclerView = recyclerView,
                            position = position,
                            topOffsetPx = topOffsetPx,
                            allowRescroll = false,
                            scrollContainer = scrollContainer,
                            targetViewExtractor = targetViewExtractor,
                            colorProvider = colorProvider,
                            onCompleted = onCompleted,
                        )
                    }
                }
                return@doOnPreDraw
            }

            if (targetView != null && targetView.isAttachedToWindow && targetView.width > 0 && targetView.height > 0) {
                if (scrollContainer != null) {
                    scrollNestedContainerToView(scrollContainer, targetView, topOffsetPx)
                } else {
                    targetView.requestRectangleOnScreen(Rect(0, 0, targetView.width, targetView.height), true)
                }
                highlight(targetView, colorProvider(targetView))
            }
            onCompleted?.invoke()
        }
        recyclerView.postInvalidateOnAnimation()
    }

    private fun scrollNestedContainerToView(
        scrollContainer: NestedScrollView,
        targetView: View,
        topOffsetPx: Int,
    ) {
        val rect = Rect(0, 0, targetView.width, targetView.height)
        scrollContainer.offsetDescendantRectToMyCoords(targetView, rect)
        val targetY = (rect.top - topOffsetPx).coerceAtLeast(0)
        scrollContainer.scrollTo(0, targetY)
    }
}
