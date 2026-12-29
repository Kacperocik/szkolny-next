/*
 * Copyright (c) Kuba Szczodrzyński 2021-10-18.
 */

package pl.szczodrzynski.edziennik.ui.base.dialog

import android.graphics.Color
import android.os.Build
import android.text.Editable
import android.text.TextUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.CheckBox
import android.widget.TextView
import android.window.BackEvent
import android.window.OnBackAnimationCallback
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.appcompat.R
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AlertDialog.BUTTON_NEGATIVE
import androidx.appcompat.app.AlertDialog.BUTTON_NEUTRAL
import androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.isInvisible
import androidx.core.widget.TextViewCompat
import androidx.core.widget.addTextChangedListener
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.textfield.TextInputEditText
import com.mikepenz.iconics.typeface.IIcon
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import org.greenrobot.eventbus.EventBus
import pl.szczodrzynski.edziennik.App
import pl.szczodrzynski.edziennik.databinding.DialogEditTextBinding
import pl.szczodrzynski.edziennik.databinding.DialogMultiChoiceIconItemBinding
import pl.szczodrzynski.edziennik.databinding.DialogMultiChoiceListBinding
import pl.szczodrzynski.edziennik.ext.allowTallerHeight
import pl.szczodrzynski.edziennik.ext.applyExpressiveShapeMorphToButtons
import pl.szczodrzynski.edziennik.ext.dismissWithAnimation
import pl.szczodrzynski.edziennik.ext.isDialogSpaceLimited
import pl.szczodrzynski.edziennik.ext.onClick
import pl.szczodrzynski.edziennik.ext.registerSafe
import pl.szczodrzynski.edziennik.ext.resolveString
import pl.szczodrzynski.edziennik.ext.restoreTitleSizeOnConfigurationChanges
import pl.szczodrzynski.edziennik.ext.toDrawable
import pl.szczodrzynski.edziennik.ext.unregisterSafe
import pl.szczodrzynski.edziennik.ext.moveButtonsToTitleWhenSpaceLimited
import pl.szczodrzynski.edziennik.ext.setupPredictiveBackAnimation
import pl.szczodrzynski.edziennik.ext.useCloseIconWhenSpaceLimited
import pl.szczodrzynski.edziennik.utils.BetterLinkMovementMethod
import kotlin.coroutines.Continuation
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.resume

abstract class BaseDialog<I : Any>(
    protected val activity: AppCompatActivity,
) : CoroutineScope {
    companion object {
        const val DISMISS = true
        const val NO_DISMISS = false
    }

    internal val app = activity.applicationContext as App
    protected lateinit var dialog: AlertDialog

    private var job = Job()
    override val coroutineContext: CoroutineContext
        get() = job + Dispatchers.Main
    private var continuation: Continuation<BaseDialog<I>>? = null

    private var button: Int? = null
    private var items = emptyList<I>()
    private var itemSelected: I? = null
    private var itemStates = BooleanArray(0)
    private var input: TextInputEditText? = null

    protected open fun getTitle(): CharSequence? = null
    protected open fun getTitleRes(): Int? = null
    protected open fun getMessage(): CharSequence? = null
    protected open fun getMessageRes(): Int? = null
    protected open fun getMessageFormat(): Pair<Int, List<CharSequence>>? = null
    protected open fun getView(): View? = null
    protected open fun configureDialogBackground(background: MaterialShapeDrawable) = Unit
    /** Extra height requested by custom content that can shrink during measurement. */
    protected open fun getContentOverflow() = 0
    protected open fun isCancelable() = true
    protected open fun getPositiveButtonText(): Int? = null
    protected open fun getNeutralButtonText(): Int? = null
    protected open fun getNegativeButtonText(): Int? = null

    /**
     * Whether to replace the close button with a close (X) icon in the title, when the
     * screen space is very limited. Only for dialogs, whose positive button closes them.
     */
    protected open fun hasCloseIconWhenSpaceLimited() = false

    /** Whether the opted-in close icon should be visible in the current configuration. */
    protected open fun shouldShowCloseIcon() = activity.isDialogSpaceLimited()

    /**
     * Called when the close (X) icon is shown or hidden (see [hasCloseIconWhenSpaceLimited]),
     * e.g. to keep the content from being covered by it.
     */
    protected open fun onCloseIconVisibilityChanged(isVisible: Boolean) = Unit

    /**
     * If not null, the neutral button is shown as this icon next to the close (X)
     * icon (see [hasCloseIconWhenSpaceLimited]), instead of at the bottom.
     */
    protected open fun getNeutralButtonIcon(): IIcon? = null

    /** Place custom-header icons side by side instead of stacking them. */
    protected open fun useInlineHeaderIcons() = false

    /**
     * Dialogs with only "OK" (and "Cancel") have these buttons moved to the title,
     * when the screen space is very limited.
     */
    private fun hasOnlyOkCancelButtons() =
        getPositiveButtonText() == pl.szczodrzynski.edziennik.R.string.ok &&
            getNeutralButtonText() == null &&
            getNegativeButtonText().let { it == null || it == pl.szczodrzynski.edziennik.R.string.cancel }

    protected open fun getItems(): Map<CharSequence, I>? = null
    protected open fun getSingleChoiceItems(): Map<CharSequence, I>? = null
    protected open fun getMultiChoiceItems(): Map<CharSequence, I>? = null
    protected open fun getMultiChoiceItemIcon(item: I): IIcon? = null
    protected open fun getDefaultSelectedItem(): I? = null
    protected open fun getDefaultSelectedItems(): Set<I> = emptySet()

    protected open fun getInputType(): Int? = null
    protected open fun getInputHint(): CharSequence? = null
    protected open fun getInputHintRes(): Int? = null
    protected open fun getInputValue(): CharSequence? = null

    protected open suspend fun onPositiveClick() = DISMISS
    protected open suspend fun onNeutralClick() = DISMISS
    protected open suspend fun onNegativeClick() = DISMISS
    protected open suspend fun onItemClick(item: I) = DISMISS
    protected open suspend fun onSingleSelectionChanged(item: I) = Unit
    protected open suspend fun onMultiSelectionChanged(item: I, isChecked: Boolean) = Unit
    protected open suspend fun onInputTextChanged(input: TextInputEditText, text: Editable?) = Unit

    protected open suspend fun onBeforeShow() = true
    protected open suspend fun onShow() = Unit
    protected open suspend fun onDismiss() = Unit

    fun show(): BaseDialog<I> {
        if (activity.isFinishing)
            return this
        job.cancel()
        job = Job()

        dialog = MaterialAlertDialogBuilder(activity)
            .also(this::configure)
            .setCancelable(isCancelable())
            .setOnDismissListener {
                launch {
                    dispatchOnDismiss()
                    job.cancel()
                }
            }
            .create()

        launch {
            if (activity.isFinishing)
                return@launch
            if (!onBeforeShow()) {
                dialog.dismiss()
                return@launch
            }
            if (activity.isFinishing)
                return@launch
            dialog.show()
            dialog.allowTallerHeight(::getContentOverflow)
            setButtons()
            dialog.findViewById<TextView>(R.id.alertTitle)?.let { titleView ->
                TextViewCompat.setTextAppearance(titleView, com.google.android.material.R.style.MaterialAlertDialog_Material3_Title_Text)
                titleView.paint.isFakeBoldText = true
                titleView.isSingleLine = false
                titleView.maxLines = 2
                titleView.ellipsize = TextUtils.TruncateAt.END
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    titleView.setAutoSizeTextTypeWithDefaults(TextView.AUTO_SIZE_TEXT_TYPE_NONE)
                }
            }
            dialog.restoreTitleSizeOnConfigurationChanges()
            if (hasCloseIconWhenSpaceLimited())
                dialog.useCloseIconWhenSpaceLimited(
                    ::onCloseIconVisibilityChanged,
                    getNeutralButtonIcon(),
                    ::shouldShowCloseIcon,
                    inlineIcons = useInlineHeaderIcons(),
                )
            else if (hasOnlyOkCancelButtons())
                dialog.moveButtonsToTitleWhenSpaceLimited()
            dialog.window?.decorView?.applyExpressiveShapeMorphToButtons()
            setupPredictiveBackAnimation()
            dispatchOnShow()
        }
        return this
    }

    private fun setupPredictiveBackAnimation() {
        dialog.setupPredictiveBackAnimation { dismiss() }
    }


    suspend fun showModal() = suspendCancellableCoroutine {
        it.invokeOnCancellation {
            dismiss()
        }
        continuation = it
        show()
    }

    private suspend fun dispatchOnShow() {
        if (activity.isFinishing)
            return
        EventBus.getDefault().registerSafe(this)
        onShow()
    }

    private suspend fun dispatchOnDismiss() {
        if (activity.isFinishing)
            return
        onDismiss()
        EventBus.getDefault().unregisterSafe(this)
        continuation?.resume(this)
        continuation = null
    }

    private fun configure(md: MaterialAlertDialogBuilder) {
        (md.background as? MaterialShapeDrawable)?.let(::configureDialogBackground)
        getTitle()?.let {
            md.setTitle(it)
        }
        getTitleRes()?.let {
            md.setTitle(it)
        }
        getMessage()?.let {
            md.setMessage(it)
        }
        getMessageRes()?.let {
            md.setMessage(it)
        }
        getMessageFormat()?.let { (stringId, formatArgs) ->
            md.setMessage(activity.getString(stringId, *formatArgs.toTypedArray()))
        }
        getView()?.let {
            md.setView(it)
        }

        getPositiveButtonText()?.let {
            md.setPositiveButton(it, null)
        }
        getNeutralButtonText()?.let {
            md.setNeutralButton(it, null)
        }
        getNegativeButtonText()?.let {
            md.setNegativeButton(it, null)
        }

        getItems()?.let { map ->
            md.setItems(map.keys.toTypedArray()) { _, which ->
                button = null
                launch {
                    itemSelected = items[which]
                    if (onItemClick(items[which]))
                        dismiss()
                }
            }
            items = map.values.toList()
            itemSelected = null
            md.setMessage(null)
        }
        getSingleChoiceItems()?.let { map ->
            val default = getDefaultSelectedItem()
            val defaultIndex = map.values.indexOf(default)
            md.setSingleChoiceItems(
                map.keys.toTypedArray(),
                defaultIndex
            ) { _, which ->
                button = null
                launch {
                    itemSelected = items[which]
                    onSingleSelectionChanged(items[which])
                }
            }
            items = map.values.toList()
            itemSelected = default
            md.setMessage(null)
        }
        getMultiChoiceItems()?.let { map ->
            val default = getDefaultSelectedItems()
            val defaultStates = map.values.map {
                it in default
            }.toBooleanArray()
            items = map.values.toList()
            itemStates = defaultStates
            md.setMessage(null)

            val icons = items.map { getMultiChoiceItemIcon(it) }
            if (icons.any { it != null }) {
                md.setView(createMultiChoiceIconList(map.keys.toList(), icons))
            } else {
                md.setMultiChoiceItems(
                    map.keys.toTypedArray(),
                    defaultStates
                ) { _, position, isChecked ->
                    button = null
                    launch {
                        itemStates[position] = isChecked
                        onMultiSelectionChanged(items[position], isChecked)
                    }
                }
            }
        }

        getInputType()?.let { inputType ->
            val b = DialogEditTextBinding.inflate(LayoutInflater.from(activity), null, false)
            b.text1.let {
                it.inputType = inputType
                it.hint = getInputHint() ?: getInputHintRes()?.resolveString(activity)
                it.setText(getInputValue() ?: "")
                it.addTextChangedListener {
                    launch {
                        onInputTextChanged(b.text1, it)
                    }
                }
            }
            input = b.text1
            md.setView(b.root)
        }
    }

    private fun createMultiChoiceIconList(
        labels: List<CharSequence>,
        icons: List<IIcon?>,
    ): RecyclerView {
        val listBinding = DialogMultiChoiceListBinding.inflate(LayoutInflater.from(activity), null, false)
        val iconColor = MaterialColors.getColor(
            activity,
            com.google.android.material.R.attr.colorOnSurfaceVariant,
            Color.GRAY,
        )
        listBinding.list.layoutManager = LinearLayoutManager(activity)
        listBinding.list.adapter = object : RecyclerView.Adapter<MultiChoiceIconHolder>() {
            override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): MultiChoiceIconHolder {
                val itemBinding = DialogMultiChoiceIconItemBinding.inflate(
                    LayoutInflater.from(parent.context),
                    parent,
                    false,
                )
                return MultiChoiceIconHolder(itemBinding).also { holder ->
                    ViewCompat.setAccessibilityDelegate(
                        holder.itemView,
                        object : AccessibilityDelegateCompat() {
                            override fun onInitializeAccessibilityNodeInfo(
                                host: View,
                                info: AccessibilityNodeInfoCompat,
                            ) {
                                super.onInitializeAccessibilityNodeInfo(host, info)
                                val pos = holder.bindingAdapterPosition
                                info.className = CheckBox::class.java.name
                                info.isCheckable = true
                                info.isChecked = pos != RecyclerView.NO_POSITION && itemStates[pos]
                            }
                        }
                    )
                    holder.itemView.onClick {
                        val pos = holder.bindingAdapterPosition
                        if (pos == RecyclerView.NO_POSITION)
                            return@onClick
                        val isChecked = !itemStates[pos]
                        itemStates[pos] = isChecked
                        holder.binding.checkbox.isChecked = isChecked
                        button = null
                        launch {
                            onMultiSelectionChanged(items[pos], isChecked)
                        }
                    }
                }
            }

            override fun onBindViewHolder(holder: MultiChoiceIconHolder, position: Int) {
                holder.binding.text.text = labels[position]
                val icon = icons[position]
                holder.binding.icon.isInvisible = icon == null
                holder.binding.icon.setImageDrawable(
                    icon?.toDrawable(activity, colorInt = iconColor, sizeDp = 20)
                )
                holder.binding.checkbox.isChecked = itemStates[position]
                holder.binding.checkbox.jumpDrawablesToCurrentState()
            }

            override fun getItemCount() = labels.size
        }
        return listBinding.list
    }

    private class MultiChoiceIconHolder(
        val binding: DialogMultiChoiceIconItemBinding,
    ) : RecyclerView.ViewHolder(binding.root)

    private fun setButtons() {
        dialog.getButton(BUTTON_POSITIVE)?.onClick {
            button = BUTTON_POSITIVE
            launch {
                if (onPositiveClick())
                    dismiss()
            }
        }

        dialog.getButton(BUTTON_NEUTRAL)?.onClick {
            button = BUTTON_NEUTRAL
            launch {
                if (onNeutralClick())
                    dismiss()
            }
        }

        dialog.getButton(BUTTON_NEGATIVE)?.onClick {
            button = BUTTON_NEGATIVE
            launch {
                if (onNegativeClick())
                    dismiss()
            }
        }

        dialog.findViewById<TextView>(android.R.id.message)?.movementMethod =
            BetterLinkMovementMethod.getInstance()
    }

    fun getButton() = button
    fun getDialogButton(whichButton: Int) = dialog.getButton(whichButton)
    fun getItem() = itemSelected
    fun getSingleSelection() = itemSelected
    fun getMultiSelection(): Set<I> {
        return itemStates.mapIndexed { position, isChecked ->
            if (isChecked)
                items[position]
            else
                null
        }.filterNotNull().toSet()
    }

    fun getInput(): TextInputEditText? = input

    fun dismiss() {
        if (!dialog.isShowing)
            return
        dialog.dismissWithAnimation()
    }
}
