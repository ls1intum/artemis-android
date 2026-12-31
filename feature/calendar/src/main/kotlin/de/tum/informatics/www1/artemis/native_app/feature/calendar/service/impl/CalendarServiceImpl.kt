package de.tum.informatics.www1.artemis.native_app.feature.calendar.service.impl

import de.tum.informatics.www1.artemis.native_app.core.common.session.SessionSnapshot
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.cookieAuth
import de.tum.informatics.www1.artemis.native_app.core.data.performNetworkCall
import de.tum.informatics.www1.artemis.native_app.core.data.service.Api
import de.tum.informatics.www1.artemis.native_app.core.data.service.KtorProvider
import de.tum.informatics.www1.artemis.native_app.feature.calendar.model.CalendarEvent
import de.tum.informatics.www1.artemis.native_app.feature.calendar.service.CalendarService
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.parameter
import io.ktor.http.ContentType
import io.ktor.http.appendPathSegments
import io.ktor.http.contentType
import java.time.YearMonth
import java.time.ZoneId

internal class CalendarServiceImpl(private val ktorProvider: KtorProvider) : CalendarService {

    override suspend fun loadEvents(
        session: SessionSnapshot,
        courseId: Long,
        months: List<YearMonth>,
        timeZone: ZoneId
    ): NetworkResponse<List<CalendarEvent>> = performNetworkCall {
        ktorProvider.ktorClient.get(session.token.serverUrl) {
            url {
                appendPathSegments(*Api.Calendar.Courses.path, courseId.toString(), "calendar-events")
            }
            // YearMonth prints as "2026-12".
            months.forEach { parameter("monthKeys", it.toString()) }
            parameter("timeZone", timeZone.id)
            parameter("language", CalendarEventDto.LANGUAGE)
            contentType(ContentType.Application.Json)
            cookieAuth(session.authToken)
        }.body<Map<String, List<CalendarEventDto>>>()
    }.bind { eventsByDay ->
        eventsByDay.values.flatten().mapNotNull { it.toCalendarEvent() }
    }
}
