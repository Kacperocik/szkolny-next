package pl.szczodrzynski.edziennik.ui.base

import android.view.MotionEvent
import android.view.View
import androidx.coordinatorlayout.widget.CoordinatorLayout
import com.google.android.material.appbar.AppBarLayout

/**
 * Inert [AppBarLayout.Behavior] subclass that prevents [CoordinatorLayout] from attaching
 * the default draggable [AppBarLayout.Behavior] (whose `HeaderBehavior.onInterceptTouchEvent`
 * intercepts vertical drags anywhere within the AppBarLayout bounds even when `totalScrollRange == 0`
 * or when a hidden filter capsule is `View.INVISIBLE`).
 */
internal class PinnedAppBarBehavior : AppBarLayout.Behavior() {
    init {
        setDragCallback(object : DragCallback() {
            override fun canDrag(appBarLayout: AppBarLayout) = false
        })
    }

    override fun onInterceptTouchEvent(
        parent: CoordinatorLayout,
        child: AppBarLayout,
        ev: MotionEvent,
    ): Boolean = false

    override fun onTouchEvent(
        parent: CoordinatorLayout,
        child: AppBarLayout,
        ev: MotionEvent,
    ): Boolean = false

    override fun onStartNestedScroll(
        parent: CoordinatorLayout,
        child: AppBarLayout,
        directTargetChild: View,
        target: View,
        nestedScrollAxes: Int,
        type: Int,
    ): Boolean = false
}
