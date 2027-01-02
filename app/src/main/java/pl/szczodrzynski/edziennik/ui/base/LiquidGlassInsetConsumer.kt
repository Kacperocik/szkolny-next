package pl.szczodrzynski.edziennik.ui.base

import android.view.View
import android.view.ViewGroup
import androidx.core.view.updateLayoutParams
import pl.szczodrzynski.edziennik.R

/**
 * Optional hook for fragments that need custom Liquid Glass inset adjustments
 * beyond the default scrollable-view clearance handled by [LiquidGlassInsetHelper].
 */
interface LiquidGlassInsetConsumer {
    /**
     * Called when Liquid Glass clearances are applied or updated.
     *
     * @param topClearance clearance below the floating toolbar (and status bar).
     * @param pagerTopClearance clearance below the floating pager tab bar (equals [topClearance]
     *        for non-pager fragments).
     * @param bottomClearance clearance above the floating bottom bar (and navigation bar).
     * @return `true` if this fragment handled its own inset layout completely and
     *         [LiquidGlassInsetHelper] should skip default scrollable padding; `false`
     *         to continue with default handling after this hook.
     */
    fun onApplyLiquidGlassInsets(
        topClearance: Int,
        pagerTopClearance: Int,
        bottomClearance: Int,
    ): Boolean = false
}

private data class GlassBasePadding(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
)

fun View.setGlassPadding(addTop: Int = 0, addBottom: Int = 0) {
    val base = (getTag(R.id.liquid_glass_base_padding) as? GlassBasePadding) ?: GlassBasePadding(
        paddingLeft,
        paddingTop,
        paddingRight,
        paddingBottom,
    ).also {
        setTag(R.id.liquid_glass_base_padding, it)
    }
    val targetTop = base.top + addTop
    val targetBottom = base.bottom + addBottom
    if (paddingTop != targetTop || paddingBottom != targetBottom) {
        setPadding(base.left, targetTop, base.right, targetBottom)
    }
}

fun View.setGlassTopMargin(addTop: Int) {
    val lp = layoutParams as? ViewGroup.MarginLayoutParams ?: return
    val base = (getTag(R.id.liquid_glass_base_top_margin) as? Int) ?: lp.topMargin.also {
        setTag(R.id.liquid_glass_base_top_margin, it)
    }
    val targetTop = base + addTop
    if (lp.topMargin != targetTop) {
        updateLayoutParams<ViewGroup.MarginLayoutParams> {
            topMargin = targetTop
        }
    }
}

fun View.setGlassBottomMargin(addBottom: Int) {
    val lp = layoutParams as? ViewGroup.MarginLayoutParams ?: return
    val base = (getTag(R.id.liquid_glass_base_bottom_margin) as? Int) ?: lp.bottomMargin.also {
        setTag(R.id.liquid_glass_base_bottom_margin, it)
    }
    val targetBottom = base + addBottom
    if (lp.bottomMargin != targetBottom) {
        updateLayoutParams<ViewGroup.MarginLayoutParams> {
            bottomMargin = targetBottom
        }
    }
}
