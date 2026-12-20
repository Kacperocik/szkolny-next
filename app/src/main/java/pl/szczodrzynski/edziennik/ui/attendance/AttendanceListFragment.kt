/*
 * Copyright (c) Kuba Szczodrzyński 2020-4-30.
 */

package pl.szczodrzynski.edziennik.ui.attendance

import android.os.Bundle
import androidx.core.view.isVisible
import androidx.lifecycle.Observer
import androidx.recyclerview.widget.LinearLayoutManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.szczodrzynski.edziennik.App
import pl.szczodrzynski.edziennik.MainActivity
import pl.szczodrzynski.edziennik.R
import pl.szczodrzynski.edziennik.data.db.entity.Attendance
import pl.szczodrzynski.edziennik.data.db.full.AttendanceFull
import pl.szczodrzynski.edziennik.databinding.AttendanceListFragmentBinding
import pl.szczodrzynski.edziennik.ext.consumeLongArg
import pl.szczodrzynski.edziennik.ext.isNotNullNorEmpty
import pl.szczodrzynski.edziennik.ui.attendance.models.AttendanceDayRange
import pl.szczodrzynski.edziennik.ui.attendance.models.AttendanceMonth
import pl.szczodrzynski.edziennik.ui.attendance.models.AttendanceTypeGroup
import pl.szczodrzynski.edziennik.ui.base.ItemHighlighter
import pl.szczodrzynski.edziennik.ui.base.fragment.BaseFragment
import pl.szczodrzynski.edziennik.ui.grades.models.ExpandableItemModel
import pl.szczodrzynski.edziennik.utils.models.Date

class AttendanceListFragment : BaseFragment<AttendanceListFragmentBinding, MainActivity>(
    inflater = AttendanceListFragmentBinding::inflate,
) {

    override fun getScrollingView() = b.list

    private var viewType = AttendanceFragment.VIEW_DAYS
    private var highlightAttendanceId: Long? = null
    private val itemHighlighter = ItemHighlighter()

    override suspend fun onViewReady(savedInstanceState: Bundle?) {
        viewType = arguments?.getInt("viewType") ?: AttendanceFragment.VIEW_DAYS
        highlightAttendanceId = arguments.consumeLongArg("attendanceId")
        arguments?.remove("attendanceSubjectId")

        val adapter = AttendanceAdapter(activity, viewType)
        adapter.observeSeen(viewLifecycleOwner, App.profileId)
        var firstRun = true

        app.db.attendanceDao().getAll(App.profileId).observe(viewLifecycleOwner, Observer { items -> this@AttendanceListFragment.launch {
            if (!isAdded) return@launch

            items.forEach {
                it.filterNotes()
            }

            // load & configure the adapter
            adapter.items = withContext(Dispatchers.Default) { processAttendance(items) }
            if (adapter.items.isNotNullNorEmpty() && b.list.adapter == null) {
                b.list.adapter = adapter
                b.list.apply {
                    setHasFixedSize(true)
                    layoutManager = LinearLayoutManager(context)
                }
            }

            val highlightTargetPos = if (firstRun) {
                firstRun = false
                expandContainerAndFindHighlightPos(adapter)
            } else {
                -1
            }
            adapter.notifyDataSetChanged()

            // show/hide relevant views
            b.progressBar.isVisible = false
            b.noData.setText(
                if (items.isEmpty()) R.string.attendances_no_data
                else R.string.attendances_only_present
            )
            if (adapter.items.isEmpty()) {
                b.list.isVisible = false
                b.noData.isVisible = true
            } else {
                b.list.isVisible = true
                b.noData.isVisible = false
                if (highlightTargetPos >= 0) {
                    itemHighlighter.scrollAndHighlight(b.list, highlightTargetPos)
                }
            }
        }})

        adapter.onAttendanceClick = {
            AttendanceDetailsDialog(activity, it).show()
        }
    }

    override fun onPause() {
        super.onPause()
        itemHighlighter.clear()
    }

    override fun onDestroyView() {
        itemHighlighter.clear()
        super.onDestroyView()
    }

    private fun expandContainerAndFindHighlightPos(adapter: AttendanceAdapter): Int {
        val targetAttendanceId = highlightAttendanceId ?: return -1
        highlightAttendanceId = null

        val directPos = adapter.items.indexOfFirst {
            it is AttendanceFull && it.id == targetAttendanceId
        }
        if (directPos >= 0) return directPos

        val container = adapter.items.filterIsInstance<ExpandableItemModel<*>>().firstOrNull { model ->
            model.items.any { it is AttendanceFull && it.id == targetAttendanceId }
        } ?: return -1

        if (container.state == AttendanceAdapter.STATE_CLOSED) {
            adapter.expandModel(
                model = container,
                view = null,
                notifyAdapter = false,
            )
        }

        val expandedPos = adapter.items.indexOfFirst {
            it is AttendanceFull && it.id == targetAttendanceId
        }
        return if (expandedPos >= 0) expandedPos else adapter.items.indexOf(container)
    }

    @Suppress("SuspendFunctionOnCoroutineScope")
    private fun processAttendance(attendance: List<AttendanceFull>): MutableList<Any> {
        if (attendance.isEmpty())
            return mutableListOf()

        val groupConsecutiveDays = app.profile.config.attendance.groupConsecutiveDays
        val showPresenceInMonth = app.profile.config.attendance.showPresenceInMonth

        if (viewType == AttendanceFragment.VIEW_DAYS) {
            val items = attendance
                    .filter { it.baseType != Attendance.TYPE_PRESENT }
                    .groupBy { it.date }
                    .map { AttendanceDayRange(
                            rangeStart = it.key,
                            rangeEnd = null,
                            items = it.value.toMutableList()
                    ) }
                    .toMutableList()

            if (groupConsecutiveDays) {
                items.sortByDescending { it.rangeStart }
                val iterator = items.listIterator()

                if (!iterator.hasNext())
                    return items.toMutableList()
                var element = iterator.next()
                while (iterator.hasNext()) {
                    var nextElement = iterator.next()
                    while (Date.diffDays(element.rangeStart, nextElement.rangeStart) <= 1 && iterator.hasNext()) {
                        if (element.rangeEnd == null)
                            element.rangeEnd = element.rangeStart

                        element.items.addAll(nextElement.items)
                        element.rangeStart = nextElement.rangeStart
                        iterator.remove()
                        nextElement = iterator.next()
                    }
                    element = nextElement
                }
            }

            return items.toMutableList()
        }
        else if (viewType == AttendanceFragment.VIEW_MONTHS) {
            val items = attendance
                    .groupBy { it.date.year to it.date.month }
                    .map { AttendanceMonth(
                            year = it.key.first,
                            month = it.key.second,
                            items = it.value.toMutableList()
                    ) }

            items.forEach { month ->
                month.typeCountMap = month.items
                        .groupBy { it.typeObject }
                        .map { it.key to it.value.size }
                        .sortedBy { it.first }
                        .toMap()

                val totalCount = month.typeCountMap.entries.sumOf {
                    if (!it.key.isCounted || it.key.baseType == Attendance.TYPE_UNKNOWN)
                        0
                    else it.value
                }
                val presenceCount = month.typeCountMap.entries.sumOf {
                    when (it.key.baseType) {
                        Attendance.TYPE_PRESENT,
                            Attendance.TYPE_PRESENT_CUSTOM,
                            Attendance.TYPE_BELATED,
                            Attendance.TYPE_BELATED_EXCUSED,
                            Attendance.TYPE_RELEASED -> if (it.key.isCounted) it.value else 0
                        else -> 0
                    }
                }

                month.percentage = if (totalCount == 0)
                    0f
                else
                    presenceCount.toFloat() / totalCount.toFloat() * 100f

                if (!showPresenceInMonth)
                    month.items.removeAll { it.baseType == Attendance.TYPE_PRESENT }
            }

            return items.toMutableList()
        }
        else if (viewType == AttendanceFragment.VIEW_TYPES) {
            val items = attendance
                    .groupBy { it.typeObject }
                    .map { AttendanceTypeGroup(
                            type = it.key,
                            items = it.value.toMutableList()
                    ) }
                    .sortedBy { it.items.size }

            items.forEach { type ->
                type.percentage = if (attendance.isEmpty())
                    0f
                else
                    type.items.size.toFloat() / attendance.size.toFloat() * 100f

                type.semesterCount = type.items.count { it.semester == app.profile.currentSemester }
            }

            return items.toMutableList()
        }
        return attendance.filter { it.baseType != Attendance.TYPE_PRESENT }.toMutableList()
    }
}
