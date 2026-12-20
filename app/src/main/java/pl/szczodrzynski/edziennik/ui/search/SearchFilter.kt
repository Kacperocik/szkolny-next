/*
 * Copyright (c) Kuba Szczodrzyński 2021-4-14.
 */

package pl.szczodrzynski.edziennik.ui.search

import android.widget.Filter
import pl.szczodrzynski.edziennik.data.db.entity.Note
import pl.szczodrzynski.edziennik.ext.cleanDiacritics
import java.util.*
import kotlin.math.min

class SearchFilter<T : Searchable<T>>(
    private val adapter: SearchableAdapter<T>,
) : Filter() {
    companion object {
        private const val NO_MATCH = 1000
    }

    private fun getMatchWeight(name: CharSequence?, prefix: CharSequence): Int {
        if (name == null)
            return NO_MATCH

        val prefixClean = prefix.cleanDiacritics()
        val nameClean = name.cleanDiacritics()

        return when {
            // First match against the whole, non-split value
            nameClean.startsWith(prefixClean, ignoreCase = true) -> 1
            // check if prefix matches any of the words
            nameClean.split(" ").any {
                it.startsWith(prefixClean, ignoreCase = true)
            } -> 2
            // finally check if the prefix matches any part of the name
            nameClean.contains(prefixClean, ignoreCase = true) -> 3

            else -> NO_MATCH
        }
    }

    override fun performFiltering(prefix: CharSequence?): FilterResults {
        val results = FilterResults()
        val snapshot = synchronized(adapter.allItems) { adapter.allItems.toList() }

        if (prefix.isNullOrBlank()) {
            snapshot.forEach {
                it.searchPriority = NO_MATCH
                it.searchHighlightText = null
            }
            results.values = snapshot
            results.count = snapshot.size
            return results
        }

        // 1. Evaluate matching content items (non-header, non-SearchField)
        val matchingContentItems = mutableListOf<T>()
        snapshot.forEach { item ->
            if ((item as Any?) is SearchField || item.isCategoryHeader) return@forEach
            val searchKeywords = item.searchKeywords
            if (searchKeywords.isEmpty()) return@forEach

            item.searchPriority = NO_MATCH
            item.searchHighlightText = null

            var matchWeight: Int
            searchKeywords.forEachIndexed { priority, keywords ->
                keywords ?: return@forEachIndexed
                keywords.forEach { keyword ->
                    matchWeight = getMatchWeight(keyword, prefix)
                    if (matchWeight != NO_MATCH) {
                        if (matchWeight == 3)
                            matchWeight = 100
                        item.searchPriority = min(item.searchPriority, priority * 10 + matchWeight)
                    }
                }
            }

            if (item.searchPriority != NO_MATCH) {
                if (adapter.isReversed)
                    item.searchPriority *= -1
                item.searchHighlightText = prefix.toString()
                matchingContentItems.add(item)
            }
        }

        // 2. Build final list: SearchField + matching Category Headers + matching Content Items
        val finalItems = mutableListOf<T>()
        snapshot.forEach { item ->
            when {
                (item as Any?) is SearchField -> {
                    finalItems.add(item)
                }
                item.isCategoryHeader -> {
                    val hasMatchingChild = if (item is Note) {
                        matchingContentItems.any { it is Note && !it.isCategoryItem && it.ownerType == item.ownerType }
                    } else {
                        true
                    }
                    if (hasMatchingChild) {
                        finalItems.add(item)
                    }
                }
                item in matchingContentItems -> {
                    finalItems.add(item)
                }
            }
        }

        results.values = finalItems
        results.count = finalItems.size
        return results
    }

    override fun publishResults(constraint: CharSequence?, results: FilterResults) {
        val prevSize = adapter.items.size
        val hadSearchField = prevSize > 0 && (adapter.items[0] as Any?) is SearchField

        results.values?.let {
            @Suppress("UNCHECKED_CAST") // yes I know it's checked.
            adapter.setFilteredItems(it as List<T>)
        }

        val newSize = adapter.items.size
        val hasSearchField = newSize > 0 && (adapter.items[0] as Any?) is SearchField

        with(adapter) {
            when {
                prevSize == 0 -> {
                    if (newSize > 0) notifyItemRangeInserted(0, newSize)
                }
                newSize == 0 -> {
                    notifyItemRangeRemoved(0, prevSize)
                }
                hadSearchField != hasSearchField -> {
                    notifyDataSetChanged()
                }
                else -> {
                    // Do not re-bind the search box at index 0 when present
                    val startOffset = if (hasSearchField) 1 else 0
                    val prevContentCount = prevSize - startOffset
                    val newContentCount = newSize - startOffset
                    when {
                        newContentCount > prevContentCount -> {
                            notifyItemRangeInserted(prevContentCount + startOffset, newContentCount - prevContentCount)
                            if (prevContentCount > 0)
                                notifyItemRangeChanged(startOffset, prevContentCount)
                        }
                        newContentCount < prevContentCount -> {
                            notifyItemRangeRemoved(newContentCount + startOffset, prevContentCount - newContentCount)
                            if (newContentCount > 0)
                                notifyItemRangeChanged(startOffset, newContentCount)
                        }
                        else -> {
                            if (newContentCount > 0)
                                notifyItemRangeChanged(startOffset, newContentCount)
                        }
                    }
                }
            }
        }
    }
}
