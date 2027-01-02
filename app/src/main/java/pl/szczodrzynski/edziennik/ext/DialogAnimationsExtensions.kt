package pl.szczodrzynski.edziennik.ext

import android.annotation.SuppressLint
import android.app.Dialog
import android.content.res.ColorStateList
import android.os.Build
import android.view.View
import android.widget.TextView
import android.window.BackEvent
import android.window.OnBackAnimationCallback
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.appcompat.app.AlertDialog
import androidx.core.graphics.ColorUtils
import androidx.core.view.ViewCompat
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePaddingRelative
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialDialogs
import com.google.android.material.shape.MaterialShapeDrawable
import pl.szczodrzynski.edziennik.R
import kotlin.math.max

@SuppressLint("RestrictedApi")
fun AlertDialog.overlayBackgroundColor(color: Int, alpha: Int) {
    val colorSurface16dp = ColorUtils.compositeColors(
        R.color.colorSurface_16dp.resolveColor(context),
        MaterialColors.getColor(
            context,
            R.attr.colorSurface,
            javaClass.canonicalName,
        )
    )
    val colorDialogBackground = MaterialColors.layer(colorSurface16dp, color, alpha / 255f)
    val backgroundInsets = MaterialDialogs.getDialogBackgroundInsets(
        context,
        R.attr.alertDialogStyle,
        R.style.MaterialAlertDialog_Material3,
    )
    val background = MaterialShapeDrawable(
        context,
        null,
        R.attr.alertDialogStyle,
        R.style.MaterialAlertDialog_Material3
    )
    with(background) {
        initializeElevationOverlay(context)
        fillColor = ColorStateList.valueOf(colorDialogBackground)
        /*if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            setCornerSize(android.R.attr.dialogCornerRadius.resolveDimenAttr(context))
        }*/
        elevation = ViewCompat.getElevation(window?.decorView ?: return@with)
    }
    val insetDrawable = MaterialDialogs.insetDrawable(background, backgroundInsets)
    window?.setBackgroundDrawable(insetDrawable)
}

/**
 * Enables predictive back gesture animation on Android 14+ (API 34+) and
 * registers an [OnBackInvokedCallback] on Android 13+ (API 33+).
 */
fun Dialog.setupPredictiveBackAnimation(onDismiss: (() -> Unit)? = null) {
    val window = window ?: return
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        val decorView = window.decorView
        val callback = object : OnBackAnimationCallback {
            override fun onBackStarted(backEvent: BackEvent) {
                decorView.pivotX = if (backEvent.swipeEdge == BackEvent.EDGE_LEFT) 0f else decorView.width.toFloat()
                decorView.pivotY = decorView.height / 2f
            }

            override fun onBackProgressed(backEvent: BackEvent) {
                val progress = backEvent.progress
                val scale = 1f - (progress * 0.12f)
                decorView.scaleX = scale
                decorView.scaleY = scale
                decorView.alpha = 1f - (progress * 0.3f)
            }

            override fun onBackInvoked() {
                if (onDismiss != null) onDismiss() else dismiss()
            }

            override fun onBackCancelled() {
                decorView.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .alpha(1f)
                    .setDuration(200L)
                    .start()
            }
        }
        window.onBackInvokedDispatcher.registerOnBackInvokedCallback(
            OnBackInvokedDispatcher.PRIORITY_DEFAULT,
            callback
        )
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val callback = OnBackInvokedCallback {
            if (onDismiss != null) onDismiss() else dismiss()
        }
        window.onBackInvokedDispatcher.registerOnBackInvokedCallback(
            OnBackInvokedDispatcher.PRIORITY_DEFAULT,
            callback
        )
    }
}

/**
 * Dismisses a dialog with a smooth scale and fade-out animation.
 */
fun Dialog.dismissWithAnimation(onDismissed: (() -> Unit)? = null) {
    val window = window
    val decor = window?.decorView
    if (decor == null || !isShowing) {
        dismiss()
        onDismissed?.invoke()
        return
    }

    decor.animate()
        .scaleX(0.90f)
        .scaleY(0.90f)
        .alpha(0f)
        .setDuration(150L)
        .setInterpolator(FastOutSlowInInterpolator())
        .withEndAction {
            try {
                dismiss()
            } catch (ignored: Throwable) {}
            onDismissed?.invoke()
        }
        .start()
}

/** Aligns Material date/time picker headings and action spacing with app dialogs. */
fun View.applyPickerDialogStyle() {
    val title = findViewById<TextView>(com.google.android.material.R.id.mtrl_picker_title_text)
        ?: findViewById<TextView>(com.google.android.material.R.id.header_title)
        ?: return
    androidx.core.widget.TextViewCompat.setAutoSizeTextTypeWithDefaults(
        title, androidx.core.widget.TextViewCompat.AUTO_SIZE_TEXT_TYPE_NONE,
    )
    androidx.core.widget.TextViewCompat.setTextAppearance(title, R.style.AppStyle_PickerTitle)
    title.isSingleLine = false
    title.maxLines = 2
    for (contentId in intArrayOf(
        com.google.android.material.R.id.material_timepicker_view,
        com.google.android.material.R.id.material_textinput_timepicker,
    )) {
        findViewById<View>(contentId)?.updateLayoutParams<androidx.constraintlayout.widget.ConstraintLayout.LayoutParams> {
            topToTop = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.UNSET
            topToBottom = com.google.android.material.R.id.header_title
            topMargin = 16.dp
        }
    }
    for (buttonId in intArrayOf(
        com.google.android.material.R.id.material_timepicker_cancel_button,
        com.google.android.material.R.id.material_timepicker_ok_button,
    )) {
        findViewById<View>(buttonId)?.updateLayoutParams<androidx.constraintlayout.widget.ConstraintLayout.LayoutParams> {
            topToTop = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.UNSET
            bottomToBottom = androidx.constraintlayout.widget.ConstraintLayout.LayoutParams.PARENT_ID
            topMargin = 0
        }
    }
    updatePaddingRelative(bottom = max(paddingBottom, 16.dp))
}

/** Re-inflates orientation-specific picker layouts when the activity handles rotation itself. */
fun androidx.fragment.app.DialogFragment.refreshPickerOnRotation(pickerView: View) {
    var orientation = pickerView.resources.configuration.orientation
    pickerView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
        val currentOrientation = pickerView.resources.configuration.orientation
        if (orientation != currentOrientation) {
            orientation = currentOrientation
            pickerView.post {
                if (!isAdded || view !== pickerView) return@post
                val manager = parentFragmentManager
                if (manager.isStateSaved) return@post
                // Separate transactions recreate the view while retaining the selection and callbacks.
                manager.beginTransaction().detach(this).commitNow()
                manager.beginTransaction().attach(this).commitNow()
            }
        }
    }
}
