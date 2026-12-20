package pl.szczodrzynski.edziennik.ui.behaviour

import android.os.Bundle
import android.view.View
import androidx.lifecycle.distinctUntilChanged
import androidx.recyclerview.widget.LinearLayoutManager
import com.google.android.material.color.MaterialColors
import pl.szczodrzynski.edziennik.App
import pl.szczodrzynski.edziennik.App.Companion.profileId
import pl.szczodrzynski.edziennik.MainActivity
import pl.szczodrzynski.edziennik.R
import pl.szczodrzynski.edziennik.data.db.entity.Notice
import pl.szczodrzynski.edziennik.data.db.full.NoticeFull
import pl.szczodrzynski.edziennik.data.enums.FeatureType
import pl.szczodrzynski.edziennik.data.enums.MetadataType
import pl.szczodrzynski.edziennik.databinding.FragmentBehaviourBinding
import pl.szczodrzynski.edziennik.ext.consumeLongArg
import pl.szczodrzynski.edziennik.ext.resolveAttr
import pl.szczodrzynski.edziennik.ext.resolveColor
import pl.szczodrzynski.edziennik.ui.base.ItemHighlighter
import pl.szczodrzynski.edziennik.ui.base.fragment.BaseFragment
import java.util.Locale

class BehaviourFragment : BaseFragment<FragmentBehaviourBinding, MainActivity>(
    inflater = FragmentBehaviourBinding::inflate,
) {

    override fun getScrollingView() = b.noticesView
    override fun getMarkAsReadType() = MetadataType.NOTICE
    override fun getSyncParams() = FeatureType.BEHAVIOUR to null

    private var displayMode = MODE_YEAR
    private var noticeList: List<NoticeFull>? = null
    private val itemHighlighter = ItemHighlighter()
    private var pendingHighlightNoticeId: Long? = null

    override suspend fun onViewReady(savedInstanceState: Bundle?) {
        pendingHighlightNoticeId = arguments.consumeLongArg("noticeId")
        b.toggleGroup.check(when (displayMode) {
            0 -> R.id.allYear
            1 -> R.id.semester1
            2 -> R.id.semester2
            else -> R.id.allYear
        })
        b.toggleGroup.addOnButtonCheckedListener { _, checkedId, isChecked ->
            if (!isChecked)
                return@addOnButtonCheckedListener
            displayMode = when (checkedId) {
                R.id.allYear -> 0
                R.id.semester1 -> 1
                R.id.semester2 -> 2
                else -> 0
            }
            updateList()
        }
        /*b.refreshLayout.setOnRefreshListener(() -> {
            activity.syncCurrentFeature(MainActivity.DRAWER_ITEM_BEHAVIOUR, b.refreshLayout);
        });*/
        val linearLayoutManager = LinearLayoutManager(context)
        b.noticesView.setHasFixedSize(true)
        b.noticesView.layoutManager = linearLayoutManager
        val seenNotices = app.db.metadataDao().getSeenIds(profileId, MetadataType.NOTICE).distinctUntilChanged()
        seenNotices.observe(viewLifecycleOwner) { ids ->
            val seenIds = ids.toHashSet()
            noticeList.orEmpty().forEach { if (it.id in seenIds) it.seen = true }
            b.noticesView.adapter?.notifyDataSetChanged()
        }

        App.db.noticeDao().getAll(profileId).observe(viewLifecycleOwner) { notices: List<NoticeFull>? ->
            if (!isAdded) return@observe
            if (notices == null) {
                b.noticesView.visibility = View.GONE
                b.noticesNoData.visibility = View.VISIBLE
                return@observe
            }
            val seenIds = seenNotices.value.orEmpty().toHashSet()
            notices.forEach { if (it.id in seenIds) it.seen = true }
            noticeList = notices
            updateList()
        }
    }

    private fun updateList() {
        val allNotices = noticeList ?: return
        val highlightId = pendingHighlightNoticeId
        if (highlightId != null && displayMode != MODE_YEAR) {
            val targetNotice = allNotices.firstOrNull { it.id == highlightId }
            if (targetNotice != null && targetNotice.semester != displayMode) {
                displayMode = MODE_YEAR
                if (b.toggleGroup.checkedButtonId != R.id.allYear) {
                    b.toggleGroup.check(R.id.allYear)
                    return
                }
            }
        }

        var praisesCount = 0
        var warningsCount = 0
        var otherCount = 0
        val filteredList: MutableList<NoticeFull> = ArrayList()
        for (notice in allNotices) {
            if (displayMode != MODE_YEAR && notice.semester != displayMode) continue
            filteredList.add(notice)
            when (notice.type) {
                Notice.TYPE_POSITIVE -> praisesCount++
                Notice.TYPE_NEGATIVE -> warningsCount++
                Notice.TYPE_NEUTRAL -> otherCount++
            }
        }
        if (filteredList.size > 0) {
            val adapter = NoticesAdapter(requireContext(), filteredList)
            b.noticesView.visibility = View.VISIBLE
            b.noticesNoData.visibility = View.GONE
            b.noticesView.adapter = adapter
            adapter.noticeList = filteredList
            adapter.notifyDataSetChanged()
            if (highlightId != null) {
                val targetPos = filteredList.indexOfFirst { it.id == highlightId }
                pendingHighlightNoticeId = null
                if (targetPos >= 0) {
                    itemHighlighter.scrollAndHighlight(
                        recyclerView = b.noticesView,
                        position = targetPos,
                        targetViewExtractor = { (it as? NoticesAdapter.ViewHolder)?.noticesItemCard ?: it.itemView },
                    )
                }
            }
        } else {
            b.noticesView.visibility = View.GONE
            b.noticesNoData.visibility = View.VISIBLE
        }
        val greenColor = MaterialColors.harmonizeWithPrimary(activity, R.color.md_green_600.resolveColor(activity))
        val redColor = MaterialColors.harmonizeWithPrimary(activity, R.color.md_red_600.resolveColor(activity))
        val blueColor = MaterialColors.harmonizeWithPrimary(activity, R.color.md_blue_500.resolveColor(activity))

        b.noticesPraisesCount.text = String.format(Locale.getDefault(), "%d", praisesCount)
        b.noticesPraisesCount.setTextColor(greenColor)

        b.noticesWarningsCount.text = String.format(Locale.getDefault(), "%d", warningsCount)
        b.noticesWarningsCount.setTextColor(redColor)

        b.noticesOtherCount.text = String.format(Locale.getDefault(), "%d", otherCount)
        b.noticesOtherCount.setTextColor(blueColor)
    }

    override fun onPause() {
        super.onPause()
        itemHighlighter.clear()
    }

    override fun onDestroyView() {
        itemHighlighter.clear()
        super.onDestroyView()
    }

    companion object {
        private const val MODE_YEAR = 0
        private const val MODE_SEMESTER_1 = 1
        private const val MODE_SEMESTER_2 = 2
    }
}
