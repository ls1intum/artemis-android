package de.tum.informatics.www1.artemis.native_app.core.ui.common.course.util

import android.icu.text.Collator
import android.icu.text.RuleBasedCollator
import androidx.compose.material3.windowsizeclass.WindowSizeClass
import androidx.compose.material3.windowsizeclass.WindowWidthSizeClass
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.stringResource
import de.tum.informatics.www1.artemis.native_app.core.model.Course
import de.tum.informatics.www1.artemis.native_app.core.ui.R
import de.tum.informatics.www1.artemis.native_app.core.ui.remote_images.LocalArtemisImageProvider

object CourseUtil {

    /**
     * Orders courses by title the way a reader expects it: regardless of case, with umlauts next to their base letter
     * and with "Course 2" before "Course 10".
     */
    fun createTitleComparator(): Comparator<Course> {
        val collator = Collator.getInstance()
        (collator as? RuleBasedCollator)?.numericCollation = true
        return Comparator { a, b -> collator.compare(a.title, b.title) }
    }

    fun computeCourseColumnCount(windowSizeClass: WindowSizeClass): Int = when {
        windowSizeClass.widthSizeClass >= WindowWidthSizeClass.Expanded -> 2
        windowSizeClass.widthSizeClass >= WindowWidthSizeClass.Medium -> 2
        else -> 1
    }

    /**
     * The title of the course, or a placeholder for a course without one.
     */
    @Composable
    fun getDisplayTitle(course: Course): String = course.title.ifBlank {
        stringResource(R.string.course_without_title)
    }

    @Composable
    fun getCourseIconPainter(
        course: Course,
    ): Painter? {
        return if (course.courseIconPath != null) {
            LocalArtemisImageProvider.current.rememberArtemisAsyncImagePainter(
                imagePath = course.courseIconPath.orEmpty()
            )
        } else null
    }
}