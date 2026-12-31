package de.tum.informatics.www1.artemis.native_app.feature.calendar.widget

import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionEndCleanup
import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionToken
import de.tum.informatics.www1.artemis.native_app.feature.calendar.widget.work.CalendarWidgetScheduler

/**
 * Removes the loaded events when a session ends. The chosen courses stay, they are only shown to their owner. The
 * widgets are drawn again by [CalendarWidgetSessionObserver].
 */
internal class CalendarWidgetSessionCleanup(
    private val store: CalendarWidgetStore,
    private val scheduler: CalendarWidgetScheduler
) : SessionEndCleanup {

    companion object {
        const val ID = "calendar_widget"
    }

    override val id: String = ID

    override val order: Int = 40

    override suspend fun onSessionEnded(ended: SessionToken, authToken: String?) {
        scheduler.cancelRefresh()
        store.clearAllContents()
    }

    override suspend fun hardPurge() {
        scheduler.cancelRefresh()
        store.clear()
    }
}
