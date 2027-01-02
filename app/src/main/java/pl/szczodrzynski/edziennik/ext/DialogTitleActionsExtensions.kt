package pl.szczodrzynski.edziennik.ext

import android.content.res.ColorStateList
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePaddingRelative
import com.google.android.material.button.MaterialButton
import com.google.android.material.color.MaterialColors
import com.mikepenz.iconics.typeface.IIcon
import com.mikepenz.iconics.typeface.library.community.material.CommunityMaterial
import pl.szczodrzynski.edziennik.R

/** AppCompat's DialogTitle shrinks overflowing text, but never restores its original size. */
fun AlertDialog.restoreTitleSizeOnConfigurationChanges() {
    val title = findViewById<TextView>(androidx.appcompat.R.id.alertTitle) ?: return
    val originalSize = title.textSize
    var orientation = context.resources.configuration.orientation
    window?.decorView?.viewTreeObserver?.addOnGlobalLayoutListener {
        val newOrientation = context.resources.configuration.orientation
        if (newOrientation != orientation) {
            orientation = newOrientation
            title.setTextSize(TypedValue.COMPLEX_UNIT_PX, originalSize)
        }
    }
}

/**
 * The title row of a dialog, if the dialog has a title. Dialogs without a title
 * usually have their own header in the content.
 */
private fun AlertDialog.getVisibleTitleTemplate(): LinearLayout? {
    if (findViewById<View>(androidx.appcompat.R.id.topPanel)?.isVisible != true)
        return null
    val titleTemplate = findViewById<LinearLayout>(androidx.appcompat.R.id.title_template) ?: return null
    // leave the space for the buttons added next to the title
    findViewById<View>(androidx.appcompat.R.id.alertTitle)?.updateLayoutParams<LinearLayout.LayoutParams> {
        width = 0
        weight = 1f
    }
    return titleTemplate
}

/** Restore the standard message inset after moving or hiding the bottom actions. */
private fun AlertDialog.updateMessageBottomSpacing() {
    val hasBottomButtons = findViewById<View>(androidx.appcompat.R.id.buttonPanel)?.isVisible == true
    findViewById<View>(androidx.appcompat.R.id.textSpacerNoButtons)?.isVisible = !hasBottomButtons
}

private fun AlertDialog.createIconButton(
    icon: IIcon,
    description: CharSequence,
    isFilled: Boolean,
    onClick: () -> Unit,
) = MaterialButton(
    context,
    null,
    if (isFilled) R.attr.materialIconButtonFilledTonalStyle else R.attr.materialIconButtonStyle,
).apply {
    this.icon = icon.toDrawable(
        context,
        colorAttr = if (isFilled) R.attr.colorOnSecondaryContainer else R.attr.colorOnSurfaceVariant,
    )
    iconGravity = MaterialButton.ICON_GRAVITY_TEXT_START
    iconPadding = 0
    if (isFilled) {
        insetTop = 0
        insetBottom = 0
    }
    contentDescription = description
    isVisible = false
    onClick { onClick() }
}

/**
 * When the screen space is very limited, hides the bottom buttons and shows
 * a close (X) button in the title instead. Updated on configuration changes.
 * For dialogs, whose positive button closes them.
 *
 * @param neutralIcon if not null, the neutral button (e.g. "Edit") is shown as
 * an icon next to the X too; otherwise it's kept at the bottom
 * @param shouldShowIcon optional visibility policy, reevaluated after layout changes
 * @param inlineIcons place overlay icons in one row, with the close icon at the end
 */
@JvmOverloads
fun AlertDialog.useCloseIconWhenSpaceLimited(
    onVisibilityChanged: ((isVisible: Boolean) -> Unit)? = null,
    neutralIcon: IIcon? = null,
    shouldShowIcon: (() -> Boolean)? = null,
    inlineIcons: Boolean = false,
) {
    val window = window ?: return
    val buttonPanel = findViewById<View>(androidx.appcompat.R.id.buttonPanel)
    val positiveButton = getButton(AlertDialog.BUTTON_POSITIVE)
    val neutralButton = getButton(AlertDialog.BUTTON_NEUTRAL)?.takeIf { it.isVisible }
    val negativeButton = getButton(AlertDialog.BUTTON_NEGATIVE)?.takeIf { it.isVisible }
    val titleTemplate = getVisibleTitleTemplate()
    // a filled button is readable over the content scrolled under it
    val isFilled = titleTemplate == null

    val closeButton = createIconButton(CommunityMaterial.Icon.cmd_close, context.getString(R.string.close), isFilled) {
        dismiss()
    }
    val neutralIconButton = if (neutralIcon != null && neutralButton != null)
        createIconButton(neutralIcon, neutralButton.text, isFilled) { neutralButton.performClick() }
    else
        null
    val iconButtons = listOfNotNull(neutralIconButton, closeButton)
    // buttons, which are still shown at the bottom
    val hasBottomButtons = negativeButton != null || (neutralButton != null && neutralIconButton == null)

    var paddingEnd = 0
    var iconsPaddingEnd = 0
    if (titleTemplate != null) {
        for (button in iconButtons) {
            titleTemplate.addView(button, LinearLayout.LayoutParams(48.dp, 48.dp).apply {
                gravity = Gravity.CENTER_VERTICAL
                marginStart = 8.dp
            })
        }
        // Align the icon with the dialog content, instead of the button bounds.
        // Not using a negative margin, as the title panel clips its padding area.
        paddingEnd = titleTemplate.paddingEnd
        iconsPaddingEnd = (paddingEnd - 12.dp).coerceAtLeast(0)
    } else {
        // Keep the close icon nearest the top-end corner of the dialog card.
        val content = window.decorView.findViewById<ViewGroup>(android.R.id.content) as? FrameLayout ?: return
        iconButtons.reversed().forEachIndexed { index, button ->
            content.addView(button, FrameLayout.LayoutParams(40.dp, 40.dp).apply {
                gravity = Gravity.TOP or Gravity.END
                topMargin = 12.dp + if (inlineIcons) 0 else index * (40 + 8).dp
                marginEnd = 12.dp + if (inlineIcons) index * (40 + 8).dp else 0
            })
        }
    }

    val update = {
        val isLimited = shouldShowIcon?.invoke() ?: context.isDialogSpaceLimited()
        if (closeButton.isVisible != isLimited) {
            iconButtons.forEach { it.isVisible = isLimited }
            if (hasBottomButtons) {
                positiveButton?.isVisible = !isLimited
                if (neutralIconButton != null)
                    neutralButton?.isVisible = !isLimited
            } else {
                buttonPanel?.isVisible = !isLimited
            }
            titleTemplate?.updatePaddingRelative(end = if (isLimited) iconsPaddingEnd else paddingEnd)
            updateMessageBottomSpacing()
            onVisibilityChanged?.invoke(isLimited)
        }
    }
    update()
    window.decorView.viewTreeObserver.addOnGlobalLayoutListener { update() }
}

/**
 * When the screen space is very limited, moves the buttons (e.g. "Cancel" and "OK")
 * to the end of the title row, instead of a separate row at the bottom.
 * Updated on configuration changes. Does nothing for dialogs without a title.
 */
@JvmOverloads
fun AlertDialog.moveButtonsToTitleWhenSpaceLimited(
    neutralIcon: IIcon? = null,
    destructiveNeutralIcon: Boolean = false,
) {
    val window = window ?: return
    val buttonPanel = findViewById<View>(androidx.appcompat.R.id.buttonPanel) ?: return
    val buttons = listOf(AlertDialog.BUTTON_NEUTRAL, AlertDialog.BUTTON_NEGATIVE, AlertDialog.BUTTON_POSITIVE)
        .mapNotNull { getButton(it) }
        .filter { it.isVisible && it.parent is ViewGroup }
    if (buttons.isEmpty())
        return
    val titleTemplate = getVisibleTitleTemplate() ?: return

    val neutralButton = getButton(AlertDialog.BUTTON_NEUTRAL)?.takeIf { it in buttons }
    val neutralIconButton = if (neutralIcon != null && neutralButton != null)
        createIconButton(neutralIcon, neutralButton.text, isFilled = true) { neutralButton.performClick() }.apply {
            if (destructiveNeutralIcon) {
                backgroundTintList = ColorStateList.valueOf(MaterialColors.getColor(this, R.attr.colorError))
                iconTint = ColorStateList.valueOf(MaterialColors.getColor(this, R.attr.colorOnError))
            }
            enableExpressiveShapeMorph()
            titleTemplate.addView(this, LinearLayout.LayoutParams(40.dp, 40.dp).apply {
                gravity = Gravity.CENTER_VERTICAL
                marginStart = 8.dp
            })
        }
    else
        null
    val movedButtons = buttons.filterNot { it == neutralButton && neutralIconButton != null }

    class Origin(val parent: ViewGroup, val index: Int, val params: ViewGroup.LayoutParams)
    val origins = buttons.associateWith {
        val parent = it.parent as ViewGroup
        Origin(parent, parent.indexOfChild(it), it.layoutParams)
    }
    // align the text button with the dialog content, like at the bottom
    val paddingEnd = titleTemplate.paddingEnd
    val buttonsPaddingEnd = (paddingEnd - 12.dp).coerceAtLeast(0)
    var isMoved = false

    val update = {
        val isLimited = context.isDialogSpaceLimited()
        if (isMoved != isLimited) {
            isMoved = isLimited
            if (isLimited) {
                for (button in movedButtons) {
                    origins.getValue(button).parent.removeView(button)
                    titleTemplate.addView(button, LinearLayout.LayoutParams(
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                        ViewGroup.LayoutParams.WRAP_CONTENT,
                    ).apply {
                        gravity = Gravity.CENTER_VERTICAL
                        marginStart = 8.dp
                    })
                }
            } else {
                for (button in movedButtons) {
                    val origin = origins.getValue(button)
                    titleTemplate.removeView(button)
                    origin.parent.addView(button, origin.index.coerceAtMost(origin.parent.childCount), origin.params)
                }
            }
            neutralIconButton?.isVisible = isLimited
            buttonPanel.isVisible = !isLimited
            titleTemplate.updatePaddingRelative(end = if (isLimited) buttonsPaddingEnd else paddingEnd)
            updateMessageBottomSpacing()
        }
    }
    update()
    window.decorView.viewTreeObserver.addOnGlobalLayoutListener { update() }
}
