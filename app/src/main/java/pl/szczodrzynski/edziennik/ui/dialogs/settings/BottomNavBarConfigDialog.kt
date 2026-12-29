package pl.szczodrzynski.edziennik.ui.dialogs.settings

import android.annotation.SuppressLint
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.HapticFeedbackConstants
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.ViewGroup
import androidx.appcompat.app.AppCompatActivity
import androidx.core.graphics.ColorUtils
import androidx.recyclerview.widget.ItemTouchHelper
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.color.MaterialColors
import com.mikepenz.iconics.IconicsDrawable
import com.mikepenz.iconics.typeface.library.community.material.CommunityMaterial
import com.mikepenz.iconics.utils.colorInt
import com.mikepenz.iconics.utils.sizeDp
import pl.szczodrzynski.edziennik.App
import pl.szczodrzynski.edziennik.MainActivity
import pl.szczodrzynski.edziennik.R
import pl.szczodrzynski.edziennik.data.enums.NavTarget
import pl.szczodrzynski.edziennik.data.enums.NavTargetLocation
import pl.szczodrzynski.edziennik.databinding.BottomNavBarConfigDialogBinding
import pl.szczodrzynski.edziennik.databinding.BottomNavBarConfigHeaderBinding
import pl.szczodrzynski.edziennik.databinding.BottomNavBarConfigItemBinding
import pl.szczodrzynski.edziennik.ext.dp
import pl.szczodrzynski.edziennik.ext.enableExpressiveCardShapeMorph
import pl.szczodrzynski.edziennik.ext.hasUIFeature
import pl.szczodrzynski.edziennik.ext.moveButtonsToTitleWhenSpaceLimited
import pl.szczodrzynski.edziennik.ext.onClick
import pl.szczodrzynski.edziennik.ui.base.dialog.BindingDialog
import java.util.Collections

class BottomNavBarConfigDialog(
    activity: AppCompatActivity,
) : BindingDialog<BottomNavBarConfigDialogBinding>(activity) {

    companion object {
        private const val HEADER_COUNT = 1
        private const val VIEW_TYPE_HEADER = 0
        private const val VIEW_TYPE_ITEM = 1
        private const val PAYLOAD_HEADER_UPDATE = "header_update"
    }

    override fun getTitleRes() = R.string.settings_theme_bottom_nav_bar_customize_text
    override fun getPositiveButtonText() = R.string.ok
    override fun getNegativeButtonText() = R.string.cancel
    override fun getNeutralButtonText() = R.string.reset

    override fun inflate(layoutInflater: LayoutInflater) =
        BottomNavBarConfigDialogBinding.inflate(layoutInflater)

    private lateinit var availableMainTargets: List<NavTarget>
    private val orderedTargets = mutableListOf<NavTarget>()
    private var showProfileButton: Boolean = true
    private var resetRequested: Boolean = false

    private lateinit var adapter: OrderAdapter
    private lateinit var itemTouchHelper: ItemTouchHelper

    private val primaryCount: Int
        get() = if (showProfileButton) 3 else 4

    override suspend fun onBeforeShow(): Boolean {
        availableMainTargets = collectAvailableMainTargets()
        showProfileButton = app.config.ui.bottomNavBarProfileButton
        orderedTargets.clear()
        orderedTargets.addAll(
            NavTarget.resolveBottomNavBarOrder(
                availableMainTargets = availableMainTargets,
                savedOrder = app.config.ui.bottomNavBarOrder,
            )
        )

        itemTouchHelper = ItemTouchHelper(object : ItemTouchHelper.Callback() {
            override fun isLongPressDragEnabled() = true
            override fun isItemViewSwipeEnabled() = false

            override fun getMovementFlags(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
            ): Int {
                if (viewHolder !is OrderAdapter.ItemHolder) {
                    return makeMovementFlags(0, 0)
                }
                return makeMovementFlags(ItemTouchHelper.UP or ItemTouchHelper.DOWN, 0)
            }

            override fun canDropOver(
                recyclerView: RecyclerView,
                current: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder,
            ): Boolean = target is OrderAdapter.ItemHolder

            override fun onMove(
                recyclerView: RecyclerView,
                viewHolder: RecyclerView.ViewHolder,
                target: RecyclerView.ViewHolder,
            ): Boolean {
                if (viewHolder !is OrderAdapter.ItemHolder || target !is OrderAdapter.ItemHolder) {
                    return false
                }
                val fromAdapter = viewHolder.bindingAdapterPosition
                val toAdapter = target.bindingAdapterPosition
                val from = fromAdapter - HEADER_COUNT
                val to = toAdapter - HEADER_COUNT
                if (from !in orderedTargets.indices || to !in orderedTargets.indices) {
                    return false
                }
                if (from < to) {
                    for (i in from until to) {
                        Collections.swap(orderedTargets, i, i + 1)
                    }
                } else {
                    for (i in from downTo to + 1) {
                        Collections.swap(orderedTargets, i, i - 1)
                    }
                }
                resetRequested = false
                adapter.notifyItemMoved(fromAdapter, toAdapter)
                adapter.refreshVisibleBadges(recyclerView)
                recyclerView.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                return true
            }

            override fun onSwiped(viewHolder: RecyclerView.ViewHolder, direction: Int) = Unit

            override fun onSelectedChanged(viewHolder: RecyclerView.ViewHolder?, actionState: Int) {
                super.onSelectedChanged(viewHolder, actionState)
                if (actionState == ItemTouchHelper.ACTION_STATE_DRAG && viewHolder is OrderAdapter.ItemHolder) {
                    viewHolder.itemView.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                    viewHolder.setDragging(true)
                }
            }

            override fun clearView(recyclerView: RecyclerView, viewHolder: RecyclerView.ViewHolder) {
                super.clearView(recyclerView, viewHolder)
                if (viewHolder is OrderAdapter.ItemHolder) {
                    viewHolder.setDragging(false)
                }
                adapter.refreshVisibleBadges(recyclerView)
            }
        })

        adapter = OrderAdapter(
            items = orderedTargets,
            initialShowProfileButton = showProfileButton,
            initialPrimaryCount = primaryCount,
            onProfileButtonChanged = { isChecked ->
                showProfileButton = isChecked
                resetRequested = false
                adapter.updateHeaderAndPrimaryCount(showProfileButton, primaryCount, b.orderList)
            },
            onStartDrag = { holder -> itemTouchHelper.startDrag(holder) },
        )

        b.orderList.layoutManager = LinearLayoutManager(activity)
        b.orderList.adapter = adapter
        b.orderList.itemAnimator?.changeDuration = 120L
        itemTouchHelper.attachToRecyclerView(b.orderList)

        return true
    }

    override suspend fun onShow() {
        dialog.moveButtonsToTitleWhenSpaceLimited(
            neutralIcon = CommunityMaterial.Icon3.cmd_restore,
        )
    }

    override suspend fun onNeutralClick(): Boolean {
        showProfileButton = true
        resetRequested = true
        orderedTargets.clear()
        orderedTargets.addAll(
            NavTarget.resolveBottomNavBarOrder(
                availableMainTargets = availableMainTargets,
                savedOrder = emptyList(),
            )
        )
        adapter.syncResetState(showProfileButton, primaryCount, b.orderList)
        return NO_DISMISS
    }

    override suspend fun onPositiveClick(): Boolean {
        app.config.ui.bottomNavBarProfileButton = showProfileButton
        app.config.ui.bottomNavBarOrder = if (resetRequested) {
            emptyList()
        } else {
            val existing: List<NavTarget?> = app.config.ui.bottomNavBarOrder
            buildList {
                addAll(orderedTargets)
                existing.filterNotNull().forEach { target ->
                    val alreadyCovered = target in orderedTargets ||
                        (target == NavTarget.AGENDA && NavTarget.AGENDA_NEW in orderedTargets) ||
                        (target == NavTarget.AGENDA_NEW && NavTarget.AGENDA in orderedTargets)
                    if (!alreadyCovered) {
                        add(target)
                    }
                }
            }
        }

        if (activity is MainActivity) {
            activity.navView.bottomNavBar.showProfileButton = showProfileButton
            activity.setDrawerItems()
            activity.drawer.updateBadges()
        }
        return DISMISS
    }

    private fun collectAvailableMainTargets(): List<NavTarget> {
        val isOldAgenda = app.config.labOldAgenda
        return buildList {
            for (target in NavTarget.entries) {
                if (target.icon == null) continue
                if (target.isAvailable?.invoke(app.profile) == false) continue
                if (target.devModeOnly && !App.devMode) continue
                if (target.featureType != null && !app.profile.hasUIFeature(target.featureType)) continue
                if (target == NavTarget.AGENDA && !isOldAgenda) continue
                if (target == NavTarget.AGENDA_NEW && isOldAgenda) continue

                val location = if (target == NavTarget.AGENDA) {
                    NavTargetLocation.DRAWER
                } else {
                    target.location
                }
                if (location == NavTargetLocation.DRAWER || location == NavTargetLocation.DRAWER_MORE) {
                    add(target)
                }
            }
        }
    }

    private inner class OrderAdapter(
        private val items: List<NavTarget>,
        initialShowProfileButton: Boolean,
        initialPrimaryCount: Int,
        private val onProfileButtonChanged: (Boolean) -> Unit,
        private val onStartDrag: (RecyclerView.ViewHolder) -> Unit,
    ) : RecyclerView.Adapter<RecyclerView.ViewHolder>() {

        private var currentShowProfileButton: Boolean = initialShowProfileButton
        private var currentPrimaryCount: Int = initialPrimaryCount

        private val colorPrimary = MaterialColors.getColor(
            activity,
            com.google.android.material.R.attr.colorOnSecondaryContainer,
            Color.BLACK,
        )
        private val colorPrimaryContainer = MaterialColors.getColor(
            activity,
            com.google.android.material.R.attr.colorSecondaryContainer,
            0x26000000,
        )
        private val colorOnSurfaceVariant = MaterialColors.getColor(
            activity,
            com.google.android.material.R.attr.colorOnSurfaceVariant,
            Color.GRAY,
        )
        private val colorOutlineVariant = MaterialColors.getColor(
            activity,
            com.google.android.material.R.attr.colorOutlineVariant,
            0x44888888,
        )
        private val badgeBarLabel = activity.getString(R.string.settings_theme_bottom_nav_bar_badge_bar)
        private val badgeMoreLabel = activity.getString(R.string.menu_more)

        override fun getItemViewType(position: Int): Int =
            if (position == 0) VIEW_TYPE_HEADER else VIEW_TYPE_ITEM

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): RecyclerView.ViewHolder {
            val inflater = LayoutInflater.from(parent.context)
            return if (viewType == VIEW_TYPE_HEADER) {
                HeaderHolder(BottomNavBarConfigHeaderBinding.inflate(inflater, parent, false))
            } else {
                ItemHolder(BottomNavBarConfigItemBinding.inflate(inflater, parent, false))
            }
        }

        override fun onBindViewHolder(holder: RecyclerView.ViewHolder, position: Int) {
            when (holder) {
                is HeaderHolder -> holder.bind(currentShowProfileButton, currentPrimaryCount)
                is ItemHolder -> {
                    val itemIndex = position - HEADER_COUNT
                    holder.bind(items[itemIndex], itemIndex)
                }
            }
        }

        override fun onBindViewHolder(
            holder: RecyclerView.ViewHolder,
            position: Int,
            payloads: MutableList<Any>,
        ) {
            if (holder is HeaderHolder && PAYLOAD_HEADER_UPDATE in payloads) {
                holder.bind(currentShowProfileButton, currentPrimaryCount)
                return
            }
            super.onBindViewHolder(holder, position, payloads)
        }

        override fun getItemCount(): Int = HEADER_COUNT + items.size

        fun updateHeaderAndPrimaryCount(
            showProfile: Boolean,
            newCount: Int,
            recyclerView: RecyclerView,
        ) {
            currentShowProfileButton = showProfile
            currentPrimaryCount = newCount
            (recyclerView.findViewHolderForAdapterPosition(0) as? HeaderHolder)
                ?.updateHint(newCount)
            refreshVisibleBadges(recyclerView)
        }

        fun syncResetState(
            showProfile: Boolean,
            newCount: Int,
            recyclerView: RecyclerView,
        ) {
            currentShowProfileButton = showProfile
            currentPrimaryCount = newCount
            notifyItemChanged(0, PAYLOAD_HEADER_UPDATE)
            notifyItemRangeChanged(HEADER_COUNT, items.size)
            refreshVisibleBadges(recyclerView)
        }

        fun refreshVisibleBadges(recyclerView: RecyclerView) {
            for (i in 0 until recyclerView.childCount) {
                val child = recyclerView.getChildAt(i)
                val vh = recyclerView.getChildViewHolder(child) as? ItemHolder ?: continue
                val itemIndex = vh.bindingAdapterPosition - HEADER_COUNT
                if (itemIndex in items.indices) {
                    vh.bindSlotVisuals(items[itemIndex], itemIndex)
                }
            }
        }

        inner class HeaderHolder(
            private val headerBinding: BottomNavBarConfigHeaderBinding,
        ) : RecyclerView.ViewHolder(headerBinding.root) {

            init {
                headerBinding.cardProfileButton.enableExpressiveCardShapeMorph()
                headerBinding.cardProfileButton.onClick {
                    headerBinding.profileButtonSwitch.toggle()
                }
            }

            fun bind(showProfile: Boolean, primaryCount: Int) {
                headerBinding.profileButtonSwitch.setOnCheckedChangeListener(null)
                if (headerBinding.profileButtonSwitch.isChecked != showProfile) {
                    headerBinding.profileButtonSwitch.isChecked = showProfile
                }
                headerBinding.profileButtonSwitch.setOnCheckedChangeListener { _, isChecked ->
                    onProfileButtonChanged(isChecked)
                }
                updateHint(primaryCount)
            }

            fun updateHint(primaryCount: Int) {
                headerBinding.orderHint.text = activity.getString(
                    R.string.settings_theme_bottom_nav_bar_order_hint,
                    primaryCount,
                )
            }
        }

        inner class ItemHolder(
            private val itemBinding: BottomNavBarConfigItemBinding,
        ) : RecyclerView.ViewHolder(itemBinding.root) {

            init {
                itemBinding.dragHandle.setImageDrawable(
                    IconicsDrawable(activity, CommunityMaterial.Icon.cmd_drag_horizontal_variant).apply {
                        colorInt = colorOnSurfaceVariant
                        sizeDp = 20
                    }
                )
                @SuppressLint("ClickableViewAccessibility")
                itemBinding.dragHandle.setOnTouchListener { _, event ->
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                        onStartDrag(this)
                    }
                    false
                }
            }

            fun bind(target: NavTarget, itemIndex: Int) {
                itemBinding.itemTitle.text = activity.getString(target.nameRes)
                bindSlotVisuals(target, itemIndex)
            }

            fun bindSlotVisuals(target: NavTarget, itemIndex: Int) {
                val isOnBar = itemIndex < currentPrimaryCount
                val iconTint = if (isOnBar) colorPrimary else colorOnSurfaceVariant
                target.icon?.let { icon ->
                    itemBinding.itemIcon.setImageDrawable(
                        IconicsDrawable(activity, icon).apply {
                            colorInt = iconTint
                            sizeDp = 20
                        }
                    )
                }

                itemBinding.itemSlotBadge.text = if (isOnBar) badgeBarLabel else badgeMoreLabel
                itemBinding.itemSlotBadge.setTextColor(
                    if (isOnBar) colorPrimary else colorOnSurfaceVariant
                )
                itemBinding.itemSlotBadge.background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = 10.dp.toFloat()
                    if (isOnBar) {
                        setColor(colorPrimaryContainer)
                    } else {
                        setColor(ColorUtils.setAlphaComponent(colorOutlineVariant, 0x33))
                    }
                }
                itemBinding.itemCard.strokeColor = if (isOnBar) {
                    ColorUtils.setAlphaComponent(colorPrimary, 0x48)
                } else {
                    colorOutlineVariant
                }
            }

            fun setDragging(dragging: Boolean) {
                itemBinding.itemCard.animate()
                    .scaleX(if (dragging) 1.02f else 1f)
                    .scaleY(if (dragging) 1.02f else 1f)
                    .alpha(if (dragging) 0.94f else 1f)
                    .setDuration(140L)
                    .start()
                itemBinding.itemCard.cardElevation = if (dragging) 6.dp.toFloat() else 0f
            }
        }
    }
}
