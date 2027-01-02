package pl.szczodrzynski.navlib

import com.mikepenz.iconics.typeface.IIcon

/**
 * Navigation destination displayed in [NavBottomNavBar] or its floating "More" popup.
 */
data class NavBarItem(
    val id: Int,
    val title: CharSequence,
    val icon: IIcon,
    val badgeCount: Int = 0,
    val isSecondaryGroup: Boolean = false,
    val shortTitle: CharSequence = title,
)
