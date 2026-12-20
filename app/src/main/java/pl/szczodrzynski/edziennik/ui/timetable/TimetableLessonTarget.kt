package pl.szczodrzynski.edziennik.ui.timetable

import android.os.Parcelable
import kotlinx.parcelize.Parcelize
import pl.szczodrzynski.edziennik.data.db.full.LessonFull

internal sealed interface TimetableLessonTarget : Parcelable {
    val dateValue: Int

    fun findLesson(lessons: List<LessonFull>): LessonFull?
}

@Parcelize
internal data class LessonIdTarget(
    override val dateValue: Int,
    private val lessonId: Long,
) : TimetableLessonTarget {
    override fun findLesson(lessons: List<LessonFull>): LessonFull? =
        lessons.firstOrNull { it.id == lessonId }
}
