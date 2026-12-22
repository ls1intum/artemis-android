package de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.service.impl

import de.tum.informatics.www1.artemis.native_app.core.common.artemis_context.ArtemisContextProvider
import de.tum.informatics.www1.artemis.native_app.core.data.NetworkResponse
import de.tum.informatics.www1.artemis.native_app.core.data.service.Api
import de.tum.informatics.www1.artemis.native_app.core.data.service.KtorProvider
import de.tum.informatics.www1.artemis.native_app.core.data.service.artemis_context.LoggedInBasedServiceImpl
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.course_notification_model.CourseNotificationPage
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.course_notification_model.decodeNotifications
import de.tum.informatics.www1.artemis.native_app.feature.coursenotifications.service.CourseNotificationListService
import de.tum.informatics.www1.artemis.native_app.feature.push.notification_model.CourseNotificationDTO
import io.ktor.client.request.parameter
import io.ktor.http.appendPathSegments
import kotlinx.serialization.json.Json

class CourseNotificationListServiceImpl(
    ktorProvider: KtorProvider,
    artemisContextProvider: ArtemisContextProvider,
    private val json: Json,
) : LoggedInBasedServiceImpl(ktorProvider, artemisContextProvider),
    CourseNotificationListService {

    companion object {
        /**
         * Only the latest notifications are shown, there is no paging.
         */
        const val PAGE_SIZE = 20
    }

    override suspend fun getCourseNotifications(
        courseId: Long
    ): NetworkResponse<List<CourseNotificationDTO>> {
        return getRequest<CourseNotificationPage> {
            url {
                appendPathSegments(*Api.Notification.Courses.path, courseId.toString())
            }
            parameter("page", 0)
            parameter("size", PAGE_SIZE)
        }.then { page -> page.decodeNotifications(json) }
    }
}
