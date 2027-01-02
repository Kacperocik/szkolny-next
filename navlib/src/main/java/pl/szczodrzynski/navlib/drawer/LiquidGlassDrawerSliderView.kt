package pl.szczodrzynski.navlib.drawer

import android.content.Context
import android.graphics.Canvas
import android.view.View
import androidx.recyclerview.widget.RecyclerView
import com.mikepenz.materialdrawer.widget.MaterialDrawerSliderView
import pl.szczodrzynski.navlib.LiquidGlassScrollEdgeFade

internal class LiquidGlassDrawerSliderView(context: Context) : MaterialDrawerSliderView(context) {
    private val edgeFade = LiquidGlassScrollEdgeFade(
        context = context,
        rimClearDp = 3f,
        fadeLengthDp = 28f,
        rampDistanceDp = 12f,
    ).apply {
        protectTopRimAtRest = true
    }

    var glassEdgeFadeEnabled: Boolean
        get() = edgeFade.enabled
        set(value) {
            if (edgeFade.enabled != value) {
                edgeFade.enabled = value
                invalidate()
            }
        }

    fun attachEdgeFadeListeners() {
        recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
            override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                edgeFade.syncScrollState(
                    this@LiquidGlassDrawerSliderView,
                    edgeFade.computeRecyclerViewStrengths(rv),
                )
            }
        })
        recyclerView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            if (edgeFade.enabled) {
                invalidate()
            }
        }
    }

    override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
        if (edgeFade.enabled && child === recyclerView) {
            val (topStrength, bottomStrength) = edgeFade.computeRecyclerViewStrengths(recyclerView)
            return edgeFade.drawChildWithFade(canvas, child, topStrength, bottomStrength) {
                super.drawChild(canvas, child, drawingTime)
            }
        }
        return super.drawChild(canvas, child, drawingTime)
    }
}
