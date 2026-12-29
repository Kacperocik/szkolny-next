package pl.szczodrzynski.navlib

import android.annotation.SuppressLint
import android.content.Context
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import androidx.coordinatorlayout.widget.CoordinatorLayout
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import com.google.android.material.bottomappbar.BottomAppBar
import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton
import com.mikepenz.iconics.IconicsDrawable
import com.mikepenz.iconics.typeface.IIcon
import com.mikepenz.iconics.utils.sizeDp
import pl.szczodrzynski.navlib.bottomsheet.NavBottomSheet

@SuppressLint("ClickableViewAccessibility")
class NavBottomBar @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyle: Int = 0,
) : BottomAppBar(context, attrs, defStyle), NavMenuBarBase {

    internal lateinit var navView: NavView
    internal lateinit var fabExtendedView: ExtendedFloatingActionButton

    /**
     * Shows the BottomAppBar and sets the contentView's margin to be
     * above the BottomAppBar.
     */
    var enable
        get() = isVisible
        set(value) {
            isVisible = value
            setFabParams()
            navView.setContentMargins()
            navView.updateBottomBarGlass()
        }

    /**
     * Whether the FAB should be visible.
     */
    var fabEnable = true
        set(value) {
            field = value
            setFabVisibility()
        }

    /**
     * If BottomAppBar is enabled, sets its fabAlignmentMode.
     * Else, sets the actual FAB's gravity.
     */
    var fabGravity = Gravity.CENTER
        set(value) {
            field = value
            setFabParams()
        }

    /**
     * Whether the FAB should be extended and its text visible.
     */
    var fabExtended = false
        set(value) {
            field = value
            if (fabExtended)
                fabExtendedView.extend()
            else
                fabExtendedView.shrink()
        }

    /**
     * Set the FAB's icon.
     */
    var fabIcon: IIcon? = null
        set(value) {
            field = value
            fabExtendedView.icon = IconicsDrawable(context).apply {
                icon = value
                colorAttr(context, R.attr.colorOnPrimaryContainer)
                sizeDp = 24
            }
        }

    /**
     * Set the ExtendedFAB's text.
     */
    var fabExtendedText
        get() = fabExtendedView.text
        set(value) {
            fabExtendedView.text = value
        }

    /**
     * Set the FAB's on click listener
     */
    fun setFabOnClickListener(onClickListener: OnClickListener?) {
        fabExtendedView.setOnClickListener(onClickListener)
    }

    override var drawerClickListener: (() -> Unit)? = null
    override var menuClickListener: (() -> Unit)? = null

    init {
        elevation = 0f
    }

    internal fun setFabParams() {
        fabExtendedView.updateLayoutParams<CoordinatorLayout.LayoutParams> {
            val density = resources.displayMetrics.density
            val margin = (16 * density).toInt()
            val isGlass = ::navView.isInitialized && navView.liquidGlass
            val isBottomNavEnabled = ::navView.isInitialized && navView.bottomNavBarEnabled
            val isBottomNavAtBottom = isBottomNavEnabled && !navView.isBottomNavBarSideRail
            val bottomBarOffset = when {
                isBottomNavAtBottom -> (NavBottomNavBar.BAR_HEIGHT_DP * density).toInt() + (8 * density).toInt()
                ::navView.isInitialized && navView.toolbarAtBottom && navView.toolbar.enable -> {
                    navView.toolbar.measure(MATCH_PARENT, WRAP_CONTENT)
                    navView.toolbar.measuredHeight + if (isGlass) (8 * density).toInt() else 0
                }
                else -> 0
            }
            val navBarInset = if (isGlass) navView.systemBarBottomInset else 0
            val bottomMargin = margin + bottomBarOffset + navBarInset
            setMargins(margin, margin, margin, bottomMargin)
            if (enable && !isBottomNavEnabled) {
                anchorId = this@NavBottomBar.id
                anchorGravity = fabGravity or Gravity.TOP
                gravity = Gravity.NO_GRAVITY
            } else {
                anchorId = View.NO_ID
                anchorGravity = Gravity.NO_GRAVITY
                gravity = fabGravity or Gravity.BOTTOM
            }
            fabAlignmentMode =
                if (fabGravity == Gravity.END)
                    FAB_ALIGNMENT_MODE_END
                else
                    FAB_ALIGNMENT_MODE_CENTER
        }
        setFabVisibility()
    }

    fun hideFab() {
        if (fabEnable && ::fabExtendedView.isInitialized) {
            fabExtendedView.hide()
        }
    }

    fun showFab() {
        if (fabEnable && ::fabExtendedView.isInitialized) {
            fabExtendedView.show()
        }
    }

    private fun setFabVisibility() =
        if (fabEnable)
            fabExtendedView.show()
        else
            fabExtendedView.hide()
}
