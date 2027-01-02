package pl.szczodrzynski.navlib.drawer

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.core.graphics.ColorUtils
import com.mikepenz.materialdrawer.widget.AccountHeaderView
import pl.szczodrzynski.navlib.getColorFromAttr

/**
 * Samples luminance of the [AccountHeaderView] background behind the profile name/email labels
 * and dynamically adjusts text color for legibility.
 */
internal class AccountHeaderContrastController(
    private val accountHeader: AccountHeaderView,
) {
    private var lastHeaderBackgroundKey = 0
    private var headerNameTextColor = Color.WHITE
    private var headerSubTextColor = Color.WHITE

    fun attach() {
        val installPreDraw = {
            accountHeader.viewTreeObserver.addOnPreDrawListener {
                apply()
                true
            }
        }
        if (accountHeader.isAttachedToWindow) {
            installPreDraw()
        } else {
            accountHeader.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    v.removeOnAttachStateChangeListener(this)
                    installPreDraw()
                }

                override fun onViewDetachedFromWindow(v: View) {}
            })
        }
        accountHeader.accountHeaderBackground.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            apply()
        }
    }

    fun invalidateAndApply() {
        lastHeaderBackgroundKey = 0
        accountHeader.post { apply(forceSample = true) }
    }

    fun apply(forceSample: Boolean = false) {
        val backgroundKey = headerBackgroundKey()
        if (forceSample || backgroundKey != lastHeaderBackgroundKey) {
            lastHeaderBackgroundKey = backgroundKey
            val lightBackground = sampleHeaderTextLuminance() > 0.5
            headerNameTextColor = if (lightBackground) Color.BLACK else Color.WHITE
            headerSubTextColor = ColorUtils.setAlphaComponent(
                headerNameTextColor,
                if (lightBackground) 0x99 else 0xCC,
            )
        }
        if (accountHeader.currentProfileName.currentTextColor != headerNameTextColor) {
            accountHeader.currentProfileName.setTextColor(headerNameTextColor)
            accountHeader.currentProfileEmail.setTextColor(headerSubTextColor)
        }
        accountHeader.accountSwitcherArrow.visibility = View.GONE
    }

    private fun sampleUnderlyingColor(): Int {
        return try {
            getColorFromAttr(accountHeader.context, com.google.android.material.R.attr.colorSurface)
        } catch (_: Exception) {
            getColorFromAttr(accountHeader.context, android.R.attr.colorBackground)
        }
    }

    private fun headerBackgroundKey(): Int {
        val background = accountHeader.accountHeaderBackground
        val surfaceColor = try {
            sampleUnderlyingColor()
        } catch (_: Exception) {
            0
        }
        return surfaceColor xor
            System.identityHashCode(background.drawable) xor
            (background.width * 31) xor
            background.height xor
            (accountHeader.currentProfileName.width * 17)
    }

    private fun sampleHeaderTextLuminance(): Double {
        val background = accountHeader.accountHeaderBackground
        val width = background.width
        val height = background.height
        if (width <= 0 || height <= 0) {
            return 0.0
        }

        val surfaceColor = sampleUnderlyingColor()
        val defaultLuminance = ColorUtils.calculateLuminance(surfaceColor)

        return try {
            val sampleWidth = 48
            val sampleHeight = (height.toFloat() / width * sampleWidth).toInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(sampleWidth, sampleHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(surfaceColor)
            canvas.scale(sampleWidth / width.toFloat(), sampleHeight / height.toFloat())
            background.draw(canvas)

            val name = accountHeader.currentProfileName
            val email = accountHeader.currentProfileEmail
            val bgLoc = IntArray(2)
            val nameLoc = IntArray(2)
            background.getLocationOnScreen(bgLoc)
            name.getLocationOnScreen(nameLoc)

            val scaleX = sampleWidth / width.toFloat()
            val scaleY = sampleHeight / height.toFloat()
            val regionLeft: Int
            val regionTop: Int
            val regionRight: Int
            val regionBottom: Int
            if (name.width > 0 && name.height > 0) {
                regionLeft = ((nameLoc[0] - bgLoc[0]) * scaleX).toInt().coerceIn(0, sampleWidth - 1)
                regionTop = ((nameLoc[1] - bgLoc[1]) * scaleY).toInt().coerceIn(0, sampleHeight - 1)
                regionRight = ((nameLoc[0] - bgLoc[0] + name.width) * scaleX).toInt()
                    .coerceIn(regionLeft + 1, sampleWidth)
                regionBottom = ((nameLoc[1] - bgLoc[1] + name.height + email.height) * scaleY).toInt()
                    .coerceIn(regionTop + 1, sampleHeight)
            } else {
                regionLeft = 0
                regionTop = sampleHeight * 2 / 3
                regionRight = sampleWidth
                regionBottom = sampleHeight
            }

            var total = 0.0
            var count = 0
            for (y in regionTop until regionBottom) {
                for (x in regionLeft until regionRight) {
                    val color = bitmap.getPixel(x, y)
                    total += ColorUtils.calculateLuminance(color)
                    count++
                }
            }
            bitmap.recycle()
            if (count == 0) defaultLuminance else total / count
        } catch (_: Exception) {
            defaultLuminance
        }
    }
}
