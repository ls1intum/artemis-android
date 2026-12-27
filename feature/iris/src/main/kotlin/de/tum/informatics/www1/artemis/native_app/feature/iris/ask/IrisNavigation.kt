package de.tum.informatics.www1.artemis.native_app.feature.iris.ask

import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.staticCompositionLocalOf
import de.tum.informatics.www1.artemis.native_app.feature.iris.model.IrisContext

/**
 * Leads from a lecture or an exercise to Iris.
 */
interface IrisNavigation {
    /** The Iris tab of the course, where the user can also give their consent. */
    fun openIrisTab(courseId: Long)

    /**
     * @param context what the next question is about
     */
    fun openChat(courseId: Long, sessionId: Long, context: IrisContext)
}

/**
 * Provided by the main activity. Nothing leads to Iris where it is missing, e.g. in a preview.
 */
val LocalIrisNavigation: ProvidableCompositionLocal<IrisNavigation?> = staticCompositionLocalOf { null }
