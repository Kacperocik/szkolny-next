/*
 * Copyright (c) Kuba Szczodrzyński 2020-3-4.
 */

package pl.szczodrzynski.edziennik.ui.grades

import android.os.Bundle
import androidx.core.view.isVisible
import androidx.lifecycle.Observer
import androidx.lifecycle.distinctUntilChanged
import androidx.recyclerview.widget.LinearLayoutManager
import com.mikepenz.iconics.typeface.library.community.material.CommunityMaterial
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import pl.szczodrzynski.edziennik.App
import pl.szczodrzynski.edziennik.MainActivity
import pl.szczodrzynski.edziennik.R
import pl.szczodrzynski.edziennik.core.manager.GradesManager
import pl.szczodrzynski.edziennik.data.db.entity.Grade
import pl.szczodrzynski.edziennik.data.db.entity.Grade.Companion.TYPE_NO_GRADE
import pl.szczodrzynski.edziennik.data.db.full.GradeFull
import pl.szczodrzynski.edziennik.data.enums.FeatureType
import pl.szczodrzynski.edziennik.data.enums.MetadataType
import pl.szczodrzynski.edziennik.ext.getStudentData
import pl.szczodrzynski.edziennik.databinding.GradesListFragmentBinding
import pl.szczodrzynski.edziennik.ext.consumeLongArg
import pl.szczodrzynski.edziennik.ext.isNotNullNorEmpty
import pl.szczodrzynski.edziennik.ui.base.ItemHighlighter
import pl.szczodrzynski.edziennik.ui.base.fragment.BaseFragment
import pl.szczodrzynski.edziennik.ui.dialogs.settings.GradesConfigDialog
import pl.szczodrzynski.edziennik.ui.grades.models.GradesAverages
import pl.szczodrzynski.edziennik.ui.grades.models.GradesEmpty
import pl.szczodrzynski.edziennik.ui.grades.models.GradesSemester
import pl.szczodrzynski.edziennik.ui.grades.models.GradesSimulatorToggle
import pl.szczodrzynski.edziennik.ui.grades.models.GradesStats
import pl.szczodrzynski.edziennik.ui.grades.models.GradesSubject
import pl.szczodrzynski.edziennik.utils.TextInputDropDown
import pl.szczodrzynski.edziennik.core.manager.GradesManager.Companion.UNIVERSITY_AVERAGE_MODE_ECTS
import pl.szczodrzynski.edziennik.core.manager.GradesManager.Companion.UNIVERSITY_AVERAGE_MODE_SIMPLE
import pl.szczodrzynski.navlib.bottomsheet.items.BottomSheetPrimaryItem
import kotlin.math.max

class GradesListFragment : BaseFragment<GradesListFragmentBinding, MainActivity>(
    inflater = GradesListFragmentBinding::inflate,
) {

    override fun getScrollingView() = b.list
    override fun getMarkAsReadType() = MetadataType.GRADE
    override fun getSyncParams() = FeatureType.GRADES to null
    override fun getBottomSheetItems() = listOf(
        BottomSheetPrimaryItem(true)
            .withTitle(R.string.menu_grades_config)
            .withIcon(CommunityMaterial.Icon.cmd_cog_outline)
            .withOnClickListener {
                activity.bottomSheet.close()
                GradesConfigDialog(activity, true).show()
            },
        BottomSheetPrimaryItem(true)
            .withId(ITEM_ID_SIMULATOR)
            .withTitle(if (gradesAdapter?.simulatorMode == true) R.string.grades_simulator_exit else R.string.menu_grades_editor)
            .withIcon(CommunityMaterial.Icon.cmd_calculator)
            .withOnClickListener {
                activity.bottomSheet.close()
                gradesAdapter?.let { setSimulatorMode(it, !it.simulatorMode) }
            },
    )

    companion object {
        private const val ITEM_ID_SIMULATOR = 1
    }

    private val manager
        get() = app.gradesManager
    private val dontCountEnabled
        get() = manager.dontCountEnabled
    private val dontCountGrades
        get() = manager.dontCountGrades
    private var expandSubjectId = 0L
    private var highlightGradeId: Long? = null
    private val itemHighlighter = ItemHighlighter()
    private var lastGrades: List<GradeFull> = emptyList()
    private var gradesAdapter: GradesAdapter? = null

    override suspend fun onViewReady(savedInstanceState: Bundle?) {
        expandSubjectId = arguments.consumeLongArg("gradesSubjectId") ?: 0L
        highlightGradeId = arguments.consumeLongArg("gradeId")

        val adapter = GradesAdapter(activity).also { gradesAdapter = it }
        var firstRun = true

        val seenGrades = app.db.metadataDao().getSeenIds(App.profileId, MetadataType.GRADE).distinctUntilChanged()
        seenGrades.observe(viewLifecycleOwner) { ids ->
            val seenIds = ids.toHashSet()
            adapter.applySeenGrades(seenIds)
            lastGrades.forEach { grade -> if (grade.id in seenIds) grade.seen = true }
        }

        app.db.gradeDao().getAllOrderBy(App.profileId, app.gradesManager.getOrderByString()).observe(viewLifecycleOwner, Observer { grades -> this@GradesListFragment.launch {
            if (!isAdded) return@launch

            grades.forEach {
                it.filterNotes()
            }

            val items = when {
                app.profile.config.grades.hideSticksFromOld && App.devMode -> grades.filter { it.value != 1.0f }
                else -> grades
            }

            if (manager.isUniversity) {
                val termIds = grades.map { it.comment }.toSet().toMutableList()
                val termNames: MutableMap<String, String> = mutableMapOf()
                // deserialize to a map of termId to (orderKey, termName)
                val terms = app.profile.getStudentData("termNames", null)
                    ?.let { app.gson.fromJson(it, termNames::class.java) }
                    ?.mapValues { (_, value) -> value.split('$', limit = 2) }
                    ?.mapValues { (_, value) -> Pair(value[0].toIntOrNull() ?: 0, value[1]) }
                    ?: mapOf()
                // sort by order key
                termIds.sortByDescending { termId -> terms[termId]?.first ?: 0 }
                // populate the dropdown
                b.semesterLayout.isVisible = true
                b.semesterDropdown.items = termIds.mapIndexed { id, termId ->
                    TextInputDropDown.Item(
                        id.toLong(),
                        terms[termId]?.second ?: termId ?: "-",
                        tag = termId,
                    )
                }.toMutableList()
                b.semesterDropdown.select(index = 0)
                b.semesterDropdown.setOnChangeListener { item ->
                    b.semesterDropdown.select(item)
                    adapter.items = processGrades(items)
                    adapter.notifyDataSetChanged()
                    return@setOnChangeListener true
                }
            }

            // load & configure the adapter
            lastGrades = items
            if (adapter.simulatorMode) {
                // Preserve in-progress simulator edits instead of rebuilding the list.
                b.progressBar.isVisible = false
                return@launch
            }
            adapter.items = withContext(Dispatchers.Default) { processGrades(items) }
            adapter.applySeenGrades(seenGrades.value.orEmpty().toHashSet())
            if (items.isNotNullNorEmpty() && b.list.adapter == null) {
                b.list.adapter = adapter
                b.list.apply {
                    setHasFixedSize(true)
                    layoutManager = LinearLayoutManager(context)
                }
            }

            val highlightTargetPos = if (firstRun) {
                firstRun = false
                expandSubjectAndFindHighlightPos(adapter, items)
            } else {
                -1
            }
            adapter.notifyDataSetChanged()

            // show/hide relevant views
            b.progressBar.isVisible = false
            if (items.isNullOrEmpty()) {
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

        adapter.onGradeClick = {
            GradeDetailsDialog(activity, it).show()
        }

        adapter.onSimulatorToggle = { enabled ->
            setSimulatorMode(adapter, enabled)
        }
    }

    private fun setSimulatorMode(adapter: GradesAdapter, enabled: Boolean) {
        if (enabled) {
            val stats = adapter.items.firstOrNull { it is GradesStats } as? GradesStats ?: return
            adapter.simSnapshot = GradesAdapter.SimulatorSnapshot(
                sem1 = GradesAdapter.SimulatorStatSnapshot(stats.normalSem1, stats.normalSem1Proposed, stats.normalSem1Final, stats.sem1NotAllFinal),
                sem2 = GradesAdapter.SimulatorStatSnapshot(stats.normalSem2, stats.normalSem2Proposed, stats.normalSem2Final, stats.sem2NotAllFinal),
                yearly = GradesAdapter.SimulatorStatSnapshot(stats.normalYearly, stats.normalYearlyProposed, stats.normalYearlyFinal, stats.yearlyNotAllFinal)
            )
            adapter.simulatorMode = true
            adapter.snapshotSimulatorGrades()
            adapter.snapshotSimulatorAverages()
            ensureSimulatorSemesters(adapter)
            b.simulatorBorder.isVisible = true
            updateSimulatorBottomSheetItem(true)
            adapter.notifyDataSetChanged()
        } else {
            adapter.simulatorMode = false
            adapter.simSnapshot = null
            adapter.clearSimulatorSnapshots()
            b.simulatorBorder.isVisible = false
            updateSimulatorBottomSheetItem(false)
            adapter.restoreSimulatorGrades(lastGrades)
            this@GradesListFragment.launch {
                adapter.items = withContext(Dispatchers.Default) { processGrades(lastGrades) }
                adapter.notifyDataSetChanged()
            }
        }
    }

    private fun updateSimulatorBottomSheetItem(enabled: Boolean) {
        activity.bottomSheet.getItemById(ITEM_ID_SIMULATOR) { item ->
            (item as? BottomSheetPrimaryItem)?.withTitle(
                if (enabled) R.string.grades_simulator_exit else R.string.menu_grades_editor
            )
        }
    }

    /** Adds missing semester rows so grades can also be simulated in empty semesters. */
    private fun ensureSimulatorSemesters(adapter: GradesAdapter) {
        val subjects = adapter.items.filterIsInstance<GradesSubject>()
        for (subject in subjects) {
            if (subject.isUnknown)
                continue
            for (number in 1..2) {
                if (subject.semesters.any { it.number == number })
                    continue
                val semester = GradesSemester(subject.subjectId, number)
                subject.semesters.add(semester)
                subject.semesters.sortByDescending { it.number }
                insertSemesterRow(adapter, subject, semester)
            }
        }
    }

    private fun insertSemesterRow(adapter: GradesAdapter, subject: GradesSubject, semester: GradesSemester) {
        val subjectPos = adapter.items.indexOf(subject)
        if (subjectPos == -1 || subject.state != GradesAdapter.STATE_OPENED)
            return
        // Keep semester blocks in descending order when inserting the new row.
        var insertPos = subjectPos + 1
        var currentSem = Int.MAX_VALUE
        outer@ while (insertPos < adapter.items.size) {
            val blockSem = when (val item = adapter.items[insertPos]) {
                is GradesSemester -> {
                    if (item.subjectId != subject.subjectId)
                        break@outer
                    item.number
                }
                is GradeFull -> {
                    if (item.subjectId != subject.subjectId)
                        break@outer
                    item.semester
                }
                is GradesEmpty -> currentSem
                else -> break@outer
            }
            if (blockSem <= semester.number)
                break
            currentSem = blockSem
            insertPos++
        }
        adapter.items.add(insertPos, semester)
    }

    override fun onPause() {
        super.onPause()
        itemHighlighter.clear()
    }

    override fun onDestroyView() {
        itemHighlighter.clear()
        super.onDestroyView()
    }

    private fun expandSubjectAndFindHighlightPos(
        adapter: GradesAdapter,
        grades: List<GradeFull>,
    ): Int {
        val targetGradeId = highlightGradeId
        val targetGrade = targetGradeId?.let { id -> grades.firstOrNull { it.id == id } }
        val subjectIdToExpand = expandSubjectId.takeIf { it != 0L } ?: targetGrade?.subjectId ?: 0L
        expandSubjectId = 0L
        highlightGradeId = null
        if (subjectIdToExpand == 0L && targetGradeId == null)
            return -1

        val expandSubjectModel = adapter.items.firstOrNull {
            it is GradesSubject && it.subjectId == subjectIdToExpand
        } as? GradesSubject ?: return -1

        if (expandSubjectModel.state == GradesAdapter.STATE_CLOSED) {
            adapter.expandModel(
                model = expandSubjectModel,
                view = null,
                notifyAdapter = false,
            )
        }

        if (targetGradeId != null) {
            val targetSemester = expandSubjectModel.semesters.firstOrNull { semester ->
                semester.grades.any { it.id == targetGradeId } ||
                    semester.proposedGrade?.id == targetGradeId ||
                    semester.finalGrade?.id == targetGradeId
            }
            if (targetSemester != null && targetSemester.state == GradesAdapter.STATE_CLOSED) {
                adapter.expandModel(
                    model = targetSemester,
                    view = null,
                    notifyAdapter = false,
                )
            }

            val gradePos = adapter.items.indexOfFirst { it is GradeFull && it.id == targetGradeId }
            if (gradePos >= 0) return gradePos

            if (targetSemester != null) {
                val semesterPos = adapter.items.indexOf(targetSemester)
                if (semesterPos >= 0) return semesterPos
            }
        }

        return adapter.items.indexOf(expandSubjectModel)
    }

    @Suppress("SuspendFunctionOnCoroutineScope")
    private fun processGrades(grades: List<GradeFull>): MutableList<Any> {
        val items = mutableListOf<GradesSubject>()
        var unknownSubjectItem: GradesSubject? = null

        var subjectId = -1L
        var semesterNumber = 0
        var subject = GradesSubject(subjectId, "")
        var semester = GradesSemester(0, 1)
        val isUniversity = manager.isUniversity
        val filterTermId = b.semesterDropdown.selected?.tag

        val hideNoGrade = app.profile.config.grades.hideNoGrade
        val countEctsInProgress = app.profile.config.grades.countEctsInProgress
        val universityAverageMode = app.profile.config.grades.universityAverageMode

        // grades returned by the query are ordered
        // by the subject ID, so it's easier and probably
        // a bit faster to build all the models
        for (grade in grades) {
            if (isUniversity && filterTermId != null && grade.comment != filterTermId)
                continue

            if (hideNoGrade && grade.type == TYPE_NO_GRADE)
                continue

            /*if (grade.parentId != null && grade.parentId != -1L)
                continue // the grade is hidden as a new, improved one is available*/
            if (grade.subjectId != subjectId) {
                subjectId = grade.subjectId
                semesterNumber = 0

                subject = items.firstOrNull { it.subjectId == subjectId } ?: run {
                    if (grade.subjectLongName != null) {
                        return@run GradesSubject(grade.subjectId, grade.subjectLongName!!).also {
                            items += it
                            it.semester = 2
                        }
                    }
                    if (unknownSubjectItem == null) {
                        unknownSubjectItem = GradesSubject(-1, "unknown").also {
                            items += it
                            it.semester = 2
                            it.isUnknown = true
                        }
                    }
                    return@run unknownSubjectItem!!
                }
            }
            if (grade.semester != semesterNumber) {
                semesterNumber = grade.semester

                semester = subject.semesters.firstOrNull { it.number == semesterNumber }
                    ?: GradesSemester(subject.subjectId, grade.semester).also {
                        subject.semesters += it
                        it.hideEditor = subject.isUnknown
                    }
            }

            grade.showAsUnseen = !grade.seen
            if (!grade.seen) {
                if (grade.type == Grade.TYPE_YEAR_PROPOSED || grade.type == Grade.TYPE_YEAR_FINAL)
                    subject.hasUnseen = true // set an override flag
                else
                    semester.hasUnseen = true
            }

            if (subject.isUnknown) {
                // unknown subjects may have final grades (i.e. Mobidziennik)
                grade.type = Grade.TYPE_NORMAL
            }

            when (grade.type) {
                Grade.TYPE_SEMESTER1_PROPOSED,
                Grade.TYPE_SEMESTER2_PROPOSED -> semester.proposedGrade = grade
                Grade.TYPE_SEMESTER1_FINAL,
                Grade.TYPE_SEMESTER2_FINAL -> semester.finalGrade = grade
                Grade.TYPE_YEAR_PROPOSED -> subject.proposedGrade = grade
                Grade.TYPE_YEAR_FINAL -> subject.finalGrade = grade
                else -> {
                    semester.grades += grade
                    countGrade(grade, subject.averages)
                    countGrade(grade, semester.averages)
                }
            }

            subject.lastAddedDate = max(subject.lastAddedDate, grade.addedDate)
        }

        when (manager.orderBy) {
            GradesManager.ORDER_BY_DATE_DESC -> items.sortByDescending { it.lastAddedDate }
            GradesManager.ORDER_BY_DATE_ASC -> items.sortBy { it.lastAddedDate }
        }

        val stats = GradesStats()

        if (isUniversity) {
            val semesterSum = mutableListOf<Float>()
            val semesterCount = mutableListOf<Float>()
            val totalSum = mutableListOf<Float>()
            val totalCount = mutableListOf<Float>()
            val ectsPoints = mutableMapOf<Pair<Long, String?>, Float>()
            for (grade in grades) {
                val pointsPair = grade.subjectId to grade.comment
                if (grade.type == TYPE_NO_GRADE && !countEctsInProgress)
                    // reset points if there's an exam that isn't passed yet
                    ectsPoints[pointsPair] = 0.0f

                if (grade.value == 0.0f || grade.weight == 0.0f)
                    continue
                if (universityAverageMode == UNIVERSITY_AVERAGE_MODE_ECTS)
                    totalSum.add(grade.value * grade.weight)
                else
                    totalSum.add(grade.value)
                totalCount.add(grade.weight)

                if (grade.value < 3.0)
                    // exam not passed, reset points for this subject
                    ectsPoints[pointsPair] = 0.0f
                else if (pointsPair !in ectsPoints)
                    // no points for this subject, simply assign
                    ectsPoints[pointsPair] = grade.weight

                if (filterTermId != null && grade.comment != filterTermId)
                    continue

                if (universityAverageMode == UNIVERSITY_AVERAGE_MODE_ECTS)
                    semesterSum.add(grade.value * grade.weight)
                else
                    semesterSum.add(grade.value)
                semesterCount.add(grade.weight)
            }
            when (universityAverageMode) {
                UNIVERSITY_AVERAGE_MODE_SIMPLE -> {
                    stats.universitySem = semesterSum.sum() / semesterCount.size
                    stats.universityTotal = totalSum.sum() / totalCount.size
                }
                UNIVERSITY_AVERAGE_MODE_ECTS -> {
                    stats.universitySem = semesterSum.sum() / semesterCount.sum()
                    stats.universityTotal = totalSum.sum() / totalCount.sum()
                }
            }
            stats.universityEcts = ectsPoints.values.sum()
            return (items + stats).toMutableList()
        }

        manager.computeGradesStats(items, stats)

        return (items + GradesSimulatorToggle + stats).toMutableList()
    }

    private fun countGrade(grade: Grade, averages: GradesAverages) {
        val value = manager.getGradeValue(grade)
        val weight = manager.getGradeWeight(dontCountEnabled, dontCountGrades, grade)
        when (grade.type) {
            Grade.TYPE_NORMAL -> {
                if (grade.value > 0f) {
                    // count to the arithmetic average
                    // only if value more than 0
                    // to exclude "+", "-", "np" etc.
                    averages.normalSum += value
                    averages.normalCount++
                }
                averages.normalWeightedSum += value * weight
                averages.normalWeightedCount += weight
            }
            Grade.TYPE_POINT_AVG -> {
                averages.pointAvgSum += grade.value
                averages.pointAvgMax += grade.valueMax ?: value
            }
            Grade.TYPE_POINT_SUM -> {
                averages.pointSum += grade.value
            }
        }
    }
}
