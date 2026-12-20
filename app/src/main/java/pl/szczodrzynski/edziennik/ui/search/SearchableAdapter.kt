/*
 * Copyright (c) Kuba Szczodrzyński 2021-10-10.
 */

package pl.szczodrzynski.edziennik.ui.search

import android.text.SpannableStringBuilder
import android.text.style.BackgroundColorSpan
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.Filterable
import androidx.annotation.PluralsRes
import androidx.recyclerview.widget.RecyclerView
import pl.szczodrzynski.edziennik.R
import pl.szczodrzynski.edziennik.ext.asSpannable
import pl.szczodrzynski.edziennik.utils.span.BoldSpan

abstract class SearchableAdapter<T : Searchable<T>>(
    val isReversed: Boolean = false,
) : RecyclerView.Adapter<RecyclerView.ViewHolder>(), Filterable {
    companion object {
        const val ITEM_TYPE_SEARCH = 2137
    }

    @PluralsRes
    open val searchResultsPluralRes: Int = R.plurals.search_results_default

    fun getMatchingContentCount(): Int {
        return items.count { it !is SearchField && !it.isCategoryHeader }
    }

    /**
     * A mutable list managed by [setAllItems].
     * Items are never displayed straight from this list.
     * Items in this list are always sorted according to their
     * natural order, with the [SearchField] preceding any other.
     */
    val allItems = mutableListOf<T>()

    /**
     * A mutable var changed by the [SearchFilter].
     * This list is the only direct source of displayed items.
     * Items in this list may be in reverse order ([isReversed]), with the [SearchField]
     * still as the first item.
     */
    var items = listOf<T>()
        private set

    /**
     * Set [items] as the currently displayed item list. The [items] are first
     * sorted appropriately to the [isReversed] property, keeping any [SearchField]
     * pinned at index 0.
     */
    internal fun setFilteredItems(items: List<T>) {
        val searchField = items.firstOrNull { (it as Any?) is SearchField }
        val content = items.filter { (it as Any?) !is SearchField }
        val sortedContent = if (isReversed)
            content.sortedDescending()
        else
            content.sorted()
        this.items = if (searchField != null)
            listOf(searchField) + sortedContent
        else
            sortedContent
    }

    /**
     * Put [items] to the sorted, unfiltered data source.
     *
     * @param searchText the text to fill the [SearchField] with, by default
     * @param addSearchField whether searching should be enabled and visible
     */
    fun setAllItems(items: List<T>, searchText: String? = null, addSearchField: Boolean = false) {
        synchronized(allItems) {
            if (allItems.isEmpty()) {
                // items empty - add the search field
                if (addSearchField) {
                    @Suppress("UNCHECKED_CAST") // what ???
                    allItems += SearchField(searchText ?: "") as T
                }
            } else {
                // items not empty - remove all except the search field
                allItems.removeAll { (it as Any?) !is SearchField }
            }
            // add all new items
            allItems.addAll(items.sorted())
        }
        // show all items if searching is disabled
        if (!addSearchField) {
            setFilteredItems(synchronized(allItems) { allItems.toList() })
        }
    }

    /**
     * Rebinds all non-search items without rebinding [SearchField] at index 0,
     * preserving focus, cursor position, and IME state.
     */
    fun notifyContentChanged() {
        val start = if (items.isNotEmpty() && getItemViewType(0) == ITEM_TYPE_SEARCH) 1 else 0
        if (itemCount > start) {
            notifyItemRangeChanged(start, itemCount - start)
        }
    }

    /**
     * Return the search field in this adapter's list, or null if not found.
     */
    fun getSearchField(): SearchField? {
        return (allItems as List<*>).filterIsInstance<SearchField>().firstOrNull()
    }

    fun highlightSearchText(item: T, text: CharSequence, color: Int): CharSequence {
        if (item.searchHighlightText == null)
            return SpannableStringBuilder(text)
        return text.asSpannable(
            BoldSpan(),
            BackgroundColorSpan(color),
            substring = item.searchHighlightText,
            ignoreCase = true,
            ignoreDiacritics = true,
        )
    }

    final override fun onCreateViewHolder(
        parent: ViewGroup,
        viewType: Int,
    ): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            ITEM_TYPE_SEARCH -> SearchViewHolder(inflater, parent)
            else -> onCreateViewHolder(inflater, parent, viewType)
        }
    }

    final override fun getItemViewType(position: Int): Int {
        return when (val item = items[position]) {
            is SearchField -> ITEM_TYPE_SEARCH
            else -> getItemViewType(item)
        }
    }

    final override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val item = items[position]
        if (holder is SearchViewHolder && item is SearchField) {
            holder.bind(item, this)
        } else {
            onBindViewHolder(holder, position, item)
        }
    }

    abstract fun getItemViewType(item: T): Int
    abstract fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int, item: T)
    abstract fun onCreateViewHolder(
        inflater: LayoutInflater,
        parent: ViewGroup,
        viewType: Int,
    ): RecyclerView.ViewHolder

    private val filter = SearchFilter(this)
    override fun getItemCount() = items.size
    override fun getFilter() = filter
}
