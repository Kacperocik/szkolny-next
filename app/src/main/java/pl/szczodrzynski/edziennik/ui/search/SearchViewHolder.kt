/*
 * Copyright (c) Kuba Szczodrzyński 2020-4-5.
 */

package pl.szczodrzynski.edziennik.ui.search

import android.animation.ValueAnimator
import android.text.Editable
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.view.isVisible
import androidx.interpolator.view.animation.FastOutSlowInInterpolator
import androidx.recyclerview.widget.RecyclerView
import com.mikepenz.iconics.typeface.library.community.material.CommunityMaterial
import pl.szczodrzynski.edziennik.R
import pl.szczodrzynski.edziennik.databinding.SearchItemBinding
import pl.szczodrzynski.edziennik.ext.hideKeyboard
import pl.szczodrzynski.edziennik.ext.toDrawable
import pl.szczodrzynski.edziennik.utils.TextInputKeyboardEdit

class SearchViewHolder(
    inflater: LayoutInflater,
    parent: ViewGroup,
    val b: SearchItemBinding = SearchItemBinding.inflate(
        inflater,
        parent,
        false
    ),
) : RecyclerView.ViewHolder(b.root) {
    companion object {
        private const val TAG = "SearchViewHolder"
    }

    private var isSearchActive: Boolean? = null
    private var marginAnimator: ValueAnimator? = null

    private val magnifyDrawable = CommunityMaterial.Icon3.cmd_magnify.toDrawable(
        b.root.context,
        colorAttr = R.attr.colorOnSurfaceVariant,
    )
    private val backDrawable = CommunityMaterial.Icon.cmd_chevron_left.toDrawable(
        b.root.context,
        colorAttr = R.attr.colorOnSurfaceVariant,
    )
    private val closeDrawable = CommunityMaterial.Icon.cmd_close.toDrawable(
        b.root.context,
        colorAttr = R.attr.colorOnSurfaceVariant,
    )

    init {
        b.searchStartIcon.setImageDrawable(magnifyDrawable)
        b.searchStartIcon.contentDescription = b.root.context.getString(R.string.messages_search)

        b.searchEndIcon.setImageDrawable(closeDrawable)
        b.searchEndIcon.contentDescription = b.root.context.getString(R.string.search_clear)
        b.searchEndIcon.setOnClickListener {
            b.searchEdit.text?.clear()
        }

        b.searchStartIcon.setOnClickListener {
            if (isSearchActive == true) {
                b.searchEdit.text?.clear()
                b.root.requestFocus()
                b.searchEdit.clearFocus()
                b.searchEdit.hideKeyboard()
                updateSearchActiveState(animate = true)
            } else {
                b.searchEdit.requestFocus()
                updateSearchActiveState(animate = true)
            }
        }

        // Focus listener for expanding/narrowing
        b.searchEdit.setOnFocusChangeListener { _, _ ->
            updateSearchActiveState(animate = true)
        }

        // Soft keyboard listener for when user presses hardware back
        b.searchEdit.setOnKeyboardListener(object : TextInputKeyboardEdit.KeyboardListener {
            override fun onStateChanged(keyboardEditText: TextInputKeyboardEdit, showing: Boolean) {
                if (!showing && keyboardEditText.text.isNullOrEmpty()) {
                    keyboardEditText.clearFocus()
                    b.root.requestFocus()
                    updateSearchActiveState(animate = true)
                }
            }
        })
    }

    internal fun setHelperText(text: CharSequence) {
        b.searchHelperText.text = text
    }

    internal fun onTextChanged(s: Editable?) {
        b.searchEndIcon.isVisible = !s.isNullOrEmpty()
        updateSearchActiveState(animate = true)
    }

    fun updateSearchActiveState(animate: Boolean) {
        val shouldBeActive = b.searchEdit.hasFocus() || !b.searchEdit.text.isNullOrEmpty()
        b.searchEndIcon.isVisible = !b.searchEdit.text.isNullOrEmpty()

        val stateChanged = isSearchActive != shouldBeActive
        if (!stateChanged && !animate) {
            return
        }
        isSearchActive = shouldBeActive

        val density = b.root.resources.displayMetrics.density
        val inactiveMarginPx = (16 * density).toInt()
        val activeMarginPx = (4 * density).toInt()
        val targetMarginPx = if (shouldBeActive) activeMarginPx else inactiveMarginPx

        // 1. Icon update (only swap when state changes)
        if (stateChanged) {
            if (shouldBeActive) {
                b.searchStartIcon.setImageDrawable(backDrawable)
                b.searchStartIcon.contentDescription = b.root.context.getString(R.string.search_back)
            } else {
                b.searchStartIcon.setImageDrawable(magnifyDrawable)
                b.searchStartIcon.contentDescription = b.root.context.getString(R.string.messages_search)
            }
        }

        // 2. Smooth width expansion animation
        val lp = b.searchLayout.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        val currentMargin = lp.marginStart

        marginAnimator?.cancel()

        if (animate && b.root.isAttachedToWindow && currentMargin != targetMarginPx) {
            marginAnimator = ValueAnimator.ofInt(currentMargin, targetMarginPx).apply {
                duration = 250L
                interpolator = FastOutSlowInInterpolator()
                addUpdateListener { anim ->
                    val m = anim.animatedValue as Int
                    val params = b.searchLayout.layoutParams as? ViewGroup.MarginLayoutParams ?: return@addUpdateListener
                    params.marginStart = m
                    params.marginEnd = m
                    b.searchLayout.layoutParams = params
                }
                start()
            }
        } else if (currentMargin != targetMarginPx) {
            lp.marginStart = targetMarginPx
            lp.marginEnd = targetMarginPx
            b.searchLayout.layoutParams = lp
        }
    }

    internal fun bind(item: SearchField, adapter: SearchableAdapter<*>) {
        val watcher = SearchTextWatcher(this, adapter, item)
        b.searchEdit.removeTextChangedListener(watcher)

        val count = adapter.getMatchingContentCount()
        if (adapter.items.isEmpty() || adapter.items.size == adapter.allItems.size || count == 0) {
            setHelperText(" ")
        } else {
            val resId = adapter.searchResultsPluralRes
            setHelperText(b.root.context.resources.getQuantityString(resId, count, count))
        }
        val expectedText = item.searchText.toString()
        if (b.searchEdit.text?.toString() != expectedText) {
            b.searchEdit.setText(expectedText)
            b.searchEdit.setSelection(expectedText.length)
        }

        b.searchEdit.addTextChangedListener(watcher)

        // Set initial state without animation on bind
        updateSearchActiveState(animate = false)
    }
}
