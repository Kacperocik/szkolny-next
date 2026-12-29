package pl.szczodrzynski.navlib.drawer

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.content.res.Configuration
import android.content.res.Resources
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.drawable.Drawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.util.Log
import android.view.GestureDetector
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.ViewOutlineProvider
import android.widget.FrameLayout
import android.widget.RelativeLayout
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.RequiresApi
import androidx.core.graphics.ColorUtils
import dev.blurengine.mrsluffy.view.BlurView
import androidx.core.graphics.Insets
import androidx.core.view.GravityCompat
import androidx.core.view.ViewCompat
import androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener
import androidx.core.view.WindowInsetsCompat
import androidx.customview.widget.ViewDragHelper
import androidx.drawerlayout.widget.DrawerLayout
import androidx.recyclerview.widget.RecyclerView
import com.mikepenz.itemanimators.AlphaCrossFadeAnimator
import com.mikepenz.materialdrawer.holder.BadgeStyle
import com.mikepenz.materialdrawer.holder.ColorHolder
import com.mikepenz.materialdrawer.holder.DimenHolder
import com.mikepenz.materialdrawer.holder.StringHolder
import com.mikepenz.materialdrawer.model.BaseDrawerItem
import com.mikepenz.materialdrawer.interfaces.OnPostBindViewListener
import com.mikepenz.materialdrawer.model.MiniDrawerItem
import com.mikepenz.materialdrawer.model.ExpandableDrawerItem
import com.mikepenz.materialdrawer.model.ProfileDrawerItem
import com.mikepenz.materialdrawer.model.ProfileSettingDrawerItem
import com.mikepenz.materialdrawer.model.interfaces.*
import com.mikepenz.materialdrawer.util.*
import com.mikepenz.materialdrawer.view.BezelImageView
import com.mikepenz.materialdrawer.widget.AccountHeaderView
import com.mikepenz.materialdrawer.widget.MaterialDrawerSliderView
import com.mikepenz.materialdrawer.widget.MiniDrawerSliderView
import com.mikepenz.materialize.util.UIUtils
import com.google.android.material.shape.CornerFamily
import com.google.android.material.shape.MaterialShapeDrawable
import com.google.android.material.shape.ShapeAppearanceModel
import pl.szczodrzynski.navlib.*
import pl.szczodrzynski.navlib.drawer.items.DrawerPrimaryItem
import java.util.Collections
import java.util.IdentityHashMap

class NavDrawer(
    val context: Context,
    val drawerLayout: DrawerLayout,
    val drawerContainerLandscape: FrameLayout,
    val drawerContainerPortrait: FrameLayout,
    val miniDrawerElevation: View
) {
    companion object {
        private const val DRAWER_MODE_NORMAL = 0
        private const val DRAWER_MODE_MINI = 1
        private const val DRAWER_MODE_FIXED = 2

        private fun enhanceGlassDrawerItemRipple(view: View) {
            val isDark = LiquidGlassHelper.isDarkTheme(view.context)
            val color = ColorStateList.valueOf(
                ColorUtils.setAlphaComponent(
                    if (isDark) Color.WHITE else Color.BLACK,
                    if (isDark) 52 else 46
                )
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                (view.foreground as? RippleDrawable)?.let {
                    (it.mutate() as? RippleDrawable)?.setColor(color)
                }
            }
            (view.background as? RippleDrawable)?.let {
                (it.mutate() as? RippleDrawable)?.setColor(color)
            }
        }

        private fun attachExpressiveShapeMorph(
            recyclerView: RecyclerView,
            isLiquidGlass: () -> Boolean,
        ) {
            recyclerView.addOnChildAttachStateChangeListener(object : RecyclerView.OnChildAttachStateChangeListener {
                override fun onChildViewAttachedToWindow(view: View) {
                    view.findViewById<View>(com.mikepenz.materialdrawer.R.id.material_drawer_profileIcon)
                        ?.enableExpressiveImageShapeMorph(pressedCornerRadiusDp = 10f)
                    if (isLiquidGlass()) {
                        enhanceGlassDrawerItemRipple(view)
                    }
                }

                override fun onChildViewDetachedFromWindow(view: View) = Unit
            })
            recyclerView.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
                private var target: View? = null
                private var profileIcon: View? = null

                override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                    when (e.actionMasked) {
                        MotionEvent.ACTION_DOWN -> {
                            target = rv.findChildViewUnder(e.x, e.y)
                            if (isLiquidGlass()) {
                                target?.let(::enhanceGlassDrawerItemRipple)
                            }
                            profileIcon = target?.findViewById(com.mikepenz.materialdrawer.R.id.material_drawer_profileIcon)
                            target?.handleExpressiveTouch(e)
                            profileIcon?.handleExpressiveImageTouch(e, pressedCornerRadiusDp = 10f)
                        }
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                            target?.handleExpressiveTouch(e)
                            profileIcon?.handleExpressiveImageTouch(e, pressedCornerRadiusDp = 10f)
                            target = null
                            profileIcon = null
                        }
                        MotionEvent.ACTION_MOVE -> {
                            if (target != null && rv.scrollState != RecyclerView.SCROLL_STATE_IDLE) {
                                val cancel = MotionEvent.obtain(e)
                                cancel.action = MotionEvent.ACTION_CANCEL
                                target?.handleExpressiveTouch(cancel)
                                profileIcon?.handleExpressiveImageTouch(cancel, pressedCornerRadiusDp = 10f)
                                cancel.recycle()
                                target = null
                                profileIcon = null
                            }
                        }
                    }
                    return false
                }
            })
        }
    }

    private lateinit var activity: Activity
    private val resources: Resources
        get() = context.resources

    internal lateinit var toolbar: NavToolbar
    internal lateinit var bottomBar: NavBottomBar

    private lateinit var drawer: LiquidGlassDrawerSliderView
    private lateinit var accountHeader: AccountHeaderView
    private lateinit var miniDrawer: MiniDrawerSliderView
    private var drawerRecyclerBasePaddingTop: Int = 0
    private var drawerRecyclerBasePaddingBottom: Int = 0
    private var drawerRecyclerBaseClipToPadding: Boolean = true

    var accountHeaderVisible: Boolean = true
        set(value) {
            field = value
            if (::accountHeader.isInitialized) {
                accountHeader.visibility = if (value) View.VISIBLE else View.GONE
            }
        }

    var appFullscreen: Boolean = false
        set(value) {
            field = value
            if (::drawer.isInitialized) {
                applyDrawerInsets()
                ViewCompat.requestApplyInsets(drawer)
            }
        }

    // Typed as View? to avoid loading BlurView on API < 29.
    private var drawerBlurView: View? = null
    private var miniDrawerBlurView: View? = null

    var liquidGlass: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (::drawer.isInitialized) {
                applyDrawerEndCorners(drawerMode != DRAWER_MODE_FIXED)
                applyDrawerInsets()
                applyMiniDrawerGlass()
            }
        }

    internal var bottomNavBarEnabled: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (!::drawer.isInitialized) return
            val configuration = context.resources.configuration
            decideDrawerMode(
                configuration.orientation,
                configuration.screenWidthDp,
                configuration.screenHeightDp
            )
        }

    private var drawerMode: Int = DRAWER_MODE_NORMAL
    private var systemBarsInsets: Insets = Insets.NONE
    private var selection: Int = -1

    lateinit var badgeStyle: BadgeStyle

    @SuppressLint("ClickableViewAccessibility")
    fun init(activity: Activity) {
        this.activity = activity

        /*badgeStyle = BadgeStyle(
            R.drawable.material_drawer_badge,
            getColorFromAttr(context, R.attr.colorError),
            getColorFromAttr(context, R.attr.colorError),
            getColorFromAttr(context, R.attr.colorOnError)
        )*/

        badgeStyle = BadgeStyle().apply {
            textColor = ColorHolder.fromColor(Color.WHITE)
            color = ColorHolder.fromColor(0xffd32f2f.toInt())
            corners = DimenHolder.fromDp(50)
            paddingLeftRight = DimenHolder.fromDp(6)
            paddingTopBottom = DimenHolder.fromDp(2)
            minWidth = DimenHolder.fromDp(22)
        }

        drawerLayout.addDrawerListener(object : DrawerLayout.DrawerListener {
            override fun onDrawerStateChanged(newState: Int) {}
            override fun onDrawerSlide(drawerView: View, slideOffset: Float) {
                updateDrawerBlurProgress(slideOffset)
            }
            override fun onDrawerClosed(drawerView: View) {
                updateDrawerBlurProgress(0f)
                drawerClosedListener?.invoke()
                profileSelectionClose()
            }
            override fun onDrawerOpened(drawerView: View) {
                updateDrawerBlurProgress(1f)
                drawerOpenedListener?.invoke()
            }
        })

        accountHeader = AccountHeaderView(context).apply {
            dividerBelowHeader = false
            headerBackground = ImageHolder(R.drawable.header)
            displayBadgesOnSmallProfileImages = true
            setOnApplyWindowInsetsListener(this, null)

            post {
                findViewById<View>(com.mikepenz.materialdrawer.R.id.material_drawer_account_header_current)?.enableExpressiveImageShapeMorph(pressedCornerRadiusDp = 16f)
                findViewById<View>(com.mikepenz.materialdrawer.R.id.material_drawer_account_header_small_first)?.enableExpressiveImageShapeMorph(pressedCornerRadiusDp = 10f)
                findViewById<View>(com.mikepenz.materialdrawer.R.id.material_drawer_account_header_small_second)?.enableExpressiveImageShapeMorph(pressedCornerRadiusDp = 10f)
                findViewById<View>(com.mikepenz.materialdrawer.R.id.material_drawer_account_header_small_third)?.enableExpressiveImageShapeMorph(pressedCornerRadiusDp = 10f)
                val fourthId = context.resources.getIdentifier("material_drawer_account_header_small_fourth", "id", context.packageName)
                if (fourthId != 0) {
                    findViewById<View>(fourthId)?.enableExpressiveImageShapeMorph(pressedCornerRadiusDp = 10f)
                }
                bindCurrentProfileImageActions()
                bindSmallHeaderProfileImages()
            }

            onAccountHeaderListener = { view, profile, current ->
                if (profile is ProfileSettingDrawerItem) {
                    drawerProfileSettingClickListener?.invoke(profile.identifier.toInt(), view) ?: false
                }
                else {
                    updateBadges()
                    if (current) {
                        close()
                        profileSelectionClose()
                        true
                    }
                    else {
                        (drawerProfileSelectedListener?.invoke(profile.identifier.toInt(), profile, current, view) ?: false).also {
                            setToolbarProfileImage(profileList.singleOrNull { it.id == profile.identifier.toInt() })
                        }
                    }
                }
            }

            onAccountHeaderItemLongClickListener = { view, profile, current ->
                if (profile is ProfileSettingDrawerItem) {
                    drawerProfileSettingLongClickListener?.invoke(profile.identifier.toInt(), view) ?: true
                }
                else {
                    drawerProfileLongClickListener?.invoke(profile.identifier.toInt(), profile, current, view) ?: false
                }
            }

            onAccountHeaderProfileImageListener = { view, profile, current ->
                drawerProfileImageClickListener?.invoke(profile.identifier.toInt(), profile, current, view) ?: false
            }

            onAccountHeaderSelectionViewClickListener = { _, _ ->
                val listener = drawerProfileSelectionClickListener
                if (listener != null) {
                    listener.invoke()
                    true
                } else {
                    false
                }
            }

            selectionListEnabled = false
            accountSwitcherArrow.visibility = View.GONE
        }
        setupHeaderTextContrast()

        val slider = LiquidGlassDrawerSliderView(context)
        slider.accountHeader = this@NavDrawer.accountHeader
        slider.itemAnimator = AlphaCrossFadeAnimator()
        //slider.hasStableIds = true

        slider.onDrawerItemClickListener = { _, drawerItem, position ->
            if (drawerItem.identifier.toInt() == selection) {
                // Give the host a chance to handle re-taps of the selected item
                // (e.g. Settings tapped while on a settings subpage, which
                // shares the selection id).
                drawerItemReselectListener?.invoke(drawerItem.identifier.toInt(), position, drawerItem) ?: false
            }
            else {
                val consumed = drawerItemSelectedListener?.invoke(drawerItem.identifier.toInt(), position, drawerItem)
                if (consumed == false || !drawerItem.isSelectable) {
                    setSelection(selection, false)
                    consumed == false
                }
                else if (consumed == true) {
                    when (drawerItem) {
                        is DrawerPrimaryItem -> toolbar.title = drawerItem.appTitle ?: drawerItem.name?.getText(context) ?: ""
                        is BaseDrawerItem<*, *> -> toolbar.title = drawerItem.name?.getText(context) ?: ""
                    }
                    false
                }
                else {
                    false
                }
            }
        }

        slider.onDrawerItemLongClickListener = { view, drawerItem, position ->
            drawerItemLongClickListener?.invoke(drawerItem.identifier.toInt(), position, drawerItem, view) ?: true
        }
        drawer = slider
        drawerRecyclerBasePaddingTop = drawer.recyclerView.paddingTop
        drawerRecyclerBasePaddingBottom = drawer.recyclerView.paddingBottom
        drawerRecyclerBaseClipToPadding = drawer.recyclerView.clipToPadding
        drawer.attachEdgeFadeListeners()

        setOnApplyWindowInsetsListener(drawer) { _, windowInsets ->
            systemBarsInsets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars())
            applyDrawerInsets()

            // Return CONSUMED if you don't want want the window insets to keep being
            // passed down to descendant views.
            WindowInsetsCompat.CONSUMED
        }

        miniDrawer = object : MiniDrawerSliderView(context) {
            override fun generateMiniDrawerItem(drawerItem: IDrawerItem<*>): IDrawerItem<*>? {
                if (drawerItem is ProfileDrawerItem) return null
                if (drawerItem is ExpandableDrawerItem) return null
                val baseItem = drawerItem as? BaseDrawerItem<*, *>
                val oldLevel = baseItem?.level ?: 1
                baseItem?.level = 1
                val miniItem = super.generateMiniDrawerItem(drawerItem)
                baseItem?.level = oldLevel
                // AbstractDrawerItem.onPostBindViewListener has a protected setter in MaterialDrawer 9.0.1
                @Suppress("DEPRECATION")
                (miniItem as? MiniDrawerItem)?.withPostOnBindViewListener(object : OnPostBindViewListener {
                    override fun onBindView(drawerItem: IDrawerItem<*>, view: View) {
                        styleMiniDrawerBadge(view)
                    }
                })
                return miniItem
            }

            override fun createItems() {
                val items = mutableListOf<IDrawerItem<*>>()
                val mainDrawer = drawer
                if (mainDrawer != null) {
                    val seenItems = Collections.newSetFromMap(IdentityHashMap<IDrawerItem<*>, Boolean>())
                    val seenIds = mutableSetOf<Long>()
                    fun collectItems(itemList: List<*>) {
                        for (rawItem in itemList) {
                            val item = rawItem as? IDrawerItem<*> ?: continue
                            if (!seenItems.add(item)) continue
                            if (item is ProfileDrawerItem) continue
                            if (item is ExpandableDrawerItem) {
                                collectItems(item.subItems)
                                continue
                            }
                            if (item.identifier > 0L && !seenIds.add(item.identifier)) continue
                            val miniItem = generateMiniDrawerItem(item)
                            if (miniItem != null) {
                                items.add(miniItem)
                            }
                        }
                    }
                    collectItems(mainDrawer.itemAdapter.adapterItems)
                }

                itemAdapter.set(items)

                val selectedId = listOfNotNull(
                    mainDrawer?.itemAdapter?.adapterItems?.firstOrNull { it.isSelected }?.identifier,
                    mainDrawer?.selectedItemIdentifier?.takeIf { it > 0L },
                    this@NavDrawer.selection.takeIf { it != -1 }?.toLong(),
                    adapter.getItem(0)?.identifier,
                ).firstOrNull { id ->
                    (0 until adapter.itemCount).any { adapter.getItem(it)?.identifier == id }
                } ?: return

                for (i in 0 until adapter.itemCount) {
                    val item = adapter.getItem(i) ?: continue
                    item.isSelected = item.identifier == selectedId
                    if (item.isSelected) {
                        selectExtension.select(i)
                    }
                }
                recyclerView.adapter?.notifyDataSetChanged()
            }
        }.apply {
            drawer = this@NavDrawer.drawer
            includeSecondaryDrawerItems = true
        }

        miniDrawer.recyclerView.addOnItemTouchListener(object : RecyclerView.SimpleOnItemTouchListener() {
            private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
                override fun onSingleTapUp(e: MotionEvent): Boolean {
                    val child = miniDrawer.recyclerView.findChildViewUnder(e.x, e.y) ?: return false
                    val position = miniDrawer.recyclerView.getChildAdapterPosition(child)
                    if (position != RecyclerView.NO_POSITION) {
                        val item = miniDrawer.itemAdapter.getAdapterItem(position)
                        val id = item.identifier.toInt()
                        if (id != -1) {
                            val consumed = drawerItemSelectedListener?.invoke(id, position, item)
                            if (consumed != false) {
                                setSelection(id, fireOnClick = false)
                            }
                        }
                    }
                    return false
                }

                override fun onLongPress(e: MotionEvent) {
                    val child = miniDrawer.recyclerView.findChildViewUnder(e.x, e.y) ?: return
                    val position = miniDrawer.recyclerView.getChildAdapterPosition(child)
                    if (position != RecyclerView.NO_POSITION) {
                        val item = miniDrawer.itemAdapter.getAdapterItem(position)
                        val id = item.identifier.toInt()
                        if (id != -1) {
                            child.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
                            drawerItemLongClickListener?.invoke(id, position, item, child)
                        }
                    }
                }
            })

            override fun onInterceptTouchEvent(rv: RecyclerView, e: MotionEvent): Boolean {
                gestureDetector.onTouchEvent(e)
                return false
            }
        })

        updateMiniDrawer()

        attachExpressiveShapeMorph(drawer.recyclerView) { liquidGlass }
        attachExpressiveShapeMorph(miniDrawer.recyclerView) { false }

        toolbar.profileImageClickListener = {
            profileSelectionOpen()
        }

        val configuration = context.resources.configuration
        decideDrawerMode(
            configuration.orientation,
            configuration.screenWidthDp,
            configuration.screenHeightDp
        )
    }

    fun setItems(vararg items: IDrawerItem<*>) {
        val currentSelection = selection
        drawer.removeAllItems()
        drawer.addItems(*items)
        updateMiniDrawer()
        if (currentSelection != -1) {
            setSelection(currentSelection, fireOnClick = false)
        }
    }

    // Private methods
    private fun drawerSetDragMargin(size: Float) {
        try {
            val mDrawerLayout = drawerLayout
            val mDragger = mDrawerLayout::class.java.getDeclaredField(
                "mLeftDragger"
            )
            mDragger.isAccessible = true
            val draggerObj = mDragger.get(mDrawerLayout) as ViewDragHelper?
            draggerObj?.edgeSize = size.toInt()

            // update for SDK >= 29 (Android 10)
            val useSystemInsets = mDrawerLayout::class.java.getDeclaredField(
                "sEdgeSizeUsingSystemGestureInsets"
            )
            useSystemInsets.isAccessible = true
            useSystemInsets.set(null, false)
        }
        catch (e: Exception) {
            e.printStackTrace()
            Toast.makeText(context, "Oops, proguard works", Toast.LENGTH_SHORT).show()
        }
    }

    var miniDrawerVisiblePortrait: Boolean? = null
        set(value) {
            field = value
            val configuration = context.resources.configuration
            decideDrawerMode(
                configuration.orientation,
                configuration.screenWidthDp,
                configuration.screenHeightDp
            )
        }
    var miniDrawerVisibleLandscape: Boolean? = null
        set(value) {
            field = value
            val configuration = context.resources.configuration
            decideDrawerMode(
                configuration.orientation,
                configuration.screenWidthDp,
                configuration.screenHeightDp
            )
        }

    /**
     * Whether the fixed drawer (wide landscape screens) is collapsed
     * to the mini drawer by the user.
     */
    var fixedDrawerCollapsed: Boolean = false
        set(value) {
            if (field == value) return
            field = value
            if (!::drawer.isInitialized) return
            val configuration = context.resources.configuration
            decideDrawerMode(
                configuration.orientation,
                configuration.screenWidthDp,
                configuration.screenHeightDp
            )
            ViewCompat.requestApplyInsets(drawerLayout)
        }
    var fixedDrawerCollapsedChangedListener: ((collapsed: Boolean) -> Unit)? = null

    private fun fixedDrawerAvailable(): Boolean {
        val configuration = context.resources.configuration
        return configuration.orientation != Configuration.ORIENTATION_PORTRAIT &&
            configuration.screenWidthDp >= 900
    }

    /**
     * Handles the toolbar/bottom bar menu button: toggles the fixed drawer
     * on wide screens, opens the slider drawer otherwise.
     */
    fun onMenuButtonClick() {
        if (fixedDrawerAvailable()) {
            fixedDrawerCollapsed = !fixedDrawerCollapsed
            fixedDrawerCollapsedChangedListener?.invoke(fixedDrawerCollapsed)
        } else {
            open()
        }
    }

    internal fun decideDrawerMode(orientation: Int, widthDp: Int, heightDp: Int) {
        val drawerLayoutParams = DrawerLayout.LayoutParams(WRAP_CONTENT, MATCH_PARENT).apply {
            gravity = GravityCompat.START
        }
        val fixedLayoutParams = FrameLayout.LayoutParams(UIUtils.convertDpToPixel(300f, context).toInt(), MATCH_PARENT)

        Log.d("NavLib", "Deciding drawer mode:")
        if (bottomNavBarEnabled) {
            if (drawerContainerLandscape.indexOfChild(drawer) != -1) {
                drawerContainerLandscape.removeView(drawer)
            }
            if (drawerContainerLandscape.indexOfChild(miniDrawer) != -1) {
                drawerContainerLandscape.removeView(miniDrawer)
            }
            if (drawerContainerPortrait.indexOfChild(miniDrawer) != -1) {
                drawerContainerPortrait.removeView(miniDrawer)
            }
            if (drawerLayout.indexOfChild(drawer) == -1) {
                drawerLayout.addView(drawer, drawerLayoutParams)
            }
            drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED)
            drawerSetDragMargin(20 * resources.displayMetrics.density)
            drawerMode = DRAWER_MODE_NORMAL
            applyDrawerEndCorners(true)
            applyMiniDrawerGlass()
            applyDrawerInsets()
            miniDrawerElevation.visibility = View.GONE
            return
        }

        if (orientation == Configuration.ORIENTATION_PORTRAIT) {
            Log.d("NavLib", "- fixed container disabled")

            if (drawerContainerLandscape.indexOfChild(drawer) != -1) {
                drawerContainerLandscape.removeView(drawer)
            }
            if (drawerContainerLandscape.indexOfChild(miniDrawer) != -1) {
                drawerContainerLandscape.removeView(miniDrawer)
            }
            Log.d("NavLib", "- mini drawer land disabled")

            if (drawerLayout.indexOfChild(drawer) == -1) {
                drawerLayout.addView(drawer, drawerLayoutParams)
            }
            drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED)
            Log.d("NavLib", "- slider enabled")

            if ((widthDp >= 480 && miniDrawerVisiblePortrait != false) || miniDrawerVisiblePortrait == true) {
                attachMiniDrawer(drawerContainerPortrait)
                Log.d("NavLib", "- mini drawer port enabled")
                drawerSetDragMargin(20 * resources.displayMetrics.density)
                drawerMode = DRAWER_MODE_MINI
                updateMiniDrawer()
            }
            else {
                if (drawerContainerPortrait.indexOfChild(miniDrawer) != -1) {
                    drawerContainerPortrait.removeView(miniDrawer)
                }
                Log.d("NavLib", "- mini drawer port disabled")
                drawerSetDragMargin(20 * resources.displayMetrics.density)
                drawerMode = DRAWER_MODE_NORMAL
            }
        }
        else {
            if (drawerContainerPortrait.indexOfChild(miniDrawer) != -1) {
                drawerContainerPortrait.removeView(miniDrawer)
            }
            Log.d("NavLib", "- mini drawer port disabled")

            val useFixed = widthDp >= 900 && !fixedDrawerCollapsed
            if (!useFixed && ((widthDp >= 480 && miniDrawerVisibleLandscape != false) || miniDrawerVisibleLandscape == true)) {
                if (drawerContainerLandscape.indexOfChild(drawer) != -1)
                    drawerContainerLandscape.removeView(drawer)
                attachMiniDrawer(drawerContainerLandscape)
                Log.d("NavLib", "- mini drawer land enabled")
                drawerSetDragMargin(20 * resources.displayMetrics.density)
                drawerMode = DRAWER_MODE_MINI
                updateMiniDrawer()
            }
            else {
                if (drawerContainerLandscape.indexOfChild(miniDrawer) != -1) {
                    drawerContainerLandscape.removeView(miniDrawer)
                }
                Log.d("NavLib", "- mini drawer land disabled")
                drawerSetDragMargin(20 * resources.displayMetrics.density)
                drawerMode = DRAWER_MODE_NORMAL
            }
            if (useFixed) {
                // screen is big enough to show fixed drawer
                if (drawerLayout.indexOfChild(drawer) != -1) {
                    // remove from slider
                    drawerLayout.removeView(drawer)
                }
                // lock the slider
                drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_LOCKED_CLOSED)
                Log.d("NavLib", "- slider disabled")
                // add to fixed container
                if (drawerContainerLandscape.indexOfChild(drawer) == -1)
                    drawerContainerLandscape.addView(drawer, fixedLayoutParams)
                drawer.visibility = View.VISIBLE
                Log.d("NavLib", "- fixed container enabled")
                drawerMode = DRAWER_MODE_FIXED
            }
            else {
                // screen is too small for the fixed drawer
                if (drawerContainerLandscape.indexOfChild(drawer) != -1) {
                    // remove from fixed container
                    drawerContainerLandscape.removeView(drawer)
                }
                Log.d("NavLib", "- fixed container disabled")
                // unlock the slider
                drawerLayout.setDrawerLockMode(DrawerLayout.LOCK_MODE_UNLOCKED)
                if (drawerLayout.indexOfChild(drawer) == -1) {
                    // add to slider
                    drawerLayout.addView(drawer, drawerLayoutParams)
                }
                Log.d("NavLib", "- slider enabled")
            }
        }

        applyDrawerEndCorners(drawerMode != DRAWER_MODE_FIXED)
        applyMiniDrawerGlass()
        applyDrawerInsets()
        miniDrawerElevation.visibility = if (drawerMode == DRAWER_MODE_MINI || drawerMode == DRAWER_MODE_FIXED) View.VISIBLE else View.GONE
    }

    private var miniDrawerItemSize = 0

    /**
     * The mini drawer item size differs between orientations, so both the
     * container width and the already inflated (recycled) item views
     * must follow the current value of the dimension.
     */
    private fun attachMiniDrawer(container: FrameLayout) {
        val itemSize = resources.getDimensionPixelSize(R.dimen.material_mini_drawer_item)
        val layoutParams = FrameLayout.LayoutParams(itemSize, MATCH_PARENT)
        if (container.indexOfChild(miniDrawer) == -1)
            container.addView(miniDrawer, layoutParams)
        else
            miniDrawer.layoutParams = layoutParams

        if (miniDrawerItemSize != 0 && miniDrawerItemSize != itemSize) {
            // re-setting the adapter drops the recycled views inflated with the old size
            miniDrawer.recyclerView.adapter = miniDrawer.recyclerView.adapter
        }
        miniDrawerItemSize = itemSize
    }

    private fun applyDrawerInsets() {
        if (!::drawer.isInitialized) return
        val fixed = drawerMode == DRAWER_MODE_FIXED
        val useGlassScrollInsets = liquidGlass && LiquidGlassHelper.isSupported && !fixed
        val topMargin = if (fixed || appFullscreen) 0 else systemBarsInsets.top
        (drawer.layoutParams as? ViewGroup.MarginLayoutParams)?.let { params ->
            if (params.topMargin != topMargin) {
                params.topMargin = topMargin
                drawer.layoutParams = params
            }
        }
        val leftPadding = if (fixed) 0 else systemBarsInsets.left
        val topPadding = if (!fixed && appFullscreen) systemBarsInsets.top else 0
        val rightPadding = if (fixed) 0 else systemBarsInsets.right
        val bottomPadding = if (fixed) 0 else systemBarsInsets.bottom
        if (useGlassScrollInsets) {
            // Keep RecyclerView spanning the full glass panel height so scrolling items dissolve
            // smoothly into the bottom/top Liquid Glass rims instead of hard-clipping mid-air.
            drawer.setPadding(leftPadding, 0, rightPadding, 0)
            drawer.recyclerView.setPadding(
                drawer.recyclerView.paddingLeft,
                drawerRecyclerBasePaddingTop + topPadding,
                drawer.recyclerView.paddingRight,
                drawerRecyclerBasePaddingBottom + bottomPadding,
            )
            drawer.recyclerView.clipToPadding = false
        } else {
            drawer.setPadding(leftPadding, topPadding, rightPadding, bottomPadding)
            drawer.recyclerView.setPadding(
                drawer.recyclerView.paddingLeft,
                drawerRecyclerBasePaddingTop,
                drawer.recyclerView.paddingRight,
                drawerRecyclerBasePaddingBottom,
            )
            drawer.recyclerView.clipToPadding = drawerRecyclerBaseClipToPadding
        }
        if (liquidGlass) {
            updateDrawerBlurLayoutParams()
        }
        drawer.invalidate()
    }

    private fun updateDrawerBlurProgress(progress: Float) {
        if (!liquidGlass || !LiquidGlassHelper.isSupported) return
        updateDrawerBlurProgressApi29(progress)
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun updateDrawerBlurProgressApi29(progress: Float) {
        val blur = drawerBlurView as? BlurView ?: return
        val visible = progress > 0f
        if (visible) {
            if (blur.visibility != View.VISIBLE) {
                blur.visibility = View.VISIBLE
            }
            // Keep full blur radius whenever the drawer is partially open so sliding over
            // the toolbar/edge BlurViews never exposes low-radius software-capture artifacts.
            blur.setBlurProgress(1f)
        } else {
            blur.setBlurProgress(0f)
            if (blur.visibility != View.GONE) {
                blur.visibility = View.GONE
            }
        }
    }

    private fun applyMiniDrawerGlass() {
        miniDrawerBlurView?.let { (it.parent as? ViewGroup)?.removeView(it) }
        miniDrawerBlurView = null
    }

    @RequiresApi(Build.VERSION_CODES.Q)
    private fun ensureDrawerBlurView(): BlurView {
        val mainContent = drawerLayout.getChildAt(0)
        val existing = drawerBlurView as? BlurView
        if (existing != null) {
            existing.sourceView = mainContent
            if (existing.parent !== drawer) {
                (existing.parent as? ViewGroup)?.removeView(existing)
                drawer.addView(existing, 0, drawerBlurLayoutParams())
            } else {
                updateDrawerBlurLayoutParams()
            }
            return existing
        }
        return LiquidGlassHelper.createDrawerBlurView(context).also { blur ->
            blur.sourceView = mainContent
            drawerBlurView = blur
            drawer.addView(blur, 0, drawerBlurLayoutParams())
        }
    }

    private fun drawerBlurLayoutParams(): RelativeLayout.LayoutParams {
        val radiusPx = (28f * resources.displayMetrics.density).toInt()
        return RelativeLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT).apply {
            addRule(RelativeLayout.ALIGN_PARENT_TOP)
            addRule(RelativeLayout.ALIGN_PARENT_BOTTOM)
            addRule(RelativeLayout.ALIGN_PARENT_START)
            addRule(RelativeLayout.ALIGN_PARENT_END)
            // Extend beyond the start edge by cornerRadius so BlurView's left rounded corners
            // lie outside the drawer bounds (leaving only the right corners rounded).
            marginStart = -(radiusPx + drawer.paddingStart)
            marginEnd = -drawer.paddingEnd
            topMargin = -drawer.paddingTop
            bottomMargin = -drawer.paddingBottom
        }
    }

    private fun updateDrawerBlurLayoutParams() {
        val blur = drawerBlurView ?: return
        val radiusPx = (28f * resources.displayMetrics.density).toInt()
        val lp = (blur.layoutParams as? RelativeLayout.LayoutParams) ?: drawerBlurLayoutParams()
        val targetStart = -(radiusPx + drawer.paddingStart)
        val targetEnd = -drawer.paddingEnd
        val targetTop = -drawer.paddingTop
        val targetBottom = -drawer.paddingBottom
        if (lp.marginStart != targetStart ||
            lp.marginEnd != targetEnd ||
            lp.topMargin != targetTop ||
            lp.bottomMargin != targetBottom
        ) {
            lp.marginStart = targetStart
            lp.marginEnd = targetEnd
            lp.topMargin = targetTop
            lp.bottomMargin = targetBottom
            blur.layoutParams = lp
        }
    }

    private fun applyDrawerEndCorners(rounded: Boolean) {
        val radius = if (rounded) 28f * resources.displayMetrics.density else 0f
        val glassActive = liquidGlass && LiquidGlassHelper.isSupported && rounded
        drawer.glassEdgeFadeEnabled = glassActive
        if (glassActive) {
            drawer.clipToPadding = false
            val blur = ensureDrawerBlurView()
            val open = drawerLayout.isOpen
            blur.visibility = if (open) View.VISIBLE else View.GONE
            blur.setBlurProgress(if (open) 1f else 0f)
            drawer.background = null
            drawer.recyclerView.setBackgroundColor(Color.TRANSPARENT)
            drawer.stickyFooterView?.setBackgroundColor(Color.TRANSPARENT)
            drawerLayout.setScrimColor(0x55000000)
        } else {
            if (LiquidGlassHelper.isSupported) {
                (drawerBlurView as? BlurView)?.apply {
                    setBlurProgress(0f)
                    visibility = View.GONE
                }
            }
            val shape = ShapeAppearanceModel.builder()
                .setTopRightCorner(CornerFamily.ROUNDED, radius)
                .setBottomRightCorner(CornerFamily.ROUNDED, radius)
                .build()
            drawer.background = MaterialShapeDrawable(shape).apply {
                initializeElevationOverlay(context)
                fillColor = ColorStateList.valueOf(elevateSurface(context, 4))
            }
        }
        drawer.outlineProvider = if (rounded) {
            object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    val r = radius.toInt()
                    outline.setRoundRect(-r, 0, view.width, view.height, radius)
                }
            }
        } else {
            ViewOutlineProvider.BACKGROUND
        }
        drawer.clipToOutline = rounded
        drawer.invalidateOutline()
        drawer.invalidate()
    }

    private class LiquidGlassDrawerSliderView(context: Context) : MaterialDrawerSliderView(context) {
        private val edgeFade = LiquidGlassScrollEdgeFade(
            context = context,
            rimClearDp = 3f,
            fadeLengthDp = 28f,
            rampDistanceDp = 12f,
        ).apply {
            protectTopRimAtRest = true
        }

        var glassEdgeFadeEnabled: Boolean
            get() = edgeFade.enabled
            set(value) {
                if (edgeFade.enabled != value) {
                    edgeFade.enabled = value
                    invalidate()
                }
            }

        fun attachEdgeFadeListeners() {
            recyclerView.addOnScrollListener(object : RecyclerView.OnScrollListener() {
                override fun onScrolled(rv: RecyclerView, dx: Int, dy: Int) {
                    edgeFade.syncScrollState(
                        this@LiquidGlassDrawerSliderView,
                        edgeFade.computeRecyclerViewStrengths(rv),
                    )
                }
            })
            recyclerView.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
                if (edgeFade.enabled) {
                    invalidate()
                }
            }
        }

        override fun drawChild(canvas: Canvas, child: View, drawingTime: Long): Boolean {
            if (edgeFade.enabled && child === recyclerView) {
                val (topStrength, bottomStrength) = edgeFade.computeRecyclerViewStrengths(recyclerView)
                return edgeFade.drawChildWithFade(canvas, child, topStrength, bottomStrength) {
                    super.drawChild(canvas, child, drawingTime)
                }
            }
            return super.drawChild(canvas, child, drawingTime)
        }
    }

    var drawerTargetResolver: ((id: Int) -> Int)? = null

    fun resolveDrawerTargetId(id: Int): Int = drawerTargetResolver?.invoke(id) ?: id

    private fun updateMiniDrawer() {
        if (::drawer.isInitialized && drawer.selectedItemIdentifier > 0L) {
            selection = drawer.selectedItemIdentifier.toInt()
        }
        miniDrawer.createItems()
        if (selection != -1) {
            miniDrawer.setSelection(resolveDrawerTargetId(selection).toLong())
        }
    }

    // Public methods
    var isOpen
        get() = drawerLayout.isOpen || drawerMode == DRAWER_MODE_FIXED
        set(value) {
            if (drawerMode == DRAWER_MODE_FIXED)
                return
            if (value && !isOpen) drawerLayout.open() else if (!value && isOpen) drawerLayout.close()
        }
    fun open() { isOpen = true }
    fun close() { isOpen = false }
    fun toggle() { isOpen = !isOpen }

    /**
     * Manually slides the slider drawer for predictive back animations.
     * [fraction] 0 = fully closed, 1 = fully open. Uses layout offsets, so a
     * following [open] continues smoothly from the current position instead
     * of jumping back to closed first. No-op for the fixed drawer.
     */
    fun setSlideOffset(fraction: Float) {
        if (!::drawer.isInitialized || fixedDrawerEnabled()) return
        val width = drawer.width
        if (width <= 0) return
        val clamped = fraction.coerceIn(0f, 1f)
        val targetLeft = -width + (width * clamped).toInt()
        val delta = targetLeft - drawer.left
        if (delta != 0) drawer.offsetLeftAndRight(delta)
        updateDrawerBlurProgress(clamped)
    }

    var profileSelectionIsOpen
        get() = accountHeader.selectionListShown
        set(value) {
            if (value != profileSelectionIsOpen)
                profileSelectionToggle()
        }
    fun profileSelectionOpen() {
        if (drawerProfileSelectionClickListener != null) {
            drawerProfileSelectionClickListener?.invoke()
            return
        }
        profileSelectionIsOpen = true
    }
    fun profileSelectionClose() { profileSelectionIsOpen = false }
    fun profileSelectionToggle() { accountHeader.selectionListShown = !accountHeader.selectionListShown }

    var drawerOpenedListener: (() -> Unit)? = null
    var drawerClosedListener: (() -> Unit)? = null
    var drawerItemSelectedListener: ((id: Int, position: Int, drawerItem: IDrawerItem<*>) -> Boolean)? = null
    var drawerItemReselectListener: ((id: Int, position: Int, drawerItem: IDrawerItem<*>) -> Boolean)? = null
    var drawerItemLongClickListener: ((id: Int, position: Int, drawerItem: IDrawerItem<*>, view: View?) -> Boolean)? = null
    var drawerProfileSelectedListener: ((id: Int, profile: IProfile, current: Boolean, view: View?) -> Boolean)? = null
    var drawerProfileLongClickListener: ((id: Int, profile: IProfile, current: Boolean, view: View?) -> Boolean)? = null
    var drawerProfileImageClickListener: ((id: Int, profile: IProfile, current: Boolean, view: View) -> Boolean)? = null
    var drawerProfileImageLongClickListener: ((id: Int, profile: IProfile, current: Boolean, view: View) -> Boolean)? = null
    var drawerProfileListEmptyListener: (() -> Unit)? = null
    var drawerProfileSettingClickListener: ((id: Int, view: View?) -> Boolean)? = null
    var drawerProfileSettingLongClickListener: ((id: Int, view: View?) -> Boolean)? = null
    var drawerProfileSelectionClickListener: (() -> Unit)? = null

    fun miniDrawerEnabled(): Boolean = drawerMode == DRAWER_MODE_MINI
    fun fixedDrawerEnabled(): Boolean = drawerMode == DRAWER_MODE_FIXED

    fun setSelection(id: Int, fireOnClick: Boolean = true) {
        Log.d("NavDebug", "setSelection(id = $id, fireOnClick = $fireOnClick)")
        profileSelectionClose()
        selection = id

        if (drawer.selectedItemIdentifier != id.toLong() || !fireOnClick)
            drawer.setSelectionAtPosition(drawer.getPosition(id.toLong()), fireOnClick)

        val miniAdapter = miniDrawer.itemAdapter
        val count = miniAdapter.adapterItemCount
        var targetIdInMini = id.toLong()
        val hasTargetInMini = (0 until count).any { miniAdapter.getAdapterItem(it).identifier == targetIdInMini }

        if (!hasTargetInMini) {
            val drawerSelectedId = drawer.selectedItemIdentifier
            if (drawerSelectedId != -1L && (0 until count).any { miniAdapter.getAdapterItem(it).identifier == drawerSelectedId }) {
                targetIdInMini = drawerSelectedId
            }
        }

        miniDrawer.setSelection(targetIdInMini)
    }
    fun getSelection(): Int = selection

    // TODO 2019-08-27 add methods for Drawable, @DrawableRes
    fun setAccountHeaderBackground(path: String?) {
        if (path == null) {
            accountHeader.headerBackground = ImageHolder(R.drawable.header)
        } else {
            accountHeader.headerBackground = ImageHolder(path)
        }
        lastHeaderBackgroundKey = 0
        accountHeader.post { applyHeaderTextContrast(forceSample = true) }
    }

    private var lastHeaderBackgroundKey = 0
    private var headerNameTextColor = Color.WHITE
    private var headerSubTextColor = Color.WHITE

    private fun setupHeaderTextContrast() {
        val installPreDraw = {
            accountHeader.viewTreeObserver.addOnPreDrawListener {
                applyHeaderTextContrast()
                true
            }
        }
        if (accountHeader.isAttachedToWindow) {
            installPreDraw()
        } else {
            accountHeader.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) {
                    v.removeOnAttachStateChangeListener(this)
                    installPreDraw()
                }
                override fun onViewDetachedFromWindow(v: View) {}
            })
        }
        accountHeader.accountHeaderBackground.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ ->
            applyHeaderTextContrast()
        }
    }

    private fun applyHeaderTextContrast(forceSample: Boolean = false) {
        val backgroundKey = headerBackgroundKey()
        if (forceSample || backgroundKey != lastHeaderBackgroundKey) {
            lastHeaderBackgroundKey = backgroundKey
            val lightBackground = sampleHeaderTextLuminance() > 0.5
            headerNameTextColor = if (lightBackground) Color.BLACK else Color.WHITE
            headerSubTextColor = ColorUtils.setAlphaComponent(
                headerNameTextColor,
                if (lightBackground) 0x99 else 0xCC
            )
        }
        if (accountHeader.currentProfileName.currentTextColor != headerNameTextColor) {
            accountHeader.currentProfileName.setTextColor(headerNameTextColor)
            accountHeader.currentProfileEmail.setTextColor(headerSubTextColor)
        }
        accountHeader.accountSwitcherArrow.visibility = View.GONE
    }

    private fun sampleUnderlyingColor(): Int {
        return try {
            getColorFromAttr(accountHeader.context, com.google.android.material.R.attr.colorSurface)
        } catch (_: Exception) {
            getColorFromAttr(accountHeader.context, android.R.attr.colorBackground)
        }
    }

    private fun headerBackgroundKey(): Int {
        val background = accountHeader.accountHeaderBackground
        val surfaceColor = try {
            sampleUnderlyingColor()
        } catch (_: Exception) {
            0
        }
        return surfaceColor xor
            System.identityHashCode(background.drawable) xor
            (background.width * 31) xor
            background.height xor
            (accountHeader.currentProfileName.width * 17)
    }

    private fun sampleHeaderTextLuminance(): Double {
        val background = accountHeader.accountHeaderBackground
        val width = background.width
        val height = background.height
        if (width <= 0 || height <= 0) {
            return 0.0
        }

        val surfaceColor = sampleUnderlyingColor()
        val defaultLuminance = ColorUtils.calculateLuminance(surfaceColor)

        return try {
            val sampleWidth = 48
            val sampleHeight = (height.toFloat() / width * sampleWidth).toInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(sampleWidth, sampleHeight, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            canvas.drawColor(surfaceColor)
            canvas.scale(sampleWidth / width.toFloat(), sampleHeight / height.toFloat())
            background.draw(canvas)

            val name = accountHeader.currentProfileName
            val email = accountHeader.currentProfileEmail
            val bgLoc = IntArray(2)
            val nameLoc = IntArray(2)
            background.getLocationOnScreen(bgLoc)
            name.getLocationOnScreen(nameLoc)

            val scaleX = sampleWidth / width.toFloat()
            val scaleY = sampleHeight / height.toFloat()
            val regionLeft: Int
            val regionTop: Int
            val regionRight: Int
            val regionBottom: Int
            if (name.width > 0 && name.height > 0) {
                regionLeft = ((nameLoc[0] - bgLoc[0]) * scaleX).toInt().coerceIn(0, sampleWidth - 1)
                regionTop = ((nameLoc[1] - bgLoc[1]) * scaleY).toInt().coerceIn(0, sampleHeight - 1)
                regionRight = ((nameLoc[0] - bgLoc[0] + name.width) * scaleX).toInt()
                    .coerceIn(regionLeft + 1, sampleWidth)
                regionBottom = ((nameLoc[1] - bgLoc[1] + name.height + email.height) * scaleY).toInt()
                    .coerceIn(regionTop + 1, sampleHeight)
            } else {
                regionLeft = 0
                regionTop = sampleHeight * 2 / 3
                regionRight = sampleWidth
                regionBottom = sampleHeight
            }

            var total = 0.0
            var count = 0
            for (y in regionTop until regionBottom) {
                for (x in regionLeft until regionRight) {
                    val color = bitmap.getPixel(x, y)
                    total += ColorUtils.calculateLuminance(color)
                    count++
                }
            }
            bitmap.recycle()
            if (count == 0) defaultLuminance else total / count
        } catch (_: Exception) {
            defaultLuminance
        }
    }

    // Profile
    private var profileList: MutableList<IDrawerProfile> = mutableListOf()

    fun addProfileSettings(vararg items: ProfileSettingDrawerItem) {
        accountHeader.profiles?.addAll(items)
    }

    private fun updateProfileList() {
        // remove all profile items
        val profiles = accountHeader.profiles?.filterNot { it is ProfileDrawerItem } as MutableList<IProfile>?

        if (profileList.isEmpty())
            drawerProfileListEmptyListener?.invoke()

        profileList.forEachIndexed { index, profile ->
            val image = profile.getImageHolder(context)
            ProfileDrawerItem().apply {
                identifier = profile.id.toLong()
                name = StringHolder(profile.name)
                description = StringHolder(profile.subname)
                icon = image
                badgeStyle = this@NavDrawer.badgeStyle
                isNameShown = true
            }.also { profiles?.add(index, it) }
        }

        accountHeader.profiles = profiles

        updateBadges()
        updateMiniDrawer()
        bindCurrentProfileImageActions()
        bindSmallHeaderProfileImages()
    }

    fun setProfileList(profiles: MutableList<out IDrawerProfile>) {
        profileList = profiles as MutableList<IDrawerProfile>
        updateProfileList()
    }
    private var currentProfileObj: IDrawerProfile? = null
    private var pendingProfileSwipe: Pair<Int, Int>? = null
    val profileListEmpty: Boolean
        get() = profileList.isEmpty()
    var currentProfile: Int
        get() = accountHeader.activeProfile?.identifier?.toInt() ?: -1
        set(value) {
            Log.d("NavDebug", "currentProfile = $value")
            val swipeOffset = pendingProfileSwipe?.takeIf { it.first == value }?.second ?: 0
            if (swipeOffset != 0 || value != currentProfile)
                pendingProfileSwipe = null
            accountHeader.setActiveProfile(value.toLong(), false)
            currentProfileObj = profileList.singleOrNull { it.id == value }
            setToolbarProfileImage(currentProfileObj, swipeOffset)
            updateBadges()
            bindSmallHeaderProfileImages()
        }
    fun appendProfile(profile: IDrawerProfile) {
        profileList.add(profile)
        updateProfileList()
    }
    fun appendProfiles(vararg profiles: IDrawerProfile) {
        profileList.addAll(profiles)
        updateProfileList()
    }
    fun prependProfile(profile: IDrawerProfile) {
        profileList.add(0, profile)
        updateProfileList()
    }
    fun prependProfiles(vararg profiles: IDrawerProfile) {
        profileList.addAll(0, profiles.asList())
        updateProfileList()
    }
    fun addProfileAt(index: Int, profile: IDrawerProfile) {
        profileList.add(index, profile)
        updateProfileList()
    }
    fun addProfilesAt(index: Int, vararg profiles: IDrawerProfile) {
        profileList.addAll(index, profiles.asList())
        updateProfileList()
    }
    fun removeProfileById(id: Int) {
        profileList = profileList.filterNot { it.id == id }.toMutableList()
        updateProfileList()
    }
    fun removeProfileAt(index: Int) {
        profileList.removeAt(index)
        updateProfileList()
    }
    fun removeAllProfile() {
        profileList.clear()
        updateProfileList()
    }
    fun removeAllProfileSettings() {
        accountHeader.profiles = accountHeader.profiles?.filterNot { it is ProfileSettingDrawerItem }?.toMutableList()
    }

    fun getProfileById(id: Int, run: (it: IDrawerProfile?) -> Unit) {
        profileList.singleOrNull { it.id == id }.also {
            run(it)
            updateProfileList()
        }
    }
    fun getProfileByIndex(index: Int, run: (it: IDrawerProfile?) -> Unit) {
        profileList.getOrNull(index).also {
            run(it)
            updateProfileList()
        }
    }

    internal var lastProfileImage: Drawable? = null
    internal var onProfileImageChanged: ((Drawable?, Int) -> Unit)? = null

    private fun setToolbarProfileImage(profile: IDrawerProfile?, swipeOffset: Int = 0) {
        val image = profile?.getImageDrawable(context)
        lastProfileImage = image
        val imageView = toolbar.toolbarImage
        if (swipeOffset != 0 && imageView is ToolbarProfileImageView)
            imageView.slideToProfile(image, swipeOffset)
        else
            toolbar.profileImage = image
        onProfileImageChanged?.invoke(image, swipeOffset)
    }

    internal fun switchProfile(view: View, offset: Int) {
        if (profileList.size < 2) return
        val index = profileList.indexOfFirst { it.id == currentProfile }
        if (index == -1) return

        val next = profileList[(index + offset + profileList.size) % profileList.size]
        val item = accountHeader.profiles?.filterIsInstance<ProfileDrawerItem>()
            ?.firstOrNull { it.identifier == next.id.toLong() } ?: return
        val selectProfile = accountHeader.onAccountHeaderProfileImageListener ?: return
        pendingProfileSwipe = next.id to offset
        if (!selectProfile(view, item, false))
            pendingProfileSwipe = null
    }


    // Badges
    private var unreadCounterList: MutableList<IUnreadCounter> = mutableListOf()
    private val unreadCounterTypeMap = mutableMapOf<Int, Int>()

    fun updateBadges() {

        currentProfileObj = profileList.singleOrNull { it.id == currentProfile }

        drawer.itemAdapter.itemList.items.forEachIndexed { index, item ->
            if (item is Badgeable) {
                item.badge = null
                drawer.updateItem(item)
            }
        }

        var profileCounters = listOf<IUnreadCounter>()

        accountHeader.profiles?.forEach { profile ->
            if (profile !is ProfileDrawerItem) return@forEach
            val counters = unreadCounterList.filter { it.profileId == profile.identifier.toInt() }
            val count = counters.sumOf { it.count }
            val badge = when {
                count == 0 -> null
                count >= 99 -> StringHolder("99+")
                else -> StringHolder(count.toString())
            }
            if (profile.badge != badge) {
                profile.badge = badge
                accountHeader.updateProfile(profile)
            }

            if (currentProfile == profile.identifier.toInt())
                profileCounters = counters
        }

        Log.d("NavDebug", "updateBadges()")
        profileCounters.map {
            it.drawerItemId = unreadCounterTypeMap[it.type]
        }
        var totalCount = 0
        profileCounters.forEach {
            if (it.drawerItemId == null)
                return@forEach
            if (it.profileId != currentProfile) {
                //Log.d("NavDebug", "- Remove badge for ${it.drawerItemId}")
                //drawer?.updateBadge(it.drawerItemId?.toLong() ?: 0, null)
                return@forEach
            }
            Log.d("NavDebug", "- Set badge ${it.count} for ${it.drawerItemId}")
            drawer.updateBadge(
                it.drawerItemId?.toLong() ?: 0,
                when {
                    it.count == 0 -> null
                    it.count >= 99 -> StringHolder("99+")
                    else -> StringHolder(it.count.toString())
                }
            )
            totalCount += it.count
        }
        bindCurrentProfileImageActions()
        bindSmallHeaderProfileImages()
        updateMiniDrawer()

        toolbar.navigationIcon?.setBadgeCount(totalCount)
        bottomBar.navigationIcon?.setBadgeCount(totalCount)
    }

    private fun bindCurrentProfileImageActions() {
        if (!::accountHeader.isInitialized) return
        val image = accountHeader.currentProfileView
        image.setOnClickListener { view ->
            val profile = view.getTag(com.mikepenz.materialdrawer.R.id.material_drawer_profile_header) as? IProfile
            val consumed = if (profile != null) {
                drawerProfileImageClickListener?.invoke(
                    profile.identifier.toInt(),
                    profile,
                    true,
                    view,
                ) ?: false
            } else {
                false
            }
            if (!consumed) {
                close()
                profileSelectionClose()
            }
        }
        image.setOnLongClickListener { view ->
            val profile = view.getTag(com.mikepenz.materialdrawer.R.id.material_drawer_profile_header) as? IProfile
                ?: return@setOnLongClickListener false
            drawerProfileImageLongClickListener?.invoke(
                profile.identifier.toInt(),
                profile,
                true,
                view,
            ) ?: false
        }
    }

    private fun bindSmallHeaderProfileImages() {
        if (!::accountHeader.isInitialized) return

        val activeProfileId = accountHeader.activeProfile?.identifier
        val allProfileItems = accountHeader.profiles?.filterIsInstance<ProfileDrawerItem>() ?: return

        val secondaryProfiles = allProfileItems.filter { it.identifier != activeProfileId }
        val density = context.resources.displayMetrics.density
        val badgeSize = (18 * density).toInt()
        val badgePadding = (3 * density).toInt()

        val fourthViewId = context.resources.getIdentifier("material_drawer_account_header_small_fourth", "id", context.packageName)
        val fourthBadgeId = context.resources.getIdentifier("material_drawer_account_header_small_fourth_badge", "id", context.packageName)

        val smallViews = listOf(
            com.mikepenz.materialdrawer.R.id.material_drawer_account_header_small_first to com.mikepenz.materialdrawer.R.id.material_drawer_account_header_small_first_badge,
            com.mikepenz.materialdrawer.R.id.material_drawer_account_header_small_second to com.mikepenz.materialdrawer.R.id.material_drawer_account_header_small_second_badge,
            com.mikepenz.materialdrawer.R.id.material_drawer_account_header_small_third to com.mikepenz.materialdrawer.R.id.material_drawer_account_header_small_third_badge,
            fourthViewId to fourthBadgeId,
        )

        smallViews.forEachIndexed { index, (viewId, badgeId) ->
            if (viewId == 0) return@forEachIndexed
            val imgView = accountHeader.findViewById<BezelImageView>(viewId) ?: return@forEachIndexed
            val badgeView = if (badgeId != 0) accountHeader.findViewById<TextView>(badgeId) else null

            val profile = secondaryProfiles.getOrNull(index)
            if (profile != null) {
                imgView.visibility = View.VISIBLE
                profile.icon?.applyTo(imgView)
                imgView.setOnClickListener {
                    accountHeader.onAccountHeaderProfileImageListener?.invoke(imgView, profile, false)
                }
                imgView.setOnLongClickListener {
                    accountHeader.onAccountHeaderItemLongClickListener?.invoke(imgView, profile, false) ?: false
                }
                badgeView?.apply {
                    val badgeText = profile.badge?.getText(context)
                    visibility = if (badgeText.isNullOrEmpty()) View.GONE else View.VISIBLE
                    if (!badgeText.isNullOrEmpty()) {
                        (profile.badgeStyle ?: badgeStyle).style(this)
                        minWidth = badgeSize
                        minHeight = badgeSize
                        gravity = Gravity.CENTER
                        includeFontPadding = false
                        setPadding(badgePadding, badgePadding, badgePadding, badgePadding)
                        text = badgeText
                    }
                }
            } else {
                imgView.visibility = View.GONE
                badgeView?.visibility = View.GONE
            }
        }
    }

    private fun styleMiniDrawerBadge(itemView: View) {
        val badge = itemView.findViewById<TextView>(com.mikepenz.materialdrawer.R.id.material_drawer_badge)
            ?: return
        if (badge.visibility != View.VISIBLE) return
        val density = context.resources.displayMetrics.density
        val size = (16 * density).toInt()
        val pad = (2 * density).toInt()
        badge.minWidth = size
        badge.minHeight = size
        badge.gravity = Gravity.CENTER
        badge.includeFontPadding = false
        badge.setPadding(pad, pad, pad, pad)
        badge.textSize = 10f
    }

    fun setUnreadCounterList(unreadCounterList: MutableList<out IUnreadCounter>) {
        this.unreadCounterList = unreadCounterList as MutableList<IUnreadCounter>
        updateBadges()
    }

    fun addUnreadCounterType(type: Int, drawerItem: Int) {
        unreadCounterTypeMap[type] = drawerItem
    }

    data class UnreadCounter(
            override var profileId: Int,
            override var type: Int,
            override var drawerItemId: Int?,
            override var count: Int
    ) : IUnreadCounter

    fun setUnreadCount(profileId: Int, type: Int, count: Int) {
        val item = unreadCounterList.singleOrNull {
            it.type == type && it.profileId == profileId
        }
        if (item != null) {
            item.count = count
        }
        else {
            unreadCounterList.add(UnreadCounter(profileId, type, null, count))
        }
        updateBadges()
    }
}
