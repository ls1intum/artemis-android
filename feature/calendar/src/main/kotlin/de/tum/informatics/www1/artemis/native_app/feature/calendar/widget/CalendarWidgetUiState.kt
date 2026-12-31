package de.tum.informatics.www1.artemis.native_app.feature.calendar.widget

import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.feature.calendar.model.UpcomingEvents
import kotlin.time.Duration.Companion.hours
import kotlin.time.Instant

/**
 * What a widget shows.
 */
internal sealed interface CalendarWidgetUiState {

    data object SignedOut : CalendarWidgetUiState

    data object ChooseCourse : CalendarWidgetUiState

    data class Loading(val courseTitle: String) : CalendarWidgetUiState

    data class Failed(val courseTitle: String) : CalendarWidgetUiState

    data class Content(
        val courseId: Long,
        val courseTitle: String,
        val token: SessionToken,
        val events: UpcomingEvents,
        /**
         * The time the events were loaded if that is long ago, null if they are recent.
         */
        val staleSince: Instant?
    ) : CalendarWidgetUiState

    companion object {
        val STALE_AFTER = 24.hours

        /**
         * @param token the current session. Nothing that another session has stored is ever shown.
         */
        fun of(token: SessionToken?, state: CalendarWidgetState, now: Instant): CalendarWidgetUiState {
            if (token == null) return SignedOut
            val selection = state.selection?.takeIf { it.isOwnedBy(token) } ?: return ChooseCourse
            val content = state.content?.takeIf { it.isLoadedBy(token) } ?: return Loading(selection.courseTitle)
            val loaded = content.loaded ?: return Failed(selection.courseTitle)

            return Content(
                courseId = selection.courseId,
                courseTitle = selection.courseTitle,
                token = token,
                events = UpcomingEvents.of(loaded.events, now),
                staleSince = loaded.loadedAt.takeIf { it + STALE_AFTER <= now }
            )
        }
    }
}
