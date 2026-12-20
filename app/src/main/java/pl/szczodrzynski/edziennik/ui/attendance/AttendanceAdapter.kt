/*
 * Copyright (c) Kuba Szczodrzyński 2020-4-29.
 */

package pl.szczodrzynski.edziennik.ui.attendance

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.distinctUntilChanged
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.card.MaterialCardView
import com.google.android.material.shape.ShapeAppearanceModel
import pl.szczodrzynski.edziennik.App
import pl.szczodrzynski.edziennik.R
import pl.szczodrzynski.edziennik.data.db.full.AttendanceFull
import pl.szczodrzynski.edziennik.data.enums.MetadataType
import pl.szczodrzynski.edziennik.ext.dp
import pl.szczodrzynski.edziennik.ext.enableExpressiveCardShapeMorph
import pl.szczodrzynski.edziennik.ui.attendance.models.*
import pl.szczodrzynski.edziennik.ui.attendance.viewholder.*
import pl.szczodrzynski.edziennik.ui.grades.models.ExpandableItemModel
import pl.szczodrzynski.edziennik.ui.grades.viewholder.BindableViewHolder

class AttendanceAdapter(
        val activity: AppCompatActivity,
        val type: Int,
        val showNotes: Boolean = true,
        var onAttendanceClick: ((item: AttendanceFull) -> Unit)? = null
) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {
    companion object {
        private const val TAG = "AttendanceAdapter"
        private const val ITEM_TYPE_ATTENDANCE = 0
        private const val ITEM_TYPE_DAY_RANGE = 1
        private const val ITEM_TYPE_MONTH = 2
        private const val ITEM_TYPE_SUBJECT = 3
        private const val ITEM_TYPE_TYPE = 4
        private const val ITEM_TYPE_EMPTY = 5
        const val STATE_CLOSED = 0
        const val STATE_OPENED = 1
        private const val PAYLOAD_EXPAND_TOGGLE = "expand_toggle"
    }

    private val app = activity.applicationContext as App
    // optional: place the manager here

    private var seenIds = emptySet<Long>()
    var items = mutableListOf<Any>()
        set(value) {
            field = value
            applySeenIds()
        }

    fun observeSeen(owner: LifecycleOwner, profileId: Int) {
        app.db.metadataDao().getSeenIds(profileId, MetadataType.ATTENDANCE)
            .distinctUntilChanged().observe(owner) { ids ->
                seenIds = ids.toHashSet()
                if (applySeenIds()) notifyDataSetChanged()
            }
    }

    private fun applySeenIds(): Boolean {
        var changed = false
        fun update(entry: AttendanceFull) {
            if (entry.id in seenIds && (!entry.seen || entry.showAsUnseen == true)) {
                entry.seen = true
                entry.showAsUnseen = false
                changed = true
            }
        }
        for (item in items) {
            when (item) {
                is AttendanceFull -> update(item)
                is ExpandableItemModel<*> -> item.items.filterIsInstance<AttendanceFull>().forEach(::update)
            }
        }
        return changed
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
        val inflater = LayoutInflater.from(parent.context)
        return when (viewType) {
            ITEM_TYPE_ATTENDANCE -> AttendanceViewHolder(inflater, parent)
            ITEM_TYPE_DAY_RANGE -> DayRangeViewHolder(inflater, parent)
            ITEM_TYPE_MONTH -> MonthViewHolder(inflater, parent)
            ITEM_TYPE_SUBJECT -> SubjectViewHolder(inflater, parent)
            ITEM_TYPE_TYPE -> TypeViewHolder(inflater, parent)
            ITEM_TYPE_EMPTY -> EmptyViewHolder(inflater, parent)
            else -> throw IllegalArgumentException("Incorrect viewType")
        }
    }

    override fun getItemViewType(position: Int): Int {
        return when (items[position]) {
            is AttendanceFull -> ITEM_TYPE_ATTENDANCE
            is AttendanceDayRange -> ITEM_TYPE_DAY_RANGE
            is AttendanceMonth -> ITEM_TYPE_MONTH
            is AttendanceSubject -> ITEM_TYPE_SUBJECT
            is AttendanceTypeGroup -> ITEM_TYPE_TYPE
            is AttendanceEmpty -> ITEM_TYPE_EMPTY
            else -> throw IllegalArgumentException("Incorrect viewType")
        }
    }

    private val onClickListener = View.OnClickListener { view ->
        val model = view.getTag(R.string.tag_key_model)
        if (model is AttendanceFull) {
            onAttendanceClick?.invoke(model)
            return@OnClickListener
        }
        if (model !is ExpandableItemModel<*>)
            return@OnClickListener
        expandModel(model, view)
    }

    fun expandModel(model: ExpandableItemModel<*>?, view: View?, notifyAdapter: Boolean = true) {
        model ?: return
        val position = items.indexOf(model)
        if (position == -1)
            return

        if (model.state == STATE_CLOSED) {

            val subItems = when {
                model.items.isEmpty() -> listOf(AttendanceEmpty())
                else -> model.items
            }

            model.state = STATE_OPENED
            items.addAll(position + 1, subItems.filterNotNull())
            if (notifyAdapter) {
                notifyItemChanged(position, PAYLOAD_EXPAND_TOGGLE)
                notifyItemRangeInserted(position + 1, subItems.size)
            }
        }
        else {
            val start = position + 1
            var end: Int = items.size
            for (i in start until items.size) {
                val model1 = items[i]
                val level = (model1 as? ExpandableItemModel<*>)?.level ?: 3
                if (level <= model.level) {
                    end = i
                    break
                } else {
                    if (model1 is ExpandableItemModel<*> && model1.state == STATE_OPENED) {
                        model1.state = STATE_CLOSED
                    }
                }
            }

            if (end != -1) {
                items.subList(start, end).clear()
                if (notifyAdapter) notifyItemRangeRemoved(start, end - start)
            }

            model.state = STATE_CLOSED
            if (notifyAdapter) notifyItemChanged(position, PAYLOAD_EXPAND_TOGGLE)
        }
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int, payloads: MutableList<Any>) {
        if (PAYLOAD_EXPAND_TOGGLE in payloads) {
            val item = items[position]
            bindGroupShape(holder.itemView, item, position)
            if (item is ExpandableItemModel<*>) {
                val targetRotation = if (item.state == STATE_CLOSED) 0f else 180f
                holder.itemView.findViewById<View>(R.id.dropdownIcon)?.let { dropdownIcon ->
                    dropdownIcon.animate().cancel()
                    dropdownIcon.animate()
                        .rotation(targetRotation)
                        .setDuration(200L)
                        .start()
                }
                if (item is AttendanceDayRange || item is AttendanceMonth || item is AttendanceTypeGroup) {
                    holder.itemView.findViewById<View>(R.id.previewContainer)?.isInvisible = item.state != STATE_CLOSED
                    val hideZeroMonthStats = item is AttendanceMonth && item.percentage == 0f
                    holder.itemView.findViewById<View>(R.id.summaryContainer)?.let { summary ->
                        if (hideZeroMonthStats) summary.isVisible = false
                        else summary.isInvisible = item.state == STATE_CLOSED
                    }
                    holder.itemView.findViewById<View>(R.id.percentage)?.isVisible =
                        !hideZeroMonthStats && item.state == STATE_CLOSED
                }
            }
            return
        }
        super.onBindViewHolder(holder, position, payloads)
    }

    override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
        val item = items[position]
        if (holder !is BindableViewHolder<*, *>)
            return

        val viewType = when (holder) {
            is AttendanceViewHolder -> ITEM_TYPE_ATTENDANCE
            is DayRangeViewHolder -> ITEM_TYPE_DAY_RANGE
            is MonthViewHolder -> ITEM_TYPE_MONTH
            is SubjectViewHolder -> ITEM_TYPE_SUBJECT
            is TypeViewHolder -> ITEM_TYPE_TYPE
            is EmptyViewHolder -> ITEM_TYPE_EMPTY
            else -> throw IllegalArgumentException("Incorrect viewType")
        }
        holder.itemView.setTag(R.string.tag_key_view_type, viewType)
        holder.itemView.setTag(R.string.tag_key_position, position)
        holder.itemView.setTag(R.string.tag_key_model, item)

        bindGroupShape(holder.itemView, item, position)

        when {
            holder is AttendanceViewHolder && item is AttendanceFull -> holder.onBind(activity, app, item, position, this)
            holder is DayRangeViewHolder && item is AttendanceDayRange -> holder.onBind(activity, app, item, position, this)
            holder is MonthViewHolder && item is AttendanceMonth -> holder.onBind(activity, app, item, position, this)
            holder is SubjectViewHolder && item is AttendanceSubject -> holder.onBind(activity, app, item, position, this)
            holder is TypeViewHolder && item is AttendanceTypeGroup -> holder.onBind(activity, app, item, position, this)
            holder is EmptyViewHolder && item is AttendanceEmpty -> holder.onBind(activity, app, item, position, this)
        }

        if (item !is AttendanceFull || onAttendanceClick != null)
            holder.itemView.setOnClickListener(onClickListener)
        else
            holder.itemView.setOnClickListener(null)
    }

    private fun bindGroupShape(view: View, item: Any, position: Int) {
        val card = view as? MaterialCardView ?: return
        val parent = findOpenParent(position)
        val isFirst = item is ExpandableItemModel<*> || parent == null && position == 0
        val isLast = when {
            item is ExpandableItemModel<*> -> item.state == STATE_CLOSED || !hasVisibleChild(position, item)
            parent != null -> !hasVisibleChildAfter(position, parent)
            else -> position == items.lastIndex
        }

        val shapeOverlay = when {
            isFirst && isLast -> R.style.ShapeAppearance_Material3_Corner_GroupSingle
            isFirst -> R.style.ShapeAppearance_Material3_Corner_GroupTop
            isLast -> R.style.ShapeAppearance_Material3_Corner_GroupBottom
            else -> R.style.ShapeAppearance_Material3_Corner_GroupMiddle
        }
        card.shapeAppearanceModel = ShapeAppearanceModel.builder(activity, shapeOverlay, 0).build()
        card.enableExpressiveCardShapeMorph()

        (card.layoutParams as? ViewGroup.MarginLayoutParams)?.let { params ->
            params.bottomMargin = (if (isLast) 8 else 3).dp
            card.layoutParams = params
        }
    }

    private fun findOpenParent(position: Int): ExpandableItemModel<*>? {
        val itemLevel = (items[position] as? ExpandableItemModel<*>)?.level ?: 3
        for (index in position - 1 downTo 0) {
            val candidate = items[index] as? ExpandableItemModel<*> ?: continue
            if (candidate.level < itemLevel) {
                return candidate.takeIf { it.state == STATE_OPENED }
            }
        }
        return null
    }

    private fun hasVisibleChild(position: Int, parent: ExpandableItemModel<*>): Boolean {
        val next = items.getOrNull(position + 1) ?: return false
        return (next as? ExpandableItemModel<*>)?.level?.let { it > parent.level } ?: true
    }

    private fun hasVisibleChildAfter(position: Int, parent: ExpandableItemModel<*>): Boolean {
        val next = items.getOrNull(position + 1) ?: return false
        return (next as? ExpandableItemModel<*>)?.level?.let { it > parent.level } ?: true
    }

    override fun getItemCount() = items.size
}
