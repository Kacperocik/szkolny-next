/*
 * Copyright (c) Kuba Szczodrzyński 2020-5-4.
 */

package pl.szczodrzynski.edziennik.ui.attendance

import android.content.res.Configuration
import android.graphics.Color
import android.os.Bundle
import android.view.animation.AccelerateDecelerateInterpolator
import android.view.animation.Animation
import android.view.animation.Transformation
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.graphics.ColorUtils
import androidx.core.view.isInvisible
import androidx.core.view.isVisible
import androidx.lifecycle.Observer
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.appbar.AppBarLayout
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.szczodrzynski.edziennik.App
import pl.szczodrzynski.edziennik.MainActivity
import pl.szczodrzynski.edziennik.R
import pl.szczodrzynski.edziennik.data.db.entity.Attendance
import pl.szczodrzynski.edziennik.data.db.full.AttendanceFull
import pl.szczodrzynski.edziennik.databinding.AttendanceSummaryFragmentBinding
import pl.szczodrzynski.edziennik.ext.consumeLongArg
import pl.szczodrzynski.edziennik.ext.dp
import pl.szczodrzynski.edziennik.ext.isNotNullNorEmpty
import pl.szczodrzynski.edziennik.ui.attendance.AttendanceFragment.Companion.VIEW_SUMMARY
import pl.szczodrzynski.edziennik.ui.attendance.models.AttendanceSubject
import pl.szczodrzynski.edziennik.ui.base.ItemHighlighter
import pl.szczodrzynski.edziennik.ui.base.fragment.BaseFragment
import pl.szczodrzynski.edziennik.utils.models.Date
import java.text.DecimalFormat

class AttendanceSummaryFragment : BaseFragment<AttendanceSummaryFragmentBinding, MainActivity>(
    inflater = AttendanceSummaryFragmentBinding::inflate,
) {
    companion object {
        private var periodSelection = 0
    }

    override fun getScrollingView() = b.scrollView

    override fun onResume() {
        super.onResume()
        appBars += b.appBarLayout
    }

    private val manager
        get() = app.attendanceManager
    private var expandSubjectId = 0L
    private var highlightAttendanceId: Long? = null
    private val itemHighlighter = ItemHighlighter()
    private var attendance = listOf<AttendanceFull>()

    override suspend fun onViewReady(savedInstanceState: Bundle?) {
        updateRangeFilterScrollBehavior()
        b.appBarLayout.addOnOffsetChangedListener { _, verticalOffset ->
            isScrolled = verticalOffset != 0 || b.scrollView.canScrollVertically(-1)
        }
        expandSubjectId = arguments.consumeLongArg("attendanceSubjectId") ?: 0L
        highlightAttendanceId = arguments.consumeLongArg("attendanceId")

        val adapter = AttendanceAdapter(activity, VIEW_SUMMARY)
        adapter.observeSeen(viewLifecycleOwner, App.profileId)
        var firstRun = true

        app.db.attendanceDao().getAll(App.profileId).observe(viewLifecycleOwner, Observer { items -> this@AttendanceSummaryFragment.launch {
            if (!isAdded) return@launch

            items.forEach {
                it.filterNotes()
            }

            // load & configure the adapter
            attendance = items
            if (firstRun && highlightAttendanceId != null && periodSelection != 0) {
                val target = items.firstOrNull { it.id == highlightAttendanceId }
                if (target != null && target.semester != periodSelection) {
                    periodSelection = 0
                    b.toggleGroup.check(R.id.allYear)
                }
            }
            adapter.items = withContext(Dispatchers.Default) { processAttendance() }
            if (adapter.items.isNotNullNorEmpty() && b.list.adapter == null) {
                b.list.adapter = adapter
                b.list.apply {
                    setHasFixedSize(false)
                    layoutManager = LinearLayoutManager(context)
                    isNestedScrollingEnabled = false
                }
            }

            val highlightTargetPos = if (firstRun) {
                firstRun = false
                expandSubjectAndFindHighlightPos(adapter)
            } else {
                -1
            }
            adapter.notifyDataSetChanged()

            // show/hide relevant views
            b.progressBar.isVisible = false
            if (adapter.items.isEmpty()) {
                b.statsLayout.isVisible = false
                b.list.isVisible = false
                b.noData.isVisible = true
            } else {
                b.statsLayout.isVisible = true
                b.list.isVisible = true
                b.noData.isVisible = false
                if (highlightTargetPos >= 0) {
                    itemHighlighter.scrollAndHighlight(
                        recyclerView = b.list,
                        position = highlightTargetPos,
                        scrollContainer = b.scrollView,
                    )
                }
            }
        }})

        adapter.onAttendanceClick = {
            AttendanceDetailsDialog(activity, it).show()
        }

        b.toggleGroup.check(when (periodSelection) {
            0 -> R.id.allYear
            1 -> R.id.semester1
            2 -> R.id.semester2
            else -> R.id.allYear
        })
        b.toggleGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked)
                return@addOnButtonCheckedListener
            periodSelection = when (checkedId) {
                R.id.allYear -> 0
                R.id.semester1 -> 1
                R.id.semester2 -> 2
                else -> 0
            }
            this@AttendanceSummaryFragment.launch {
                adapter.items = withContext(Dispatchers.Default) { processAttendance() }
                if (adapter.items.isNullOrEmpty()) {
                    b.statsLayout.isVisible = false
                    b.list.isVisible = false
                    b.noData.isVisible = true
                } else {
                    b.statsLayout.isVisible = true
                    b.list.isVisible = true
                    b.noData.isVisible = false
                }
                adapter.notifyDataSetChanged()
            }
        }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateRangeFilterScrollBehavior()
    }

    private fun updateRangeFilterScrollBehavior() {
        val isSpaceLimited = resources.configuration.screenHeightDp < 520
        val params = b.toggleGroup.layoutParams as? AppBarLayout.LayoutParams ?: return
        val flags = if (isSpaceLimited) {
            AppBarLayout.LayoutParams.SCROLL_FLAG_SCROLL or
                    AppBarLayout.LayoutParams.SCROLL_FLAG_ENTER_ALWAYS or
                    AppBarLayout.LayoutParams.SCROLL_FLAG_SNAP
        } else {
            0
        }
        if (params.scrollFlags != flags) {
            params.scrollFlags = flags
            b.toggleGroup.layoutParams = params
            if (!isSpaceLimited) {
                b.appBarLayout.setExpanded(true, false)
            }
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

    private fun expandSubjectAndFindHighlightPos(adapter: AttendanceAdapter): Int {
        val targetAttendanceId = highlightAttendanceId
        val targetSubjectId = expandSubjectId
        expandSubjectId = 0L
        highlightAttendanceId = null
        if (targetAttendanceId == null && targetSubjectId == 0L)
            return -1

        val subjectModel = adapter.items.filterIsInstance<AttendanceSubject>().firstOrNull { subject ->
            (targetAttendanceId != null && subject.items.any { it.id == targetAttendanceId }) ||
                (targetSubjectId != 0L && subject.subjectId == targetSubjectId)
        } ?: return -1

        if (subjectModel.state == AttendanceAdapter.STATE_CLOSED) {
            adapter.expandModel(
                model = subjectModel,
                view = null,
                notifyAdapter = false,
            )
        }

        if (targetAttendanceId != null) {
            val attendancePos = adapter.items.indexOfFirst {
                it is AttendanceFull && it.id == targetAttendanceId
            }
            if (attendancePos >= 0) return attendancePos
        }

        return adapter.items.indexOf(subjectModel)
    }

    private fun processAttendance(): MutableList<Any> {
        val attendance = when (periodSelection) {
            0 -> attendance
            1 -> attendance.filter { it.semester == 1 }
            2 -> attendance.filter { it.semester == 2 }
            else -> attendance
        }

        if (attendance.isEmpty())
            return mutableListOf()

        val items = attendance
                .groupBy { it.subjectId }
                .map { AttendanceSubject(
                        subjectId = it.key,
                        subjectName = it.value.firstOrNull()?.subjectLongName ?: "",
                        items = it.value.toMutableList()
                ) }
                .sortedBy { it.subjectName.lowercase() }

        var totalCountSum = 0
        var presenceCountSum = 0

        items.forEach { subject ->
            subject.typeCountMap = subject.items
                    .groupBy { it.typeObject }
                    .map { it.key to it.value.size }
                    .sortedBy { it.first }
                    .toMap()

            val totalCount = subject.typeCountMap.entries.sumOf {
                if (!it.key.isCounted || it.key.baseType == Attendance.TYPE_UNKNOWN)
                    0
                else it.value
            }
            val presenceCount = subject.typeCountMap.entries.sumOf {
                when (it.key.baseType) {
                    Attendance.TYPE_PRESENT,
                    Attendance.TYPE_PRESENT_CUSTOM,
                    Attendance.TYPE_BELATED,
                    Attendance.TYPE_BELATED_EXCUSED,
                    Attendance.TYPE_RELEASED -> if (it.key.isCounted) it.value else 0
                    else -> 0
                }
            }
            totalCountSum += totalCount
            presenceCountSum += presenceCount

            subject.percentage = if (totalCount == 0)
                0f
            else
                presenceCount.toFloat() / totalCount.toFloat() * 100f

            if (!false /* showPresenceInSubject */)
                subject.items.removeAll { it.baseType == Attendance.TYPE_PRESENT }
        }

        val typeCountMap = attendance
                .groupBy { it.typeObject }
                .map { it.key to it.value.size }
                .sortedBy { it.first }
                .toMap()

        val percentage = if (totalCountSum == 0)
            0f
        else
            presenceCountSum.toFloat() / totalCountSum.toFloat() * 100f

        launch {
            b.attendanceBar.setAttendanceData(typeCountMap.map { manager.getAttendanceColor(it.key) to it.value })
            b.attendanceBar.isInvisible = typeCountMap.isEmpty()

            b.previewContainer.removeAllViews()
            //val sum = typeCountMap.entries.sumBy { it.value }.toFloat()
            typeCountMap.forEach { (type, count) ->
                val layout = LinearLayout(activity)
                val attendanceObject = Attendance(
                        profileId = 0,
                        id = 0,
                        baseType = type.baseType,
                        typeName = "",
                        typeShort = type.typeShort,
                        typeSymbol = type.typeSymbol,
                        typeColor = type.typeColor,
                        date = Date(0, 0, 0),
                        startTime = null,
                        semester = 0,
                        teacherId = 0,
                        subjectId = 0,
                        addedDate = 0
                )
                layout.addView(AttendanceView(activity, attendanceObject, manager))
                layout.addView(TextView(activity).also {
                    //it.setText(R.string.attendance_percentage_format, count/sum*100f)
                    it.text = count.toString()
                    it.setPadding(0, 0, 5.dp, 0)
                })
                layout.setPadding(0, 8.dp, 0, 8.dp)
                b.previewContainer.addView(layout)
            }

            if (percentage == 0f) {
                b.percentage.isInvisible = true
                b.percentageCircle.isInvisible = true
                b.percentageText.isInvisible = true
            }
            else {
                b.percentage.isVisible = true
                b.percentageCircle.isVisible = true
                b.percentageText.isVisible = true

                val df = DecimalFormat("0.##")
                b.percentageText.text = "${df.format(percentage)}%"
                b.percentageCircle.max = 100
                animatePercentageIndicator(percentage.toInt())
            }
        }

        return items.toMutableList()
    }

    private fun animatePercentageIndicator(targetProgress: Int) {
        val startingProgress = b.percentageCircle.progress
        val progressChange = targetProgress - startingProgress

        val a: Animation = object : Animation() {
            override fun applyTransformation(interpolatedTime: Float, t: Transformation) {
                val progress = (startingProgress + (progressChange * interpolatedTime)).toInt()
                val color = ColorUtils.blendARGB(Color.RED, Color.GREEN, progress.toFloat() / 100.0f)
                b.percentageCircle.setIndicatorColor(color)
                b.percentageCircle.progress = progress
            }

            override fun willChangeBounds(): Boolean {
                return false
            }
        }
        a.duration = 1300
        a.interpolator = AccelerateDecelerateInterpolator()
        b.percentageCircle.startAnimation(a)
    }
}
