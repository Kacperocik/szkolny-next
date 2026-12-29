/*
 * Copyright (c) Kuba Szczodrzyński 2022-10-17.
 */

package pl.szczodrzynski.edziennik.data.enums

import pl.szczodrzynski.edziennik.data.db.entity.Profile
import pl.szczodrzynski.edziennik.ui.excuses.ExcusesFragment

import android.view.View
import androidx.annotation.StringRes
import androidx.fragment.app.Fragment
import com.mikepenz.iconics.typeface.IIcon
import com.mikepenz.iconics.typeface.library.community.material.CommunityMaterial
import eu.szkolny.font.SzkolnyFont
import pl.szczodrzynski.edziennik.MainActivity
import pl.szczodrzynski.edziennik.R
import pl.szczodrzynski.edziennik.ui.agenda.AgendaFragment
import pl.szczodrzynski.edziennik.ui.agenda.AgendaNewFragment
import pl.szczodrzynski.edziennik.ui.announcements.AnnouncementsFragment
import pl.szczodrzynski.edziennik.ui.attendance.AttendanceFragment
import pl.szczodrzynski.edziennik.ui.behaviour.BehaviourFragment
import pl.szczodrzynski.edziennik.ui.debug.DebugFragment
import pl.szczodrzynski.edziennik.ui.debug.LabFragment
import pl.szczodrzynski.edziennik.ui.feedback.FeedbackFragment
import pl.szczodrzynski.edziennik.ui.grades.GradesListFragment
import pl.szczodrzynski.edziennik.ui.home.HomeFragment
import pl.szczodrzynski.edziennik.ui.homework.HomeworkFragment
import pl.szczodrzynski.edziennik.ui.lessontopics.LessonTopicsFragment
import pl.szczodrzynski.edziennik.ui.messages.compose.MessagesComposeFragment
import pl.szczodrzynski.edziennik.ui.messages.list.MessagesFragment
import pl.szczodrzynski.edziennik.ui.messages.single.MessageFragment
import pl.szczodrzynski.edziennik.ui.notes.NotesFragment
import pl.szczodrzynski.edziennik.ui.notifications.NotificationsListFragment
import pl.szczodrzynski.edziennik.ui.settings.ProfileManagerFragment
import pl.szczodrzynski.edziennik.ui.settings.SettingsAboutFragment
import pl.szczodrzynski.edziennik.ui.settings.SettingsFragment
import pl.szczodrzynski.edziennik.ui.settings.SettingsRegisterFragment
import pl.szczodrzynski.edziennik.ui.settings.SettingsSyncFragment
import pl.szczodrzynski.edziennik.ui.settings.SettingsThemeFragment
import pl.szczodrzynski.edziennik.ui.settings.contributors.ContributorsFragment
import pl.szczodrzynski.edziennik.ui.teachers.TeachersListFragment
import pl.szczodrzynski.edziennik.ui.timetable.TimetableFragment
import pl.szczodrzynski.edziennik.ui.webpush.WebPushFragment
import pl.szczodrzynski.navlib.bottomsheet.items.BottomSheetGroup
import pl.szczodrzynski.navlib.bottomsheet.items.BottomSheetPrimaryItem

enum class NavTarget(
    val id: Int,
    val fragmentClass: Class<out Fragment>?,
    val location: NavTargetLocation = NavTargetLocation.NOWHERE,
    @param:StringRes
    val nameRes: Int,
    @param:StringRes
    val descriptionRes: Int? = null,
    @param:StringRes
    val titleRes: Int? = null,
    val icon: IIcon? = null,
    val popTo: NavTarget? = null,
    val badgeType: MetadataType? = null,
    val featureType: FeatureType? = null,
    val devModeOnly: Boolean = false,
    val isAvailable: ((Profile) -> Boolean)? = null,
) {
    HOME(
        id = 1,
        fragmentClass = HomeFragment::class.java,
        location = NavTargetLocation.DRAWER,
        nameRes = R.string.menu_home_page,
        titleRes = R.string.app_name,
        icon = CommunityMaterial.Icon2.cmd_home_outline,
    ),
    TIMETABLE(
        id = 11,
        fragmentClass = TimetableFragment::class.java,
        location = NavTargetLocation.DRAWER,
        nameRes = R.string.menu_timetable,
        icon = CommunityMaterial.Icon3.cmd_timetable,
        popTo = HOME,
        badgeType = MetadataType.LESSON_CHANGE,
        featureType = FeatureType.TIMETABLE,
    ),
    AGENDA(
        id = 12,
        fragmentClass = AgendaFragment::class.java,
        location = NavTargetLocation.NOWHERE,
        nameRes = R.string.menu_agenda,
        icon = CommunityMaterial.Icon.cmd_calendar_outline,
        popTo = HOME,
        badgeType = MetadataType.EVENT,
        featureType = FeatureType.AGENDA,
    ),
    AGENDA_NEW(
        id = 125,
        fragmentClass = AgendaNewFragment::class.java,
        location = NavTargetLocation.DRAWER,
        nameRes = R.string.menu_agenda,
        icon = CommunityMaterial.Icon.cmd_calendar_clock,
        popTo = HOME,
        badgeType = MetadataType.EVENT,
        featureType = FeatureType.AGENDA,
    ),
    GRADES(
        id = 13,
        fragmentClass = GradesListFragment::class.java,
        location = NavTargetLocation.DRAWER,
        nameRes = R.string.menu_grades,
        icon = CommunityMaterial.Icon3.cmd_numeric_5_box_outline,
        popTo = HOME,
        badgeType = MetadataType.GRADE,
        featureType = FeatureType.GRADES,
    ),
    MESSAGES(
        id = 17,
        fragmentClass = MessagesFragment::class.java,
        location = NavTargetLocation.DRAWER,
        nameRes = R.string.menu_messages,
        icon = CommunityMaterial.Icon.cmd_email_outline,
        popTo = HOME,
        badgeType = MetadataType.MESSAGE,
        featureType = FeatureType.MESSAGES_INBOX,
    ),
    HOMEWORK(
        id = 14,
        fragmentClass = HomeworkFragment::class.java,
        location = NavTargetLocation.DRAWER,
        nameRes = R.string.menu_homework,
        icon = SzkolnyFont.Icon.szf_notebook_outline,
        popTo = HOME,
        badgeType = MetadataType.HOMEWORK,
        featureType = FeatureType.HOMEWORK,
    ),
    BEHAVIOUR(
        id = 15,
        fragmentClass = BehaviourFragment::class.java,
        location = NavTargetLocation.DRAWER,
        nameRes = R.string.menu_notices,
        icon = CommunityMaterial.Icon.cmd_emoticon_outline,
        popTo = HOME,
        badgeType = MetadataType.NOTICE,
        featureType = FeatureType.BEHAVIOUR,
    ),
    ATTENDANCE(
        id = 16,
        fragmentClass = AttendanceFragment::class.java,
        location = NavTargetLocation.DRAWER,
        nameRes = R.string.menu_attendance,
        icon = CommunityMaterial.Icon.cmd_calendar_remove_outline,
        popTo = HOME,
        badgeType = MetadataType.ATTENDANCE,
        featureType = FeatureType.ATTENDANCE,
    ),
    EXCUSES(
        id = 24,
        fragmentClass = ExcusesFragment::class.java,
        location = NavTargetLocation.DRAWER_MORE,
        nameRes = R.string.menu_excuses,
        icon = CommunityMaterial.Icon2.cmd_file_check_outline,
        popTo = HOME,
        featureType = FeatureType.EXCUSES,
        isAvailable = { it.loginStoreType == LoginType.LIBRUS && it.isParent && !it.config.librusExcusesUnavailable },
    ),
    ANNOUNCEMENTS(
        id = 18,
        fragmentClass = AnnouncementsFragment::class.java,
        location = NavTargetLocation.DRAWER,
        nameRes = R.string.menu_announcements,
        icon = CommunityMaterial.Icon.cmd_bullhorn_outline,
        popTo = HOME,
        badgeType = MetadataType.ANNOUNCEMENT,
        featureType = FeatureType.ANNOUNCEMENTS,
    ),
    NOTES(
        id = 23,
        fragmentClass = NotesFragment::class.java,
        location = NavTargetLocation.DRAWER_MORE,
        nameRes = R.string.menu_notes,
        icon = CommunityMaterial.Icon3.cmd_text_box_multiple_outline,
    ),
    LESSON_TOPICS(
        id = 25,
        fragmentClass = LessonTopicsFragment::class.java,
        location = NavTargetLocation.DRAWER_MORE,
        nameRes = R.string.menu_lesson_topics,
        icon = CommunityMaterial.Icon.cmd_book_open_page_variant,
        popTo = HOME,
        featureType = FeatureType.LESSON_TOPICS,
        isAvailable = { it.loginStoreType == LoginType.LIBRUS },
    ),
    TEACHERS(
        id = 22,
        fragmentClass = TeachersListFragment::class.java,
        location = NavTargetLocation.DRAWER_MORE,
        nameRes = R.string.menu_teachers,
        icon = CommunityMaterial.Icon3.cmd_shield_account_outline,
    ),
    NOTIFICATIONS(
        id = 20,
        fragmentClass = NotificationsListFragment::class.java,
        location = NavTargetLocation.DRAWER_BOTTOM,
        nameRes = R.string.menu_notifications,
        icon = CommunityMaterial.Icon.cmd_bell_ring_outline,
        popTo = HOME,
    ),
    SETTINGS(
        id = 101,
        fragmentClass = SettingsFragment::class.java,
        location = NavTargetLocation.DRAWER_BOTTOM,
        nameRes = R.string.menu_settings,
        icon = CommunityMaterial.Icon.cmd_cog_outline,
    ),
    LAB(
        id = 1000,
        fragmentClass = LabFragment::class.java,
        location = NavTargetLocation.DRAWER_BOTTOM,
        nameRes = R.string.menu_lab,
        icon = CommunityMaterial.Icon2.cmd_flask_outline,
        popTo = HOME,
        devModeOnly = true,
    ),
    PROFILE_ADD(
        id = 200,
        fragmentClass = null,
        location = NavTargetLocation.PROFILE_LIST,
        nameRes = R.string.menu_add_new_profile,
        descriptionRes = R.string.drawer_add_new_profile_desc,
        icon = CommunityMaterial.Icon3.cmd_plus,
    ),
    PROFILE_MANAGER(
        id = 203,
        fragmentClass = ProfileManagerFragment::class.java,
        location = NavTargetLocation.NOWHERE,
        nameRes = R.string.menu_manage_profiles,
        titleRes = R.string.title_profile_manager,
        descriptionRes = R.string.drawer_manage_profiles_desc,
        icon = CommunityMaterial.Icon.cmd_account_group,
    ),
    PROFILE_MARK_AS_READ(
        id = 204,
        fragmentClass = null,
        location = NavTargetLocation.PROFILE_LIST,
        nameRes = R.string.menu_mark_everything_as_read,
        icon = CommunityMaterial.Icon.cmd_eye_check_outline,
    ),
    PROFILE_SYNC_ALL(
        id = 201,
        fragmentClass = null,
        location = NavTargetLocation.PROFILE_LIST,
        nameRes = R.string.menu_sync_all,
        icon = CommunityMaterial.Icon.cmd_download_outline,
    ),
    FEEDBACK(
        id = 120,
        fragmentClass = FeedbackFragment::class.java,
        location = NavTargetLocation.BOTTOM_SHEET,
        nameRes = R.string.menu_feedback,
        icon = CommunityMaterial.Icon2.cmd_help_circle_outline,
    ),
    DEBUG(
        id = 102,
        fragmentClass = DebugFragment::class.java,
        location = NavTargetLocation.BOTTOM_SHEET,
        nameRes = R.string.menu_debug,
        icon = CommunityMaterial.Icon.cmd_android_debug_bridge,
        devModeOnly = true,
    ),
    MESSAGE(
        id = 503,
        fragmentClass = MessageFragment::class.java,
        nameRes = R.string.menu_message,
        popTo = MESSAGES,
    ),
    MESSAGE_COMPOSE(
        id = 504,
        fragmentClass = MessagesComposeFragment::class.java,
        nameRes = R.string.menu_message_compose,
    ),
    WEB_PUSH(
        id = 140,
        fragmentClass = WebPushFragment::class.java,
        nameRes = R.string.menu_web_push,
    ),
    CONTRIBUTORS(
        id = 150,
        fragmentClass = ContributorsFragment::class.java,
        nameRes = R.string.contributors,
    ),
    SETTINGS_THEME(
        id = 105,
        fragmentClass = SettingsThemeFragment::class.java,
        nameRes = R.string.settings_card_theme_title,
        titleRes = R.string.menu_settings,
        popTo = SETTINGS,
    ),
    SETTINGS_REGISTER(
        id = 106,
        fragmentClass = SettingsRegisterFragment::class.java,
        nameRes = R.string.settings_card_register_title,
        titleRes = R.string.menu_settings,
        popTo = SETTINGS,
    ),
    SETTINGS_SYNC(
        id = 107,
        fragmentClass = SettingsSyncFragment::class.java,
        nameRes = R.string.settings_card_sync_title,
        titleRes = R.string.menu_settings,
        popTo = SETTINGS,
    ),
    PROFILE_INFORMATION(
        id = 126,
        fragmentClass = pl.szczodrzynski.edziennik.ui.profileinfo.ProfileInformationFragment::class.java,
        nameRes = R.string.profile_information_title,
        popTo = SETTINGS,
        isAvailable = { it.loginStoreType == pl.szczodrzynski.edziennik.data.enums.LoginType.LIBRUS },
    ),
    SETTINGS_ABOUT(
        id = 108,
        fragmentClass = SettingsAboutFragment::class.java,
        nameRes = R.string.settings_card_about_title,
        titleRes = R.string.menu_settings,
        popTo = SETTINGS,
    );

    companion object {
        val drawerMoreConfigurableTargets = listOf(
            TIMETABLE,
            AGENDA,
            AGENDA_NEW,
            GRADES,
            MESSAGES,
            HOMEWORK,
            BEHAVIOUR,
            ATTENDANCE,
            EXCUSES,
            ANNOUNCEMENTS,
            NOTES,
            LESSON_TOPICS,
        )

        fun getDefaultConfig() = setOf(
            HOME,
            TIMETABLE,
            AGENDA,
            AGENDA_NEW,
            GRADES,
            MESSAGES,
            HOMEWORK,
            SETTINGS
        )

        fun getById(id: Int): NavTarget? = NavTarget.entries.firstOrNull { it.id == id }

        private val bottomNavBarDefaultPriority = listOf(HOME, TIMETABLE, GRADES)

        /**
         * Resolves the ordered list of reorderable bottom navigation bar targets for a profile,
         * preserving user-defined order and seamlessly mapping between [AGENDA] and [AGENDA_NEW].
         */
        fun resolveBottomNavBarOrder(
            availableMainTargets: List<NavTarget>,
            savedOrder: List<NavTarget?>,
        ): List<NavTarget> {
            if (availableMainTargets.isEmpty()) return emptyList()
            val availableSet = availableMainTargets.toSet()
            val result = ArrayList<NavTarget>(availableMainTargets.size)
            val added = HashSet<NavTarget>(availableMainTargets.size)

            fun tryAdd(target: NavTarget) {
                val resolved = when {
                    target in availableSet -> target
                    target == AGENDA && AGENDA_NEW in availableSet -> AGENDA_NEW
                    target == AGENDA_NEW && AGENDA in availableSet -> AGENDA
                    else -> null
                }
                if (resolved != null && added.add(resolved)) {
                    result.add(resolved)
                }
            }

            val cleanedSaved = savedOrder.filterNotNull()
            if (cleanedSaved.isEmpty()) {
                bottomNavBarDefaultPriority.forEach(::tryAdd)
            } else {
                cleanedSaved.forEach(::tryAdd)
            }
            availableMainTargets.forEach(::tryAdd)
            return result
        }
    }

    fun toBottomSheetItem(activity: MainActivity) =
        BottomSheetPrimaryItem(isContextual = false).also {
            it.titleRes = this.nameRes
            if (this.icon != null)
                it.iconicsIcon = this.icon
            it.group = BottomSheetGroup.FOOTER
            it.onClickListener = View.OnClickListener {
                activity.navigate(navTarget = this)
            }
        }
}
