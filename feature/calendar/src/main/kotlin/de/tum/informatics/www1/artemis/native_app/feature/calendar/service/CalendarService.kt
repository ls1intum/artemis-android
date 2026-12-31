package de.tum.informatics.www1.artemis.native_app.feature.calendar.service

import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionSnapshot
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.feature.calendar.model.CalendarEvent
import java.time.YearMonth
import java.time.ZoneId

interface CalendarService {

    /**
     * Loads the events of a course that overlap [months] in [timeZone].
     * @param session the session whose server and credentials are used, also if another one starts meanwhile.
     */
    suspend fun loadEvents(
        session: SessionSnapshot,
        courseId: Long,
        months: List<YearMonth>,
        timeZone: ZoneId
    ): NetworkResponse<List<CalendarEvent>>
}
