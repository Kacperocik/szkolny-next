package pl.szczodrzynski.edziennik.ui.base

import android.animation.ValueAnimator
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import androidx.core.view.isVisible
import androidx.core.widget.NestedScrollView
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import androidx.recyclerview.widget.RecyclerView
import kotlin.math.roundToInt

/**
 * Drives smooth, simultaneous hide/show for floating nested filter capsules on
 * space-limited screens (`screenHeightDp < 520`), matching non-Liquid-Glass
 * `SCROLL_FLAG_ENTER_ALWAYS | SCROLL_FLAG_SNAP` without consuming nested pre-scroll
 * or parking the capsule visibly behind the tab bar above it.
 */
internal class FilterScrollHideController(
    private val capsule: View,
    private val scrollSibling: View,
) {
    private var hideProgress = 0f
    private var snapAnimator: ValueAnimator? = null
    private var activeScrollView: View? = null
    private val snapInterpolator = FastOutSlowInInterpolator()
    private val idleSnapRunnable = Runnable { snapToNearestEdge() }

    private val isSpaceLimited: Boolean
        get() = capsule.resources.configuration.screenHeightDp < 520

    fun attach() {
        val scrollables = collectScrollables(scrollSibling)
        scrollables.forEach { scrollable ->
            when (scrollable) {
                is RecyclerView -> attachRecyclerView(scrollable)
                is NestedScrollView -> attachNestedScrollView(scrollable)
            }
        }
        scrollSibling.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (hideProgress > 0f) {
                val anyScrollable = scrollables.any {
                    it.isVisible && (it.canScrollVertically(-1) || it.canScrollVertically(1))
                }
                if (!anyScrollable) {
                    cancelSnap()
                    applyProgress(0f)
                }
            }
        }
        syncSpaceLimitedState()
    }

    fun syncSpaceLimitedState() {
        if (!isSpaceLimited) {
            cancelSnap()
            applyProgress(0f)
        }
    }

    private fun attachRecyclerView(recyclerView: RecyclerView) {
        recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                if (!rv.isVisible) return
                activeScrollView = rv
                onScrollDelta(rv, dy)
            }

            override fun onScrollStateChanged(rv: RecyclerView, newState: Int) {
                if (!rv.isVisible) return
                activeScrollView = rv
                if (newState == RecyclerView.SCROLL_STATE_IDLE) {
                    snapToNearestEdge()
                }
            }
        })
    }

    private fun attachNestedScrollView(scrollView: NestedScrollView) {
        var lastScrollY = scrollView.scrollY
        val listener = ViewTreeObserver.OnScrollChangedListener {
            if (!scrollView.isVisible) return@OnScrollChangedListener
            val currentY = scrollView.scrollY
            val dy = currentY - lastScrollY
            lastScrollY = currentY
            if (dy == 0) return@OnScrollChangedListener
            activeScrollView = scrollView
            onScrollDelta(scrollView, dy)
            capsule.removeCallbacks(idleSnapRunnable)
            capsule.postDelayed(idleSnapRunnable, 140L)
        }
        var detached = false
        scrollView.viewTreeObserver.addOnScrollChangedListener(listener)
        scrollView.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                if (detached) {
                    detached = false
                    lastScrollY = scrollView.scrollY
                    v.viewTreeObserver.addOnScrollChangedListener(listener)
                }
            }

            override fun onViewDetachedFromWindow(v: View) {
                detached = true
                capsule.removeCallbacks(idleSnapRunnable)
                cancelSnap()
                val vto = v.viewTreeObserver
                if (vto.isAlive) {
                    vto.removeOnScrollChangedListener(listener)
                }
            }
        })
    }

    private fun onScrollDelta(scrollable: View, dy: Int) {
        if (!isSpaceLimited) {
            if (hideProgress != 0f) {
                cancelSnap()
                applyProgress(0f)
            }
            return
        }
        if (dy == 0) return
        cancelSnap()

        if (!scrollable.canScrollVertically(-1)) {
            applyProgress(0f)
            return
        }

        val density = capsule.resources.displayMetrics.density
        val travel = (capsule.height.takeIf { it > 0 } ?: (56f * density).roundToInt())
            .toFloat()
        val next = (hideProgress + dy / travel).coerceIn(0f, 1f)
        applyProgress(next)
    }

    private fun snapToNearestEdge() {
        if (!isSpaceLimited) {
            applyProgress(0f)
            return
        }
        if (hideProgress <= 0.001f || hideProgress >= 0.999f) return
        val atTop = activeScrollView?.canScrollVertically(-1) == false
        val target = if (atTop || hideProgress < 0.5f) 0f else 1f
        cancelSnap()
        snapAnimator = ValueAnimator.ofFloat(hideProgress, target).apply {
            duration = 180L
            interpolator = snapInterpolator
            addUpdateListener { anim ->
                applyProgress(anim.animatedValue as Float)
            }
            start()
        }
    }

    private fun cancelSnap() {
        snapAnimator?.cancel()
        snapAnimator = null
        capsule.removeCallbacks(idleSnapRunnable)
    }

    private fun applyProgress(progress: Float) {
        hideProgress = progress.coerceIn(0f, 1f)
        val density = capsule.resources.displayMetrics.density
        val travel = (capsule.height.takeIf { it > 0 } ?: (56f * density).roundToInt())
            .toFloat()

        capsule.pivotX = capsule.width / 2f
        capsule.pivotY = 0f
        // Slide gently upward while dissolving cleanly to alpha 0 before touching the tab bar.
        capsule.translationY = -hideProgress * (travel * 0.5f)
        capsule.scaleX = 1f - hideProgress * 0.06f
        capsule.scaleY = 1f - hideProgress * 0.14f
        val alpha = (1f - hideProgress * 1.4f).coerceIn(0f, 1f)
        capsule.alpha = alpha
        val targetVisibility = if (alpha <= 0.01f) View.INVISIBLE else View.VISIBLE
        if (capsule.visibility != targetVisibility) {
            capsule.visibility = targetVisibility
        }
    }

    private fun collectScrollables(root: View): List<View> {
        val result = mutableListOf<View>()
        if (root is RecyclerView || root is NestedScrollView) {
            result += root
            return result
        }
        if (root is ViewGroup) {
            for (i in 0 until root.childCount) {
                val child = root.getChildAt(i)
                if (child is RecyclerView || child is NestedScrollView) {
                    result += child
                }
            }
        }
        return result
    }
}
